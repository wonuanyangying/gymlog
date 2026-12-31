// 动作的写法和节奏。每个动作写成 pose(t, k)：t 从 0（起始）到 1（到位），k 里有速度、呼吸和“慢半拍”的 t。
import { add, sub, mul, dot, cross, norm, orth, len, sin, cos, clamp, mix, axis, euler, mv, X, Y, Z } from './math.mjs'
import { place, center } from './fit.mjs'
import { body, BONES } from './body.mjs'
import { BALL } from './rig.mjs'
export const MOVES = {}, FRAMES = 30

/**
 * 登记一个动作。
 *   on      发力的肌群，空格隔开；'chest / frontDelt triceps' 斜杠后面是辅助的，颜色浅一些；只有一侧在用力就写 'quads:L glutes:L'；
 *           辅助的只是绷着稳住身体、抱住重物，或者只搭了一点力，名字后面加 ~（'quads glutes / hams~ abs~'）：示范里照样是浅色，“练了哪里”不算它练到
 *   cam     [水平角, 俯角, 放大倍数, 上移, 右移]，后三个可省；镜头会自动把整段动作框进去
 *   effort  'go' 往到位走的时候用力（推、拉、举），'back' 往回走的时候用力（蹲、硬拉往下是放）
 *   tempo   [去, 到位停, 回, 起始停]，单位秒。不写就按 effort 给默认的
 *   loop    周期动作（踏步、绕环）：t 匀速从 0 走到 1，首尾要接得上
 *   hold    静止动作（平板、拉伸）：t 一直是 1，只有呼吸
 *   pose    (t, k) => 姿势，见 rig.mjs；另外可以写 fit、balance，见 fit.mjs
 *   gear    (S, t, k) => 零件列表，S 是解好的姿势，S.grip.L/R 是手里杠的位置和方向
 *   thumb   小图取哪个 t，默认 1
 *   keys    打包时一圈存多少个关键帧，默认 40；动作快、步骤多的写多一点，用 drift.mjs 看差几毫米
 *   belt    人在原地走、地面在动的动作写：t => [左右, 前后]，地面到 t 为止一共挪了多少，check 用它判断脚有没有打滑
 *   snap    蹦跳这类本来就快的动作，check 里“突然转”的界限放宽到多少度，默认 9
 *   wrist   手掌平放撑着的动作，check 里手腕往手背折的界限放宽到多少度，默认 105
 *   ref     对照照片的编号（free-exercise-db）
 */
export function move(id, m) { if (MOVES[id]) throw Error('重复的动作 ' + id); const [on, aid = ''] = m.on.split('/').map(x => x.trim()), list = x => x ? x.split(/ +/) : [], aids = list(aid), bare = x => x.replace('~', ''); MOVES[id] = { id, effort: 'go', ...m, on: list(on), aid: aids.map(bare), brace: aids.filter(x => x.endsWith('~')).map(bare) } }

const TEMPO = { go: [1.25, .45, 1.95, .5], back: [1.85, .25, 1.3, .65] }
/** 起步和收住都柔和，中间最快：人控制重量时的速度就是这样。 */
const ease = x => { x = clamp(x); return clamp(x * x * x * (10 - 15 * x + 6 * x * x)) }
export function clock(m) {
  if (m.loop) { const T = m.loop === true ? 3.4 : m.loop; return { T, at: s => ({ t: ((s / T) % 1 + 1) % 1, v: 1 }) } }
  if (m.hold) { const T = 4.4; return { T, at: () => ({ t: 1, v: 0 }) } }
  const [a, b, c, d] = m.tempo ?? TEMPO[m.effort], T = a + b + c + d
  return { T, at: s0 => { const s = (s0 % T + T) % T, f = x => 30 * x * x * (1 - x) * (1 - x) / 1.875; return s < a ? { t: ease(s / a), v: f(s / a) } : s < a + b ? { t: 1, v: 0 } : s < a + b + c ? { t: ease(1 - (s - a - b) / c), v: -f((s - a - b) / c) } : { t: 0, v: 0 } } }
}

/** 算出一整个循环的每一帧。 */
export function play(m, n = FRAMES) {
  const { T, at } = clock(m), out = []
  for (let i = 0; i < n; i++) {
    const s = i / n * T, { t, v } = at(s), push = m.effort === 'go' ? v : -v
    // 发力呼气，放回吸气
    const breath = m.loop || m.hold ? .5 - .5 * Math.cos(2 * Math.PI * i / n) : m.effort === 'go' ? 1 - at(s - .25).t : at(s - .25).t
    const k = { v, u: i / n, breath, lag: d => at(s - d).t, up: push > 0 }
    const work = m.work ? m.work(t, k) : m.loop || m.hold ? .75 : clamp(.42 + .3 * (m.effort === 'go' ? t : 1 - Math.abs(2 * t - 1) * .5) + .38 * Math.max(0, push))
    out.push({ ...pose(m, t, k), t, k, work, s })
  }
  return out
}
/** 某一刻的姿势和器械。breath 让胸口微微起伏、肩膀微微抬落，人才像活的。 */
export function pose(m, t, k = { v: 0, u: 0, breath: .5, lag: () => t, up: false }) {
  const p = { ...m.pose(t, k) }, b = (k.breath - .5) * (m.still ? 0 : 1)
  if (!p.chest) p.chest = p.hips ?? [0, 0, 0]
  p.chest = [(p.chest[0] ?? 0) - b * 1.1, p.chest[1] ?? 0, p.chest[2] ?? 0]
  for (const s of ['armL','armR']) if (p[s]) p[s] = { ...p[s], shrug: (p[s].shrug ?? 0) + b * 1.6 }
  const S = place(p); S.pose = p; return { S, gear: [m.gear?.(S, t, k) ?? []].flat(9) }
}

/** 自动取景：把整段动作里的人和会动的器械框进方形画面，静止的高架子允许露出去一点。shown 只框住这几帧（小图用）。 */
export function camera(m, frames, shown = frames) {
  const [yaw, pitch, zoom = 1, up = 0, right = 0] = m.cam, a = yaw * Math.PI / 180, b = pitch * Math.PI / 180, back = [Math.sin(a) * Math.cos(b), Math.sin(b), Math.cos(a) * Math.cos(b)], rx = norm(cross(Y, back)), uy = cross(back, rx)
  // 一定要进画面的（人、会动的器械）和尽量进画面的（静止的架子），都是 [点, 半径]
  const must = [], rest = [], ends = g => g.k === 'c' ? [[g.a, g.r], [g.b, g.r]] : [-1, 1].flatMap(i => [-1, 1].flatMap(j => [-1, 1].map(k => [add(add(g.o, mul(g.x, g.h[0] * i)), add(mul(g.y, g.h[1] * j), mul(cross(g.x, g.y), g.h[2] * k))), 0])))
  const same = frames[0].gear.map((g, i) => frames.every(f => f.gear[i] && JSON.stringify(f.gear[i]) === JSON.stringify(g))); let c = [0,0,0]
  for (const f of shown) { const P = f.S.P; for (const n in P) must.push([P[n], /^head/.test(n) ? 0 : .35]); must.push([add(P.head, mv(f.S.R.head, [0, .6, .2])), .98]); c = add(c, mul(mix(P.hips, P.chest, .5), 1 / shown.length)); f.gear.forEach((g, i) => { if (!same[i] && !g.thin && !g.aside) must.push(...ends(g)) }) }
  frames[0].gear.forEach((g, i) => { if (same[i] && g.c < 4) rest.push(...ends(g)) })
  // 近大远小：镜头离多远取决于画面多大，来回算几次就稳定了
  let size = 20
  for (let i = 0; i < 6; i++) {
    const dist = size * 3.2, at = ([p, r]) => { const d = sub(p, c), k = dist / Math.max(dist * .4, dist - dot(d, back)); return [[dot(d, rx) * k, dot(d, uy) * k], r * k] }, lo = [1e9, 1e9], hi = [-1e9, -1e9]
    for (const x of must) { const [q, r] = at(x); for (const j of [0, 1]) { lo[j] = Math.min(lo[j], q[j] - r); hi[j] = Math.max(hi[j], q[j] + r) } }
    // 静止的架子最多把画面撑大 14%
    const L = [...lo], H = [...hi], pad = Math.max(hi[0] - lo[0], hi[1] - lo[1]) * .14
    for (const x of rest) { const [q, r] = at(x); for (const j of [0, 1]) { L[j] = Math.max(lo[j] - pad, Math.min(L[j], q[j] - r)); H[j] = Math.min(hi[j] + pad, Math.max(H[j], q[j] + r)) } }
    size = Math.max(H[0] - L[0], H[1] - L[1]) * 1.07 / zoom; c = add(c, add(mul(rx, (L[0] + H[0]) / 2 - right * size), mul(uy, (L[1] + H[1]) / 2 - up * size)))
  }
  return [yaw, pitch, ...c.map(x => +x.toFixed(2)), +size.toFixed(2)]
}

// ---------- 写动作时常用的小工具 ----------
/** 左右各算一遍：f(1) 左，f(-1) 右。 */
export const arms = f => ({ armL: f(1), armR: f(-1) }), legs = f => ({ legL: f(1), legR: f(-1) }), both = f => [1, -1].flatMap(f)
/** 站着：w 半个脚距，out 外八，z 前后。踝关节高 .71。 */
export const ANKLE = .7
export const stand = (w = 1.35, out = 10, z = 0, more = {}) => legs(s => ({ foot: [s * w, ANKLE, z], out, ...more }))
/** 坐着，脚踩地。 */
export const sit = (z = 4.6, w = 1.7, out = 14) => legs(s => ({ foot: [s * w, ANKLE, z], out, pole: [s * .3, 1, .5] }))
/** 踮着脚（平板、弓步的后脚）：前脚掌踩在 (x, z) 不动，脚跟抬起 heel 度，脚尖朝 +z。 */
export const toes = (x, z, heel = 60, more = {}) => ({ foot: [x, ANKLE, z - BALL[2]], heel, out: 0, ...more })
/** 前脚掌踩在 (x, z) 不动，脚绕着它转：out 外八，heel 抬脚跟。站着转身时用。s 是 1 左 / -1 右。 */
export const onBall = (s, x, z, { out = 0, heel = 0, ...more } = {}) => ({ foot: [x - BALL[2] * sin(s * out), ANKLE, z - BALL[2] * cos(out)], out, heel, ...more })
/** 踮脚以后脚踝在哪。l 是 toes() 或带 heel 的脚。 */
export const ankle = l => l.heel ? add(l.foot, sub(BALL, mv(axis(X, l.heel), BALL))) : l.foot
/** 身体像一块板那样绕着踮起的脚前倾 pitch 度（90 是水平趴着），返回髋的位置。z 是前脚掌的位置。平板、俯卧撑用。 */
export function board(pitch, z, heel = 60) { const at = n => bodyAt(n); return add(ankle(toes(0, z, heel)), mv(euler([pitch]), sub(at('hips'), mix(at('footL'), at('footR'), .5)))) }
/** 同上，但按肩膀离地多高来定前倾多少（手臂伸直撑地约 5.1，小臂撑地约 2.85，俯卧撑到底约 2.1）。返回 { root, pitch, sh }，sh 是左肩的位置，手或手肘照着它放。 */
export function boardAt(h, z, heel = 60) { let lo = 30, hi = 115; const y = p => add(board(p, z, heel), mv(euler([p]), sub(bodyAt('upArmL'), bodyAt('hips'))))[1]; for (let i = 0; i < 30; i++) { const m = (lo + hi) / 2; y(m) > h ? lo = m : hi = m } const root = board(lo, z, heel); return { root, pitch: lo, sh: add(root, mv(euler([lo]), sub(bodyAt('upArmL'), bodyAt('hips')))) } }
/** 手掌平放在一个面上：at 面上的点，to 手指朝哪，n 面的法线（地面朝上，墙朝着人）。撑地、扶墙、按在腿上都用它。 */
export function flat(s, at, to = Z, n = Y, more = {}) { const d = orth(to, n), m = mul(n, -1); return { hand: add(at, mul(n, .12)), bar: s > 0 ? cross(m, d) : cross(d, m), fingers: d, curl: .06, thumbUp: 14, soft: 6, ...more } }
/** 小臂平放在地上撑着（平板、侧平板）：at 是手肘的位置 [x, z]，to 小臂朝哪，up 是大拇指朝哪。 */
export const onElbow = (at, to = Z, up = Y, more = {}) => ({ prop: [at[0], .5, at[1]], fore: norm([to[0], .03, to[2]]), bar: up, curl: .9, ...more })
/** 跪着：小腿平放在地上。p 是髋前倾多少度，lean 大腿往前倒多少度，w 膝盖打开多少。配上 fit: [['shins', FLOOR, .05]]。 */
export const kneel = (p = 0, lean = 0, w = 2, more = {}) => legs(s => ({ flex: p - lean, abd: w, knee: 90 - lean, ankle: 58, toe: 0, ...more }))
/**
 * 压在小腿（或大腿）上的滚筒垫，跟着腿走。k 是沿骨头从上到下的位置，front 1 在前面、-1 在后面，side 只压一条腿时写 'L'。
 * 返回 { c 中心, part 零件 }，机器的摆臂连到 c。
 */
export function roller(S, { bone = 'shin', k = .88, front = 1, r = .42, w = 2.1, skin = .42, side } = {}) {
  const end = { shin: 'foot', thigh: 'shin', upArm: 'foreArm', foreArm: 'hand' }[bone], at = b => side ? S.P[b + side] : mix(S.P[b + 'L'], S.P[b + 'R'], .5), a = at(bone), b = at(end), d = norm(sub(b, a)), n = mul(norm(cross(X, d)), -front), c = add(mix(a, b, k), mul(n, skin + r)), h = side ? w / 2 : w
  return { c, part: { k: 'c', a: add(c, [-h, 0, 0]), b: add(c, [h, 0, 0]), r, c: 0, e: .2 } }
}
/** 身体某个部位在静止站姿里的坐标，例如 bodyAt('upArmL')，写 on 的时候参考。 */
export const bodyAt = n => body().head[BONES.indexOf(n)]
/** 自然垂着的手臂，放松的手。 */
export const RELAX = { elev: 7, plane: 15, elbow: 14, pron: 25, curl: .35 }
/** 两只手中间、两手连线的方向（右手指向左手），双手握一根杠时用。 */
export const middle = S => ({ o: mix(S.grip.L.o, S.grip.R.o, .5), g: norm(sub(S.grip.L.o, S.grip.R.o)) })
export { place, center }
