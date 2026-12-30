// 器械。零件只有两种：圆角方块 box、圆角圆柱 cyl（两头磨圆就是胶囊、球），别的都由它们拼。单位分米，尺寸按真实器材。
import { X, Y, Z, add, sub, mul, dot, cross, norm, len, orth, mix, sin, cos, axis, mv, clamp } from './math.mjs'
/** 颜色，第四个数是反光（-1 是墙，亮度均匀）：0 软垫 1 钢架 2 铸铁 3 亮钢 4 地垫 5 墙（镜头转到墙后面时自动不画，侧面的墙也用它） 6 橡胶、把套 7 木头 8 强调色（弹力带、选重销） */
export const COLORS = [[.17,.18,.20,0], [.62,.64,.68,.10], [.24,.25,.28,.05], [.80,.82,.85,.28], [.70,.74,.81,0], [.90,.91,.94,-1], [.30,.31,.34,0], [.70,.56,.42,0], [.20,.46,.86,.05], [.93,.56,.70,.05], [.55,.74,.20,.05]]
export const cyl = (a, b, r, c = 1, e = .04) => ({ k: 'c', a, b, r, c, e: Math.min(e, r, len(sub(b, a)) / 2) })
export const box = (o, h, c = 0, x = X, y = Y, e = .06) => ({ k: 'b', o, h, c, x: norm(x), y: orth(y, norm(x)), e: Math.min(e, ...h) })
export const ball = (o, r, c = 1) => ({ k: 'c', a: add(o, [0,-r,0]), b: add(o, [0,r,0]), r, c, e: r })
/** 沿一串点走的管子，拐弯处是圆的。 */
export const tube = (pts, r = .17, c = 1) => pts.slice(1).map((p, i) => { const d = norm(sub(p, pts[i])); return { k: 'c', a: sub(pts[i], mul(d, r)), b: add(p, mul(d, r)), r, c, e: r } })
/** 机器的摆臂：一头固定在转轴 P 上，朝着 Q 伸出去，长度 L 不变。垫子、把手到转轴的距离多少会变一点，直接连过去杆就会一伸一缩，真机器不会；差的那一点藏在垫子里。 */
export const rod = (P, Q, L, r = .17, c = 1) => tube([P, add(P, mul(norm(sub(Q, P)), L))], r, c)
/** 钢缆、绳子：细，不参加取景和穿模检查。 */
export const cable = (a, b, r = .035, c = 6) => ({ ...cyl(a, b, r, c, .01), thin: 1 })
/** 零件挪一下、绕着竖轴转一下。 */
export const shift = (list, d) => list.flat(9).map(p => p.k === 'c' ? { ...p, a: add(p.a, d), b: add(p.b, d) } : { ...p, o: add(p.o, d) })
export const turn = (list, deg, o = [0,0,0], u = Y) => { if (!deg) return list.flat(9); const m = axis(u, deg), at = p => add(o, mv(m, sub(p, o))); return list.flat(9).map(p => p.k === 'c' ? { ...p, a: at(p.a), b: at(p.b) } : { ...p, o: at(p.o), x: mv(m, p.x), y: mv(m, p.y) }) }
/** 方块朝某个方向的那个面，给 fit 用。 */
export function face(p, dir = Y) {
  const z = cross(p.x, p.y), A = [p.x, p.y, z], i = [0,1,2].reduce((a, b) => Math.abs(dot(A[b], dir)) > Math.abs(dot(A[a], dir)) ? b : a), n = mul(A[i], dot(A[i], dir) > 0 ? 1 : -1), u = (i + 1) % 3, v = (i + 2) % 3
  return { o: add(p.o, mul(n, p.h[i])), n, x: A[u], z: A[v], hw: p.h[u], hl: p.h[v] }
}
/** 模型矩阵（按列）和 [半边长, 圆角]。 */
export function partMatrix(p) {
  if (p.k === 'b') { const z = cross(p.x, p.y); return { m: [...p.x, 0, ...p.y, 0, ...z, 0, ...p.o, 1], s: [...p.h, p.e] } }
  const d = sub(p.b, p.a), l = len(d), y = l ? mul(d, 1 / l) : Y, x = orth(Math.abs(y[1]) > .9 ? X : Y, y), z = cross(x, y); return { m: [...x, 0, ...y, 0, ...z, 0, ...mul(add(p.a, p.b), .5), 1], s: [p.r, l / 2, p.r, p.e] }
}
const two = f => [1, -1].flatMap(f)

// ---------- 手里拿的 ----------
/** 哑铃：中心 o，方向 g。r 是头的半径，12 公斤左右的就是默认大小。 */
export const dumbbell = (o, g, r = .62) => { const u = norm(g), P = k => add(o, mul(u, k)); return [cyl(P(-.7), P(.7), .15, 3), ...two(s => [cyl(P(s * .62), P(s * (.7 + r * .95)), r, 2, .1), cyl(P(s * (.7 + r * .95)), P(s * (.75 + r * .95)), r * .45, 1, .02)])] }
/** 每只手一个哑铃，方向跟着手走。 */
export const dumbbells = (S, r) => two(s => { const h = S.grip[s > 0 ? 'L' : 'R']; return dumbbell(h.o, h.g, r) })
/** 直杆杠铃：half 是杆的半长，plates 是一边的片 [半径, 厚] 从里到外。 */
export const barbell = (o, g = X, { half = 9.1, inner = 6.4, plates = [[2.25, .42], [1.6, .3]], c = 2 } = {}) => {
  const u = norm(g), P = k => add(o, mul(u, k)); return [cyl(P(-inner), P(inner), .14, 3), ...two(s => { let at = inner + .1; return [cyl(P(s * inner), P(s * half), .24, 3), cyl(P(s * (inner - .12)), P(s * inner), .34, 3), ...plates.map(([r, w]) => { const p = cyl(P(s * at), P(s * (at + w)), r, c, .09); at += w + .03; return p }), cyl(P(s * (at + .02)), P(s * (at + .25)), .36, 6)] })]
}
/** 曲杆：中间两段斜的握把。o 中心，g 横向，up 曲杆所在平面里的“上”。 */
export const ezBar = (o, g, up, { half = 6, plates = [[1.35, .36]] } = {}) => {
  const u = norm(g), v = orth(up, u), P = (x, y) => add(add(o, mul(u, x)), mul(v, y)); return [...tube([P(-.45, .18), P(.45, .18)], .13, 3), ...two(s => { let at = 4.3; return [...tube([P(s * .45, .18), P(s * 1.1, -.12), P(s * 1.9, .22), P(s * 2.7, 0), P(s * 4.2, 0)], .13, 3), cyl(P(s * 4.2, 0), P(s * half, 0), .22, 3), ...plates.map(([r, w]) => { const p = cyl(P(s * at, 0), P(s * (at + w), 0), r, 2, .08); at += w + .03; return p })] })]
}
/** 两手一起握的曲杆：手臂里写 tilt: 23，握把的斜度就和手对上；两手离中间 1.5。 */
export const ezHeld = (S, opt) => { const a = sub(S.grip.L.o, S.grip.R.o), u = norm(a), q = S.grip.L.g, up = orth(dot(q, u) > 0 ? q : mul(q, -1), u); return ezBar(add(mul(add(S.grip.L.o, S.grip.R.o), .5), mul(up, -.05)), u, up, opt) }
/** 壶铃：手握在 o，g 是提手方向，down 是铃身垂下去的方向。 */
export const kettlebell = (o, g, down, r = .95) => { const u = norm(g), d = orth(down, u), P = (x, y) => add(add(o, mul(u, x)), mul(d, y)); return [ball(P(0, r + .85), r, 2), cyl(P(0, r * 1.7 + .85), P(0, r * 1.93 + .85), r * .62, 2), ...tube([P(-.42, 0), P(.42, 0)], .16, 2), ...two(s => tube([P(s * .42, 0), P(s * .66, .28), P(s * .52, .95)], .15, 2))] }
export const plate = (o, n, r = 1.6, w = .3) => cyl(add(o, mul(norm(n), -w / 2)), add(o, mul(norm(n), w / 2)), r, 2, .09)
/** D 形拉手：手里的横把，后面两条带子收到 to。 */
export const dHandle = (h, to) => [cyl(add(h.o, mul(h.g, -.58)), add(h.o, mul(h.g, .58)), .16, 6), ...two(s => cable(add(h.o, mul(h.g, s * .55)), to, .05, 0))]
/** 绳子：两股从 to 垂到手里，手的另一头露一个球头。end 1 球头在拇指那头，-1 在小指那头；不写就按绳子的方向猜，手会转半圈的动作（弯举）必须写死，不然中途会翻面。 */
export const rope = (S, to, end) => two(s => { const h = S.grip[s > 0 ? 'L' : 'R'], d = norm(sub(h.o, to)), k = end ?? (dot(h.g, d) > 0 ? 1 : -1), a = add(h.o, mul(h.g, -k * .5)), b = add(h.o, mul(h.g, k * .62)); return [cable(to, a, .1, 0), cyl(a, b, .13, 0, .1), { ...ball(b, .24, 6), end: k }] })
/** 药球、健身球：两手抱着时把 arms 写成 hand 同一个球心、r 球半径、bar 朝上。 */
export const medball = (o, r = 1.2, c = 6) => [ball(o, r, c)]
/** 六角杠：人站在中间，o 是两手中点。 */
export const trapBar = (o, { plates = [[2.25, .42]] } = {}) => { const P = (x, y, z) => add(o, [x, y, z]); return [...two(s => [...tube([P(s * 1.4, -.0, 3.2), P(s * 3.3, 0, 1.5), P(s * 3.3, 0, -1.5), P(s * 1.4, 0, -3.2)], .15, 3), cyl(P(s * 3.3, 0, 0), P(s * 7.6, 0, 0), .24, 3), ...plates.map(([r, w], i) => cyl(P(s * (4.6 + i * .5), 0, 0), P(s * (4.6 + i * .5 + w), 0, 0), r, 2, .09)), cyl(P(s * 2.75, 0, -.75), P(s * 2.75, 0, .75), .15, 6), ...two(k => tube([P(s * 2.75, 0, k * .75), P(s * 3.3, 0, k * .75)], .1, 3))]), ...tube([P(-1.4, 0, 3.2), P(1.4, 0, 3.2)], .15, 3), ...tube([P(-1.4, 0, -3.2), P(1.4, 0, -3.2)], .15, 3)] }
/** 健腹轮：o 轮子中心，g 把手方向。 */
export const abWheel = (o, g = X, r = .95) => { const u = norm(g), P = k => add(o, mul(u, k)); return [cyl(P(-.2), P(.2), r, 2, .12), cyl(P(-.24), P(.24), r * .55, 8, .02), cyl(P(-1.6), P(-.3), .16, 6), cyl(P(.3), P(1.6), .16, 6)] }
/** 双杠：两根平行的杠，y 高，x 半个杠距。 */
export const dipBars = (y = 11, { x = 2.6, z0 = -3, z1 = 3 } = {}) => two(s => [cyl([s * x, y, z0], [s * x, y, z1], .19, 3), ...[z0 + .5, z1 - .5].flatMap(z => tube([[s * x, y, z], [s * x, .2, z]], .2)), ...tube([[s * x, .2, z0 - .6], [s * x, .2, z1 + .6]], .22)])
/** 弹力带：绕着几个点拉直的一条。 */
export const band = pts => pts.slice(1).map((p, i) => ({ ...cyl(pts[i], p, .07, 8, .06), thin: 1 }))

// ---------- 凳子、垫子 ----------
export const mat = (z0 = -9, z1 = 9, w = 3.1) => box([0, .012, (z0 + z1) / 2], [w, .012, (z1 - z0) / 2], 4)
export const wall = (z, w = 7, h = 10) => box([0, h, z], [w, h, .1], 5)
const foot = (z, w = 2.1) => tube([[-w, .17, z], [w, .17, z]], .17)
/** 平凳：y 是垫子上表面的高度，z0 到 z1 是前后范围。top 是可以躺、坐、撑的面。 */
export function flatBench({ y = 4.35, z0 = -8, z1 = 3.6, w = 1.35, x = 0 } = {}) {
  const pad = box([x, y - .3, (z0 + z1) / 2], [w, .3, (z1 - z0) / 2], 0, X, Y, .16), a = z0 + 1.3, b = z1 - 1.3
  return { parts: shift([shift([pad], [-x, 0, 0]), ...tube([[0, y - .7, a], [0, y - .7, b]], .22), ...[a, b].flatMap(z => [...tube([[0, y - .7, z], [0, .2, z]], .22), ...foot(z)])], [x, 0, 0]), top: face(pad) }
}
/**
 * 可调凳：angle 是靠背和地面的夹角（30 上斜，80 接近直立），y 坐垫高度。坐在上面时身体前倾角 = angle - 90。
 * seat、back 是坐面和靠面；tilt 坐垫前沿翘起多少度，防止往下滑。stand 为 false 就不画底架（装在机器上）。
 */
export function inclineBench({ angle = 30, y = 4.3, tilt = angle > 70 ? 4 : 14, long = 8.2, seat = 3.3, w = 1.35, z = -1.15, stand = true } = {}) {
  const H = [0, y, z], v = [0, sin(angle), -cos(angle)], n = [0, cos(angle), sin(angle)], f = [0, sin(tilt), cos(tilt)], m = [0, cos(tilt), -sin(tilt)], th = .3
  const back = box(add(add(H, mul(v, long / 2 + .25)), mul(n, -th)), [w, th, long / 2], 0, X, n, .16), sit = box(add(add(H, mul(f, seat / 2 + .1)), mul(m, -th)), [w, th, seat / 2], 0, X, m, .16)
  const hub = [0, y - .85, z - .1], low = add(add(H, mul(v, long * .62)), mul(n, -.7))
  return { back: face(back, n), seat: face(sit, m), n, parts: [back, sit, ...tube([add(add(H, mul(v, .5)), mul(n, -.7)), add(add(H, mul(v, long * .85)), mul(n, -.7))], .2), ...tube([hub, add(add(H, mul(f, seat * .8)), mul(m, -.75))], .2), ...(stand ? [...tube([[0, .2, z + 3], [0, .2, Math.min(z - 4.2, low[2] - .3)]], .22), ...tube([hub, [0, .2, z + .3]], .24), ...tube([low, [0, .2, Math.min(z - 3.4, low[2])]], .18), ...foot(z + 3), ...foot(Math.min(z - 4.2, low[2] - .3))] : tube([hub, add(add(H, mul(v, .5)), mul(n, -.7))], .2))] }
}
/** 踏板、跳箱。 */
export const step = (o, h, c = 6) => { const p = box(o, h, c, X, Y, .1); return { parts: [p], top: face(p) } }

// ---------- 架子和龙门架 ----------
/**
 * 绳索架：一根立柱、一个滑轮、一摞配重。默认站在 (x, z)、滑轮朝 -z（人站在它前面，z 小的那边）；face 把整个架子绕竖轴转多少度
 * （90 朝 -x，-90 朝 +x，180 朝 +z）。h 滑轮高度，arm 滑轮伸出多远。
 * 返回 { pulley 滑轮位置, parts 架子, pull(p, rest) } ：pull 画出从滑轮到 p 的钢缆，钢缆比 rest 长多少配重就升多少。
 */
export function tower({ x = 0, z = 8, h = 18.5, face: deg = 0, top = 21, arm = .9 } = {}) {
  const w = .85, back = .55, at = l => turn(shift(l, [x, 0, z]), deg, [x, 0, z]), P = [0, h, -arm], pulley = at([ball(P, 0)])[0].a
  const frame = at([...two(s => cyl([s * w, .2, 0], [s * w, top, 0], .19)), cyl([-w - .19, top, 0], [w + .19, top, 0], .19), ...two(s => cyl([s * .42, .5, back], [s * .42, top - .2, back], .07, 3)), ...tube([[-1.9, .19, 0], [1.9, .19, 0]], .19), ...tube([[0, .19, -1.9], [0, .19, 1.7]], .19), box([0, h, -.1], [w + .1, .42, .28], 6, X, Y, .08), cyl([-.09, h, -arm], [.09, h, -arm], .38, 2, .05), box([0, h, -arm * .55], [.13, .16, arm * .45], 1), box([0, 1.35, back], [.72, .95, .36], 2, X, Y, .04)])
  const plates = up => at([{ ...box([0, 2.55 + clamp(up, 0, 12), back], [.72, .2, .36], 2, X, Y, .04), aside: 1 }, { ...cyl([0, 2.7 + clamp(up, 0, 12), back], [0, top - .1, back], .035, 3), thin: 1 }])
  return { pulley, parts: frame, pull: (p, rest) => [{ ...cable(add(pulley, [0, h > 12 ? -.3 : h < 3 ? .3 : 0, 0]), p), slack: rest === undefined ? 0 : rest - len(sub(p, pulley)) }, ...plates(rest === undefined ? 0 : Math.max(0, len(sub(p, pulley)) - rest))] }
}
/** 固定器械背后的配重箱：o 底座中心，up 升起多高，h 多高，face 绕竖轴转多少度。最低也悬着 3 厘米：一组中间配重片不落到底。 */
export const stack = (o, up = 0, { h = 11, face: deg = 0 } = {}) => turn(shift([box([0, .12, 0], [1.25, .12, .75], 1), ...two(s => [cyl([s * 1.1, .2, 0], [s * 1.1, h, 0], .17), cyl([s * .5, .2, 0], [s * .5, h, 0], .07, 3)]), box([0, h, 0], [1.27, .18, .3], 1), box([0, 1.35, 0], [.82, 1.1, .46], 2, X, Y, .04), { ...box([0, 3.02 + clamp(up, 0, 6), 0], [.82, .22, .46], 2, X, Y, .04), aside: 1 }, { ...cyl([0, 3.2 + clamp(up, 0, 6), 0], [0, h, 0], .04, 3), thin: 1 }], o), deg, o)
/** 力量架的两根立柱，杠可以放在 y 高的挂钩上。 */
export const uprights = (z, x = 5.6, top = 13, y = 9) => two(s => [cyl([s * x, .2, z], [s * x, top, z], .28), ...tube([[s * x, .2, z - 2.4], [s * x, .2, z + 2.4]], .22), box([s * x, y - .22, z + .42], [.16, .12, .3], 6), box([s * x, y + .06, z + .72], [.16, .32, .08], 6)])
/** 史密斯机：两根竖轨在 z 处，杠高 y。side 为 1 时后面的框架在 -z 一侧。 */
export const smith = (z, y, { x = 6.1, top = 21.5, side = 1, plates = [[2.25, .42]] } = {}) => [
  ...two(s => [cyl([s * x, .3, z], [s * x, top, z], .11, 3), cyl([s * (x + .55), .2, z - side * 1.3], [s * (x + .55), top, z - side * 1.3], .26), ...tube([[s * (x + .55), .2, z - side * 3.4], [s * (x + .55), .2, z + side * 2.6]], .24), cyl([s * x, top, z], [s * (x + .55), top, z - side * 1.3], .16), cyl([s * x, .35, z], [s * (x + .55), .2, z - side * 1.3], .16)]), ...tube([[-x - .55, top, z - side * 1.3], [x + .55, top, z - side * 1.3]], .26), ...tube([[-x - .55, .2, z - side * 3.4], [x + .55, .2, z - side * 3.4]], .22),
  cyl([-x - 2.6, y, z], [x + 2.6, y, z], .15, 3), ...two(s => [box([s * x, y, z], [.3, .55, .3], 2, X, Y, .08), ...plates.map(([r, w], i) => cyl([s * (x + 1.05 + i * .5), y, z], [s * (x + 1.05 + i * .5 + w), y, z], r, 2, .09))])]
/** 单杠。 */
export const pullBar = (y, z = 0, x = 6) => [cyl([-x, y, z], [x, y, z], .16, 3), ...two(s => [cyl([s * x, .2, z], [s * x, y + .2, z], .26), ...tube([[s * x, .2, z - 3], [s * x, .2, z + 3]], .24)])]
export { X, Y, Z }
