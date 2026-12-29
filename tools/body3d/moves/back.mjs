// 背：窄握/反握/单臂下拉、反握引体、辅助引体、器械划船、T 杠划船、上斜俯卧划船、单臂绳索划船、反向划船、俯身哑铃划船、划船机
import { move, arms, legs, both, stand, sit, toes, flat, middle, bodyAt, ANKLE } from '../move.mjs'
import { plane, place, FLOOR } from '../fit.mjs'
import { pivot } from '../lib.mjs'
import { add, sub, mul, mix, mv, euler, sin, cos, norm, ramp, clamp, X, Y, Z } from '../math.mjs'
import { inclineBench, dumbbells, dHandle, barbell, cyl, box, tube, tower, stack, pullBar, cable, turn, face, uprights, mat, rod } from '../gear.mjs'

const late = t => clamp((t - .08) / .92) ** 1.25, SINK = [1.6, .45, 2, .5] // 先沉肩，肩膀沉下去了才弯手肘

// ---------- 下拉：同一台高位下拉机，换把手和握法 ----------
const T = tower({ z: 6.6, h: 19.6, top: 20.8, arm: 4.4 }), pad = box([0, 4.0, 0], [1.5, .3, 1.7], 0, X, Y, .16), padTop = plane([0, 4.3, 0], Y, X, 1.5, 1.7)
const station = [pad, ...tube([[0, 3.7, 0], [0, .2, 0]], .24), ...tube([[0, .2, -1.8], [0, .2, 6.6]], .2), cyl([-2.1, 6.2, 3.35], [2.1, 6.2, 3.35], .5, 0, .2), ...tube([[0, 6.2, 3.35], [0, 6.2, 6.6]], .2), cyl([-.85, 6.2, 6.6], [.85, 6.2, 6.6], .19), T.parts]
const seated = { ...sit(3.5, 1.5, 10), fit: [['seat', padTop, .12]] }

// V 形把手：两个短握把朝前后，顶上合到一个挂环；手心相对，手肘贴着身体前侧往下走
move('close-grip-pulldown', { on: 'lats / midBack biceps', cam: [130, 8], tempo: SINK, ref: 'V-Bar_Pulldown',
  pose: (t, k) => ({ root: [0, 5.3, -.4], hips: [mix(-3, -13, t)], chest: [mix(-1, -20, k.lag(-.08))], head: [mix(-12, -12, t)], ...arms(s => ({ hand: [s * .72, 15.95 - .3 * ramp(t, 0, .1) - 6.2 * late(t), mix(1.5, 1.05, t)], bar: [0, mix(.25, .2, t), -1], pole: [s * mix(.5, .62, t), -1, mix(.2, -.3, t)], soft: 8, shrug: mix(3, -4, ramp(t, 0, .1)) })), ...seated }),
  gear: S => { const m = middle(S).o, apex = add(m, [0, 1.5, 0]); return [station, T.pull(add(apex, [0, .2, 0]), 1.8), cyl(add(apex, [0, -.12, 0]), add(apex, [0, .3, 0]), .2, 3), ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], a = add(h.o, mul(h.g, .68)), b = add(h.o, mul(h.g, -.68)); return [cyl(b, a, .17, 6), ...tube([a, apex], .1, 3), ...tube([b, apex], .1, 3)] })] } })

// 短直杆，与肩同宽，手心朝自己；手肘在身体前侧，往下往后贴着肋骨走
move('reverse-grip-pulldown', { on: 'lats biceps / midBack', cam: [130, 8], tempo: SINK, ref: 'Underhand_Cable_Pulldowns',
  pose: (t, k) => ({ root: [0, 5.3, -.4], hips: [mix(-2, -10, t)], chest: [mix(0, -16, k.lag(-.08))], head: [mix(-10, -9, t)], ...arms(s => ({ hand: [s * 1.95, 16.1 - .3 * ramp(t, 0, .1) - 6.3 * late(t), mix(1.4, 1.05, t)], bar: [s, 0, 0], pole: [s * .22, -1, mix(.2, -.3, t)], soft: 8, shrug: mix(3, -4, ramp(t, 0, .1)) })), ...seated }),
  gear: S => { const m = middle(S).o; return [station, T.pull(add(m, [0, .5, 0]), 2.8), cyl(add(m, [0, 0, 0]), add(m, [0, .5, 0]), .12, 3), cyl(add(m, [-3.3, 0, 0]), add(m, [3.3, 0, 0]), .15, 3), ...both(s => cyl(add(m, [s * 3.3, 0, 0]), add(m, [s * 3.42, 0, 0]), .2, 6))] } })

// 一只 D 形拉手，左手拉；右手按在大腿上，身体不跟着歪
move('one-arm-pulldown', { on: 'lats:L / midBack:L biceps:L', cam: [122, 8], tempo: SINK, ref: 'One_Arm_Lat_Pulldown',
  pose: (t, k) => ({ root: [0, 5.3, -.4], hips: [mix(-2, -7, t)], chest: [mix(0, -11, k.lag(-.08)), 0, mix(-3, 1, t)], head: [mix(-6, -6, t)],
    armL: { hand: [mix(1.25, 2.35, t), 16.25 - .35 * ramp(t, 0, .1) - 6.3 * late(t), mix(1.3, 1.15, t)], bar: [mix(.25, 0, t), mix(.15, .62, t), -1], pole: [mix(.35, .2, t), -1, mix(.3, -.3, t)], soft: 8, shrug: mix(5, -4, ramp(t, 0, .1)) },
    armR: { on: 'thighR', ...flat(-1, [-1.05, 6.4, 1], [.5, -1, 0], Z), pole: [-1, .1, -.6], soft: 20, curl: .12 }, ...seated }),
  gear: S => { const h = S.grip.L, to = add(h.o, mul(norm(sub(T.pulley, h.o)), 1.3)); return [station, T.pull(to, 2.1), dHandle(h, to)] } })

// ---------- 引体 ----------
move('chin-up', { on: 'lats biceps / midBack', cam: [135, 6], tempo: SINK, ref: 'Chin-Up',
  pose: (t, k) => ({ root: [0, 9.4 + .3 * ramp(t, 0, .1) + 5.25 * late(t), mix(-.1, -1.25, ramp(t, 0, .8))], hips: [mix(0, -7, t)], chest: [mix(-2, -15, t)], head: [mix(-12, -10, t)],
    ...arms(s => ({ hand: [s * 1.9, 20.6, 0], bar: [s, 0, 0], pole: [s * .22, -1, mix(.6, -.1, t)], soft: 7, shrug: mix(3, -5, ramp(t, 0, .1)) })), ...legs(() => ({ flex: mix(2, 10, t), knee: mix(55, 68, k.lag(.12)), abd: mix(-4.6, -5.3, t), ankle: 30 })) }),
  gear: () => pullBar(20.6) })

// 双膝跪在助力垫上，垫子装在一根摆臂上，跟着人升降；配重在人下去时升起、上来时落下
const PV = [7.2, 7.4]
move('assisted-pull-up', { on: 'lats / midBack biceps', cam: [138, 8], tempo: SINK, ref: 'Band_Assisted_Pull-Up',
  pose: (t, k) => ({ root: [0, 9.6 + .3 * ramp(t, 0, .1) + 4.85 * late(t), mix(-.1, -.75, t)], hips: [mix(1, -5, t)], chest: [mix(-1, -14, t)], head: [mix(-12, -13, t)],
    ...arms(s => ({ hand: [s * 3.2, 20.6, 0], bar: [-s, 0, 0], pole: [s * .9, -1, mix(.25, -.3, t)], soft: 7, shrug: mix(3, -5, ramp(t, 0, .1)) })), ...legs(() => ({ flex: mix(5, 3, t), knee: mix(86, 92, t), abd: 3, ankle: 40 })) }),
  gear: (S, t) => { const k = mix(S.P.shinL, S.P.shinR, .5), c = [0, k[1] - .84, k[2] - .75], j = add(c, [0, -.55, .9]), piv = [0, PV[0], PV[1]];
    return [box(c, [1.95, .3, 1.7], 0, X, Y, .16), box(add(c, [0, -.42, 0]), [1.5, .12, 1.4], 1), ...rod(piv, j, 7.2, .24), cyl(add(piv, [-.9, 0, 0]), add(piv, [.9, 0, 0]), .42, 2),
      stack([0, 0, 9.4], (1 - t) * 2.4, { h: 19 }), ...tube([[-3.2, .2, -2.6], [-3.2, .2, 9.4]], .22), ...tube([[3.2, .2, -2.6], [3.2, .2, 9.4]], .22), ...tube([[-3.2, .2, 9.4], [3.2, .2, 9.4]], .22), ...tube([[-3.2, 21.2, 7.6], [3.2, 21.2, 7.6]], .24), ...tube([[-3.2, 7.2, 7.6], [3.2, 7.2, 7.6]], .2),
      ...both(s => [...tube([[s * 3.2, .2, 7.6], [s * 3.2, 21.2, 7.6], [s * 3.2, 21.2, .5], [s * 2.0, 20.6, 0]], .24), cyl([s * 1.95, 20.6, 0], [s * 4.4, 20.6, 0], .16, 6), box([s * 3.2, 2.4, -1.4], [.95, .1, .75], 6), ...tube([[s * 3.2, 2.25, -1.4], [s * 3.2, .2, -1.4]], .18)])] } })

// ---------- 器械划船：胸口顶住胸垫，两根摆臂的转轴在下面，把手走一小段弧线 ----------
const seatB = box([0, 4.3, -.2], [1.4, .3, 1.5], 0, X, Y, .16), chestP = plane([0, 9.3, 1.25], [0, 0, -1], X, 1.3, 1.5), AX = [1.3, 4.15], ARM = 7.3
move('machine-row', { on: 'midBack lats / biceps rearDelt', cam: [118, 12], ref: 'Leverage_Iso_Row', tempo: [1.3, .8, 2, .4],
  pose: t => { const a = mix(16, -20, t); return { root: [0, 5.6, -.3], hips: [mix(2, 0, t)], chest: [mix(3, -2, t)], head: [mix(0, -3, t)], ...arms(s => ({ hand: [s * mix(2.0, 2.15, t), AX[0] + ARM * cos(a), AX[1] + ARM * sin(a)], bar: [0, 1, mix(.12, -.1, t)], pole: [s * .45, -.55, -1], ext: mix(2, -3, t), soft: 8, reach: mix(5, -11, t) })), ...sit(3.0, 1.55, 8), fit: [['seat', face(seatB), .12], ['chest', chestP, .1]] } },
  gear: (S, t) => { const a = mix(16, -20, t), d = [0, cos(a), sin(a)]; return [seatB, ...tube([[0, 4.0, -.2], [0, .2, -.2]], .24), ...tube([[0, .2, -2.2], [0, .2, 8.6]], .22), ...tube([[-2, .2, -2.2], [2, .2, -2.2]], .2), box([0, 9.3, 1.55], [1.15, 1.35, .3], 0, X, Y, .16), ...tube([[0, 9.1, 1.9], [0, 9.1, 3.2], [0, 5.4, 5.2], [0, .2, 5.6]], .22), stack([0, 0, 8.2], t * 2.2, { h: 13 }), ...tube([[-2.9, AX[0], AX[1]], [2.9, AX[0], AX[1]]], .2), ...tube([[0, AX[0], AX[1]], [0, .2, AX[1]]], .24),
    ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], up = add(h.o, mul(h.g, .7)), low = add(h.o, mul(h.g, -.7)), P = [s * 2.9, AX[0], AX[1]], e = add(P, mul(d, ARM - .75)); return [cyl(low, up, .17, 6), ...tube([P, e, low], .17), cyl(add(P, [-.3, 0, 0]), add(P, [.3, 0, 0]), .42, 2)] })] } })

// ---------- T 杠：杠尾固定在身后地上的转轴里，V 形把手卡在杠铃片后面，杠绕转轴抬起来 ----------
const LM = [0, .45, -12.6], REACH = 15.8, tbar = t => mix(14.3, 26, t)
move('t-bar-row', { on: 'midBack lats / biceps rearDelt lowBack', cam: [40, 16, .82, 0, -.08], ref: 'T-Bar_Row_with_Handle', tempo: [1.2, .7, 1.9, .4],
  pose: t => { const a = tbar(t); return { root: [0, 7.877, -1.4], hips: [50], chest: [mix(49, 46, t)], head: [mix(32, 30, t)], ...arms(s => ({ hand: [s * .85, LM[1] + REACH * sin(a), LM[2] + REACH * cos(a)], bar: [0, sin(a), cos(a)], pole: [s * .45, -.1, -1], ext: mix(2, -4, t), soft: 7, reach: mix(8, -10, t) })), ...stand(1.75, 10), balance: { z: mix(.55, .4, t), loads: S => [[middle(S).o, 18]] } } },
  gear: (S, t) => { const a = tbar(t), d = [0, sin(a), cos(a)], u = [0, cos(a), -sin(a)], at = k => add(LM, mul(d, k)), under = add(at(REACH), mul(u, -.42)); return [{ ...cyl(at(.1), at(REACH + 1.6), .15, 3), aside: 1 }, cyl(at(REACH + 1.6), at(REACH + 4.4), .25, 3), cyl(at(REACH + 1.48), at(REACH + 1.68), .36, 3), ...[0, .43].map(k => cyl(at(REACH + 1.7 + k), at(REACH + 2.1 + k), 1.6, 2, .09)), cyl(at(REACH + 2.55), at(REACH + 2.78), .36, 6),
    ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R']; return [cyl(add(h.o, mul(d, -.68)), add(h.o, mul(d, .68)), .17, 6), ...tube([add(h.o, mul(d, .62)), under], .11, 3), ...tube([add(h.o, mul(d, -.62)), under], .11, 3)] }),
    box([0, .1, LM[2]], [1.7, .1, 1.5], 2), ...both(s => box([s * .5, .55, LM[2]], [.1, .45, .4], 1)), cyl([-.7, LM[1], LM[2]], [.7, LM[1], LM[2]], .2, 1)] } })

// ---------- 上斜俯卧：胸口趴在 38 度的靠背上，两脚跨在凳子两边往后踩地 ----------
const IA = 38, ib = inclineBench({ angle: IA, y: 5.0, z: 0, seat: 2.4, long: 7.2 }), ibParts = turn(ib.parts, 180), ibBack = { ...plane([ -ib.back.o[0], ib.back.o[1], -ib.back.o[2]], [0, cos(IA), -sin(IA)], X, ib.back.hw, ib.back.hl) }
/** 双手哑铃划船的手臂：大臂从垂着往后上方摆，前臂一直垂直地面。 */
const rowArm = (s, t, end, out = .3, from = .06) => { const e = mix(2, end, t); return { aim: [s * mix(from, out, t), -cos(e), -sin(e)], fold: [s * mix(from, 0, t), -1, mix(.35, 0, ramp(t, 0, .4))], elbow: mix(7, end + 3, t), pron: 0, reach: mix(8, -10, ramp(t, 0, .85)) } }
move('incline-db-row', { on: 'midBack lats / rearDelt biceps', cam: [66, 14], ref: 'Dumbbell_Incline_Row', tempo: [1.2, .7, 1.9, .4],
  pose: t => ({ root: [0, 7, 1], hips: [90 - IA], chest: [mix(91, 88, t) - IA], head: [mix(74, 70, t) - IA], ...arms(s => rowArm(s, t, 78, .42)), ...legs(s => toes(s * 2.0, -3.7, 34, { pole: [0, -.4, 1], soft: 10 })), fit: [['torso', ibBack, .1]] }),
  gear: S => [ibParts, dumbbells(S, .56)] })

// ---------- 俯身哑铃划船：没有凳子，靠腿和背自己撑住 60 度 ----------
move('bent-over-db-row', { on: 'midBack lats / rearDelt biceps lowBack', cam: [64, 9], ref: 'Bent_Over_Two-Dumbbell_Row_With_Palms_In', tempo: [1.2, .7, 1.9, .4],
  pose: t => ({ root: [0, 8.5, 0], hips: [62], chest: [mix(60, 59, t)], head: [40], ...arms(s => rowArm(s, t, 82, .55, .1)), ...stand(1.0, 7), balance: { z: mix(.68, .42, t), loads: S => [[S.grip.L.o, 8], [S.grip.R.o, 8]] } }),
  gear: S => dumbbells(S, .58) })

// ---------- 单臂绳索划船：坐姿低位滑轮，左手拉到腰侧，右手按在大腿上，肩膀不跟着转。up 先坐直（手臂还是直的），row 再屈肘拉 ----------
const low = tower({ z: 10.4, h: 6.2, top: 14.5, arm: 1 }), rowPad = box([0, 3.6, -.5], [1.5, .3, 2.4], 0, X, Y, .16)
move('one-arm-cable-row', { on: 'midBack:L lats:L / biceps:L rearDelt:L', cam: [58, 12, .94], ref: 'Seated_One-arm_Cable_Pulley_Rows', tempo: [1.8, .9, 2.4, .4],
  pose: t => { const up = ramp(t, 0, .45), row = ramp(t, .25, 1), lean = mix(12, -2, up); return { root: [0, 5.0, -1.25], hips: [lean], chest: [mix(13, -3, up), mix(-8, 3, t)], head: [mix(6, -2, t)],
    armL: { hand: [mix(1.0, 1.95, t), mix(8.1, 7.3, t), 7 - 1.9 * up - 4.75 * row], bar: [mix(-.35, -.05, t), 1, mix(.1, .05, t)], pole: [.35, -.8, -.75], ext: mix(2, -4, t), soft: 8, reach: mix(9, -12, t) },
    armR: { on: 'thighR', ...flat(-1, [-1.1, 5.35, .77], [.55, -1, 0], Z), pole: [-1, .4, -.3], soft: 20, curl: .12 },
    ...legs(s => ({ foot: [s * 1.1, 3.9, 7.1], footRot: [-52, s * 5, 0], pole: [s * .1, 1, .1], soft: 18 })), fit: [['hips', { ...plane([0, 3.9, -.5], Y, X, 1.5, 2.4) }, .12]] } },
  gear: S => { const h = S.grip.L, to = add(h.o, mul(norm(sub(low.pulley, h.o)), 1.3)); return [rowPad, tube([[0, 3.3, -2], [0, .2, -2.4]], .22), tube([[0, 3.3, 1], [0, 3.2, 6.4], [0, .2, 6.8]], .22), tube([[0, .2, -3.2], [0, .2, 10.6]], .22), tube([[-1.7, .2, -3], [1.7, .2, -3]], .2), ...both(s => [box([s * 1.1, 3.55, 7.85], [.62, .09, 1.35], 2, X, [0, .62, -.79], .05), ...tube([[0, 2.6, 6.6], [s * 1.1, 2.9, 7.6]], .18)]), low.parts, low.pull(to, 1.95), dHandle(h, to)] } })

// ---------- 反向划船：杠架在架子上不动，身体一条直线，绕脚跟转 ----------
const BAR = 8.9, HEEL = [0, .1, 7.6], BZ = -.75
move('inverted-row', { on: 'midBack lats / rearDelt biceps', cam: [32, 16], ref: 'Inverted_Row', tempo: [1.3, .6, 2, .4], still: true,
  pose: t => { const a = mix(-75, -56, t); return { root: pivot(HEEL, [0, 0, -.9], a), hips: [a], chest: [a], head: [a + 10], ...arms(s => ({ hand: [s * 2.8, BAR, BZ], bar: [-s, 0, 0], pole: [s * .8, -1, mix(-.1, -.3, t)], soft: 7, reach: mix(6, -10, t) })), ...legs(() => ({ flex: 0, abd: 1.5, knee: 3, ankle: -2 })) } },
  gear: () => [barbell([0, BAR, BZ], X, { half: 6, inner: 5.6, plates: [] }), uprights(BZ - .42, 5.0, 14, BAR), ...tube([[-5, 14, BZ - .42], [5, 14, BZ - .42]], .24), ...tube([[-5, .2, BZ - 2.8], [5, .2, BZ - 2.8]], .2)] })

// ---------- 划船机：一圈 = 蹬腿 → 后仰 → 拉手 → 伸手 → 前倾 → 屈膝。三样东西各有各的时间，手的位置由肩膀推出来 ----------
const FT = [.95, 2.7, 4.6], SEAT = 3.95, soft01 = (t, a, b) => ramp(t, a, b)
const stroke = t => ({ leg: soft01(t, .03, .3) - soft01(t, .66, .97), lean: soft01(t, .16, .37) - soft01(t, .52, .72), arm: soft01(t, .27, .43) - soft01(t, .45, .6) })
// 脚带：从踏板一侧绕过脚背最宽的地方，到另一侧
const strap = (s, n, f) => tube([[-.42, -.72], [-.39, -.33], [-.2, -.17], [.12, -.16], [.62, -.36], [.68, -.72]].map(([x, y]) => add([s * (FT[0] + x), FT[1], FT[2]], add(mul(n, y), mul(f, 1.1)))), .06, 6)
move('rowing-machine', { on: 'quads midBack / glutes hams lats biceps', keys: 64, cam: [64, 11, .88, 0, .05], thumb: .42, loop: 3.0, ref: 'Rowing_Stationary',
  work: t => t < .43 ? .95 : .4,
  pose: t => { const q = stroke(t), hipZ = mix(-.25, -3.7, q.leg), lean = mix(16.5, -17, q.lean), root = [0, 5.0, hipZ], sh = add(root, mv(euler([lean + 2]), sub(bodyAt('upArmL'), bodyAt('hips')))), y = mix(7.9, 7.6, q.arm);
    // 先解一遍看肩膀到底在哪，再把把手放到手臂刚好伸直的地方：蹬腿的时候手臂一直是直的
    const at = z => ({ root, hips: [lean], chest: [lean + mix(4, 0, q.lean)], head: [mix(8, -4, q.lean)], ...arms(s => ({ hand: [s * 1.85, y, z], bar: [-s, 0, 0], pole: [s * .5, -.6, -1], soft: 7, ext: 0, reach: mix(8, -9, q.arm) })), ...legs(s => ({ foot: [s * FT[0], FT[1], FT[2]], footRot: [-42, s * 4, 0], pole: [s * .16, 1, .1], soft: 8 })), fit: [['hips', plane([0, SEAT, hipZ], Y, X, 1.3, 1.2), .1]] })
    let far = sh[2] + 5.8; for (let i = 0; i < 3; i++) { const a = place(at(far)).P.upArmL; far = a[2] + Math.sqrt(6.02 ** 2 - (a[1] - y) ** 2) }
    return at(mix(far, sh[2] + 1.72, q.arm)) },
  gear: S => { const m = middle(S).o, hz = S.P.hips[2], port = [0, 5.3, 9.3], F = [0, 3.4, 11.4];
    return [box([0, SEAT - .2, hz], [1.25, .2, .95], 0, X, Y, .14), box([0, SEAT - .55, hz], [.55, .18, .7], 1), box([0, 2.95, .2], [.32, .24, 6.6], 3, X, Y, .06), ...tube([[0, 2.8, -5.8], [0, .25, -6.2]], .2), ...tube([[-1.6, .22, -6.2], [1.6, .22, -6.2]], .22),
      cyl([-.75, F[1], F[2]], [.75, F[1], F[2]], 2.5, 2, .2), cyl([-.82, F[1], F[2]], [.82, F[1], F[2]], 1.7, 1, .05), cyl([-.88, F[1], F[2]], [.88, F[1], F[2]], .5, 6), box([0, 4.6, 9.2], [.42, .75, .5], 1), ...tube([[0, 2.9, 6.6], [0, 3.4, 9.6]], .28), ...tube([[0, 1.2, 11.6], [0, .25, 12.4]], .22), ...tube([[-1.8, .22, 12.4], [1.8, .22, 12.4]], .22), ...tube([[0, 2.9, 7.6], [0, .22, 7.6]], .2), ...tube([[0, 5.2, 9.4], [0, 10.4, 8.7]], .15), box([0, 10.9, 8.55], [.75, .55, .14], 6, X, Y, .05),
      ...both(s => { const n = [0, cos(42), -sin(42)], f = [0, sin(42), cos(42)], c = add([s * FT[0], FT[1], FT[2]], add(mul(n, -.8), mul(f, .75))); return [box(add(c, [s * .09, 0, 0]), [.69, .1, 1.45], 2, X, n, .05), ...tube([c, [0, 2.9, c[2] + .2]], .16), ...strap(s, n, f)] }),
      cable(port, m, .05, 3), cyl(add(m, [-2.5, 0, 0]), add(m, [2.5, 0, 0]), .16, 6), cyl(add(m, [-.3, 0, 0]), add(m, [.3, 0, 0]), .22, 1)] } })
