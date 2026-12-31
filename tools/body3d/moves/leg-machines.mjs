// 腿部器械和有氧器械：髋内收、坐姿蹬腿、几种提踵机、臀推机、后踢腿机、绳索髋外展、站姿腿弯举、单车、爬楼机、跑步机
import { move, arms, legs, both, stand, sit, toes, ankle, flat, roller, middle, place, bodyAt, ANKLE } from '../move.mjs'
import { plane, FLOOR } from '../fit.mjs'
import { pivot, keys, sole, lane } from '../lib.mjs'
import { BALL } from '../rig.mjs'
import { add, sub, mul, mix, mv, euler, norm, len, ramp, sin, cos, bump, clamp, deg, rad, X, Y, Z } from '../math.mjs'
import { flatBench, inclineBench, cyl, box, tube, cable, ball, plate, tower, stack, smith, step, shift, turn, face, mat, rod } from '../gear.mjs'

// 髋内收：侧垫在膝盖内侧，从打开往中间夹
const ha = inclineBench({ angle: 77, stand: false, long: 7.2, y: 4.6 })
move('hip-adduction', { on: 'adductors / glutes~', cam: [30, 20], ref: 'Thigh_Adductor', tempo: [1.4, 1, 2.6, .4],
  pose: t => ({ root: [0, 5.4, -1.1], hips: [-13], chest: [-11], head: [-2], ...arms(s => ({ hand: [s * 2.45, 4.9, -.2], bar: [0, .12, 1], pole: [s * .5, .1, -1], soft: 12 })), ...legs(() => ({ flex: 78, abd: mix(36, 5, t), knee: 86, ankle: 2 })), fit: [['seat', ha.seat, .12], ['torso', ha.back, .1]] }),
  gear: (S, t) => [ha.parts, tube([[0, 3.8, .2], [0, .2, .2]], .24), tube([[0, .2, 2.4], [0, .2, -5]], .22), tube([[-1.9, .2, 2.4], [1.9, .2, 2.4]], .2), stack([0, 0, -5.6], t * 1.9, { h: 13 }),
    ...both(s => { const n = s > 0 ? 'L' : 'R', hip = S.P['thigh' + n], kn = S.P['shin' + n], ft = S.P['foot' + n], u = norm([kn[0] - hip[0], 0, kn[2] - hip[2]]), out = [s * u[2], 0, -s * u[0]], pad = add(add(kn, mul(out, -.86)), mul(u, -.3)), P = [hip[0], 3.2, hip[2]], arm = [pad[0] + u[0] * .9, 3.2, pad[2] + u[2] * .9]; return [cyl(add(P, [0, -.35, 0]), add(P, [0, .45, 0]), .38, 2), ...tube([P, arm, add(arm, [0, pad[1] - 3.2, 0])], .18), box(pad, [.2, .8, 1.1], 0, out, Y, .16), ...tube([arm, add([ft[0], .62, ft[2]], mul(out, -.3))], .15), box([ft[0], .55, ft[2]].map((x, i) => x + u[i] * .75), [.72, .09, 1.3], 2, out, Y, .06),
      cyl([s * 2.45, 4.82, -.85], [s * 2.45, 4.98, .45], .16, 6), ...tube([[s * 2.45, 4.84, -.7], [s * 2.2, 3.7, -.9], [0, 3.7, -.9]], .15)] })] })

// 坐姿蹬腿：脚不动，座椅在滑轨上往后走
const SL = t => -2.52 * t, sBench = SL => inclineBench({ angle: 62, stand: false, long: 7, y: 4.5, seat: 3.2, tilt: 8, z: -1.15 + SL }), PLATE = [0, 5.9, 4.95], PN = norm([0, .12, -1])
move('seated-leg-press', { on: 'quads / glutes hams~ adductors', cam: [66, 10], ref: 'Leg_Press',
  pose: t => { const b = sBench(SL(t)); return { root: [0, 5.4, SL(t)], hips: [-28], chest: [-26], head: [-10], ...arms(s => ({ hand: [s * 2.1, 5.0, SL(t) + .6], bar: [0, .72, .7], pole: [s * .5, 0, -1], soft: 14 })), ...legs(s => ({ foot: [s * 1.7, PLATE[1], PLATE[2]], footRot: sole(PN, 14, s), pole: [s * .3, 1, -.1], soft: 8 })), fit: [['hips', b.seat, .12], ['torso', b.back, .1]] } },
  gear: (S, t) => { const d = SL(t), b = sBench(d), c = add(PLATE, mul(PN, -.86)); return [b.parts, box([0, 2.9, d - .6], [1.0, .2, 1.8], 1), cyl([0, 2.9, d - .9], [0, 3.7, d - .9], .24), ...both(s => [cyl([s * .8, 2.45, -6.6], [s * .8, 2.45, 4.6], .17, 3), cyl([s * 2.1, 4.5, d + .11], [s * 2.1, 5.5, d + 1.09], .16, 6), ...tube([[s * 2.1, 4.5, d + .11], [s * 2.1, 3.2, d - .3], [0, 3.2, d - .3]], .14), ...tube([[s * 1.9, 4.0, 6.0], [s * 1.9, .2, 6.0]], .22), cyl([s * .8, 2.45, -6.2], [s * .8, .2, -6.2], .18)]), tube([[0, .2, -8.4], [0, .2, 6.0]], .24), tube([[-1.9, .2, 6.0], [1.9, .2, 6.0]], .22), tube([[-1.9, .2, -6.2], [1.9, .2, -6.2]], .2), tube([[-1.9, 4.2, 6.0], [1.9, 4.2, 6.0]], .2), tube([[0, 2.45, 4.6], [0, 4.2, 6.0]], .2), tube([[-.8, 2.45, 4.6], [.8, 2.45, 4.6]], .2), box(c, [2.7, .16, 2.1], 2, X, PN), stack([0, 0, -8.6], t * 2.2, { h: 11 })] } })

// 倒蹬机提踵：和 leg-press 是同一台机器，膝盖不动，前脚掌踩在踏板下沿，只动脚踝
const back = plane([0, 2.75, -1.35], [0, .72, .69], X, 1.4, 5.5), D = norm([0, 1, 1]), UPB = norm([0, 1, -1]), LEN = 8.24
const lean = { root: [0, 3.5, 0], hips: [-44], chest: [-46], head: [-26], fit: [['torso', back, .1]] }, HIP = place(lean).P.thighL
const press = h => { const R = euler([-135 + h]), w = mv(R, BALL), at = s => sub(add([0, 9.4, 5.0], mul(D, s)), w); let lo = -4, hi = 4; for (let i = 0; i < 40; i++) { const m = (lo + hi) / 2; len(sub(at(m), [0, HIP[1], HIP[2]])) < LEN ? lo = m : hi = m } const a = at(lo); return { a, ball: add(a, w), rot: -135 + h } }
move('leg-press-calf-raise', { on: 'calves', cam: [112, 10], ref: 'Calf_Press_On_The_Leg_Press_Machine', tempo: [1.2, 1, 2, .5],
  pose: t => { const p = press(mix(-22, 38, t)); return { ...lean, ...arms(s => ({ hand: [s * 2.35, 3.3, .4], bar: [0, 1, .75], pole: [s, -.1, -1] })), ...legs(s => ({ foot: [s * 1.0, p.a[1], p.a[2]], footRot: [p.rot, 0, 0], toeRot: [-135, 0, 0], pole: [s * .12, 1, -.5], soft: 8 })) } },
  gear: (S, t) => { const f = press(mix(-22, 38, t)), n = mul(D, -1), c = add(add(f.ball, mul(D, .43)), mul(UPB, 1.95)); return [box(sub(back.o, add(mul(back.n, .3), [0, -2.2, 2.25])), [1.4, .3, 4.4], 0, X, back.n, .16), box([0, 2.0, .75], [1.5, .3, 1.5], 0, X, [0, 1, -.3], .16), box(c, [3, .16, 2.2], 1, X, n), ...both(s => [cyl([s * 3.5, .9, -1.6], [s * 3.5, 13.4, 10.9], .2, 3), ...[0, .5].map(d => plate(add(add(c, mul(UPB, 1.5)), [s * (4.2 + d), 0, 0]), X, 1.7, .4)), cyl(add(add(c, mul(UPB, 1.5)), [s * 2.8, 0, 0]), add(add(c, mul(UPB, 1.5)), [s * 5.3, 0, 0]), .16, 3), ...tube([add(c, [s * 2.95, 0, 0]), add(sub(c, mul(UPB, (c[1] - c[2] - 2.5) / Math.SQRT2)), [s * 3.45, 0, 0])], .2), cyl(add([s * 2.35, 3.3, .4], [0, -.48, -.36]), add([s * 2.35, 3.3, .4], [0, .48, .36]), .16, 6), ...tube([[s * 2.35, 2.95, .14], [s * 2.35, 1.6, .4], [0, 1.4, .6]], .14), ...tube([[s * 3.5, 13.4, 10.9], [s * 3.5, .2, 11.2], [s * 3.5, .2, -4.5], [s * 3.5, .9, -1.6]], .22)]), ...tube([[-3.5, 13.4, 10.9], [3.5, 13.4, 10.9]], .22), ...tube([[-3.5, .2, -4.5], [3.5, .2, -4.5]], .22), ...tube([[0, 5.6, -5.2], [0, .2, -4.5]], .22), ...tube([[0, 1.5, .6], [0, .2, 0], [0, .2, -4.5]], .2)] } })

// 站着提踵：前脚掌踩台阶边，身体只竖直上下。髋的前后位置不变，肩上的垫子、杠才走直线
const EDGE = box([0, .55, 2.75], [2.6, .55, 1.6], 6, X, Y, .08)
const rise = (h, s, w = 1.05) => ({ ...toes(s * w, 1.42, h, { pole: [0, 0, 1] }), foot: [s * w, 1.1 + ANKLE, 0], soft: 5 })
const stood = h => { const a = ankle(rise(h, 1)), z = .72; return [0, a[1] + Math.sqrt(8.265 ** 2 - (z + .35 - a[2]) ** 2) - .11, z - .1] }
move('standing-calf-machine', { on: 'calves', air: true, cam: [62, 8], ref: 'Standing_Calf_Raises', tempo: [1.2, 1, 2, .5],
  pose: t => { const h = mix(-24, 44, t); return { root: stood(h), hips: [2], chest: [2], head: [2], ...arms(s => ({ on: 'chest', hand: [s * 2.05, 12.1, 3.2], bar: [0, 1, -.25], pole: [s * .55, -1, -.1], soft: 20 })), ...legs(s => rise(h, s)) } },
  gear: S => { const y = S.P.hips[1], z = S.P.hips[2], P = [0, 13.6, 6.6], up = y - stood(-24)[1]; return [EDGE, tube([[0, .2, 6.6], [0, 15.4, 6.6]], .3), tube([[0, .2, 1.4], [0, .2, 8.4]], .26), tube([[-2.4, .2, 8.4], [2.4, .2, 8.4]], .22), stack([0, 0, 7.8], up * 1.6, { h: 13.5 }), cyl([-2.3, 13.6, 6.6], [2.3, 13.6, 6.6], .24, 2),
    ...both(s => { const pad = [s * 1.72, y + 5.52, z + .55], tip = add(pad, [s * .35, .35, 1.2]), g = S.grip[s > 0 ? 'L' : 'R']; return [box(pad, [.62, .3, 1.15], 0, X, Y, .16), box(add(pad, [0, .4, 0]), [.5, .1, 1.0], 1), ...rod([s * 2.05, 13.6, 6.6], add(pad, [0, .5, .2]), 6.1, .18), cyl(add(g.o, mul(g.g, -.6)), add(g.o, mul(g.g, .6)), .16, 6), cyl(add(g.o, mul(g.g, .5)), add(pad, [s * .06, .42, .9]), .12)] })] } })

// 坐姿提踵机：垫子压在膝盖上方的大腿上，前脚掌踩踏板，杠杆绕前面的转轴抬起来
const stool = flatBench({ y: 4.9, z0: -2.6, z1: 1.3 }), low = box([0, .5, 5.75], [2.4, .5, 1.1], 6, X, Y, .08)
move('seated-calf-machine', { on: 'calves', cam: [60, 9], ref: 'Seated_Calf_Raise', tempo: [1.2, 1.1, 2, .5],
  pose: t => ({ root: [0, 5.9, -.3], hips: [6], chest: [8], head: [8], ...arms(s => ({ on: s > 0 ? 'thighL' : 'thighR', hand: [s * .85, 5.1, 2.75], bar: [0, .12, 1], pole: [s * .45, 1, -.6], soft: 18 })), ...legs(s => ({ ...toes(s * 1.25, 4.75, mix(-20, 34, t), { pole: [0, 1, .4] }), foot: [s * 1.25, 1 + ANKLE, 3.33] })), fit: [['seat', stool.top, .12]] }),
  gear: S => { const p = roller(S, { bone: 'thigh', k: .84, skin: .66, r: .46 }), P = [0, 4.6, 8.4], m = middle(S).o, h = add(P, mul(norm(sub(p.c, P)), 2)); return [stool.parts, low, p.part, tube([[0, .2, 0], [0, .2, 8.8]], .22), tube([[0, .2, 8.4], P], .26), tube([[-1.8, .2, 8.4], [1.8, .2, 8.4]], .2), cyl([-.4, 4.6, 8.4], [.4, 4.6, 8.4], .34, 2), rod(P, p.c, 5.3, .2), ...both(s => { const g = S.grip[s > 0 ? 'L' : 'R'], q = mul(g.g, g.g[1] > 0 ? 1 : -1); return [cyl(add(g.o, mul(q, -.6)), add(g.o, mul(q, .6)), .16, 6), cyl(add(g.o, mul(q, -.5)), add(p.c, [s * .85, 0, 0]), .14, 3)] }), cyl(add(h, [-1.9, 0, 0]), add(h, [1.9, 0, 0]), .16, 3), ...both(s => plate(add(h, [s * .9, 0, 0]), X, 1.35, .4))] } })

// 史密斯提踵：杠架在上背，前脚掌踩踏板；杠在竖轨上直上直下
move('smith-calf-raise', { on: 'calves', air: true, still: true, cam: [58, 8], ref: 'Smith_Machine_Calf_Raise', tempo: [1.2, 1, 2, .5],
  pose: t => { const h = mix(-24, 44, t); return { root: stood(h), hips: [3], chest: [7], head: [3], ...arms(s => ({ on: 'chest', hand: [s * 3.5, 13.6, -.95], bar: [-s, 0, 0], pole: [s * 1.5, -1, -.6], fingers: [0, 1, -.7], soft: 20 })), ...legs(s => rise(h, s, 1.2)) } },
  gear: S => { const m = middle(S).o; return [EDGE, smith(m[2], m[1], { top: 19, plates: [[1.75, .42]] })] } })

// 臀推机：上背靠着靠垫下沿，滚筒垫压在胯上，两边的摆臂绕靠垫旁边的转轴走
const HB = [0, 4.5, -4.1], hbN = norm([0, .5, 1]), hb = box([0, 4.75, -4.9], [2.0, .42, 1.5], 0, X, norm([0, 1, .42]), .16)
move('hip-thrust-machine', { on: 'glutes / hams abs~', air: true, cam: [60, 9], ref: 'Barbell_Hip_Thrust', tempo: [1.2, 1.1, 1.9, .4],
  pose: t => { const p = mix(-46, -89, t), c = mix(-50, -87, t); return { root: pivot(HB, [0, 12.35, -1.32], mix(p, c, .5)), hips: [p], chest: [c], head: [mix(-24, -52, t)],
    ...arms(s => ({ on: 'hips', hand: [s * 2.5, mix(9.45, 8.8, t), mix(2.42, 1.62, t)], bar: [-s, 0, 0], pole: [s, -.2, -.5], soft: 16 })), ...legs(s => ({ foot: [s * 1.9, .35 + ANKLE, 3.6], out: 20, pole: [s * .12, 1, .1] })) } },
  gear: (S, t) => { const o = middle(S).o, P = [0, 4.4, -4.3]; return [hb, box([0, .18, 4.5], [2.9, .17, 2.0], 6, X, Y, .06), cyl([-1.85, o[1], o[2]], [1.85, o[1], o[2]], .46, 0, .2), cyl([-3.68, o[1], o[2]], [3.68, o[1], o[2]], .16, 6), stack([0, 0, -8.7], t * 1.9, { h: 10.5 }),
    ...both(s => [cyl([s * 3.25, P[1], P[2]], [s * 4.05, P[1], P[2]], .42, 2), ...rod([s * 3.68, P[1], P[2]], [s * 3.68, o[1], o[2]], 4.95, .2), ...tube([[s * 3.68, P[1], P[2]], [s * 3.68, .2, P[2]]], .22), ...tube([[s * 3.68, .2, -6.4], [s * 3.68, .2, 6.6]], .22)]), tube([[-3.68, .2, -6.4], [3.68, .2, -6.4], [0, .2, -6.4], [0, .2, -8.7]], .22), tube([[-3.68, .2, 6.6], [3.68, .2, 6.6]], .22), tube([[-3.68, 3.6, -4.3], [-3.1, 3.6, -5.1], [3.1, 3.6, -5.1], [3.68, 3.6, -4.3]], .2), tube([[0, 4.3, -4.9], [0, .2, -6.4]], .22)] } })

// 站姿腿弯举：两条大腿前面抵着挡垫，滚筒垫在左脚踝后面，只弯左膝
move('standing-leg-curl', { on: 'hams:L / calves:L', cam: [74, 10], ref: 'Standing_Leg_Curl', tempo: [1.3, .8, 2.1, .4],
  pose: t => ({ root: [0, 9.55, -.3], hips: [18], chest: [26], head: [12], ...arms(s => ({ hand: [s * 1.7, 11.0, 4.7], bar: [0, 1, -.15], pole: [s * .5, -1, -.4], soft: 30 })), legR: { foot: [-1.05, .6 + ANKLE, -.45], out: 4, pole: [0, 0, 1], soft: 7 }, legL: { flex: 17, abd: 0, knee: mix(8, 104, t), ankle: mix(-6, -4, t) } }),
  gear: (S, t) => { const r = roller(S, { front: -1, k: .9, side: 'L', w: 1.7 }), k = S.P.shinL, K = [2.5, k[1], k[2]]; return [r.part, box([0, 6.75, 1.5], [2.0, 1.1, .3], 0, X, [0, 1, 0], .14), box([-1.05, .3, .15], [1.2, .3, 1.8], 6, X, Y, .06), tube([[0, 6.75, 1.88], [0, 6.75, 3.6]], .22), tube([[0, .2, 3.6], [0, 11.4, 3.6]], .28), tube([[0, .2, -3.4], [0, .2, 6.4]], .24), tube([[-2.2, .2, 3.6], [2.2, .2, 3.6]], .22), tube([[-1.9, .2, -3.4], [1.9, .2, -3.4]], .2), stack([0, 0, 5.8], t * 1.9, { h: 11.4 }),
    cyl([2.25, k[1], k[2]], [2.9, k[1], k[2]], .4, 2), tube([K, [2.5, r.c[1], r.c[2]], r.c], .16), tube([[2.75, k[1], k[2]], [2.75, k[1], 3.6], [0, k[1], 3.6]], .2), ...both(s => { const g = S.grip[s > 0 ? 'L' : 'R']; return [cyl(add(g.o, mul(g.g, -.65)), add(g.o, mul(g.g, .65)), .16, 6), ...tube([add(g.o, [0, -.6, .08]), [s * 1.7, 9.9, 3.9], [0, 9.9, 3.6]], .14)] })] } })

// 后踢腿机：胸口趴在斜垫上，右脚站稳，左脚蹬着踏板往后上方推。踏板挂在头顶转轴的摆臂上
const KP = 44, KN = norm([0, sin(KP), -cos(KP)]), kpad = box([0, 10.2, 2.55], [1.3, 1.9, .3], 0, X, norm([0, cos(KP), sin(KP)]), .16), kface = face(kpad, KN), AX = [0, 11.6, -3.1]
const kick = t => { const a = mix(21.5, -31, t), R = 8.75; return { f: [1.0, AX[1] - R * cos(a), AX[2] + R * sin(a)], rot: mix(48, 72, t) } }
move('glute-kickback-machine', { on: 'glutes:L / hams:L', cam: [98, 9], ref: 'One-Legged_Cable_Kickback', tempo: [1.3, .9, 2.1, .4],
  pose: t => { const k = kick(t); return { root: [0, 8.5, -.9], hips: [mix(44, 42, t)], chest: [KP], head: [KP - 18], ...arms(s => ({ hand: [s * 1.7, 10.0, 5.6], bar: [0, 1, -.05], pole: [s * .6, -1, -.2], soft: 24 })), legR: { foot: [-1.05, ANKLE, -.6], out: 5, pole: [0, 0, 1], soft: 10 }, legL: { foot: k.f, footRot: [k.rot, 0, 0], pole: [.08, -.2, 1], soft: 10 }, fit: [['chest', kface, .1]] } },
  gear: (S, t) => { const k = kick(t), R = euler([k.rot]), n = mv(R, [0, -1, 0]), z = mv(R, Z), c = add(add(k.f, mul(n, .86)), mul(z, .55)), A = [2.7, AX[1], AX[2]]; return [kpad, box(c, [.95, .14, 1.55], 2, X, n, .06), tube([add(c, mul(n, .25)), [2.7, c[1] + n[1] * .25, c[2] + n[2] * .25]], .18), rod(A, [2.7, c[1] + n[1] * .25, c[2] + n[2] * .25], 10.2, .18), cyl([2.3, A[1], A[2]], [3.4, A[1], A[2]], .42, 2), tube([[3.4, A[1], A[2]], [3.4, A[1], 3.8], [3.4, .2, 3.8]], .24), tube([[3.4, .2, 3.8], [-2, .2, 3.8]], .22), tube([[0, .2, -3], [0, .2, 7.6]], .24), tube([[-1.6, .2, -3], [1.6, .2, -3]], .2), tube([[0, .2, 3.8], [0, 9.6, 3.8], [0, 10, 2.95]], .26), stack([0, 0, 7.4], t * 1.9, { h: 11.5 }), ...both(s => { const g = S.grip[s > 0 ? 'L' : 'R']; return [cyl(add(g.o, mul(g.g, -.65)), add(g.o, mul(g.g, .65)), .16, 6), ...tube([[g.o[0], g.o[1] - .6, g.o[2] + .03], [s * 1.7, 8.6, 4.6], [0, 8.6, 3.8]], .14)] })] } })

// 绳索髋外展：右手扶着架子，左脚踝绑带连着右边的低位滑轮，左腿往旁边抬
const ct = tower({ x: -5.9, z: 1.7, h: 1.25, face: -90, top: 17 })
move('cable-hip-abduction', { on: 'glutes:L', cam: [155, 9], tempo: [1.3, .9, 2.2, .4],
  pose: t => ({ root: [-.35, 8.88, 0], hips: [2, 0, mix(0, -4, t)], chest: [3, 0, mix(0, -5, t)], head: [2, 0, mix(0, -2, t)], armR: { hand: [-5.9, 11.2, .85], bar: [0, 1, 0], pole: [-.4, -1, -.3], soft: 12 }, armL: { on: 'hips', ...flat(1, [1.74, 9.95, .2], [-.28, -.68, .68], [1, 0, .3], { curl: .3 }), pole: [1, .2, -.55] },
    legR: { foot: [-.95, ANKLE, 0], out: 5, soft: 6 }, legL: { flex: mix(12, 3, t), abd: mix(-6, 29, t), knee: mix(16, 6, t), ankle: mix(-10, -4, t) } }),
  gear: S => { const a = S.P.footL, u = norm(sub(S.P.shinL, a)), m = add(a, mul(u, .55)), v = norm(sub(ct.pulley, m)), e = add(m, mul(v, .62)); return [ct.parts, ...ct.pull(e, 4.1), { ...cyl(sub(m, mul(u, .3)), add(m, mul(u, .3)), .52, 0, .08), thin: 1 }, { ...ball(e, .13, 3), thin: 1 }] } })

// 动感单车：脚前掌踩着踏板走圆，左右差半圈；坐垫高度让踩到最低时膝盖还留一点弯
const BB = [0, 3.4, 0], CR = 1.62, ped = (t, s) => { const a = 360 * t + (s > 0 ? 0 : 180); return { p: add(BB, [s * 1.3, CR * cos(a), CR * sin(a)]), a, rot: 23 + 10 * cos(a - 235) } }, SEAT = [0, 10.3, -2.45]
move('spin-bike', { on: 'quads glutes / hams calves', cam: [66, 9], ref: 'Bicycling_Stationary', loop: 1, 
  pose: t => ({ root: [.07 * Math.cos(2 * Math.PI * t), 11.17, -2.35], hips: [22, 0, 1.2 * Math.cos(2 * Math.PI * t)], chest: [29], head: [12], ...arms(s => ({ hand: [s * 1.75, 12.1, 5.7], bar: [-s, 0, 0], pole: [s * .7, -1, -.2], soft: 24 })),
    ...legs(s => { const q = ped(t, s), R = euler([q.rot]); return { foot: sub(add(q.p, [0, .4, 0]), mv(R, BALL)), footRot: [q.rot, 0, 0], pole: [s * .06, .2, 1], soft: 8 } }) }),
  gear: (S, t) => [box(add(SEAT, [0, -.2, -.35]), [.85, .22, .75], 0, X, Y, .16), box(add(SEAT, [0, -.22, .9]), [.34, .18, .9], 0, X, Y, .14), tube([[0, 9.95, -2.44], [0, 1.0, -1.1]], .24), tube([[0, 11.7, 4.3], [0, 1.0, 2.9]], .24), tube([[0, 6.2, 3.55], BB, [0, .9, -1.2]], .26), tube([[0, .9, -3.9], [0, .9, 5.6]], .24), ...[-3.9, 5.6].map(z => cyl([-2.3, .3, z], [2.3, .3, z], .3, 6)), ...[-3.9, 5.6].map(z => cyl([0, .3, z], [0, .9, z], .2)),
    cyl([-.2, 3.1, 4.75], [.2, 3.1, 4.75], 2.15, 2, .08), cyl([-.26, 3.1, 4.75], [.26, 3.1, 4.75], 1.45, 3, .04), cyl([-.5, 3.1, 4.75], [.5, 3.1, 4.75], .32, 2), ...both(s => tube([[s * .5, 3.1, 4.75], [s * .5, 5.6, 3.45]], .13)), box([.55, 3.25, 2.2], [.14, .55, 2.9], 6, X, Y, .12), cyl([.4, BB[1], 0], [.72, BB[1], 0], .95, 6, .06), cyl([0, 9.3, 3.95], [0, 9.6, 3.0], .22, 8),
    cyl([-1.9, 12.1, 5.7], [1.9, 12.1, 5.7], .16, 6), ...both(s => tube([[s * 1.9, 12.1, 5.7], [s * 1.9, 12.5, 6.8]], .16, 6)), tube([[0, 11.7, 4.3], [0, 12.0, 5.7], [0, 12.5, 6.1]], .2), box([0, 12.6, 6.2], [.6, .42, .06], 6, X, [0, .8, .6], .05), ...[0, 120, 240].map(d => { const a = 360 * t + d; return cyl([.2, 3.1 + 1.8 * cos(a), 4.75 + 1.8 * sin(a)], [.3, 3.1 + 1.8 * cos(a), 4.75 + 1.8 * sin(a)], .16, 3) }),
    ...both(s => { const q = ped(t, s), R = euler([q.rot]); return [tube([[s * .72, BB[1], BB[2]], [s * .72, q.p[1], q.p[2]]], .14, 3), cyl([s * .72, q.p[1], q.p[2]], [s * 1.7, q.p[1], q.p[2]], .1, 3), box(q.p, [.46, .1, .42], 6, X, mv(R, Y), .04)] }), cyl([-.8, BB[1], 0], [.8, BB[1], 0], .2, 3)] })

// 爬楼机：台阶一直往下转，人留在原地一级一级往上踩。一圈走 4 级，每块台阶转到底以后从下面回到上面
const SH = 1.75, SW = 2.5, SP = p => [0, 1.3 + p * SH, -4.2 + p * SW], TOP = 3.95, frac = x => x - Math.floor(x)
const tread = u => u <= .9001 ? SP(TOP - 4 * u) : u < .94 ? [0, 2.0, SP(2.3)[2]] : u < .96 ? [0, 5.6, SP(TOP)[2]] : SP(TOP)
const HIGH = 2.9, ON = .62
const climb = (t, s) => { const u = frac(2 * t + (s > 0 ? 0 : .5)), on = SP(HIGH - 2 * u), w = clamp((u - ON) / (1 - ON)), y = ramp(w, 0, .74), z = ramp(w, .2, 1), push = 34 * ramp(u, .42, ON + .04) * (1 - ramp(w, .3, .98)); return { u, heel: push, tip: push * ramp(w, .02, .5), foot: add(on, [s * 1.0, ANKLE + 2 * SH * y + .95 * bump(ramp(w, 0, .9)), -1.15 + 2 * SW * z]) } }
move('stair-climber', { on: 'quads glutes / hams calves', keys: 56, cam: [78, 10], ref: 'Stairmaster', loop: 3.2, air: true,
  pose: t => { const c = Math.cos(4 * Math.PI * (t - .04)), b = Math.cos(8 * Math.PI * (t + .02)); return { root: [.18 * c, 13.5 + .1 * b, .1], hips: [9, 5 * c, 1.5 * c], chest: [12, -4 * c], head: [6], ...arms(s => ({ hand: [s * 2.75, 13.3, 3.5], bar: [0, .85, .55], pole: [s * .5, -1, -.5], soft: 20, curl: .9 })),
    ...legs(s => { const q = climb(t, s), R = euler([q.heel]); return { foot: add(q.foot, sub(BALL, mv(R, BALL))), footRot: [q.heel, s * 4, 0], toeRot: [q.tip, s * 4, 0], pole: [s * .08, .1, 1], soft: 6 } }) } },
  gear: (S, t) => { const U = norm([0, SH, SW]), N = norm([0, SW, -SH]), mid = add(SP(2.2), [0, 0, 1.25]); return [...[0, 1, 2, 3].flatMap(i => { const o = tread(frac(t + i / 4 + 1e-9)); return [box(add(o, [0, -.95, 0]), [2.3, .95, 1.27], 2, X, Y, .05), box(add(o, [0, -.1, -1.2]), [2.3, .13, .14], 3, X, Y, .04)] }),
    box([0, 1.02, SP(.35)[2] - .1], [2.5, 1.02, 1.5], 6, X, Y, .08), box([0, .5, SP(.35)[2] - 2.4], [2.5, .5, 1.0], 6, X, Y, .08), box([0, 4.5, SP(TOP)[2] + .3], [2.5, 4.5, 1.7], 6, X, Y, .12),
    ...both(s => [box(add([s * 2.52, 0, 0], sub(mid, mul(N, 1.3))), [.14, 1.3, 4.1], 6, X, N, .06), box([s * 2.52, 1.4, 2.0], [.1, 1.4, 4.0], 6, X, Y, .06), ...tube([[s * 2.75, .2, -2.9], [s * 2.75, 11.4, -.9], [s * 2.75, 12.2, 2.79], [s * 2.75, 14.8, 4.47], [s * 2.75, 14.6, 7.2]], .17, 6), cyl([s * 2.6, 9, 7.2], [s * 2.6, 14.6, 7.3], .2)]), box([0, 15.2, 7.6], [2.6, 1.0, .2], 6, X, norm([0, 1, .35]), .1), box([0, 15.25, 7.38], [1.3, .65, .06], 8, X, norm([0, 1, .35]), .04)] } })

// 跑步机爬坡走：人留在原地，跑带顺着坡往后退。真实坡度 6%（3.4 度），画成 5 度才看得出是上坡。脚先按放平的跑带算（原点在髋的正下方），再整个抬起来。
// UP 坡度，BELT 髋正下方的带面多高，LAP 一圈（左右各一步）几秒，RUN 一圈里跑带走多远（5 公里/小时），OFF 一圈里踩着跑带的占多少，TIP 脚尖相对脚趾根。落地、踩平、离地都是整百分之几，存 100 个关键帧正好对上
const UP = -5, BELT = 1.7, LAP = 1.02, RUN = 5 / .36 * LAP, OFF = .62, TIP = [0, -.25, .45]
/** 踩着跑带的脚：[脚跟抬起几度, 脚踝高, 脚踝前后, 脚趾抬起几度]，p 从脚跟落地 0 到脚尖离地 OFF。先绕脚跟滚到踩平，再绕前脚掌、脚尖滚起来，碰着跑带的那一点一直跟着跑带走。 */
const planted = p => {
  const a = p < .08 ? -19 * (1 - p / .08) ** 1.4 : p < .32 ? 0 : 68 * ((p - .32) / (OFF - .32)) ** 2.5, tip = a > 0 ? 33 * ramp(p, .54, .64) : a, roll = (v, d) => sub(v, mv(euler([d]), v))
  const at = add([0, ANKLE, 3.86 - RUN * p], a > 0 ? add(roll(BALL, a), roll(TIP, tip)) : [0, -.2 * sin(a), .72 * rad(a)]); return [a, at[1], at[2], tip]
}
/** 抬起来往前迈的脚，w 从 0 到 1。两头的位置和速度都接上踩着的时候，中间按 SWING 多抬一点、多送一点：脚尖离带子最低约 2 厘米，膝盖最弯约 65 度。 */
const SWING = [[-18, -.13, .32], [59, -1.78, 3.2], [12, 9.2, 5.2]], speed = (p, q) => mul(sub(planted(q), planted(p)), (1 - OFF) / (q - p)), LEAVE = planted(OFF), LAND = planted(0), V0 = speed(OFF - 1e-4, OFF), V1 = speed(0, 1e-4)
const swung = w => { const v = [mul(LEAVE, (1 + 2 * w) * (1 - w) ** 2), mul(V0, w * (1 - w) ** 2), mul(LAND, w * w * (3 - 2 * w)), mul(V1, w * w * (w - 1)), ...SWING.map((c, i) => mul(c, bump(w) * (w - .5) ** i))].reduce((a, b) => add(a, b)); return [...v, v[0] - (LEAVE[0] - LEAVE[3]) * (1 - ramp(w, .15, .55))] }
const walk = (t, s) => { const p = frac(t), [a, y, z, toe] = p < OFF ? planted(p) : swung((p - OFF) / (1 - OFF)); return { foot: add([0, BELT, 0], mv(euler([UP]), [s * .65, y, z])), footRot: [a + UP, s * 6, 0], toeRot: [toe + UP, s * 6, 0], pole: [s * .08, 0, 1], soft: 4 } }
move('treadmill-incline', { on: 'glutes calves / quads hams', keys: 100, cam: [78, 6, .95], ref: 'Walking_Treadmill', loop: LAP, air: true, thumb: .02, belt: t => [0, -RUN * cos(UP) * t],
  pose: t => { const c = 360 * t, w = cos(c); return { root: [.2 * sin(c - 18), BELT + 8.64 - .18 * cos(2 * c), -.46], hips: [5, -5 * w, -2.8 * cos(c - 50)], chest: [5, 4 * w], head: [0],
    ...arms(s => { const e = -7 - s * 18 * cos(c - 7); return { world: true, dir: [.22, -cos(e), sin(e)], rot: -2, elbow: 35 - s * 12 * cos(c - 26), pron: 5, curl: .5 } }), legL: walk(t, 1), legR: walk(t + .5, -1) } },
  gear: (S, t) => [...turn([box([0, BELT - .09, -.2], [2.6, .12, 7.2], 0, X, Y, .05), ...shift(lane(t, { L: RUN / 2, per: 2, half: 7.2 }).slice(1), [0, BELT - .01, -.2]).map(g => ({ ...g, c: 3, h: [g.h[0], g.h[1], .15] })), cyl([-2.6, BELT - .23, -7.4], [2.6, BELT - .23, -7.4], .26, 2),
      ...both(s => box([s * 3.2, BELT - .19, -.2], [.58, .28, 7.5], 1, X, Y, .1)), box([0, BELT + .22, 8.25], [3.78, .66, 1.35], 6, X, Y, .3)], UP, [0, BELT, 0], X),
    ...both(s => [tube([[s * 3.98, .2, -7.4], [s * 3.98, .2, 9.6]], .2, 2), tube([[s * 3.98, .3, 8.6], [s * 3.98, 13.2, 9.3]], .25), tube([[s * 3.98, 11.4, 9.2], [s * 3.98, 11.4, 5.7], [s * 3.98, 10.6, 5.7], [s * 3.98, 9.7, 9.1]], .17, 6), tube([[s * 2.9, .2, 7], [s * 2.9, 2, 8.2]], .2, 2)]), ...[-7, 7, 9.4].map(z => tube([[-3.98, .2, z], [3.98, .2, z]], .2, 2)),
    tube([[-3.98, 11.4, 9.2], [3.98, 11.4, 9.2]], .17, 6), box([0, 14.1, 9.5], [4.1, 1.05, .25], 6, X, norm([0, 1, .35]), .12), box([0, 14.2, 9.27], [1.8, .6, .06], 8, X, norm([0, 1, .35]), .04)] })
