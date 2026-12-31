// 样板二：悬挂、跪撑、侧撑、扭转、弓步、倒蹬、俯卧、卷腹、静止、周期、滚筒垫机器、手肘撑垫。
import { move, arms, legs, both, stand, sit, toes, boardAt, flat, onElbow, kneel, roller, RELAX, middle, ANKLE, bodyAt } from '../move.mjs'
import { plane, gap, FLOOR } from '../fit.mjs'
import { body } from '../body.mjs'
import { fourPoint, keys, sole } from '../lib.mjs'
import { add, sub, mul, mix, sin, cos, bump, hop, norm, len, ramp, X, Y, Z } from '../math.mjs'
import { flatBench, inclineBench, dumbbell, dumbbells, cyl, box, tube, tower, stack, mat, pullBar, face, plate, ezHeld } from '../gear.mjs'

// 悬挂：手不动，身体上下。髋的位置直接给，腿用角度写
move('pull-up', { on: 'lats / midBack biceps', cam: [150, 6], ref: 'Pullups',
  pose: (t, k) => ({ root: [0, mix(9.43, 14.92, t), mix(-.1, -.95, t) - .45 * bump(t)], hips: [mix(0, -6, t)], chest: [mix(-2, -16, t)], head: [mix(-12, -14, t)],
    ...arms(s => ({ hand: [s * 2.95, 20.6, 0], bar: [-s, 0, 0], pole: [s * .9, -1, mix(.25, -.3, t)], soft: 7, shrug: mix(3, -5, t) })), ...legs(s => ({ flex: mix(2, 10, t), knee: mix(55, 68, k.lag(.12)), abd: mix(-4.6, -5.3, t), ankle: 30 })) }),
  gear: () => pullBar(20.6) })

// 四点跪撑：fourPoint 保证手臂伸直、手和膝盖不滑；抬起的手脚从“撑着”过渡到“伸直”，用 blend，lift 让它中途抬高一点不蹭地
move('bird-dog', { on: 'lowBack abs / glutes:R frontDelt:L~', cam: [62, 14], tempo: [1.5, 1, 1.5, .5], still: true,
  pose: t => { const P = fourPoint({ hips: 92, chest: 88, arms: { armR: flat(-1, [-1.75, 0, 1]), armL: { blend: [{ ...flat(1, [1.75, .3 * hop(t / .4), 1]), pole: [.35, .1, -1] }, { elev: 174, plane: 80, elbow: 7, pron: 25, curl: .15 }, ramp(t, .04, 1)], lift: 14 } }, at: [5.4 + 0.201 * t, .95] })
    return { ...P, head: [76], legR: { blend: [P.legR, { flex: -2, knee: 5, ankle: 18 }, t], lift: 10 } } },
  gear: () => mat(-10.6, 4) })

// 侧撑：身体向右倒（头朝 -x），右手肘在肩膀正下方，小臂朝身体前方；放下时髋碰地，撑起时是一条直线
const SIDE_TOE = 8.15, UPPER = len(sub(bodyAt('foreArmL'), bodyAt('upArmL')))
move('side-plank', { on: 'obliques:R / glutes:R sideDelt:R~', cam: [14, 12], ref: 'Side_Bridge', tempo: [1.4, 1.8, 1.4, .5],
  // 脚和手肘都钉在原地，只有胯上下：先按脚算出胯在哪，再调上身斜多少，让肩膀到手肘正好一条大臂长
  pose: t => { const drop = 1 - t, tilt = mix(96, 76, t), elbow = [-4.88, .5, .6]
    const at = c => ({ hips: [0, 0, -tilt], chest: [0, 0, -c], head: [0, 0, -mix(c + 2, 76, t)], armR: onElbow([elbow[0], elbow[2]]), armL: { on: 'hips', ...flat(1, [1.5, 8.95, .15], [0, -.8, .6], X, { curl: .22, thumbUp: 24 }), pole: [1, .2, -.5] }, legR: { abd: 8.1 * drop, flex: 0, knee: 3, ankle: 4 }, legL: { abd: -8.1 * drop - 8, flex: 0, knee: 3, ankle: 4 } })
    const set = c => { let p = { ...at(c), root: [0, mix(1.6, 2.3, t), 0] }; for (let i = 0; i < 3; i++) { const S = body().solve(p), g = gap(S, 'feet', FLOOR, 'R'); p = { ...p, root: add(p.root, [SIDE_TOE - S.P.toeR[0], -g - .04, 0]) } } return p }, far = c => { const S = body().solve(set(c)); return len(sub(S.P.upArmR, elbow)) - UPPER }
    let a = 34, b = 82; for (let i = 0; i < 18; i++) { const m = (a + b) / 2; far(m) > 0 ? a = m : b = m } return set((a + b) / 2) },
  gear: () => mat(-3, 3, 10) })

// 坐姿扭转：髋不动，胸口转，双脚离地；两手捧着一只横放的哑铃的两头（hand 都写中心，r 是中心到手掌的距离）
move('russian-twist', { on: 'obliques / abs', cam: [28, 14, .86], ref: 'Russian_Twist', tempo: [1.3, .3, 1.3, .3], work: () => .85,
  pose: t => { const y = mix(-45, 45, t); return { root: [0, 1.2, -.6], hips: [-34, y * .08], chest: [-28, y], head: [-10, y * .72], ...arms(s => ({ on: 'chest', hand: [0, 12.0, 5.1], bar: [0, 1, .1], r: 1.35, pole: [s, -.45, -.3] })), ...legs(s => ({ foot: [s * .48, 1.75, 5.7], out: 0, footRot: [-8, 0, 0], pole: [s * -.08, 1, .1] })), fit: [['hips', FLOOR, .12]] } },
  gear: S => { const m = middle(S); return [mat(-5, 7.5), ...dumbbell(m.o, S.grip.L.palm, .62)] } })

// 后撤弓步：前脚踩死，后脚迈出去再落下，落地后只有前脚掌着地。后脚落地前胯先留在前脚上方，不提前往后倒
move('reverse-lunge', { on: 'quads:L glutes:L / hams:L adductors:L', keys: 56, effort: 'back', cam: [60, 8], ref: 'Dumbbell_Rear_Lunge', tempo: [1.9, .25, 1.6, .5],
  pose: t => { const step = ramp(t, 0, .6), down = ramp(t, .15, 1), sway = .8 * ramp(t, 0, .1) * (1 - ramp(t, .5, .95)), [y, z] = keys(t, [[0, [8.84, .05]], [.3, [8.5, -.1]], [.6, [7.1, -1.4]], [1, [5.3, -3.4]]]); return { root: [sway, y, z], hips: [mix(1, 8, down) + 3 * bump(t)], chest: [mix(1, 6, down) + 3 * bump(t)], ...arms(() => ({ world: true, dir: [.17, -1, .02], elbow: 7, pron: 5 })),
    legL: { foot: [.95, ANKLE, 0], out: 5 }, legR: { ...toes(-.95, 0, mix(0, 72, ramp(t, .02, .56)), { pole: [-.05, -.3, 1] }), foot: [-.95, ANKLE + .7 * hop(step), mix(0, -7.8, step)] } } },
  gear: S => dumbbells(S) })

// 倒蹬：背靠斜板，脚踩着踏板沿 45 度滑轨走
const back = plane([0, 2.75, -1.35], [0, .72, .69], X, 1.4, 5.5), D = norm([0, 1, 1]), start = [0, 8.85, 5.05], NEAR = 2.1
const sled = o => { const q = add(o, [0, -.65, .65]); return [cyl(o, q, .2, 1), cyl(sub(q, mul(D, .6)), add(q, mul(D, .6)), .36, 1)] } // 滑车靠套筒挂在斜轨上
const rest = box(add([0, 2.75, -1.35], add(mul([0, .69, -.72], 6.6), mul(back.n, .22))), [.95, .24, .75], 0, X, back.n, .16)
move('leg-press', { on: 'quads glutes / adductors hams~', effort: 'back', cam: [108, 10], ref: 'Leg_Press',
  pose: t => { const f = sub(start, mul(D, NEAR * t)); return { root: [0, 3.5, 0], hips: [-44], chest: [-46], head: [-44], ...arms(s => ({ hand: [s * 2.35, 3.3, .4], bar: [0, 1, .75], pole: [s, -.1, -1] })), ...legs(s => ({ foot: [s * 1.8, f[1], f[2]], footRot: sole(mul(D, -1), 14, s), pole: [s * .3, 1, -.5], soft: 12 })), fit: [['torso', back, .1]] } },
  gear: (S, t) => { const f = sub(start, mul(D, NEAR * t)), n = mul(D, -1), c = add(f, mul(D, .86)); return [box(sub(back.o, add(mul(back.n, .3), [0, -2.2, 2.25])), [1.4, .3, 4.4], 0, X, back.n, .16), rest, box([0, 2.0, .75], [1.5, .3, 1.5], 0, X, [0, 1, -.3], .16), box(c, [3, .16, 2.4], 1, X, n), ...both(s => [cyl([s * 3.5, .9, -1.6], [s * 3.5, 13.4, 10.9], .2, 3), cyl(add(add(c, mul(D, 1.3)), [s * 2.6, 0, 0]), add(add(c, mul(D, 1.3)), [s * 5.3, 0, 0]), .22, 3), ...tube([add(c, [s * 2.6, 0, 0]), add(add(c, mul(D, 1.3)), [s * 2.6, 0, 0])], .2), ...sled(add(add(c, mul(D, 1.3)), [s * 3.5, 0, 0])), ...[0, .5].map(d => plate(add(add(c, mul(D, 1.3)), [s * (4.2 + d), 0, 0]), X, 1.8, .4)), cyl(add([s * 2.35, 3.3, .4], [0, -.48, -.36]), add([s * 2.35, 3.3, .4], [0, .48, .36]), .16, 6), ...tube([[s * 2.35, 2.95, .14], [s * 2.35, 1.6, .4], [0, 1.4, .6]], .14), ...tube([[s * 3.5, 13.4, 10.9], [s * 3.5, .2, 11.2], [s * 3.5, .2, -4.5], [s * 3.5, .9, -1.6]], .22)]), ...tube([[-3.5, 13.4, 10.9], [3.5, 13.4, 10.9]], .22), ...tube([[-3.5, .2, -4.5], [3.5, .2, -4.5]], .22), ...tube([[0, 5.6, -5.2], [0, .2, -4.5]], .22), ...tube([[0, 1.5, .6], [0, .2, 0], [0, .2, -4.5]], .2)] } })

// 趴在凳上、滚筒垫跟着小腿：roller 给出垫子的中心，机器的摆臂连过去，转轴在膝盖
const pb = flatBench({ y: 5.4, z0: -3.9, z1: 7.2 })
move('lying-leg-curl', { on: 'hams / calves', cam: [62, 14], ref: 'Lying_Leg_Curls',
  pose: t => ({ root: [0, 6.6, -.4], hips: [90], chest: [88], head: [58], ...arms(s => ({ hand: [s * 1.9, 4.6, 6.2], bar: [0, 0, 1], pole: [s, .2, 0], soft: 20 })), ...legs(s => ({ flex: 4, knee: mix(6, 108, t), ankle: mix(8, -8, t), abd: 3 })), fit: [['torso', pb.top, .12]] }),
  gear: (S, t) => { const r = roller(S, { front: -1, k: .9 }), k = mix(S.P.shinL, S.P.shinR, .5); return [pb.parts, r.part, stack([0, 0, 9.4], t * 2.2, { h: 11 }), tube([[0, .2, 9.4], [0, .2, -2.6]], .22), ...both(s => [...tube([[s * 2.3, k[1], k[2]], add(r.c, [s * 2.3, 0, 0])], .16), ...tube([[s * 2.3, k[1], k[2]], [s * 1.2, 4.66, -4.1], [s * 1.2, 4.66, -3]], .16), cyl([s * 1.9, 4.6, 5.6], [s * 1.9, 4.6, 6.8], .16, 6), ...tube([[s * 1.9, 4.6, 5.8], [s * 1.2, 4.7, 5.8]], .12)])] } })

// 卷腹：下背贴地，只有肩胛离地；手指轻轻扶在耳朵旁（on: 'head' 表示坐标按头算）
move('crunch', { on: 'abs / obliques', cam: [62, 14], ref: 'Crunches', tempo: [1.1, .5, 1.6, .4],
  pose: t => ({ root: [0, 1.2, 0], hips: [mix(-90, -103, t)], arch: mix(0, -10, t), chest: [mix(-89, -67, t)], head: [mix(-88, -54, t)], ...arms(s => ({ on: 'head', hand: [s * .92, 15.7, -.05], bar: [0, -.5, -.8], fingers: [-s * .3, .8, -.5], curl: .2, pole: [s, -.3, .15], soft: 60 })), ...legs(s => ({ foot: [s * 1.2, ANKLE, 4.6], out: 8, pole: [s * .1, 1, .1] })), fit: [['hips', FLOOR, .05]] }),
  gear: () => mat(-8.5, 6.5) })

// 静止动作 hold：小臂撑地，肩膀在手肘正上方
move('plank', { on: 'abs / obliques glutes~', cam: [62, 14], hold: true, ref: 'Plank',
  pose: () => { const { root, pitch, sh } = boardAt(2.86, -8.6, 62); return { root, hips: [pitch], chest: [pitch - 1], head: [pitch - 9], ...arms(s => onElbow([s * 1.75, sh[2] - .05], [-s * .06, 0, 1])), fit: [['prop', Y]], ...legs(s => toes(s * 1.1, -8.6, 62, { pole: [0, -1, .2] })) } },
  gear: () => mat(-10, 7.5) })
// 周期动作 loop：前后摆臂用 plane: 90，elev 正数往前、负数往后
move('march', { on: 'quads / abs calves frontDelt', cam: [40, 8], loop: 1.9, thumb: .25,
  pose: t => { const w = s => Math.sin(2 * Math.PI * t) * s, up = s => Math.max(0, w(s)) ** 1.2, side = w(1); return { root: [-side * .22, 8.84, 0], hips: [0, side * 5, -side * 2], chest: [2, -side * 7], ...arms(s => ({ plane: 90, elev: 4 - 26 * w(s), rot: -6, elbow: 88 + 8 * w(s), pron: 6, curl: .55 })), ...legs(s => ({ blend: [{ foot: [s * .95, ANKLE, .1], out: 6 }, { flex: 84, knee: 88, ankle: 12, abd: 1 }, up(s)] })) } } })

// 坐着蹬直小腿：靠背、坐垫都用 fit 贴住，滚筒压在脚踝前面
const ls = inclineBench({ angle: 78, stand: false, long: 7, y: 5.6, seat: 4.0 })
move('leg-extension', { on: 'quads', cam: [58, 10], ref: 'Leg_Extensions',
  pose: t => ({ root: [0, 6.7, .1], hips: [-12], chest: [-10], head: [-3], ...arms(s => ({ hand: [s * 1.95, 5.5, .8], bar: [0, .15, 1], pole: [s * .5, 0, -1], soft: 14 })), ...legs(s => ({ flex: 74, abd: 3, knee: mix(94, 6, t), ankle: mix(-8, -14, t) })), fit: [['seat', ls.seat, .12], ['torso', ls.back, .1]] }),
  gear: (S, t) => { const r = roller(S), k = mix(S.P.shinL, S.P.shinR, .5); return [ls.parts, r.part, stack([0, 0, -5.4], t * 2.2, { h: 12 }), ...both(s => [...tube([[s * 2.3, k[1], k[2]], add(r.c, [s * 2.2, 0, 0])], .17), ...tube([[s * 2.3, k[1], k[2]], [s * 1.95, 4.7, 1.3], [s * 1.95, 4.7, -2]], .17), cyl([s * 1.95, 5.5 - .09, .2], [s * 1.95, 5.5 + .09, 1.4], .16, 6), ...tube([[s * 1.95, 5.45, .4], [s * 1.95, 4.7, .5]], .12), ...tube([[s * 1.95, 4.7, -2], [s * 1.95, .2, -2.4]], .2), ...tube([[s * 1.95, .2, -4.6], [s * 1.95, .2, 3]], .2)]), ...tube([[-1.95, .2, -4.4], [1.95, .2, -4.4]], .2), ...tube([[-1.95, 4.7, -.6], [1.95, 4.7, -.6]], .18)] } })

// 腋下卡在斜垫上沿，大臂整条贴着垫子：prop 是手肘的位置，两手一起握曲杆
const DOWN = [0, -.64, .77], OUT = [0, .77, .64], ELBOW = [0, 8.45, 3.6], FOOT = add(ELBOW, add(mul(DOWN, -.35), mul(OUT, -.9)))
const pad = box(add(ELBOW, add(mul(DOWN, -.35), mul(OUT, -.7))), [2.3, 1.15, .25], 0, X, mul(DOWN, -1), .14), seatP = box([0, 4.7, -.6], [1.4, .3, 1.4], 0, X, Y, .16)
move('preacher-curl', { on: 'biceps / forearm', cam: [52, 10], ref: 'Preacher_Curl',
  pose: t => ({ root: [0, 5.9, -.7], hips: [16], chest: [27], head: [12], ...arms(s => ({ prop: [s * 1.75, ELBOW[1], ELBOW[2]], pole: add(mul(OUT, -1), [s * .04, 0, 0]), elbow: mix(12, 105, t), bar: [s, 0, 0], tilt: 23, ext: -4, reach: 7 })), ...sit(3.0, 1.9), fit: [['seat', face(seatP), .12], ['prop', Z]] }),
  gear: S => [seatP, pad, ezHeld(S), tube([[0, 4.4, -.6], [0, .2, -.6]], .24), tube([FOOT, [0, .2, FOOT[2]]], .24), tube([[0, .2, -2.6], [0, .2, 4.2]], .22), tube([[-1.6, .2, 4.2], [1.6, .2, 4.2]], .22), tube([[-1.6, .2, -2.6], [1.6, .2, -2.6]], .22)] })
