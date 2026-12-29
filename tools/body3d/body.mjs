// 合成最终人体：细分 → 分肌肉 → 隆起/压沟 → 重新算法线；打包成 app 直接读的二进制；在电脑上算出变形后的皮肤，给贴合和检查用。
import { build, subdivide, normals, cavity, BONES } from './mesh.mjs'
import { paint, isShorts, GROUPS } from './muscles.mjs'
import { add, mul, dot, cross, qmul } from './math.mjs'
import { makeRig } from './rig.mjs'
export { BONES, GROUPS }
export const POS = 1800

function makeBody() {
  const m = subdivide(build()); let N = normals(m.pos, m.faces); const mu = paint(m, N), nb = m.pos.map(() => new Set())
  for (const f of m.faces) f.forEach((a, k) => { const b = f[(k + 1) % f.length]; nb[a].add(b); nb[b].add(a) })
  const smooth = (a, r) => { for (let q = 0; q < r; q++) a = a.map((x, i) => { let s = x, k = 1; for (const j of nb[i]) { s += a[j]; k++ } return s / k }); return a }
  const shorts = m.pos.map((p, i) => isShorts(p, BONES[m.skin[i][0][0]]) ? 1 : 0)
  const bump = smooth(m.pos.map((p, i) => shorts[i] ? .045 : mu.belly[i] * .085 - mu.edge[i] * .06), 1)
  m.pos = m.pos.map((p, i) => add(p, mul(N[i], bump[i]))); N = normals(m.pos, m.faces)
  const cav = cavity(m.pos, m.faces, N, 1), edge = smooth([...mu.edge], 1), belly = smooth(m.pos.map((_, i) => shorts[i] ? 0 : mu.belly[i]), 3)
  // 发力标记：每个顶点存最主要的两组肌肉和占比，平滑过边界
  const gw = mu.group.reduce((a, g, i) => { (a[g] ??= new Float32Array(m.pos.length))[i] = 1; return a }, []).map(a => a && smooth([...a], 4))
  const top = m.pos.map((_, i) => gw.map((a, g) => [g, g && a ? a[i] : 0]).filter(x => x && x[1] > .02).sort((a, b) => b[1] - a[1]).slice(0, 2))
  // 脚底落在 y=0
  const low = Math.min(...m.pos.map(p => p[1])); for (const a of [m.pos, m.head]) a.forEach(q => { q[1] -= low })
  // 0 按旋转混合（保住体积），1 按位置混合（皮肤被拉直）。手臂抬起时腋下是被拉开的，别的地方都保体积
  const J = ['L','R'].map(s => m.head[BONES.indexOf('upArm' + s)]), torso = /^(chest|clav|spine)/, arm = /^(armRoot|upArm)/
  const pull = smooth(m.pos.map((p, i) => { const j = J[p[0] > 0 ? 0 : 1], q = [Math.abs(p[0]), p[1], p[2]]; const share = re => m.skin[i].reduce((t, [b, w]) => t + (re.test(BONES[b]) ? w : 0), 0); if (share(torso) < .04 || share(arm) < .02) return 0; const down = (j[1] - q[1] + (q[0] - Math.abs(j[0])) * .55 - .12) / .75; return Math.max(0, Math.min(1, down)) }), 3)
  return { ...m, N, top, pull, cav: cav.map((c, i) => Math.max(0, c * 4) + (shorts[i] ? 0 : edge[i] * .55)), shorts, ...mu, edge, belly }
}

let made
export function body() {
  if (made) return made
  const b = makeBody(), solve = makeRig(b)
  return made = { ...b, solve, flesh: makeSkin(b), groups: GROUPS }
}

/** 每个顶点 28 字节，索引 16 位。 */
export function pack() {
  const b = body(), n = b.pos.length, idx = b.faces.flatMap(q => [q[0],q[1],q[2],q[0],q[2],q[3]]), buf = Buffer.alloc(8 + n * 28 + idx.length * 2); let o = 8
  buf.writeUInt32LE(n, 0); buf.writeUInt32LE(idx.length, 4); const i8 = x => Math.max(-127, Math.min(127, Math.round(x * 127))), u8 = x => Math.max(0, Math.min(255, Math.round(x * 255)))
  for (let i = 0; i < n; i++) {
    for (let k = 0; k < 3; k++) buf.writeInt16LE(Math.round(b.pos[i][k] * POS), o + k * 2); buf.writeUInt8(u8(b.belly[i]), o + 6); buf.writeUInt8(u8(b.pull[i]), o + 7); o += 8
    for (let k = 0; k < 3; k++) buf.writeInt8(i8(b.N[i][k]), o + k); buf.writeInt8(i8(Math.min(1, b.cav[i])), o + 3); o += 4
    b.skin[i].forEach(([x], k) => buf.writeUInt8(x, o + k)); o += 4; const w = b.skin[i].map(x => u8(x[1])); w[0] += 255 - w.reduce((a, x) => a + x, 0); w.forEach((x, k) => buf.writeUInt8(Math.max(0, x), o + k)); o += 4
    for (let k = 0; k < 3; k++) buf.writeInt8(i8(b.fiber[i][k]), o + k); buf.writeInt8(b.shorts[i] ? 127 : b.cell[i] ? 64 : 0, o + 3); o += 4
    const [g1, g2] = b.top[i]; buf.writeUInt8(g1?.[0] ?? 0, o); buf.writeUInt8(u8(g1?.[1] ?? 0), o + 1); buf.writeUInt8(g2?.[0] ?? 0, o + 2); buf.writeUInt8(u8(g2?.[1] ?? 0), o + 3); o += 4
  }
  for (const x of idx) { buf.writeUInt16LE(x, o); o += 2 }
  return buf
}

/** 每根骨头的旋转 q 和平移对应的另一半（对偶四元数）。关节转大了也不会塌、不会拧细。和 body.vert 里算的一样。 */
export function dual(bones, heads) {
  return bones.map(({ q, p }, i) => { const h = heads[i], u = [q[0], q[1], q[2]], c = cross(u, add(cross(u, h), mul(h, q[3]))), t = [p[0] - h[0] - 2 * c[0], p[1] - h[1] - 2 * c[1], p[2] - h[2] - 2 * c[2]]; return { q, d: qmul([t[0] / 2, t[1] / 2, t[2] / 2, 0], q) } })
}
function makeSkin(b) {
  const dom = b.skin.map(s => BONES[s[0][0]]), cache = {}
  const SETS = { trunk: /^(hips|spine|chest|legRoot|clav|thigh)/, torso: /^(hips|spine|chest|clav)/, chest: /^(chest|clav)/, hips: /^(hips|legRoot)/, seat: /^(hips|legRoot|thigh)/, head: /^(head|neck)/, legs: /^(thigh|shin)/, shins: /^shin/, feet: /^(foot|toe)/, hands: /^(hand|f\d)/, fore: /^(foreArm|wristTwist)/, upper: /^(armRoot|upArm)/, arms: /^(armRoot|upArm|foreArm|wristTwist)/, body: /./, all: /./ }
  /** 某个部位的顶点编号，side 只要左或右，step 隔几个取一个。 */
  const part = (name, side = '', step = 3) => cache[name + side + step] ??= dom.flatMap((d, i) => SETS[name].test(d) && (!side || d.endsWith(side)) ? [i] : []).filter((_, i) => i % step === 0)
  const move = (q, e, v) => { const u = [q[0], q[1], q[2]], c = cross(u, add(cross(u, v), mul(v, q[3]))), t = cross(u, e); return [0,1,2].map(k => v[k] + 2 * (c[k] + q[3] * e[k] - e[3] * u[k] + t[k])) }
  const at = (D, i) => {
    let r = [0,0,0,0], d = [0,0,0,0], line = [0,0,0]; const f = D[b.skin[i][0][0]].q, v = b.pos[i], k = b.pull[i]
    for (const [j, w0] of b.skin[i]) { if (!w0) continue; const { q, d: e } = D[j], w = q[0]*f[0]+q[1]*f[1]+q[2]*f[2]+q[3]*f[3] < 0 ? -w0 : w0; for (let n = 0; n < 4; n++) { r[n] += w * q[n]; d[n] += w * e[n] } if (k > .01) line = add(line, mul(move(q, e, v), w0)) }
    const l = Math.hypot(...r), p = move(r.map(x => x / l), d.map(x => x / l), v); return k > .01 ? add(mul(p, 1 - k), mul(line, k)) : p
  }
  return { part, dom, points: (S, list) => { const D = S.dual ??= dual(S.bones, b.head); return list.map(i => at(D, i)) } }
}
