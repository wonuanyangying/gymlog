"""重新生成桌面图标：在工程根目录运行 python3 tools/icon/make.py，不用装别的东西。

白底，微笑壶铃，颜色绕着壶铃走一圈：上红、左黄、左下绿、右蓝。改颜色改 RING，改造型改 OUTER、HOLE、EYE、MOUTH。
画布 108×108，桌面上只露出中间 72×72，图形要在离中心 33 以内。
眼睛和嘴是画上去的白色，不是挖的洞：深色模式的启动画面会去掉白底，挖洞的话脸会变黑。
"""
import math
import os

RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/res/drawable/")
RED, BLUE, GREEN, YELLOW = "#FC413D", "#3186FF", "#10BD5C", "#FFC800"
CENTER = (55, 31.5)  # 转圈的中心藏在把手横梁里，上面盖着实心的红，看不到颜色挤在一起的那个点
# 从正上方顺时针走一圈，数字是走到几分之几。黄到蓝中间要过绿，直接混会发灰
RING = [(0, RED), (.28, RED), (.335, "#F5528F"), (.365, "#9A6CF6"), (.39, BLUE), (.485, BLUE), (.52, "#10B6C6"), (.556, GREEN),
        (.582, "#A9DB2A"), (.603, YELLOW), (.67, YELLOW), (.715, "#FF7F28"), (.76, RED), (1, RED)]
SOFT = .017  # 颜色交界抹开多少
STEPS = 36  # 要能被 4 整除，下面要转四分之一圈

# 右半边从上中走到下中，左半边镜像
OUTER = [(54, 28), ((61.6, 28),), ((67.4, 28), (71, 32), (70.1, 37.4)), ((69.2, 42.9),), ((68.8, 45.4), (69.4, 47.2), (71, 49.1)),
         ((74.3, 52.9), (76.2, 57.6), (76.2, 62.8)), ((76.2, 73.1), (69.4, 80), (60.6, 80)), ((54, 80),)]
HOLE = [(54, 36.2), ((59.4, 36.2),), ((61.4, 36.2), (62.5, 37.4), (62.2, 39.3)), ((61.7, 42.5),), ((61.4, 44.2), (60.4, 45), (58.8, 44.7)),
        ((57.2, 44.4), (55.6, 44.2), (54, 44.2))]
EYE = (8.8, 59.4, 4.9, 7.6)  # 离中线多远、高度、宽、高
MOUTH = [(47.5, 68), (50.425, 73.625), (57.575, 73.625), (60.5, 68)]
MOUTH_WIDTH = 4.6


# ---------- 颜色：在 OKLab 里混，过渡才匀 ----------
def lab(h):
    r, g, b = [(c / 12.92 if c <= .04045 else ((c + .055) / 1.055) ** 2.4) for c in (int(h[i:i + 2], 16) / 255 for i in (1, 3, 5))]
    l, m, s = [x ** (1 / 3) for x in (.4122214708 * r + .5363325363 * g + .0514459929 * b, .2119034982 * r + .6806995451 * g + .1073969566 * b, .0883024619 * r + .2817188376 * g + .6299787005 * b)]
    return .2104542553 * l + .7936177850 * m - .0040720468 * s, 1.9779984951 * l - 2.4285922050 * m + .4505937099 * s, .0259040371 * l + .7827717662 * m - .8086757660 * s


def rgb(L, a, b):
    l, m, s = [x ** 3 for x in (L + .3963377774 * a + .2158037573 * b, L - .1055613458 * a - .0638541728 * b, L - .0894841775 * a - 1.2914855480 * b)]
    line = (4.0767416621 * l - 3.3077115913 * m + .2309699292 * s, -1.2684380046 * l + 2.6097574011 * m - .3413193965 * s, -.0041960863 * l - .7034186147 * m + 1.7076147010 * s)
    return "%02X%02X%02X" % tuple(round(255 * (12.92 * c if c <= .0031308 else 1.055 * c ** (1 / 2.4) - .055)) for c in (max(0, min(1, c)) for c in line))


def between(c0, c1, t):
    """往色相环上靠一些，不走灰的那条直线。"""
    p, q = lab(c0), lab(c1)
    L, a, b = (x + (y - x) * t for x, y in zip(p, q))
    vivid, now = math.hypot(*p[1:]) * (1 - t) + math.hypot(*q[1:]) * t, math.hypot(a, b)
    k = 1 + (vivid / now - 1) * .75 if now > 1e-6 else 1
    return lab("#" + rgb(L, a * k, b * k))


def ring():
    """走一圈的颜色，抹掉折角，再转四分之一圈：安卓从正右方开始数。"""
    n = 720
    colors = []
    for i in range(n):
        k = max(j for j in range(len(RING) - 1) if RING[j][0] <= i / n + 1e-9)
        (o0, c0), (o1, c1) = RING[k], RING[k + 1]
        colors.append(between(c0, c1, (i / n - o0) / (o1 - o0)))
    reach = int(3 * SOFT * n)
    weight = {j: math.exp(-.5 * (j / n / SOFT) ** 2) for j in range(-reach, reach + 1)}
    total = sum(weight.values())
    stops = [rgb(*(sum(w * colors[(i * n // STEPS + j) % n][axis] for j, w in weight.items()) / total for axis in range(3))) for i in range(STEPS)]
    return [(i / STEPS, "#" + stops[(i + STEPS // 4) % STEPS]) for i in range(STEPS + 1)]


def fade(color, hold=0.0, n=8):
    """从实色慢慢化到透明。"""
    return [(0, color)] + [(hold + (1 - hold) * i / n, "#%02X%s" % (round(255 * (1 - (i / n) ** 2 * (3 - 2 * i / n))), color[1:])) for i in range(n + 1)][0 if hold else 1:]


# ---------- 造型 ----------
def mirrored(half):
    point = lambda p: "%g,%g" % p
    flip = lambda p: (round(108 - p[0], 3), p[1])
    ends = [half[0]] + [s[-1] for s in half[1:]]
    draw = lambda s: ("L" if len(s) == 1 else "C") + ",".join(map(point, s))
    left = [tuple(flip(p) for p in reversed(half[i][:-1])) + (flip(ends[i - 1]),) for i in range(len(half) - 1, 0, -1)]
    return "M" + point(half[0]) + "".join(map(draw, half[1:])) + "".join(map(draw, left)) + "Z"


def eye(side):
    dx, y, w, h = EYE
    x, r = 54 + side * dx, w / 2
    return "M%g,%gA%g,%g,0,0,1,%g,%gL%g,%gA%g,%g,0,0,1,%g,%gZ" % (x - r, y - h / 2 + r, r, r, x + r, y - h / 2 + r, x + r, y + h / 2 - r, r, r, x - r, y + h / 2 - r)


def mouth():
    """嘴是一条有粗细的弧线，沿着它两边各描一遍，变成能填色也能挖空的形状。"""
    p, r, n = MOUTH, MOUTH_WIDTH / 2, 24
    up, down = [], []
    for i in range(n + 1):
        t = i / n
        x, y = (sum(c * q[axis] for c, q in zip(((1 - t) ** 3, 3 * t * (1 - t) ** 2, 3 * t * t * (1 - t), t ** 3), p)) for axis in (0, 1))
        dx, dy = (sum(c * (b[axis] - a[axis]) for c, a, b in zip(((1 - t) ** 2, 2 * t * (1 - t), t * t), p, p[1:])) for axis in (0, 1))
        k = r / math.hypot(dx, dy)
        up.append((x + dy * k, y - dx * k))
        down.append((x - dy * k, y + dx * k))
    line = lambda ps: "".join("L%.2f,%.2f" % q for q in ps)
    return "M%.2f,%.2f" % up[0] + line(up[1:]) + "A%g,%g,0,0,1,%.2f,%.2f" % (r, r, *down[-1]) + line(down[-2::-1]) + "A%g,%g,0,0,1,%.2f,%.2fZ" % (r, r, *up[0])


BELL = mirrored(OUTER) + mirrored(HOLE)
FACE = eye(-1) + eye(1) + mouth()


# ---------- 写文件 ----------
def path(data, fill):
    return '    <path\n        android:pathData="%s"\n        android:fillType="evenOdd"%s\n' % (data, fill)


def solid(color):
    return '\n        android:fillColor="%s" />' % color


def gradient(kind, where, stops):
    items = "".join('                <item android:offset="%.4g" android:color="%s" />\n' % s for s in stops)
    spot = " ".join('android:%s="%g"' % w for w in where.items())
    return '>\n        <aapt:attr name="android:fillColor">\n            <gradient android:type="%s" %s>\n%s            </gradient>\n        </aapt:attr>\n    </path>' % (kind, spot, items)


def save(name, *paths):
    with open(RES + name, "w") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n<!-- 由 tools/icon/make.py 生成，不要手改 -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
                '    xmlns:aapt="http://schemas.android.com/aapt"\n    android:width="108dp" android:height="108dp"\n    android:viewportWidth="108" android:viewportHeight="108">\n' + "".join(paths) + "</vector>\n")


if __name__ == "__main__":
    save("ic_launcher_foreground.xml",
         path(BELL, gradient("sweep", dict(centerX=CENTER[0], centerY=CENTER[1]), ring())),
         # 上面叠三团化开的颜色：左下的绿、右边的蓝铺成整块，把手的红盖住转圈的中心
         path(BELL, gradient("radial", dict(centerX=42, centerY=75, gradientRadius=21), fade(GREEN))),
         path(BELL, gradient("radial", dict(centerX=73, centerY=67, gradientRadius=24), fade(BLUE))),
         path(BELL, gradient("linear", dict(startX=54, startY=34.5, endX=54, endY=46), fade(RED, .05, 10))),
         path(FACE, solid("#FFFFFF")))
    # 系统的“主题图标”只看形状，所以脸是挖空的
    save("ic_launcher_monochrome.xml", path(BELL + FACE, solid("#FFFFFF")))
