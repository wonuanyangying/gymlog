// 手臂新增：各种弯举、腕弯举、臂屈伸，以及坐姿弯举机、臂屈伸机、辅助双杠机
import { move, arms, legs, both, stand, sit, flat, middle, ANKLE } from '../move.mjs'
import { plane } from '../fit.mjs'
import { shortBar, pin, overHand } from '../lib.mjs'
import { add, sub, mul, mix, norm, sin, cos, ramp, X, Y, Z } from '../math.mjs'
import { flatBench, inclineBench, dumbbell, dumbbells, ezHeld, cyl, box, tube, tower, rope, dHandle, stack, face } from '../gear.mjs'

// 大臂贴着身体不动、只弯手肘时握点在哪（写 on: 'chest'，跟着上身走）。arm 大臂往前多少度，bend 手肘弯多少度，palm 是杠偏在手心那一侧多少：反握 .42，正握 -.32
const grip = (s, x, arm, bend, palm, long = 3.48) => { const b = arm + bend; return { on: 'chest', hand: [s * x, 13.42 - 2.46 * cos(arm) - long * cos(b) + palm * sin(b), .16 + 2.46 * sin(arm) + long * sin(b) + palm * cos(b)] } }

// 曲杆：握在两段斜的地方，手腕比直杆放松；手肘停在肋骨两侧
move('ez-bar-curl', { on: 'biceps / forearm', cam: [36, 8], ref: 'EZ-Bar_Curl',
  pose: t => { const arm = mix(6, 10.5, t); return { hips: [0], chest: [mix(1, -1.5, t)], ...arms(s => ({ ...grip(s, 1.5, arm, mix(11, 133, t), .42), bar: [s, 0, 0], tilt: 23, pole: [s * mix(.16, .03, t), -1, -.35], ext: mix(0, -6, t) })), ...stand(1.35), balance: { z: .4, loads: S => [[middle(S).o, 5]] } } },
  gear: S => ezHeld(S, { plates: [[1.1, .4]] }) })

// 坐在凳边，手肘抵住大腿内侧，只有前臂在动
const stool = flatBench({ y: 4.7, z0: -3.2, z1: 1.2 })
move('concentration-curl', { on: 'biceps:L / forearm:L', cam: [24, 12, .93], ref: 'Concentration_Curls',
  pose: t => ({ root: [0, 5.7, -.6], hips: [42], chest: [60, 5, -3], head: [34, -12], armL: { prop: [1.98, 5.52, 3.3], pole: [mix(.2, -.05, t), .1, -1], elbow: mix(12, 124, t), pron: -86, ext: mix(0, -8, t) }, armR: { on: 'thighR', ...flat(-1, [-1.5, 5.3, 1.17], [.8, -.6, 0], [0, .1, 1]), pole: [-1, .1, .1], soft: 14 },
    ...legs(s => ({ foot: [s * 2.5, ANKLE, 3.6], out: 22, pole: [s * .5, 1, .5] })), fit: [['hips', stool.top, .14]] }),
  gear: S => [stool.parts, dumbbell(S.grip.L.o, S.grip.L.g, .58)] })

// 靠在 55 度斜凳上，手臂直直垂在身体后面，二头被拉长；弯的时候大臂不往前跑
const inc = inclineBench({ angle: 55, tilt: 6, y: 4.3 })
move('incline-db-curl', { on: 'biceps / forearm', cam: [62, 10], ref: 'Incline_Dumbbell_Curl',
  pose: t => ({ root: [0, 5.6, .2], hips: [-35], chest: [-33], head: [-25], ...arms(s => ({ aim: [s * .2, -1, mix(-.02, .16, t)], fold: [s * mix(.34, .04, t ** 2), 0, 1], elbow: mix(8, 124, t), pron: -85, ext: mix(0, -6, t) })), ...sit(4.3, 1.6, 10), fit: [['hips', inc.seat, .12], ['torso', inc.back, .1]] }),
  gear: S => [inc.parts, dumbbells(S, .58)] })

// 绳子两头竖着握，掌心相对，拇指朝上
const low = tower({ z: 7.4, h: 1.5, top: 19 })
move('rope-hammer-curl', { on: 'biceps / forearm', cam: [62, 8], ref: 'Cable_Hammer_Curls_-_Rope_Attachment',
  pose: t => ({ hips: [-1], chest: [mix(-1, -4, t)], ...arms(() => ({ elev: mix(8, 13, t), plane: 84, rot: mix(-4, -16, t), elbow: mix(12, 120, t), pron: mix(0, -6, t), dev: mix(0, 4, t) })), ...stand(1.25), balance: { z: .35 } }),
  gear: S => { const m = middle(S).o, d = norm(sub(low.pulley, m)), knot = add(m, mul(d, 1.7)); return [low.parts, low.pull(knot, 4.2), rope(S, knot, 1)] } })

// 掌心朝下握，练到大臂外侧和前臂；手腕和小臂一条线
move('reverse-curl', { on: 'forearm / biceps', cam: [38, 8], ref: 'Reverse_Barbell_Curl',
  pose: t => { const arm = mix(8, 14, t); return { hips: [0], chest: [mix(1, -1.5, t)], ...arms(s => ({ ...grip(s, 1.9, arm, mix(16, 112, t), -.3, 3.48 + .08 * (1 - t) ** 3), bar: [-s, 0, 0], pole: [s * mix(.22, .04, t), -1, -.35], ext: mix(4, 10, t) })), ...stand(1.35), balance: { z: .4, loads: S => [[middle(S).o, 4]] } } },
  gear: S => shortBar(middle(S).o, .95) })

// 前臂搁在大腿上，手腕伸出膝盖外；整个动作只有手腕在动
const wristCurl = (id, name) => ({ cam: [48, 12], ref: name, tempo: [1, .8, 1.5, .4], still: true,
  pose: (t, up) => ({ root: [0, 5.75, -.4], hips: [28], chest: [up ? 36 : 34], head: [30], ...arms(s => ({ prop: [s * 1.62, up ? 6.72 : 6.8, up ? 1.55 : 1.78], fore: [-s * .02, up ? -.44 : -.17, 1], bar: up ? [s, 0, 0] : [-s, 0, 0], ext: up ? mix(52, -48, t) : mix(-46, 46, t), pole: [s * .4, -1, -.2] })), ...legs(s => ({ foot: [s * 1.6, ANKLE, 3.4], out: 6, pole: [s * .1, 1, .3] })) }) })
for (const [id, ref, up] of [['wrist-curl', 'Seated_Palm-Up_Barbell_Wrist_Curl', true], ['reverse-wrist-curl', 'Seated_Palms-Down_Barbell_Wrist_Curl', false]]) { const w = wristCurl(id, ref); move(id, { on: 'forearm', ...w, pose: t => { const p = w.pose(t, up); return { ...p, fit: [['hips', stool.top, .14], ['prop', Z]] } }, gear: S => [stool.parts, shortBar(middle(S).o, .9)] }) }

// 背对滑轮站成弓步，大臂贴着耳朵不动，把绳子从脑后往前上方伸直
const rear = tower({ z: -7.6, h: 15.8, top: 19, face: 180 })
move('cable-overhead-extension', { on: 'triceps / frontDelt~ sideDelt~ abs~', cam: [70, 8], ref: 'Cable_Rope_Overhead_Triceps_Extension',
  pose: t => ({ root: [0, 8.45, 0], hips: [30], chest: [33], head: [22], ...arms(s => ({ on: 'chest', aim: [s * .1, 1, mix(.18, .26, t)], fold: [-s * .3 * (1 - t), .05, -1], elbow: mix(112, 8, t), pron: mix(0, 16, t), ext: 2 })), legL: { foot: [1.0, ANKLE, 2.5], out: 4 }, legR: { foot: [-1.0, ANKLE + .02, -3.8], heel: 28, out: 6, pole: [0, 0, 1] }, balance: { z: 1.9 } }),
  gear: S => { const m = middle(S).o, d = norm(sub(rear.pulley, m)), knot = add(m, mul(d, 1.8)); return [rear.parts, rear.pull(knot, 3.6), rope(S, knot)] } })

// 一侧手和膝盖撑凳，大臂贴着身体和背平行，只把前臂往后伸直
const rb = flatBench({ y: 3.9, z0: -4, z1: 7.2, x: -1.05 }), HAND = [-1.7, 3.9, 5.0]
move('triceps-kickback', { on: 'triceps:L / rearDelt:L~', cam: [70, 12], ref: 'Tricep_Dumbbell_Kickback',
  pose: t => pin({ hips: [76], chest: [76], head: [64], armR: { ...flat(-1, HAND), pole: [-.4, .1, -1], soft: 7 }, armL: { aim: [.24, .05, -1], fold: [.05, -1, 0], elbow: mix(92, 6, t), pron: 0, reach: -6 }, legR: { flex: 82, abd: 1, knee: 95, ankle: 60, toe: -10 }, legL: { foot: [1.95, ANKLE, -1.8], out: 10 } }, 'upArmR', overHand(-1, HAND, [-1.75, 4.95], 8)),
  gear: S => [rb.parts, dumbbell(S.grip.L.o, S.grip.L.g, .5)] })

// 单手下压：另一只手叉腰，身体不歪
const single = tower({ x: 1.35, z: 6.4, h: 17.6, top: 20 })
move('one-arm-pushdown', { on: 'triceps:L / forearm:L', cam: [48, 8], ref: 'Cable_One_Arm_Tricep_Extension',
  pose: t => ({ hips: [6], chest: [9], head: [5], armL: { ...grip(1, 1.95, mix(13, 16, t), mix(110, 5, t), -.32, 3.48 + .08 * t ** 3), bar: [-1, 0, 0], pole: [mix(0, .2, t), -.5, -1], ext: mix(8, 0, t) }, armR: { on: 'hips', ...flat(-1, [-1.72, 9.6, .25], [.26, -.7, .66], [-1, 0, .3], { curl: .25 }), pole: [-1, .2, -.5] }, ...stand(1.2), balance: { z: .5 } }),
  gear: S => { const h = S.grip.L, d = norm(sub(single.pulley, h.o)), to = add(h.o, mul(d, 1.15)); return [single.parts, single.pull(to, 4.55), dHandle(h, to)] } })

// 直杆、掌心朝下，两手比肩窄；手肘贴着腰，只有前臂往下压
const high = tower({ z: 6.4, h: 17.6, top: 20 })
move('straight-bar-pushdown', { on: 'triceps / forearm abs~', cam: [56, 8], ref: 'Triceps_Pushdown',
  pose: t => ({ hips: [7], chest: [10], head: [6], ...arms(s => ({ ...grip(s, 1.35, mix(17, 19, t), mix(110, 8, t), -.32, 3.48 + .07 * t ** 3), bar: [-s, 0, 0], pole: [s * mix(.15, .3, t), -.5, -1], ext: mix(8, 0, t), soft: 6 })), ...stand(1.2), balance: { z: .55 } }),
  gear: S => { const m = middle(S).o, d = norm(sub(high.pulley, m)); return [high.parts, high.pull(add(m, mul(d, .45)), 5.05), cyl([-2.2, m[1], m[2]], [2.2, m[1], m[2]], .15, 3), cyl(m, add(m, mul(d, .45)), .1, 2)] } })

// 坐着把身体两侧的把手往下压到手臂伸直，像坐着做双杠；摆臂绕身后的转轴转，把手跟着转
const td = inclineBench({ angle: 82, stand: false, long: 7, y: 4.6 }), HUB = [6.37, -4.0], REACH = 4.7, swing = t => mix(1, -31, t)
move('triceps-machine', { on: 'triceps / chest frontDelt', cam: [82, 9], ref: 'Dip_Machine',
  pose: t => { const a = swing(t); return { root: [0, 5.7, .2], hips: [-4], chest: [-12], head: [-1], ...arms(s => ({ hand: [s * 2.62, HUB[0] + REACH * sin(a), HUB[1] + REACH * cos(a)], bar: [0, sin(a + 41), cos(a + 41)], pole: [s * -.3, .1, -1], ext: 4, soft: 7, shrug: mix(2, -5, t) })), ...sit(4.6, 1.8), fit: [['hips', td.seat, .12], ['chest', td.back, .1]] } },
  gear: (S, t) => [td.parts, tube([[0, 3.8, .1], [0, .2, .1]], .24), tube([[0, .2, 2.6], [0, .2, -5.4]], .22), tube([[-1.9, .2, 2.6], [1.9, .2, 2.6]], .2), stack([0, 0, -5.8], t * 2.4, { h: 12 }), tube([[-2.62, ...HUB], [2.62, ...HUB]], .2), ...both(s => { const { o: h, g } = S.grip[s > 0 ? 'L' : 'R'], P = [s * 2.62, ...HUB]; return [cyl(add(h, mul(g, -.62)), add(h, mul(g, .62)), .16, 6), ...tube([add(h, mul(g, -.55)), P], .19), cyl(add(P, [-.3, 0, 0]), add(P, [.3, 0, 0]), .4, 2, .06), ...tube([P, [s * 2.62, .2, -4.6]], .22)] }), tube([[-2.62, .2, -4.6], [2.62, .2, -4.6]], .22)] })

// 腋下卡在斜垫上沿，大臂整条贴着垫子，手柄绕着手肘那根轴转
const DOWN = [0, -.64, .77], OUT = [0, .77, .64], ELBOW = [0, 8.45, 3.6]
const pad = box(add(ELBOW, add(mul(DOWN, -.35), mul(OUT, -.7))), [2.3, 1.15, .25], 0, X, mul(DOWN, -1), .14), seatP = box([0, 4.7, -.6], [1.4, .3, 1.4], 0, X, Y, .16)
move('curl-machine', { on: 'biceps / forearm', cam: [54, 10], ref: 'Machine_Preacher_Curls',
  pose: t => ({ root: [0, 5.9, -.7], hips: [16], chest: [27], head: [20], ...arms(s => ({ prop: [s * 1.82, ELBOW[1], ELBOW[2]], pole: mul(OUT, -1), elbow: mix(14, 108, t), bar: [s, 0, 0], ext: -4, reach: 7 })), ...sit(3.0, 1.9), fit: [['seat', face(seatP), .12], ['prop', Z]] }),
  gear: (S, t) => { const m = middle(S), ax = ELBOW, foot = add(ELBOW, add(mul(DOWN, -.35), mul(OUT, -.9))); return [seatP, pad, tube([[0, 4.4, -.6], [0, .2, -.6]], .24), tube([foot, [0, .2, foot[2]]], .24), tube([[0, .2, -4.4], [0, .2, 4.2]], .22), tube([[-1.6, .2, 4.2], [1.6, .2, 4.2]], .22), stack([0, 0, -4.4], t * 2.2, { h: 10 }), cyl(add(m.o, [-2.2, 0, 0]), add(m.o, [2.2, 0, 0]), .16, 6),
    ...both(s => [...tube([add(m.o, [s * 2.2, 0, 0]), [s * 2.75, m.o[1], m.o[2]], [s * 2.75, ax[1], ax[2]]], .17), cyl([s * 2.55, ax[1], ax[2]], [s * 2.95, ax[1], ax[2]], .42, 2, .06), ...tube([[s * 2.75, ax[1], ax[2]], [s * 2.75, 6.4, 3.3], [0, 6.4, foot[2]]], .18)])] } })

// 跪在会往上托的垫子上做双杠；垫子连着配重，跟着膝盖升降。先踩两边的踏板再跪上去
const BAR = 10.6
move('assisted-dip-machine', { on: 'chest triceps / frontDelt', effort: 'back', cam: [72, 8, .92], ref: 'Dips_-_Chest_Version', tempo: [2.1, .3, 1.4, .5],
  pose: t => ({ root: [0, mix(BAR + 1.71, BAR - .9, t), 0], hips: [mix(10, 17, t)], chest: [mix(16, 26, t)], head: [mix(9, 17, t)], ...arms(s => ({ hand: [s * 2.4, BAR, 0], bar: [0, 0, 1], pole: [s * .3, .15, -1], soft: 8, shrug: mix(-6, 2, t) })), ...legs(() => ({ flex: mix(12, 28, t), abd: 1, knee: mix(94, 100, t), ankle: 50 })), balance: { z: 0 } }),
  gear: (S, t) => { const k = mix(S.P.shinL, S.P.shinR, .5), top = k[1] - .55, F = 4.2, Z = .07; return [box([0, top - .3, Z - .9], [1.9, .3, 1.5], 0, X, Y, .16), ...tube([[0, top - .75, Z - .4], [0, top - .75, F]], .24), box([0, top - .75, F], [.55, .6, .4], 1), ...both(s => [cyl([s * .75, .2, F], [s * .75, 17.6, F], .2), cyl([s * 2.4, BAR, -1.3], [s * 2.4, BAR, 1.5], .18, 6), ...tube([[s * 2.4, BAR, 1.3], [s * 2.4, BAR, 2.6], [s * .75, BAR, F]], .19), ...tube([[s * 2.7, .2, F + 2.2], [s * 2.7, .2, -2.6]], .22), ...tube([[s * 2.7, .2, .2], [s * 2.7, 2.6, .2]], .2), box([s * 2.7, 2.7, .1], [.5, .1, .8], 6, X, Y, .06)]), tube([[-.75, 17.6, F], [.75, 17.6, F]], .2), tube([[-2.7, .2, F], [2.7, .2, F]], .22), stack([0, 0, F + 1.5], mix(.4, 2.9, t), { h: 12 })] } })
