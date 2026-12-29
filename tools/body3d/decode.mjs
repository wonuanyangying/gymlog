// 读打包好的动作，按时间取姿势。算法和 app 里的 Body3D.kt 一样，用来在电脑上验证打包没有走样。
import { body, BONES } from './body.mjs'
import { PARENTS } from './rig.mjs'
import { add, sub, mul, cross, norm, dot, qmul, fromQ } from './math.mjs'
export function open(buf) {
  const n = buf.readUInt32LE(0), head = JSON.parse(buf.subarray(4, 4 + n)), at = 4 + n + (4 - n % 4) % 4, nums = new Int16Array(buf.buffer.slice(buf.byteOffset + at, buf.byteOffset + buf.length)); return { ...head, nums }
}
const wrap = (i, n) => (i % n + n) % n
/** 相邻四帧的三次插值。中间两帧之间平着走时不会冲过头。 */
export function cubic(a, b, c, d, f) {
  let m = (c - a) / 2, k = (d - b) / 2; const s = c - b
  if ((b - a) * s <= 0) m = 0; if ((d - c) * s <= 0) k = 0; const lim = 3 * Math.abs(s); m = Math.max(-lim, Math.min(lim, m)); k = Math.max(-lim, Math.min(lim, k))
  const f2 = f * f, f3 = f2 * f; return b * (2 * f3 - 3 * f2 + 1) + m * (f3 - 2 * f2 + f) + c * (3 * f2 - 2 * f3) + k * (f3 - f2)
}
/** 从 at 开始、每帧 size 个数的一段里取第 x 帧（小数）的值。quat 是其中四元数从第几个数开始。 */
function take(F, [at, moving], size, x, quat = -1) {
  const v = F.nums, out = Array(size); if (!moving) { for (let i = 0; i < size; i++) out[i] = v[at + i]; return out }
  const i = Math.floor(x), f = x - i, [a, b, c, d] = [-1, 0, 1, 2].map(k => at + wrap(i + k, F.n) * size), sign = [1, 1, 1, 1]
  if (quat >= 0) for (const [k, p] of [a, b, c, d].entries()) { let s = 0; for (let j = quat; j < quat + 4; j++) s += v[p + j] * v[b + j]; if (s < 0) sign[k] = -1 }
  for (let j = 0; j < size; j++) { const s = quat >= 0 && j >= quat && j < quat + 4 ? sign : [1, 1, 1, 1]; out[j] = cubic(v[a + j] * s[0], v[b + j] * s[1], v[c + j] * s[2], v[d + j] * s[3], f) }
  return out
}
const unit = q => { const l = Math.hypot(...q); return q.map(x => x / l) }, spin = (q, v) => { const u = [q[0], q[1], q[2]]; return add(v, mul(cross(u, add(cross(u, v), mul(v, q[3]))), 2)) }
/** 第 sec 秒的样子，格式和直接求解的一样，能直接交给 view.mjs 画。 */
export function sample(F, sec) {
  const H = body().head, x = wrap(sec / F.T, 1) * F.n, Q = [], P = []
  F.bones.forEach((b, i) => { const q = unit(take(F, b, 4, x, 0)), p = PARENTS[i]; if (p < 0) { Q[i] = q; P[i] = mul(take(F, F.root, 3, x), 1 / 1000) } else { Q[i] = unit(qmul(Q[p], q)); P[i] = add(P[p], spin(Q[p], sub(H[i], H[p]))) } })
  const gear = F.parts.map(g => { if (g.k) { const v = mul6(take(F, [g.at, g.move], 6, x)); return { k: 'c', a: v.slice(0, 3), b: v.slice(3), r: g.r, e: g.e, c: g.c } } const v = take(F, [g.at, g.move], 7, x, 3), R = fromQ(unit(v.slice(3))); return { k: 'b', o: v.slice(0, 3).map(y => y / 1000), h: g.h, e: g.e, c: g.c, x: R.map(r => r[0]), y: R.map(r => r[1]) } })
  const i = Math.floor(x), f = x - i; return { S: { bones: Q.map((q, i) => ({ q, p: P[i] })), P: Object.fromEntries(BONES.map((b, i) => [b, P[i]])) }, gear, work: F.work[i % F.n] * (1 - f) + F.work[(i + 1) % F.n] * f }
}
const mul6 = v => v.map(x => x / 1000)
