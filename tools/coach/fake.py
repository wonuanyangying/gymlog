#!/usr/bin/env python3
"""只在本机模拟接口，收到的画面和材料不会写入文件。"""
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
MAX_BODY, MAX_VIDEO = 8 * 1024 * 1024, 5 * 1024 * 1024
INLINE, WAIT = 64 * 1024, 60

CASES = ("normal", "clean", "unclear", "wrong", "queue", "failed", "slow", "full", "quota")
BY_NOTE = dict(zip(("正常", "没问题", "看不清", "不是这个动作", "排队", "失败", "很慢", "排满了", "额度用完"), CASES))
BAD = {"move": "画面的格式不对，请重新选视频。", "video": "视频的格式不对，请重新选一段。", "body": "照片的格式不对，请重新拍一张体测单。", "advice": "材料的格式不对，请再试一次。"}
FAILED = {"move": "这次分析中断了，请重新选一段。", "video": "这次分析中断了，请重新选一段。", "body": "这份体测单没读成，请再发一次。", "advice": "这份健身报告没写成，请再试一次。"}

# 编的一个人，不是谁的真数据。体重等于去脂体重加体脂肪，体脂率、BMI 也都对得上。
MEASURED = (("height", 181.0, "cm", 0, 0), ("weight", 82.6, "kg", 61.3, 82.9), ("muscle", 35.4, "kg", 31.0, 37.9),
            ("fat", 19.8, "kg", 8.6, 17.3), ("fat_percent", 24.0, "%", 10.0, 20.0), ("lean", 62.8, "kg", 52.7, 65.6),
            ("water", 46.1, "kg", 38.6, 47.2), ("bmi", 25.2, "", 18.5, 25.0), ("waist_hip", 0.91, "", 0.8, 0.9),
            ("basal", 1726, "kcal", 1652, 1938), ("visceral", 9, "级", 1, 9), ("score", 72, "分", 0, 0), ("kcal", 2400, "kcal", 0, 0),
            ("muscle_control", 1.6, "kg", 0, 0), ("fat_control", -7.1, "kg", 0, 0),
            ("left_arm_muscle", 3.21, "kg", 2.9, 3.94), ("left_arm_fat", 1.2, "kg", 0, 0), ("left_arm_fat_percent", 25.6, "%", 0, 0),
            ("right_arm_muscle", 3.35, "kg", 2.9, 3.94), ("right_arm_fat", 1.1, "kg", 0, 0), ("right_arm_fat_percent", 23.4, "%", 0, 0),
            ("trunk_muscle", 27.1, "kg", 24.9, 30.4), ("trunk_fat", 10.2, "kg", 0, 0), ("trunk_fat_percent", 26.3, "%", 0, 0),
            ("left_leg_muscle", 9.42, "kg", 8.98, 10.98), ("left_leg_fat", 3.0, "kg", 0, 0), ("left_leg_fat_percent", 23.1, "%", 0, 0),
            ("right_leg_muscle", 9.56, "kg", 8.98, 10.98), ("right_leg_fat", 2.9, "kg", 0, 0), ("right_leg_fat_percent", 22.4, "%", 0, 0))
ADVICE = dict(
    headline="这五周练得很稳，体脂率降了，腿可以再加一点。",
    changes=[dict(title="体脂率降了", text="从 25.3% 降到 24.0%，体脂肪少了 1.3 公斤。", trend="down", good=True),
             dict(title="骨骼肌没掉", text="从 35.3 公斤到 35.4 公斤，减脂的时候能保住就很好。", trend="flat", good=True),
             dict(title="卧推重了", text="从 30 公斤做 10 次，涨到 35 公斤做 10 次。", trend="up", good=True),
             dict(title="腿练得少了", text="前两周每周 2 次，后三周每周只有 1 次。", trend="down", good=False)],
    good=["五周里有四周练满了 4 次。", "每组重量都记了，看得出一直在涨。"],
    fix=[dict(title="腿每周补一次", why="这五周腿一共练了 7 次，背练了 11 次，腿跟不上了。",
              how="周五最后加 3 组腿举，每组 12 次，用做完还能再做两次的重量。"),
         dict(title="划船先别加重", why="加到 40 公斤以后，每组从 12 次掉到了 7 次。", how="退回 35 公斤，3 组都能做满 12 次了再加 2.5 公斤。")],
    goals=[dict(title="体脂率到 23%", text="四周后再测一次，降到 23% 左右就算做到。"), dict(title="腿每周练两次", text="四周一共 8 次，漏了一次下周补上。")],
    eat=["每顿吃一掌心大的肉或鱼，早饭加两个鸡蛋。", "练完一小时内吃正餐，饮料换成水。"],
    next_test="四周后找一天早上空腹去测，用同一台机器，前一天别练腿。",
    unsure=["材料里没有吃了什么，吃的方面只能说个大概。"])


def measured(variant):
    values = [dict(item=item, printed=f"{value}{unit}", value=value, low=low, high=high) for item, value, unit, low, high in MEASURED]
    report = dict(seen="full", is_report=True, date="2031-03-08", time="20:20", values=values, unsure=[], film="")
    if variant == "doubt":  # 两位数字读反了，去脂体重加体脂肪就不等于体重
        values[5].update(printed="68.2kg", value=68.2)
    elif variant == "missing":
        report.update(seen="partly", date="", time="", unsure=["右下角反光，两条腿的数看不清。", "日期被手指挡住了。"],
                      film="把纸放平，换个不反光的地方再拍。",
                      values=[v for v in values if v["item"] not in ("waist_hip", "visceral", "kcal") and "_leg_" not in v["item"]])
    elif variant == "wrong":
        report.update(seen="no", is_report=False, date="", time="", values=[], film="这张不是体测单。请拍健身房打印的那张纸，四个角都拍进来。")
    return report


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
    kind = body.get("kind", "move")
    if kind == "advice":
        text = body.get("material")
        return (body.keys() == {"id", "kind", "material"} and isinstance(text, str) and bool(text.strip()) and len(text) <= 40000
                and not re.search(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f\ud800-\udfff]", text))
    grid = body.get("grid")
    frames = body.get("frames")
    if kind == "body":
        if body.keys() != {"id", "kind", "frames"} or not isinstance(frames, list) or not 1 <= len(frames) <= 4:
            return False
    elif kind not in ("move", "video") or not all(isinstance(body.get(k), str) for k in ("move", "guide", "note")):
        return False
    elif (not body["move"] or len(body["guide"]) > 4000 or len(body["note"]) > 200
            or not isinstance(frames, list) or not 1 <= len(frames) <= (6 if grid is not None else 48)):
        return False
    try:
        if grid is not None and (not isinstance(grid, str) or not re.fullmatch(r"[1-9][0-9]*x[1-9][0-9]*", grid)):
            return False
        last = body.get("duration", 30)
        if type(last) not in (int, float) or not 0 < last <= 30:
            return False
        if kind == "video":
            encoded = body["video"]
            if "duration" not in body or not isinstance(encoded, str):
                return False
            if len(encoded) > (MAX_VIDEO + 2) // 3 * 4:
                raise ImageTooLarge
            if base64.b64decode(encoded, validate=True)[4:8] != b"ftyp":
                return False
        times = [frame["t"] for frame in frames]
        if not all(type(t) in (int, float) for t in times):
            return False
        # 体测单的 t 只是第几张。看动作的从零秒往后排，一格四分之一秒；十二秒以上的隔几张挑一张，对不上格数
        if times != list(range(len(times))) if kind == "body" else (
                times[0] != 0 or times != sorted(set(times)) or times[-1] >= last or any(t * 4 % 1 for t in times)):
            return False
        for frame in frames:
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
        start, scenario, kind, answer = self.server.jobs[job]
        age = int(time.monotonic() - start)
        waiting = 20 if scenario == "queue" else 2
        finish = 3600 if scenario == "slow" else waiting + 5
        body = dict(id=job, seconds=age, ahead=0)
        if age < waiting:
            body.update(state="waiting", ahead=3 if scenario == "queue" else 0)
        elif age < finish:
            body.update(state="looking")
        elif scenario == "failed":
            body.update(state="failed", error=FAILED[kind])
        else:
            body.update(state="done", result=answer)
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
            kind = body.get("kind", "move") if isinstance(body, dict) else "move"
            if not valid_request(body):
                return self.reply(400, {"error": BAD["move" if kind not in list(BAD) else kind]})
        except ImageTooLarge:
            return self.reply(413, {"error": "单张画面超过 1 MB，请缩小画面再发。"})
        except ValueError:
            return self.reply(400, {"error": "这次没有读到完整的画面，请再发一次。"})
        job = body["id"]
        # 健身报告没有备注，就在材料里写“【测试：失败】”这样的话。体测单只有照片，靠启动时的参数。
        word = re.search("【测试：(.+?)】", body.get("material", ""))
        scenario = BY_NOTE.get(word[1] if word else body.get("note"), self.server.scenario)
        with self.server.lock:
            known = job in self.server.jobs
            if not known:
                if scenario in ("quota", "full"):
                    msg = "今天的额度用完了，明天再试。" if scenario == "quota" else "队列满了，过一会儿再发。"
                    return self.reply(429, {"error": msg})
                if kind in ("move", "video"):
                    # app 最短发一秒（四帧）。单张模式则直接知道最后一帧的时间。
                    last = body["duration"] - .25 if "duration" in body else body["frames"][-1]["t"]
                    answer = result(scenario, max(.75 if body.get("grid") else 0, last))
                else:
                    answer = ADVICE if kind == "advice" else measured(self.server.body)
                self.server.jobs[job] = (time.monotonic(), scenario, kind, answer)
            body = self.answer(job) if known else dict(id=job, state="waiting", ahead=3 if scenario == "queue" else 0)
        self.reply(202, body)

    def do_GET(self):
        if not self.authorized():
            return
        with self.server.lock:
            if self.path == "/v1/ping":
                now = time.monotonic()
                waiting = sum(now - start < (20 if case == "queue" else 2) for start, case, *_ in self.server.jobs.values())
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
    parser.add_argument("--case", choices=CASES, default="normal", help="没有备注和材料可写时走哪种情况")
    parser.add_argument("--body", choices=("normal", "doubt", "missing", "wrong"), default="normal",
                        help="体测单读成什么样：都对得上、有一个数对不上、缺几项、不是体测单")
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
        server.scenario, server.body, server.jobs, server.lock = args.case, args.body, {}, threading.Lock()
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
