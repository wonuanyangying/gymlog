// 手臂：弯举、下压、过头和仰卧臂屈伸、凳上臂屈伸、手臂绕环
import { move, arms, legs, both, stand, middle, ANKLE, flat } from '../move.mjs'
import { rotFor, shortBar } from '../lib.mjs'
import { add, sub, mul, mix, norm, sin, cos, X, Y } from '../math.mjs'
import { flatBench, dumbbells, dumbbell, cyl, tower, rope, turn, shift } from '../gear.mjs'

// 大臂贴着身体不动、只弯手肘时握点在哪（写 on: 'chest'，跟着上身走）。arm 大臂往前多少度，bend 手肘弯多少度，palm 是杠偏在手心那一侧多少：反握 .42，正握 -.32
const grip = (s, x, arm, bend, palm) => { const b = arm + bend; return { on: 'chest', hand: [s * x, 13.42 - 2.46 * cos(arm) - 3.48 * cos(b) + palm * sin(b), .16 + 2.46 * sin(arm) + 3.48 * sin(b) + palm * cos(b)] } }

// 掌心一直相对，哑铃竖着起来
move('hammer-curl', { on: 'biceps / forearm', cam: [40, 8], ref: 'Hammer_Curls',
  pose: t => ({ hips: [0], chest: [mix(1, -2, t)], ...arms(s => ({ elev: mix(9, 10.5, t), plane: mix(20, 58, t), rot: mix(0, 10, t), elbow: mix(10, 126, t), pron: mix(2, -4, t), dev: mix(0, 5, t) })), ...stand(1.2), balance: { z: .45 } }),
  gear: S => dumbbells(S) })

// 手肘停在肋骨两侧，杠从大腿前沿弧线卷到上胸前，离肩一拳
move('barbell-curl', { on: 'biceps / forearm', cam: [40, 8], ref: 'Barbell_Curl',
  pose: t => { const arm = mix(3, 8, t); return { hips: [0], chest: [mix(1, -1.5, t)], ...arms(s => ({ ...grip(s, 1.95, arm, mix(11, 133, t), .42), bar: [s, 0, 0], pole: [s * mix(.12, -.02, t), -1, -.35], ext: mix(0, -6, t) })), ...stand(1.35), balance: { z: .4, loads: S => [[middle(S).o, 5]] } } },
  gear: S => shortBar(middle(S).o) })

// 面对低位滑轮，绳子一直绷直
const low = tower({ z: 7.2, h: 1.5, top: 20 })
move('cable-curl', { on: 'biceps / forearm', cam: [64, 8], ref: 'Standing_Biceps_Cable_Curl',
  pose: t => { const arm = mix(9, 16, t); return { hips: [-1], chest: [mix(-1, -2.5, t)], ...arms(s => ({ ...grip(s, 1.65, arm, mix(9, 117, t), .42), bar: [s, 0, 0], pole: [s * .1, -1, -.35], ext: mix(2, -6, t) })), ...stand(1.25), balance: { z: .35, loads: S => [[add(middle(S).o, [0, 0, 1]), 6]] } } },
  gear: S => { const m = middle(S).o; return [low.parts, low.pull(add(m, [0, -.12, .1]), 5.6), cyl([-2.5, m[1], m[2]], [2.5, m[1], m[2]], .15, 3), cyl(add(m, [0, -.3, .22]), add(m, [0, .02, 0]), .1, 2)] } })

// 手肘贴在腰两侧，只有前臂往下压；快到底时两手往两边分开
const high = tower({ z: 6.2, h: 17.6, top: 20 })
move('cable-pushdown', { on: 'triceps / forearm abs~', cam: [58, 8], ref: 'Triceps_Pushdown_-_Rope_Attachment',
  pose: t => ({ hips: [7], chest: [10], head: [6], ...arms(s => ({ elev: mix(14, 16, t), plane: mix(66, 86, t), rot: mix(-13, -6, t), elbow: mix(106, 10, t), pron: mix(4, 24, t ** 3), dev: mix(4, -6, t) })), ...stand(1.2), balance: { z: .55 } }),
  gear: S => { const k = add(middle(S).o, [0, 1.25, .55]); const top = add(high.pulley, [0, -.3, 0]), d = norm(sub(top, middle(S).o)), knot = add(middle(S).o, mul(d, 1.75)); return [high.parts, high.pull(knot, 3.2), rope(S, knot)] } })

// 大臂贴着耳朵不动，哑铃从脑后正中间上下。两只手掌朝上，从下面托住上面那片铃片的内侧，哑铃靠自己的重量竖直垂着
const cup = t => { const a = mix(112, 18.6, t), r = mix(3.3, 3.38, t); return [0, 16.2 + r * cos(a), .5 - r * sin(a)] }
move('overhead-triceps-extension', { on: 'triceps / frontDelt~ sideDelt~ abs~', cam: [118, 8], ref: 'Standing_Dumbbell_Triceps_Extension',
  pose: t => ({ hips: [1], chest: [mix(-2, 0, t)], head: [mix(4, 2, t)], ...arms(s => ({ on: 'chest', ...flat(s, add(cup(t), [s * .42, 0, .1]), [-s * .45, 0, -1], [0, -1, 0]), pole: [s * .34, 1, .5], soft: 7 })), ...stand(1.6, 14), balance: { z: .12, loads: S => [[S.grip.L.o, 8]] } }),
  gear: S => dumbbell(add(middle(S).o, [0, -.5, -.1]), Y, .6) })

// 躺着，大臂朝天花板、略向头顶斜，只有前臂画弧，杠落到额头上方
const bench = flatBench({ z0: -8.4, z1: 2.2 })
move('skull-crusher', { on: 'triceps / forearm frontDelt~', effort: 'back', cam: [70, 14], ref: 'EZ-Bar_Skullcrusher',
  pose: t => { const arm = mix(8, 13, t), a = arm + mix(9, 100, t); return { root: [0, 5.3, .2], hips: [-90], arch: 5, chest: [-88], headOn: bench.top,
    ...arms(s => ({ on: 'chest', hand: [s * 1.35, 13.42 + 2.46 * sin(arm) + 3.46 * sin(a) - .32 * cos(a), .4 + 2.46 * cos(arm) + 3.46 * cos(a) + .32 * sin(a) + .05 * (1 - t) ** 3], bar: [-s, 0, 0], pole: [s * .16, -.45, 1], ext: 4, soft: 7 })),
    ...legs(s => ({ foot: [s * 2.1, ANKLE, 4.4], out: 20, pole: [s * .5, 1, .3] })), fit: [['torso', bench.top, .1]] } },
  gear: S => [bench.parts, shortBar(middle(S).o)] })

// 双手撑在身后的凳边，身体擦着凳边竖直上下，手肘朝正后方
const seat = flatBench({ y: 4.35, z0: -4.6, z1: 4.6 }), back = shift(turn(seat.parts, 90), [0, 0, -2.6])
move('bench-dip', { on: 'triceps / frontDelt chest', effort: 'back', cam: [58, 9], ref: 'Bench_Dips', wrist: 115,
  pose: t => ({ root: [0, mix(4.53, 2.58, t), mix(-.55, -.7, t)], hips: [mix(-4, -7, t)], chest: [mix(-2, 5, t)], head: [mix(0, 2, t)],
    ...arms(s => ({ ...flat(s, [s * 2.15, 4.35, -1.75], [s * .12, 0, 1]), curl: .3, pole: [s * .16, .1, -1], soft: 5 })), ...legs(s => ({ foot: [s * .95, .74, 7.1], footRot: [-34, s * 5, 0], pole: [0, 1, .3], soft: 8 })) }),
  gear: () => back })

// 手臂伸直画大圈：从身前抬过头顶，再从身体两侧偏后落下
move('arm-circle', { on: 'frontDelt sideDelt rearDelt / traps', cam: [52, 8], loop: 2.8, thumb: .3, ref: 'Arm_Circles', work: () => .7,
  pose: t => { const a = 360 * t, e = 90 - 86 * cos(a), w = sin(a), side = .5 + .5 * Math.tanh(w * 2.6), pl = mix(-18, 86, side), dir = [sin(e) * cos(pl) + .04, -cos(e), sin(e) * sin(pl)];
    // 手肘朝哪边弯：垂着时朝前，举在前面和侧面时朝上，过头顶时朝里
    const u = (1 - cos(a)) / 2, q = [-1.1 * u * u, 1.2 * sin(e) * (1 - u * .4), .9 * (1 - u)], r = rotFor(dir, q)
    return { hips: [0], chest: [-3 * u], ...arms(() => ({ dir, rot: r, elbow: 7, pron: mix(12, -6, u), curl: .2 })), ...stand(1.7, 12), balance: { z: .45 } } } })
