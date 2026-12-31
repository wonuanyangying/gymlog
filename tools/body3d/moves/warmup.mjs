// 核心补充和热身：抗旋推、伐木、体侧屈、农夫行走、转体、摆腿、髋绕环、毛毛虫、踝、胸椎旋转、俯卧 Y 字
import { move, arms, legs, both, stand, toes, onBall, flat, boardAt, ANKLE, bodyAt, middle } from '../move.mjs'
import { FLOOR } from '../fit.mjs'
import { hang, keys, rotFor, fourPoint, twisted, pin, overHand, lane } from '../lib.mjs'
import { add, sub, mul, mix, mv, norm, orth, euler, sin, cos, clamp, bump, hop, ramp, X, Y, Z } from '../math.mjs'
import { dumbbell, dumbbells, cyl, box, tube, tower, mat, wall, cable } from '../gear.mjs'

// ---------- 核心 ----------
/** 两手一上一下叠着握一个把手：o 把手中心，u 把手从下到上的方向（左手在上）。 */
const stack2 = (o, u, more = () => ({})) => arms(s => ({ hand: add(o, mul(norm(u), s * .5)), bar: u, ...more(s) }))
/** 两手叠握的长 D 形把手，绑带连到 to。 */
const longD = (S, to) => { const m = middle(S), P = k => add(m.o, mul(m.g, k)); return [cyl(P(-1.12), P(1.12), .16, 6), ...both(s => [cyl(P(s * 1.12), P(s * 1.24), .24, 3, .03), cable(P(s * 1.16), to, .06, 0)])] }
const toward = (S, T, d = 1.9) => { const o = middle(S).o; return add(o, mul(norm(sub(T.pulley, o)), d)) }

// 滑轮在左边、和胸口一样高；两手从胸口往正前方推直，身体不被拉过去
const PT = tower({ x: 9.2, z: 4.4, h: 12.4, top: 19, face: 90 })
move('pallof-press', { on: 'obliques abs / glutes~', cam: [-34, 10], ref: 'Pallof_Press', tempo: [1.5, 1.2, 1.7, .5],
  pose: t => ({ root: [0, 8.62, 0], hips: [3], chest: [3], head: [1], ...stack2([0, mix(12.0, 12.6, t), mix(2.1, 5.85, t)], [0, 1, 0], s => ({ on: 'chest', pole: [s * mix(.75, .6, t), -1, -.2], soft: 9, dev: 0, reach: mix(-3, s > 0 ? -5 : 3, t) })), ...stand(2.1, 10), balance: { z: .5 } }),
  gear: S => { const to = toward(S, PT); return [PT.parts, PT.pull(to, 5.4), longD(S, to)] } })

// 滑轮在左上方，躯干带着两条手臂往右下方转；左脚跟抬起来跟着转
const WT = tower({ x: 9.4, z: 6.8, h: 18.4, top: 20.5, face: 90 })
move('cable-woodchop', { on: 'obliques / abs lats glutes~', cam: [14, 10], ref: 'Standing_Cable_Wood_Chop', tempo: [1.3, .4, 1.9, .5],
  pose: (t, k) => { const c = t, a = k.lag(.06), up = mix(26, -40, a); return { root: [mix(.35, -.45, t), mix(8.6, 8.0, t), 0], hips: twisted(mix(2, 10, t), mix(20, -25, t)), chest: twisted(mix(-2, 18, t), mix(44, -34, c)), head: [mix(-4, 14, t), mix(34, -32, t), 0],
    ...arms(s => { const u = [0, cos(up), -sin(up)]; return { on: 'chest', hand: add([mix(0, -.05, t), 13.3 + mix(5.8, 5.5, t) * sin(up), .4 + mix(5.8, 5.45, t) * cos(up)], mul(u, s * .5)), bar: u, pole: s > 0 ? [mix(.8, -.4, t), -1, mix(-.1, -1.2, t)] : [-.8, -1, -.1], soft: s > 0 ? mix(10, 22, t) : 10, reach: 4 } }),
    legL: onBall(1, 2.2, .9, { heel: mix(0, 34, ramp(t, .2, 1)), out: mix(14, -28, t), pole: [mix(.3, -.45, t), 0, 1] }), legR: onBall(-1, -2.0, .9, { heel: mix(22, 0, ramp(t, 0, .7)), out: mix(-12, 16, t), pole: [mix(.3, -.35, t), 0, 1] }) } },
  gear: S => { const to = toward(S, WT); return [WT.parts, WT.pull(to, 3.48), longD(S, to)] } })

// 左手拿哑铃往左边弯，再用右侧的腰把身体拉直。手臂跟着往里收，手一直贴着大腿外侧滑
move('side-bend', { on: 'obliques:R / lowBack', effort: 'back', cam: [16, 8], ref: 'Dumbbell_Side_Bend',
  pose: t => ({ root: [mix(0, -.12, t), 8.74, 0], hips: [0, 0, mix(0, 4, t)], chest: [1, 0, mix(-2, 32, t)], head: [1, 0, mix(0, 26, t)],
    armL: { world: true, dir: [mix(.17, -.1, t), -1, .02], elbow: 7, pron: 5 }, armR: { on: 'hips', ...flat(-1, [-1.55, 9.55, .1], [.2, -1, .55], [-1, 0, 0]), pole: [-1, .2, -.35] }, ...stand(1.35, 10), balance: { z: .45, loads: S => [[S.grip.L.o, 10]] } }),
  gear: S => dumbbell(S.grip.L.o, S.grip.L.g) })

/** 走路时一只脚的位置：p 0–1 一步的进度，前六成踩着地往后走，后四成抬起来往前迈。人原地不动，地在往后退。 */
const HEEL = [0, -.62, -.45], BALL = [0, -.41, 1.38], STRIDE = 3.7, DUTY = .6
function gait(s, p, w = .8) {
  p = ((p % 1) + 1) % 1; const F = STRIDE / 2, v = STRIDE / DUTY, sw = (p - DUTY) / (1 - DUTY), h = v * (1 - DUTY)
  let z = p < DUTY ? F - v * p : (2 * sw ** 3 - 3 * sw ** 2 + 1) * -F + (-2 * sw ** 3 + 3 * sw ** 2) * F + (sw ** 3 - 2 * sw ** 2 + sw + sw ** 3 - sw ** 2) * -h
  const a = keys(p, [[0, -15], [.1, 0], [.34, 0], [.6, 40], [.7, 40], [.88, -6], [1, -15]]), lift = p < DUTY ? 0 : .5 * Math.sin(Math.PI * sw) ** 1.5, pivot = a < 0 ? HEEL : BALL
  const at = add([s * w, ANKLE + lift, z + .1], sub(pivot, mv(euler([a]), pivot)))
  return { foot: at, footRot: [a, s * 5, 0], toeRot: [a > 0 ? a * (p < DUTY ? 0 : ramp(sw, 0, .35)) : a, s * 5, 0], pole: [s * .06, 0, 1], soft: 5 }
}
move('farmer-walk', { on: 'forearm traps / obliques glutes~', cam: [38, 9], loop: 1.35, ref: 'Farmers_Walk', thumb: .1, belt: t => [0, -STRIDE / DUTY * t],
  pose: t => { const c = Math.cos(4 * Math.PI * (t - .3)), w = Math.sin(2 * Math.PI * (t - .05)); return { root: [.16 * Math.sin(2 * Math.PI * (t - .05)), 8.76 + .09 * c, -.42], hips: [3, -4 * Math.cos(2 * Math.PI * t), 0], chest: [2, 3 * Math.cos(2 * Math.PI * t), 0], head: [0, 0, 0],
    ...arms(s => ({ world: true, dir: [.2, -1, .03 - .05 * s * Math.cos(2 * Math.PI * (t - .06))], elbow: 6, pron: 5 })), legL: gait(1, t), legR: gait(-1, t + .5) } },
  gear: (S, t) => [lane(t, { L: STRIDE / DUTY / 2 }), dumbbells(S, .78)] })

// ---------- 热身 ----------
// 手臂抬到肩膀高、手肘弯着，上身带着手臂左右转
move('torso-twist', { on: 'obliques / midBack', cam: [24, 14], loop: 3.2, thumb: .25,
  pose: t => { const y = 50 * Math.sin(2 * Math.PI * t);  return { root: [y * .004, 8.7, 0], hips: [1, y * .28], chest: [2, y], head: [0, y * .8],
    ...arms(s => ({ on: 'chest', ...flat(s, [s * 1.25, s > 0 ? 12.75 : 12.45, 2.75], [-s, 0, .3]), pole: [s, -.12, -.1], curl: .16, soft: 30 })), ...stand(1.8, 12, 0, { soft: 14 }), balance: { z: .45 } } } })

const TAU = 2 * Math.PI, side = z => box([-5.72, 8, z], [.1, 8, 6.5], 5)
/** 单手叉腰 */
const onHip = (s, up = 0) => ({ on: 'hips', ...flat(s, [s * (1.55 - up * .4), 9.9 + up, -.2], [-s * .3, -.95, .5 - up], [s, 0, 0]), pole: [s, .2, -.35] })
// 右手扶墙，左腿像钟摆一样前后荡，上身不跟着晃
move('leg-swing', { on: 'hams:L quads:L / glutes', cam: [58, 9], loop: 2.1, thumb: .25, ref: 'Front_Leg_Raises',
  pose: t => { const w = Math.sin(TAU * t), w2 = Math.sin(TAU * (t - .05)); return { root: [-.42, 8.78, -.45], hips: [2 - 5 * w, 0, -3.5], chest: [2 + 1.5 * w, 3 * w, 0], head: [0, 0, 0],
    armR: { ...flat(-1, [-5.62, 12.7, 1.1], [0, 1, .35], X), pole: [-.35, -1, -.3], soft: 12 }, armL: { world: true, dir: [.34, -1, -.3 * w2], elbow: 16, pron: 10, curl: .3 },
    legR: { foot: [-.62, ANKLE, 0], out: 6, soft: 8 }, legL: { flex: 9 + 37 * w + 13 * (1 - w * w), abd: 3, knee: 18 - 11 * w2 + 28 * (1 - w * w), ankle: -8 } } },
  gear: () => side(0) })

// 面对墙、双手扶墙，左腿在身前左右荡
move('side-leg-swing', { on: 'adductors:L glutes:L / abs', cam: [156, 10], loop: 2.2, thumb: .25, ref: 'Side_Leg_Raises',
  pose: t => { const w = Math.sin(TAU * t); return { root: [-.5 - .1 * w, 8.74, -.3], hips: [7, 4 - 6 * w, -4 - 4 * w], chest: [9, 0, .5 * w], head: [4, 0, 0],
    ...arms(s => ({ ...flat(s, [s * 1.9, 12.7, 5.2], [0, 1, 0], [0, 0, -1]), pole: [s * .7, -1, -.1], soft: 12 })),
    legR: { foot: [-.62, ANKLE, 0], out: 6, soft: 8 }, legL: { flex: 29 - 17 * w, abd: 9 + 29 * w, knee: 31 - 21 * w, ankle: -10 } } },
  gear: () => box([0, 8.2, 5.3], [6.2, 8.2, .1], 5) })

// 右腿站稳，左膝先往前抬，再往外打开，最后往下收回
move('hip-circle', { on: 'glutes:L quads:L / abs', cam: [22, 9], loop: 2.8, thumb: .55, ref: 'Standing_Hip_Circles',
  pose: t => { const a = 360 * t, c = cos(a), n = sin(a); return { root: [-.45, 8.77, -.45], hips: [1 - 3 * (1 - c), 0, -2 - 1.5 * (1 - c)], chest: [1, 0, -.5], head: [0, 0, 0], ...arms(s => onHip(s, s > 0 ? .35 : 0)),
    legR: { foot: [-.62, ANKLE, 0], out: 6, soft: 8 }, legL: { flex: 50 - 32 * c - 7 * n, abd: 22 - 24 * n - 9 * c, rot: 0, knee: 75 - 29 * c + 9 * n, ankle: -1 - 7 * c } } } })

// ---------- 毛毛虫 ----------
/** 时间本来是慢-快-慢，手一步一步走要匀速，所以换算回去。 */
const even = t => { let a = 0, b = 1; for (let i = 0; i < 24; i++) { const x = (a + b) / 2; x * x * x * (10 - 15 * x + 6 * x * x) < t ? a = x : b = x } return (a + b) / 2 }
const DOWN = .32, HIPJ = sub(bodyAt('thighL'), bodyAt('hips'))
/** 弯腰以后的身体：腿往前斜 lean、脚跟抬 heel、腿长 len，上身的前倾自动算到肩膀离地 h。 */
function pike(u) {
  const [lean, heel, long, round, h] = keys(u, [[0, [-10, 0, 7.8, 52, 5.44]], [.25, [7, 4, 8.1, 26, 5.44]], [.5, [26, 20, 8.25, 8, 5.44]], [.75, [47, 40, 8.26, 2, 5.44]], [1, [71.2, 60, 8.24, 0, 5.42]]])
  const foot = s => toes(s * 1.05, 1.38, heel, { pole: [0, 0, 1] }), rot = axisX(heel), an = add([0, ANKLE, 0], sub(BALL, mv(rot, BALL)))
  const body = p => { const hp = [p - round * .7], o = mv(euler(hp), HIPJ), J = add(an, [0, long * cos(lean), long * sin(lean)]); return { root: [0, J[1] - o[1], J[2] - o[2]], hips: hp, chest: [p + round * .3], arch: -round * .25 } }
  let a = 40, b = 175; for (let i = 0; i < 22; i++) { const m = (a + b) / 2; shoulderOf(body(m))[1] > h ? a = m : b = m }
  return { ...body((a + b) / 2), ...legs(foot), u }
}
const axisX = d => euler([d]), shoulderOf = p => solveBody({ ...p, armL: { world: true, dir: [0, -1, .1], elbow: 7 } }).P.upArmL
import { body as theBody } from '../body.mjs'
const solveBody = p => theBody().solve(p)
// 手的落点：身体走到第几步，手就该在肩膀附近哪里。左右手轮流，各走四步
const N = 8, spot = Array.from({ length: N + 1 }, (_, i) => { const u = i / N, z = shoulderOf(pike(u))[2]; return z + mix(.3, -.08, u) })
function palmAt(s, u) {
  // 左手走第 0、2、4、6 段，右手走第 1、3、5、7 段；前后只借一点点时间，一只手踩稳了另一只才离地
  let z = spot[0], y = 0; for (let i = s > 0 ? 0 : 1; i < N; i += 2) { const q = ramp(u * N, i - .12, Math.min(N, i + 1.12)); z = mix(z, spot[Math.min(N, i + 2)], q); y += .42 * hop(q) }
  return [s * 1.75, y, z]
}
move('inchworm', { on: 'hams abs / frontDelt calves', keys: 120, snap: 20, cam: [66, 11], ref: 'Inchworm', tempo: [4.8, .4, 4.8, .3], thumb: .5, still: true,
  pose: t => { const x = even(t), u = clamp((x - DOWN) / (1 - DOWN)), P = pike(u), hand = s => ({ ...flat(s, palmAt(s, u), [s * .05, 0, 1]), pole: [s * .2, .1, -1], soft: 7 })
    if (x >= DOWN) return { ...P, head: [P.chest[0] - mix(4, 10, u)], ...arms(hand) }
    const w = ramp(x, 0, DOWN * .88), v = ramp(x, 0, DOWN), A = { root: [0, 8.76, -.4], hips: [1], chest: [1] }, m = k => mix(A[k][0], P[k][0], w); return { root: [0, mix(8.76, P.root[1], w), mix(-.4, P.root[2], w) - .5 * bump(w)], hips: [m('hips')], chest: [m('chest')], arch: P.arch * w, head: [m('chest') * .96], legL: P.legL, legR: P.legR, ...arms(s => ({ blend: [{ world: true, dir: [.12, -1, .06], elbow: 10, pron: mix(10, 80, w), ext: 55 * w, curl: mix(.35, .1, w) }, hand(s), v] })) } },
  gear: () => mat(-3, 15) })

// ---------- 踝、胸椎、Y 字 ----------
// 左脚整只踩住，膝盖朝脚尖前面顶；右膝跪在垫子上不动
const RK = [0, .55, 0]
move('ankle-rock', { on: 'calves:L / shins:L', cam: [70, 9], tempo: [1.7, 1, 1.7, .4], ref: 'Kneeling_Hip_Flexor',
  pose: t => { const lean = mix(1, 29, t), p = mix(3, 12, t), o = mv(euler([p]), HIPJ); return { root: [0, RK[1] + 4.15 * cos(lean) - o[1], RK[2] + 4.15 * sin(lean) - o[2]], hips: [p], chest: [mix(6, 18, t)], head: [mix(4, 12, t)],
    legL: { foot: [1.05, ANKLE, 4.05], out: 3, pole: [.05, .4, 1] }, legR: { flex: p - lean, abd: 1, knee: 90 - lean, ankle: 58, toe: 0 },
    ...arms(s => ({ on: 'thighL', ...flat(s, s > 0 ? [1.45, 5.55, .9] : [.78, 6.05, 1.36], [s > 0 ? -.4 : 1.3, -1, 0], [s > 0 ? .25 : -.1, 0, 1]), curl: .2, pole: [s, .5, -.5], soft: 15 })) } },
  gear: () => mat(-6, 8, 2.6) })

// 右手和两个膝盖撑住，左手扶在头后面，手肘先往下收，再朝天花板打开
const RH = [-1.35, 0, 1]
function openUp(turn, extra) {
  let d = -6, l = 4; const knee = [0, .55, -4.1], make = (d, l) => { const hp = [90 + d], o = mv(euler([90 + d]), HIPJ); return { root: [0, knee[1] + 4.15 * cos(l) - o[1], knee[2] + 4.15 * sin(l) - o[2]], hips: hp, chest: twisted(88 + d, turn) } }
  const f = (d, l) => { const p = solveBody({ ...make(d, l), armR: { ...flat(-1, RH), pole: [-.6, .1, -1], soft: 7 } }).P.upArmR, q = overHand(-1, RH, [p[0], 1.02], 9); return [p[1] - q[1], p[2] - 1.02] }
  for (let i = 0; i < 9; i++) { const p = f(d, l); if (Math.hypot(...p) < 1e-3) break; const q = f(d + .5, l), r = f(d, l + .5), J = [(q[0] - p[0]) * 2, (r[0] - p[0]) * 2, (q[1] - p[1]) * 2, (r[1] - p[1]) * 2], D = J[0] * J[3] - J[1] * J[2]; d -= (p[0] * J[3] - p[1] * J[1]) / D; l -= (p[1] * J[0] - p[0] * J[2]) / D }
  return { ...make(d, l), ...legs(() => ({ flex: 90 + d - l, abd: 2, knee: 90 - l, ankle: 58, toe: 0 })), armR: { ...flat(-1, RH), pole: [-.6, .1, -1], soft: 7 }, ...extra }
}
move('thoracic-rotation', { on: 'midBack:L obliques / rearDelt:L', cam: [56, 13], tempo: [2.1, 1, 2, .4], still: true,
  pose: (t, k) => { const turn = mix(-24, 58, t), h = mix(-22, 74, k.lag(.12)); return openUp(turn, { head: twisted(80, h), armL: { on: 'head', ...flat(1, [.3, 15.35, -.4], [-1, mix(0, .3, t), .1], [.3, 0, -1]), curl: .3, pole: [mix(0, 1, t), mix(.4, -.05, t), mix(1, 0, t)], soft: 60 } }) },
  gear: () => mat(-10.6, 4) })

// 趴着，两臂和身体摆成 Y 字，拇指朝天花板，从地面抬到比肩略高
move('prone-y-raise', { on: 'traps midBack / rearDelt', cam: [34, 24], tempo: [1.4, 1.2, 1.8, .5],
  pose: (t, k) => ({ root: [0, 1.1, -3], hips: [86.5], arch: mix(0, 3, t), chest: [mix(88, 84, t)], head: [mix(72, 68, t)], ...arms(s => { const up = mix(-7, 11, ramp(t, .2, 1)), d = [s * sin(32) * cos(up), sin(up), cos(32) * cos(up)]; return { aim: d, fold: [-s * .35, 1, 0], elbow: mix(5, 6, t), pron: 0, curl: .22, reach: 0, shrug: mix(2, -4, ramp(t, 0, .25)) } }), ...legs(() => ({ flex: 2, abd: 5, knee: 0, ankle: 73 })), fit: [['torso', FLOOR, .06]] }),
  gear: () => mat(-14.6, 7) })
