// 胸和肩的自由重量：卧推、飞鸟、双杠、推举、前平举
import { move, arms, legs, both, stand, sit, middle, ANKLE } from '../move.mjs'
import { rotFor, upIn } from '../lib.mjs'
import { add, sub, mul, mix, norm, ramp, bump, sin, cos, X, Y, Z } from '../math.mjs'
import { flatBench, inclineBench, dumbbells, barbell, cyl, tube, uprights, dipBars, stack } from '../gear.mjs'

const lying = { hips: [-90], arch: 6, chest: [-88] }, planted = legs(s => ({ foot: [s * 2.2, ANKLE, 4.4], out: 22, pole: [s * .5, 1, .3] }))
const bench = flatBench({ z0: -8.2, z1: 2.2 })
// 杠落在乳头附近，到顶时在肩膀正上方；到底时小臂竖直，大臂和身体约 60 度
move('barbell-bench-press', { on: 'chest / frontDelt triceps', effort: 'back', cam: [40, 20], ref: 'Barbell_Bench_Press_-_Medium_Grip', tempo: [2.1, .3, 1.4, .6],
  pose: t => ({ root: [0, 5.3, .2], ...lying, headOn: bench.top, ...arms(s => ({ on: 'chest', hand: [s * 3.1, mix(13.35, 11.95, t ** 1.2), mix(6.2, 1.54, t)], bar: [-s, 0, 0], pole: [s * .8, -.55, -1], ext: 8, soft: 7 })), ...planted, fit: [['torso', bench.top, .1]] }),
  gear: S => [bench.parts, uprights(-7.6, 5.5, 11.6, 10.4), barbell(middle(S).o)] })

// 哑铃竖直上下，不往脚的方向飘；靠背 35 度
const inc = inclineBench({ angle: 35, tilt: 8, y: 4.1 }), U = upIn(-55).map((x, i) => i === 2 ? -x : x)
move('incline-db-press', { on: 'chest / frontDelt triceps', cam: [46, 14], ref: 'Incline_Dumbbell_Press',
  pose: t => ({ root: [0, 5.6, .4], hips: [-55], arch: 4, chest: [-53], headOn: inc.back, ...arms(s => ({ on: 'chest', hand: add([s * mix(3.85, 1.75, t ** 2), 14.45, 2.55], mul(U, mix(0, 3.8, t))), bar: [-s, mix(.14, 0, t), 0], pole: [s * .8, -.75, -.7], ext: 10, soft: 9 })), ...sit(4.1, 2.1, 18), fit: [['hips', inc.seat, .12], ['torso', inc.back, .1]] }),
  gear: S => [inc.parts, dumbbells(S)] })

// 手肘弯度锁住，像抱着大球；掌心一直相对，打开到和胸差不多高
move('db-fly', { on: 'chest / frontDelt', effort: 'back', cam: [30, 24], ref: 'Dumbbell_Flyes', tempo: [2.3, .4, 1.5, .5],
  pose: t => { const a = mix(84, -4, t), dir = [cos(a), -.03, sin(a)]; return { root: [0, 5.3, .2], ...lying, headOn: bench.top, ...arms(() => ({ dir, rot: rotFor(dir, [-sin(a), 0, cos(a)]), elbow: 24, pron: -88, ext: mix(0, 8, t), reach: mix(3, -5, t) })), ...planted, fit: [['torso', bench.top, .1]] } },
  gear: S => [bench.parts, dumbbells(S, .56)] })

// 上身一直前倾，手肘朝斜后方，下到大臂和地面差不多平；重心始终在两手之间
const BAR = 10.2
move('dips', { on: 'chest / triceps frontDelt', effort: 'back', cam: [52, 8], ref: 'Dips_-_Chest_Version', tempo: [2.1, .3, 1.4, .5],
  pose: t => ({ root: [0, mix(BAR + 1.72, BAR - .5, t), 0], hips: [mix(14, 26, t)], chest: [mix(18, 36, t)], head: [mix(12, 24, t)], ...arms(s => ({ hand: [s * 2.55, BAR, 0], bar: [0, 0, 1], pole: [s * .5, .15, -1], soft: 6, shrug: mix(-6, 3, t) })), ...legs(s => ({ flex: mix(8, 20, t), knee: 84, ankle: 28, abd: -6 })), balance: { z: 0 } }),
  gear: () => dipBars(BAR, { x: 2.55 }) })

// 靠背 80 度坐着推：从耳朵两侧竖直推到头顶，小臂一直竖直，手肘略朝前
const upright = inclineBench({ angle: 80, long: 7.2 })
move('db-shoulder-press', { on: 'frontDelt sideDelt / triceps', cam: [30, 8], ref: 'Dumbbell_Shoulder_Press',
  pose: t => ({ root: [0, 5.4, .2], hips: [-10], chest: [-9], head: [-3], ...arms(s => ({ on: 'chest', hand: [s * (mix(3.45, 1.95, t ** 4) + .7 * bump(t)), mix(15.15, 19.88, t), mix(1.15, 1.2, t)], bar: [-s, mix(-.06, 0, t), 0], pole: [s * .9, -.6, .2], ext: 6, soft: 9 })), ...sit(4.4, 1.9, 16), fit: [['seat', upright.seat, .12], ['torso', upright.back, .1]] }),
  gear: S => [upright.parts, dumbbells(S)] })

// 杠从锁骨前贴着脸竖直往上，过了额头再到头顶正上方；头先往后让，再回来
move('barbell-overhead-press', { on: 'frontDelt sideDelt / triceps abs~ glutes~', cam: [48, 7], ref: 'Standing_Military_Press',
  pose: t => { const y = mix(14.95, 19.85, t), past = ramp(y, 15.9, 18.6), away = bump(ramp(y, 13.3, 18)); return { hips: [mix(-1, 1, past)], chest: [mix(-6, 1, past)], head: [mix(-4, 0, past) - 13 * away],
    ...arms(s => ({ hand: [s * 2.7, y, mix(1.5, .42, past)], bar: [-s, 0, 0], pole: [s * mix(1.2, .8, t), -1 + t * .6, mix(1.9, .4, ramp(t, 0, .6))], reach: mix(12, 0, t), fingers: [0, 1, mix(-.35, -.12, t)], soft: 7 })), ...stand(1.25, 8), balance: { z: .5, loads: S => [[middle(S).o, 25]] } } },
  gear: S => barbell(middle(S).o, X, { plates: [[1.9, .35]] }) })

// 推肩机：横把手从下巴高度推到头顶，两根摆臂绕身后的转轴走（把手的轨迹是一段弧，摆臂不会变长），配重跟着升
const PIVOT = [0, 12.6, -3.7], HEAD = 11.2, SWING = Math.hypot(HEAD - PIVOT[1], .9 - PIVOT[2])
move('shoulder-press-machine', { on: 'frontDelt sideDelt / triceps', cam: [34, 9], ref: 'Machine_Shoulder_Military_Press',
  pose: t => { const y = mix(HEAD, HEAD + 4.95, t); return { root: [0, 5.4, .2], hips: [-10], chest: [-9], head: [-3], ...arms(s => ({ hand: [s * 2.85, y, PIVOT[2] + Math.sqrt(SWING ** 2 - (y - PIVOT[1]) ** 2)], bar: [-s, 0, 0], pole: [s * .85, -.7, .8], ext: 8, soft: 10 })), ...sit(4.4, 1.9, 16), fit: [['seat', upright.seat, .12], ['torso', upright.back, .1]] } },
  gear: (S, t) => [upright.parts, stack([0, 0, -6.2], t * 3.2), ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'].o, P = [s * 3.9, PIVOT[1], PIVOT[2]]; return [cyl(add(h, [s * .6, 0, 0]), add(h, [-s * .65, 0, 0]), .16, 6), ...tube([add(h, [s * .55, 0, 0]), [s * 3.9, h[1], h[2]], P], .2), cyl([s * 3.65, P[1], P[2]], [s * 4.15, P[1], P[2]], .42, 2, .06), ...tube([[s * 3.9, .2, -3.7], P], .24), ...tube([[s * 3.9, .2, -5.6], [s * 3.9, .2, -.8]], .22)] }), ...tube([[-3.9, PIVOT[1], -3.7], [3.9, PIVOT[1], -3.7]], .2), ...tube([[-3.9, .2, -4.4], [3.9, .2, -4.4]], .22)] })

// 两只手一起往正前方抬到肩高，手肘微弯，身体不后仰
move('front-raise', { on: 'frontDelt / chest', cam: [58, 8], ref: 'Front_Dumbbell_Raise',
  pose: (t, k) => ({ hips: [1], chest: [mix(2, 0, t)], ...arms(() => ({ plane: mix(80, 87, t), elev: mix(13, 89, t), elbow: mix(10, 13, t), pron: mix(84, 80, t), ext: -4 * k.v })), ...stand(1.2), balance: { z: .5, loads: S => [[S.grip.L.o, 3], [S.grip.R.o, 3]] } }),
  gear: S => dumbbells(S, .52) })
