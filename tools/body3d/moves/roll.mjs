// 泡沫轴：上背、大腿前侧、大腿后侧、小腿。轴在垫子上滚，不打滑：身体移多少，轴心就走一半，同时转相应的角度
import { move, arms, legs, both, flat, onElbow, ANKLE, bodyAt } from '../move.mjs'
import { body } from '../body.mjs'
import { add, sub, mul, mix, mv, mt, norm, orth, len, sin, cos, deg, rad, X, Y, Z } from '../math.mjs'
import { box, cyl, mat } from '../gear.mjs'

// ---------- 泡沫轴 ----------
// 直径 14.4 厘米、长 44 厘米，横着放在垫子上。AXLE 轴心多高，PRESS 肉压进去多少
const R = .72, HALF = 2.2, AXLE = .024 + R, PRESS = .08
/** 黑芯，外面一圈蓝色凸块；两头是蓝底上一道白杠，看得出在转（深色模式里黑芯会变成浅灰，白杠直接画在芯上看不清）。z 是轴心的前后位置，a 是往 +z 滚了多少度。 */
function foam(z, a) {
  const at = (x, d, r) => [x, AXLE + r * cos(d), z + r * sin(d)], up = d => [0, cos(d), sin(d)]
  return [cyl([.03 - HALF, AXLE, z], [HALF - .03, AXLE, z], R - .07, 0, .05), ...both(s => [cyl(at(s * (HALF - .05), 0, 0), at(s * (HALF - .012), 0, 0), .54, 8, .01), box(at(s * (HALF - .03), 0, 0), [.03, .48, .13], 3, X, up(a), .03)]),
    ...Array.from({ length: 10 }, (_, i) => a + i * 36).flatMap(d => [-1, 0, 1].map(k => box(at(k * HALF * .667, d, R - .11), [HALF * .333 - .05, .1, .19], 8, X, up(d), .05)))]
}

// ---------- 贴着轴滚 ----------
// START：先随便放在半空，算完再挪到轴上；side：只看侧面，不管左右
const solve = p => body().solve(p), START = { root: [0, 9, 0] }, side = v => [0, v[1], v[2]]
/** 穿过一串点的光滑曲线（最小二乘，n 次多项式），x 从 0 到 1。 */
function curve(ys, n = 7) {
  const u = i => 2 * i / (ys.length - 1) - 1, A = Array.from({ length: n + 1 }, (_, r) => [...Array.from({ length: n + 1 }, (_, c) => ys.reduce((s, _, i) => s + u(i) ** (r + c), 0)), ys.reduce((s, y, i) => s + y * u(i) ** r, 0)])
  A.forEach((row, k) => A.forEach((q, r) => { if (r !== k) { const m = q[k] / row[k]; row.forEach((v, c) => { q[c] -= m * v }) } }))
  return x => A.reduce((s, row, k) => s + row[n + 1] / row[k] * (2 * x - 1) ** k, 0)
}
/** 调一两个角度 v，让 f(v) 的每一项都到 0。 */
function settle(f, v) {
  for (let i = 0; i < 12; i++) {
    const p = f(v); if (Math.max(...p.map(Math.abs)) < 1e-5) break
    const [a, b] = v.map((_, k) => f(v.map((y, j) => y + (j === k ? .2 : 0))).map((y, r) => (y - p[r]) / .2)), D = b && a[0] * b[1] - b[0] * a[1]
    v = b ? [v[0] - (p[0] * b[1] - p[1] * b[0]) / D, v[1] - (p[1] * a[0] - p[0] * a[1]) / D] : [v[0] - p[0] / a[0]]
  }
  return v
}
/**
 * 轴压着骨头 bone，从离关节 from 的地方滚到 to。
 *   front 贴着轴的是骨头的前面（1）还是后面（-1），flesh 是会碰到轴的部位
 *   shape (x, 角度) => 姿势，不写 root。x 从 0（在 from）到 1（在 to）；角度是要解的一两个数，从 start 试起
 *   goal  (姿势, x) => 每一项还差多少，例如肩膀到手肘差多少才正好一条大臂长：手、前臂就这样钉在地上
 * 先量出皮肤的形状，再从 from 一格一格滚到 to。不打滑就是：轴心在骨头上走的路 = 半径 ×（轴转的角度 - 骨头转的角度），在地上走的路 = 半径 × 轴转的角度。
 * 返回 x => { p 姿势, z 轴心, a 轴转了多少度 }。
 */
function rolling({ bone, from, to, front, flesh, shape, goal, start }) {
  const N = 24, xs = Array.from({ length: N + 1 }, (_, i) => i / N), next = { thighL: 'shinL', shinL: 'footL' }[bone], along = next ? norm(sub(bodyAt(next), bodyAt(bone))) : Y, out = orth([0, 0, front], along)
  // 在骨头自己的坐标里，轴压在 x 处时轴心在哪
  const S0 = solve({ ...START, ...shape(.5, start) }), M0 = mt(S0.R[bone]), { flesh: skin } = body(), V = skin.points(S0, flesh.flatMap(f => skin.part(f, '', 1))).filter(v => Math.abs(v[0]) < HALF).map(v => mv(M0, sub(v, side(S0.P[bone]))))
  const spot = (x, w) => add(mul(along, mix(from, to, x)), mul(out, w)), near = c => V.reduce((d, v) => Math.min(d, Math.hypot(v[1] - c[1], v[2] - c[2])), 9)
  const off = curve(xs.map(x => { let lo = 0, hi = 4; for (let i = 0; i < 22; i++) { const w = (lo + hi) / 2; near(spot(x, w)) < R - PRESS ? lo = w : hi = w } return lo })), at = x => spot(x, off(x))
  /** 轴心在 z 时，把身体放到轴上。 */
  const put = (x, v, z) => { const p = { ...START, ...shape(x, v) }, S = solve(p), c = add(side(S.P[bone]), mv(S.R[bone], at(x))); return { ...p, root: add(p.root, [0, AXLE - c[1], z - c[2]]) } }
  const tilt = p => { const M = solve(p).R[bone]; return deg(Math.atan2(M[2][1], M[1][1])) }, way = -Math.sign(mv(S0.R[bone], along)[2]), rows = []
  let v = start, z = 0, a = 0, path = 0, t0
  for (const x of xs) {
    if (x) path += len(sub(at(x), at(x - 1 / N)))
    for (let i = 0; i < 4; i++) { v = settle(q => goal(solve(put(x, q, z)), x), v); const t = tilt(put(x, v, z)); t0 ??= t; a = way * deg(path / R) + t - t0; z = R * rad(a) }
    rows.push([z, a, ...v])
  }
  const [zs, as, ...vs] = rows[0].map((_, i) => curve(rows.map(r => r[i])))
  return x => ({ p: put(x, vs.map(f => f(x)), zs(x)), z: zs(x), a: as(x) })
}
/** 登记一个滚动动作：从 from 慢慢滚到 to，再滚回来。bed 是垫子的前后范围。用到时才算。 */
function rollMove(id, { bed, ...m }, r) {
  let run; const now = t => (run ??= rolling(r))(.5 - .5 * cos(360 * t))
  move(id, { loop: 7, thumb: .25, still: true, work: () => .4, ...m, pose: t => now(t).p, gear: (S, t) => { const { z, a } = now(t); return [mat(...bed), foam(z, a)] } })
}

// ---------- 上背 ----------
// 仰卧，两手叠在后脑勺下面托住头，手肘朝天花板；脚踩实不动，屁股离垫子 8 厘米。脚蹬着让身体前后移，轴只在肩胛骨那一段来回，不到腰，也不到脖子
/** 一只手托着头：at 手掌、to 指尖、n 手背的方向都是头的坐标。两只手是一起试出来的：左手贴着头皮，右手叠在左手外面，都不插进去，手腕不别着，两个手肘左右对称。 */
const cradle = (s, at, to, n, curl, pole) => ({ on: 'head', ...flat(s, at, to, n), curl, thumbUp: 0, pole, soft: 60 })
const headrest = { armL: cradle(1, [.3, 16.03, -.17], [-1, -.2, -.4], [.38, .24, -1], .1, [.69, .48, 1]), armR: cradle(-1, [-.25, 15.86, -.36], [1, .1, -.2], [-.43, .05, -1], .08, [-.66, .61, 1]) }
rollMove('foam-roll-back', { on: 'midBack / glutes', cam: [100, 11], loop: 6, bed: [-5.3, 12.2], ref: 'Rhomboids-SMR' }, {
  bone: 'chest', from: .9, to: 2.2, front: -1, flesh: ['torso', 'upper'], start: [8],
  shape: (x, [up]) => ({ hips: [up - 90], chest: [up - 88], head: [-74], ...headrest, ...legs(s => ({ foot: [s * 1.2, ANKLE, 10.2], out: 6, pole: [s * .12, 1, .2] })) }),
  goal: S => [S.P.hips[1] - 1.2] })

// ---------- 大腿前侧 ----------
// 前臂和手掌平放在地上不动，身体从头到脚一条线，脚离地。大臂绕着手肘前后摆，把身体推来推去
const ELBOW = [1.75, .5, 8.0], UPPER = len(sub(bodyAt('foreArmL'), bodyAt('upArmL'))), FORE = len(sub(bodyAt('handL'), bodyAt('foreArmL')))
rollMove('foam-roll-quads', { on: 'quads / abs', cam: [72, 13], bed: [-6.6, 12.4], ref: 'Quadriceps-SMR' }, {
  bone: 'thighL', from: 1.35, to: 3.35, front: 1, flesh: ['legs', 'hips'], start: [85],
  shape: (x, [p]) => ({ hips: [p], chest: [p - 1], head: [p - mix(16, 12, x)], ...legs(() => ({ flex: 1, abd: 1, knee: 7, ankle: 48 })),
    ...arms(s => onElbow([s * ELBOW[0], ELBOW[2]], Z, [-s, .09, 0], { fore: norm([-s * .06, -.042, 1]), ext: 7.5, curl: .08, thumbUp: 22, shrug: mix(12, -8, x) })) }),
  goal: S => [len(sub(S.P.upArmL, ELBOW)) - UPPER] })

// ---------- 大腿后侧、小腿 ----------
// 坐着，两手撑在身后不动，指尖朝外后方，手臂接近伸直，靠肩膀前后摆把身体推来推去。
// 往后滚到头时，上身立起来、肩膀往下压、屁股低一点（离垫子还有 5 厘米多），肩膀才正好停在手的正上方；身体要是照原样平着往后移，肩膀会跑到指尖外面，手腕就折过头了
const palms = (z, x) => arms(s => ({ ...flat(s, [s * 2.25, 0, z], [s * .6, 0, -.8]), pole: [s * .25, .1, -1], soft: 5, shrug: mix(-4, -10, x) }))
/** 手撑在 z 不动、手肘只弯 10 度，肩膀还差多远。 */
const propped = (S, z) => len(sub(S.P.upArmL, add([2.25, .12, z], sub(S.P.handL, S.grip.L.o)))) - Math.sqrt(UPPER ** 2 + FORE ** 2 + 2 * UPPER * FORE * cos(10))
const sitBack = lean => ({ hips: [-lean], chest: [6 - lean], head: [-lean * .4] })

const HAM = -6.5
rollMove('foam-roll-hams', { on: 'hams / triceps', cam: [84, 12], bed: [-8.6, 7.6], ref: 'Hamstring-SMR' }, {
  bone: 'thighL', from: 1.15, to: 2.8, front: -1, flesh: ['legs', 'hips'], start: [35],
  shape: (x, [lean]) => ({ ...sitBack(lean), ...legs(() => ({ flex: mix(98, 100.5, x) - lean, abd: 1, knee: 18, ankle: 12 })), ...palms(HAM, x) }),
  goal: S => [propped(S, HAM)] })

const CALF = -10.5
rollMove('foam-roll-calves', { on: 'calves / triceps', cam: [84, 12], bed: [-12.9, 4.6], ref: 'Calves-SMR' }, {
  bone: 'shinL', from: 1.1, to: 2.8, front: -1, flesh: ['shins', 'feet'], start: [35, 8],
  shape: (x, [lean, up]) => ({ ...sitBack(lean), ...legs(() => ({ flex: 90 - lean + up, abd: 1, knee: 8, ankle: 14 })), ...palms(CALF, x) }),
  goal: (S, x) => [propped(S, CALF), S.P.thighL[1] - mix(1.75, 1.45, x)] })
