// 蝴蝶机、绳索夹胸、猫牛式、最伟大拉伸、单臂划船、坐姿髋外展
import { move, arms, legs, both, sit, stand, toes, flat, ANKLE, middle } from '../move.mjs'
import { FLOOR } from '../fit.mjs'
import { hug, fourPoint, twisted, pin, overHand, keys } from '../lib.mjs'
import { add, sub, mul, mix, sin, cos, norm, ramp, X, Y, Z } from '../math.mjs'
import { flatBench, inclineBench, dumbbell, dHandle, cyl, box, tube, tower, stack, mat, rod } from '../gear.mjs'

// 手肘弯度锁住，两边大臂像抱人一样合拢；把手挂在头顶两根转臂上，跟着手走
const ps = inclineBench({ angle: 84, stand: false, long: 7.4, y: 4.45 })
move('pec-deck', { on: 'chest / frontDelt', cam: [32, 12], ref: 'Butterfly', tempo: [1.5, 1, 2.6, .4],
  pose: t => ({ root: [0, 5.2, -.97], hips: [-6], chest: [mix(-6, -4, t)], head: [0], ...arms(() => ({ ...hug(mix(6, 84, t), -5), elbow: 27, pron: -90, reach: mix(-4, 5, t) })), ...sit(4, 1.9), fit: [['seat', ps.seat, .12], ['torso', ps.back, .1]] }),
  gear: (S, t) => [ps.parts, tube([[0, 3.7, .2], [0, .2, .2]], .24), tube([[0, .2, 2], [0, .2, -5]], .22), tube([[-2, .2, 2], [2, .2, 2]], .2), stack([0, 0, -5.4], t * 1.9, { h: 15.4 }), tube([[0, 15.4, -5.4], [0, 15.4, -.6]], .24), tube([[-1.75, 15.4, -.6], [1.75, 15.4, -.6]], .24),
    ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'].o, P = [s * 1.75, 14.9, -.6]; return [cyl(add(P, [0, -.2, 0]), add(P, [0, .6, 0]), .4, 2), ...rod(P, [h[0], 14.9, h[2]], 5.85, .15), ...tube([[h[0], 14.9, h[2]], add(h, [0, -.72, 0])], .15), cyl(add(h, [0, -.7, 0]), add(h, [0, .7, 0]), .17, 6)] })] })

// 上身微微前倾，两手从身体两侧沿弧线划到小腹前会合，手肘弯度不变
const wing = both(s => [tower({ x: s * 10.4, z: -1.4, h: 17.6, top: 19.6, face: s * 90 })])
move('cable-crossover', { on: 'chest / frontDelt', cam: [18, 8, .87], ref: 'Cable_Crossover', tempo: [1.5, 1, 2.6, .4],
  pose: t => { const A = norm([1, -.02, .06]), B = norm([.12, -.8, .72]), d = norm(mix(A, B, t)); return { root: [0, 8.72, 0], hips: [9], chest: [13], head: [5], ...arms(s => ({ aim: [s * d[0], d[1], d[2]], fold: [-s * (.4 + .6 * t), -.35 * (1 - t), .9 * (1 - t) + .25], elbow: 26, pron: mix(-78, -62, t), reach: mix(-4, 5, t) })), legL: { foot: [.95, ANKLE, 1.35], out: 5 }, legR: toes(-.95, -.35, 26, { out: 6 }), balance: { z: .55 } } },
  gear: S => both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], T = wing[s > 0 ? 0 : 1], to = add(h.o, mul(norm(sub(T.pulley, h.o)), 2)); return [T.parts, ...T.pull(to, 3.9), dHandle(h, to)] }) })

// 手臂一直是直的，手和膝盖钉在垫子上：先塌腰抬头，再从屁股开始一节一节往上拱
move('cat-cow', { on: 'lowBack abs / traps', cam: [68, 11], ref: 'Cat_Stretch', tempo: [2.8, 1, 2.8, .4], still: true,
  pose: (t, k) => { const c = k.lag(.18), h = k.lag(.4); return { ...fourPoint({ hips: mix(108, 46, t), chest: mix(70, 110, c), arch: mix(8, -26, c), arms: arms(s => ({ ...flat(s, [s * 1.75, 0, 1]), pole: [s * .35, .1, -1], soft: 7, reach: mix(-4, 14, c) })) }), head: [mix(26, 140, h)] } },
  gear: () => mat(-10.6, 3.4) })

// 弓步撑地，胸口往前腿那边打开，手指天花板。右手和两只脚全程不动
const RIGHT = [-1.55, 0, 0], LEFT = [.6, 0, 0]
move('greatest-stretch', { on: 'quads:R obliques / glutes hams:L chest', keys: 64, cam: [62, 12], ref: 'Worlds_Greatest_Stretch', tempo: [3, 1.6, 2.6, .5], still: true,
  pose: (t, k) => { const h = k.lag(.15), open = { aim: keys(t, [[0, [-.1, -1, .1]], [.36, [.42, -.55, .75]], [.6, [.78, .12, .62]], [.82, [.62, .78, .2]], [1, [.12, .99, -.05]]]), fold: keys(t, [[0, [-.6, 0, .8]], [.36, [-.9, -.2, .4]], [.6, [-.25, -.15, .95]], [.82, [-.4, .3, .85]], [1, [-.5, .05, .85]]]), elbow: keys(t, [[0, 10], [.36, 30], [.6, 26], [.82, 18], [1, 8]]), pron: mix(50, -28, t), ext: 0, curl: mix(.3, .1, t) }
    return pin({ hips: twisted(mix(39, 38, t), mix(0, 14, t)), chest: twisted(mix(84, 58, t), mix(0, 66, t)), head: twisted(mix(64, 60, h), mix(0, 140, h)), armR: { ...flat(-1, RIGHT), pole: [-.6, .1, -1], soft: 7 }, armL: { blend: [{ ...flat(1, LEFT), pole: [.8, .1, -1], soft: 7 }, open, ramp(t, 0, .5)], lift: 26 },
      legL: { foot: [2.5, ANKLE, -.25], out: 18, pole: [.25, 1, .4] }, legR: toes(-1.5, -11.72, 56, { pole: [0, -.5, .6], soft: 6 }) }, 'upArmR', overHand(-1, RIGHT, [mix(-2.3, -1.45, t), mix(-.12, -.02, t) - .1 * sin(180 * t)], 10)) },
  gear: () => mat(-13.4, 2.6, 3.5) })

// 同侧手和膝盖撑在凳上，手肘贴着身体往胯的方向拉，小臂始终竖直
const rb = flatBench({ y: 3.65, z0: -4, z1: 7.2, x: -1.05 }), HAND = [-1.7, 3.65, 5.0]
move('one-arm-db-row', { on: 'lats:L / midBack:L rearDelt:L biceps:L', cam: [66, 13], ref: 'One-Arm_Dumbbell_Row',
  pose: (t, k) => { const e = mix(3, 97, t), p = 76.5; return pin({ hips: [p], chest: [p, 0, mix(1, -2, t)], head: [p - 14], armR: { ...flat(-1, HAND), pole: [-.4, .1, -1], soft: 7 },
      armL: { aim: [mix(.02, .4, t), -cos(e), -sin(e)], fold: [0, -1, .25 * (1 - t)], elbow: mix(7, 91, t), pron: mix(-14, -8, t), reach: mix(8, -10, ramp(t, 0, .8)) }, legR: { flex: 82.5, abd: 1, knee: 95, ankle: 60, toe: -10 }, legL: { foot: [2.4, ANKLE, -2.0], out: 10, pole: [.15, 0, 1] } }, 'upArmR', overHand(-1, HAND, [-1.75, 4.95], 8)) },
  gear: S => [rb.parts, dumbbell(S.grip.L.o, S.grip.L.g, .56)] })

// 坐直，膝盖外侧顶着侧垫往两边打开；侧垫装在髋关节正下方的转轴上
const hs = inclineBench({ angle: 77, stand: false, long: 7.2, y: 4.6 })
move('hip-abduction', { on: 'glutes', cam: [34, 17], ref: 'Thigh_Abductor', tempo: [1.4, 1, 2.6, .4],
  pose: t => ({ root: [0, 5.4, -1.1], hips: [-13], chest: [-11], head: [-2], ...arms(s => ({ hand: [s * 2.45, 4.9, -.2], bar: [0, .12, 1], pole: [s * .5, .1, -1], soft: 12 })), ...legs(() => ({ flex: 78, abd: mix(-2, 34, t), knee: 86, ankle: 2 })), fit: [['seat', hs.seat, .12], ['torso', hs.back, .1]] }),
  gear: (S, t) => [hs.parts, tube([[0, 3.8, .2], [0, .2, .2]], .24), tube([[0, .2, 2.4], [0, .2, -5]], .22), tube([[-1.9, .2, 2.4], [1.9, .2, 2.4]], .2), stack([0, 0, -5.6], t * 1.9, { h: 13 }),
    ...both(s => { const n = s > 0 ? 'L' : 'R', hip = S.P['thigh' + n], kn = S.P['shin' + n], ft = S.P['foot' + n], u = norm([kn[0] - hip[0], 0, kn[2] - hip[2]]), out = [s * u[2], 0, -s * u[0]], pad = add(add(kn, mul(out, .78)), mul(u, -.35)), P = [hip[0], 3.2, hip[2]], arm = [pad[0] + out[0] * .3, 3.2, pad[2] + out[2] * .3]; return [cyl(add(P, [0, -.35, 0]), add(P, [0, .45, 0]), .38, 2), ...tube([P, add(P, mul(out, 1.3)), arm, [arm[0], pad[1], arm[2]]], .18), box(pad, [.24, .8, 1.15], 0, out, Y, .16), ...tube([arm, add([ft[0], .62, ft[2]], mul(out, .6))], .15), box([ft[0], .55, ft[2]].map((x, i) => x + u[i] * .75), [.72, .09, 1.3], 2, out, Y, .06),
      cyl([s * 2.45, 4.82, -.85], [s * 2.45, 4.98, .45], .16, 6), ...tube([[s * 2.45, 4.84, -.7], [s * 2.2, 3.7, -.9], [0, 3.7, -.9]], .15)] })] })
