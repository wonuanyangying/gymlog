// 相扑硬拉、杠铃和单腿罗马尼亚硬拉、六角杠硬拉、早安式、壶铃摇摆和硬拉、史密斯臀推、单腿臀桥、绳索髋屈伸、绳索后踢腿、跪姿后踢腿、蚌式开合、侧卧抬腿
import { move, arms, legs, both, stand, flat, middle, bodyAt, ANKLE } from '../move.mjs'
import { FLOOR } from '../fit.mjs'
import { pivot, pullAngle, fourPoint, keys } from '../lib.mjs'
import { add, sub, mul, mix, mv, norm, ramp, sin, cos, deg, mm, mt, axis, euler, X, Y, Z } from '../math.mjs'
import { barbell, trapBar, dumbbells, flatBench, smith, tower, rope, ball, cyl, box, tube, cable, mat, turn, shift } from '../gear.mjs'

/** 手臂像绳子一样垂着或荡着：phi 是手臂偏离竖直多少度（往前为正），p 是胸口前倾多少度，x 半个握距。 */
const sway = (s, phi, p, x, l = 5.8) => ({ on: 'chest', hand: [s * x, 13.42 - l * cos(phi + p), .16 + l * sin(phi + p)], soft: 6 })
/** 壶铃：把手放得下两只手。o 把手中间，u 把手方向，down 铃身在哪边。把手到铃底 KB。 */
const KB = 2.95, bell = (o, u, down) => { const d = norm(sub(down, mul(u, u[0] * down[0] + u[1] * down[1] + u[2] * down[2]))), P = (x, y) => add(add(o, mul(u, x)), mul(d, y)); return [ball(P(0, 1.85), 1.1, 2), cyl(P(0, 2.6), P(0, KB), .7, 2), ...tube([P(-.72, 0), P(.72, 0)], .16, 2), ...both(s => tube([P(s * .72, 0), P(s * .92, .4), P(s * .66, 1.15)], .16, 2))] }

/** 从地上拉起来：髋先和肩一起升，后半段躯干再立直。h0 起始握点高，hip0、hip1 髋的高度，R 各时刻肩到握点的竖直距离（按手肘一直只弯 8 度左右算好的，差 1 厘米手肘就会多弯十几度）。返回握点高 h、髋高 hip、前倾 p。 */
const lift = (t, h0, hip0, hip1, R) => { const hip = mix(hip0, hip1, 1 - (1 - t) ** 1.7), p = pullAngle(h0, hip0, R[0][1]) * (1 - t ** 1.45); return { hip, p, h: hip + 4.66 * cos(p + 8.6) - keys(t, R) } }

// 两脚很宽、脚尖外开，膝盖顺着脚尖，手在两腿之间；髋更低、上身更直，杠走竖线
move('sumo-deadlift', { on: 'glutes adductors / hams quads lowBack', still: true, thumb: .16, cam: [40, 10], ref: 'Sumo_Deadlift', tempo: [1.6, .7, 2, .5],
  pose: t => { const { h, hip, p } = lift(t, 2.25, 5.35, 8.5, [[0, 5.94], [.12, 5.955], [.25, 5.955], [.4, 5.93], [.55, 5.916], [.7, 5.912], [.8, 5.886], [.87, 5.852], [.93, 5.817], [.97, 5.795], [1, 5.781]]); return { root: [0, hip, -.9 * (1 - t)], hips: [p], chest: [p - 2], head: [p * .5],
    ...arms(s => ({ hand: [s * 1.6, h, 1.18], bar: [-s, 0, 0], pole: [s * .9, 0, -1], soft: 4 })), ...stand(3.2, 40), balance: { z: keys(t, [[0, .74], [.22, .48], [.45, .3], [.7, .42], [1, .26]]), loads: S => [[middle(S).o, 50]] } } },
  gear: S => barbell(middle(S).o) })

// 杠从大腿前面贴着腿往下，髋往后送，膝盖只留一点弯；放到膝盖下面一点
move('barbell-rdl', { on: 'hams glutes / lowBack forearm', still: true, effort: 'back', cam: [66, 9], ref: 'Romanian_Deadlift',
  pose: t => { const hip = keys(t, [[0, 8.76], [.25, 8.85], [.5, 8.88], [1, 8.86]]), p = mix(0, 68, t), h = hip + 4.66 * cos(p + 8.6) - keys(t, [[0, 5.744], [.12, 5.828], [.2, 5.871], [.25, 5.899], [.4, 5.919], [.55, 5.89], [.7, 5.843], [.8, 5.805], [.87, 5.78], [.93, 5.761], [.97, 5.75], [1, 5.743]]); return { root: [0, hip, -1.2 * t], hips: [p], chest: [p - 2], head: [p * .72],
    ...arms(s => ({ hand: [s * 2.35, h, mix(1.26, .86, t)], bar: [-s, 0, 0], pole: [s * .9, 0, -1], soft: 4 })), ...stand(1.15, 7), balance: { z: keys(t, [[0, .26], [.5, .57], [1, .68]]), loads: S => [[middle(S).o, 40]] } } },
  gear: S => barbell(middle(S).o) })

// 站在六角框中间，把手在身体两侧，掌心相对；比杠铃硬拉蹲得低一点、上身直一点
move('trap-bar-deadlift', { on: 'glutes quads / hams lowBack traps forearm', still: true, thumb: .16, cam: [52, 13], ref: 'Trap_Bar_Deadlift', tempo: [1.5, .7, 1.9, .5],
  pose: t => { const { h, hip, p } = lift(t, 2.25, 5.4, 8.8, [[0, 5.732], [.12, 5.735], [.25, 5.745], [.4, 5.765], [.55, 5.789], [.7, 5.823], [.82, 5.852], [.92, 5.874], [1, 5.89]]); return { root: [0, hip, -1.2 * (1 - t)], hips: [p], chest: [p - 2], head: [p * .55],
    ...arms(s => ({ hand: [s * 2.75, h, .55], bar: [0, 0, 1], pole: [s * .5, 0, -1], soft: 4 })), ...stand(1.15, 8), balance: { z: .5, loads: S => [[middle(S).o, 50]] } } },
  gear: S => trapBar(middle(S).o) })

// 左腿站着微弯，右腿和躯干连成一条线，像跷跷板一样一起倒下去；哑铃竖直垂着
move('single-leg-rdl', { on: 'hams:L glutes:L / lowBack calves:L~', snap: 16, keys: 96, effort: 'back', cam: [70, 9], ref: 'Kettlebell_One-Legged_Deadlift', tempo: [2, .4, 1.6, .6],
  pose: (t, k) => ({ root: [-.2, keys(t, [[0, 8.78], [.05, 8.86], [.1, 8.87], [.17, 8.885], [.29, 8.927], [.43, 8.977], [.57, 9.015], [.71, 9.044], [.85, 9.069], [1, 9.091]]), 0], hips: [mix(2, 76, t), 0, 0], chest: [mix(2, 74, t)], head: [mix(2, 56, t)],
    ...arms(s => ({ world: true, dir: [mix(.17, .03, t), -1, mix(.05, -.28, t)], elbow: 7, pron: mix(10, 40, t), reach: mix(0, 4, t) })),
    legL: { foot: [.35, ANKLE, 0], out: 4 }, legR: { flex: mix(3, 0, t), abd: 1, knee: keys(t, [[0, 28], [.08, 42], [.32, 16], [1, 6]]), ankle: mix(-14, 6, t) }, balance: { z: .5, x: .3, loads: S => [[S.grip.L.o, 8], [S.grip.R.o, 8]] } }),
  gear: S => dumbbells(S) })

// 杠压在上背，髋往后推，背一直是平的，膝盖微弯
move('good-morning', { on: 'hams glutes / lowBack', effort: 'back', cam: [58, 9], ref: 'Good_Morning', tempo: [2, .3, 1.5, .6],
  pose: t => ({ root: [0, mix(8.8, 8.7, t), 0], hips: [mix(3, 68, t)], chest: [mix(6, 66, t)], head: [mix(3, 50, t)],
    ...arms(s => ({ on: 'chest', hand: [s * 3.45, 13.6, -.95], bar: [-s, 0, 0], pole: [s * 1.5, -1, -.6], fingers: [0, 1, -.7], soft: 20 })), ...stand(1.5, 10), balance: { z: .5, loads: S => [[middle(S).o, 25]] } }),
  gear: S => barbell(middle(S).o, X, { plates: [[1.6, .35]] }) })

// 壶铃先荡到两腿后面，胯猛地往前一顶，手臂像绳子一样被带到齐胸高
const SW = { p: [[0, 60], [.22, 52], [.45, 28], [.65, 6], [.82, -3], [1, -3]], phi: [[0, -34], [.22, -23], [.45, -4], [.65, 26], [.82, 54], [1, 80]], hip: [[0, 8.34], [.22, 8.39], [.45, 8.57], [.65, 8.7], [.82, 8.74], [1, 8.74]] }
move('kettlebell-swing', { on: 'glutes hams / lowBack abs~', still: true, cam: [80, 9], ref: 'One-Arm_Kettlebell_Swings', tempo: [.85, .06, .95, .06],
  pose: t => { const p = keys(t, SW.p), phi = keys(t, SW.phi); return { root: [0, keys(t, SW.hip), 0], hips: [p], chest: [p - 1], head: [p * .55], ...arms(s => ({ ...sway(s, phi, p - 1, .42, keys(t, [[0, 5.809], [.12, 5.811], [.25, 5.814], [.4, 5.807], [.55, 5.809], [.7, 5.83], [.82, 5.86], [.92, 5.901], [1, 5.921]])), bar: [-s, 0, 0], pole: [s, -.2, -.5] })), ...legs(s => ({ foot: [s * 2.6, ANKLE, 0], out: 24, pole: [s * .6, 0, 1] })), balance: { z: .45, loads: S => [[middle(S).o, 8]] } } },
  gear: S => { const m = middle(S), sh = mul(add(S.P.upArmL, S.P.upArmR), .5); return bell(m.o, m.g, sub(m.o, sh)) } })

// 壶铃放在两脚中间的地上，髋往后坐下去抓把手，站起来时壶铃走竖线
move('kettlebell-deadlift', { on: 'glutes hams / quads lowBack', still: true, thumb: .16, cam: [50, 10], tempo: [1.5, .7, 1.9, .5],
  pose: t => { const { h, hip, p } = lift(t, KB, 6.05, 8.72, [[0, 5.696], [.12, 5.731], [.25, 5.776], [.4, 5.825], [.55, 5.856], [.7, 5.848], [.8, 5.804], [.87, 5.749], [.93, 5.682], [.97, 5.624], [1, 5.573]]); return { root: [0, hip, -1.2 * (1 - t)], hips: [p], chest: [p - 2 + 4 * t], head: [p * .6],
    ...arms(s => ({ hand: [s * .42, h, mix(.8, 2.08, t ** 2)], bar: [-s, 0, 0], pole: [s, 0, -.6], soft: 4, reach: 5 * t })), ...stand(1.95, 20), balance: { z: .5, loads: S => [[middle(S).o, 16]] } } },
  gear: (S, t) => bell(middle(S).o, X, [0, -1, 0]) })

// 杠压在胯上走竖直轨道，上背抵着凳边；到顶时肩、胯、膝一条水平线，小腿竖直
const cross = flatBench({ y: 4.2, z0: -4.6, z1: 4.6 }), across = shift(turn(cross.parts, 90), [0, 0, -5.4]), EDGE = [0, 4.2, -4.3], RAIL = -.05
/** 上背贴着凳边、杠正好在轨道上时髋在哪。w 是凳边抵着的背部高度，跟着解出来，只差两三厘米。 */
const thrust = (p, lean, bar) => { const off = mv(euler([p]), sub(bar, bodyAt('hips')))[2], z = w => pivot(EDGE, [0, w, -1.32], lean)[2] + off - RAIL, a = z(12), b = z(13); return pivot(EDGE, [0, 12 - a / (b - a), -1.32], lean) }
move('smith-hip-thrust', { on: 'glutes / hams abs~', cam: [52, 11], ref: 'Barbell_Hip_Thrust', tempo: [1.2, 1.1, 1.9, .4],
  pose: t => { const p = mix(-50, -89, t), c = mix(-53, -87, t), at = [mix(9.55, 8.85, t), mix(2.3, 1.46, t)]; return { root: thrust(p, mix(p, c, .5), [0, ...at]), hips: [p], chest: [c], head: [mix(-26, -52, t)],
    ...arms(s => ({ on: 'hips', hand: [s * 3.3, ...at], bar: [-s, 0, 0], pole: [s, -.2, -.5], soft: 16 })), ...legs(s => ({ foot: [s * 1.55, ANKLE, 3.75], out: 12, pole: [s * .1, 1, .1] })) } },
  gear: S => { const m = middle(S).o; return [across, smith(RAIL, m[1], { top: 13.5, plates: [[1.3, .45]] }), cyl(add(m, [-1.9, 0, 0]), add(m, [1.9, 0, 0]), .38, 6, .2)] } })

// 左脚踩地把屁股顶起来，右腿一直伸直、大腿和左大腿平行
move('single-leg-glute-bridge', { on: 'glutes:L / hams:L abs~', cam: [66, 12, .92], ref: 'Single_Leg_Glute_Bridge', tempo: [1.2, 1.1, 1.9, .4],
  pose: t => { const p = mix(-90, -121, t), c = mix(-90, -114, t), r = pivot([0, .06, -5.2], [0, 13, -1.25], mix(p, c, .6)); return { root: r, hips: [p], chest: [c], headOn: FLOOR, fit: [['chest', FLOOR, .1]],
    ...arms(s => flat(s, [s * 2.6, 0, -.08], [s * .08, 0, 1], Y, { pole: [s, .15, -.2], soft: 8, shrug: mix(3, -8, t) })), legL: { foot: [.95, ANKLE, 2.6], out: 4, pole: [.08, 1, .2] }, legR: { flex: mix(50, 8, t), abd: 0, knee: 6, ankle: 6 } } },
  gear: () => mat(-10.2, 6.4) })

// 背对低位滑轮，绳子从胯下穿过；髋往后送让手伸到两腿后面，再站直把胯往前顶
const low = tower({ z: -9.2, h: 1.3, face: 180, top: 19 })
move('cable-pull-through', { on: 'glutes hams / lowBack', cam: [62, 10], ref: 'Pull_Through', tempo: [1.4, .7, 1.9, .4],
  pose: t => { const p = mix(62, -2, t), phi = keys(t, [[0, -22], [.25, -12], [.5, 3], [.75, 17], [1, 25]]); return { root: [0, mix(8.45, 8.72, t), 0], hips: [p], chest: [p - 1], head: [p * .6], ...arms(s => ({ ...sway(s, phi, p - 1, .42), bar: [0, .35, 1], pole: [s, -.3, -.4] })), ...stand(2.55, 22), balance: { z: .5 } } },
  gear: S => { const m = middle(S).o, to = add(m, mul(norm(sub(low.pulley, m)), 1.5)); return [low.parts, low.pull(to, 5), rope(S, to)] } })

// 扶着架子上的横把，上身微微前倾，左脚踝绑着绳索往后伸
const front = tower({ x: .5, z: 7.3, h: 1.1, top: 19 }), RAILH = 10.4, RAILZ = 6.4
move('cable-kickback', { on: 'glutes:L / hams:L lowBack', cam: [112, 10], ref: 'One-Legged_Cable_Kickback', tempo: [1.2, .9, 1.9, .4],
  pose: (t, k) => { const p = mix(28, 32, t); return { root: [-.4, 8.86, 0], hips: [p], chest: [p], head: [p * .6], ...arms(s => ({ hand: [s * 1.9 - .3, RAILH, RAILZ], bar: [-s, 0, 0], pole: [s * .8, -1, -.3], soft: 12 })), legR: { foot: [-.85, ANKLE, 0], out: 5 }, legL: { flex: mix(58, 2, t), abd: 2, knee: keys(t, [[0, 52], [.3, 49], [.6, 37], [1, 8]]), ankle: -14 }, balance: { z: .5 } } },
  gear: S => { const a = S.P.footL, d = norm(sub(S.P.shinL, a)), c = add(a, mul(d, .45)), ring = add(c, mul(norm(sub(front.pulley, c)), .75)); return [front.parts, front.pull(ring, 4), cyl(add(c, mul(d, -.25)), add(c, mul(d, .25)), .56, 0, .06), ball(ring, .13, 3), cyl([-2.9, RAILH, RAILZ], [2.4, RAILH, RAILZ], .16, 6), ...both(s => tube([[.5 + s * .85, RAILH, RAILZ], [.5 + s * .85, RAILH, 7.3]], .13))] } })

// 四点跪撑，左膝一直弯着直角，脚底朝天花板蹬，大腿抬到和身体一条线
move('donkey-kick', { on: 'glutes:L / hams:L abs~', cam: [66, 12], ref: 'Glute_Kickback', tempo: [1.3, .8, 1.6, .4], still: true,
  pose: t => { const P = fourPoint({ hips: 91, chest: 88, arms: arms(s => flat(s, [s * 1.75, 0, 1])) }); return { ...P, head: [74], legL: { ...P.legL, flex: mix(P.legL.flex, -4, t), knee: mix(P.legL.knee, 88, t), ankle: mix(P.legL.ankle, 4, ramp(t, 0, .7)), toe: mix(P.legL.toe, 0, t) } } },
  gear: () => mat(-10.6, 4) })

// 侧躺（头朝 -x，胸口朝镜头），右侧在下：头枕在右手臂上，左手撑在胸前
const SIDE = (r = 0) => ({ root: [0, 1.6, 0], hips: [0, r, -90], chest: [0, r, -81], head: [0, 0, -111], armR: { aim: [-1, .23, .02], fold: [0, -1, .5], elbow: 15, pron: 0, curl: .2 }, armL: { ...flat(1, [-3.3, 0, 2.95], [-1, 0, .35]), pole: [.5, 1, .6], soft: 20 }, fit: [['hips', FLOOR, .02]] })
// HU 是合拢时上面那条腿的外旋、屈髋、外展。两只脚脚跟贴着不动，左腿绕着“髋到脚踝”这条线转开 a 度，换算成屈髋、外展、外旋
const HU = [4, 50, -11.5], open = a => { const T = mm(axis(X, -HU[1]), axis(Z, HU[2])), u0 = mv(T, [0, -1, 0]), n0 = mv(mm(T, axis(Y, HU[0])), X), R = axis(add(u0, mv(axis(n0, 90), u0)), -a), u = mv(R, u0), n = mv(R, n0), flex = deg(Math.atan2(u[2], -u[1])), abd = deg(Math.asin(u[0])), q = mv(mt(mm(axis(X, -flex), axis(Z, abd))), n); return { flex, abd, rot: deg(Math.atan2(-q[2], q[0])), knee: 90, ankle: 10 } }
move('clamshell', { on: 'glutes:L', cam: [16, 22], tempo: [1.4, .8, 1.8, .4], still: true,
  pose: t => ({ ...SIDE(), legR: { flex: 50, abd: 0, knee: 90, ankle: 10 }, legL: open(56 * t) }),
  gear: () => mat(-3.2, 3.8, 11) })
move('side-lying-leg-raise', { on: 'glutes:L / obliques~', cam: [16, 14], tempo: [1.4, .8, 1.9, .4], still: true,
  pose: t => ({ ...SIDE(), legR: { flex: 25, abd: 0, knee: 45, ankle: 10 }, legL: { flex: -2, abd: mix(-7, 38, t), rot: 0, knee: 4, ankle: 0 } }),
  gear: () => mat(-3.2, 3.8, 11) })
