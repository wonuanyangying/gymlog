// 从 MakeHuman（CC0）的原始文件生成 app 用的人体：肌肉体型 + 精简骨骼。
import fs from 'node:fs'
export const RAW = process.env.MH_RAW ?? new URL('./raw/', import.meta.url).pathname
const read = f => fs.readFileSync(RAW + f, 'utf8')

export const BONES = ['hips','spineLo','spineMid','chest','neck','head',
  ...['L','R'].flatMap(s => ['clav','armRoot','upArm','foreArm','wristTwist','hand','f1A','f1B','f1C','f2A','f2B','f2C','f3A','f3B','f3C','f4A','f4B','f4C','f5A','f5B','f5C','legRoot','thigh','shin','foot','toe'].map(b => b + s))]
const side = n => n.endsWith('.L') ? 'L' : n.endsWith('.R') ? 'R' : ''
function simplify(n) {
  const s = side(n), b = n.replace(/\.[LR]$/, '')
  if (/^(root|pelvis)/.test(b)) return 'hips'
  if (/^spine0[45]/.test(b)) return 'spineLo'
  if (b === 'spine03') return 'spineMid'
  if (/^(spine0[12]|breast)/.test(b)) return 'chest'
  if (/^neck/.test(b)) return 'neck'
  if (/^(clavicle|shoulder)/.test(b)) return 'clav' + s
  if (b === 'upperarm01') return 'armRoot' + s
  if (b === 'upperarm02') return 'upArm' + s
  if (b === 'lowerarm01') return 'foreArm' + s
  if (b === 'lowerarm02') return 'wristTwist' + s
  if (/^(wrist|metacarpal)/.test(b)) return 'hand' + s
  if (/^finger/.test(b)) return `f${b[6]}${'ABC'[b.at(-1) - 1]}${s}`   // f1 拇指 … f5 小指，A 到 C 从指根到指尖
  if (b === 'upperleg01') return 'legRoot' + s
  if (b === 'upperleg02') return 'thigh' + s
  if (/^lowerleg/.test(b)) return 'shin' + s
  if (b === 'foot') return 'foot' + s
  if (/^toe/.test(b)) return 'toe' + s
  return 'head'
}
const HEADS = { hips:'root', spineLo:'spine05', spineMid:'spine03', chest:'spine02', neck:'neck01', head:'head' }
for (const s of ['L','R']) Object.assign(HEADS, { ['clav'+s]:'clavicle.'+s, ['armRoot'+s]:'upperarm01.'+s, ['upArm'+s]:'upperarm01.'+s, ['foreArm'+s]:'lowerarm01.'+s, ['wristTwist'+s]:'lowerarm02.'+s, ['hand'+s]:'wrist.'+s, ...Object.fromEntries([1,2,3,4,5].flatMap(k => [1,2,3].map(j => [`f${k}${'ABC'[j-1]}${s}`, `finger${k}-${j}.${s}`]))), ['legRoot'+s]:'upperleg01.'+s, ['thigh'+s]:'upperleg01.'+s, ['shin'+s]:'lowerleg01.'+s, ['foot'+s]:'foot.'+s, ['toe'+s]:'toe2-1.'+s })

export function build(muscle = 1) {
  const v = [], faces = []; let g = ''
  for (const l of read('base.obj').split('\n')) {
    if (l.startsWith('v ')) v.push(l.slice(2).trim().split(/\s+/).map(Number))
    else if (l.startsWith('g ')) g = l.slice(2).trim()
    else if (l.startsWith('f ') && g === 'body') faces.push(l.slice(2).trim().split(/\s+/).map(x => parseInt(x) - 1))
  }
  const morph = (f, k) => { for (const l of read(f).split('\n')) { const p = l.trim().split(/\s+/); if (p.length === 4 && !l.startsWith('#')) for (let i = 0; i < 3; i++) v[+p[0]][i] += k * +p[i + 1] } }
  morph('caucasian-male-young.target', .5); morph('asian-male-young.target', .5); morph('universal-male-young-maxmuscle-averageweight.target', muscle)
  const skel = JSON.parse(read('default.mhskel')), W = JSON.parse(read('default_weights.mhw')).weights
  const joint = n => { const a = skel.joints[n]; return [0,1,2].map(i => a.reduce((t, x) => t + v[x][i], 0) / a.length) }
  const head = BONES.map(b => joint(skel.bones[HEADS[b]].head)), tailOf = n => joint(skel.bones[n].tail)
  const used = [...new Set(faces.flat())].sort((a, b) => a - b), map = new Map(used.map((x, i) => [x, i]))
  const acc = used.map(() => ({}))
  for (const [n, list] of Object.entries(W)) { const b = BONES.indexOf(simplify(n)); for (const [i, w] of list) if (map.has(i)) { const o = acc[map.get(i)]; o[b] = (o[b] ?? 0) + w } }
  const skin = acc.map(o => { const e = Object.entries(o).map(([b, w]) => [+b, w]).sort((a, b) => b[1] - a[1]).slice(0, 4); const t = e.reduce((s, x) => s + x[1], 0) || 1; while (e.length < 4) e.push([0, 0]); return e.map(([b, w]) => [b, w / t]) })
  return { pos: used.map(i => v[i]), faces: faces.map(f => f.map(i => map.get(i))), skin, head, tailOf, joint }
}
export const sub = (a, b) => [a[0]-b[0], a[1]-b[1], a[2]-b[2]], add = (a, b) => [a[0]+b[0], a[1]+b[1], a[2]+b[2]], mul = (a, k) => [a[0]*k, a[1]*k, a[2]*k]
export const dot = (a, b) => a[0]*b[0]+a[1]*b[1]+a[2]*b[2], cross = (a, b) => [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]], len = a => Math.hypot(...a), norm = a => mul(a, 1 / (len(a) || 1))
export const lerp = (a, b, t) => a.map((x, i) => x + (b[i] - x) * t)

/** Catmull-Clark 细分一次，表面更顺。权重一起插值。 */
export function subdivide(m) {
  const n = m.pos.length, E = new Map(), fp = m.faces.map(f => mul(f.reduce((s, i) => add(s, m.pos[i]), [0,0,0]), 1 / f.length))
  const key = (a, b) => a < b ? a * 1e6 + b : b * 1e6 + a
  m.faces.forEach((f, fi) => f.forEach((a, k) => { const b = f[(k + 1) % f.length], id = key(a, b); if (!E.has(id)) E.set(id, { a, b, f: [] }); E.get(id).f.push(fi) }))
  const pos = [], skin = [], vf = m.pos.map(() => []), ve = m.pos.map(() => [])
  m.faces.forEach((f, fi) => f.forEach(i => vf[i].push(fi))); for (const e of E.values()) { ve[e.a].push(e); ve[e.b].push(e) }
  for (let i = 0; i < n; i++) {
    const k = vf[i].length, border = ve[i].filter(e => e.f.length < 2)
    if (border.length) { const mids = border.map(e => mul(add(m.pos[e.a], m.pos[e.b]), .5)); pos.push(add(mul(m.pos[i], .5), mul(mids.reduce(add, [0,0,0]), .5 / mids.length))) }
    else { const F = mul(vf[i].reduce((s, x) => add(s, fp[x]), [0,0,0]), 1 / k), R = mul(ve[i].reduce((s, e) => add(s, mul(add(m.pos[e.a], m.pos[e.b]), .5)), [0,0,0]), 1 / ve[i].length); pos.push(mul(add(add(F, mul(R, 2)), mul(m.pos[i], k - 3)), 1 / k)) }
    skin.push(m.skin[i])
  }
  const mix = ids => { const o = {}; ids.forEach(i => m.skin[i].forEach(([b, w]) => { o[b] = (o[b] ?? 0) + w })); const e = Object.entries(o).map(([b, w]) => [+b, w]).sort((a, b) => b[1] - a[1]).slice(0, 4), t = e.reduce((s, x) => s + x[1], 0); while (e.length < 4) e.push([0, 0]); return e.map(([b, w]) => [b, w / t]) }
  for (const e of E.values()) { e.i = pos.length; pos.push(e.f.length < 2 ? mul(add(m.pos[e.a], m.pos[e.b]), .5) : mul(add(add(m.pos[e.a], m.pos[e.b]), add(fp[e.f[0]], fp[e.f[1]])), .25)); skin.push(mix([e.a, e.b])) }
  const faces = []; m.faces.forEach((f, fi) => { const c = pos.length; pos.push(fp[fi]); skin.push(mix(f)); f.forEach((a, k) => faces.push([a, E.get(key(a, f[(k + 1) % f.length])).i, c, E.get(key(a, f[(k + f.length - 1) % f.length])).i])) })
  return { ...m, pos, skin, faces }
}
export function normals(pos, faces) {
  const N = pos.map(() => [0,0,0]); for (const f of faces) { const c = cross(sub(pos[f[2]], pos[f[0]]), sub(pos[f[3] ?? f[2]], pos[f[1]])); for (const i of f) { N[i][0] += c[0]; N[i][1] += c[1]; N[i][2] += c[2] } } return N.map(norm)
}
/** 凹陷程度：肌肉之间的沟更暗，轮廓才出得来。 */
export function cavity(pos, faces, N, rounds = 2) {
  const nb = pos.map(() => new Set()); for (const f of faces) f.forEach((a, k) => { const b = f[(k + 1) % f.length]; nb[a].add(b); nb[b].add(a) })
  let c = pos.map((p, i) => { let s = 0, l = 0; for (const j of nb[i]) { const d = sub(pos[j], p); s += dot(d, N[i]); l += len(d) } return l ? s / l : 0 })
  for (let r = 0; r < rounds; r++) c = c.map((x, i) => { let s = x * 2, k = 2; for (const j of nb[i]) { s += c[j]; k++ } return s / k }); return c
}
