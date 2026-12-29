// 拉伸：全部是静止姿势，画的是拉到位的样子；分左右的都画左侧
import { move, arms, legs, both, stand, toes, kneel, flat, ANKLE, bodyAt } from '../move.mjs'
import { FLOOR } from '../fit.mjs'
import { hang, twisted, pin, overHand } from '../lib.mjs'
import { add, sub, mul, mix, norm, len, dot, cross, orth, deg, clamp, angle, mv, mt, mm, axis, euler, sin, cos, X, Y, Z } from '../math.mjs'
import { box, cyl, tube, mat, wall, uprights, barbell } from '../gear.mjs'

const HIP = s => bodyAt(s > 0 ? 'thighL' : 'thighR'), T1 = len(sub(bodyAt('shinL'), bodyAt('thighL'))), T2 = len(sub(bodyAt('footL'), bodyAt('shinL')))
/** 盘腿、搭腿：脚踝放在 to，膝盖朝 pole，算出角度写法的腿。脚的朝向自然跟着小腿，不用另外给。root、hips 是骨盆的位置和朝向，坐标都是地面坐标。 */
function legTo(s, root, hips, to, pole, ankle = 10, more = {}) {
  const M = euler(hips), q = mv(mt(M), sub(to, root)), v = sub(q, sub(HIP(s), bodyAt('hips'))), D = Math.min(len(v), 8.25), w = norm(v), b = orth(mv(mt(M), pole), w), x = (T1 * T1 - T2 * T2 + D * D) / (2 * D), kn = add(mul(w, x), mul(b, Math.sqrt(Math.max(0, T1 * T1 - x * x)))), u = norm(kn), f = norm(sub(mul(w, D), kn)), n = norm(cross(w, mul(b, -1)))
  const abd = deg(Math.asin(clamp(u[0] * s, -1, 1))), flex = deg(Math.atan2(u[2], -u[1])), T = mm(axis(X, -flex), axis(Z, s * abd))
  return { flex, abd, rot: s * deg(Math.atan2(-dot(n, mv(T, Z)), dot(n, mv(T, X)))), knee: angle(u, f), ankle, ...more }
}

// 墙在人的左手边。左前臂竖着贴墙，手肘和肩一样高，胸口往右转，把左边的胸拉开
const SIDE = 4.15
move('chest-stretch', { on: 'chest:L / frontDelt:L biceps:L', cam: [-38, 8], hold: true,
  pose: () => ({ root: [0, 8.72, 0], hips: [2, -30], chest: [3, -44], head: [0, -52],
    armL: { prop: [SIDE - .47, 13.3, .1], fore: [-.05, 1, -.04], bar: [0, 0, 1], ext: 0, curl: .06 }, fit: [['prop', X]], armR: { world: true, dir: [.16, -1, .03], elbow: 12, pron: 8, curl: .4 },
    legL: { foot: [1.0, ANKLE, 1.6], out: -14 }, legR: { foot: [-1.0, ANKLE, -1.5], out: 38 } }),
  gear: () => box([SIDE + .1, 9, 0], [.1, 9, 5], 5) })

// 左臂伸直横过胸前，右手从外侧抱住左上臂靠近手肘的地方，往胸口压
move('shoulder-stretch', { on: 'rearDelt:L / midBack:L', cam: [14, 8], hold: true, ref: 'Shoulder_Stretch',
  pose: () => ({ root: [0, 8.76, 0], hips: [0], chest: [-1, -4], head: [0, 6], ...stand(1.7, 10),
    armL: { on: 'chest', aim: [-1, -.06, .55], fold: [-.6, 0, -1], elbow: 8, pron: 60, curl: .3, reach: 10 },
    armR: { on: 'chest', ...flat(-1, [-.1, 13.55, 1.95], [.75, .65, 0], [.35, .1, 1]), pole: [-.7, -1, .2], curl: .3 } }) })

// 左肘举过头顶、手垂到背后，右手从头顶过去扶住左肘往下按
move('triceps-stretch', { on: 'triceps:L / lats:L', cam: [110, 8], hold: true, ref: 'Triceps_Stretch',
  pose: () => ({ root: [0, 8.76, 0], hips: [0], chest: [-3], head: [10], ...stand(1.7, 10),
    armL: { on: 'chest', aim: [-.14, 1, .0], fold: [-.7, 0, -1], elbow: 148, pron: -50, curl: .15 },
    armR: { on: 'chest', ...flat(-1, [1.4, 16.35, -.35], [1, .25, .1], [-.1, .75, -.65]), pole: [-.5, .6, -1], curl: .45 } }) })

// 双手扶着架子上腰高的杠，屁股往后坐，手臂和背连成一条斜线
move('lat-stretch', { on: 'lats / midBack', cam: [112, 10, .92], hold: true, still: true,
  pose: () => ({ root: [0, 8.65, -7.88], hips: [86], chest: [89], head: [90],
    ...arms(s => ({ hand: [s * 1.7, 9.0, 3.24], bar: [-s, 0, 0], pole: [s, -.3, 0], soft: 5, reach: 6 })), ...legs(s => ({ foot: [s * 1.2, ANKLE, -7.43], out: 6, soft: 14 })) }),
  gear: () => [...uprights(2.55, 4.6, 14, 9 - .2), barbell([0, 9, 3.2], X, { half: 7, inner: 5.3, plates: [] })] })

// 屁股坐在脚跟上，膝盖分开，胸口沉向地面，手臂往前伸
move('child-pose', { on: 'lats lowBack / midBack glutes', cam: [66, 14], hold: true, ref: 'Childs_Pose',
  pose: () => ({ root: [0, 2.2, 0], hips: [73], chest: [102], head: [88], arch: -10, ...kneel(73, -62, 15, { rot: 9, ankle: 62 }), fit: [['shins', FLOOR, .05]],
    ...arms(s => ({ ...flat(s, [s * 1.7, 0, 11.05]), pole: [s, .3, 0], soft: 10 })) }),
  gear: () => mat(-5.5, 12.1) })

// 趴着，手在胸旁边把上身撑起来，胯和腿都留在垫子上
move('cobra', { on: 'abs / obliques', cam: [62, 10], hold: true, still: true,
  pose: () => ({ root: [0, 1.0, 0], hips: [72], chest: [19], head: [2], arch: 14, fit: [['hips', FLOOR, .05]],
    ...arms(s => ({ ...flat(s, [s * 2.1, 0, 3.2]), pole: [s * .5, .1, -1], soft: 14, reach: -4 })), ...legs(() => ({ flex: -12, abd: 3, knee: 1, ankle: 74, toe: 30 })) }),
  gear: () => mat(-9.8, 6) })

// 右腿站着，右手扶墙；左手抓住左脚背，把脚跟往屁股拉，两个膝盖并拢
// 墙只有在人背后才会画出来，所以扶墙的动作让人面朝 -z，墙放在 z 负的一边；坐标都按转过去以后写，左手在 -x
const FRONT = -4.6
move('quad-stretch', { on: 'quads:L', cam: [-76, 8], hold: true, still: true,
  pose: () => ({ root: [.35, 8.78, 0], hips: [2, 180], chest: [3, 188], head: [0, 180], legR: { foot: [.5, ANKLE, 0], out: 2, turn: 180 }, legL: { flex: -11, abd: -7, knee: 150, ankle: 58 },
    armR: { ...flat(-1, [1.9, 12.7, FRONT], [0, 1, 0], Z), pole: [.4, -1, 0], soft: 10 }, armL: { on: 'footL', ...flat(1, add(bodyAt('footL'), [.1, -.08, .95]), [-1, 0, -.1], [.3, 1, .65]), curl: .65, thumbUp: 35, pole: [.3, 0, -1], reach: -8, shrug: -8 } }),
  gear: () => wall(FRONT - .1, 4.6, 9) })

// 坐着，左腿伸直，右脚掌贴着左大腿内侧；背挺直，从胯往前倾，两手搭在小腿上
move('hamstring-stretch', { on: 'hams:L / calves:L lowBack', cam: [58, 14, .84], hold: true, ref: 'Seated_Floor_Hamstring_Stretch',
  pose: () => { const root = [0, 1.15, 0], hips = [24]; return { root, hips, chest: [38], head: [34], legL: legTo(1, root, hips, [1.3, .62, 8.7], [0, 1, 0], 6), legR: legTo(-1, root, hips, [-.4, .72, 3.1], [-1, .05, .3], 25),
    ...arms(s => ({ on: 'shinL', ...flat(s, add(mix(bodyAt('shinL'), bodyAt('footL'), .66), [s * .25, 0, s > 0 ? .47 : .31]), [0, -1, 0], [s * .5, 0, 1]), curl: .3, pole: [s, -.2, 0] })) } },
  gear: () => mat(-4, 10, 4.4) })

// 左膝跪地，右脚在前。上身立直，髋往前送，左大腿根前面拉开
move('hip-flexor-stretch', { on: 'quads:L / abs', cam: [64, 9], hold: true,
  pose: () => ({ root: [0, 4.6, 0], hips: [-4], chest: [-3], head: [0], legL: { flex: -28, abd: 1, knee: 62, ankle: 72, toe: 25 }, legR: { foot: [-1, ANKLE, 4.4], out: 4 }, fit: [['shins', FLOOR, .05, 'L']],
    ...arms(s => ({ on: 'thighR', ...flat(s, add(mix(bodyAt('thighR'), bodyAt('shinR'), .8), [s * .4 + .22, 0, .78]), [s > 0 ? -.6 : .15, -1, 0], [s * .45, 0, 1]), curl: .25, pole: [s, -.1, -.3] })) }),
  gear: () => mat(-7.6, 6.4) })

// 两手扶墙，前腿弯、后腿伸直，后脚跟踩实，身体斜着靠向墙
const WALL = -7.0
move('calf-stretch', { on: 'calves:L', cam: [-72, 9], hold: true, still: true, ref: 'Calf_Stretch_Hands_Against_Wall',
  pose: () => ({ root: [0, 7.85, .5], hips: [21, 180], chest: [21, 180], head: [10, 180], legL: { foot: [-1.0, ANKLE, 4.45], out: 0, turn: 180, soft: 2 }, legR: { foot: [1.0, ANKLE, -1.4], out: 2, turn: 180 },
    ...arms(s => ({ ...flat(s, [-s * 1.8, 12.7, WALL], [0, 1, 0], Z), pole: [-s * .5, -1, 0], soft: 10 })) }),
  gear: () => wall(WALL - .1, 4.6, 8.8) })

// 左小腿横在身前、膝盖朝外，右腿往后伸直，两手撑在身前
move('pigeon-stretch', { on: 'glutes:L / quads:R', cam: [66, 14], hold: true, still: true,
  pose: () => { const root = [0, 1.9, 0], hips = [46]; return { root, hips, chest: [36], arch: 4, head: [20], legL: legTo(1, root, hips, [-1.2, .7, 3.0], [1, -.25, .9], 30), legR: legTo(-1, root, hips, [-1.15, .45, -8.3], [0, -1, 0], 72, { toe: 40 }),
    ...arms(s => ({ ...flat(s, [s * 2.2, 0, 6.3]), pole: [s * .5, .1, -1], soft: 10 })) } },
  gear: () => mat(-10, 8.2, 3.6) })

// 仰卧，左脚踝搭在右大腿靠膝盖的地方，左手从两腿中间穿过去，两手抱住右大腿后面往胸口拉
export const FOUR = { y: .38, flex: 118, at: .8, off: .95, x: -.7, pole: [1, -.2, .6], hold: .68, r: .96, chest: -84 }
move('figure-four-stretch', { on: 'glutes:L / hams:R', cam: [24, 14, .84], hold: true,
  pose: () => { const q = FOUR, root = [0, q.y, 0], hips = [-90], M = euler(hips), up = [0, sin(q.flex), cos(q.flex)], toHead = [0, cos(q.flex), -sin(q.flex)], hip = add(root, mv(M, sub(HIP(-1), bodyAt('hips')))); return { root, hips, chest: [q.chest], headOn: FLOOR, legR: { flex: q.flex, abd: 0, knee: 94, ankle: 6 }, legL: legTo(1, root, hips, add(add(add(hip, mul(up, T1 * q.at)), mul(toHead, q.off)), [q.x, 0, 0]), q.pole, 4),
    ...arms(s => ({ on: 'thighR', ...flat(s, add(mix(bodyAt('thighR'), bodyAt('shinR'), q.hold), [s * .3, 0, -q.r]), [-s, -.3, 0], [s * .3, 0, -1]), curl: .45, thumbUp: 0, pole: [s, 0, -.5] })) } },
  gear: () => mat(-7.6, 6, 3.4) })

// 坐直，脚心相对，膝盖往两边打开，两手握住脚
move('butterfly-stretch', { on: 'adductors', cam: [20, 14, .84], hold: true,
  pose: () => { const root = [0, 1.2, 0], hips = [16]; return { root, hips, chest: [24], head: [16], ...legs(s => legTo(s, root, hips, [s * .72, .78, 2.9], [s, .22, 0], 12)),
    ...arms(s => ({ on: s > 0 ? 'footL' : 'footR', ...flat(s, add(bodyAt(s > 0 ? 'footL' : 'footR'), [-s * .2, .05, .8]), [s * .1, -.15, 1], [-s * .8, .7, 0]), curl: .55, pole: [s, .8, -.4] })) } },
  gear: () => mat(-3.6, 6, 4.6) })

// 头往右肩倒，右手绕过头顶搭在左耳上方，轻轻带一把；左肩往下沉
move('neck-stretch', { on: 'traps:L', cam: [8, 8], hold: true, ref: 'Side_Neck_Stretch',
  pose: () => ({ root: [0, 8.76, 0], hips: [0], chest: [-1], head: [2, 0, -34], ...stand(1.7, 10),
    armR: { on: 'head', ...flat(-1, [.52, 15.8, .1], [.3, -1, 0], [1, .35, 0]), curl: .12, pole: [-1, .3, -.2] }, armL: { world: true, dir: [.14, -1, .03], elbow: 8, pron: 8, curl: .4, shrug: -4 } }) })
