// 徒手和哑铃的蹲、弓步、登台阶、提踵
import { move, arms, legs, both, stand, sit, toes, ankle, flat, middle, ANKLE } from '../move.mjs'
import { hang, keys } from '../lib.mjs'
import { add, sub, mul, mix, mv, bump, hop, ramp, X, Y, Z } from '../math.mjs'
import { flatBench, dumbbell, dumbbells, box, cyl, tube, step, turn, shift, face } from '../gear.mjs'

// 蹲下时手臂抬平，帮身体保持平衡；大腿到水平，膝盖顺着脚尖
move('air-squat', { on: 'quads glutes / adductors abs~', effort: 'back', cam: [44, 9], ref: 'Bodyweight_Squat',
  pose: (t, k) => ({ root: [0, mix(8.74, 4.5, t), 0], hips: [mix(1, 34, t)], chest: [mix(1, 29, t)], head: [mix(0, 9, t)],
    ...arms(s => ({ world: true, plane: mix(60, 86, t), elev: mix(8, 88, k.lag(.05)), elbow: mix(10, 8, t), pron: mix(18, 62, t), curl: .25, ext: mix(0, 6, t) })), ...stand(1.95, 20), balance: { z: .5 } }) })

// 双手托着哑铃上面那片，贴在胸口；上身比杠铃深蹲更直，手肘落在膝盖内侧
move('goblet-squat', { on: 'quads glutes / abs~ midBack~ biceps~', effort: 'back', cam: [38, 9], ref: 'Goblet_Squat',
  pose: t => ({ root: [0, mix(8.72, 4.4, t), 0], hips: [mix(1, 29, t)], chest: [mix(-1, 20, t)], head: [mix(0, 6, t)],
    ...arms(s => ({ on: 'chest', hand: [0, 12.95, 2.12], r: .64, bar: [s * .5, 1, 0], pole: [s * .1, -1, 0], soft: 30 })), ...stand(2.05, 22), balance: { z: .5, loads: S => [[S.grip.L.o, 14]] } }),
  gear: S => { const u = mv(S.R.chest, Y); return dumbbell(sub(S.grip.L.o, mul(u, .74)), u, .66) } })

// 前后脚都不动，身体竖直上下；到底前后膝盖都接近直角
const FRONT = 2.9, REAR = -4.55
move('split-squat', { on: 'quads:L glutes:L / adductors:L calves:L~ abs~', effort: 'back', cam: [62, 8], ref: 'Split_Squats',
  pose: t => ({ root: [0, mix(8.05, 4.86, t), mix(-.7, -.95, t)], hips: [mix(6, 6, t)], chest: [mix(3, 5, t)], ...hang(), legL: { foot: [1.06, ANKLE, FRONT], out: 4 }, legR: toes(-1.06, REAR, mix(50, 70, t), { pole: [-.04, -.25, 1] }) }) })

// 后脚脚背搭在凳上，前脚踩稳；胯往下往后坐，前面大腿到水平
const rest = flatBench({ y: 4.1, z0: -4.6, z1: 4.6 }), behind = shift(turn(rest.parts, 90), [0, 0, -5.5])
move('bulgarian-split-squat', { on: 'quads:L glutes:L / adductors:L', effort: 'back', cam: [60, 9], ref: 'Split_Squat_with_Dumbbells', tempo: [2.1, .25, 1.4, .5],
  pose: t => ({ root: [0, mix(8.72, 5.05, t), mix(1.6, -.4, t)], hips: [mix(8, 23, t)], chest: [mix(6, 19, t)], head: [mix(1, 8, t)], ...hang(), legL: { foot: [1.0, ANKLE, 2.3], out: 5 }, legR: { foot: [-1.05, 4.62, -4.55], footRot: [mix(146, 150, t), 0, 0], pole: [-.05, -1, .35] } }),
  gear: () => behind })

// 往前迈一大步，脚跟先落地，踩稳了再下沉，然后蹬回来。后脚脚尖留在原地
move('lunge', { on: 'quads:L glutes:L / hams:L abs~', keys: 56, effort: 'back', cam: [60, 8], ref: 'Dumbbell_Lunges', tempo: [2.1, .3, 1.7, .5],
  pose: t => { const go = ramp(t, 0, .62), down = ramp(t, .3, 1), tip = 17 * ramp(t, .1, .4) * (1 - ramp(t, .5, .8)), [y, z] = keys(t, [[0, [8.74, 0]], [.3, [8.4, 1.5]], [.6, [7.05, 3.3]], [1, [4.95, 3.9]]]); return { root: [0, y, z], hips: [mix(1, 6, down)], chest: [mix(1, 5, down)], ...hang(),
    legL: { foot: [1.0, ANKLE + 1.0 * hop(go) + .009 * tip, mix(0, 8.05, go)], footRot: [-tip, 4, 0] }, legR: toes(-1.0, 1.42, mix(0, 68, ramp(t, .1, .9)), { pole: [-.04, -.3, 1] }) } } })

// 先把重心移到箱子上的脚，地上那只脚只踮着、不蹬；再由上面那条腿把身体带上去，另一只脚跟着踩上箱子
const crate = box([0, 1.75, 3.5], [2.9, 1.75, 2.4], 6, X, Y, .12), UP = 3.5 + ANKLE
move('step-up', { on: 'quads:L glutes:L / calves:L~', thumb: .31, cam: [58, 9], ref: 'Dumbbell_Step_Ups', tempo: [2.1, .5, 2.4, .5],
  pose: t => { const [y, z, p] = keys(t, [[0, [ANKLE, -.95, 0]], [.1, [.98, -.77, 12]], [.24, [1.29, -.45, 28]], [.4, [2.5, -.7, 36]], [.54, [3.8, -.75, 34]], [.8, [UP + .8, 1.4, 12]], [1, [UP, 2.95, 0]]]); return { root: [keys(t, [[0, .35], [.24, .82], [.6, .85], [.82, .75], [1, 0]]), mix(8.5, 12.31, ramp(t, 0, .95)), keys(t, [[0, .7], [.25, 1.4], [.5, 1.95], [1, 2.75]])], hips: [mix(12, 1, t) + 9 * bump(t)], chest: [mix(10, 1, t) + 6 * bump(t)], head: [mix(4, 0, t)], ...hang(),
    legL: { foot: [1.0, UP, 2.95], out: 8, pole: [0, 0, 1] }, legR: { foot: [-1.0, y, z], footRot: [p, -5, 0], pole: [-.05, 0, 1] } } },
  gear: () => crate })

// 前脚掌踩在台阶边，脚跟从台阶下面升到最高；身体只竖直上下，手轻扶栏杆
const EDGE = box([0, .5, 2.9], [2.6, .5, 1.6], 6, X, Y, .08), RAIL = [11.2, 4.6]
const rise = (h, s) => ({ ...toes(s * 1.05, 1.42, h, { pole: [0, 0, 1] }), foot: [s * 1.05, 1 + ANKLE, 0] })
move('calf-raise', { on: 'calves', cam: [66, 7], ref: 'Standing_Calf_Raises', tempo: [1.2, 1, 2, .5],
  pose: t => { const h = mix(-24, 46, t), a = ankle(rise(h, 1)); return { root: [0, a[1] - ANKLE + 8.83 + Math.sqrt(8.23 ** 2 - (.82 + .54 - a[2]) ** 2) - Math.sqrt(8.23 ** 2 - .64 ** 2), .82], hips: [1], chest: [1], ...arms(s => ({ hand: [s * 1.7, RAIL[0], RAIL[1]], bar: [-s, 0, 0], pole: [s * .5, -1, -.4], soft: 12, curl: .92 })), ...legs(s => rise(h, s)) } },
  gear: () => [EDGE, cyl([-3.2, RAIL[0], RAIL[1]], [3.2, RAIL[0], RAIL[1]], .16, 3), ...both(s => tube([[s * 3, RAIL[0], RAIL[1]], [s * 3, .2, RAIL[1]]], .2)), ...both(s => tube([[s * 3, .2, RAIL[1] - 1.2], [s * 3, .2, RAIL[1] + 1.2]], .2))] })

// 坐着，哑铃横在大腿靠近膝盖的地方，前脚掌踩踏板，膝盖跟着脚跟升降
const stool = flatBench({ y: 4.9, z0: -2.6, z1: 1.5 }), low = box([0, .5, 5.95], [2.6, .5, 1.35], 6, X, Y, .08)
move('seated-calf-raise', { on: 'calves', cam: [58, 9], ref: 'Dumbbell_Seated_One-Leg_Calf_Raise', tempo: [1.2, 1.1, 2, .5],
  pose: t => ({ root: [0, 5.9, -.3], hips: [2], chest: [4], head: [6], ...arms(s => ({ on: s > 0 ? 'thighL' : 'thighR', hand: [s * 1.6, 5.75, 1.5], bar: [-s, 0, 0], pole: [s * .28, 1, -.2], soft: 20 })), ...legs(s => ({ ...toes(s * 1.4, 4.75, mix(-20, 34, t), { pole: [0, 1, .4] }), foot: [s * 1.4, 1 + ANKLE, 3.33] })), fit: [['seat', stool.top, .12]] }),
  gear: S => [stool.parts, low, dumbbells(S, .6)] })
