// 胸：杠铃和史密斯的上斜、下斜、平板推，上斜飞鸟，仰卧上拉，几种俯卧撑，窄握和钻石
import { move, arms, legs, sit, toes, boardAt, bodyAt, flat, roller, middle, ANKLE } from '../move.mjs'
import { rotFor, pivot } from '../lib.mjs'
import { add, sub, mul, mix, mv, euler, sin, cos, X, Y } from '../math.mjs'
import { flatBench, inclineBench, dumbbell, dumbbells, barbell, box, tube, uprights, smith, mat, turn, shift, face } from '../gear.mjs'

const lying = { hips: [-90], arch: 6, chest: [-88] }, planted = legs(s => ({ foot: [s * 2.2, ANKLE, 4.4], out: 22, pole: [s * .5, 1, .3] }))
const bench = flatBench({ z0: -8.2, z1: 2.2 }), inc = inclineBench({ angle: 35, tilt: 8, y: 4.1 })
const reclined = { hips: [-55], arch: 4, chest: [-53], headOn: inc.back, ...sit(4.1, 2.1, 18), fit: [['hips', inc.seat, .12], ['torso', inc.back, .1]] }
/** 握着杠推：top、low 是杠在胸口坐标里的 [沿身体, 胸前]，x 半个握距。t = 0 在顶上，1 碰到胸。 */
const press = (t, x, top, low, pole, more = {}) => arms(s => ({ on: 'chest', hand: [s * x, mix(top[0], low[0], t ** (more.bow ?? 1)), mix(top[1], low[1], t)], bar: [-s, 0, 0], pole: [s * pole[0], pole[1], pole[2]], ext: 8, soft: 7 }))
/** 史密斯的杠只能走竖直线：直接用地面坐标，z 不变。hi、lo 是顶上和碰胸时杠的高度。 */
const railed = (t, hi, lo, z, pole, x = 2.85) => arms(s => ({ hand: [s * x, mix(hi, lo, t), z], bar: [-s, 0, 0], pole: [s * pole[0], pole[1], pole[2]], ext: 8, soft: 7 }))
const RAIL = -2.9, RAIL2 = -3.4

// 靠背 35 度，杠落在锁骨下面一点（再往下手肘就到不了杠的下方），推到肩膀正上方
move('incline-barbell-press', { on: 'chest / frontDelt triceps', effort: 'back', cam: [46, 14], ref: 'Barbell_Incline_Bench_Press_-_Medium_Grip', tempo: [2.1, .3, 1.4, .6],
  pose: t => ({ root: [0, 5.6, .4], ...reclined, ...press(t, 2.9, [16.75, 5.34], [13.3, 1.5], [1.05, -1.08, -.44], { bow: 1.15 }) }),
  gear: S => [inc.parts, uprights(-8.6, 5.5, 14.4, 13), barbell(middle(S).o)] })

// 下斜凳：头低脚高 17 度，膝盖搭在上面的滚筒上，脚背勾住下面的滚筒
const A = 17, F = [0, sin(A), cos(A)], N = [0, cos(A), -sin(A)], C = [0, 4.7, 0], on = (k, h = 0) => add(add(C, mul(F, k)), mul(N, h))
const dpad = box(on(-3.6, -.3), [1.35, .3, 5.1], 0, X, N, .16), dtop = face(dpad, N)
const decline = S => { const a = roller(S, { bone: 'thigh', front: -1, k: .82, w: 1.9 }), b = roller(S, { k: .84, w: 1.9 }), z = 2.6, post = [0, .2, z]
  return [dpad, a.part, b.part, ...tube([on(-7.6, -.75), on(2.4, -.75)], .22), ...tube([on(2.4, -.75), a.c], .18), ...tube([a.c, [0, b.c[1], a.c[2] + .1], b.c], .16), ...tube([on(1.6, -.75), post], .24), ...tube([on(-6.6, -.75), [0, .2, on(-6.6)[2]]], .22), ...tube([[0, .2, on(-6.6)[2]], post], .2), ...tube([[-2.1, .17, z], [2.1, .17, z]], .17), ...tube([[-2.1, .17, on(-6.6)[2]], [2.1, .17, on(-6.6)[2]]], .17)] }
move('decline-barbell-press', { on: 'chest / triceps frontDelt', effort: 'back', cam: [60, 13], ref: 'Decline_Barbell_Bench_Press', tempo: [2.1, .3, 1.4, .6],
  pose: t => ({ root: on(0, 1.1), hips: [-90 - A], arch: 4, chest: [-89 - A], headOn: dtop, ...press(t, 2.85, [12.1, 6.02], [11.6, 1.65], [.8, -.6, -1]), ...legs(s => ({ flex: 2, abd: 7, knee: 84, ankle: -8 })), fit: [['torso', dtop, .1]] }),
  gear: S => [decline(S), uprights(-9.2, 5.5, 10.6, 9.2), barbell(middle(S).o)] })

// 杠只走竖直线：凳子摆到杠正好落在胸中间
move('smith-bench-press', { on: 'chest / frontDelt triceps', effort: 'back', cam: [36, 14, .87, -.07], ref: 'Smith_Machine_Bench_Press', tempo: [2, .3, 1.4, .6],
  pose: t => ({ root: [0, 5.3, .2], ...lying, headOn: bench.top, ...railed(t, 11.2, 6.82, RAIL, [.8, -1, .55]), ...planted, fit: [['torso', bench.top, .1]] }),
  gear: S => { const m = middle(S).o; return [bench.parts, smith(RAIL, m[1], { top: 17.5 })] } })
move('smith-incline-press', { on: 'chest / frontDelt triceps', effort: 'back', cam: [44, 12], ref: 'Smith_Machine_Incline_Bench_Press', tempo: [2, .3, 1.4, .6],
  pose: t => ({ root: [0, 5.6, .4], ...reclined, ...railed(t, 13.78, 8.62, RAIL2, [1.05, -1, .6], 2.9) }),
  gear: S => { const m = middle(S).o; return [inc.parts, smith(RAIL2, m[1], { top: 19 })] } })

// 靠背 30 度；手肘弯度锁住，两手在肩膀正上方和胸两侧之间划弧
const low30 = inclineBench({ angle: 30, tilt: 8, y: 4.1 }), W = [0, sin(30), cos(30)].map((x, i) => i === 1 ? cos(58) : i === 2 ? sin(58) : 0)
move('incline-db-fly', { on: 'chest / frontDelt', effort: 'back', cam: [34, 16], ref: 'Incline_Dumbbell_Flyes', tempo: [2.3, .4, 1.5, .5],
  pose: t => { const a = mix(79, -8, t), dir = add(add(mul(X, cos(a)), mul(W, sin(a))), [0, mix(0, -.16, t), 0]), q = add(mul(X, -sin(a)), mul(W, cos(a))); return { root: [0, 5.6, .4], hips: [-60], arch: 4, chest: [-58], headOn: low30.back, ...arms(() => ({ dir, rot: rotFor(dir, q), elbow: 30, pron: -88, ext: mix(0, 8, t), reach: mix(3, -5, t) })), ...sit(4.1, 2.1, 18), fit: [['hips', low30.seat, .12], ['torso', low30.back, .1]] } },
  gear: S => [low30.parts, dumbbells(S, .56)] })

// 顺躺在凳上，头靠近凳边；两手从下面托住哑铃上面那片的内侧，哑铃靠自己的重量竖着垂下来，手肘微弯，从胸上方划弧到头后
const pull = flatBench({ z0: -8.6, z1: 2.2 }), hung = t => { const a = mix(94, 4, t), r = 5.035 + 2.255 * t - 1.03 * t * t; return [0, 5.55 + r * sin(a), -4.45 - r * cos(a)] }
move('db-pullover', { on: 'chest / lats triceps', effort: 'back', cam: [66, 12], ref: 'Bent-Arm_Dumbbell_Pullover', tempo: [2.4, .4, 1.6, .5],
  pose: t => { const p = hung(t), a = mix(94, 4, t); return { root: [0, 5.3, .2], ...lying, headOn: pull.top, ...arms(s => ({ ...flat(s, add(p, [s * .42, 0, .1]), [-s * .45, 0, -1], [0, -1, 0]), pole: [s * .6, cos(a) * .8, sin(a)], soft: 14 })), ...planted, fit: [['torso', pull.top, .1]] } },
  gear: (S, t) => [pull.parts, dumbbell(sub(hung(t), [0, .62, 0]), Y, .6)] })

// 跪姿：膝盖不动，膝盖到肩膀一条直线绕着膝盖转
const KNEE = [0, .54, -4.73], mid = [0, bodyAt('thighL')[1] - 4.15, bodyAt('thighL')[2]], SH = bodyAt('upArmL')
const kneelAt = h => { let lo = 40, hi = 100; const y = p => add(pivot(KNEE, mid, p), mv(euler([p]), sub(SH, bodyAt('hips'))))[1]; for (let i = 0; i < 30; i++) { const m = (lo + hi) / 2; y(m) > h ? lo = m : hi = m } return { root: pivot(KNEE, mid, lo), pitch: lo } }
move('kneeling-push-up', { on: 'chest / frontDelt triceps', effort: 'back', still: true, cam: [58, 14], ref: 'Pushups',
  pose: t => { const { root, pitch } = kneelAt(mix(5.558, 2.5, t)); return { root, hips: [pitch], chest: [pitch], head: [pitch - 12], ...arms(s => ({ ...flat(s, [s * 2.4, 0, 3.3], [s * .15, 0, 1]), pole: [s * .8, .4, -1], soft: 8 })), ...legs(() => ({ flex: 0, abd: 2, knee: 90 - pitch, ankle: 62, toe: -6 })) } },
  gear: () => mat(-9.5, 6.5) })

/** 脚或手垫高的俯卧撑：fy 脚踩多高，z 前脚掌的位置，h 肩膀多高。 */
const raised = (h, z, fy = 0, heel = 58) => { const b = boardAt(h - fy, z, heel); return { root: add(b.root, [0, fy, 0]), hips: [b.pitch], chest: [b.pitch], head: [b.pitch - 12], ...legs(s => { const l = toes(s * .8, z, heel, { pole: [0, -1, .2] }); return { ...l, foot: add(l.foot, [0, fy, 0]) } }) } }

// 手撑在平凳边沿，凳子横放
const across = shift(turn(flatBench({ z0: -5.2, z1: 5.2 }).parts, 90), [0, 0, 3.7])
move('incline-push-up', { on: 'chest / frontDelt triceps abs~', effort: 'back', still: true, cam: [62, 10], ref: 'Incline_Push-Up_Medium',
  pose: t => ({ ...raised(mix(9.862, 6.4, t), -8.2), ...arms(s => ({ ...flat(s, [s * 2.4, 4.35, 2.9], [s * .15, 0, 1]), pole: [s * .8, .4, -1], soft: 8 })) }),
  gear: () => across })

// 脚搭在凳上，手撑地
const behind = shift(turn(flatBench({ z0: -4.6, z1: 4.6 }).parts, 90), [0, 0, -7.6])
move('decline-push-up', { on: 'chest frontDelt / triceps abs~', effort: 'back', still: true, cam: [60, 12], ref: 'Decline_Push-Up',
  pose: t => ({ ...raised(mix(5.381, 2.3, t), -7.6, 4.35, 80), ...arms(s => ({ ...flat(s, [s * 2.4, 0, 4.7], [s * .15, 0, 1]), pole: [s * .8, .4, -1], soft: 8 })) }),
  gear: () => behind })

// 两手与肩同宽，手肘贴着身体两侧往下，落点比普通卧推低一点
move('close-grip-bench-press', { on: 'triceps / chest frontDelt', effort: 'back', cam: [44, 18], ref: 'Close-Grip_Barbell_Bench_Press', tempo: [2.1, .3, 1.4, .6],
  pose: t => ({ root: [0, 5.3, .2], ...lying, headOn: bench.top, ...press(t, 1.85, [13.35, 6.38], [11.5, 1.64], [.2, -.75, -.75], { bow: 1.2 }), ...planted, fit: [['torso', bench.top, .1]] }),
  gear: S => [bench.parts, uprights(-7.6, 5.5, 11.6, 10.4), barbell(middle(S).o)] })

// 两手在胸口正下方靠拢，食指碰食指、拇指碰拇指
move('diamond-push-up', { on: 'triceps / chest frontDelt abs~', effort: 'back', cam: [50, 16], ref: 'Push-Ups_-_Close_Triceps_Position',
  pose: t => ({ ...raised(mix(5.27, 2.15, t), -7.6), ...arms(s => ({ ...flat(s, [s * .77, 0, 3.3], [-s * .7, 0, 1]), pole: [s * .7, .3, -1], soft: 8 })) }),
  gear: () => mat(-9, 6.5) })
