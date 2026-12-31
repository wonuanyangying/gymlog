// 有氧和全身：开合跳、高抬腿、波比跳、战绳、哑铃火箭推
import { move, arms, legs, both, stand, toes, flat, boardAt, ANKLE } from '../move.mjs'
import { body } from '../body.mjs'
import { keys, pin, overHand } from '../lib.mjs'
import { add, sub, mul, mix, sin, cos, norm, ramp, bump, clamp, X, Y, Z } from '../math.mjs'
import { dumbbells, cyl, box, tube } from '../gear.mjs'

const TAU = 360
// 跳开时手臂从两侧举过头顶，跳回来时放下；腿接近伸直，前脚掌落地，落地时膝盖弯一点
move('jumping-jack', { on: 'calves sideDelt / quads glutes', cam: [18, 8], loop: 1.25, thumb: .5,
  pose: t => { const p = .5 - .5 * cos(TAU * t), hop = sin(TAU * t) ** 2, a = mix(9, 163, p), side = ramp(p, 0, .85); return { root: [0, 9.05 - .26 * p + .7 * hop, .45], hips: [3], chest: [3], ...arms(s => ({ aim: [s * sin(a), -cos(a), .06], fold: [s * cos(a) * side, sin(a) * side, mix(1, .2, side)], elbow: 13, pron: mix(10, -8, p), curl: .25 })),
    ...legs(s => ({ foot: [s * mix(.45, 2.75, p), ANKLE + .3 * hop, 0], heel: 16 + 12 * hop, out: mix(6, 14, p), pole: [s * .2, 0, 1], soft: 14 })) } } })

// 原地快跑，膝盖抬到胯的高度；支撑腿接近伸直、前脚掌着地，换腿那一下两脚都离地；手臂从胯外侧前后摆
move('high-knees', { on: 'quads calves / abs glutes', cam: [46, 8], loop: .82, thumb: .25, keys: 56,
  pose: t => { const w = s => sin(TAU * t) * s, up = s => Math.max(0, w(s)) ** .9, hop = Math.abs(cos(TAU * t)) ** 3; return { root: [0, 9.2 + .15 * hop, .45], hips: [4, w(1) * 5], chest: [6, -w(1) * 8], head: [2], ...arms(s => ({ plane: 108, elev: 2 - 46 * w(s), rot: 2 + 10 * Math.max(0, w(s)), elbow: 92 - 8 * w(s), pron: 6, curl: .7 })),
    ...legs(s => ({ blend: [toes(s * .85, 1.38, 20, { out: 4, foot: [s * .85, ANKLE + .2 * hop, 0], soft: 10 }), { flex: 98, knee: 96, ankle: 14, abd: 2 }, up(s)] })) } } })

// 一个完整的波比：下蹲手撑地 → 双脚往后跳成平板 → 跳回来 → 站起顺势往上跳 → 前脚掌落地、膝盖弯着缓冲
// UP：手掌撑地、手肘只弯 9 度时肩膀的高度。下面的时间都是秒，一圈 BT 秒
const BT = 5.4, HZ = 4.2, UP = overHand(1, [1.95, 0, HZ], [1.84, HZ], 9)[1], CROUCH = pin({ root: [0, 5.4, -1.8], hips: [30], chest: [84] }, 'upArmL', [1.84, UP, HZ]).root, SHIFT = boardAt(UP, 0, 62).sh[2], TOE = HZ - SHIFT, PL = boardAt(UP, TOE, 62)
move('burpee', { on: 'quads abs / chest frontDelt glutes calves', cam: [66, 10], loop: BT, thumb: .33, still: true, snap: 40, keys: 100,
  pose: t => {
    const c = t * BT, r = (a, b) => ramp(c, a, b), hill = (a, b) => bump(r(a, b)), rise = clamp((c - 3) / .74) ** 1.6
    // down 蹲下去多少；back 身体往平板走了多少，feet 是两只脚，脚比身体先到，膝盖就不会往下跪；fly 脚离地、抬臀
    const down = r(.08, .8) * (1 - rise), back = r(1, 1.6) * (1 - r(2.2, 2.85)), feet = r(.98, 1.46) * (1 - r(2.32, 2.85)), fly = hill(.94, 1.6) + hill(2.2, 2.9)
    // 蹬地时踮起脚，离地后按抛物线走，落地脚尖先着地、脚跟慢慢放下，膝盖弯一下再站直
    const x = clamp((c - 3.74) / .52), air = 4 * x * (1 - x), tip = r(3.44, 3.74) * (1 - r(4.26, 4.56)), soft = r(4.2, 4.46) * (1 - r(4.46, 5.05))
    const S = { root: [0, 8.72, -.2], hips: 1, chest: 1, head: 0 }, Q = { root: [0, CROUCH[1], CROUCH[2]], hips: 30, chest: 84, head: 50 }, P = { root: PL.root, hips: PL.pitch, chest: PL.pitch, head: PL.pitch - 12 }
    const f = k => mix(mix(S[k], Q[k], down), P[k], back), root = add(f('root'), [0, 1.75 * air + .75 * tip - 1.25 * soft + .8 * fly, -.35 * soft])
    // 手臂：从身侧往前够地；起身时从身前抬过头顶；落地后从两侧放下
    const free = s => { const d = keys(c, [[0, [.16, -1, .05]], [.45, [.02, -1, .5]], [.8, [.05, -1, .45]], [3, [.05, -1, .42]], [3.3, [.1, -.8, .75]], [3.58, [.2, .1, 1]], [3.95, [.24, 1, .25]], [4.28, [.26, 1, .1]], [4.55, [.8, .65, .2]], [4.8, [1, 0, .25]], [5.1, [.7, -.7, .15]], [BT, [.16, -1, .05]]]), q = keys(c, [[0, [0, .1, 1]], [.45, [-.35, .3, 1]], [.8, [-.3, .5, 1]], [3, [-.3, .5, 1]], [3.3, [-.3, .8, .8]], [3.58, [-.4, 1, 0]], [3.95, [-.5, .1, -.4]], [4.28, [-.6, .1, -.3]], [4.55, [-.6, .7, .1]], [4.8, [0, 1, .35]], [5.1, [.15, .5, .85]], [BT, [0, .1, 1]]]); return { aim: [s * d[0], d[1], d[2]], fold: [s * q[0], q[1], q[2]], elbow: 16, pron: 10, curl: .25 } }
    const all = { root, hips: [f('hips') + 22 * soft + 29 * fly], chest: [f('chest') + 18 * soft + 17 * fly], head: [f('head') + 6 * soft], ...arms(free),
      ...legs(s => ({ foot: [s * mix(1.35, .85, feet), ANKLE + 1.75 * air + 1.8 * fly, mix(0, TOE - 1.38, feet)], heel: mix(56 * down, 62, feet) + 42 * tip + 38 * fly, out: mix(20, 0, feet), pole: mix([s * mix(.3, .5, down), .2, 1], [0, -1, .3], feet), soft: 6 })) }
    // 手撑在地上的时候，肩膀一直停在手的正上方；快撑到地和刚离地时，手跟着肩膀一起上下，手臂的形状不变。手碰到地之前就到了落点、离地以后才往前伸，贴着地时不蹭
    const w = r(.22, .76) * (1 - r(3.04, 3.5)), hold = r(.56, .82) * (1 - r(2.98, 3.2)), at = () => body().solve(all).P.upArmL
    { const o = at(), hand = [Math.max(0, o[1] - UP) * (1 - hold), mix(o[2], HZ, r(.42, .7) * (1 - r(3.06, 3.3)))]; all.armL = { blend: [free(1), { ...flat(1, [1.95, hand[0], hand[1]]), pole: [.6, .2, -1], soft: 4 }, w] }; all.armR = { blend: [free(-1), { ...flat(-1, [-1.95, hand[0], hand[1]]), pole: [-.6, .2, -1], soft: 4 }, w] } }
    if (hold > 0) { let r = all.root; for (let i = 0; i < 3; i++) { const o = body().solve({ ...all, root: r }).P.upArmL; r = add(r, [0, UP - o[1], HZ - o[2]]) } all.root = mix(all.root, r, hold) }
    return all } })

// 半蹲稳住，从肩膀带着整条手臂一上一下甩；绳子从拇指那一侧出去，波浪一个接一个往前传，越远越小
// 绳子上的点：u 从手（0）到固定点（1）。u = 0 时的高度正好就是手的高度，所以波浪是从手里出去的
const FAR = 30, ROPE = { mid: 8, amp: 2.35 }
const wave = (s, t, z0) => u => [s * mix(1.85, .5, u), Math.max(.2, .2 + (ROPE.mid - .2) * (1 - u) ** 2.6 + ROPE.amp * (1 - u) ** 1.3 * sin(TAU * (t + (s > 0 ? 0 : .5) - 2.5 * u))), mix(z0, FAR, u)]
move('battle-rope', { on: 'frontDelt abs / forearm quads lats', cam: [58, 12, .86, 0, .08], loop: .8, thumb: .25,
  pose: t => { const w = s => sin(TAU * t) * s; return { root: [0, 6.9 + .08 * sin(TAU * t * 2), 0], hips: [28, w(1) * 3], chest: [24, -w(1) * 7], head: [8], ...arms(s => { const p = .5 + .5 * w(s); return { hand: [s * 1.85, ROPE.mid + ROPE.amp * w(s), 5.4 + 1.5 * w(s)], bar: [-s * .12, mix(.82, 1, p), mix(.74, .06, p)], r: .2, pole: [s * .7, -1, -.5], soft: 14 } }), ...stand(2.3, 18), balance: { z: .55 } } },
  gear: (S, t) => [box([0, .3, FAR + .1], [1, .3, .3], 1), ...both(s => {
    // 先顺着手里的方向出来，再弯到波浪上
    const h = S.grip[s > 0 ? 'L' : 'R'], f = wave(s, t, h.o[2]), N = 24, J = .11, a = add(h.o, mul(h.g, .5)), b = f(J), da = mul(h.g, 3), db = mul(sub(f(J + .01), f(J - .01)), J * 50), bend = x => add(add(mul(a, 2 * x ** 3 - 3 * x * x + 1), mul(da, x ** 3 - 2 * x * x + x)), add(mul(b, 3 * x * x - 2 * x ** 3), mul(db, x ** 3 - x * x)))
    const P = [0, .2, .4, .6, .8].map(bend).concat(Array.from({ length: N - 4 }, (_, i) => f(J + (1 - J) * (i / (N - 5)) ** 1.25)))
    return [cyl(add(h.o, mul(h.g, -1.5)), add(h.o, mul(h.g, .6)), .21, 6, .1), ...tube(P, .19, 2).map(g => ({ ...g, aside: 1 }))] })] })

// 哑铃的后头搭在肩膀前面、手肘在身前下方；快站直时顺着腿的劲推过头顶。回来分两步：先站着把哑铃收回肩上，再往下蹲
move('db-thruster', { on: 'quads glutes frontDelt / triceps abs~', cam: [40, 8], ref: 'Kettlebell_Thruster', tempo: [2.4, .35, 2.9, .3],
  pose: (t, k) => { const back = k.v < 0, up = ramp(t, 0, back ? .5 : .64), press = ramp(t, back ? .36 : .32, 1) ** 1.2; return { root: [0, mix(4.55, 8.74, up), 0], hips: [mix(28, 1, up)], chest: [mix(18, 0, up)], head: [mix(6, 0, up)],
    ...arms(s => ({ on: 'chest', hand: [s * mix(2.15, 1.95, press), mix(14.6, 19.88, press), mix(1.55, .95, press)], bar: [-s * .3 * press, mix(-.1, 0, press), -1], pole: [s * mix(.55, .9, press), mix(-.6, -.45, press), mix(1, .4, press)], fingers: [0, 1, -.1 * (1 - press)], soft: 9 })), ...stand(2.1, 20), balance: { z: .5, loads: S => [[S.grip.L.o, 8], [S.grip.R.o, 8]] } } },
  gear: S => dumbbells(S, .56) })
