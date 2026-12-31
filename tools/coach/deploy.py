"""安装时生成配置，再用手机会填的地址核验证书。"""
import hashlib, json, secrets
import http.client, ipaddress, socket, ssl
import pwd, subprocess, sys, tempfile, time
from contextlib import suppress
from pathlib import Path
from analysis import load_config, save
from urllib.request import ProxyHandler, Request, build_opener

HERE = Path(__file__).resolve().parent
STATE = Path('/var/lib/gymlog-coach')

def ip(text):
    try:
        return str(ipaddress.ip_address(text.strip()))
    except ValueError:
        return ''

def cloud_ip():
    url = 'http://metadata.google.internal/computeMetadata/v1/instance/network-interfaces/0/access-configs/0/external-ip'
    with suppress(OSError, ValueError, http.client.HTTPException):
        with build_opener(ProxyHandler({})).open(Request(url, headers={'Metadata-Flavor':'Google'}), timeout=2) as reply:
            return ip(reply.read(128).decode())
    return ''

def setup(etc, user, agy, host, port):
    address, config, store = etc/'address', etc/'config.json', etc/'secrets'
    if not host:
        host = address.read_text().strip() if address.exists() else ''
        # 云机器重启会换公网 IP，记下的可能早就不是它了。域名是他自己定的，照用。
        if not host or ip(host):
            host = cloud_ip() or host
    host = host.strip().strip('[]')
    if not ip(host) and not all(p.replace('-','').isalnum() for p in host.split('.')):
        sys.exit('请填写公网 IP 或域名')
    san = 'IP:'+ip(host) if ip(host) else 'DNS:'+host
    cfg = load_config(config if config.exists() else None, installing=True)
    cfg.update(agy=agy, port=int(port or cfg['port']))
    if not 1024 <= cfg['port'] <= 65535:
        sys.exit('请选择 1024 到 65535 之间的空闲端口')
    if ':' in host and cfg['listen'] == '0.0.0.0':
        cfg['listen'] = '::'
    if not store.exists():
        with tempfile.TemporaryDirectory(dir=etc) as tmp:
            stage = Path(tmp)/'secrets'
            stage.mkdir(mode=0o700)
            subprocess.run(['openssl','req','-x509','-newkey','rsa:2048','-sha256','-nodes','-days','3650','-subj','/CN=GymLog Coach',
                            '-addext','subjectAltName='+san+',IP:127.0.0.1,IP:::1','-keyout',stage/'key.pem','-out',stage/'cert.pem'],
                           check=True, stderr=subprocess.DEVNULL)
            (stage/'token').write_text(secrets.token_urlsafe(32))
            stage.rename(store)
    account = pwd.getpwnam(user)
    home = Path(account.pw_dir)
    binds = [(home/'.gemini',), *((p,) for p in (home/'.config/antigravity',home/'.cache') if p.is_dir())]
    for name, dest in [('conversations','antigravity-cli/conversations'), ('brain','antigravity-cli/brain'), ('brain','antigravity/brain')]:
        binds.append((STATE/name, home/'.gemini'/dest))
    # 冒号要留在引号外面：整个包起来，systemd 就把“来源:去处”当成一个路径
    quote = lambda path: json.dumps(str(path).replace('%','%%'), ensure_ascii=False)
    unit = (HERE/'coach.service').read_text().replace('@USER@',str(account.pw_uid)).replace('@AGY@',quote(agy))
    (etc/'coach.service').write_text(unit.replace('@BINDS@',' '.join(':'.join(map(quote,b)) for b in binds)))
    save(config, cfg, indent=2)
    return host

def check(etc, host):
    cfg = json.loads((etc/'config.json').read_text())
    cert, token = etc/'secrets/cert.pem', (etc/'secrets/token').read_text().strip()
    ctx = ssl.create_default_context(cafile=str(cert))
    ctx.check_hostname = False  # 手机只认指纹。公网 IP 换了，证书里还写着旧的，它照样能连
    addr = {'::':'::1','0.0.0.0':'127.0.0.1'}.get(cfg['listen'],cfg['listen'])
    for _ in range(20):
        try:
            with socket.create_connection((addr,cfg['port']),2) as raw, ctx.wrap_socket(raw) as conn:
                peer = conn.getpeercert(True)
                conn.sendall(f'GET /v1/ping HTTP/1.0\r\nAuthorization: Bearer {token}\r\n\r\n'.encode())
                reply = http.client.HTTPResponse(conn)
                reply.begin()
                if reply.status == 200 and json.load(reply)['ok'] and peer == ssl.PEM_cert_to_DER_cert(cert.read_text()):
                    (etc/'address').write_text(host)
                    url = f"https://{'['+host+']' if ':' in host else host}:{cfg['port']}"
                    return f"地址：{url}\n令牌：{token}\n证书指纹（SHA-256）：{hashlib.sha256(peer).hexdigest()}"
        except (OSError, ValueError, http.client.HTTPException):
            time.sleep(.25)
    sys.exit('HTTPS 自检失败，请看服务日志：sudo journalctl -u gymlog-coach -n 50')

if __name__ == '__main__':
    cmd, etc, *args = sys.argv[1:]
    action = {'setup':setup, 'check':check}[cmd]
    print(action(Path(etc), *args))
