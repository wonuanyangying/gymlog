// 胸部补充：上斜推胸机、低位绳索夹胸
import { move, arms, legs, both, sit, toes, ANKLE } from '../move.mjs'
import { add, sub, mul, mix, norm, X, Y } from '../math.mjs'
import { inclineBench, cyl, tube, tower, dHandle, stack } from '../gear.mjs'

// 上斜推胸机：靠背放到 60 度，把手从上胸两侧往斜上方推。两根摆臂从头后上方的转轴垂下来，长度不变，绕转轴往前上方摆
const seat = inclineBench({ angle: 60, tilt: 8, y: 4.4, stand: false, long: 7.4 }), F = 3.7, AXLE = [15.79, -4.06], H0 = [10.04, -1.01], H1 = [13.52, 1.84]
const swing = t => { const x = mix(3.05, 2, t), a = mix(...[H0, H1].map(h => Math.atan2(h[0] - AXLE[0], h[1] - AXLE[1])), t), r = Math.sqrt(Math.hypot(H0[0] - AXLE[0], H0[1] - AXLE[1]) ** 2 + (F - 3.05) ** 2 - (F - x) ** 2); return [x, AXLE[0] + r * Math.sin(a), AXLE[1] + r * Math.cos(a)] }
move('incline-chest-press-machine', { on: 'chest / frontDelt triceps', cam: [58, 10], ref: 'Leverage_Incline_Chest_Press',
  pose: t => { const [x, y, z] = swing(t); return { root: [0, 5.6, .3], hips: [-30], arch: 3, chest: [-28], head: [-14], ...arms(s => ({ hand: [s * x, y, z], bar: [-s, 0, 0], pole: [s * .8, -.95, -.2], ext: 10, soft: 10 })), ...sit(4.4, 1.9, 16), fit: [['hips', seat.seat, .12], ['torso', seat.back, .1]] } },
  gear: (S, t) => [seat.parts, tube([[0, 3.6, .2], [0, .2, .2]], .24), tube([[0, .2, 3.4], [0, .2, -5.8]], .22), tube([[-1.9, .2, 3.4], [1.9, .2, 3.4]], .2), stack([0, 0, -6.4], t * 2.4, { h: 12 }), tube([[0, 9.6, -5.2], [0, .2, -5.2]], .22), tube([[-F, AXLE[0], AXLE[1]], [F, AXLE[0], AXLE[1]]], .2), tube([[-F, .2, AXLE[1]], [F, .2, AXLE[1]]], .22),
    ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'].o, P = [s * F, ...AXLE]; return [cyl(add(h, [s * .62, 0, 0]), add(h, [-s * .62, 0, 0]), .16, 6), ...tube([add(h, [s * .62, 0, 0]), P], .19), cyl([s * (F - .3), P[1], P[2]], [s * (F + .3), P[1], P[2]], .42, 2, .06), ...tube([[s * F, .2, P[2]], P], .24), ...tube([[s * F, .2, P[2] - 1.9], [s * F, .2, P[2] + 2.9]], .22)] })] })

// 两侧滑轮在最低处，两手从腰侧沿弧线往上往前合，在胸口上沿前面会合，手肘弯度不变
const wing = both(s => [tower({ x: s * 9.2, z: -1.6, h: 1.4, top: 19.4, face: s * 90 })])
move('low-cable-fly', { on: 'chest / frontDelt', cam: [20, 8, .93], ref: 'Low_Cable_Crossover', tempo: [1.5, 1, 2.6, .4],
  pose: t => { const A = norm([.78, -.62, -.02]), B = norm([.06, -.1, 1]), d = norm(mix(A, B, t)); return { root: [0, 8.74, 0], hips: [3], chest: [mix(4, 1, t)], head: [2], ...arms(s => ({ aim: [s * d[0], d[1], d[2]], fold: [-s * (.35 + .65 * t), .25 + .1 * t, .85 * (1 - t) + .1], elbow: 24, pron: mix(-96, -84, t), reach: mix(-4, 6, t) })), legL: { foot: [.95, ANKLE, 1.3], out: 5 }, legR: toes(-.95, -.4, 24, { out: 6 }), balance: { z: .5 } } },
  gear: S => both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], T = wing[s > 0 ? 0 : 1], to = add(h.o, mul(norm(sub(T.pulley, h.o)), 1.2)); return [T.parts, ...T.pull(to, 6.6), dHandle(h, to)] }) })
