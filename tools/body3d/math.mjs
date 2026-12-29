// 向量、旋转和缓动。向量是 [x,y,z]，旋转矩阵是三行。单位分米，y 朝上，人面朝 +z，左手在 +x。
export const X = [1,0,0], Y = [0,1,0], Z = [0,0,1]
export const add = (a, b) => [a[0]+b[0], a[1]+b[1], a[2]+b[2]], sub = (a, b) => [a[0]-b[0], a[1]-b[1], a[2]-b[2]], mul = (a, k) => [a[0]*k, a[1]*k, a[2]*k]
export const dot = (a, b) => a[0]*b[0]+a[1]*b[1]+a[2]*b[2], cross = (a, b) => [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]]
export const len = a => Math.hypot(a[0], a[1], a[2]), norm = a => { const l = len(a) || 1; return [a[0]/l, a[1]/l, a[2]/l] }
/** 去掉 v 里沿 u 的部分，剩下的归一。 */
export const orth = (v, u) => norm(sub(v, mul(u, dot(v, u))))
export const rad = d => d * Math.PI / 180, deg = r => r * 180 / Math.PI, sin = d => Math.sin(rad(d)), cos = d => Math.cos(rad(d))
export const clamp = (x, a = 0, b = 1) => Math.max(a, Math.min(b, x))
/** 数或向量的线性插值。 */
export const mix = (a, b, t) => Array.isArray(a) ? a.map((x, i) => x + (b[i] - x) * t) : a + (b - a) * t
export const smooth = x => { x = clamp(x); return x * x * (3 - 2 * x) }
/** x 从 a 走到 b 时，结果从 0 平滑到 1。 */
export const ramp = (x, a, b) => smooth((x - a) / (b - a))
/** 中间鼓一下：0 和 1 处是 0，.5 处是 1。 */
export const bump = t => Math.sin(Math.PI * clamp(t)) ** 2
/** 迈步时脚抬多高：一起步就离地，不会先贴着地蹭一段。x 是这一步走了多少。 */
export const hop = x => Math.sin(Math.PI * clamp(x))
export const angle = (a, b) => deg(Math.acos(clamp(dot(norm(a), norm(b)), -1, 1)))

export const mv = (m, v) => [dot(m[0], v), dot(m[1], v), dot(m[2], v)], mt = m => [0,1,2].map(i => [m[0][i], m[1][i], m[2][i]])
export const mm = (a, b) => { const t = mt(b); return a.map(r => [dot(r, t[0]), dot(r, t[1]), dot(r, t[2])]) }
export const cols = (a, b, c) => [[a[0],b[0],c[0]],[a[1],b[1],c[1]],[a[2],b[2],c[2]]], ID = [[1,0,0],[0,1,0],[0,0,1]]
/** 绕 u 轴转 d 度，右手定则。 */
export const axis = (u, d) => { const t = rad(d), c = Math.cos(t), s = Math.sin(t), [x, y, z] = norm(u), k = 1 - c; return [[c+x*x*k, x*y*k-z*s, x*z*k+y*s],[y*x*k+z*s, c+y*y*k, y*z*k-x*s],[z*x*k-y*s, z*y*k+x*s, c+z*z*k]] }
/** [前倾, 向左转, 向左倒]，单位度。 */
export const euler = ([pitch = 0, yaw = 0, roll = 0] = []) => mm(axis(Y, yaw), mm(axis(X, pitch), axis(Z, -roll)))
/** 以 d 为第一轴、n 为参考方向的坐标系。 */
export const basis = (d, n) => { const a = norm(d), b = orth(n, a); return cols(a, b, cross(a, b)) }
/** 把方向 a 转到方向 b 的最短旋转。 */
export const between = (a, b) => { const c = cross(a, b), l = len(c); return l < 1e-6 ? (dot(a, b) > 0 ? ID : axis(orth(Math.abs(a[0]) < .9 ? X : Y, a), 180)) : axis(c, deg(Math.atan2(l, dot(a, b)))) }

export const quat = m => {
  const t = m[0][0] + m[1][1] + m[2][2]
  if (t > 0) { const s = Math.sqrt(t + 1) * 2; return [(m[2][1]-m[1][2])/s, (m[0][2]-m[2][0])/s, (m[1][0]-m[0][1])/s, s/4] }
  if (m[0][0] > m[1][1] && m[0][0] > m[2][2]) { const s = Math.sqrt(1 + m[0][0] - m[1][1] - m[2][2]) * 2; return [s/4, (m[0][1]+m[1][0])/s, (m[0][2]+m[2][0])/s, (m[2][1]-m[1][2])/s] }
  if (m[1][1] > m[2][2]) { const s = Math.sqrt(1 + m[1][1] - m[0][0] - m[2][2]) * 2; return [(m[0][1]+m[1][0])/s, s/4, (m[1][2]+m[2][1])/s, (m[0][2]-m[2][0])/s] }
  const s = Math.sqrt(1 + m[2][2] - m[0][0] - m[1][1]) * 2; return [(m[0][2]+m[2][0])/s, (m[1][2]+m[2][1])/s, s/4, (m[1][0]-m[0][1])/s]
}
export const fromQ = ([x,y,z,w]) => [[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],[2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],[2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]]
export const qmul = (a, b) => [a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1], a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0], a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3], a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]]
export const qinv = q => [-q[0], -q[1], -q[2], q[3]]
/** 两个朝向之间插值。 */
export const slerp = (A, B, t) => {
  let a = quat(A), b = quat(B), d = a.reduce((s, x, i) => s + x * b[i], 0); if (d < 0) { b = b.map(x => -x); d = -d }
  let p = 1 - t, q = t; if (d < .9995) { const o = Math.acos(d); p = Math.sin((1-t)*o) / Math.sin(o); q = Math.sin(t*o) / Math.sin(o) }
  const r = a.map((x, i) => x*p + b[i]*q), l = Math.hypot(...r); return fromQ(r.map(x => x / l))
}
/** R 相对 B 的旋转里绕 u 轴的扭转角，-180 到 180。 */
export const twist = (R, B, u) => { const q = quat(mm(R, mt(B))), t = deg(2 * Math.atan2(dot(q, u), q[3])); return t > 180 ? t - 360 : t < -180 ? t + 360 : t }
