// 好几个动作文件都用得到的算法：握点怎么走、躯干该倾多少、机器的配重。
import { arms, legs, both, flat, bodyAt } from './move.mjs'
import { body } from './body.mjs'
import { add, sub, mul, mv, euler, cross, dot, orth, norm, len, between, deg, sin, cos, clamp, ramp, X, Y, Z } from './math.mjs'
import { barbell, box } from './gear.mjs'

/** 大臂朝 dir、手肘往 q 那边弯时，上臂要外旋多少（按左臂算，右臂自动镜像）。配合手臂的 dir、rot 用。 */
export function rotFor(dir, q) { const d = norm(dir), f = mv(between([0, -1, 0], d), Z), w = orth(q, d); return -deg(Math.atan2(dot(cross(f, w), d), dot(f, w))) }
/** 躯干前倾 p 度时，要让站直时的点 q 正好落在 at，髋应该在哪。绕着凳边、地面转的动作用。 */
export const pivot = (at, q, p) => sub(at, mv(euler([p]), sub(q, bodyAt('hips'))))
/** 从地上拉起一根杠时躯干该前倾多少：h 杠的高度，hip 髋的高度，reach 肩膀到握点的竖直距离（手臂伸直）。 */
export const pullAngle = (h, hip, reach = 5.86) => deg(Math.acos(clamp((h + reach - hip) / 4.66, -1, 1))) - 8.6
/** 两手垂在身侧，方向按地面算，不跟着躯干前倾。 */
export const hang = (more = {}) => arms(() => ({ world: true, dir: [.16, -1, .03], elbow: 8, pron: 8, curl: .4, ...more }))
/** 躯干后仰 lean 度靠着时，“竖直向上”在胸口坐标里的方向。哑铃要直上直下时用。 */
export const upIn = lean => [0, cos(lean), sin(lean)]
/** 弯举、臂屈伸用的短杠铃。 */
export const shortBar = (o, r = 1.05) => barbell(o, X, { half: 6, inner: 4.3, plates: [[r, .4]] })

/** 脚底整个贴住踏板、脚尖朝外 out 度，写进 footRot。n 是踏板朝人那面的方向（没有左右分量）。直接写 [前倾, 左转] 的话，踏板越陡，脚尖越转不出去，还会朝里。 */
export const sole = (n, out, s) => { const z = add(mul([0, -n[2], n[1]], cos(out)), [s * sin(out), 0, 0]), x = cross(n, z); return [-deg(Math.asin(clamp(z[1], -1, 1))), deg(Math.atan2(z[0], z[2])), -deg(Math.atan2(x[1], n[1]))] }

// ---------- 撑在地上、转身 ----------
/** 躯干前倾 pitch 度时，绕着脊柱（不是竖轴）向左转 turn 度。返回 hips、chest、head 能直接用的 [前倾, 左转, 左倒]。俯身、仰卧时转胸口都用它。 */
export const twisted = (pitch, t) => { const s = sin(pitch), c = cos(pitch), S = sin(t), C = cos(t); return [deg(Math.asin(clamp(s * C, -1, 1))), deg(Math.atan2(S, c * C)), -deg(Math.atan2(s * S, c))] }
/** 挪动髋的位置，让某块骨头（例如 'upArmR' 右肩）正好落在 to。p 是整个姿势。 */
export const pin = (p, bone, to) => { let root = p.root ?? [0, 5, 0]; for (let i = 0; i < 8; i++) { const d = sub(to, body().solve({ ...p, root }).P[bone]); root = add(root, d); if (len(d) < 1e-3) break } return { ...p, root } }
const A1 = len(sub(bodyAt('foreArmL'), bodyAt('upArmL'))), A2 = len(sub(bodyAt('handL'), bodyAt('foreArmL'))), K1 = len(sub(bodyAt('shinL'), bodyAt('thighL'))), HIP = sub(bodyAt('thighL'), bodyAt('hips')), wrist = {}
/** 手掌平放在 at、手肘只弯 bend 度时肩膀该在哪。sh 是肩膀的 [左右, 前后]。手在肩膀正下方时肩高约 5.4，低 1 厘米手肘就多弯十几度，所以要算。 */
export function overHand(s, at, sh, bend = 9) {
  const w = wrist[s] ??= sub(body().solve({ root: [0, 5.2, -4.7], hips: [80], chest: [80], ['arm' + (s > 0 ? 'L' : 'R')]: flat(s, [s * 1.8, 0, 0]) }).P[s > 0 ? 'handL' : 'handR'], [s * 1.8, 0, 0]), x = sh[0] - at[0] - w[0], z = sh[1] - at[2] - w[2]
  return [sh[0], at[1] + w[1] + Math.sqrt(Math.max(0, A1 * A1 + A2 * A2 + 2 * A1 * A2 * cos(bend) - x * x - z * z)), sh[1]]
}
/** 跪撑：膝盖固定在 knee [左右, 高, 前后]，骨盆前倾 p、大腿往前倒 lean 度时髋在哪。 */
export const overKnee = (p, lean, knee) => { const o = mv(euler([p]), HIP); return [0, knee[1] + K1 * cos(lean) - o[1], knee[2] + K1 * sin(lean) - o[2]] }
/** 四点跪撑：手（arms）和膝盖都不滑，手臂伸直。给骨盆、胸口的角度，自动微调整体倾斜，让肩膀停在 at [高, 前后]。返回躯干、手、腿；抬起一条腿就在后面再写 legR: { blend: [P.legR, 伸直的, t] }。 */
export function fourPoint({ hips, chest, arch = 0, arms: a, knee = [0, .55, -4.1], at = [5.4, .95] }) {
  let d = -8, l = 4; const f = (d, l) => { const P = body().solve({ root: overKnee(hips + d, l, knee), hips: [hips + d], chest: [chest + d], arch, ...a }).P, y = (P.upArmL[1] + P.upArmR[1]) / 2, z = (P.upArmL[2] + P.upArmR[2]) / 2; return [y - at[0], z - at[1]] }
  for (let i = 0; i < 7; i++) { const p = f(d, l); if (Math.hypot(...p) < 1e-4) break; const q = f(d + .5, l), r = f(d, l + .5), J = [(q[0] - p[0]) * 2, (r[0] - p[0]) * 2, (q[1] - p[1]) * 2, (r[1] - p[1]) * 2], D = J[0] * J[3] - J[1] * J[2]; d -= (p[0] * J[3] - p[1] * J[1]) / D; l -= (p[1] * J[0] - p[0] * J[2]) / D }
  return { root: overKnee(hips + d, l, knee), hips: [hips + d], chest: [chest + d], arch, ...a, ...legs(() => ({ flex: hips + d - l, abd: 2, knee: 90 - l, ankle: 58, toe: 0 })) }
}
/** 几个关键时刻之间平滑过渡：keys(t, [[0, 甲], [.4, 乙], [1, 丙]])，数和向量都行。相邻两项差太大会突然加速，多插一两项。 */
export function keys(t, K) {
  let i = 0; while (i < K.length - 2 && t > K[i + 1][0]) i++
  const v = Array.isArray(K[0][1]) ? K.map(k => k[1]) : K.map(k => [k[1]]), T = K.map(k => k[0]), h = T[i + 1] - T[i], x = clamp((t - T[i]) / h), rate = (j, n) => (v[j + 1][n] - v[j][n]) / (T[j + 1] - T[j])
  // 每个关键时刻的速度取两边的调和平均，方向相反就停一下，不会冲过头
  const m = (j, n) => { if (j === 0 || j === K.length - 1) return 0; const a = rate(j - 1, n), b = rate(j, n); return a * b <= 0 ? 0 : 2 * a * b / (a + b) }, x2 = x * x, x3 = x2 * x
  const out = v[i].map((a, n) => a * (2 * x3 - 3 * x2 + 1) + m(i, n) * h * (x3 - 2 * x2 + x) + v[i + 1][n] * (3 * x2 - 2 * x3) + m(i + 1, n) * h * (x3 - x2)); return Array.isArray(K[0][1]) ? out : out[0]
}
/** 肩膀水平打开、合拢这类弧线：大臂在 a 方向（0 正侧面，90 正前方），手肘往合拢的方向微弯。up 大臂抬高多少度。返回 { dir, rot }，按胸口坐标。 */
export const hug = (a, up = 0) => { const d = [cos(a) * cos(up), sin(up), sin(a) * cos(up)]; return { dir: d, rot: rotFor(d, [-sin(a), 0, cos(a)]) } }
/** 两手交叉抱在胸前，手掌贴着对侧胸口。 */
export const crossed = () => arms(s => ({ on: 'chest', ...flat(s, s > 0 ? [-1.05, 13.5, 1.1] : [1.05, 12.8, 1.2], [-s, .35, -.45], s > 0 ? [-.35, .35, .85] : [.4, 0, 1]), pole: [s, .1, .2], curl: .1 }))

// ---------- 会动的地面 ----------
/**
 * 人在原地走、地面往后退：深色跑道不动，上面的横线跟着脚退，到头就沉下去。
 * L 半圈里地面退多远，d(x) 从半圈开始到 x（0 到 .5）退了多少（不匀速时写），per 每个 L 里画几条线。
 * 每条横线由两块接力：一块走完半圈沉到跑道里，另一块正好在同一个地方浮上来，所以首尾接得上。
 */
export const lane = (t, { L, d = x => 2 * x * L, per = 1, half = 8.4, w = 2.6 }) => { const gap = L / per, from = Math.ceil((.2 - half) / gap), to = Math.floor((half - .2 + L) / gap); return [box([0, .02, 0], [w, .02, half], 4), ...Array.from({ length: to - from + 1 }, (_, n) => from + n).flatMap(i => [0, 1].map(h => { const q = ((t - h / 2 + .1) % 1 + 1) % 1 - .1, on = q <= .54, x = on ? q : .54 - .6 * (q - .54) / .36, z = clamp(i * gap - d(x), .2 - half, half - .2), e = on ? Math.min(ramp(q, -.06, -.01), 1 - ramp(q, .5, .54), clamp((half - .3 - Math.abs(z)) / .5)) : 0; return { ...box([0, .012 + .022 * e, z], [w - .3, .012, .06], 1, X, Y, .01), aside: 1 } }))] }
