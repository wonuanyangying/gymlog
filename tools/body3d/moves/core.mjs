// 核心：绳索卷腹、卷腹机、悬垂举腿/提膝、罗马椅、健腹轮、登山跑、空中自行车、反向卷腹、仰卧起坐、两头起、空心支撑、超人式、平板摸肩
import { move, arms, legs, both, toes, boardAt, flat, middle, ANKLE, roller } from '../move.mjs'
import { body } from '../body.mjs'
import { FLOOR, plane } from '../fit.mjs'
import { overKnee, twisted, crossed } from '../lib.mjs'
import { add, sub, mul, mix, sin, cos, norm, ramp, hop, smooth, X, Y, Z } from '../math.mjs'
import { cyl, cable, ball, box, tube, tower, mat, pullBar, face, abWheel, stack, turn } from '../gear.mjs'

// ---------- 悬挂 ----------
/** 手抓着高处的杠时，把整个身体挪到两肩平均高度 h、前后 z 的地方。 */
const hung = (p, h, z) => { let root = [0, 9, 0]; for (let i = 0; i < 8; i++) { const P = body().solve({ ...p, root }).P; root = add(root, [0, h - (P.upArmL[1] + P.upArmR[1]) / 2, z - (P.upArmL[2] + P.upArmR[2]) / 2]) } return { ...p, root } }
const BAR = 22.4, onBar = arms(s => ({ hand: [s * 2.35, BAR, 0], bar: [-s, 0, 0], pole: [s, -.2, -.35], soft: 7 }))
// 腿伸直抬到水平；骨盆往前上方卷，身体稍微后仰，重心还在杠下面
move('hanging-leg-raise', { on: 'abs / quads~ forearm obliques', cam: [66, 6], ref: 'Hanging_Leg_Raise', tempo: [1.5, .4, 2.3, .5],
  pose: (t, k) => hung({ hips: [mix(3, -30, t)], arch: mix(2, -8, t), chest: [mix(2, -14, t)], head: [mix(0, 2, t)], ...onBar, ...legs(s => ({ flex: mix(2, 64, t), knee: mix(6, 9, t), abd: -4, ankle: mix(26, 18, t) })) }, mix(BAR - 6, BAR - 5.92, t), mix(-.05, -.75, t)),
  gear: () => pullBar(BAR) })
move('hanging-knee-raise', { on: 'abs / quads~ forearm obliques', cam: [60, 6], ref: 'Hanging_Leg_Raise', tempo: [1.3, .5, 2, .5],
  pose: (t, k) => hung({ hips: [mix(3, -36, t)], arch: mix(2, -10, t), chest: [mix(2, -10, t)], head: [mix(0, 6, t)], ...onBar, ...legs(s => ({ flex: mix(3, 92, t), knee: mix(10, 108, k.lag(.05)), abd: mix(-3.8, -5.5, t), ankle: mix(24, 14, t) })) }, mix(BAR - 6, BAR - 5.92, t), mix(-.05, -.45, t)),
  gear: () => pullBar(BAR) })

// 罗马椅：小臂压在两块软垫上，背靠竖垫，两脚悬空
const POST = (S, s) => S.grip[s > 0 ? 'L' : 'R'].o
const PAD = 12.3, backPad = plane([0, 12.4, -1.35], Z, X, 1.3, 2.6)
move('captain-chair-knee-raise', { on: 'abs / quads~ obliques', cam: [48, 8], ref: 'Knee_Hip_Raise_On_Parallel_Bars', tempo: [1.3, .5, 2, .5],
  pose: (t, k) => ({ root: [0, 10.6, -.4], hips: [mix(0, -26, ramp(t, .64, 1))], arch: mix(0, -6, ramp(t, .64, 1)), chest: [0], head: [mix(0, 8, t)], ...arms(s => ({ prop: [s * 2.35, PAD + .5, .2], fore: [0, .03, 1], bar: Y, shrug: -3 })),
    ...legs(s => ({ flex: mix(3, 95, 1 - (1 - t) ** 1.7), knee: mix(10, 100, k.lag(.05)), abd: mix(-3.8, -5.5, t), ankle: mix(24, 12, t) })), fit: [['prop', Y], ['torso', backPad, .1]] }),
  gear: S => [box([0, 12.4, -1.65], [1.3, 2.6, .3], 0, X, Y, .16),
    ...both(s => [box([s * 2.4, PAD - .28, 1.1], [.62, .28, 1.75], 0, X, Y, .14), cyl(add(POST(S, s), [0, -.6, 0]), add(POST(S, s), [0, .75, 0]), .16, 6), ...tube([add(POST(S, s), [0, -.6, 0]), [s * 2.35, PAD - .75, POST(S, s)[2]], [s * 2.35, PAD - .75, -2.3]], .16), ...tube([[s * 2.35, PAD - .75, 1.2], [s * 2.35, PAD - 3.6, -2.3]], .14),
      ...tube([[s * 2.35, PAD - .75, -2.3], [s * 2.35, .22, -2.3]], .22), ...tube([[s * 2.35, .22, -3.4], [s * 2.35, .22, 3.2]], .22), box([s * 2.1, 2.2, 1.2], [.5, .1, .7], 6), ...tube([[s * 2.35, 2.05, 1.3], [s * 2.35, 2.05, -2.3]], .14)]),
    ...tube([[-2.35, PAD - .75, -2.3], [2.35, PAD - .75, -2.3]], .2), ...tube([[0, PAD - .75, -2.3], [0, 14.4, -2.3]], .2), ...tube([[-2.35, .22, -3.2], [2.35, .22, -3.2]], .22), cyl([0, 13.4, -2.3], [0, 13.4, -1.9], .14)] })

// ---------- 健腹轮 ----------
// 膝盖不动：大腿往前倒、上身放低，轮子沿地面滚；手臂一直接近伸直，轮子的位置由肩膀算出来
const KNEE = [0, .5, -4.6], WR = .95
move('ab-wheel', { on: 'abs / lats obliques', effort: 'back', cam: [68, 10], ref: 'Ab_Roller', tempo: [2.2, .3, 1.7, .5],
  pose: t => { const lean = mix(6, 66, t), h = mix(48, 73, t), c = mix(68, 84, t), b = { root: overKnee(h, lean, KNEE), hips: [h], arch: mix(-14, -10, t), chest: [c], head: [mix(66, 76, t)], ...legs(() => ({ flex: h - lean, abd: 0, knee: 90 - lean, ankle: 60, toe: -12 })) }
    let z = 4; for (let i = 0; i < 6; i++) { const P = body().solve({ ...b, ...wheelArms(z) }).P.upArmL, x = 1.22; z = P[2] + Math.sqrt(Math.max(.2, 5.93 ** 2 - (P[1] - WR) ** 2 - (P[0] - x) ** 2)) }
    return { ...b, ...wheelArms(z) } },
  gear: S => [mat(-10.8, -2.6, 2.4), ...abWheel(middle(S).o)] })
function wheelArms(z) { return arms(s => ({ hand: [s * .95, WR, z], bar: [-s, 0, 0], pole: [s, -.1, -.5], soft: 8 })) }

// ---------- 仰卧 ----------
const ears = (s, more) => ({ on: 'head', hand: [s * 1.25, 15.75, -.1], bar: [s * .1, .75, -.65], fingers: [-s * .85, .5, -.3], curl: .2, pole: [s, -.3, .15], soft: 60, ...more })
const beside = arms(s => flat(s, [s * 2.4, 0, 1.0], [s * .06, 0, 1], Y, { pole: [s, .15, -.2], soft: 8 }))
move('bicycle-crunch', { on: 'abs obliques / quads~', cam: [52, 20, .95], loop: 3, 
  pose: t => { const w = Math.sin(2 * Math.PI * t), n = s => .5 + .5 * w * s; return { root: [0, 1.2, 0], hips: twisted(-92, w * 3), arch: -12, chest: twisted(-51, w * 46), head: twisted(-42, w * 38), ...arms(s => { const i = Math.max(0, -w * s); return ears(s, { pole: [s * mix(1, .4, i), mix(-.3, -.75, i), mix(.15, 1, i)] }) }),
    ...legs(s => ({ flex: mix(22, 120, n(s)), abd: mix(2, -7, n(s)), knee: mix(8, 116, n(s)), ankle: mix(20, 8, n(s)) })), fit: [['hips', FLOOR, .08]] } },
  gear: () => mat(-7.5, 9.5) })
// 膝盖一直弯着，把骨盆一节一节卷离垫子，肩膀和上背不动
move('reverse-crunch', { on: 'abs / obliques quads~', cam: [64, 12], ref: 'Reverse_Crunch', tempo: [1.2, .5, 2, .4],
  pose: t => hung({ hips: [mix(-90, -128, t)], arch: mix(0, -8, t), chest: [mix(-89, -94, t)], headOn: FLOOR, ...beside, ...legs(s => ({ flex: mix(88, 106, t), knee: 90, ankle: 10, abd: -2 })), fit: [['chest', FLOOR, .08]] }, .95, -4.7),
  gear: () => mat(-9, 6) })
// 上身整个坐起来：骨盆也跟着转，和只抬肩胛的卷腹不同
move('sit-up', { on: 'abs / quads~', cam: [62, 12], ref: 'Sit-Up', tempo: [1.5, .4, 2.1, .4],
  pose: t => { const h = mix(-90, -18, ramp(t, .2, 1) * .8 + t * .2), c = mix(-89, -6, Math.sin(90 * t * Math.PI / 180)); return { root: [0, 1.2, mix(0, .35, t)], hips: [h], arch: -14 * Math.sin(Math.PI * t) - 6 * t, chest: [c], head: [c + 1 + 12 * Math.sin(Math.PI * t) + 6 * t], ...crossed(), ...legs(s => ({ foot: [s * 1.35, ANKLE, 5.7], out: 8, pole: [s * .22, 1, .1] })), fit: [['torso', FLOOR, .08]] } },
  gear: () => mat(-7.6, 7.6) })
// 手脚一起往上，在身体上方碰到，像折刀合起来
move('v-up', { on: 'abs / quads~', cam: [68, 10], ref: 'Jackknife_Sit-Up', tempo: [1.2, .3, 1.8, .4],
  pose: t => ({ root: [0, 1.2, 0], hips: [mix(-90, -50, t)], arch: mix(0, -12, t), chest: [mix(-88, -14, t)], head: [mix(-84, -6, t)], ...arms(s => ({ plane: mix(82, 97, t), elev: mix(177, 106, t), elbow: 7, pron: mix(20, 60, t), curl: .15 })), ...legs(s => ({ flex: mix(4, 100, t), knee: mix(4, 9, t), abd: -4, ankle: mix(28, 22, t) })), fit: [['hips', FLOOR, .08]] }),
  gear: () => mat(-9.5, 9.5) })
move('hollow-hold', { on: 'abs / quads~ obliques', cam: [66, 10], hold: true,
  pose: () => ({ root: [0, 1.2, 0], hips: [-96], arch: -10, chest: [-72], head: [-62], ...arms(s => ({ plane: 84, elev: 171, elbow: 7, pron: 20, curl: .15 })), ...legs(s => ({ flex: 11, knee: 4, abd: -4.2, ankle: 30 })), fit: [['torso', FLOOR, .08]] }),
  gear: () => mat(-9.5, 9.5) })

// ---------- 俯卧、撑地 ----------
move('superman', { on: 'lowBack glutes / hams midBack', cam: [62, 12], ref: 'Superman', tempo: [1.3, .9, 1.7, .5],
  pose: t => ({ root: [0, 1.1, 0], hips: [90], arch: mix(0, 10, t), chest: [mix(87, 74, t)], head: [mix(76, 64, t)], ...arms(s => ({ plane: 60, elev: mix(168, 166, t), elbow: 9, pron: 40, curl: .12 })), ...legs(s => ({ flex: mix(3.6, -10, t), knee: mix(2, 6, t), abd: 4, ankle: 48 })), fit: [['torso', FLOOR, .03]] }),
  gear: () => mat(-10.1, 9.5) })
const TOE = -8.7, FT = toes(0, TOE).foot[2], hi = boardAt(5.38, TOE, 62)
move('mountain-climber', { on: 'abs / quads~ frontDelt~ obliques', keys: 56, cam: [64, 10], loop: 1.3, thumb: .25, ref: 'Mountain_Climbers', still: true,
  pose: t => { const w = s => Math.max(0, Math.sin(2 * Math.PI * t) * s) ** 1.2, b = w(1) + w(-1), up = 4 * b * (1 - b); return hung({ hips: [hi.pitch + 3 + b * 3 + up * 12], chest: [hi.pitch + 1 + b * 2], arch: -b * 5, head: [hi.pitch - 14], ...arms(s => flat(s, [s * 1.85, 0, hi.sh[2] - .35], [-s * .08, 0, 1])), ...legs(s => ({ blend: [{ ...toes(s * 1.05, TOE, 62, { pole: [0, -1, .2] }), soft: 12 }, { flex: 48 + hi.pitch + 6, knee: 136, ankle: 30, abd: 3 }, w(s)], lift: 30 })) }, hi.sh[1], hi.sh[2]) },
  gear: () => mat(-10, 6.6) })
move('plank-shoulder-tap', { on: 'abs obliques / frontDelt~ triceps~', cam: [38, 14], loop: 3.8, thumb: .25, still: true,
  pose: t => { const w = s => { const p = 2 * t - (s > 0 ? 0 : 1); return ramp(p, .08, .45) * (1 - ramp(p, .55, .92)) }, lean = Math.sin(2 * Math.PI * t); return { root: add(hi.root, [-.4 * Math.tanh(3 * lean) / Math.tanh(3), 0, 0]), hips: [hi.pitch], chest: [hi.pitch - 1], head: [hi.pitch - 10], ...arms(s => ({ blend: [flat(s, [s * 1.65, .24 * hop(w(s) / .5), hi.sh[2] - .35], [-s * .08, 0, 1]), { on: 'chest', ...flat(s, [-s * 1.1, 13.6, 1.1], [-s, .5, -.1], [s * .1, .2, 1]), pole: [s, -.6, .3], curl: .12 }, ramp(w(s), .06, 1)], lift: 14 })), ...legs(s => toes(s * 1.5, TOE, 62, { pole: [0, -1, .2] })) } },
  gear: () => mat(-10, 6.6) })

// ---------- 绳索、机器 ----------
/** 绳子两头：从连接环绕过头两侧到手里，绳结始终在拇指那一侧，拉到底也不翻面。 */
const halves = (S, m) => both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], a = add(h.o, mul(h.g, -.5)), b = add(h.o, mul(h.g, .62)); return [cable(m, a, .1, 0), cyl(a, b, .13, 0, .1), ball(b, .24, 6)] })
const T = tower({ z: 5.2, h: 18.6, top: 20.4, arm: 1.2 }), CK = [0, .5, -2.2]
move('cable-crunch', { on: 'abs / obliques', cam: [62, 8], ref: 'Cable_Crunch', tempo: [1.3, .6, 2, .4],
  pose: t => { const h = mix(8, 16, t), lean = mix(-6, -8, t), hd = mix(16, 100, t), b = mix(22, -46, t) + hd; return { root: overKnee(h, lean, CK), hips: [h], arch: mix(0, -44, t), chest: [mix(11, 100, t)], head: [hd], ...arms(s => ({ on: 'head', hand: [s * 1.32, 15.3, .55], bar: [0, -sin(b), -cos(b)], pole: [s * mix(.4, .1, t), mix(-.45, .1, t), 1], soft: 60 })), ...legs(() => ({ flex: h - lean, abd: 3, knee: 90 - lean, ankle: 60, toe: -12 })) } },
  gear: S => { const m = add(middle(S).o, mul(norm(sub(T.pulley, middle(S).o)), 2.7)); return [mat(-8.4, 1.2, 2.4), T.parts, ...T.pull(m, 4), ...halves(S, m)] } })

const seatC = box([0, 4.5, .4], [1.5, .3, 1.7], 0, X, Y, .16), HUB = [0, 6.4, -.3], padC = box([0, 7.7, -1.4], [1.3, 2.3, .28], 0, X, norm([0, 1, -.15]), .16)
const HOLD = s => [s * 2.3, 12.9, 1.1], LEVER = t => mix(-8, 46, t), swing = (p, a) => turn([cyl(p, add(p, Y), .1)], a, HUB, X)[0].a
move('crunch-machine', { on: 'abs / obliques', cam: [52, 8], ref: 'Ab_Crunch_Machine', tempo: [1.3, .6, 2, .4],
  pose: t => { const a = LEVER(t); return { root: [0, 5.8, mix(-.62, -.5, t)], hips: [mix(-9, -2, t)], arch: mix(0, -16, t), chest: [mix(-8, 46, t)], head: [mix(-4, 54, t)], ...arms(s => ({ hand: swing(HOLD(s), a), bar: [0, sin(a - 28), -cos(a - 28)], pole: [s * .45, -.6, .7], soft: 30 })), ...legs(s => ({ foot: [s * 1.2, ANKLE, 4.5], out: 6, pole: [s * .2, 1, .2] })), fit: [['seat', face(seatC), .12]] } },
  gear: (S, t) => { const a = LEVER(t), r = roller(S, { front: 1, k: .72 }); return [seatC, padC, r.part,
    ...turn(both(s => [...tube([[s * 3.1, HUB[1], -.3], [s * 3.1, 12.1, -.9], [s * 2.9, 12.5, -.2], [s * 2.3, 12.52, .39]], .18), cyl([s * 2.3, 12.52, .39], [s * 2.3, 13.28, 1.81], .17, 6), cyl([s * 3.1, HUB[1], -.3], [s * 2.75, HUB[1], -.3], .18)]), a, HUB, X),
    ...both(s => [cyl([s * 2.95, HUB[1], -.3], [s * 3.3, HUB[1], -.3], .42, 2), ...tube([[s * 3.1, HUB[1] - .2, -.3], [s * 3.1, .22, -.3]], .22), ...tube([[s * 3.1, .22, 2.6], [s * 3.1, .22, -4.6]], .22)]),
    ...tube([[-3.1, .22, -.3], [3.1, .22, -.3]], .22), ...tube([[-3.1, .22, -4.4], [3.1, .22, -4.4]], .22), ...tube([[0, 4.1, .2], [0, .22, -.3]], .26), ...tube([[0, 4.1, 0], [0, 4.1, -2.1], [0, 7.7, -2.1], [0, 7.7, -1.7]], .2), ...tube([[0, 4, 1.4], [0, r.c[1], r.c[2]]], .17), stack([0, 0, -4.4], 2.6 * t, { h: 12.5 })] } })
