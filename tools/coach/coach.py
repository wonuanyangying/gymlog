import argparse
import base64
import fcntl
import hashlib, hmac
import ipaddress
import json
import os
import re
import signal
import socket, socketserver, ssl
import subprocess
import sys
import tempfile
import threading, time
from contextlib import closing, suppress
from http import HTTPStatus
from pathlib import Path
from analysis import SCHEMAS, load_config, seconds, valid_id
from jobs import INLINE_UPLOAD, Jobs, RequestError

DEFAULTS = Path(__file__).with_name('config.json')
MAX_BODY, MAX_JPEG, MAX_VIDEO, MAX_MATERIAL = 8*1024*1024, 1024*1024, 5*1024*1024, 40000
ERRORS = {400:'提交的内容有误，请重新选择画面。', 413:'画面太大了，请减少张数或缩小图片。',
          429:'前面排满了，请稍后再提交。', 503:'服务器暂时忙不过来，请稍后再试。'}
ERRORS_BY_KIND = {'body': {400:'提交的内容有误，请重新拍一张体测单。', 413:'照片太大了，请缩小后再发。'},
                  'advice': {400:'提交的材料有误，请再试一次。'}}

def require(ok, status=400):
    if not ok:
        raise RequestError(status)

def picture(encoded, limit, head, tail=b''):
    """解开一张图或一段视频。先看大小再解，太大的不占内存。"""
    require(isinstance(encoded, str))
    require(len(encoded) <= 4*((limit+2)//3), 413)
    data = base64.b64decode(encoded, validate=True)
    require(len(data) <= limit, 413)
    require(re.match(head, data, re.S) and data.endswith(tail))
    return data

def words(s, limit):
    require(isinstance(s, str) and len(s) <= limit and not re.search(r'[\x00-\x08\x0b\x0c\x0e-\x1f\x7f\ud800-\udfff]', s))

def upload(raw, mode, directory):
    require(len(raw) <= MAX_BODY, 413)
    # base64 里没有这些符号。避免畸形的大数组在解码时变成几百万个 Python 对象。
    marks = sum(raw.count(mark) for mark in (b'{', b'[', b','))
    require(marks <= 8192 + MAX_MATERIAL)
    data = json.loads(raw.decode('utf-8'))
    del raw
    require(isinstance(data, dict) and valid_id(data.get('id')))
    data['id'] = data['id'].lower()
    kind = data.setdefault('kind', 'move')
    require(isinstance(kind, str) and kind in SCHEMAS)
    try:
        require(marks <= 8192 or kind == 'advice')  # 只有材料里会有这么多标点
        unpack(data, mode, directory)
    except (RequestError, ValueError, OverflowError) as exc:
        # 带上是哪种活，回话时才不会叫发体测单的人去“选择画面”。
        raise RequestError(exc.args[0] if isinstance(exc, RequestError) else 400, kind) from None
    return data

def unpack(data, mode, directory):
    kind = data['kind']
    if kind == 'advice':
        words(data.get('material'), MAX_MATERIAL)
        require(data['material'].strip() and data.keys() == {'id','kind','material'})
        return
    frames = data.pop('frames', None)
    require(isinstance(frames, list) and 1 <= len(frames) <= (4 if kind == 'body' else 60))
    if kind == 'video':
        require('duration' in data)  # 每秒看几张、哪些时刻算越界，都照它来
        (directory/'clip.mp4').write_bytes(picture(data.pop('video', None), MAX_VIDEO, rb'.{4}ftyp'))
    if kind == 'body':
        require(data.keys() == {'id','kind'})
    else:
        data.setdefault('note', '')
        for k, limit in [('move', 200), ('guide', 4000), ('note', 200)]:
            words(data.get(k), limit)
        grid = data.get('grid', 'single')
        require('grid' not in data or isinstance(grid, str) and re.fullmatch(r'[1-4]x[1-6]', grid))
        require(mode in ('auto', grid) and data['move'].strip()
                and data.keys() <= {'id','kind','move','guide','note','grid','duration'})
    previous = -1
    for n, frame in enumerate(frames, 1):
        require(isinstance(frame, dict) and seconds(frame.get('t')) and frame['t'] > previous and (kind != 'body' or frame['t'] == n-1))
        previous = frame['t']
        (directory/f'{n:02d}_{previous}s.jpg').write_bytes(picture(frame.pop('jpg', None), MAX_JPEG, rb'\xff\xd8', b'\xff\xd9'))
    if kind != 'body':
        duration = data.setdefault('duration', previous)
        require(seconds(duration) and duration >= previous)

def read(conn, n, end, idle=float('inf')):
    left = min(end - time.monotonic(), idle)
    if left <= 0:
        raise TimeoutError()
    conn.settimeout(left)
    data = conn.recv(n)
    if not data:
        raise EOFError()
    return data

def body_chunks(conn, size, end, idle):
    # 手机断线时不会打招呼。网慢可以多等，一点动静都没有就让开，它重发的那条还在后面等着。
    while size:
        chunk = read(conn, min(65536, size), end, idle)
        size -= len(chunk)
        yield chunk

def receive_frames(conn, size, end, idle, mode, directory):
    chunks = body_chunks(conn, size, end, idle)
    if size <= INLINE_UPLOAD:
        return upload(b''.join(chunks), mode, directory)
    # 大包整份解析。子进程退出后连 Python 留作复用的内存也还给系统。
    with tempfile.TemporaryFile(dir=directory.parent) as body:
        for chunk in chunks:
            body.write(chunk)
        body.seek(0)
        try:
            parsed = subprocess.run([sys.executable, '-B', __file__, '--decode-upload', mode, str(directory)],
                                    stdin=body, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                                    check=True, timeout=max(0, end-time.monotonic()))
        except subprocess.SubprocessError:
            raise RequestError(503) from None
    fields = json.loads(parsed.stdout)
    if 'error' in fields:
        raise RequestError(*fields['error'])
    return fields

def origin(address):
    """同一户的 IPv6 有一整段 /64 可以换着用，只算一家。::ffff: 开头的其实是 IPv4。"""
    ip = ipaddress.ip_address(address.partition('%')[0])
    return ip if ip.version == 4 else ip.ipv4_mapped or int(ip) >> 64

class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True

    def __init__(self, cfg, secrets, jobs):
        self.cfg, self.jobs = cfg, jobs
        self.lock, self.busy = threading.Lock(), []  # 每条占着的连接记一次来源
        self.tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        self.tls.minimum_version = ssl.TLSVersion.TLSv1_2
        self.tls.load_cert_chain(secrets/'cert.pem', secrets/'key.pem')
        token = (secrets/'token').read_bytes().strip()
        if not token:
            raise ValueError('令牌为空')
        self.auth = hashlib.sha256(b'Bearer '+token).digest()
        if ':' in cfg['listen']:
            self.address_family = socket.AF_INET6
        super().__init__((cfg['listen'], cfg['port']), None)

    def process_request(self, sock, addr):
        source = origin(addr[0])
        with self.lock:
            # 陌生人连上什么都不发，也只占得掉他自己那几条，机主照样进得来。
            full = (len(self.busy) >= self.cfg['max_connections'] or
                    self.busy.count(source) >= self.cfg['max_connections_per_ip'])
            if not full:
                self.busy.append(source)
        if full:
            return self.shutdown_request(sock)
        try:
            super().process_request(sock, addr)
        except BaseException:
            self.leave(addr)  # 线程没起来，finish_request 不会跑
            raise

    def leave(self, addr):
        with self.lock:
            self.busy.remove(origin(addr[0]))

    def finish_request(self, sock, addr):
        try:
            sock.settimeout(self.cfg['handshake_seconds'])
            with self.tls.wrap_socket(sock, server_side=True) as conn:
                try:
                    status, data = self.route(conn)
                except RequestError as e:
                    status, kind = (*e.args, 'move')[:2]
                    data = {'error': ERRORS_BY_KIND.get(kind, {}).get(status, ERRORS[status])} if status in ERRORS else None
                body = json.dumps(data, ensure_ascii=False).encode() if data is not None else b''
                headers = f'HTTP/1.1 {status} {HTTPStatus(status).phrase}\r\nConnection: close\r\nCache-Control: no-store\r\n'
                if status != 204:
                    headers += f'Content-Length: {len(body)}\r\n'
                if body:
                    headers += 'Content-Type: application/json; charset=utf-8\r\n'
                conn.settimeout(self.cfg['header_seconds'])
                conn.sendall((headers+'\r\n').encode()+body)
                if status in ERRORS:
                    # 客户端可能刚发完正文。留时间送达错误回复，避免直接关连接造成复位。
                    conn.settimeout(.25)
                    with suppress(OSError):
                        conn.unwrap().close()
        except (OSError, EOFError):
            pass
        finally:
            self.leave(addr)

    def route(self, conn):
        end = time.monotonic()+self.cfg['header_seconds']
        buf = bytearray()
        while not buf.endswith(b'\r\n\r\n'):
            require(len(buf) < 8192, 401)
            buf.extend(read(conn, 1, end))
        first, *lines = bytes(buf[:-4]).split(b'\r\n')
        headers = {}
        for line in lines:
            name, sep, value = line.partition(b':')
            headers.setdefault(name.lower(), []).append(value.strip() if sep else b'')
        auth = headers.get(b'authorization', [])
        require(len(auth) == 1 and hmac.compare_digest(hashlib.sha256(auth[0]).digest(), self.auth), 401)
        try:
            method, path, version = first.split()
            require(version in (b'HTTP/1.0', b'HTTP/1.1'))
            if method == b'GET' and path == b'/v1/ping':
                return 200, dict(ok=True, version=1, waiting=len(self.jobs.pending))
            if method == b'POST' and path == b'/v1/looks':
                size, = headers.get(b'content-length', [])
                require(b'transfer-encoding' not in headers and size.isdigit())
                size = size.lstrip(b'0') or b'0'
                require(len(size) <= 7 and int(size) <= MAX_BODY, 413)
                return self.post(conn, int(size), headers.get(b'expect', [b''])[0].lower() == b'100-continue')
            key = path[10:].decode('ascii', 'replace').lower()
            if path.startswith(b'/v1/looks/') and valid_id(key) and method in (b'GET', b'DELETE'):
                return (200, self.jobs.reply(key, True)) if method == b'GET' else (204, self.jobs.delete(key))
            raise RequestError(404)
        except (ValueError, OverflowError, RecursionError, EOFError, OSError) as e:
            raise RequestError(503 if isinstance(e, OSError) else 400) from None

    def post(self, conn, size, expect):
        end = time.monotonic() + self.cfg['body_seconds']
        with self.jobs.receiving(size, end):
            try:
                if expect:
                    conn.sendall(b'HTTP/1.1 100 Continue\r\n\r\n')
                with tempfile.TemporaryDirectory(dir=self.jobs.work) as tmp:
                    frames = Path(tmp)/'frames'
                    frames.mkdir()
                    fields = receive_frames(conn, size, end, self.cfg['idle_seconds'], self.cfg['frame_mode'], frames)
                    return 202, self.jobs.submit(fields, frames)
            except RequestError as exc:
                why = exc.args
            except (ValueError, OverflowError, RecursionError, EOFError, OSError) as exc:
                why = (503 if isinstance(exc, OSError) else 400,)
            # 原异常的调用栈可能还拿着整份 JSON，离开上传区以前释放它。
            raise RequestError(*why)

    def handle_error(self, request, client_address):
        print('有一条连接处理失败。', flush=True)

    def service_actions(self):
        if not self.jobs.worker.is_alive():
            raise RuntimeError('分析中断')
        self.jobs.expire()

if __name__ == '__main__':
    if sys.argv[1:2] == ['--decode-upload']:
        try:
            reply = upload(sys.stdin.buffer.read(MAX_BODY+1), sys.argv[2], Path(sys.argv[3]))
        except RequestError as exc:
            reply = {'error': exc.args}
        except (ValueError, OverflowError, RecursionError):
            reply = {'error': [400]}
        print(json.dumps(reply))
        sys.exit(0)
    p = argparse.ArgumentParser()
    p.add_argument('--secrets', type=Path, default=os.environ.get('CREDENTIALS_DIRECTORY'))
    p.add_argument('--config', type=Path)
    p.add_argument('--state', type=Path, default=Path('/var/lib/gymlog-coach'))
    args = p.parse_args()
    cfg = load_config(args.config or args.secrets/'config.json')
    limits = [v for k,v in cfg.items() if k.endswith('_seconds') or k == 'min_available_mib']
    if not (all(type(v) in (int,float) and 0 < v < float('inf') for v in limits) and cfg['result_ttl_seconds'] <= 86400
            and all(type(cfg[k]) is int and 1 <= cfg[k] <= 32 for k in ('max_connections', 'max_connections_per_ip'))):
        p.error('请检查保留时间和连接数')
    os.umask(0o077)
    args.state.mkdir(parents=True, exist_ok=True)
    with (args.state/'service.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        with closing(Jobs(args.state, cfg)) as jobs, Server(cfg, args.secrets, jobs) as server, suppress(KeyboardInterrupt):
            signal.signal(signal.SIGTERM, signal.default_int_handler)
            server.serve_forever(.25)
