#!/usr/bin/env python3
"""只在本机模拟接口，收到的画面不会写入文件。"""
import argparse
import base64
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import ssl
import subprocess
from tempfile import TemporaryDirectory
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from uuid import UUID

MAX_IMAGE = 1024 * 1024
MAX_BODY = 8 * 1024 * 1024
INLINE, WAIT = 64 * 1024, 60

CASES = ("normal", "clean", "unclear", "wrong", "queue", "failed", "slow", "full", "quota")
BY_NOTE = dict(zip(("正常", "没问题", "看不清", "不是这个动作", "排队", "失败", "很慢", "排满了", "额度用完"), CASES))


def result(case, last=11.75):
    report = dict(seen="full", same_move=True, other="", reps=2, summary="整体挺稳，但蹲到底时膝盖会往里夹。",
                  good=["脚跟一直踩实了", "两下的下蹲节奏都很稳"], unsure=["正面看不出后背有没有弓"],
                  film="下次把手机放到正侧面，和腰一样高。",
                  fix=[dict(title="膝盖往里夹", when=3.25, what="蹲到最低时，两个膝盖比两只脚窄，每一下都这样。",
                            how="下蹲和站起时，一直把膝盖往脚尖方向撑开。", level="must"),
                       dict(title="站直再开始下一下", when=5.5, what="第二下还没站直就又往下蹲了。",
                            how="每次站直停一下，吸好气再蹲。", level="better")])
    if case == "clean":
        report.update(summary="这两次做得很稳。", fix=[])
    elif case == "unclear":
        report.update(seen="no", reps=0, summary="画面看不清。", good=[], fix=[],
                      unsure=["器械挡住了下半身。"], film="把手机移到器械旁边，确认脚也在画面里。")
    elif case == "wrong":
        report.update(same_move=False, other="另一个动作", summary="拍到的动作和选的不一样。", reps=0, good=[], fix=[], unsure=[], film="先核对动作名称，再拍两三下。")
    # 最后一张宫格可能没填满，只引用确实收到过的时刻。短片也能点开两条意见的原图。
    for fix, latest in zip(report["fix"], (max(0, last - .25), last)):
        fix["when"] = min(fix["when"], latest)
    return report


def valid_id(value):
    try:
        return isinstance(value, str) and str(UUID(value)) == value
    except ValueError:
        return False


class ImageTooLarge(Exception):
    pass


def valid_request(body):
    if not isinstance(body, dict) or not valid_id(body.get("id")):
        return False
    if not all(isinstance(body.get(k), str) for k in ("move", "guide", "note")):
        return False
    grid = body.get("grid")
    frames = body.get("frames")
    if (not body["move"] or len(body["guide"]) > 4000 or len(body["note"]) > 200
            or not isinstance(frames, list) or not 1 <= len(frames) <= (6 if grid is not None else 48)):
        return False
    try:
        cells = 1
        if grid is not None:
            if not isinstance(grid, str) or not re.fullmatch(r"[1-9][0-9]*x[1-9][0-9]*", grid):
                return False
            columns, rows = map(int, grid.split("x"))
            cells = columns * rows
        for i, frame in enumerate(frames):
            if type(frame["t"]) not in (int, float) or frame["t"] * 4 != i * cells:
                return False
            encoded = frame["jpg"]
            if not isinstance(encoded, str):
                return False
            if len(encoded) > (MAX_IMAGE + 2) // 3 * 4:
                raise ImageTooLarge
            jpg = base64.b64decode(encoded, validate=True)
            if len(jpg) > MAX_IMAGE:
                raise ImageTooLarge
            if not jpg.startswith(b"\xff\xd8") or not jpg.endswith(b"\xff\xd9"):
                return False
    except (ValueError, KeyError, TypeError):
        return False
    return True


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, status, body=None):
        raw = json.dumps(body, ensure_ascii=False).encode() if body is not None else b""
        self.send_response(status)
        if raw:
            self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        if raw:
            self.wfile.write(raw)

    def authorized(self):
        given = self.headers.get("Authorization", "").encode()
        if hmac.compare_digest(given, self.server.authorization):
            return True
        self.reply(401, {"error": "令牌没对上，请核对配置。"})
        return False

    def job_id(self):
        prefix = "/v1/looks/"
        value = self.path[len(prefix):]
        return value if self.path.startswith(prefix) and valid_id(value) else None

    def answer(self, job):
        start, scenario, last = self.server.jobs[job]
        age = int(time.monotonic() - start)
        waiting = 20 if scenario == "queue" else 2
        finish = 3600 if scenario == "slow" else waiting + 5
        body = dict(id=job, seconds=age, ahead=0)
        if age < waiting:
            body.update(state="waiting", ahead=3 if scenario == "queue" else 0)
        elif age < finish:
            body.update(state="looking")
        elif scenario == "failed":
            body.update(state="failed", error="这次分析中断了，请重新选一段。")
        else:
            body.update(state="done", result=result(scenario, last))
        return body

    def my_turn(self, size):
        """真服务看着一段时，内存只够它一个用，大包要等它看完才收。"""
        end = time.monotonic() + WAIT
        while size > INLINE:
            with self.server.lock:
                if all(self.answer(job)["state"] not in ("waiting", "looking") for job in self.server.jobs):
                    break
            if time.monotonic() >= end:
                return False
            time.sleep(.05)
        return True

    def do_POST(self):
        if not self.authorized():
            return
        if self.path != "/v1/looks":
            return self.reply(404)
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if not 1 <= size <= MAX_BODY:
                return self.reply(413, {"error": "画面太大了，请选一段短一点的视频。"})
            if not self.my_turn(size):
                return self.reply(503, {"error": "服务器暂时忙不过来，请稍后再试。"})
            body = json.loads(self.rfile.read(size))
            if not valid_request(body):
                return self.reply(400, {"error": "画面的格式不对，请重新选视频。"})
        except ImageTooLarge:
            return self.reply(413, {"error": "单张画面超过 1 MB，请缩小画面再发。"})
        except ValueError:
            return self.reply(400, {"error": "这次没有读到完整的画面，请再发一次。"})
        job = body["id"]
        scenario = BY_NOTE.get(body["note"], self.server.scenario)
        with self.server.lock:
            known = job in self.server.jobs
            if not known:
                if scenario in ("quota", "full"):
                    msg = "今天的额度用完了，明天再试。" if scenario == "quota" else "队列满了，过一会儿再发。"
                    return self.reply(429, {"error": msg})
                # app 最短发一秒（四帧）。单张模式则直接知道最后一帧的时间。
                last = max(.75 if body.get("grid") else 0, body["frames"][-1]["t"])
                self.server.jobs[job] = (time.monotonic(), scenario, last)
            body = self.answer(job) if known else dict(id=job, state="waiting", ahead=3 if scenario == "queue" else 0)
        self.reply(202, body)

    def do_GET(self):
        if not self.authorized():
            return
        with self.server.lock:
            if self.path == "/v1/ping":
                now = time.monotonic()
                waiting = sum(now - start < (20 if case == "queue" else 2) for start, case, _ in self.server.jobs.values())
                return self.reply(200, dict(ok=True, version=1, waiting=waiting))
            job = self.job_id()
            saved = self.server.jobs.get(job)
            if saved and time.monotonic() - saved[0] >= 86400:
                self.server.jobs.pop(job)
                saved = None
            body = self.answer(job) if saved else {"error": "这条分析已经删除或过期。"}
        self.reply(200 if saved else 404, body)

    def do_DELETE(self):
        if not self.authorized():
            return
        job = self.job_id()
        if not job:
            return self.reply(404)
        with self.server.lock:
            self.server.jobs.pop(job, None)
        self.reply(204)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=8743)
    parser.add_argument("--token", default=os.getenv("COACH_FAKE_TOKEN"))
    parser.add_argument("--case", choices=CASES, default="normal")
    parser.add_argument("--config-out", type=Path, help="把测试版配置写到新文件，默认在临时目录")
    args = parser.parse_args()
    token = args.token or secrets.token_urlsafe(24)
    if not token.isascii() or not all(33 <= ord(c) <= 126 for c in token):
        parser.error("令牌请用不含空格的可见 ASCII 字符")
    with TemporaryDirectory(prefix="coach-") as folder, ThreadingHTTPServer(("127.0.0.1", args.port), Handler) as server:
        directory = Path(folder)
        cert, key = directory / "cert.pem", directory / "key.pem"
        subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-sha256", "-nodes",
                        "-days", "2", "-subj", "/CN=localhost", "-keyout", str(key), "-out", str(cert)],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        tls.load_cert_chain(cert, key)
        server.socket = tls.wrap_socket(server.socket, server_side=True)
        server.authorization = ("Bearer " + token).encode()
        server.scenario, server.jobs, server.lock = args.case, {}, threading.Lock()
        pin = hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).hexdigest()
        props = args.config_out or directory / "debug.properties"
        with os.fdopen(os.open(props, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w") as out:
            out.write(f"gymlog.debug.coach=https://10.0.2.2:{server.server_port}\n")
            out.write("gymlog.debug.coachToken=" + token.replace("\\", "\\\\") + "\n")
            out.write(f"gymlog.debug.coachCert={pin}\n")
        print(f"测试服务已启动。把 {props} 里的三行加到 local.properties，再编译测试版。", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
