// 他健身房热身区的两样东西：墙边的木头斜板、架子下层的软药球
import { move, arms, legs, both, stand, flat, middle, bodyAt, ANKLE } from '../move.mjs'
import { sole } from '../lib.mjs'
import { add, sub, mul, mix, mv, euler, norm, sin, cos, X, Y, Z } from '../math.mjs'
import { box, cyl, wall, medball } from '../gear.mjs'

// 斜板：宽 42、深 36 厘米，斜 20 度，低的那头高三四厘米；木框上面并排两块黑垫子，高的那头有一条挡边。
// 和别的扶墙动作一样，人朝 -z，墙在 z 负的一边。on 是板面上的点：左右、往高处走多远、离板面多高
const SLOPE = 20, N = [0, cos(SLOPE), sin(SLOPE)], on = (x, u, n = 0) => add([x, .98 + u * sin(SLOPE), -u * cos(SLOPE)], mul(N, n))
const slab = (x, u, n, w, h, l, c, e) => box(on(x, u, n), [w, h, l], c, X, N, e)
// 面板下面是实心的：四块木头一块比一块短、一块比一块高，上沿都藏在面板里，从侧面看就是一整块楔形
const BOARD = [slab(0, 0, -.19, 2.1, .165, 1.8, 7, .04), ...both(s => slab(s * 1.03, -.04, -.03, .9, .03, 1.62, 0, .02)), slab(0, 1.73, .1, 2.1, .18, .07, 7, .03), ...[[1.58, .33], [.76, .63], [-.06, .93], [-.88, 1.23]].map(([z, h]) => box([0, h / 2, (z - 1.72) / 2], [2.05, h / 2, (z + 1.72) / 2], 7, X, Y, 0))]
// 腿伸直（只留 4 度），从脚踝往墙那边倒 8 度；上身倒得比腿少一点，胯就在肩膀和脚踝连线的前面一点，不会撅屁股。
// 人往前倒，手臂也要有地方，所以板子离墙 40 厘米左右，不能顶着墙放
const LEAN = 8, WALL = -6.1, step = s => add(on(-s * 1.05, -.5), mul(N, ANKLE - .02)), hip = add(step(1), mul([0, cos(LEAN), -sin(LEAN)], 8.29))
move('slant-calf', { on: 'calves', cam: [-74, 9], hold: true, still: true,
  pose: () => ({ root: [0, ...sub(hip, mv(euler([1, 180]), sub(bodyAt('thighL'), bodyAt('hips')))).slice(1)], hips: [1, 180], chest: [2, 180], head: [3, 180],
    ...arms(s => ({ ...flat(s, [-s * 1.8, 14, WALL], Y, Z), pole: [-s * .4, -1, 0], soft: 10 })),
    // sole 按人朝 +z 算，人转过去了，脚也跟着转半圈
    ...legs(s => { const [p, y, r] = sole([0, cos(SLOPE), -sin(SLOPE)], 3, s); return { foot: step(s), footRot: [p, y + 180, r], turn: 180, soft: 4 } }) }),
  gear: () => [BOARD, wall(WALL - .1, 4.6, 8.8)] })

// 软药球直径 33 厘米：两手从左右偏下托住，球贴着胸口，跟着胸口一起动；到底停 2 秒。
// 这么大的球，一个零件转到侧面看边上有棱角，叠上两个朝别的方向的就圆了；三圈缝线让人看得出是皮面软球
const R = 1.65, SEAMS = [[1, .35, .2], [-.35, 1, .1], [-.2, -.1, 1]], disc = (o, u, r, w, c, e) => cyl(sub(o, mul(u, w)), add(o, mul(u, w)), r, c, e)
move('ball-squat', { on: 'quads glutes / adductors midBack~ biceps~', effort: 'back', cam: [42, 9], ref: 'Goblet_Squat', tempo: [2.5, 2, 1.6, .6],
  pose: t => ({ root: [0, mix(8.78, 4.45, t), 0], hips: [mix(1, 33, t)], chest: [mix(-1, 20, t)], head: [mix(0, 3, t)],
    ...arms(s => ({ on: 'chest', hand: [0, 12.95, 2.95], r: R, bar: [s * .42, 1, -.25], fingers: [-s * .1, .3, 1], pole: [s * .1, -1, 0], soft: 30, thumbUp: -8 })), ...stand(2.1, 21), balance: { z: .42, loads: S => [[middle(S).o, 4]] } }),
  gear: S => { const o = middle(S).o; return [medball(o, R), ...[42, 132].map(a => disc(o, [sin(a), 0, cos(a)], R, R, 6, R)), ...SEAMS.map(u => disc(o, mv(S.R.chest, norm(u)), R + .012, .035, 0, .01))] } })
