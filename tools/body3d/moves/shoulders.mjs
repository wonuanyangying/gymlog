// 肩：各种推举、平举、反向飞鸟、直立划船、耸肩、外旋
import { move, arms, legs, both, stand, sit, toes, flat, middle, ANKLE } from '../move.mjs'
import { face, box, cyl, tube, cable, plate, band, dHandle, dumbbells, barbell, inclineBench, tower, stack, smith } from '../gear.mjs'
import { FLOOR } from '../fit.mjs'
import { hug, keys } from '../lib.mjs'
import { add, sub, mul, mix, sin, cos, norm, len, ramp, X, Y, Z } from '../math.mjs'

// 掌心朝自己停在下巴前，手肘在身前；边推边把手肘往两侧打开、掌心转到朝前
const upright = inclineBench({ angle: 80, long: 7.2 })
move('arnold-press', { on: 'frontDelt sideDelt / triceps', cam: [32, 8], ref: 'Arnold_Dumbbell_Press', tempo: [1.6, .45, 2.2, .5],
  pose: t => { const a = 180 * ramp(t, .02, .8); return { root: [0, 5.4, .2], hips: [-10], chest: [-9], head: [-3], ...arms(s => ({ on: 'chest', hand: [s * keys(t, [[0, 1.6], [.4, 3.15], [.7, 3.15], [1, 2.05]]), mix(14.4, 19.95, t), keys(t, [[0, 2.7], [.4, 1.9], [1, .75]])], bar: [s * cos(a), 0, -sin(a)], pole: [s * mix(.12, 1, ramp(t, 0, .6)), -.7, mix(.9, .35, ramp(t, 0, .6))], ext: 6, soft: 9 })), ...sit(4.4, 1.9, 16), fit: [['seat', upright.seat, .12], ['torso', upright.back, .1]] } },
  gear: S => [upright.parts, dumbbells(S)] })

// 站直，从肩两侧竖直推到头顶
move('standing-db-press', { on: 'frontDelt sideDelt / triceps abs~', cam: [30, 7], ref: 'Standing_Dumbbell_Press',
  pose: t => ({ hips: [0], chest: [mix(-3, -1, t)], head: [0], ...arms(s => ({ on: 'chest', hand: [s * keys(t, [[0, 3.4], [.35, 3.6], [.7, 3.2], [1, 2.05]]), mix(15.25, 19.98, t), mix(1.0, .5, t)], bar: [-s, mix(-.06, 0, t), 0], pole: [s * .9, -.6, .2], ext: 6, soft: 9 })), ...stand(1.35, 10), balance: { z: .45, loads: S => [[S.grip.L.o, 8], [S.grip.R.o, 8]] } }),
  gear: S => dumbbells(S) })

// 杠贴着身体竖直往上，手肘带头往两侧抬，到胸口停；手肘不高过肩
move('upright-row', { on: 'sideDelt traps / biceps forearm', cam: [28, 8], ref: 'Upright_Barbell_Row', tempo: [1.4, .6, 2.1, .4],
  pose: t => ({ hips: [0], chest: [mix(1, -1, t)], ...arms(s => ({ hand: [s * 2.5, mix(7.55, 10.95, t), mix(1.6, 1.85, t)], bar: [-s, 0, 0], pole: [s, .2 * t, mix(-.5, .6, t)], ext: mix(0, -32, t), soft: 8, shrug: mix(-3, 11, t) })), ...stand(1.25), balance: { z: .45, loads: S => [[middle(S).o, 15]] } }),
  gear: S => barbell(middle(S).o, X, { half: 7.2, inner: 5, plates: [[1.25, .35]] }) })

// 两手抱着杠铃片两侧，手臂几乎伸直抬到肩高
const tilt = t => mix(22, 90, t) + 23 * (1 - t)   // 片的倾斜跟着小臂走，手腕不用硬掰
move('plate-front-raise', { on: 'frontDelt / chest traps', cam: [54, 8], ref: 'Front_Plate_Raise',
  pose: t => { const e = mix(22, 90, t), g = tilt(t); return { hips: [1], chest: [mix(2, -1, t)], ...arms(() => ({ hand: [0, 13.42 - mix(5.85, 5.68, t) * cos(e), mix(.45, .42, t) + mix(5.85, 5.68, t) * sin(e)], r: 1.6, bar: [0, sin(g), cos(g)], soft: 9, curl: .45 })), ...stand(1.25), balance: { z: .5, loads: S => [[middle(S).o, 5]] } } },
  gear: (S, t) => { const g = tilt(t), o = middle(S).o, n = [0, -cos(g), sin(g)]; return [plate(o, n, 1.6, .34), cyl(add(o, mul(n, -.2)), add(o, mul(n, .2)), .34, 3, .03)] } })

// 手臂只是挂着杠，肩膀直直往上
move('barbell-shrug', { on: 'traps / forearm', cam: [36, 8], ref: 'Barbell_Shrug', tempo: [1.1, 1.2, 1.9, .5],
  pose: t => ({ hips: [2], chest: [mix(3, 1, t)], head: [mix(1, -1, t)], ...arms(s => ({ hand: [s * 2.25, mix(7.38, 8.15, t), mix(1.35, 1.2, t)], bar: [-s, 0, 0], pole: [s * .4, 0, -1], soft: 6, shrug: mix(-5, 25, t) })), ...stand(1.2), balance: { z: .45, loads: S => [[middle(S).o, 40]] } }),
  gear: S => barbell(middle(S).o, X, { plates: [[1.9, .4]] }) })

// 手臂在肩的高度往两侧打开，弹力带拉到胸前
move('band-pull-apart', { on: 'rearDelt / midBack traps', cam: [26, 12], ref: 'Band_Pull_Apart', tempo: [1.4, .8, 2.1, .4],
  pose: t => ({ hips: [0], chest: [mix(1, -3, t)], ...arms(() => ({ ...hug(mix(80, 12, t), mix(3, 1, t)), elbow: 12, pron: 0, reach: mix(6, -10, t) })), ...stand(1.25), balance: { z: .45 } }),
  gear: S => { const L = S.grip.L, R = S.grip.R, end = (h, k) => add(h.o, mul(h.g, k)); return band([add(end(L, -.6), [0, -.8, 0]), end(L, -.5), end(L, .55), end(R, .55), end(R, -.5), add(end(R, -.6), [0, -.8, 0])]) } })

/** 不练的右手叉在腰上。y、z 是手掌贴着胯侧的位置。 */
const onHip = (y, z) => ({ ...flat(-1, [-1.7, y, z], [.25, -.85, .5], [-1, .1, .1]), pole: [-1, .1, -.7], soft: 20, curl: .2 })

// 滑轮在右边最低处，钢缆从身前经过；左手从大腿前往左侧抬到肩高
const lowR = tower({ x: -6.6, z: 1.9, h: 1.5, top: 15.5, face: -90 })
move('cable-lateral-raise', { on: 'sideDelt:L / traps:L', cam: [24, 9], ref: 'Standing_Low-Pulley_Deltoid_Raise', tempo: [1.4, .5, 2.1, .4],
  pose: (t, k) => ({ hips: [2], chest: [3], armL: { elev: mix(10, 86, t), plane: mix(80, 20, ramp(t, 0, .35)), elbow: mix(16, 20, t), rot: mix(0, 8, t), pron: mix(30, 24, t), ext: -4 * k.v }, armR: onHip(9.35, .05), ...stand(1.3), balance: { z: .45 } }),
  gear: S => { const h = S.grip.L, to = add(h.o, mul(norm(sub(lowR.pulley, h.o)), 1.1)); return [lowR.parts, lowR.pull(to, 8.47), dHandle(h, to)] } })

// 手肘贴着身侧弯 90 度不动，前臂像开门一样从肚子前转到外面
const midR = tower({ x: -7, z: 2.4, h: 11, top: 16, face: -90 })
move('cable-external-rotation', { on: 'rearDelt:L / midBack:L~', cam: [22, 24], ref: 'External_Rotation_with_Cable', tempo: [1.5, .6, 2.2, .4],
  pose: t => { const a = mix(-47, 44, t); return { hips: [0], chest: [0], armL: { aim: [.15, -1, .05], fold: [sin(a), 0, cos(a)], elbow: mix(91, 86, t), pron: 0 }, armR: { world: true, dir: [.2, -1, .02], elbow: 12, pron: 15, curl: .4 }, ...stand(1.3), balance: { z: .45 } } },
  gear: S => { const h = S.grip.L, to = add(h.o, mul(norm(sub(midR.pulley, h.o)), 1.1)); return [midR.parts, midR.pull(to, 4.36), dHandle(h, to)] } })

// 左手抓右边的钢缆、右手抓左边的，手臂从胸前交叉往两侧打开
const highs = both(s => [tower({ x: s * 9.6, z: 4, h: 15.8, top: 19, face: s * 90 })])
move('cable-reverse-fly', { on: 'rearDelt / midBack traps', cam: [150, 10], ref: 'Cable_Rear_Delt_Fly', tempo: [1.4, .8, 2.2, .4],
  pose: t => ({ root: [0, 8.75, 0], hips: [2], chest: [mix(4, 0, t)], ...arms(s => ({ ...hug(mix(104, 8, t), mix(s * 5, -7, t)), elbow: 20, pron: -88, reach: mix(8, -10, t) })), legL: { foot: [1.1, ANKLE, .9], out: 6 }, legR: { foot: [-1.1, ANKLE, -.8], out: 10 }, balance: { z: .3 } }),
  gear: S => both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], T = highs[s > 0 ? 1 : 0], to = add(h.o, mul(norm(sub(T.pulley, h.o)), 1.1)); return [T.parts, T.pull(to, 6.96), dHandle(h, to)] }) })

// 坐在直立靠背上，杠贴着脸前的竖轨直上直下
const sb = inclineBench({ angle: 84, long: 7.4 }), RAIL = 1.0
move('smith-shoulder-press', { on: 'frontDelt sideDelt / triceps', cam: [36, 9], ref: 'Smith_Machine_Overhead_Shoulder_Press',
  pose: t => ({ root: [0, 5.4, .2], hips: [-6], chest: [-5], head: [-4], ...arms(s => ({ hand: [s * 3.4, mix(11.2, 15.7, t), RAIL], bar: [-s, 0, 0], pole: [s, -.7, .65], ext: mix(14, 6, t), soft: 9 })), ...sit(4.6, 1.9, 16), fit: [['seat', sb.seat, .12], ['torso', sb.back, .1]] }),
  gear: S => [sb.parts, smith(RAIL, middle(S).o[1], { top: 18.6, plates: [[1.6, .35]] })] })

// 左膝跪地、右脚在前，左手握杠头从肩前沿弧线往前上方推
const LEN = 18.8, PIV = [1.6, .55, 18.9], far = y => PIV[2] - Math.sqrt(LEN * LEN - (y - PIV[1]) ** 2)
move('landmine-press', { on: 'frontDelt:L / triceps:L chest:L', cam: [48, 11], ref: 'Landmine_Linear_Jammer',
  pose: t => { const y = mix(9.4, 13.62, t); return { root: [0, 4.9, -.6], hips: [mix(1, 5, t)], chest: [mix(1, 9, t)], head: [2], armL: { hand: [mix(1.95, 1.7, t), y, far(y)], bar: norm(sub([mix(1.95, 1.7, t), y, far(y)], PIV)), pole: [mix(.35, .15, t), -1, -.1], ext: 4, soft: 9, reach: mix(0, 7, t) }, armR: onHip(5.14, .1), legL: { flex: mix(1, 5, t), abd: 3, knee: 89, ankle: 61, toe: 0 }, legR: { foot: [-1.3, ANKLE, 3.6], out: 5, pole: [0, 1, .3] }, fit: [['shins', FLOOR, .05, 'L']] } },
  gear: S => { const h = S.grip.L.o, d = norm(sub(PIV, h)), P = k => add(h, mul(d, k)); return [cyl(P(-1.0), P(2.9), .25, 3), cyl(P(2.9), P(3.15), .42, 3), { ...cyl(P(3.15), PIV, .15, 3) }, cyl(P(1.75), P(2.15), 1.4, 2, .09), cyl(P(1.35), P(1.7), .42, 6), box([PIV[0], .12, PIV[2]], [1.5, .12, 1.3], 2), ...both(s => box([PIV[0] + s * .38, .55, PIV[2]], [.1, .45, .5], 1)), cyl([PIV[0] - .5, .6, PIV[2]], [PIV[0] + .5, .6, PIV[2]], .16, 3)] } })

// 大臂外侧顶着滚筒垫，绕肩膀往两边抬到和肩平；小臂一直朝前
const ls = inclineBench({ angle: 82, stand: false, long: 7.4 })
move('lateral-raise-machine', { on: 'sideDelt / traps', cam: [30, 10], tempo: [1.4, .6, 2.2, .4],
  pose: t => { const e = mix(12, 86, t); return { root: [0, 5.4, .2], hips: [-8], chest: [-6], head: [-2], ...arms(s => ({ aim: [s * sin(e), -cos(e), .1], fold: [0, 0, 1], elbow: 88, pron: 0, shrug: mix(-2, 2, t) })), ...sit(4.5, 1.8), fit: [['seat', ls.seat, .12], ['torso', ls.back, .1]] } },
  gear: (S, t) => { const e = mix(12, 86, t), H = 9.8, top = [0, H, -3.4]; return [ls.parts, tube([[0, 3.6, .2], [0, .2, .2]], .24), tube([[0, .2, 2.4], [0, .2, -6]], .22), tube([[-2, .2, 2.4], [2, .2, 2.4]], .2), tube([[0, .2, -3.4], top], .26), tube([[-1.85, H, -3.4], [1.85, H, -3.4]], .22), stack([0, 0, -5.8], t * 2, { h: 13 }),
    ...both(s => { const n = s > 0 ? 'L' : 'R', sh = S.P['upArm' + n], el = S.P['foreArm' + n], u = norm(sub(el, sh)), out = norm([s * cos(e), sin(e), 0]), c = add(add(mix(sh, el, .8), mul(out, .98)), [0, 0, .1]), P = [s * 1.85, H, -3.4], q = [c[0] + out[0] * .3, c[1] + out[1] * .3, -3.0], h = S.grip[n]; return [cyl(add(P, [0, 0, -.35]), add(P, [0, 0, .5]), .45, 2), ...tube([P, q, [q[0], q[1], c[2] + 1.2]], .17), cyl(add(c, [0, 0, -1.05]), add(c, [0, 0, 1.05]), .46, 0, .15), cyl(add(h.o, mul(h.g, -.6)), add(h.o, mul(h.g, .6)), .16, 6), ...tube([[q[0], q[1], c[2] + 1.2], [q[0], q[1], h.o[2]], add(h.o, mul(h.g, -.6))], .12)] })] } })

// 胸口贴着靠垫反着坐，手臂从正前方沿弧线往两侧打开
const cp = box([0, 8.2, 1.9], [1.25, 1.85, .3], 0, X, Y, .16), rs = box([0, 4.1, -.4], [1.5, .3, 1.7], 0, X, Y, .16)
move('reverse-pec-deck', { on: 'rearDelt / midBack', cam: [146, 12], ref: 'Reverse_Machine_Flyes', tempo: [1.4, .8, 2.2, .4],
  pose: t => ({ root: [0, 5.3, -.6], hips: [4], chest: [mix(5, 3, t)], ...arms(() => ({ ...hug(mix(84, 4, t), mix(0, -3, t)), elbow: 16, pron: -90, reach: mix(6, -10, t) })), ...sit(2.6, 2.4, 20), fit: [['seat', face(rs), .12], ['chest', face(cp, [0, 0, -1]), .1]] }),
  gear: (S, t) => [cp, rs, tube([[0, 3.8, -.4], [0, .2, -.4]], .24), tube([[0, .2, -2.4], [0, .2, 7.9]], .22), tube([[-2, .2, -2.4], [2, .2, -2.4]], .2), tube([[0, 8.2, 2.2], [0, 8.2, 5]], .2), tube([[0, .2, 5], [0, 16.6, 5]], .26), tube([[0, 16.6, 5], [0, 16.6, .4]], .24), tube([[-1.3, 16.6, .4], [1.3, 16.6, .4]], .24), stack([0, 0, 7.9], t * 1.9, { h: 15 }),
    ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'].o, P = [s * 1.3, 16.1, .4]; return [cyl(add(P, [0, -.2, 0]), add(P, [0, .7, 0]), .4, 2), ...tube([P, [h[0], 16.1, h[2]], add(h, [0, -.72, 0])], .15), cyl(add(h, [0, -.7, 0]), add(h, [0, .7, 0]), .17, 6)] })] })
