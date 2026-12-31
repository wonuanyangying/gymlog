// 样板：每一类动作各一个，照着写。
import { move, arms, legs, both, stand, sit, toes, flat, board, RELAX, middle, ANKLE } from '../move.mjs'
import { plane, FLOOR } from '../fit.mjs'
import { add, sub, mul, mix, sin, cos, bump, norm, len, X, Y } from '../math.mjs'
import { flatBench, inclineBench, dumbbells, barbell, cyl, box, tube, tower, stack, mat } from '../gear.mjs'

// 躺着推：手的位置按胸口坐标写（on: 'chest'，x 左右、y 沿身体往头、z 胸前），小臂始终竖直，哑铃始终水平
const bench = flatBench({ z0: -8.2, z1: 2.2 })
move('db-bench-press', { on: 'chest / frontDelt triceps', cam: [38, 22], ref: 'Dumbbell_Bench_Press',
  pose: t => ({ root: [0, 5.3, .2], hips: [-90], arch: 6, chest: [-88], headOn: bench.top,
    ...arms(s => ({ on: 'chest', hand: [s * mix(3.75, 1.75, t ** 1.8), mix(11.85, 13.45, t), mix(3.15, 6.4, t)], bar: [-s, mix(.18, 0, t), 0], pole: [s * .75, -.35, -1], ext: 10, soft: 9 })),
    ...legs(s => ({ foot: [s * 2.2, ANKLE, 4.4], out: 22, pole: [s * .5, 1, .3] })), fit: [['torso', bench.top, .1]] }),
  gear: S => [bench.parts, dumbbells(S)] })

// 手臂抬起：按角度写。手肘一直带着 15 度左右的弯，在身体稍前方抬起，抬到和肩平
move('lateral-raise', { on: 'sideDelt / traps', cam: [18, 8], ref: 'Side_Lateral_Raise',
  pose: (t, k) => ({ hips: [3], chest: [4], ...arms(s => ({ elev: mix(10, 87, t), plane: 18, elbow: mix(14, 20, t), rot: mix(0, 8, t), pron: mix(10, 24, t), ext: -4 * k.v })), ...stand(1.25), balance: { z: .45 } }),
  gear: S => dumbbells(S, .5) })

// 弯举：掌心全程朝前（到顶时朝上、朝自己），大臂几乎不动，到顶时手肘自然往前送一点
move('db-curl', { on: 'biceps / forearm', cam: [36, 8], ref: 'Dumbbell_Bicep_Curl',
  pose: t => ({ hips: [0], chest: [mix(1, -2, t)], ...arms(s => ({ elev: mix(10, 10.5, t), plane: mix(26, 60, t), rot: mix(6, 2, t), elbow: mix(9, 132, t), pron: -84, ext: mix(0, -8, t) })), ...stand(1.2), balance: { z: .45 } }),
  gear: S => dumbbells(S) })

// 蹲：到底时大腿和地面平行，膝盖顺着脚尖，杠始终在脚掌中间的正上方
move('barbell-squat', { on: 'quads glutes / hams~ adductors lowBack abs~', effort: 'back', cam: [42, 9], ref: 'Barbell_Squat',
  pose: t => ({ root: [0, mix(8.72, 4.45, t), 0], hips: [mix(2, 36, t)], chest: [mix(6, 33, t)], head: [mix(3, 12, t)],
    ...arms(s => ({ on: 'chest', hand: [s * 3.45, 13.6, -.95], bar: [-s, 0, 0], pole: [s * 1.5, -1, -.6], fingers: [0, 1, -.7], soft: 20 })),
    ...legs(s => ({ foot: [s * 2, ANKLE, 0], out: 26 })), balance: { z: .5, loads: S => [[middle(S).o, 50]] } }),
  gear: S => barbell(middle(S).o) })

// 坐在机器上：fit 同时贴住坐垫和靠背；竖把手、掌心相对，把手和机器的悬臂跟着手走
// 悬臂从头顶两侧的转轴 AX 垂下来，长度 ARM 不变，把手跟着它走一小段弧线（中间低 2 厘米），一直在胸中间的高度
const seat = inclineBench({ angle: 80, stand: false, long: 7.4 }), AX = [3.7, 16, 3.5], ARM = 6.3, low = (x, z) => AX[1] - Math.sqrt(ARM * ARM - (x + 1.3 - AX[0]) ** 2 - (z - AX[2]) ** 2) - .85
move('chest-press-machine', { on: 'chest / frontDelt triceps', cam: [15, 10], ref: 'Leverage_Chest_Press',
  pose: t => { const x = mix(2.85, 1.95, t), z = mix(1.95, 5.1, t); return { root: [0, 5.4, .2], hips: [-10], chest: [-8], head: [-2], ...arms(s => ({ hand: [s * x, low(x, z), z], bar: [-s * .1, 1, .02], pole: [s * 1.1, -.8, -.5], ext: 8, soft: 12 })), ...sit(4.6, 1.8), fit: [['seat', seat.seat, .12], ['torso', seat.back, .1]] } },
  gear: (S, t) => [seat.parts, stack([0, 0, -6.6], t * 2.6, { h: 13 }), ...tube([[0, .2, 5], [0, .2, -5.8]], .24), ...tube([[0, 3.5, -1.2], [0, .2, -1.2]], .24), ...tube([[-3.7, .2, -4.4], [3.7, .2, -4.4]], .24), ...tube([[-3.7, 16, -3.6], [3.7, 16, -3.6]], .22),
    ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], P = [s * AX[0], AX[1], AX[2]], top = add(h.o, mul(h.g, .75)), low = add(h.o, mul(h.g, -.7)), out = [h.o[0] + s * 1.3, top[1] + .1, top[2]]; return [cyl(low, top, .16, 6), ...tube([top, out, P], .19), ...tube([[P[0], .2, -4.4], [P[0], P[1], -3.6], [P[0], P[1], P[2] + .5]], .24), cyl([P[0] - .35, P[1], P[2]], [P[0] + .35, P[1], P[2]], .42, 2)] })] })

// 钢缆机：杠在两手中间，pull 画出钢缆、让配重跟着升
const T = tower({ z: 6.6, h: 19.6, top: 20.8, arm: 4.4 }), pad = box([0, 4.0, 0], [1.5, .3, 1.7], 0, X, Y, .16)
move('lat-pulldown', { on: 'lats / midBack biceps rearDelt', cam: [146, 8], ref: 'Wide-Grip_Lat_Pulldown',
  pose: (t, k) => ({ root: [0, 5.3, -.4], hips: [mix(-2, -9, t)], chest: [mix(0, -15, k.lag(-.08))], head: [mix(-10, -8, t)], ...arms(s => ({ hand: [s * 3.6, mix(15.82, 10.35, t), mix(1.2, .85, t) + .35 * bump(t)], bar: [-s, 0, 0], pole: [s * mix(.8, 1.4, t), -1, .1], soft: 8 })), ...sit(3.5, 1.5, 10), fit: [['seat', plane([0, 4.3, 0], Y, X, 1.5, 1.7), .12]] }),
  gear: S => { const m = middle(S).o; return [pad, ...tube([[0, 3.7, 0], [0, .2, 0]], .24), ...tube([[0, .2, -1.8], [0, .2, 6.6]], .2), cyl([-2.1, 6.5, 2.6], [2.1, 6.5, 2.6], .5, 0, .2), ...tube([[0, 6.5, 2.6], [0, 6.5, 6.6]], .2), cyl([-.85, 6.5, 6.6], [.85, 6.5, 6.6], .19), T.parts, T.pull(add(m, [0, .2, 0]), 3.6), cyl([-4.6, m[1], m[2]], [4.6, m[1], m[2]], .15, 3), ...both(s => tube([[s * 4.6, m[1], m[2]], [s * 5.6, m[1] - .55, m[2]]], .15, 3))] } })

// 俯身：屁股往后送，背一直是平的，膝盖只微微弯；手臂只是挂着（world: 方向按地面算，不跟着躯干转）
move('romanian-deadlift', { on: 'hams glutes / lowBack forearm', effort: 'back', cam: [66, 8], ref: 'Stiff-Legged_Dumbbell_Deadlift',
  pose: t => ({ root: [0, mix(8.72, 8.62, t), 0], hips: [mix(2, 72, t)], chest: [mix(2, 68, t)], ...arms(s => ({ world: true, dir: [.02, -1, mix(.27, -.2, t ** .85)], elbow: 7, pron: 82, reach: mix(0, 5, t) })), ...stand(1.15, 6), balance: { z: .4, loads: S => [[S.grip.L.o, 14], [S.grip.R.o, 14]] } }),
  gear: S => dumbbells(S) })

// 撑在地上：手掌平放用 flat；身体用 board 绕着前脚掌转，始终是一条直线
move('push-up', { on: 'chest / frontDelt triceps abs~', effort: 'back', cam: [58, 14], ref: 'Pushups',
  pose: t => { const p = mix(72.3, 88.6, t), z = -7.6; return { root: board(p, z, 58), hips: [p], chest: [p], head: [p - 12], ...arms(s => ({ ...flat(s, [s * 2.4, 0, 4.1], [s * .15, 0, 1]), pole: [s * .8, .4, -1], soft: 8 })), ...legs(s => toes(s * .8, z, 58, { pole: [0, -1, .2] })) } },
  gear: () => mat(-9, 6.5) })
