import json
import shutil
import subprocess
import tempfile
import threading, time
from pathlib import Path
from contextlib import contextmanager
from analysis import SAY, AnalysisError, ModelQuotas, analyze, for_kind, reap, save, sync_dir, valid_id

class RequestError(Exception):
    pass

INLINE_UPLOAD = 64*1024

def available_mib():
    try:
        with open('/proc/meminfo') as f:
            return next(int(s.split()[1]) // 1024 for s in f if s.startswith('MemAvailable:'))
    except (OSError, StopIteration, IndexError, ValueError):
        return float('inf')

class Jobs:
    def __init__(self, root, cfg, memory=available_mib, clock=time.time):
        root = root.resolve()
        self.cfg, self.clock, self.memory = cfg, clock, memory
        self.ready = lambda: memory() >= cfg['min_available_mib']
        self.quotas = ModelQuotas(root/'model-quotas.json', clock)
        self.uploading = False
        self.work, self.saved, self.marker = root/'work', root/'records', root/'cleanup.json'
        self.saved.mkdir(parents=True, exist_ok=True)
        shutil.rmtree(self.work, ignore_errors=True)
        self.work.mkdir(exist_ok=True)  # 上次留下删不掉的东西，也不能让服务起不来
        self.records, self.pending = {}, {}
        self.active, self.closing = None, False
        self.cv, self.cancel = threading.Condition(), threading.Event()
        for partial in self.saved.glob('*.tmp'):
            partial.unlink()
        for path in self.saved.glob('*.json'):
            job = json.loads(path.read_text())
            if not valid_id(path.stem) or job['id'] != path.stem:
                raise ValueError('任务记录损坏')
            self.records[job['id']] = job
            if job['state'] in ('looking', 'waiting'):
                self.finish(job, None, SAY[job.get('kind', 'move')]['restarted'])  # 旧版留下的没写 kind
        self.expire()
        self.worker = threading.Thread(target=self.run)
        self.worker.start()

    def elapsed(self, job):
        return max(0, int(self.clock()-job['started'])) if job['state'] == 'looking' else job['elapsed']

    def persist(self, job):
        save(self.saved / (job['id']+'.json'), job)

    def finish(self, job, result, error):
        job.update(elapsed=self.elapsed(job), finished=self.clock(), state='failed' if error else 'done',
                   result=result, error=error)
        self.persist(job)

    def forget(self, key):
        (self.saved / (key+'.json')).unlink(missing_ok=True)
        sync_dir(self.saved)
        return self.records.pop(key)

    def expire(self):
        with self.cv:
            for job in list(self.records.values()):
                if job['finished'] and self.clock()-job['finished'] >= self.cfg['result_ttl_seconds']:
                    self.forget(job['id'])

    def reply(self, key, full=False):
        with self.cv:
            self.expire()
            if key not in self.records:
                raise RequestError(404)
            job = self.records[key]
            ahead = int(self.active is not None)+list(self.pending).index(key) if key in self.pending else 0
            reply = dict(id=key, state=job['state'], ahead=ahead)
            if full:
                reply.update(seconds=self.elapsed(job), result=job['result'], error=job['error'])
            return reply

    @contextmanager
    def receiving(self, size, end):
        # 大图和模型错开。分析中只放行很小的请求，仍可重发编号或排队。
        needed_mib = 64 + 6*size/(1024*1024)
        with self.cv:
            while (self.uploading or self.memory() < needed_mib or
                   size > INLINE_UPLOAD and (self.active is not None or self.marker.exists())):
                left = end - time.monotonic()
                if self.closing or left <= 0:
                    raise RequestError(503)
                self.cv.wait(min(left, self.cfg['memory_poll_seconds']))
            if self.closing:
                raise RequestError(503)
            self.uploading = True
        try:
            yield
        finally:
            with self.cv:
                self.uploading = False
                self.cv.notify_all()

    def submit(self, fields, frames):
        key = fields['id']
        with self.cv:
            self.expire()
            known = key in self.records
            if not known:
                if len(self.pending) >= 3:
                    raise RequestError(429)
                directory = Path(tempfile.mkdtemp(dir=self.work))
                try:
                    frames.rename(directory/'frames')
                    job = dict(id=key, kind=fields.get('kind', 'move'), state='waiting', started=0, finished=0, elapsed=0,
                               result=None, error='')
                    self.persist(job)
                except BaseException:
                    shutil.rmtree(directory)
                    raise
                self.records[key], self.pending[key] = job, (fields, directory)
                self.cv.notify_all()
            # 手机没收到第一次的回信才会重发，看完的要把结论一起带回去。
            return self.reply(key, known)

    def delete(self, key):
        with self.cv:
            self.reply(key)
            job = self.forget(key)
            if key in self.pending:
                shutil.rmtree(self.pending.pop(key)[1])
            if self.active is job:
                self.cancel.set()
                self.cv.wait_for(lambda: self.active is not job)

    def run(self):
        while True:
            try:
                reap(self.cfg, self.marker)
            except (OSError, subprocess.SubprocessError):
                with self.cv:
                    if self.cv.wait_for(lambda: self.closing, self.cfg['memory_poll_seconds']):
                        return
                continue
            with self.cv:
                self.cv.wait_for(lambda: self.closing or (self.pending and not self.uploading))
                if self.closing:
                    return
                key = next(iter(self.pending))
                job = self.records[key]
                if not self.ready() and not self.quotas.blocked_until(for_kind(self.cfg, job['kind'])['models']):
                    self.cv.wait(self.cfg['memory_poll_seconds'])
                    continue
                fields, directory = self.pending.pop(key)
                self.cancel.clear()
                job.update(state='looking', started=self.clock())
                self.persist(job)
                self.active = job
            say = SAY[job['kind']]
            result, error = None, say['broken']
            try:
                result = analyze(self.cfg, fields, directory/'frames', self.marker, self.cancel, self.ready, self.quotas)
                error = ''
            except (AnalysisError, OSError, subprocess.SubprocessError, ValueError) as e:
                error = say.get(str(e), str(e)) if isinstance(e, AnalysisError) else error
            finally:
                with self.cv:
                    self.active = None
                    self.cv.notify_all()
                    # agy 若留下只读文件夹，会删不净。画面照样删，结论也要存好，不能让服务停在这里。
                    shutil.rmtree(directory, ignore_errors=True)
                    if self.records.get(key) is job:
                        self.finish(job, result, error)

    def close(self):
        with self.cv:
            self.closing = True
            self.cancel.set()
            self.cv.notify_all()
        self.worker.join()
        shutil.rmtree(self.work, ignore_errors=True)  # 排队记录留给下次启动标记为失败。
