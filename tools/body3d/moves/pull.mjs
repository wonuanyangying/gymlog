// 背和肩：直臂下压、坐姿划船、杠铃划船、山羊挺身、俯身飞鸟、面拉、耸肩、靠墙天使
import { move, arms, legs, both, stand, flat, roller, middle, ANKLE } from '../move.mjs'
import { plane } from '../fit.mjs'
import { pin, keys, crossed } from '../lib.mjs'
import { add, sub, mul, mix, sin, cos, norm, ramp, X, Y, Z, bump } from '../math.mjs'
import { dumbbells, barbell, box, cyl, tube, tower, rope, wall } from '../gear.mjs'

// 手臂像一根整的杠杆，从比肩略高压到大腿前；上身前倾 20 度不变
const top = tower({ z: 9, h: 18.2, top: 20.2, arm: 1.3 })
move('straight-arm-pulldown', { on: 'lats / triceps abs~', cam: [62, 8], ref: 'Straight-Arm_Pulldown', tempo: [1.5, .9, 2.4, .4],
  pose: t => { const e = mix(106, 7, t); return { root: [0, 8.8, 0], hips: [24], chest: [21], head: [12], ...arms(s => ({ aim: [s * mix(.1, .128, t), -cos(e), sin(e)], fold: [-s, -.25, 0], elbow: 15, pron: 0, ext: mix(-6, 4, t), reach: mix(6, -3, t) })), ...stand(1.2, 7), balance: { z: .4 } } },
  gear: S => { const m = middle(S).o; return [top.parts, top.pull(add(m, [0, .22, .1]), 4.1), cyl([-2.7, m[1], m[2]], [2.7, m[1], m[2]], .15, 3), cyl(add(m, [0, 0, 0]), add(m, [0, .3, .12]), .1, 2)] } })

// 先坐直（up，手臂还是直的）再屈肘拉向肚脐（row），手肘贴着身体往后；上身前后只晃一点
const low = tower({ z: 12.6, h: 7.3, top: 14.5, arm: 1 }), pad = box([0, 3.6, -.5], [1.5, .3, 2.4], 0, X, Y, .16)
move('seated-row', { on: 'midBack / lats biceps rearDelt', cam: [112, 10, .88], ref: 'Seated_Cable_Rows', tempo: [1.4, .9, 2.1, .4],
  pose: t => { const up = ramp(t, 0, .5), row = ramp(t, .25, 1), lean = mix(16, -3, up); return { root: [0, 5.0, -.35], hips: [lean], chest: [mix(17, -5, up)], head: [mix(8, -2, t)], ...arms(s => ({ hand: [s * .62, mix(8.1, 7.3, t), 7.91 - 2.3 * up - 4.01 * row], bar: [-s * .12, 1, mix(.1, .02, t)], pole: [s * .32, -.8, -.7], ext: mix(2, -4, t), soft: 7, reach: mix(9, -12, t) })), ...legs(s => ({ foot: [s * 1.1, 3.9, 8.05], footRot: [-52, s * 5, 0], pole: [s * .1, 1, .1], soft: 18 })), fit: [['hips', { ...plane([0, 3.9, -.5], Y, X, 1.5, 2.4) }, .12]] } },
  gear: S => { const m = middle(S).o, apex = add(m, [0, .02, 1.25]); return [pad, tube([[0, 3.3, -2], [0, .2, -2.4]], .22), tube([[0, 3.3, 1], [0, 3.2, 7.3], [0, .2, 7.7]], .22), tube([[0, .2, -3.2], [0, .2, 12.8]], .22), tube([[-1.7, .2, -3], [1.7, .2, -3]], .2), ...both(s => [box([s * 1.1, 3.55, 8.8], [.62, .09, 1.35], 2, X, [0, .62, -.79], .05), ...tube([[0, 2.6, 7.4], [s * 1.1, 2.9, 8.55]], .18)]), low.parts, low.pull(apex, 2.55), ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], a = add(h.o, mul(h.g, .62)), b = add(h.o, mul(h.g, -.62)); return [cyl(b, a, .16, 6), ...tube([a, apex], .09, 3), ...tube([b, apex], .09, 3)] })] } })

// 上身和地面约 30 度，整组不变；杠贴着大腿往肚脐拉，手肘往后上方走
const P = 60, D = [0, -cos(P), sin(P)]
move('barbell-row', { on: 'midBack lats / biceps rearDelt lowBack', cam: [62, 9], ref: 'Bent_Over_Barbell_Row',
  pose: t => ({ root: [0, 8.2, 0], hips: [P + 3], chest: [P], head: [P - 18], ...arms(s => ({ on: 'chest', hand: add(mix([s * 2.4, 13.35 + D[1] * 6.18, .16 + D[2] * 6.18], [s * 2.4, 10.6, 1.65], t), [0, .5 * bump(t), 0]), bar: [-s, 0, 0], pole: [s * .5, -.35, -1], ext: mix(0, -6, t), soft: 7, reach: mix(6, -10, t) })), ...stand(1.2, 8), balance: { z: .6, loads: S => [[middle(S).o, 35]] } }),
  gear: S => barbell(middle(S).o, X, { plates: [[1.9, .4]] }) })

// 罗马椅：腿和胯固定在 45 度，从胯折叠到上身比水平低一点，再抬回一条直线
const HIP = [1.06, 7.62, 1.2], leg = [0, -Math.SQRT1_2, -Math.SQRT1_2], front = [0, -Math.SQRT1_2, Math.SQRT1_2], hipPad = add([0, HIP[1], HIP[2]], add(mul(leg, 1.35), mul(front, 1.28)))
move('back-extension', { on: 'lowBack / glutes hams', effort: 'back', cam: [106, 16], ref: 'Hyperextensions_Back_Extensions', tempo: [2.2, .3, 1.9, .9],
  pose: t => { const p = mix(46, 106, t); return pin({ root: [0, 7.4, 1], hips: [p], chest: [mix(44, 108, t)], head: [mix(40, 98, t)], ...crossed(), ...legs(s => ({ foot: add([s * 1.0, HIP[1], HIP[2]], mul(leg, 8.28)), footRot: [44, s * 5, 0], pole: [0, -.7, .7], soft: 4 })) }, 'thighL', HIP) },
  gear: S => { const r = roller(S, { front: -1, k: .95 }); return [box(hipPad, [1.7, .32, 1.15], 0, X, mul(front, -1), .16), ...tube([add(hipPad, mul(front, .3)), [0, 2.6, hipPad[2] - .9], [0, .2, hipPad[2] - .9]], .24), r.part, ...both(s => tube([[s * 2.0, r.c[1], r.c[2]], [s * 2.0, .95, r.c[2] + .5], [s * 2, .9, -3.6]], .15)), box([0, .74, -4.66], [2.2, .12, 1.4], 2, X, [0, .7, .72], .05), tube([[0, 1.2, -4], [0, .2, -3.2]], .22), tube([[0, .2, -5.4], [0, .2, 3.6]], .24), tube([[-2.2, .2, 3.6], [2.2, .2, 3.6]], .22), tube([[-2.2, .2, -5.4], [2.2, .2, -5.4]], .22), ...both(s => [...tube([[0, 6.0, hipPad[2] + .45], [s * 2.1, 6.0, hipPad[2] + .45], [s * 2.1, 6.4, hipPad[2] + 1.5]], .14)])] } })

// 俯到接近水平，手臂往正侧面张开到快和后背一样高，手肘弯度不变
move('reverse-fly', { on: 'rearDelt / midBack', cam: [28, 12, .93], ref: 'Seated_Bent-Over_Rear_Delt_Raise', tempo: [1.4, .8, 2.1, .4],
  pose: t => { const a = mix(6, 92, t); return { root: [0, 8.35, 0], hips: [80], chest: [78], head: [58], ...arms(s => ({ aim: [s * sin(a), -cos(a), .05], fold: [-s * cos(a), -sin(a), .1], elbow: 18, pron: -86, reach: mix(5, -10, t) })), ...stand(1.25, 8), balance: { z: .5 } } },
  gear: S => dumbbells(S, .5) })

// 往脸的方向拉，两手从并着到边拉边分开；到位时手肘和肩同高、小臂竖起来，拇指朝后。绳子一直从小指那头进手，球头在拇指这头；半根绳子 3.4 长，绳结的位置由它算出来
const face = tower({ z: 11.9, h: 15.2, top: 19.4 })
move('face-pull', { on: 'rearDelt / midBack traps', cam: [128, 10], ref: 'Face_Pull', tempo: [1.4, 1, 2.1, .4],
  pose: t => { const w = mix(-5, 97, t); return { root: [0, 8.72, 0], hips: [0], chest: [mix(1, -4, t)], head: [0], ...arms(s => ({ aim: [s * sin(w), mix(.22, -.06, t), cos(w)], fold: norm(keys(t, [[0, [-s * .35, .8, 0]], [.5, [-s * .55, .62, .6]], [.75, [-s * .4, .75, .6]], [1, [-s * .1, 1, .2]]])), elbow: mix(8, 122, t), pron: mix(0, -70, t), reach: mix(7, -10, t) })), legL: { foot: [1.15, ANKLE, 1.1], out: 6 }, legR: { foot: [-1.15, ANKLE, -.9], out: 10 }, balance: { z: .35 } } },
  gear: S => { const m = middle(S).o, d = norm(sub(face.pulley, m)), knot = add(m, mul(d, Math.sqrt(3.4 ** 2 - (S.grip.L.o[0] - S.grip.R.o[0]) ** 2 / 4))); return [face.parts, face.pull(knot, 1.3), rope(S, knot)] } })

// 手臂只是挂着，两边肩膀直直往上找耳朵
move('shrug', { on: 'traps / forearm', cam: [150, 10], ref: 'Dumbbell_Shrug', tempo: [1.1, 1.3, 1.9, .5],
  pose: t => ({ hips: [0], chest: [mix(1, -1, t)], head: [mix(0, -2, t)], ...arms(() => ({ elev: mix(8, 9, t), plane: 4, elbow: 6, pron: 4, shrug: mix(-5, 25, t) })), ...stand(1.2), balance: { z: .45 } }),
  gear: S => dumbbells(S, .66) })

// 屁股、上背、后脑贴墙，手臂贴着墙从 W 滑到接近伸直
const back = plane([0, 9, -2.25], Z)
move('wall-angel', { on: 'traps midBack / rearDelt', cam: [24, 6], ref: 'Standing_Shoulder_Wall_Slide', tempo: [2.6, .6, 2.6, .5], work: t => .55 + .25 * t,
  pose: t => { const a = mix(-20, 64, t); return { root: [0, 8.35, -1], hips: [1], chest: [-3], head: [-10], ...arms(s => ({ aim: [s * cos(a), sin(a), mix(-.2, -.15, t)], fold: [-s * sin(a), cos(a), mix(-.09, 0, t)], elbow: mix(112, 24, t), pron: 0, curl: .12, ext: 4 })), ...stand(1.1, 6, .3), fit: [['torso', back, .06]] } },
  gear: () => wall(-2.35, 5, 10) })
