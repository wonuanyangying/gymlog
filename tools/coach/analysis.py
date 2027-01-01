import json
import math
import os
import re
import select, signal, subprocess
import shutil
from contextlib import suppress
from datetime import date, datetime, timedelta, timezone
import time
from pathlib import Path
from prompts import prompt_advice, prompt_body, prompt_move

SCHEMA = Path(__file__).resolve().with_name('schema.json')
# video 也是看动作，只是多带了整段视频。打不开视频的模型，看一起发来的截图。
SCHEMAS = {'move': SCHEMA, 'video': SCHEMA, 'body': SCHEMA.with_name('body.json'), 'advice': SCHEMA.with_name('advice.json')}
RULES = json.loads(SCHEMA.read_text(encoding='utf-8'))
TEXT_LIMITS = {'summary': 50, 'title': 16, 'what': 60, 'how': 60, 'good': 30, 'unsure': 45, 'film': 80}
METRICS = ('weight', 'muscle', 'fat', 'fat_percent', 'lean', 'water', 'bmi', 'waist_hip', 'basal', 'visceral', 'score', 'kcal',
           'muscle_control', 'fat_control', 'height', *(f'{part}_{what}' for part in ('left_arm','right_arm','trunk','left_leg','right_leg')
                                                        for what in ('muscle','fat','fat_percent')))
# 每种活出错时怎么跟他说。AnalysisError 里带的是这里的编号，或者哪种活都通用的整句话。
SAY = {
    'move': {'vague': '这次没拿到完整的动作点评，请重新提交。', 'slow': '这次看得太久了，请重新提交。',
             'broken': '服务器没能看完这组画面，请稍后再试。', 'restarted': '服务器重新启动了，请重新提交这段视频。'},
    'body': {'vague': '这次没把体测单读完整，请再发一次。', 'slow': '这次读得太久了，请再发一次。',
             'broken': '服务器没能读完这份体测单，请稍后再试。', 'restarted': '服务器重新启动了，这份体测单没读完，请再发一次。'},
    'advice': {'vague': '这次没把健身报告写完整，请再试一次。', 'slow': '这次写得太久了，请再试一次。',
               'broken': '服务器没能写完这份健身报告，请稍后再试。', 'restarted': '服务器重新启动了，这份健身报告没写完，请再试一次。'},
}
SAY['video'] = SAY['move']
CGROUP = Path('/proc/self/cgroup'), Path('/sys/fs/cgroup')

class AnalysisError(Exception):
    def __init__(self, why='vague', retry=True):
        super().__init__(why)
        self.retry = retry

class QuotaError(Exception):
    """只携带下次可尝试的时刻，原始报错可能包含账号或输入内容。"""

def load_config(path=None, *, installing=False):
    defaults = json.loads(SCHEMA.with_name('config.json').read_text())
    config = json.loads(path.read_text()) if path is not None else {}
    old_model = config.pop('model', None)
    old_timeout = config.pop('attempt_seconds', None)
    limits = dict(defaults['model_timeouts'], **config.get('model_timeouts', {}))
    if old_model and 'models' not in config:
        if old_model not in defaults['models']:
            config['models'] = [old_model, *defaults['models']]
            limits[old_model] = old_timeout or 150
        elif old_timeout not in (None, 120, 300):
            limits[old_model] = old_timeout
        if config.get('total_seconds') in (300, 610):
            config['total_seconds'] = defaults['total_seconds']
    elif installing and 'timeout_defaults_version' not in config:
        # 旧版多模型配置没有版本号。写入新版后，即使手动调回 150 或 420，也要保留。
        if limits.get('gemini-helium-high') == 150:
            limits['gemini-helium-high'] = defaults['model_timeouts']['gemini-helium-high']
        if config.get('total_seconds') == 420:
            config['total_seconds'] = defaults['total_seconds']
    if installing and config.get('timeout_defaults_version') == 1:
        # 第 2 版多了看整段视频，上传也大得多。补一次，以后他改成什么都不动。
        config['timeout_defaults_version'] = defaults['timeout_defaults_version']
        if isinstance(config.get('kinds'), dict):
            config['kinds'] = {'video': defaults['kinds']['video'], **config['kinds']}
        if config.get('body_seconds') == 150:
            del config['body_seconds']
    if installing and 'max_connections_per_ip' not in config and config.get('max_connections') == 8:
        del config['max_connections']  # 没人改过的旧默认值，跟着新版走
    if installing and 'idle_seconds' not in config and config.get('body_seconds') == 60:
        del config['body_seconds']
    cfg = {**defaults, **config, 'model_timeouts': limits}
    kinds = cfg['kinds']
    if not isinstance(kinds, dict) or not kinds.keys() <= SCHEMAS.keys() or not all(
            isinstance(own, dict) and own.keys() <= {'models','model_timeouts','total_seconds'}
            and isinstance(own.get('model_timeouts', {}), dict) for own in kinds.values()):
        raise ValueError('kinds 里只写 move、video、body、advice，每种只写 models、model_timeouts、total_seconds。')
    for kind in SCHEMAS:
        own = for_kind(cfg, kind)
        models, limits, total = own['models'], own['model_timeouts'], own['total_seconds']
        if (not isinstance(models, list) or not models or not all(isinstance(m, str) and m.strip() for m in models)
                or len(models) != len(set(models)) or not all(seconds(limits.get(m)) and limits[m] > 0 for m in models)
                or not seconds(total) or not total):
            raise ValueError('请给每个模型配置名称和正数秒的时限。')
    return cfg

def for_kind(cfg, kind):
    """这种活单独配了的用它自己的，没配的用公共的。"""
    own = cfg['kinds'].get(kind, {})
    return {**cfg, **own, 'model_timeouts': {**cfg['model_timeouts'], **own.get('model_timeouts', {})}}

prompt = prompt_move  # 以前就叫这个名字，别处还在用

def valid_id(value):
    return isinstance(value, str) and bool(re.fullmatch(r'[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}', value))

def seconds(value):
    return type(value) in (int, float) and value >= 0 and math.isfinite(value)

def line(value):
    if not isinstance(value, str) or re.search(r'[\ud800-\udfff]', value):
        raise ValueError()
    return ' '.join(re.sub(r'[\x00-\x1f\x7f]', ' ', value).split())

def checked(value, rule, clip_end, field=''):
    kind = rule['type']
    if kind == 'object' and isinstance(value, dict):
        return {k: checked(value[k], sub, clip_end, k) for k, sub in rule['properties'].items()}
    if kind == 'array' and isinstance(value, list):
        items = []
        for item in value:
            if 'when' in rule['items'].get('properties', {}):
                when = item['when']
                if type(when) not in (int, float) or (type(when) is float and not math.isfinite(when)):
                    raise ValueError()
                if not 0 <= when <= clip_end:
                    continue
            items.append(checked(item, rule['items'], clip_end, field))
        if field == 'fix':
            items.sort(key=lambda item: item['level'] != 'must')
        return items[:2 if field == 'unsure' else rule['maxItems']]
    if kind == 'string':
        text = line(value)
        if ('enum' not in rule or text in rule['enum']) and (text or field in ('other','film')):
            return text[:TEXT_LIMITS.get(field, rule.get('maxLength'))]
    if kind == 'boolean' and type(value) is bool or kind == 'number' and seconds(value):
        return value
    if kind == 'integer' and type(value) is int and 0 <= value <= 2147483647:
        return value
    raise ValueError()

def lines(values, most, limit):
    if not isinstance(values, list):
        raise ValueError()
    return [text[:limit] for text in map(line, values) if text][:most]

def one_of(value, *allowed):
    if type(value) is not type(allowed[0]) or value not in allowed:
        raise ValueError()
    return value

def number(value):
    if type(value) not in (int, float) or not math.isfinite(value):
        raise ValueError()
    return value

def day(value):
    if re.fullmatch(r'[0-9]{4}-[0-9]{2}-[0-9]{2}', value or ''):
        with suppress(ValueError):
            return date.fromisoformat(value).isoformat()
    return ''

# 下面两份只挑手机要的字段，条数和字数照规格写死。body.json、advice.json 里别的字段是让 AI 打草稿的，不带出去。
def checked_body(value):
    first = {}
    for row in value['values']:
        if row['item'] in METRICS and row['item'] not in first:
            first[row['item']] = dict(item=row['item'], printed=line(row['printed'])[:30],
                                      value=number(row['value']), low=number(row['low']), high=number(row['high']))
    # 日期、时刻认错了就当没印，不为这一项把读对的数字都扔掉。
    clock = re.fullmatch(r'(?:[01][0-9]|2[0-3]):[0-5][0-9]', value['time'] or '')
    return dict(seen=one_of(value['seen'],'full','partly','no'), is_report=one_of(value['is_report'],True,False),
                date=day(value['date']), time=clock[0] if clock else '', values=list(first.values()),
                unsure=lines(value['unsure'],3,60), film=line(value['film'])[:80])

def checked_advice(value):
    headline = line(value['headline'])[:40]
    if not headline:
        raise ValueError()
    changes = [dict(title=line(row['title'])[:14], text=line(row['text'])[:70], trend=one_of(row['trend'],'up','down','flat'),
                    good=one_of(row['good'],True,False)) for row in value['changes']]
    fix = [dict(title=line(row['title'])[:14], why=line(row['why'])[:70], how=line(row['how'])[:80]) for row in value['fix']]
    goals = [dict(title=line(row['title'])[:18], text=line(row['text'])[:70]) for row in value['goals']]
    # 先丢掉一个字都没写的，再数够不够条数。
    return dict(headline=headline, changes=[row for row in changes if row['title'] or row['text']][:5], good=lines(value['good'],3,40),
                fix=[row for row in fix if any(row.values())][:3], goals=[row for row in goals if any(row.values())][:3],
                eat=lines(value['eat'],3,60), next_test=line(value['next_test'])[:60], unsure=lines(value['unsure'],2,50))

# agy 会给出绝对时刻、Retry-After 秒数，或「2h15m」一类的等待时间。
RESET_CUE = re.compile(r'retry[-_ ]?(?:after|delay)|reset|retry|available|recover|again|wait', re.I)
DURATION_PART = re.compile(r'([0-9]{1,7}(?:\.[0-9]+)?)\s*(weeks?|w|days?|d|hours?|hrs?|h|minutes?|mins?|ms|m|seconds?|secs?|s)(?![a-z])', re.I)

def reset_time(detail, now):
    # 同时报短暂退避和额度恢复时刻时，等额度真正恢复。
    for cue in sorted(RESET_CUE.finditer(detail), key=lambda m: m[0].lower() not in ('reset', 'available', 'recover')):
        tail = detail[cue.end():cue.end()+120]
        retry_after = re.sub(r'[-_ ]', '', cue[0].lower()) == 'retryafter'
        if retry_after:
            http_date = re.search(r'[A-Za-z]{3}, [0-9]{1,2} [A-Za-z]{3} [0-9]{4} [0-9:]{8} GMT', tail)
            if http_date:
                from email.utils import parsedate_to_datetime
                with suppress(ValueError, OverflowError, OSError):
                    return max(now+1, parsedate_to_datetime(http_date[0]).timestamp())
        value = re.sub(r'^[^0-9\n]{0,40}', '', tail)
        stamp = re.match(r'[0-9]{4}-[0-9]{2}-[0-9]{2}[T ][0-9:]{5,8}(?:\.[0-9]+)?(?:Z|[+-][0-9]{2}:[0-9]{2})', value)
        if stamp:
            with suppress(ValueError, OverflowError, OSError):
                # Python 3.9 只接受三位或六位小数，Google 的时间戳可以有九位。
                iso = re.sub(r'\.([0-9]+)', lambda m: '.' + m[1][:6].ljust(6,'0'), stamp[0])
                return max(now+1, datetime.fromisoformat(iso.replace('Z', '+00:00')).timestamp())
        epoch = re.match(r'([0-9]{13}|[0-9]{10})(?![0-9a-z])', value, re.I)
        if cue[0].lower() == 'reset' and epoch:
            return max(now+1, int(epoch[0]) / (1000 if len(epoch[0]) == 13 else 1))
        delay = None
        for _ in range(5):
            part = DURATION_PART.match(value)
            if not part:
                break
            unit = part[2].lower()
            factor = .001 if unit == 'ms' else {'w':604800, 'd':86400, 'h':3600, 'm':60, 's':1}[unit[0]]
            delay = (delay or 0) + float(part[1]) * factor
            value = re.sub(r'^[ ,]*(?:and\s+)?', '', value[part.end():])
        if delay is not None and delay <= 366*86400:
            return now + (delay or 1)
        if retry_after:
            number = re.match(r'[0-9]{1,7}\b', value)
            if number:
                return now + max(1, int(number[0]))
    return now + 3*3600

def all_quota_message(until):
    local = datetime.fromtimestamp(math.ceil(until/60)*60, timezone(timedelta(hours=8)))
    return f'AI 额度用完了，{local:%m月%d日 %H:%M}（北京时间）以后再试。'

def decoded(value):
    try:
        return json.loads(value)
    except (ValueError, RecursionError):
        return None

NETWORK_FAILURE = re.compile(
    r'\b(?:EAI_AGAIN|EAI_NONAME|ENOTFOUND|ENETUNREACH|EHOSTUNREACH|ECONNREFUSED|ECONNRESET|ENETDOWN)\b|'
    r"no such host|temporary failure in name resolution|name or service not known|(?:could not|couldn't|failed to|unable to) resolve host|"
    r'DNS (?:lookup|resolution) fail(?:ed|ure)|network (?:is )?(?:unreachable|down|offline|unavailable)|no (?:internet|network) connection|'
    r'no route to host|connection (?:refused|reset by peer|timed out)|failed to connect to|TLS handshake timeout|'
    r'\bdial (?:tcp|udp)[46]?\b[^\n]{0,200}(?:lookup|i/o timeout|permission denied|operation not permitted)',
    re.I)

def result(code, envelope, detail, clip_end, now, kind='move'):
    if code or not isinstance(envelope, dict) or envelope.get('status') != 'SUCCESS':
        if isinstance(envelope, dict):
            detail += '\n' + json.dumps({k:v for k,v in envelope.items() if k not in ('usage','conversation_id')},
                                        ensure_ascii=False)
        # agy 连不上网时也会写 not logged in，先看有没有具体的连接错误。
        if NETWORK_FAILURE.search(detail):
            raise AnalysisError('服务器这会儿连不上 AI，请稍后再试。', False)
        if re.search(r'invalid_grant|no stored token|\b401\s+unauthorized\b|'
                     r'\b(?:HTTP(?:/[0-9.]+)?|(?:error[_-]?)?code|status(?:[ _-]?code)?)["\s:=]+401\b', detail, re.I):
            raise AnalysisError('AI 还没登录，请在服务器上重新登录 agy。', False)
        if re.search(r'\b429\b|resource[_ ]exhausted|quota (?:exceeded|exhausted)|exhausted (?:your )?quota|rate.limit', detail, re.I):
            raise QuotaError(reset_time(detail, now))
        if re.search(r'\b401\b|unauthenticated|not authenticated|authentication required|not (?:logged|signed) in|'
                     r'login required|please log ?in|agy login|sign in', detail, re.I):
            raise AnalysisError('AI 没登录或连不上网，请到服务器上看一下。', False)
    else:
        pending = [envelope]
        for value in pending:
            if isinstance(value, str):
                # 不用正则去围栏：碰上几万个空行会来回试，整个服务跟着停住。
                value = value.strip()
                if value.startswith('```'):
                    value = value[7 if value[3:7].lower() == 'json' else 3:]
                if value.endswith('```'):
                    value = value[:-3]
                value = decoded(value.strip())
            if isinstance(value, dict):
                with suppress(ValueError, TypeError, KeyError, OverflowError):
                    if kind in ('body', 'advice'):
                        return checked_body(value) if kind == 'body' else checked_advice(value)
                    public = checked(value, RULES, clip_end)
                    del public['measures'], public['checks']
                    return public
                pending.extend(value[k] for k in ('structured_output','structuredOutput','structured_response',
                               'structured','result','output','data','response') if k in value)
    raise AnalysisError()

def save(path, value, *, indent=None):
    tmp = path.with_suffix('.tmp')
    with tmp.open('w', encoding='utf-8') as f:
        json.dump(value, f, ensure_ascii=False, allow_nan=False, indent=indent)
        f.flush()
        os.fsync(f.fileno())
    tmp.replace(path)
    sync_dir(path.parent)

def sync_dir(directory):
    fd = os.open(directory, os.O_RDONLY)
    try:
        os.fsync(fd)
    finally:
        os.close(fd)

def session_files(marker):
    dirs = [marker.parent/'conversations', marker.parent/'brain']
    view = Path.home()/'.gemini/antigravity-cli'
    # 核实当前进程确实在专用挂载里，避免普通终端误清个人会话。
    if (any(d.is_symlink() or not d.samefile(view/d.name) for d in dirs) or
            not dirs[1].samefile(view.parent/'antigravity/brain')):
        raise OSError('会话目录没有隔离')
    return {p:p.name.partition('.')[0] for d in dirs for p in d.iterdir()}

def sweep():
    """agy 会另开一个会话跑后台更新，按进程组收不到它，只能照服务自己的 cgroup 名单收。"""
    try:
        own = CGROUP[0].read_text().strip().rpartition('::')[2]
        if not own.endswith('/gymlog-coach.service'):
            return  # 在终端里手动跑时，同组的是别人的程序
        for _ in range(100):
            left = False
            for pid in map(int, (CGROUP[1]/own[1:]/'cgroup.procs').read_text().split()):
                if pid not in (0, os.getpid()):
                    with suppress(ProcessLookupError):
                        os.kill(pid, signal.SIGKILL)
                        left = True
            if not left:
                return
            time.sleep(.02)
    except OSError:
        pass  # macOS 没有 cgroup

def reap(cfg, marker):
    if not marker.exists():
        return
    ticket = json.loads(marker.read_text())
    before, first = set(ticket['before']), ticket.get('id')
    ids = {cid for cid in session_files(marker).values() if valid_id(cid) and cid not in before}
    if not ids and valid_id(first) and first not in before:
        ids.add(first)  # agy 有时已给编号，会话文件却不在了。
    cleaned = True
    for cid in sorted(ids, key=lambda cid: cid != first):
        cmd = [cfg['agy'], 'conversations', 'clean', '--yes', cid]
        cwd = Path(ticket['cwd'])
        try:
            reply = subprocess.run(cmd, cwd=cwd if cwd.is_dir() else marker.parent, stdin=subprocess.DEVNULL,
                                   stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, timeout=15)
            cleaned = not reply.returncode or f'conversation "{cid}" not found'.encode() in reply.stderr
        except (OSError, subprocess.SubprocessError):
            cleaned = False
        if not cleaned:
            break  # agy 升级后可能换了写法，再试也一样。画面都在下面这几份文件里，直接删。
    sweep()
    for path, owner in session_files(marker).items():
        if owner in before:
            continue
        if path.is_dir() and not path.is_symlink():
            shutil.rmtree(path)
        else:
            path.unlink(missing_ok=True)
    marker.unlink()
    if not cleaned:
        print('agy 没能清理会话，已直接删掉会话文件。', flush=True)

def run(args, directory, cancel, deadline, out, err, stdin=None):
    with open(stdin or os.devnull, 'rb') as source, subprocess.Popen(
            args, cwd=directory, start_new_session=True, stdin=source, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
            env=dict(os.environ, TMPDIR=str(directory.parent))) as proc:
        try:
            pipes = {proc.stdout:out, proc.stderr:err}
            while pipes or proc.poll() is None:
                if cancel.is_set() or time.monotonic() >= deadline:
                    raise AnalysisError('slow')
                if proc.poll() is not None:
                    sweep()  # 它交完卷走了，留下的进程还占着输出管道。不收掉就会等到超时，把结论丢了
                for pipe in select.select(list(pipes), [], [], .05)[0]:
                    data = os.read(pipe.fileno(), 16384)
                    pipes[pipe].extend(data)
                    if not data:
                        del pipes[pipe]
                if stdin:
                    # 这时 agy 一行报一件事，结论在最后一行。前面的收到就丢，写得再碎也不会超出下面的上限。
                    del out[:out.rfind(b'\n', 0, -1)+1]
                if len(out) + len(err) > 131072:
                    raise AnalysisError()
            return proc.wait()
        finally:
            with suppress(ProcessLookupError):
                os.killpg(proc.pid, signal.SIGKILL)
            sweep()

def session_settings():
    """他在自己的 agy 里点过的“总是允许”不能带进来，图里的话会借它去读令牌和登录凭据。"""
    secret = [p for p in (os.environ.get('CREDENTIALS_DIRECTORY'), Path.home()/'.gemini') if p]
    deny = ['command(*)', 'unsandboxed(*)', 'write_file(*)', 'mcp(*)', 'read_url(*)', 'search_web(*)']
    # 空的 allow 会顶掉个人那份。真要是哪天改成合并，deny 里的两处目录还挡得住。
    return json.dumps({'permissions': {'allow': [], 'deny': deny + [f'read_file({p})' for p in secret]},
                       'allowNonWorkspaceAccess': False, 'toolPermission': 'request-review'})

class ModelQuotas:
    def __init__(self, path, clock=time.time):
        self.path, self.clock = path, clock
        self.until = json.loads(path.read_text()) if path.exists() else {}

    def blocked_until(self, models):
        earliest = min(self.until.get(model, 0) for model in models)
        return earliest if earliest > self.clock() else 0

    def remember(self, model, until):
        now = self.clock()
        self.until = {name:end for name,end in self.until.items() if end > now}
        self.until[model] = until
        save(self.path, self.until)

def reply(out, stdin):
    value = decoded(out)
    return value.get('result') if stdin and isinstance(value, dict) else value

def prompt_for(model, kind, fields, directory):
    if kind == 'body':
        return prompt_body(fields, directory)
    # agy 里只有 Gemini 打得开视频，Claude 会报不支持
    return prompt_move(fields, directory, kind == 'video' and model.startswith('gemini-'))

def analyze(cfg, fields, directory, marker, cancel, ready, quotas):
    kind = fields.get('kind', 'move')
    cfg = for_kind(cfg, kind)
    end = time.monotonic() + cfg['total_seconds']
    models = cfg['models']
    if kind == 'advice':
        # Linux 上一个参数最多 128 KiB，四万字的材料可能放不下，从标准输入给。
        stdin, form = directory.parent/'stdin.json', 'stream-json'
        save(stdin, {'event':'user', 'message':{'role':'user', 'content':prompt_advice(fields)}})
    else:
        stdin, form = None, 'json'
    last_error = None
    for model in models:
        if quotas.blocked_until([model]):
            continue
        while not cancel.is_set() and time.monotonic() < end and not ready():
            cancel.wait(min(cfg['memory_poll_seconds'], max(0, end - time.monotonic())))
        if cancel.is_set() or time.monotonic() >= end:
            raise AnalysisError('slow')
        ticket = {'cwd': str(directory), 'before': sorted(set(session_files(marker).values()))}
        save(marker, ticket)
        out, err = bytearray(), bytearray()
        try:
            start = time.monotonic()
            deadline = min(end, start + cfg['model_timeouts'][model])
            if cancel.is_set() or deadline <= start:
                raise AnalysisError('slow', False)
            text = '' if stdin else prompt_for(model, kind, fields, directory)
            args = [cfg['agy'], '-p', text, '--model', model, '--sandbox', '--disable-slash-commands', '--settings', session_settings(),
                    '--no-server', '--log-file', os.devnull, '--print-timeout', f"{max(1,int((deadline-start)*1000))}ms",
                    '--output-format', form, '--json-schema', str(SCHEMAS[kind]), *(['--input-format', form] if stdin else [])]
            code = run(args, directory, cancel, deadline, out, err, stdin)
            envelope = reply(out, stdin)
            # 报告写到一半断了，out 里剩的是半句话，不能拿去认是不是没额度了。
            detail = err if stdin or isinstance(envelope, dict) else out+b'\n'+err
            return result(code, envelope, detail.decode('utf-8','replace'), fields.get('duration'), quotas.clock(), kind)
        except QuotaError as e:
            quotas.remember(model, e.args[0])
        except AnalysisError as e:
            if not e.retry or cancel.is_set():
                raise
            last_error = str(e)
        finally:
            envelope = reply(out, stdin)
            if isinstance(envelope, dict) and valid_id(envelope.get('conversation_id')):
                save(marker, dict(ticket, id=envelope['conversation_id'].lower()))
            reap(cfg, marker)
    earliest = quotas.blocked_until(models)
    if earliest:
        raise AnalysisError(all_quota_message(earliest), False)
    raise AnalysisError(last_error or '已有模型到了恢复时间，请重新提交。', False)
