// 硬拉、臀推、臀桥、髋铰链、坐姿腿弯举、死虫、仰卧举腿
import { move, arms, legs, both, stand, flat, roller, middle, bodyAt, ANKLE } from '../move.mjs'
import { FLOOR } from '../fit.mjs'
import { pivot, pullAngle, keys } from '../lib.mjs'
import { add, sub, mul, mix, mv, euler, norm, ramp, cos, clamp, deg, X, Y, Z } from '../math.mjs'
import { barbell, flatBench, inclineBench, box, cyl, tube, mat, wall, turn, shift, stack } from '../gear.mjs'

// 起始：杠在脚掌中间上方，肩膀略超过杠；离地时肩和髋一起升高，杠过膝盖再把胯往前送
const BAR = 1.14
move('deadlift', { on: 'glutes hams / lowBack traps quads forearm', still: true, thumb: .16, cam: [62, 9], ref: 'Barbell_Deadlift', tempo: [1.6, .7, 2, .5],
  pose: t => { const h = mix(2.25, 7.62, t), hip = keys(t, [[0, 6.35], [.2, 7.3], [.42, 8.22], [.7, 8.66], [1, 8.83]]), p = pullAngle(h, hip, keys(t, [[0, 5.929], [.12, 5.93], [.25, 5.929], [.4, 5.923], [.55, 5.91], [.7, 5.904], [.8, 5.913], [.87, 5.907], [.93, 5.868], [.97, 5.821], [1, 5.781]])); return { root: [0, hip, -1.6 * (1 - t)], hips: [p], chest: [p - 2], head: [p * .62],
    ...arms(s => ({ hand: [s * 2.45, h, BAR], bar: [-s, 0, 0], pole: [s * .9, 0, -1], soft: 4 })), ...stand(1.15, 9), balance: { z: keys(t, [[0, .56], [.2, .5], [.45, .5], [.65, .66], [.85, .52], [1, .26]]), loads: S => [[middle(S).o, 50]] } } },
  gear: S => barbell(middle(S).o) })

// 凳子横放，肩胛骨下沿一直抵着凳边，躯干绕着凳边转；到顶时肩、胯、膝一条水平线，小腿竖直
const cross = flatBench({ y: 4.2, z0: -5.8, z1: 5.8 }), across = shift(turn(cross.parts, 90), [0, 0, -5.4]), EDGE = [0, 4.2, -4.3]
move('hip-thrust', { on: 'glutes / hams abs~', cam: [58, 9], ref: 'Barbell_Hip_Thrust', tempo: [1.2, 1.1, 1.9, .4],
  pose: t => { const p = mix(-49, -89, t), c = mix(-53, -87, t); return { root: pivot(EDGE, [0, 12.35, -1.32], mix(p, c, .5)), hips: [p], chest: [c], head: [mix(-24, -52, t)],
    ...arms(s => ({ on: 'hips', hand: [s * 3.3, mix(9.55, 8.85, t), mix(2.3, 1.46, t)], bar: [-s, 0, 0], pole: [s, -.2, -.5], soft: 16 })), ...legs(s => ({ foot: [s * 1.55, ANKLE, 3.1], out: 12, pole: [s * .1, 1, .1] })) } },
  gear: S => { const m = middle(S).o; return [across, barbell(m, X, { plates: [[1.45, .5]] }), cyl(add(m, [-1.9, 0, 0]), add(m, [1.9, 0, 0]), .38, 6, .2)] } })

// 肩膀和上背一直贴地，屁股抬到肩、胯、膝一条斜线
move('glute-bridge', { on: 'glutes / hams abs~', cam: [66, 12], ref: 'Butt_Lift_Bridge', tempo: [1.2, 1.1, 1.9, .4],
  pose: t => { const p = mix(-90, -121, t), c = mix(-90, -114, t), r = pivot([0, .06, -5.2], [0, 13, -1.25], mix(p, c, .6)); return { root: r, hips: [p], chest: [c], headOn: FLOOR, fit: [['chest', FLOOR, .1]],
    ...arms(s => flat(s, [s * 2.6, 0, -.08], [s * .08, 0, 1], Y, { pole: [s, .15, -.2], soft: 8, shrug: mix(3, -8, t) })), ...legs(s => ({ foot: [s * 1.15, ANKLE, 2.75], out: 6, pole: [s * .1, 1, .2] })) } },
  gear: () => mat(-10.2, 5.6) })

// 屁股往后推去碰墙：髋往后走，膝盖只微微弯，背是一条直线
const WALL = -2.82
move('hip-hinge', { on: 'hams glutes / lowBack', effort: 'back', cam: [70, 9], tempo: [1.9, .4, 1.4, .5],
  pose: t => { const p = mix(0, 58, t); return { root: [0, mix(8.76, 8.85, t), 0], hips: [p], chest: [mix(1, 55, t)], head: [mix(0, 46, t)],
    ...arms(s => ({ on: 'hips', ...flat(s, [s * 1.74, 9.95, .2], [-s * .28, -.68, .68], [s, 0, .3], { curl: .3 }), pole: [s, .2, -.55] })), ...stand(1.15, 6), balance: { z: .42 } } },
  gear: () => wall(WALL, 4.2, 9) })

// 坐姿腿弯举：大腿上面有压垫，滚筒在脚踝后面，往座椅下面勾
const cs = inclineBench({ angle: 74, stand: false, long: 7, y: 6.6, seat: 3.7 })
move('leg-curl', { on: 'hams / calves', cam: [58, 9], ref: 'Seated_Leg_Curl', tempo: [1.3, .9, 2.1, .4],
  pose: t => ({ root: [0, 7.7, .1], hips: [-16], chest: [-13], head: [-4], ...arms(s => ({ hand: [s * 1.95, 6.55, 1.0], bar: [0, .15, 1], pole: [s * .5, 0, -1], soft: 14 })), ...legs(s => ({ flex: 78, abd: 2, knee: mix(9, 112, t), ankle: mix(4, -4, t) })), fit: [['seat', cs.seat, .12], ['torso', cs.back, .1]] }),
  gear: (S, t) => { const r = roller(S, { front: -1, k: .97, skin: .36 }), p = roller(S, { bone: 'thigh', k: .8, skin: .6, r: .44 }), k = mix(S.P.shinL, S.P.shinR, .5); return [cs.parts, r.part, p.part, stack([0, 0, -6.6], t * 2.2, { h: 11 }), tube([[0, .2, -4.6], [0, .2, -6.6]], .2),
    ...both(s => [...tube([[s * 2.35, k[1], k[2]], add(r.c, [s * 2.2, 0, 0])], .17), ...tube([[s * 2.35, k[1], k[2]], [s * 1.95, 5.6, 1.6], [s * 1.95, 5.6, -2]], .17), ...tube([add(p.c, [s * 2.0, 0, 0]), add(p.c, [s * 2.35, 0, 0]), [s * 2.35, k[1], k[2]]], .14), cyl([s * 1.95, 6.46, .4], [s * 1.95, 6.64, 1.6], .16, 6), ...tube([[s * 1.95, 6.5, .6], [s * 1.95, 5.6, .6]], .12), ...tube([[s * 1.95, 5.6, -2], [s * 1.95, .2, -2.4]], .2), ...tube([[s * 1.95, .2, -4.8], [s * 1.95, .2, 3.4]], .2), ...tube([[s * 1.95, 5.6, .5], [s * 1.95, .2, .6]], .18)]), ...tube([[-1.95, .2, -4.6], [1.95, .2, -4.6]], .2), ...tube([[-1.95, 5.6, -.6], [1.95, 5.6, -.6]], .18)] } })

// 仰卧，手指天花板、小腿水平；对侧的手和腿一起放到离地一拳高，另一侧不动
const up = { plane: 90, elev: 92, elbow: 8, pron: 4, curl: .15 }, table = { flex: 91, knee: 90, ankle: 8 }
move('dead-bug', { on: 'abs / obliques quads~', cam: [60, 14, .92], ref: 'Dead_Bug', tempo: [1.8, .5, 1.5, .5],
  pose: t => ({ root: [0, 1.2, 0], hips: [-90], chest: [-89], headOn: FLOOR, armL: up, armR: { ...up, elev: mix(92, 171, t), plane: mix(90, 80, t), elbow: mix(8, 10, t) }, legR: table, legL: { flex: mix(91, 9, t), knee: mix(90, 6, t), ankle: mix(8, 22, t), abd: 1 }, fit: [['torso', FLOOR, .07]] }),
  gear: () => mat(-9.5, 9) })

// 两腿并拢一起抬到快垂直，放到离地一拳高，腰一直贴着垫子
move('lying-leg-raise', { on: 'abs / quads~', cam: [62, 13, .92], ref: 'Flat_Bench_Lying_Leg_Raise', tempo: [1.3, .3, 2.6, .4],
  pose: t => ({ root: [0, 1.2, 0], hips: [mix(-89, -92, t)], chest: [-89], headOn: FLOOR, ...arms(s => flat(s, [s * 2.35, 0, 1.15], [s * .06, 0, 1], Y, { pole: [s, .15, -.2], soft: 7 })), ...legs(s => ({ flex: mix(8, 84, t), knee: mix(4, 7, t), ankle: mix(26, 16, t), abd: -4.2 })), fit: [['torso', FLOOR, .07]] }),
  gear: () => mat(-9, 9.2) })
