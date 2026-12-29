// 让身体真的贴住东西：靠垫、凳面、地面；再让重心落在脚上。
import { add, sub, mul, dot, len, mix, norm, cross, clamp } from './math.mjs'
import { body } from './body.mjs'

/** 平面。o 面上一点，n 朝外的法线；x、hw、hl 给出一块长方形的横向、半宽、半长，不给就是无限大（地面）。 */
export const plane = (o, n = [0,1,0], x, hw, hl) => ({ o, n: norm(n), x: x && norm(x), z: x && norm(cross(norm(x), norm(n))), hw, hl })
export const FLOOR = plane([0,0,0])

/** 某部位离一个面多远（分米）：正数是悬空，负数是陷进去。取最低的一小撮点，不受个别点影响。 */
export function gap(S, part, f, side = '') {
  const B = body(), list = B.flesh.part(part, side), h = []
  for (const v of B.flesh.points(S, list)) { const d = sub(v, f.o); if (f.x && (Math.abs(dot(d, f.x)) > f.hw || Math.abs(dot(d, f.z)) > f.hl)) continue; h.push(dot(d, f.n)) }
  h.sort((a, b) => a - b); return h.length < 8 ? null : h[Math.min(h.length - 1, Math.max(4, Math.round(h.length * .012)))]
}

// 各段体重占比，重心在骨头上的位置
const MASS = [['head', null, .081], ['chest', 'neck', .31], ['hips', 'chest', .187], ...['L','R'].flatMap(s => [['upArm'+s, 'foreArm'+s, .028], ['foreArm'+s, 'hand'+s, .016], ['hand'+s, null, .006], ['thigh'+s, 'shin'+s, .1], ['shin'+s, 'foot'+s, .0465], ['foot'+s, 'toe'+s, .0145]])]
/** 人（按 75 公斤）加上负重的重心。loads 是 [位置, 公斤]。 */
export function center(S, loads = []) {
  let m = 0, c = [0,0,0]; const put = (p, w) => { c = add(c, mul(p, w)); m += w }
  for (const [a, b, w] of MASS) put(b ? mix(S.P[a], S.P[b], .45) : S.P[a], w * 75); for (const [p, w] of loads) put(p, w); return mul(c, 1 / m)
}

/**
 * 按要求挪动髋的位置，再求解一次。
 * fit：[[部位, 面, 压进去多少], ...]，挨个贴住，几轮以后同时满足（例如坐垫和靠背）。
 * 其中 ['prop', 方向] 是沿某个方向挪身体，让肩膀到手肘撑点的距离正好是上臂的长度（配合手臂的 prop 用）。
 * balance：{ z: 前后落点, loads: S => [[位置, 公斤]] }，站着的动作让重心正好在脚掌中间。
 * headOn：头枕在这个面上（躺着时用），自动算出脖子往后靠多少。
 */
export function place(pose) {
  const { solve } = body(); let p = { ...pose, root: pose.root ?? body().head[0] }, S = solve(p)
  if (p.fit || p.balance) for (let i = 0; i < 7; i++) {
    let moved = 0
    for (const [part, f, press = .08, side] of p.fit ?? []) {
      if (part === 'prop') { const q = ['L','R'].filter(s => S.prop?.[s]).map(s => { const v = sub(S.prop[s].to, S.P['upArm' + s]), l = len(v); return (l - S.prop[s].L) * l / dot(v, f) }), d = clamp(q.reduce((a, b) => a + b, 0) / (q.length || 1), -1.5, 1.5); moved = Math.max(moved, Math.abs(d)); p = { ...p, root: add(p.root, mul(f, d)) }; S = solve(p); continue } const g = gap(S, part, f, side); if (g === null) continue; const d = -(g + press); moved = Math.max(moved, Math.abs(d)); if (Math.abs(d) > .004) { p = { ...p, root: add(p.root, mul(f.n, d)) }; S = solve(p) } }
    if (p.balance) { const { z = .45, x, loads } = p.balance, c = center(S, loads?.(S)), d = [x === undefined ? 0 : x - c[0], 0, z - c[2]]; moved = Math.max(moved, len(d)); p = { ...p, root: add(p.root, mul(d, 1.35)) }; S = solve(p) }
    if (moved < .006) break
  }
  // 枕住：脖子往后靠，后脑勺落到面上，脸只比胸口多仰一点点。只转头的话，得仰四五十度才枕得到，变成下巴朝天
  if (p.headOn) { const c = [0, 1, 2].map(i => (p.chest ?? p.hips ?? [0])[i] ?? 0), h = p.head; let e = 25; for (let i = 0; i < 10; i++) { p = { ...p, neck: [c[0] - e, c[1], c[2]], head: h ?? [c[0] - Math.min(e > 0 ? e * .3 : e, 14), c[1], c[2]] }; S = solve(p); const g = gap(S, 'head', p.headOn); if (g === null || Math.abs(g + .05) < .01) break; e = clamp(e + (g + .05) * 40, -36, 62) } }
  S.root = p.root; return S
}
