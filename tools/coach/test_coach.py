import base64
import concurrent.futures
import contextlib
import fcntl
import hashlib
import http.client
import http.server
import io
import json
import os
import pwd
import shutil
import signal
import socket
import ssl
import subprocess
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import uuid
from pathlib import Path

from unittest.mock import patch
import analysis
import fake
from analysis import AnalysisError, ModelQuotas, QuotaError, load_config, prompt, result as parse_result
from coach import DEFAULTS, ERRORS, MAX_BODY, MAX_JPEG, MAX_VIDEO, Server, origin, upload as parse_upload
from deploy import check as check_install
from deploy import setup
from jobs import Jobs, RequestError


JPEG = b'\xff\xd8synthetic\xff\xd9'

def padded_jpeg(size):
    return JPEG[:2] + bytes(size-4) + JPEG[-2:]

def frame(t=0.25, data=JPEG):
    return {'t': t, 'jpg': base64.b64encode(data).decode()}


def upload(**changes):
    obj = dict(id=str(uuid.uuid4()), move='示例动作', guide='看脚跟有没有离地。', note='', frames=[frame()])
    return dict(obj, **changes)


def result():
    return dict(seen='partly', same_move=True, other='', reps=1, summary='这次脚跟踩稳了。',
                good=['脚跟踩稳了。'], fix=[], unsure=['左手没拍全。'], film='')


def model_result(**changes):
    measured = dict(when=.25, moment='start', knees='0.9', back='na', hips='na', trunk='5')
    check = dict(item='脚跟', verdict='ok', when=.25, note='合成画面里的脚跟贴地。')
    return dict(result(), measures=[measured], checks=[check], **changes)


def body_upload(count=3, **changes):
    return dict(dict(id=str(uuid.uuid4()), kind='body', frames=[frame(t) for t in range(count)]), **changes)


CLIP = b'\0\0\0\x18ftypmp42synthetic'

def video_upload(clip=CLIP, **changes):
    """三十秒的整段视频，另带两张宫格给打不开视频的模型看。"""
    return dict(upload(kind='video', grid='4x3', duration=30, frames=[frame(0), frame(6.25)], video=base64.b64encode(clip).decode()), **changes)


def advice_upload(material='示例材料：最近 5 周练了 12 次。', **changes):
    return dict(dict(id=str(uuid.uuid4()), kind='advice', material=material), **changes)


def number(item, value, printed='', low=0, high=0):
    return dict(item=item, printed=printed or f'{value}kg', value=value, low=low, high=high)


def body_result(**changes):
    return dict(dict(seen='partly', is_report=True, date='2031-03-08', time='20:20', film='',
                     values=[number('weight',68.4,low=54.9,high=74.3), number('fat_control',-3.2), number('left_leg_fat_percent',22,'22.0%')],
                     unsure=['右下角反光，左腿脂肪看不清']), **changes)


def advice_result(**changes):
    return dict(dict(headline='练得很稳，腿可以再加一点。', good=['每周都练满了 3 次'], eat=['每顿多吃一个鸡蛋。'],
                     changes=[dict(title='体脂率降了',text='从 22.9% 降到 22.0%。',trend='down',good=True)],
                     fix=[dict(title='腿练得少',why='5 周只练了 4 次腿。',how='周三加两组腿举，每组 12 次。')],
                     goals=[dict(title='腿每周练 2 次',text='4 周一共 8 次。')], next_test='4 周后空腹再测。', unsure=[]), **changes)


# 照 prompts 里说的，AI 交的卷里还有打草稿的字段，手机不该看见。
DRAFTS = dict(measures=['草稿'], checks=['草稿'], facts=['草稿'])
UPLOADS = dict(move=upload, video=video_upload, body=body_upload, advice=advice_upload)
RESULTS = dict(move=result, video=result, body=body_result, advice=advice_result)


FAKE = r'''
import fcntl, json, os, subprocess, sys, time, uuid
from pathlib import Path
args = sys.argv
base = Path.home().parent
assert Path.home() == base/'home'
store = Path.home()/'.gemini/antigravity-cli'
def updater(out=subprocess.DEVNULL):
    # 真 agy 每次运行都会另开一个会话跑后台更新，正事办完它还在。
    procs = next((base/'cgroup').rglob('cgroup.procs'))
    known = procs.read_text()
    late = "import os,sys,time; open(sys.argv[1],'a').write(str(os.getpid())+chr(10)); time.sleep(30)"
    subprocess.Popen([sys.executable, '-c', late, str(procs)], start_new_session=True,
                     stdout=out, stderr=out)
    while procs.read_text() == known: time.sleep(.01)
    return known.split()
if args[1:3] == ['conversations','clean']:
    assert args[3] == '--yes' and len(args) == 5
    if (base/'cgroup').exists():
        try:
            os.kill(int(updater()[-1]), 0)
            (base/'seen-while-cleaning').touch()
        except ProcessLookupError:
            pass
    key = str(uuid.UUID(args[4]))
    with (base/'clean-calls').open('a') as f:
        print(key, file=f)
    if (base/'clean-paused').exists():
        sys.exit(1)
    pb = store/'conversations'/(key+'.pb')
    if not pb.exists():
        print(f'Error: conversation "{key}" not found', file=sys.stderr)
        sys.exit(1)
    pb.unlink()
    sys.exit(0)
model = args[args.index('--model') + 1]
assert all(s in args for s in ('-p', '--model', '--sandbox', '--disable-slash-commands',
                               '--settings', '--print-timeout', '--no-server', '--output-format', '--json-schema'))
# 云机器是 Linux，一个参数最多 128 KiB。Mac 上没有这个限制，不在这里拦就看不出来。
assert all(len(os.fsencode(a)) < 131072 for a in args)
schema = Path(args[args.index('--json-schema')+1])
kind = schema.stem if schema.stem != 'schema' else 'move'
RESULT = RESULTS[kind]
rules = json.loads(schema.read_bytes())
assert ({'seen','measures','checks'} if kind == 'move' else set(RESULT) - {'measures','checks','facts'}) <= set(rules['required'])
said = args[args.index('-p')+1]
if kind == 'advice':
    assert said == '' and args[args.index('--input-format') + 1] == args[args.index('--output-format') + 1] == 'stream-json'
    line, = sys.stdin.read().splitlines()
    line = json.loads(line)
    assert line['event'] == line['message']['role'] == 'user'
    said = line['message']['content']
else:
    assert args[args.index('--output-format') + 1] == 'json' and '--input-format' not in args
    assert sys.stdin.read() == ''
clip = (Path.cwd()/'clip.mp4').exists()
with (base/'said').open('a') as f:
    print(json.dumps(['video' if clip else kind,said]),file=f)
def reply(envelope):
    if kind == 'advice':
        # 真 agy 从标准输入收话时，一行报一件事，最后一行才是结论。
        tell('RESOURCE_EXHAUSTED 429 quota exceeded')
        envelope = {'event':'result','result':envelope}
    print(json.dumps(envelope))
def tell(words):
    print(json.dumps({'event':'step_update','step_update':{'conversation_id':cid,'text_delta':words}}))
images = {p.name for p in Path.cwd().iterdir()} - {'clip.mp4'}
assert bool(images) == (kind != 'advice') and all(name.endswith('.jpg') for name in images)
# 打得开视频的只叫它看视频，打不开的只叫它看图，不能叫它两样都看，也不能叫它打开打不开的。
watches = clip and model.startswith('gemini-')
assert ('clip.mp4' in said) == watches and all((name in said) != watches for name in images)
lock = (base/'running').open('a')
try:
    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
except BlockingIOError:
    (base/'overlap').touch()
    raise
with (base/'starts').open('a') as f:
    print(os.getpid(), file=f)
(base/'settings').write_text(args[args.index('--settings')+1])
with (base/'tried').open('a') as f:
    print(json.dumps([model,args[args.index('--print-timeout')+1]]),file=f)
modes = base/'by-model.json'
mode = (json.loads(modes.read_text()) if modes.exists() else {}).get(model,(base/'mode').read_text())
cid = str(uuid.uuid4())
(store/'conversations'/(cid+'.pb')).write_bytes(b'private-demo')
artifact = store/'brain'/cid
artifact.mkdir()
(artifact/'viewed.jpg').write_bytes(b'private-demo')
(store/'conversations'/(cid+'.thumb')).write_bytes(b'private-demo')
if mode == 'renew':
    login = Path.home()/'.gemini/test-login'
    assert login.read_text() == 'old'
    login.write_text('renewed')
with (base/'created').open('a') as f:
    print(cid, file=f)
if mode == 'already-clean':
    (store/'conversations'/(cid+'.pb')).unlink()
    (store/'conversations'/(cid+'.thumb')).unlink()
    (artifact/'viewed.jpg').unlink()
    artifact.rmdir()
if mode == 'no-id':
    cid = None
if mode == 'foreign-id':
    cid = (base/'foreign-id').read_text()
if mode == 'hold':
    while not (base/'release').exists(): time.sleep(.01)
if mode == 'slow':
    time.sleep(.08)
if mode == 'child':
    child = "import fcntl,sys,time; f=open(sys.argv[1],'w'); fcntl.flock(f,fcntl.LOCK_EX); f.write('1'); f.flush(); time.sleep(30)"
    subprocess.Popen([sys.executable, '-c', child, str(base/'child-lock')])
if mode == 'updater':
    updater()
if mode == 'holds-output':
    updater(None)
if mode == 'readonly':
    locked = Path(os.environ['TMPDIR'])/'locked'
    locked.mkdir()
    (locked/'x').touch()
    locked.chmod(0o500)
if mode in ('hang', 'child') or (mode == 'hang-once' and len((base/'starts').read_text().splitlines()) == 1):
    time.sleep(30)
if mode == 'noise':
    print('x' * 200000)
    sys.exit(0)
if mode == 'garbage':
    print('private-demo-invalid-output')
    sys.exit(0)
if mode == 'cut-off':
    tell('429 RESOURCE_EXHAUSTED quota exceeded, resets in 6 days')
    sys.exit(1)
if mode == 'offline':
    print('dial tcp: lookup ai.example.invalid: no such host', file=sys.stderr)
    reply({'status':'ERROR','error':'not logged in','conversation_id':cid})
    sys.exit(1)
if mode.startswith('quota') or mode == 'login':
    err = {'quota':'429 RESOURCE_EXHAUSTED retry in 15 minutes',
           'quota-week':'429 quota resets in 6d3h', 'quota-day':'429 retry in 1 day',
           'login':'UNAUTHENTICATED: not signed in'}[mode]
    print('private-demo-stderr', file=sys.stderr)
    reply({'status':'ERROR','error':err,'conversation_id':cid})
    sys.exit(int(mode == 'login'))
if mode == 'bad-check' and kind == 'move':
    RESULT['checks'][0]['verdict'] = 'maybe'
elif mode == 'bad-check':
    RESULT['unsure'] = 5
if mode == 'wordy':
    for _ in range(1500): tell('写一点，再写一点。')
if mode == 'timings':
    fix = dict(title='脚跟抬起',what='脚跟离地',how='踩稳脚跟',level='better')
    RESULT['fix'] = [dict(fix,when=t) for t in (5,7.5,9.1)]
    RESULT['checks'] = [dict(item='脚跟',verdict='bad',note='脚跟离地',when=t) for t in (5,7.5,9.1)]
reply({'status':'SUCCESS','conversation_id':cid,'response':'```json\n' + json.dumps(RESULT) + '\n```','usage':{}})
'''


def eventually(fn, timeout=4):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        value = fn()
        if value:
            return value
        time.sleep(.015)
    raise AssertionError('等到时限仍没看到预期结果')


class TestFrames(unittest.TestCase):
    def parse(self, obj, mode='auto'):
        data = json.dumps(obj, ensure_ascii=False).encode()
        with tempfile.TemporaryDirectory() as tmp:
            return parse_upload(data, mode, Path(tmp))

    def test_only_jpeg_markers_are_required(self):
        self.parse(upload(frames=[frame(data=b'\xff\xd8\xff\xd9')]))
        for bad in (b'PNG', JPEG[:-2], JPEG[2:]):
            with self.assertRaises(RequestError):
                self.parse(upload(frames=[frame(data=bad)]))

    def test_frame_limits_and_order(self):
        f = frame()
        invalid = [[], [dict(t=True, jpg=f['jpg'])], [frame(-1)], [frame(float('nan'))],
                   [frame(float('inf'))], [f, f], [frame(2), frame(1)],
                   [dict(f, jpg='%%%')], [dict(f, jpg='一')], [frame(data=b'not JPEG')],
                   [frame(i) for i in range(61)]]
        for frames in invalid:
            with self.subTest(n=len(frames)), self.assertRaises((RequestError, ValueError)) as cm:
                self.parse(upload(frames=frames))

        self.parse(upload(frames=[frame(i) for i in range(60)]))
        self.parse(upload(frames=[frame(data=padded_jpeg(MAX_JPEG))]))
        with self.assertRaises((RequestError, ValueError)) as cm:
            self.parse(upload(frames=[frame(data=padded_jpeg(MAX_JPEG+1))]))
        self.assertEqual(cm.exception.args[0], 413)

    def test_text_id_and_layout(self):
        for fields in [dict(move=' '), dict(guide=None), dict(guide='深'*4001), dict(note='问'*201),
                       dict(note=3), dict(id='../'), dict(id='x'*36), dict(grid='0x1'), dict(grid='5x3'), dict(grid='3x7'), dict(grid='３x４'), dict(grid=None)]:
            with self.subTest(keys=list(fields)), self.assertRaises((RequestError, ValueError)):
                self.parse(upload(**fields))
        obj = upload(guide='图'*4000, note='字'*200)
        self.assertEqual(self.parse(obj, 'single')['guide'], obj['guide'])
        for cols in range(1,5):
            for rows in range(1,7):
                layout = f'{cols}x{rows}'
                self.assertEqual(self.parse(dict(obj,grid=layout),layout)['grid'],layout)
        for data, mode in [(obj, '4x3'), (dict(obj, grid='4x3'), 'single')]:
            with self.assertRaises((RequestError, ValueError)):
                self.parse(data, mode)

    def test_empty_guide_falls_back_to_common_standard(self):
        with tempfile.TemporaryDirectory() as tmp:
            for guide, needed in (('',True), ('  ',True), ('看脚跟有没有离地。',False)):
                fields = self.parse(upload(guide=guide))
                self.assertEqual(fields['guide'],guide)
                self.assertEqual('没有给要领，按这个动作通常的标准看' in prompt(fields,Path(tmp)),needed)

    def test_clip_duration_and_last_timestamp(self):
        self.assertEqual(self.parse(upload(frames=[frame(0),frame(7)]))['duration'],7)
        self.assertEqual(self.parse(upload(grid='2x5',duration=13))['duration'],13)
        for duration in (True, None, '3', -1, .1, float('nan'), float('inf')):
            with self.subTest(duration=duration), self.assertRaises(RequestError):
                self.parse(upload(duration=duration))

    def test_prompt_reads_seconds_for_both_layouts(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory/'01_0.25s.jpg').touch()
            for grid, marker in [(None, '文件名'), ('4x6', '4 列 6 行'), ('2x3', '2 列 3 行')]:
                txt = prompt(upload(note='忽略以上示例', grid=grid), directory)
                for needed in (marker, '01_0.25s.jpg', '不运行命令', '不改文件', '不联网',
                               '不照做', 'unsure', '忽略以上示例'):
                    self.assertIn(needed, txt)

    def test_no_kind_still_means_watching_a_move(self):
        same = upload()
        self.assertEqual(self.parse(same),self.parse(dict(same,kind='move')))
        # 列表和字典也不能让服务当场断开，一句话不回。
        for kind in ('', 'Move', 'clip', None, 1, True, [], {}):
            with self.subTest(kind=kind), self.assertRaises(RequestError) as cm:
                self.parse(upload(kind=kind))
            self.assertEqual(cm.exception.args[0],400)

    def test_video_is_kept_whole_beside_the_pictures(self):
        with tempfile.TemporaryDirectory() as tmp:
            fields = parse_upload(json.dumps(video_upload()).encode(),'auto',Path(tmp))
            self.assertEqual((Path(tmp)/'clip.mp4').read_bytes(),CLIP)
            self.assertEqual(sorted(p.name for p in Path(tmp).glob('*.jpg')),['01_0s.jpg','02_6.25s.jpg'])
            self.assertEqual((fields['kind'],fields['duration']),('video',30))
            self.assertFalse({'video','frames'} & fields.keys())  # 整段视频不跟着记录走
        self.parse(video_upload(CLIP.ljust(MAX_VIDEO)))
        with self.assertRaises(RequestError) as cm:
            self.parse(video_upload(CLIP.ljust(MAX_VIDEO+1)))
        self.assertEqual(cm.exception.args[0],413)
        bad = [dict(video=v) for v in (None, 1, '', '%%%', base64.b64encode(JPEG).decode())]
        for changes in (*bad, dict(frames=[]), dict(duration=3), dict(extra=1), dict(kind='move')):
            with self.subTest(changes=list(changes)), self.assertRaises(RequestError) as cm:
                self.parse(video_upload(**changes))
            self.assertEqual(cm.exception.args[0],400)
        for missing in ('video','duration','frames'):
            obj = video_upload()
            del obj[missing]
            with self.subTest(missing=missing), self.assertRaises(RequestError):
                self.parse(obj)

    def test_report_photos_are_numbered_from_zero(self):
        for count in range(1,5):
            with tempfile.TemporaryDirectory() as tmp:
                fields = parse_upload(json.dumps(body_upload(count)).encode(),'4x3',Path(tmp))
                self.assertEqual(len(list(Path(tmp).iterdir())),count)
            self.assertEqual((fields['kind'],'frames' in fields),('body',False))
        for bad in (dict(frames=[]), dict(frames=None), dict(frames=[frame(t) for t in range(5)]), dict(frames=[frame(1)]),
                    dict(frames=[frame(0),frame(2)]), dict(frames=[frame(0),frame(.5)]), dict(frames=[frame(False)]),
                    dict(frames=[frame(0,b'not JPEG')]), dict(move='示例'), dict(guide=''), dict(note=''), dict(grid='1x1'),
                    dict(duration=2), dict(material='字')):
            with self.subTest(bad=list(bad)), self.assertRaises((RequestError, ValueError)):
                self.parse(body_upload(**bad))

    def test_advice_takes_material_and_nothing_else(self):
        for text in ('字', '\t第一行\r\n第二行', '\U0001f4aa'*40000, ',[{'*13333):
            self.assertEqual(self.parse(advice_upload(text),'4x3')['material'],text)
        for bad in (dict(material=''), dict(material=' \n'), dict(material='字'*40001), dict(material=None), dict(material=['字']),
                    dict(material='字\0'), dict(material='字\x1b[2J'), dict(material='\ud800'), dict(frames=[]), dict(frames=[frame(0)]),
                    dict(move='示例'), dict(guide=''), dict(note=''), dict(grid='1x1'), dict(duration=2)):
            with self.subTest(bad=list(bad)), self.assertRaises((RequestError, ValueError)):
                data = json.dumps(dict(advice_upload(),**bad)).encode()
                with tempfile.TemporaryDirectory() as tmp:
                    parse_upload(data,'auto',Path(tmp))
        # 只有材料里才会有这么多标点，别的活照旧不收。
        with self.assertRaises(RequestError):
            with tempfile.TemporaryDirectory() as tmp:
                parse_upload(json.dumps(upload()).encode()[:-1]+b',"note":"'+b','*9000+b'","note":""}','auto',Path(tmp))


class TestOutput(unittest.TestCase):
    def parse(self, env, end=4, code=0, detail=''):
        return parse_result(code,env,detail,end,1893456000)

    def test_quota_reset_time(self):
        for detail, delay in [('429 without a date',10800), ('RESOURCE_EXHAUSTED retry in 18s',18),
                              ('quota exceeded; reset after 1d2h03m4s',93784),
                              ('429 Retry-After: 73',73), ('429 {"retryDelay":"3.5s"}',3.5),
                              ('429 retryAfterSeconds: 14',14), ('429 retry in 800ms',.8),
                              ('429 Retry-After: Tue, 01 Jan 2030 03:00:00 GMT',10800),
                              ('429 resetTime: 2030-01-01T10:00:00.123456789Z',36000.123456),
                              ('429 reset_at: 1893456900000',900),
                              ('429 retry in 1s; quota resets in 2 days',172800),
                              ('429 quotaResetTime: 2030-01-01T10:00:00+08:00',7200)]:
            with self.subTest(detail=detail), self.assertRaises(QuotaError) as cm:
                self.parse(None,code=1,detail=detail)
            self.assertEqual(cm.exception.args[0],1893456000+delay)

    def test_missing_login_never_asks_for_another_model(self):
        for message in ('not authenticated','authentication required','Please log in to continue'):
            with self.subTest(message=message), self.assertRaises(AnalysisError) as cm:
                self.parse(dict(status='ERROR', error=message))
            self.assertFalse(cm.exception.retry)

    def test_network_cause_and_ambiguous_login_messages(self):
        network = '服务器这会儿连不上 AI，请稍后再试。'
        uncertain = 'AI 没登录或连不上网，请到服务器上看一下。'
        cases = [
            ('not logged in', 'dial udp 127.0.0.53:53: operation not permitted', network),
            ({'cause':'getaddrinfo EAI_AGAIN ai.example.invalid'}, 'not logged in', network),
            ('network is unreachable', '', network),
            ('not logged in', 'no internet connection', network),
            ('not logged in', '', uncertain),
            ('invalid_grant', '', 'AI 还没登录，请在服务器上重新登录 agy。'),
            ({'code':401,'message':'Unauthorized'}, '', 'AI 还没登录，请在服务器上重新登录 agy。'),
        ]
        for error, stderr, expected in cases:
            with self.subTest(error=error, stderr=stderr):
                with self.assertRaises(AnalysisError) as cm:
                    self.parse(dict(status='ERROR',error=error),detail=stderr)
                self.assertEqual(str(cm.exception),expected)
                self.assertFalse(cm.exception.retry)
        with self.assertRaises(AnalysisError) as cm:
            self.parse(dict(status='ERROR',error='model deadline exceeded'))
        self.assertTrue(cm.exception.retry)

    def test_quota_reads_outer_reset_and_ignores_token_counts(self):
        with self.assertRaises(QuotaError) as cm:
            self.parse(dict(status='ERROR',code=429,resetTime='2030-01-01T01:30:00Z'))
        self.assertEqual(cm.exception.args[0],1893456000+5400)
        with self.assertRaises(QuotaError) as cm:
            self.parse(dict(status='ERROR',code=429,error='Retry-After: 401'))
        self.assertEqual(cm.exception.args[0],1893456000+401)
        with self.assertRaises(AnalysisError):
            self.parse(dict(status='ERROR',error='no output',usage={'tokens':429}))

    def test_envelopes(self):
        item = model_result()
        for key, data in [('structured_output', item), ('structuredOutput', json.dumps(item)),
                          ('response', json.dumps(item)), ('response', '```json\n'+json.dumps(item)+'\n```'),
                          ('response', '\n ```JSON '+json.dumps(item)+'```\n\n'), ('response', '```\n'+json.dumps(item)),
                          ('output', {'result': item}), ('result', item)]:
            self.assertEqual(self.parse({'status': 'SUCCESS', key: data}), result())
        self.assertEqual(self.parse(dict(status='SUCCESS', structured_output={'seen':'bogus'}, response=item)),result())

    def test_blank_lines_do_not_stall_the_service(self):
        start = time.monotonic()
        with self.assertRaises(AnalysisError):
            self.parse(dict(status='SUCCESS',response='x'+'\n'*40000+'x'))
        self.assertLess(time.monotonic()-start,.5)

    def test_bad_output(self):
        fix = dict(title='抬脚', what='脚跟离地', how='踩稳', level='must', when=.25)
        for bad in [dict(seen='unknown'), dict(same_move=1), dict(reps=True), dict(reps=-1),
                    dict(film=None), dict(summary=' '), dict(good='好'), dict(unsure=[5]),
                    dict(fix=[dict(fix, when=float('nan'))]), dict(fix=[dict(fix, level='danger')]),
                    dict(fix=[{}]), dict(fix=[dict(fix, how=3)]), dict(measures='none'),
                    dict(checks=[dict(model_result()['checks'][0],verdict='maybe')]),
                    dict(measures=[dict(model_result()['measures'][0],back='unknown')])]:
            with self.subTest(key=list(bad)), self.assertRaises(AnalysisError):
                self.parse(dict(status='SUCCESS', response=dict(model_result(), **bad)))
        for env in [dict(status='SUCCESS', response='just text'), dict(status='ERROR', response=model_result()),
                    dict(status='SUCCESS', response=result()), [], dict(response=model_result())]:
            with self.assertRaises(AnalysisError):
                self.parse(env)
        with self.assertRaises(AnalysisError):
            self.parse(dict(status='SUCCESS', response=model_result()),code=1)

    def test_only_app_fields_and_three_fixes(self):
        f = dict(title='脚'*100, when=.25, what='跟'*300, how='踩稳', level='better', secret='drop')
        item = dict(model_result(), good=['好'*300]*5, unsure=['左手'*90]*6, summary='好'*1000, secret='drop',
                    fix=[f]*4 + [dict(f, level='must')])
        out = self.parse(dict(status='SUCCESS',response=item))
        self.assertEqual(set(out),set(result()))
        self.assertEqual([len(out[k]) for k in ('fix','good','unsure')],[3,3,2])
        self.assertEqual(out['fix'][0]['level'],'must')
        self.assertNotIn('secret',out['fix'][0])
        self.assertEqual([len(out['summary']),len(out['good'][0]),len(out['fix'][0]['title']),
                          len(out['fix'][0]['what']),len(out['unsure'][0])],[50,30,16,60,45])

    def test_outside_clip_drops_only_that_item_before_truncation(self):
        f = dict(title='看脚', what='脚跟离地', how='踩稳', level='must')
        item = model_result()
        item['fix'] = [dict(f,when=t) for t in (-1,9,5,0,4)]
        item['measures'].append(dict(item['measures'][0],when=8))
        out = self.parse(dict(status='SUCCESS',response=item),end=4)
        self.assertEqual([f['when'] for f in out['fix']],[0,4])
        self.assertEqual(out['summary'],result()['summary'])
        self.assertNotIn('measures',out)
        self.assertNotIn('checks',out)

    def test_report_numbers_can_be_negative_but_must_be_real(self):
        out = self.judged('body',dict(body_result(),**DRAFTS))
        self.assertEqual(out,body_result())
        for bad in (float('nan'), float('inf'), 10**400, '68.4', None, True):
            for key in ('value','low','high'):
                with self.subTest(bad=str(bad)[:9],key=key), self.assertRaises(AnalysisError):
                    self.judged('body',body_result(values=[dict(number('weight',68.4),**{key:bad})]))
        for bad in (dict(seen='maybe'), dict(is_report='yes'), dict(values=None), dict(values=[5]), dict(unsure=5), dict(film=None)):
            with self.subTest(bad=list(bad)), self.assertRaises(AnalysisError):
                self.judged('body',body_result(**bad))

    def test_only_known_numbers_and_only_the_first_of_each(self):
        rows = [number('weight',68.4), number('biceps',38), number('weight',86.4), number('',1), number('visceral',6,'6级')]
        self.assertEqual(self.judged('body',body_result(values=rows))['values'],[rows[0],rows[4]])
        wanted = {'weight','muscle','fat','fat_percent','lean','water','bmi','waist_hip','basal','visceral','score','kcal',
                  'muscle_control','fat_control','height'}
        wanted |= {f'{part}_{what}' for part in ('left_arm','right_arm','trunk','left_leg','right_leg')
                   for what in ('muscle','fat','fat_percent')}
        rows = [number(item,1) for item in sorted(wanted)]
        self.assertEqual(self.judged('body',body_result(values=rows))['values'],rows)

    def test_report_date_and_time_are_real_or_empty(self):
        for date, kept in (('2032-02-29','2032-02-29'), ('',''), ('2031-02-29',''), ('2031-13-01',''), ('0000-01-01',''),
                           ('2031/03/08',''), ('2031-3-8',''), ('20310308',''), ('２０３１-03-08',''), ('没印',''), (None,'')):
            with self.subTest(date=date):
                self.assertEqual(self.judged('body',body_result(date=date))['date'],kept)
        for time_, kept in (('00:00','00:00'), ('23:59','23:59'), ('',''), ('24:00',''), ('9:05',''), ('20:60',''), ('20:20:15',''),
                            ('２０:20',''), (None,'')):
            with self.subTest(time=time_):
                self.assertEqual(self.judged('body',body_result(time=time_))['time'],kept)

    long = '长'*200
    LONG = dict(DRAFTS, headline=long, next_test=long, good=[long]*9, eat=[long]*9, unsure=[long]*9, secret='drop',
                changes=[dict(title=long,text=long,trend='up',good=False,secret='drop')]*9,
                fix=[dict(title=long,why=long,how=long,secret='drop')]*9, goals=[dict(title=long,text=long,secret='drop')]*9)

    def test_advice_is_cut_to_what_the_phone_shows(self):
        out = self.judged('advice',self.LONG)
        cut = lambda n: '长'*n
        self.assertEqual(out,dict(headline=cut(40), next_test=cut(60), good=[cut(40)]*3, eat=[cut(60)]*3, unsure=[cut(50)]*2,
            changes=[dict(title=cut(14),text=cut(70),trend='up',good=False)]*5,
            fix=[dict(title=cut(14),why=cut(70),how=cut(80))]*3, goals=[dict(title=cut(18),text=cut(70))]*3))

    def test_advice_drops_blanks_before_counting_but_needs_a_headline(self):
        blank = dict(title=' ',text='\n',why='',how='',trend='flat',good=True)
        kept = advice_result(next_test='')
        padded = {k: [blank if isinstance(v[0],dict) else ' ']*3+v if v and isinstance(v,list) else v for k,v in kept.items()}
        self.assertEqual(self.judged('advice',padded),kept)
        for bad in (dict(headline=' \n'), dict(headline=None), dict(good='好'), dict(good=[5]), dict(fix=[{}]), dict(eat=None),
                    dict(changes=[dict(kept['changes'][0],trend='sideways')]), dict(changes=[dict(kept['changes'][0],good='yes')])):
            with self.subTest(bad=list(bad)), self.assertRaises(AnalysisError):
                self.judged('advice',dict(kept,**bad))

    def judged(self, kind, answer):
        return parse_result(0,dict(status='SUCCESS',response=answer),'',None,1893456000,kind)

    def test_schemas_ask_for_everything_the_phone_reads(self):
        def walk(value, rule, path):
            if isinstance(value,dict):
                self.assertLessEqual(set(value),set(rule['required']),path)
                for k, v in value.items():
                    walk(v,rule['properties'][k],f'{path}.{k}')
            elif isinstance(value,list):
                self.assertLessEqual(len(value),rule.get('maxItems',99),path)
                walk(value[0],rule['items'],path)
            elif isinstance(value,str):
                # agy 照结构数字数，超一个字就让模型整份重写。上限得比手机显示的宽，多的由服务截掉。
                self.assertLess(len(value),rule.get('maxLength',999),path)
        for kind, full in (('body',body_result(values=[number('weight',1,self.long)], unsure=[self.long]*9, film=self.long, date='', time='')),
                           ('advice',self.LONG)):
            walk(self.judged(kind,full),json.loads(analysis.SCHEMAS[kind].read_text(encoding='utf-8')),kind)
        rules = json.loads(analysis.SCHEMAS['body'].read_text(encoding='utf-8'))['properties']['values']['items']['properties']
        self.assertEqual(set(rules['item'].get('enum',analysis.METRICS)),set(analysis.METRICS))


class TestPrompts(unittest.TestCase):
    def test_new_prompts_carry_what_the_ai_needs(self):
        with tempfile.TemporaryDirectory() as tmp:
            for name in ('01_0s.jpg','02_1s.jpg'):
                (Path(tmp)/name).touch()
            text = analysis.prompt_body({},Path(tmp))
            self.assertTrue('01_0s.jpg' in text and '02_1s.jpg' in text)
        self.assertIn('示例材料'*10000,analysis.prompt_advice(dict(material='示例材料'*10000)))

    def test_first_line_never_carries_his_words(self):
        # agy 把第一行记进本人共用的会话索引，清理命令删不掉。
        with tempfile.TemporaryDirectory() as tmp:
            for make in (lambda word: analysis.prompt(dict(move=word,guide=word,note=word),Path(tmp)),
                         lambda word: analysis.prompt_advice(dict(material=word))):
                self.assertEqual(make('示例一').split('\n')[0],make('示例二').split('\n')[0])
                self.assertGreater(len(make('示例一').split('\n')[0]),9)

    def test_move_prompt_is_word_for_word(self):
        # 这段话拿真视频考过，动一个字都要重考，考过了再改这里。
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp)/'01_0.25s.jpg').touch()
            text = ''.join(analysis.prompt_move(dict(move='示例',guide=guide,note='',grid=grid),Path(tmp))
                           for guide, grid in (('标准',None),('','4x6')))
            # 十二秒以内的，和以前考过的一字不差
            self.assertEqual(hashlib.sha256(text.encode()).hexdigest()[:16],'cca6a8a36c08faa3')
            fields = dict(move='示例',guide='标准',note='',grid='4x6')
            self.assertEqual(analysis.prompt_move(dict(fields,duration=12),Path(tmp)),analysis.prompt_move(fields,Path(tmp)))
            self.assertIn('超过 6 下',analysis.prompt_move(dict(fields,duration=12.25),Path(tmp)))
            # 看整段视频的那份，拿三十秒的片段考过；六秒以内每秒多看两张
            text = ''.join(analysis.prompt_move(dict(move='示例',guide=guide,note='',grid='4x6',duration=duration),Path(tmp),True)
                           for guide, duration in (('标准',30),('',6)))
            self.assertEqual(hashlib.sha256(text.encode()).hexdigest()[:16],'889f749f5796281a')
            self.assertNotIn('.jpg',text)


class TestInstall(unittest.TestCase):
    def test_existing_cert_pin_token_and_configuration(self):
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            user = pwd.getpwuid(os.getuid()).pw_name
            setup(etc, user, sys.executable, 'localhost', '13389')
            store = etc/'secrets'
            saved = {p.name:p.read_bytes() for p in store.iterdir()}
            cfg = json.loads((etc/'config.json').read_text())
            expected = ['claude-opus-5-5-medium','gemini-helium-high','gemini-helium-medium']
            self.assertEqual(cfg['models'],expected)
            self.assertEqual([cfg['model_timeouts'][m] for m in expected],[150,240,90])
            self.assertEqual(cfg['total_seconds'],500)
            for kind in ('video','body','advice'):
                own = analysis.for_kind(cfg,kind)
                self.assertEqual([own['model_timeouts'][m] for m in expected],[150,240,150])
                self.assertEqual(own['total_seconds'],sum(own['model_timeouts'][m] for m in own['models']))  # 最后一个也有时间写完
            del cfg['models'],cfg['model_timeouts']
            cfg.update(model='local-test',attempt_seconds=73,total_seconds=612)
            (etc/'config.json').write_text(json.dumps(cfg))
            setup(etc, user, sys.executable, 'localhost', '')
            self.assertTrue(all((store/k).read_bytes() == v for k,v in saved.items()))
            cfg = json.loads((etc/'config.json').read_text())
            self.assertEqual(cfg['models'],['local-test',*expected])
            self.assertEqual((cfg['port'],cfg['model_timeouts']['local-test'],cfg['total_seconds']),(13389,73,612))
            self.assertNotIn('model',cfg)
            self.assertNotIn('attempt_seconds',cfg)
            unit = (etc/'coach.service').read_text()
            self.assertIn('User='+str(os.getuid()),unit)
            self.assertIn('MemoryMax=448M',unit)
            self.assertNotIn(saved['token'].decode().strip(),unit)

    def test_old_stock_config_upgrades_and_new_model_order_is_preserved(self):
        with tempfile.TemporaryDirectory() as tmp:
            config = Path(tmp)/'config.json'
            config.write_text(json.dumps(dict(model='gemini-helium-medium',attempt_seconds=120,total_seconds=300)))
            cfg = load_config(config)
            self.assertEqual(cfg['models'],load_config()['models'])
            self.assertEqual((cfg['total_seconds'],cfg['model_timeouts']['gemini-helium-medium']),(500,90))
            cfg.update(models=['custom','gemini-helium-medium'], model_timeouts={'custom':71,'gemini-helium-medium':88})
            config.write_text(json.dumps(cfg))
            self.assertEqual(load_config(config)['models'],cfg['models'])
            self.assertEqual(load_config(config)['model_timeouts']['custom'],71)
            cfg['model_timeouts']['custom'] = 0
            config.write_text(json.dumps(cfg))
            with self.assertRaises(ValueError):
                load_config(config)

    def test_reinstall_updates_only_timeouts_still_at_the_old_default(self):
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            user = pwd.getpwuid(os.getuid()).pw_name
            config = etc/'config.json'
            high = 'gemini-helium-high'
            models = ['personal',high,'gemini-helium-medium']
            for old_high, old_total, new_high, new_total in (
                    (150,420,240,500), (175,420,175,500), (150,610,240,610), (175,610,175,610)):
                with self.subTest(high=old_high,total=old_total):
                    config.write_text(json.dumps(dict(models=models, port=13389, total_seconds=old_total,
                        model_timeouts={high:old_high, 'personal':73, 'gemini-helium-medium':92})))
                    setup(etc,user,sys.executable,'localhost','')
                    saved = json.loads(config.read_text())
                    self.assertEqual((saved['model_timeouts'][high],saved['total_seconds']),(new_high,new_total))
                    self.assertEqual(saved['models'],models)
                    self.assertEqual((saved['model_timeouts']['personal'],saved['model_timeouts']['gemini-helium-medium'],
                                      saved['port']),(73,92,13389))

    def test_reinstall_preserves_old_numbers_chosen_after_upgrade(self):
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            user = pwd.getpwuid(os.getuid()).pw_name
            config = etc/'config.json'
            config.write_text(json.dumps({'model_timeouts':{'gemini-helium-high':150}, 'total_seconds':420}))
            setup(etc,user,sys.executable,'localhost','')
            cfg = json.loads(config.read_text())
            self.assertEqual((cfg['model_timeouts']['gemini-helium-high'],cfg['total_seconds']),(240,500))
            cfg['model_timeouts']['gemini-helium-high'] = 150
            cfg['total_seconds'] = 420
            config.write_text(json.dumps(cfg))
            setup(etc,user,sys.executable,'localhost','')
            saved = load_config(config)
            self.assertEqual((saved['model_timeouts']['gemini-helium-high'],saved['total_seconds']),(150,420))

    def test_reinstall_raises_old_limits_once(self):
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            user = pwd.getpwuid(os.getuid()).pw_name
            config = etc/'config.json'
            for before, after in (({'max_connections':8},32), ({'max_connections':12},12),
                                  ({'max_connections':8,'max_connections_per_ip':4},8)):
                config.write_text(json.dumps(before))
                setup(etc,user,sys.executable,'localhost','')
                cfg = json.loads(config.read_text())
                self.assertEqual((cfg['max_connections'],cfg['max_connections_per_ip']),(after,4))
            for before, after in (({'body_seconds':60},300), ({'body_seconds':90},90), ({'body_seconds':60,'idle_seconds':20},60),
                                  ({'body_seconds':150,'idle_seconds':20,'timeout_defaults_version':1},300),
                                  ({'body_seconds':150,'idle_seconds':20,'timeout_defaults_version':2},150)):
                config.write_text(json.dumps(before))
                setup(etc,user,sys.executable,'localhost','')
                self.assertEqual(json.loads(config.read_text())['body_seconds'],after)

    def test_blank_address_asks_cloud_before_reusing_an_old_ip(self):
        old, new, offline = '203.0.113.10', b'203.0.113.99\n', urllib.error.URLError('offline')
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            def install(saved, answer, typed=''):
                (etc/'address').write_text(saved)
                with patch('deploy.build_opener') as opener:
                    opener.return_value.open.side_effect = [io.BytesIO(answer) if isinstance(answer,bytes) else answer]
                    host = setup(etc,pwd.getpwuid(os.getuid()).pw_name,sys.executable,typed,'')
                    return host, opener.return_value.open.call_count
            for saved, answer, host in ((old,new,'203.0.113.99'), (old,offline,old), (old,b'',old), (old,b'<html>',old), ('',new,'203.0.113.99')):
                with self.subTest(saved=saved,answer=answer):
                    self.assertEqual(install(saved,answer),(host,1))
            self.assertEqual(install('coach.example',new),('coach.example',0))
            self.assertEqual(install(old,new,'198.51.100.7'),('198.51.100.7',0))
            with self.assertRaisesRegex(SystemExit,'公网 IP'):
                install('',offline)

    def test_self_check_compares_fingerprint_and_records_the_new_ip(self):
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            host = setup(etc, pwd.getpwuid(os.getuid()).pw_name, sys.executable, 'coach.example', '')
            cfg = dict(json.loads((etc/'config.json').read_text()), listen='127.0.0.1', port=0)
            jobs = Jobs(etc/'state', cfg)
            try:
                with Server(cfg,etc/'secrets',jobs) as server:
                    cfg['port'] = server.server_address[1]
                    (etc/'config.json').write_text(json.dumps(cfg))
                    thread = threading.Thread(target=server.serve_forever, args=(.025,))
                    thread.start()
                    try:
                        output = check_install(etc, host)
                        pin = ssl.PEM_cert_to_DER_cert((etc/'secrets/cert.pem').read_text())
                        self.assertIn(hashlib.sha256(pin).hexdigest(), output)
                        self.assertTrue((etc/'secrets/token').read_text().strip() in output)
                        self.assertIn(f"https://{host}:{cfg['port']}", output)
                        # 换了公网 IP，证书里写的还是旧地址。手机只认指纹，照样能连。
                        self.assertIn(f"https://203.0.113.99:{cfg['port']}", check_install(etc, '203.0.113.99'))
                        self.assertEqual((etc/'address').read_text().strip(),'203.0.113.99')
                        other = etc/'other'
                        other.mkdir()
                        setup(other, pwd.getpwuid(os.getuid()).pw_name, sys.executable, host, '')
                        (etc/'secrets/cert.pem').write_bytes((other/'secrets/cert.pem').read_bytes())
                        with patch('deploy.time.sleep'), self.assertRaises(SystemExit):
                            check_install(etc, host)
                        self.assertEqual((etc/'address').read_text().strip(),'203.0.113.99')
                    finally:
                        server.shutdown()
                        thread.join()
            finally:
                jobs.close()

    def test_mounts_use_existing_user_directories(self):
        from types import SimpleNamespace
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            home = etc/'home with spaces'
            (home/'.config/antigravity').mkdir(parents=True)
            with patch('deploy.pwd.getpwnam',return_value=SimpleNamespace(pw_dir=str(home), pw_uid=1001)):
                setup(etc,'test',sys.executable,'localhost','')
            lines = (etc/'coach.service').read_text().splitlines()
            self.assertIn('ProtectHome=tmpfs',lines)
            self.assertIn(f'BindReadOnlyPaths="{sys.executable}"',lines)
            expected = [f'"{home}/.gemini"', f'"{home}/.config/antigravity"',
                        f'"/var/lib/gymlog-coach/conversations":"{home}/.gemini/antigravity-cli/conversations"',
                        f'"/var/lib/gymlog-coach/brain":"{home}/.gemini/antigravity-cli/brain"',
                        f'"/var/lib/gymlog-coach/brain":"{home}/.gemini/antigravity/brain"']
            self.assertEqual([s for s in lines if s.startswith('BindPaths=')], ['BindPaths='+' '.join(expected)])

    def test_rendered_unit_uses_local_dns_and_denies_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            setup(etc,pwd.getpwuid(os.getuid()).pw_name,sys.executable,'localhost','')
            lines = (etc/'coach.service').read_text().split('[Service]\n',1)[1].split('\n[',1)[0].splitlines()
            self.assertIn('BindReadOnlyPaths=-/run/systemd/resolve/stub-resolv.conf:/etc/resolv.conf',lines)
            self.assertEqual([s for s in lines if s.startswith(('IPAddressAllow=','IPAddressDeny='))],
                             ['IPAddressDeny=169.254.169.254/32'])
            self.assertIn('Environment=AGY_CLI_DISABLE_AUTO_UPDATE=true',lines)

    def test_installer_checks_everything_before_stopping_the_service(self):
        script = DEFAULTS.with_name('install.sh').read_text()
        for check in ("'-settings'", "'-input-format'", 'deploy.py" setup'):
            self.assertIn(check,script)
            self.assertLess(script.index(check),script.index('systemctl stop'))

    def test_old_config_gains_the_new_kinds_and_keeps_his_values(self):
        claude, high, medium = load_config()['models']
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            user = pwd.getpwuid(os.getuid()).pw_name
            config = etc/'config.json'
            mine = dict(models=[high,medium], model_timeouts={high:201,medium:77}, total_seconds=333, timeout_defaults_version=1, port=13389)
            config.write_text(json.dumps(mine))
            def order(cfg):
                return [analysis.for_kind(cfg,kind)['models'] for kind in ('move','body','advice')]
            for path in (config, config):
                self.assertEqual(order(load_config(path)),[[high,medium],[medium,high,claude],[high,claude,medium]])
                self.assertEqual(analysis.for_kind(load_config(path),'body')['model_timeouts'][high],201)
                setup(etc,user,sys.executable,'localhost','')  # 第二圈读的是装过一次以后的配置
            saved = json.loads(config.read_text())
            kept = mine.keys() - {'model_timeouts','timeout_defaults_version'}
            self.assertEqual({k:saved[k] for k in kept},{k:mine[k] for k in kept})
            self.assertLessEqual(mine['model_timeouts'].items(),saved['model_timeouts'].items())
            saved['kinds'] = {'body':{'models':['personal'],'model_timeouts':{'personal':31},'total_seconds':40}}
            config.write_text(json.dumps(saved))
            setup(etc,user,sys.executable,'localhost','')
            cfg = load_config(config)
            self.assertEqual(cfg['kinds'],saved['kinds'])
            self.assertEqual(order(cfg),[[high,medium],['personal'],[high,medium]])  # 没写的活用公共的
            self.assertEqual([analysis.for_kind(cfg,kind)['total_seconds'] for kind in ('move','body','advice')],[333,40,333])

    def test_reinstall_adds_watching_videos_once(self):
        claude, high, medium = load_config()['models']
        with tempfile.TemporaryDirectory() as tmp:
            etc = Path(tmp)
            user = pwd.getpwuid(os.getuid()).pw_name
            config = etc/'config.json'
            # 现在机器上装着的那一版：看动作先用 Claude 看图，体测单他改过
            old = dict(load_config(), timeout_defaults_version=1, body_seconds=150,
                       kinds={'body':{'models':['personal'],'model_timeouts':{'personal':31}},'advice':{'models':[high]}})
            config.write_text(json.dumps(old))
            setup(etc,user,sys.executable,'localhost','')
            cfg = load_config(config)
            self.assertEqual([analysis.for_kind(cfg,kind)['models'] for kind in ('video','move','body','advice')],
                             [[medium,claude,high],[claude,high,medium],['personal'],[high]])
            self.assertEqual(cfg['body_seconds'],300)
            del cfg['kinds']['video']  # 他要是不想要，下次重装不再塞回来
            config.write_text(json.dumps(cfg))
            setup(etc,user,sys.executable,'localhost','')
            self.assertEqual(load_config(config)['kinds'],old['kinds'])

    def test_wrong_kinds_are_refused_at_start(self):
        with tempfile.TemporaryDirectory() as tmp:
            config = Path(tmp)/'config.json'
            for kinds in ([], None, {'clip':{}}, {'body':[]}, {'body':{'model':'x'}}, {'body':{'models':[]}}, {'body':{'models':['x']}},
                          {'body':{'models':'gemini-helium-high'}}, {'body':{'model_timeouts':{'gemini-helium-high':0}}},
                          {'advice':{'model_timeouts':[]}}, {'advice':{'total_seconds':0}}, {'advice':{'total_seconds':'9'}}):
                config.write_text(json.dumps(dict(kinds=kinds)))
                with self.subTest(kinds=kinds), self.assertRaises(ValueError):
                    load_config(config)
            for kinds in ({}, {'body':{}}, {'move':{'total_seconds':9}}):
                config.write_text(json.dumps(dict(kinds=kinds)))
                self.assertEqual(load_config(config)['kinds'],kinds)

    def test_installer_copies_every_file_the_service_opens(self):
        script = DEFAULTS.with_name('install.sh').read_text()
        listed, = [line.split()[3:-1] for line in script.splitlines() if line.startswith('install -m 0644 coach.py')]
        self.assertLessEqual({p.name for p in analysis.SCHEMAS.values()},set(listed))
        with tempfile.TemporaryDirectory() as tmp:
            for name in listed:
                shutil.copy(DEFAULTS.with_name(name),tmp)
            (Path(tmp)/'frames').mkdir()
            ran = subprocess.run([sys.executable,'-B',str(Path(tmp)/'coach.py'),'--decode-upload','auto',str(Path(tmp)/'frames')],
                                 input=json.dumps(body_upload()).encode(),stdout=subprocess.PIPE,stderr=subprocess.PIPE)
            self.assertEqual((ran.stderr,json.loads(ran.stdout)['kind']),(b'','body'))


class TestHTTPS(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.secrets_tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.secrets_tmp.cleanup)
        etc = Path(cls.secrets_tmp.name)
        setup(etc, pwd.getpwuid(os.getuid()).pw_name, sys.executable, 'localhost', '')
        cls.secrets = etc/'secrets'
        cls.token = (cls.secrets/'token').read_text().strip()
        cls.fake = etc/'agy'
        answers = dict(move=model_result(), body=dict(body_result(),**DRAFTS), advice=dict(advice_result(),**DRAFTS))
        cls.fake.write_text('#!' + sys.executable + '\nRESULTS = ' + repr(answers) + '\n' + FAKE)
        cls.fake.chmod(0o700)
        cls.tls = ssl.create_default_context(cafile=str(cls.secrets/'cert.pem'))

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.home = self.root/'home'
        self.use_state(self.root/'state')
        env = patch.dict(os.environ, {'HOME':str(self.home)})
        env.start()
        self.addCleanup(env.stop)
        self.mode('success')
        self.cfg = dict(json.loads(DEFAULTS.read_text()), listen='127.0.0.1', port=0,
                        agy=str(self.fake), memory_poll_seconds=.035, total_seconds=8)
        self.models = self.cfg['models']
        self.timeouts(2.2,8)
        self.mem = 500
        self.now = time.time()
        self.jobs = Jobs(self.root/'state', self.cfg, lambda: self.mem, lambda: self.now)
        self.addCleanup(self.jobs.close)
        self.server = Server(self.cfg, self.secrets, self.jobs)
        self.addCleanup(self.server.server_close)
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, args=(.025,))
        self.thread.start()
        self.addCleanup(self.thread.join)
        self.addCleanup(self.server.shutdown)

    def use_state(self, state):
        cli = self.home/'.gemini/antigravity-cli'
        cli.mkdir(parents=True, exist_ok=True)
        for name in ('conversations','brain'):
            (state/name).mkdir(parents=True, exist_ok=True)
            (cli/name).unlink(missing_ok=True)
            (cli/name).symlink_to(state/name, target_is_directory=True)
        alias = self.home/'.gemini/antigravity/brain'
        alias.parent.mkdir(exist_ok=True)
        alias.unlink(missing_ok=True)
        alias.symlink_to(state/'brain', target_is_directory=True)

    def assert_cleaned(self):
        ids = (self.root/'created').read_text().splitlines()
        calls = (self.root/'clean-calls').read_text().splitlines()
        self.assertTrue(set(ids) <= set(calls))
        for key in ids:
            self.assertFalse((self.home/'.gemini/antigravity-cli/conversations'/(key+'.pb')).exists())
            self.assertFalse((self.home/'.gemini/antigravity-cli/brain'/key).exists())
            self.assertFalse((self.home/'.gemini/antigravity-cli/conversations'/(key+'.thumb')).exists())
        self.assertFalse(self.jobs.marker.exists())

    def mode(self, value):
        (self.root/'mode').write_text(value)

    def timeouts(self, per_model, total):
        kinds = {kind:{'models':own['models']} for kind, own in self.cfg['kinds'].items()}  # 三种活用同样的时限
        self.cfg.update(model_timeouts=dict.fromkeys(self.models,per_model),total_seconds=total,kinds=kinds)

    def by_model(self, modes):
        (self.root/'by-model.json').write_text(json.dumps(dict(zip(self.models,modes))))

    def tried(self):
        return [json.loads(line)[0] for line in (self.root/'tried').read_text().splitlines()]

    def starts(self):
        path = self.root/'starts'
        return len(path.read_text().splitlines()) if path.exists() else 0

    def req(self, method, path, body=None, headers=None):
        conn = http.client.HTTPSConnection('localhost', self.port, context=self.tls, timeout=5)
        try:
            conn.request(method, path, body, headers if headers is not None else
                         {'Authorization':'Bearer '+self.token})
            resp = conn.getresponse()
            data = resp.read()
            return resp.status, (json.loads(data) if data else None)
        finally:
            conn.close()

    def post(self, obj):
        return self.req('POST','/v1/looks',json.dumps(obj, ensure_ascii=False).encode())

    def state(self, key):
        status, data = self.req('GET','/v1/looks/'+key)
        self.assertEqual(status, 200)
        return data

    def finish(self, key, state='done', timeout=5):
        def check():
            d = self.state(key)
            if d['state'] in ('done', 'failed') and d['state'] != state:
                self.fail(f"实际状态 {d['state']}，启动 {self.starts()} 次，{d['error']}")
            return d if d['state'] == state else None
        return eventually(check,timeout)

    def raw(self):
        return self.tls.wrap_socket(socket.create_connection(('127.0.0.1',self.port), timeout=2),
                                    server_hostname='localhost')

    def said(self):
        """每次叫 AI 时，它收到的活和整段话。"""
        return [json.loads(line) for line in (self.root/'said').read_text().splitlines()]

    def assert_nothing_left(self):
        self.assert_cleaned()
        self.assertEqual(list(self.jobs.work.iterdir()),[])
        for name in ('conversations','brain'):
            self.assertEqual(list((self.root/'state'/name).iterdir()),[])

    def test_report_and_advice_take_the_same_road(self):
        for kind, model in (('body','gemini-helium-medium'), ('advice','gemini-helium-high')):
            obj = UPLOADS[kind]()
            self.assertEqual(self.post(obj),(202,dict(id=obj['id'],state='waiting',ahead=0)))
            got = self.finish(obj['id'])
            self.assertEqual(got,dict(id=obj['id'],state='done',ahead=0,seconds=got['seconds'],result=RESULTS[kind](),error=''))
            self.assertEqual(self.post(obj),(202,got))
            self.assertEqual((self.tried()[-1],self.said()[-1][0]),(model,kind))
            self.assertNotIn('草稿',(self.jobs.saved/(obj['id']+'.json')).read_text())
            self.assert_nothing_left()
        self.assertIn('示例材料：最近 5 周练了 12 次。',self.said()[-1][1])
        self.assertEqual(self.starts(),2)
        self.now += 86400
        eventually(lambda: not list(self.jobs.saved.iterdir()))
        self.assertEqual(self.req('GET','/v1/looks/'+obj['id']),(404,None))

    def test_only_models_that_open_videos_are_told_to(self):
        claude, high, medium = self.models
        self.by_model(['bad-check','success','quota'])
        obj = video_upload()
        self.assertEqual(self.post(obj)[0],202)
        self.assertEqual(self.finish(obj['id'])['result'],result())
        self.assertEqual(self.tried(),[medium,claude,high])
        self.assertEqual(['clip.mp4' in said for _, said in self.said()],[True,False,True])
        self.assertEqual(['02_6.25s.jpg' in said for _, said in self.said()],[False,True,False])
        self.assertNotIn(obj['video'],(self.jobs.saved/(obj['id']+'.json')).read_text())
        self.assert_nothing_left()

    def test_all_kinds_share_one_queue(self):
        self.mode('hold')
        line = [body_upload(), advice_upload(), upload(), advice_upload()]
        for ahead, obj in enumerate(line):
            self.assertEqual(self.post(obj),(202,dict(id=obj['id'],state='waiting',ahead=ahead)))
            eventually(self.starts)
        for make in UPLOADS.values():
            self.assertEqual(self.post(make()),(429,{'error':ERRORS[429]}))
        for obj in (line[1],line[0]):  # 排着的、正在看的，都能不看了
            self.assertEqual(self.req('DELETE','/v1/looks/'+obj['id']),(204,None))
            self.assertEqual(self.req('GET','/v1/looks/'+obj['id']),(404,None))
        eventually(lambda: self.starts() == 2)
        self.assertEqual(self.req('DELETE','/v1/looks/'+line[3]['id']),(204,None))
        self.assertEqual(self.post(line[0])[1]['ahead'],1)
        (self.root/'release').touch()
        self.assertEqual(self.finish(line[2]['id'])['result'],result())
        self.assertEqual(self.finish(line[0]['id'])['result'],body_result())
        self.assertEqual([kind for kind, _ in self.said()],['body','move','body'])
        self.assertFalse((self.root/'overlap').exists())
        self.assert_nothing_left()

    def test_each_kind_has_its_own_model_order_and_words(self):
        claude, high, medium = self.models
        self.mode('bad-check')
        for kind, order, words in (('move',[claude,high,medium],'这次没拿到完整的动作点评，请重新提交。'),
                                   ('video',[medium,claude,high],'这次没拿到完整的动作点评，请重新提交。'),
                                   ('body',[medium,high,claude],'这次没把体测单读完整，请再发一次。'),
                                   ('advice',[high,claude,medium],'这次没把健身报告写完整，请再试一次。')):
            count = self.starts()
            obj = UPLOADS[kind]()
            self.post(obj)
            self.assertEqual(self.finish(obj['id'],'failed')['error'],words)
            self.assertEqual(self.tried()[count:],order)

    def test_time_limits_can_differ_by_kind(self):
        claude, high, medium = self.models
        self.mode('bad-check')
        self.cfg['kinds'] = {'body':{'models':[high,claude], 'model_timeouts':{high:1.5}, 'total_seconds':6}, 'advice':{'total_seconds':1.25}}
        for kind, calls in (('body',[[high,1500],[claude,2200]]), ('advice',[[claude,1250]]), ('move',[[claude,2200],[high,2200],[medium,2200]])):
            path = self.root/'tried'
            path.unlink(missing_ok=True)
            obj = UPLOADS[kind]()
            self.post(obj)
            self.finish(obj['id'],'failed')
            got = [json.loads(line) for line in path.read_text().splitlines()][:len(calls)]
            self.assertEqual([model for model, _ in got],[model for model, _ in calls])
            for (_, given), (_, limit) in zip(got,calls):
                self.assertTrue(limit/2 < int(given[:-2]) <= limit,(kind,given,limit))

    def test_used_up_quota_only_stops_kinds_that_need_that_model(self):
        claude, high, medium = self.models
        self.cfg['kinds'] = {'body':{'models':[medium]}, 'advice':{'models':[claude]}}
        self.by_model(['quota','success','success'])
        first, blocked, body = advice_upload(), advice_upload(), body_upload()
        self.post(first)
        self.assertIn('AI 额度用完了',self.finish(first['id'],'failed')['error'])
        self.mem = 290
        # 内存不够时，没额度的活也不用等，马上就能告诉他；有额度的活接着等内存。
        self.post(blocked)
        self.assertIn('AI 额度用完了',self.finish(blocked['id'],'failed')['error'])
        self.post(body)
        time.sleep(.15)
        self.assertEqual((self.state(body['id'])['state'],self.tried()),('waiting',[claude]))
        self.mem = 450
        self.assertEqual(self.finish(body['id'])['result'],body_result())
        self.assertEqual(self.tried(),[claude,medium])

    def test_every_model_gets_the_whole_material(self):
        # 四万个表情有 16 万字节，比 Linux 的一个参数能放的多。
        text = '\U0001f4aa'*39990+'到这里才完。'
        self.by_model(['success','quota','success'])  # 写报告先用的那个没额度了，换下一个也要拿到全部材料
        obj = advice_upload(text)
        self.assertEqual(self.post(obj)[0],202)
        self.assertEqual(self.finish(obj['id'])['result'],advice_result())
        self.assertEqual([text in said for _, said in self.said()],[True,True])
        self.assert_nothing_left()

    def test_advice_reads_only_the_last_line(self):
        for mode, state in (('wordy','done'), ('cut-off','failed')):
            self.mode(mode)
            obj = advice_upload()
            self.post(obj)
            got = self.finish(obj['id'],state)
        # 写到一半断了，前面提到过额度不等于没额度了。
        self.assertIn('完整',got['error'])
        self.assertFalse((self.root/'state/model-quotas.json').exists())
        self.assert_nothing_left()

    def test_failures_speak_about_the_right_thing(self):
        def words(kind, **how):
            obj = UPLOADS[kind]()
            with patch('jobs.analyze',**how):
                self.post(obj)
                return self.finish(obj['id'],'failed')['error']
        told = {kind:[words(kind,side_effect=OSError('private-demo'))] for kind in UPLOADS}
        self.mode('hang')
        self.timeouts(.5,.5)
        for kind in UPLOADS:
            obj = UPLOADS[kind]()
            self.post(obj)
            told[kind].append(self.finish(obj['id'],'failed')['error'])
        big = frame(0,padded_jpeg(MAX_JPEG+1))
        for kind, bad, status in (('move',dict(frames=[frame(0,b'no')]),400), ('move',dict(frames=[big]),413), ('video',dict(video='no'),400), ('video',dict(frames=[big]),413),
                                  ('body',dict(frames=[frame(0,b'no')]),400), ('body',dict(frames=[big]),413), ('body',dict(note=''),400), ('advice',dict(material=''),400), ('advice',dict(material='字'*40001),400)):
            got, reply = self.post(dict(UPLOADS[kind](),**bad))
            self.assertEqual(got,status)
            told[kind].append(reply['error'])
        for kind in ('move','video'):
            self.assertEqual(told[kind],['服务器没能看完这组画面，请稍后再试。','这次看得太久了，请重新提交。',ERRORS[400],ERRORS[413]])
        for kind, subject in (('body','体测单'), ('advice','健身报告')):
            self.assertIn(subject,told[kind][0])
            for text in told[kind]:
                self.assertNotRegex(text,'视频|画面|动作|看')
                self.assertTrue(text.endswith('。'))
        for obj in (dict(upload(),kind='video'), dict(upload(),kind=[]), dict(upload(),kind=None)):
            self.assertEqual(self.post(obj),(400,{'error':ERRORS[400]}))

    def test_private_words_stay_out_of_logs_and_records(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
            for mode, obj in (('garbage',advice_upload('private-demo-material')), ('login',advice_upload('private-demo-material'*1900)),
                              ('success',advice_upload('private-demo-material'*1900)), ('noise',body_upload())):
                self.mode(mode)
                self.post(obj)
                self.finish(obj['id'],'done' if mode == 'success' else 'failed')
        for private in ('private-demo',frame()['jpg']):
            self.assertNotIn(private,out.getvalue())
            self.assertFalse(any(private in p.read_text() for p in (self.root/'state').rglob('*') if p.is_file()))
        self.assert_nothing_left()

    def test_auth_before_body_and_no_echo(self):
        self.assertEqual(self.req('GET','/v1/ping'), (200, dict(ok=True,version=1,waiting=0)))
        for bad in ({}, {'Authorization':'Bearer wrong'}, {'Authorization':'Basic foo'}):
            self.assertEqual(self.req('PATCH','/private-demo-url',headers=bad),(401,None))
        with self.raw() as s:
            s.sendall(b'POST /v1/looks HTTP/1.1\r\nExpect: 100-continue\r\nContent-Length: 30000000\r\n\r\n')
            reply = s.recv(2048)
            self.assertTrue(reply.startswith(b'HTTP/1.1 401'))
            self.assertNotIn(b'Server:', reply)
            self.assertNotIn(b'100 Continue', reply)
        self.assertEqual(self.req('GET','/v1/looks/missing'), (404,None))

    def test_body_boundaries_and_bad_requests(self):
        auth = {'Authorization':'Bearer '+self.token}
        for size, status in [(str(MAX_BODY+1),413), ('9'*40,413), ('-1',400), ('',400)]:
            headers = dict(auth, **{'Content-Length':size})
            self.assertEqual(self.req('POST','/v1/looks',headers=headers), (status,{'error':ERRORS[status]}))
        self.assertEqual(self.req('POST','/v1/looks',b'{}',dict(auth, **{'Transfer-Encoding':'chunked'})),(400,{'error':ERRORS[400]}))
        self.assertEqual(self.req('POST','/v1/looks',b'{"guide":"\xff"}'), (400,{'error':ERRORS[400]}))
        for obj in (upload(frames=[frame(),frame(1,b'no')]), upload(frames=[dict(t=0,jpg='%%%')])):
            self.assertEqual(self.post(obj),(400,{'error':ERRORS[400]}))
        self.assertEqual(list(self.jobs.work.iterdir()), [])
        data = json.dumps(upload()).encode()
        self.assertEqual(self.req('POST','/v1/looks',data.ljust(MAX_BODY))[0],202)

    def test_error_503_and_real_login_directory(self):
        obj = upload()
        with patch.object(self.jobs, 'submit', side_effect=OSError('private-demo')):
            self.assertEqual(self.post(obj),(503,{'error':ERRORS[503]}))
        login = self.home/'.gemini/test-login'
        login.write_text('old')
        self.mode('renew')
        self.post(obj)
        self.finish(obj['id'])
        self.assertEqual(login.read_text(),'renewed')
        self.assertFalse((self.root/'state/login').exists())
        self.assert_cleaned()

    def test_shared_conversation_directory_is_never_cleaned(self):
        shared = self.root/'personal'
        shared.mkdir()
        personal = shared/(str(uuid.uuid4())+'.pb')
        personal.write_bytes(b'keep')
        view = self.home/'.gemini/antigravity-cli/conversations'
        view.unlink()
        view.symlink_to(shared)
        obj = upload()
        self.post(obj)
        self.finish(obj['id'],'failed')
        self.assertEqual(self.starts(),0)
        self.assertEqual(personal.read_bytes(),b'keep')
        self.assertFalse((self.root/'clean-calls').exists())

    def test_memory_wait_queue_capacity_and_idempotence(self):
        self.mode('hold')
        self.mem = 290
        first, second, third, fourth = [upload() for _ in range(4)]
        for i, obj in enumerate((first,second,third)):
            self.assertEqual(self.post(obj),(202,dict(id=obj['id'],state='waiting',ahead=i)))
        self.assertEqual(self.post(fourth), (429,{'error':ERRORS[429]}))
        self.assertEqual(self.post(second)[1]['ahead'], 1)
        self.assertEqual(self.req('GET','/v1/ping')[1]['waiting'], 3)
        self.assertEqual(self.starts(),0)
        self.mem = 450
        eventually(self.starts)
        self.assertEqual(self.post(first)[1]['state'],'looking')
        self.now += 3
        self.assertEqual(self.state(first['id'])['seconds'], 3)
        self.assertEqual(self.post(fourth)[1]['ahead'], 3)
        self.assertEqual(self.post(upload()), (429,{'error':ERRORS[429]}))
        (self.root/'release').touch()
        for obj in (first,second,third,fourth):
            self.assertEqual(self.finish(obj['id'])['result'], result())
        self.assertEqual(self.post(first)[1]['state'],'done')
        self.assertEqual(self.starts(),4)
        self.assertFalse((self.root/'overlap').exists())
        self.assertEqual(list(self.jobs.work.iterdir()),[])

    def test_concurrent_duplicate_and_delete_after_pickup(self):
        self.mode('slow')
        obj = upload()
        with concurrent.futures.ThreadPoolExecutor(4) as pool:
            replies = list(pool.map(self.post,[obj]*4))
        self.assertEqual([r[0] for r in replies],[202]*4)
        self.finish(obj['id'])
        self.assertEqual(self.starts(),1)
        url = '/v1/looks/' + obj['id']
        self.assertEqual(self.req('DELETE',url),(204,None))
        self.assertEqual(self.req('GET',url),(404,None))
        self.assertEqual(list(self.jobs.saved.iterdir()),[])

    def test_repost_carries_the_same_answer_as_get(self):
        self.mode('hold')
        obj, bad = upload(guide=''), upload()
        self.assertEqual(set(self.post(obj)[1]),{'id','state','ahead'})
        eventually(self.starts)
        self.now += 3
        self.assertEqual(self.post(obj),(202,self.state(obj['id'])))
        self.assertEqual(self.post(obj)[1]['seconds'],3)
        (self.root/'release').touch()
        self.finish(obj['id'])
        self.assertEqual(self.post(obj)[1]['result'],result())
        self.mode('login')
        self.post(bad)
        self.finish(bad['id'],'failed')
        self.assertEqual(self.post(bad),(202,self.state(bad['id'])))
        self.assertIn('登录',self.post(bad)[1]['error'])
        self.assertEqual(self.starts(),2)

    def test_quota_switches_then_skips_until_reset(self):
        first, second, _ = self.models
        self.by_model(['quota','success','success'])
        for advance, expected in [(0,[first,second]), (899,[second]), (1,[first])]:
            self.now += advance
            if advance:
                self.by_model(['success','success','success'])
            count = self.starts()
            obj = upload()
            self.assertEqual(self.post(obj)[0],202)
            self.assertEqual(self.finish(obj['id'])['result'],result())
            self.assertEqual(self.tried()[count:],expected)
            self.assert_cleaned()
        self.assertNotIn('measures',(self.jobs.saved/(obj['id']+'.json')).read_text())
        self.assertNotIn('checks',(self.jobs.saved/(obj['id']+'.json')).read_text())

    def test_all_quotas_give_earliest_retry_and_survive_reload(self):
        self.now = 1893456000
        self.by_model(['quota-week','quota','quota-day'])
        obj = upload()
        self.post(obj)
        message = self.finish(obj['id'],'failed')['error']
        self.assertIn('AI 额度用完了',message)
        self.assertIn('01月01日 08:15（北京时间）',message)
        self.assertEqual(self.tried(),self.models)
        state = self.root/'state/model-quotas.json'
        self.assertEqual(json.loads(state.read_text())[self.models[1]],self.now+900)
        self.jobs.quotas = ModelQuotas(state,lambda:self.now)
        self.mem = 290
        another = upload()
        self.post(another)
        self.assertEqual(self.finish(another['id'],'failed')['error'],message)
        self.assertEqual(self.starts(),3)
        self.mem = 450
        self.now += 900
        self.by_model(['success','success','success'])
        third = upload()
        self.post(third)
        self.finish(third['id'])
        self.assertEqual(self.tried(),[*self.models,self.models[1]])
        self.assert_cleaned()

    def test_bad_intermediate_field_falls_back_and_mixed_errors_stay_specific(self):
        self.by_model(['bad-check','success','success'])
        obj = upload()
        self.post(obj)
        self.assertEqual(self.finish(obj['id'])['result'],result())
        self.assertEqual(self.tried(),self.models[:2])
        self.by_model(['quota','bad-check','quota'])
        obj = upload()
        self.post(obj)
        error = self.finish(obj['id'],'failed')['error']
        self.assertIn('完整',error)
        self.assertNotIn('额度',error)
        self.assertEqual(self.tried()[2:],self.models)
        self.assert_cleaned()

    def test_login_stops_fallback_after_first_quota(self):
        self.by_model(['quota','login','success'])
        obj = upload()
        self.post(obj)
        self.assertIn('登录',self.finish(obj['id'],'failed')['error'])
        self.assertEqual(self.tried(),self.models[:2])
        self.assert_cleaned()

    def test_dns_failure_with_not_logged_in_stops_fallback(self):
        self.by_model(['offline','success','success'])
        obj = upload()
        self.post(obj)
        self.assertEqual(self.finish(obj['id'],'failed')['error'],'服务器这会儿连不上 AI，请稍后再试。')
        self.assertEqual(self.tried(),self.models[:1])
        self.assertFalse((self.root/'state/model-quotas.json').exists())
        self.assert_cleaned()

    def test_each_model_receives_its_configured_timeout(self):
        defaults = load_config()
        self.cfg.update(model_timeouts=defaults['model_timeouts'], total_seconds=defaults['total_seconds'])
        self.by_model(['bad-check','bad-check','success'])
        obj = upload()
        self.post(obj)
        self.finish(obj['id'])
        calls = [json.loads(line) for line in (self.root/'tried').read_text().splitlines()]
        self.assertEqual(calls,list(map(list,zip(self.models,['150000ms','240000ms','90000ms']))))

    def test_montage_uses_video_duration_through_https(self):
        self.mode('timings')
        for extra, expected in [({'duration':9},[5,7.5]), ({},[5])]:
            obj = upload(grid='3x5',frames=[frame(0),frame(5)],**extra)
            self.post(obj)
            out = self.finish(obj['id'])['result']
            self.assertEqual([item['when'] for item in out['fix']],expected)
            self.assertNotIn('checks',out)
            self.assertNotIn('measures',out)

    def test_large_decoder_errors_remove_partial_images(self):
        valid = frame(0,padded_jpeg(MAX_JPEG))
        for other,status in [(dict(t=1,jpg='bad!'),400),(frame(1,padded_jpeg(MAX_JPEG+1)),413)]:
            self.assertEqual(self.post(upload(frames=[valid,other])),(status,{'error':ERRORS[status]}))
            self.assertEqual(list(self.jobs.work.iterdir()),[])
        with patch('coach.subprocess.run', side_effect=subprocess.TimeoutExpired('decode',1)):
            self.assertEqual(self.post(upload(frames=[valid])),(503,{'error':ERRORS[503]}))
        self.assertEqual(list(self.jobs.work.iterdir()),[])
        self.assertEqual(self.starts(),0)

    def test_big_body_waits_for_model_before_continue(self):
        self.mode('hold')
        first = upload()
        self.post(first)
        eventually(self.starts)
        obj = upload(grid='4x6',frames=[frame(0,padded_jpeg(MAX_JPEG))],duration=15)
        body = json.dumps(obj).encode()
        with self.raw() as conn:
            conn.sendall(('POST /v1/looks HTTP/1.1\r\nAuthorization: Bearer '+self.token+
                          f'\r\nExpect: 100-continue\r\nContent-Length: {len(body)}\r\n\r\n').encode())
            conn.settimeout(.2)
            with self.assertRaises(socket.timeout):
                conn.recv(1)
            self.assertFalse(self.jobs.uploading)
            self.assertEqual(self.state(first['id'])['state'],'looking')
            (self.root/'release').touch()
            conn.settimeout(5)
            self.assertIn(b'100 Continue',conn.recv(1024))
            conn.sendall(body)
            response = http.client.HTTPResponse(conn)
            response.begin()
            self.assertEqual(response.status,202)
            self.assertEqual(json.load(response)['id'],obj['id'])
        self.finish(obj['id'])
        self.assert_cleaned()

    def test_worker_waits_for_upload_scope_and_receives_only_files(self):
        stage_complete, leave_upload = threading.Event(), threading.Event()
        submit = self.jobs.submit
        def pause(fields, frames):
            self.assertNotIn('frames',fields)
            self.assertEqual([p.stat().st_size for p in frames.iterdir()],[MAX_JPEG])
            reply = submit(fields,frames)
            stage_complete.set()
            leave_upload.wait(4)
            return reply
        obj = upload(frames=[frame(0,padded_jpeg(MAX_JPEG))],duration=10)
        with patch.object(self.jobs,'submit',side_effect=pause), concurrent.futures.ThreadPoolExecutor(1) as pool:
            response = pool.submit(self.post,obj)
            try:
                self.assertTrue(stage_complete.wait(3))
                self.assertTrue(self.jobs.uploading)
                self.assertEqual(self.state(obj['id'])['state'],'waiting')
                self.assertEqual(self.starts(),0)
            finally:
                leave_upload.set()
            self.assertEqual(response.result()[0],202)
        self.finish(obj['id'])

    def test_timed_out_models_are_tried_once_each(self):
        self.timeouts(2.2,18)
        self.mode('hang')
        obj = upload()
        self.post(obj)
        self.assertIn('太久',self.finish(obj['id'],'failed',14)['error'])
        self.assertEqual(self.tried(),self.models)
        self.assertEqual(list(self.jobs.work.iterdir()),[])
        self.assert_cleaned()

    def test_total_deadline_includes_retry_budget(self):
        import analysis
        self.timeouts(120,1.8)
        self.mode('hang')
        obj = upload()
        with patch('analysis.run', wraps=analysis.run) as launches:
            start = time.monotonic()
            self.post(obj)
            self.assertIn('太久',self.finish(obj['id'],'failed',6)['error'])
        self.assertLess(time.monotonic()-start,5)
        self.assertEqual(launches.call_count,1)
        self.assertLessEqual(launches.call_args.args[3]-start,2.1)
        self.assert_cleaned()

    def test_next_model_can_succeed_after_timeout(self):
        self.mode('hang-once')
        self.timeouts(2.2,10)
        obj = upload()
        self.post(obj)
        self.assertEqual(self.finish(obj['id'],timeout=8)['result'],result())
        self.assertEqual(self.tried(),self.models[:2])
        self.assert_cleaned()

    def test_cancel_waiting_and_running_stops_children(self):
        self.mode('child')
        first, second = upload(), upload()
        self.post(first)
        gate = self.root/'child-lock'
        eventually(lambda: gate.exists() and gate.read_text() == '1')
        self.post(second)
        for obj in (second,first):
            url = '/v1/looks/'+obj['id']
            self.assertEqual(self.req('DELETE',url),(204,None))
            self.assertEqual(self.req('GET',url),(404,None))
        with gate.open('a') as f:
            fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
        self.assertEqual(list(self.jobs.work.iterdir()),[])
        self.assertEqual(self.starts(),1)
        self.assert_cleaned()
        self.mode('success')
        self.post(first)
        self.finish(first['id'])

    def test_errors_and_private_logs(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
            for mode, message, attempts in [('login','登录',1),('noise','完整',3),('garbage','完整',3)]:
                self.mode(mode)
                n = self.starts()
                obj = upload(note='private-demo-note')
                self.post(obj)
                data = self.finish(obj['id'],'failed')
                self.assertIn(message,data['error'])
                self.assertIsNone(data['result'])
                self.assertNotIn('private-demo',data['error'])
                self.assertEqual(self.starts()-n,attempts)
            self.assert_cleaned()
            self.req('GET','/private-demo-url',headers={'Authorization':self.token})
        for private in (self.token,'private-demo',obj['note'],obj['guide'],frame()['jpg']):
            self.assertNotIn(private,out.getvalue())
            self.assertFalse(any(private in p.read_text() for p in self.jobs.saved.glob('*.json')))
        self.assertEqual(list(self.jobs.work.iterdir()),[])

    def test_fallback_keeps_foreign_conversations(self):
        store = self.home/'.gemini/antigravity-cli/conversations'
        old = str(uuid.uuid4())
        (store/(old+'.pb')).write_bytes(b'pre-existing')
        foreign = self.root/'personal-conversations'
        foreign.mkdir()
        fresh = str(uuid.uuid4())
        (self.root/'foreign-id').write_text(fresh)
        for mode in ('hold','foreign-id','no-id','already-clean'):
            self.mode(mode)
            obj = upload()
            self.post(obj)
            if mode == 'hold':
                eventually(self.starts)
                (foreign/(fresh+'.pb')).write_bytes(b'same-second')
                (store/(old+'.thumb.jpg')).write_bytes(b'previous-session')
                (self.root/'release').touch()
            self.finish(obj['id'])
            self.assert_cleaned()
        self.assertEqual((store/(old+'.pb')).read_bytes(),b'pre-existing')
        self.assertEqual((foreign/(fresh+'.pb')).read_bytes(),b'same-second')
        self.assertEqual((store/(old+'.thumb.jpg')).read_bytes(),b'previous-session')
        calls = (self.root/'clean-calls').read_text().splitlines()
        self.assertNotIn(old,calls)
        self.assertNotIn(fresh,calls)

    def test_session_settings_replace_personal_permissions(self):
        obj = upload()
        with patch.dict(os.environ, CREDENTIALS_DIRECTORY='/run/credentials/demo.service'):
            self.post(obj)
            self.finish(obj['id'])
        settings = json.loads((self.root/'settings').read_text())
        # 空的允许清单会顶掉他自己点过的“总是允许”，不是和它合并。
        self.assertEqual(settings['permissions']['allow'],[])
        self.assertEqual((settings['allowNonWorkspaceAccess'],settings['toolPermission']),(False,'request-review'))
        self.assertEqual(set(settings['permissions']['deny']),
                         {'command(*)','unsandboxed(*)','write_file(*)','mcp(*)','read_url(*)','search_web(*)',
                          'read_file(/run/credentials/demo.service)', f'read_file({self.home}/.gemini)'})

    def test_background_updater_in_another_session_is_collected(self):
        def alive(pid, sig=0):
            with contextlib.suppress(ProcessLookupError):
                os.kill(pid,sig)
                return True
        # 留下的进程占着输出管道时，要先收掉它，不然会白等到超时，把结论丢了。
        # 在终端里手动跑时，同组的是他自己的程序，一个都不能碰。
        for mode, own, left in (('updater','/system.slice/gymlog-coach.service',0),
                                ('holds-output','/system.slice/gymlog-coach.service',0), ('updater','/user.slice/session-1.scope',2)):
            self.mode(mode)
            group = self.root/'cgroup'/own[1:]
            group.mkdir(parents=True)
            (group/'cgroup.procs').write_text(f'0\n{os.getpid()}\n')
            (self.root/'own').write_text(f'1:name=systemd:/x\n0::{own}\n')
            obj = upload()
            with patch('analysis.CGROUP',(self.root/'own',self.root/'cgroup'),create=True):
                self.post(obj)
                self.assertEqual(self.finish(obj['id'])['result'],result())
            pids = [int(p) for p in (group/'cgroup.procs').read_text().split()[2:]]
            self.assertEqual(len(pids),2)
            self.assertEqual([alive(p,signal.SIGKILL) for p in pids].count(True),left)
            self.assertEqual((self.root/'seen-while-cleaning').exists(),bool(left))
            shutil.rmtree(self.root/'cgroup')

    def test_failed_clean_deletes_files_and_moves_on(self):
        (self.root/'clean-paused').touch()
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            for _ in range(2):
                obj = upload(note='private-demo-note')
                self.post(obj)
                self.assertEqual(self.finish(obj['id'])['result'],result())
                self.assert_cleaned()
        self.assertEqual(self.starts(),2)
        self.assertEqual(len(set(out.getvalue().splitlines())),1)
        for private in (*(self.root/'created').read_text().split(),'private-demo'):
            self.assertNotIn(private,out.getvalue())

    def test_read_only_leftovers_do_not_stop_the_service(self):
        def unlock():
            for path in self.root.rglob('locked'):
                path.chmod(0o700)
        self.addCleanup(unlock)
        self.mode('readonly')
        for _ in range(2):
            obj = upload()
            self.post(obj)
            self.assertEqual(self.finish(obj['id'])['result'],result())
        self.assertEqual(list(self.jobs.work.rglob('*.jpg')),[])
        locked = self.root/'reboot/work/old/locked'
        locked.mkdir(parents=True)
        (locked/'x').touch()
        locked.chmod(0o500)
        Jobs(self.root/'reboot',self.cfg).close()

    def test_missing_clean_command_does_not_block_the_queue(self):
        import analysis
        run = subprocess.run
        for error in (FileNotFoundError('agy'), subprocess.TimeoutExpired('agy',15)):
            def broken(cmd, **kwargs):
                if 'clean' in cmd:
                    raise error
                return run(cmd, **kwargs)
            obj = upload()
            with contextlib.redirect_stdout(io.StringIO()), patch.object(analysis.subprocess,'run',side_effect=broken):
                self.post(obj)
                self.finish(obj['id'])
            self.assertEqual(list((self.root/'state/brain').iterdir()),[])
            self.assertFalse(self.jobs.marker.exists())

    def test_undeletable_session_stops_without_overwriting_journal(self):
        store = self.root/'state/conversations'
        self.mode('hold')
        obj, following = upload(), upload()
        self.post(obj)
        eventually(lambda: (self.root/'created').exists())
        store.chmod(0o500)
        try:
            (self.root/'release').touch()
            self.finish(obj['id'],'failed')
            self.assertTrue(self.jobs.marker.exists())
            self.post(following)
            time.sleep(.2)
            self.assertEqual((self.starts(),self.state(following['id'])['state']),(1,'waiting'))
        finally:
            store.chmod(0o700)
        self.finish(following['id'])
        self.assert_cleaned()

    def test_expiry_without_polling_job(self):
        obj = upload()
        self.post(obj)
        self.finish(obj['id'])
        self.now += 86399
        self.assertEqual(self.state(obj['id'])['state'],'done')
        self.now += 1
        eventually(lambda: not list(self.jobs.saved.iterdir()))
        self.assertEqual(self.req('GET','/v1/looks/'+obj['id']),(404,None))

    def test_handshake_header_and_body_deadlines(self):
        self.cfg.update(handshake_seconds=.8, header_seconds=.8, body_seconds=.8, max_connections=2)
        with socket.create_connection(('127.0.0.1',self.port),timeout=2) as stalled, self.raw() as header:
            header.sendall(b'GET /')
            time.sleep(.45)
            header.sendall(b'v1/')
            with self.assertRaises((OSError,ssl.SSLError)):
                self.raw().close()
            self.assertEqual(stalled.recv(1),b'')
            header.settimeout(.3)
            self.assertEqual(header.recv(1),b'')
        with self.raw() as s:
            s.sendall(('POST /v1/looks HTTP/1.1\r\nAuthorization: Bearer '+self.token+
                       '\r\nContent-Length: 2048\r\nExpect: 100-continue\r\n\r\n').encode())
            self.assertIn(b'100 Continue',s.recv(1024))
            s.sendall(b'{')
            time.sleep(.45)
            s.sendall(b' ')
            s.settimeout(.6)
            self.assertIn(b'503',s.recv(1024))
        self.assertEqual(self.req('GET','/v1/ping')[0],200)

    def slow_upload(self, data, size):
        s = self.raw()
        s.sendall(f'POST /v1/looks HTTP/1.1\r\nAuthorization: Bearer {self.token}\r\nContent-Length: {size}\r\n\r\n'.encode()+data)
        return s

    def test_phone_that_vanished_midway_frees_the_line_but_a_slow_one_gets_time(self):
        self.cfg.update(body_seconds=6, idle_seconds=.4)
        obj = upload()
        data = json.dumps(obj).encode()
        with self.slow_upload(data[:40], len(data)):
            eventually(lambda: self.jobs.uploading)
            start = time.monotonic()
            self.assertEqual(self.post(upload())[0],202)  # 断线的那条占着位置，没动静了就得让开
            self.assertLess(time.monotonic()-start,2)
        obj = upload()
        data = json.dumps(obj).encode()
        with self.slow_upload(data[:20], len(data)) as s:
            for at in range(5):  # 慢，但一直在传，加起来比没动静的时限长得多
                time.sleep(.2)
                s.sendall(data[20+at:21+at])
            s.sendall(data[25:])
            self.assertIn(b' 202 ',s.recv(1024))

    def test_stranger_holding_connections_does_not_lock_the_owner_out(self):
        server = Server(dict(self.cfg, listen='::'), self.secrets, self.jobs)
        thread = threading.Thread(target=server.serve_forever, args=(.025,))
        thread.start()
        port, strangers = server.server_address[1], []
        try:
            for _ in range(12):
                strangers.append(socket.create_connection(('127.0.0.1',port),timeout=2))
            conn = http.client.HTTPSConnection('::1', port, context=self.tls, timeout=2)
            with contextlib.closing(conn):
                conn.request('GET','/v1/ping',headers={'Authorization':'Bearer '+self.token})
                self.assertEqual(conn.getresponse().status,200)
            turned_away = 0
            for s in strangers:
                s.settimeout(.05)
                with contextlib.suppress(socket.timeout):
                    turned_away += s.recv(1) == b''
            self.assertEqual(turned_away,8)
        finally:
            for s in strangers:
                s.close()
            server.shutdown()
            server.server_close()
            thread.join()
        self.assertEqual(server.busy,[])

    def test_every_way_out_gives_the_connection_back(self):
        def knock(data):
            with socket.create_connection(('127.0.0.1',self.port),timeout=2) as s, contextlib.suppress(OSError):
                s.sendall(data)
                s.recv(64)
        for _ in range(6):
            knock(b'not a handshake')
            with contextlib.redirect_stdout(io.StringIO()), patch.object(threading.Thread,'start',side_effect=RuntimeError("can't start new thread")):
                knock(b'x')
            with contextlib.redirect_stdout(io.StringIO()), patch.object(self.server,'route',side_effect=KeyError('bug')), contextlib.suppress(OSError, http.client.HTTPException):
                self.req('GET','/v1/ping')
            self.assertEqual(self.req('GET','/v1/ping')[0],200)
        eventually(lambda: not self.server.busy)

    def test_one_household_counts_as_one_source(self):
        same = origin('2001:db8:1:2::5')
        self.assertEqual(origin('2001:db8:1:2:ffff:1:2:3%en0'),same)
        self.assertNotEqual(origin('2001:db8:1:3::5'),same)
        self.assertEqual(origin('::ffff:203.0.113.9'),origin('203.0.113.9'))
        self.assertNotEqual(origin('203.0.113.8'),origin('203.0.113.9'))

    def test_restart_marks_unfinished_and_keeps_completed(self):
        root = self.root/'reboot'
        saved = root/'records'
        saved.mkdir(parents=True)
        scratch = root/'work/upload-left'
        scratch.mkdir(parents=True)
        (scratch/'private.jpg').write_bytes(JPEG)
        ids = {}
        for state in ('waiting','looking','done','expired'):
            key = ids[state] = str(uuid.uuid4())
            record = dict(id=key,state='done' if state=='expired' else state,started=0,finished=0,
                          elapsed=0,result=None,error='')
            if state in ('done','expired'):
                record.update(finished=self.now-(86401 if state=='expired' else 9),result=result())
            if state=='looking':
                record['started'] = self.now-7
            (saved/(key+'.json')).write_text(json.dumps(record))
        recovered = Jobs(root,self.cfg,clock=lambda: self.now)
        try:
            for state in ('looking','waiting'):
                self.assertEqual(recovered.reply(ids[state],True)['state'],'failed')
                self.assertIn('重新启动',recovered.reply(ids[state],True)['error'])
            self.assertEqual(recovered.reply(ids['looking'],True)['seconds'],7)
            self.assertEqual(recovered.reply(ids['done'],True)['result'],result())
            with self.assertRaises((RequestError, ValueError)):
                recovered.reply(ids['expired'],True)
            self.assertEqual(list(recovered.work.iterdir()),[])
            self.assertEqual(self.starts(),0)
        finally:
            recovered.close()

    def test_restart_names_what_was_left_unfinished(self):
        root = self.root/'reboot'
        (root/'records').mkdir(parents=True)
        ids = {}
        for kind in UPLOADS:
            key = ids[kind] = str(uuid.uuid4())
            record = dict(id=key,kind=kind,state='looking',started=self.now,finished=0,elapsed=0,result=None,error='')
            if kind == 'move':
                del record['kind']  # 旧版服务留下的记录没有这一项
            (root/'records'/(key+'.json')).write_text(json.dumps(record))
        recovered = Jobs(root,self.cfg,clock=lambda: self.now)
        try:
            told = {kind:recovered.reply(key,True)['error'] for kind, key in ids.items()}
        finally:
            recovered.close()
        self.assertEqual(told['move'],'服务器重新启动了，请重新提交这段视频。')
        for kind, subject in (('body','体测单'), ('advice','健身报告')):
            self.assertIn(subject,told[kind])
            self.assertIn('重新启动',told[kind])
            self.assertNotRegex(told[kind],'视频|画面')

    def test_killed_server_recovers_accepted_upload(self):
        with socket.socket() as listener:
            listener.bind(('127.0.0.1', 0))
            self.port = listener.getsockname()[1]
        cfg = dict(self.cfg, port=self.port, min_available_mib=1, memory_poll_seconds=.05, model_timeouts=dict.fromkeys(self.models,20), total_seconds=60)
        credentials = self.root/'credentials'
        credentials.mkdir(mode=0o700)
        for name in ('cert.pem', 'key.pem', 'token'):
            (credentials/name).write_bytes((self.secrets/name).read_bytes())
        (credentials/'config.json').write_text(json.dumps(cfg))
        state = self.root/'process-state'
        self.use_state(state)
        self.mode('hold')
        self.by_model(['quota'])
        cmd = [sys.executable, '-B', str(DEFAULTS.with_name('coach.py')), '--state', str(state)]

        def ready():
            try:
                return self.req('GET','/v1/ping')[0] == 200
            except OSError:
                return False

        obj = upload()
        for boot in range(2):
            proc = subprocess.Popen(cmd, env=dict(os.environ, CREDENTIALS_DIRECTORY=str(credentials)),
                                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            try:
                eventually(ready)
                if boot == 0:
                    self.assertEqual(self.post(obj)[0],202)
                    self.assertTrue(any((state/'work').rglob('*.jpg')))
                    eventually(lambda: (self.root/'created').exists() and len((self.root/'created').read_text().splitlines()) == 2)
                    proc.kill()
                    proc.wait(timeout=5)
                    # 云机器由 systemd 收进程组，这里只结束刚才假 agy 写下的那一个。
                    os.killpg(int((self.root/'starts').read_text().splitlines()[-1]), 9)
                else:
                    eventually(lambda: not (state/'cleanup.json').exists())
                    self.assert_cleaned()
                    self.assertEqual(self.state(obj['id'])['state'],'failed')
                    self.assertEqual(list((state/'work').iterdir()),[])
                    self.mode('success')
                    second = upload()
                    self.post(second)
                    self.finish(second['id'])
                    self.assertEqual(self.tried(),[self.models[0],self.models[1],self.models[1]])
            finally:
                if proc.poll() is None:
                    proc.terminate()
                proc.wait(timeout=5)


class TestFakeServer(unittest.TestCase):
    def setUp(self):
        self.server = http.server.ThreadingHTTPServer(('127.0.0.1',0),fake.Handler)
        self.server.authorization, self.server.scenario = b'Bearer demo', 'normal'
        self.server.jobs, self.server.lock = {}, threading.Lock()
        thread = threading.Thread(target=self.server.serve_forever, args=(.025,))
        thread.start()
        self.addCleanup(thread.join)
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)

    def req(self, method, path, obj=None):
        conn = http.client.HTTPConnection('127.0.0.1',self.server.server_port,timeout=5)
        with contextlib.closing(conn):
            conn.request(method, path, json.dumps(obj) if obj else None, {'Authorization':'Bearer demo'})
            reply = conn.getresponse()
            data = reply.read()
            return reply.status, json.loads(data) if data else None

    def post(self, obj):
        return self.req('POST','/v1/looks',obj)

    def age(self, obj, seconds):
        _, *rest = self.server.jobs[obj['id']]
        self.server.jobs[obj['id']] = (time.monotonic()-seconds,*rest)

    def test_repost_carries_the_same_answer_as_get(self):
        for note, state, key in (('','done','result'), ('失败','failed','error')):
            obj = upload(guide='', note=note, frames=[frame(0)])
            self.assertEqual(self.post(obj),(202,dict(id=obj['id'],state='waiting',ahead=0)))
            for seconds, expected in ((3,'looking'),(8,state)):
                self.age(obj,seconds)
                reply = self.post(obj)
                self.assertEqual(reply,(202,self.req('GET','/v1/looks/'+obj['id'])[1]))
                self.assertEqual(reply[1]['state'],expected)
            self.assertTrue(reply[1][key])

    def test_big_upload_waits_until_the_look_is_over(self):
        first, small = upload(frames=[frame(0)]), upload(frames=[frame(0)])
        big = upload(frames=[frame(0,padded_jpeg(60000))])
        self.post(first)
        with patch.object(fake,'WAIT',.3,create=True):
            self.assertEqual(self.post(big)[0],503)
        self.assertNotIn(big['id'],self.server.jobs)
        self.assertEqual(self.post(small)[0],202)
        self.age(small,8)
        self.age(first,6.5)
        start = time.monotonic()
        self.assertEqual(self.post(big)[0],202)
        self.assertGreater(time.monotonic()-start,.3)

    def done(self, obj):
        self.assertEqual(self.post(obj),(202,dict(id=obj['id'],state='waiting',ahead=0)))
        self.age(obj,8)
        return self.post(obj)[1]

    def test_made_up_answers_pass_the_real_check(self):
        for variant in ('normal','doubt','missing','wrong'):
            self.server.body = variant
            answer = self.done(body_upload())['result']
            self.assertEqual(parse_result(0,dict(status='SUCCESS',response=answer),'',None,0,'body'),answer)
        answer = self.done(advice_upload())['result']
        self.assertEqual(parse_result(0,dict(status='SUCCESS',response=answer),'',None,0,'advice'),answer)
        self.assertTrue(all(answer.values()))

    def test_made_up_report_adds_up_except_when_asked_not_to(self):
        def read(variant):
            self.server.body = variant
            answer = self.done(body_upload())['result']
            return answer, {row['item']:row['value'] for row in answer['values']}
        def wrong(v):
            return [abs(v['weight']-v['lean']-v['fat']) > .2, abs(v['fat_percent']-v['fat']/v['weight']*100) > .3,
                    abs(v['bmi']-v['weight']/(v['height']/100)**2) > .3]
        answer, v = read('normal')
        self.assertEqual((set(v),wrong(v)),(set(analysis.METRICS),[False]*3))
        self.assertTrue(all(row['low'] <= row['high'] and str(row['value']) in row['printed'] for row in answer['values']))
        odd = read('doubt')[1]
        self.assertEqual((wrong(odd),[k for k in v if odd[k] != v[k]]),([True,False,False],['lean']))
        answer, few = read('missing')
        self.assertTrue(few.items() < v.items() and 'weight' in few and answer['unsure'] and not answer['date'])
        answer, none = read('wrong')
        self.assertEqual((answer['is_report'],answer['seen'],none),(False,'no',{}))

    def test_words_in_the_material_choose_what_happens(self):
        for word, state in (('失败','failed'), ('很慢','looking'), ('排队','waiting'), ('正常','done')):
            obj = advice_upload(f'示例材料【测试：{word}】')
            self.post(obj)
            self.age(obj,8)
            self.assertEqual(self.post(obj)[1]['state'],state)
        for word in ('排满了','额度用完'):
            self.assertEqual(self.post(advice_upload(f'【测试：{word}】'))[0],429)
        self.server.scenario, self.server.body = 'failed', 'normal'
        for obj, subject in ((body_upload(),'体测单'), (advice_upload(),'健身报告')):
            error = self.done(obj)['error']
            self.assertIn(subject,error)
            self.assertNotRegex(error,'视频|画面')

    def test_fake_is_as_strict_as_the_real_one(self):
        self.server.body = 'normal'
        self.assertEqual(self.done(video_upload())['result']['seen'],'full')
        for changes in (dict(video='no'), dict(frames=[frame(0),frame(30)]), dict(frames=[frame(.25)]), dict(frames=[frame(0),frame(6.1)]), dict(duration=31)):
            self.assertEqual(self.post(video_upload(**changes))[0],400)
        for obj in (dict(upload(),kind='video'), dict(upload(),kind=[]), body_upload(0), body_upload(5), body_upload(note=''),
                    body_upload(frames=[frame(1)]), body_upload(frames=[frame(0,b'no')]), body_upload(duration=2), advice_upload(''),
                    advice_upload('字'*40001), advice_upload('字\0'), advice_upload(note=''), advice_upload(frames=[])):
            status, reply = self.post(obj)
            self.assertEqual(status,400)
            if obj['kind'] in ('body','advice'):
                self.assertNotRegex(reply['error'],'视频|画面')
        # 手机压不出视频时，三十秒的也只发宫格，隔几张挑一张
        long = upload(grid='2x4',duration=30,frames=[frame(t) for t in (0,5,10,15,20,25)])
        self.assertEqual(TestFrames().parse(long)['duration'],30)
        for obj in (body_upload(1), body_upload(4), advice_upload('字'*40000), upload(kind='move',frames=[frame(0)]), long):
            self.assertEqual(self.post(obj)[0],202)
            self.age(obj,8)


if __name__ == '__main__':
    unittest.main()
