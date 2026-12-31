// 按解剖位置定义每块肌肉：沿肌纤维的几段中线 + 半径。每个顶点归到“相对距离最近”的那块，
// 由此得到分块、分界沟、肌纤维方向。坐标是静止姿势下的左半身（x>0），右边镜像。
import { sub, add, mul, dot, cross, len, norm, lerp } from './mesh.mjs'
import { BONES } from './mesh.mjs'
export const GROUPS = ['none','chest','frontDelt','sideDelt','rearDelt','biceps','triceps','forearm','traps','midBack','lats','lowBack','abs','obliques','glutes','quads','hams','adductors','calves','shins']
const T = 'torso', A = 'arm', F = 'fore', L = 'leg', C = 'calf'
// 躯干点 [x, y, 前后]；四肢点 [骨头, 沿骨比例, 绕骨角度]，角度 0 前 90 外 180 后 270 内
const M = [
  ['chest', T, [[.2,5.15,'f'],[1.75,4.95,'f'],.42]], ['chest', T, [[.16,4.45,'f'],[1.75,4.7,'f'],.46]], ['chest', T, [[.3,3.85,'f'],[1.62,4.4,'f'],.4]],
  ['abs', T, [[.17,3.28,'f'],[.52,3.32,'f'],.3]], ['abs', T, [[.16,2.7,'f'],[.52,2.72,'f'],.3]], ['abs', T, [[.15,2.12,'f'],[.5,2.12,'f'],.29]], ['abs', T, [[.2,1.6,'f'],[.18,.6,'f'],.32]],
  ['obliques', T, [[1.32,3.45,'s'],[1.1,3.5,'f'],.2]], ['obliques', T, [[1.32,3.02,'s'],[1.05,3.05,'f'],.2]], ['obliques', T, [[1.25,2.65,'s'],[.8,1.5,'f'],.4]],
  ['traps', T, [[.2,6.5,'b'],[1.35,5.72,'b'],.36]], ['midBack', T, [[.14,5.35,'b'],[1.25,5.3,'b'],.3]], ['midBack', T, [[.12,3.75,'b'],[.8,4.85,'b'],.3]], ['midBack', T, [[.95,4.45,'b'],[1.65,4.75,'b'],.32]],
  ['lats', T, [[.62,2.3,'b'],[1.5,4.1,'b'],.46]], ['lats', T, [[1.05,2.5,'b'],[1.62,4.05,'s'],.4]],
  ['lowBack', T, [[.2,3.5,'b'],[.24,1.45,'b'],.27]],
  ['glutes', T, [[.4,1.0,'b'],[1.45,.05,'b'],.58]], ['glutes', T, [[.42,.2,'b'],[1.2,-.35,'b'],.5]], ['glutes', T, [[1.25,1.55,'s'],[1.5,.6,'s'],.45]],
  ['frontDelt', A, [['upArm',.02,15],['upArm',.46,55],.4]], ['sideDelt', A, [['upArm',.0,85],['upArm',.5,80],.36]], ['rearDelt', A, [['upArm',.02,165],['upArm',.46,112],.4]],
  ['biceps', A, [['upArm',.34,358],['upArm',.96,5],.36]], ['biceps', A, [['upArm',.6,58],['upArm',1,50],.2]],
  ['triceps', A, [['upArm',.18,222],['upArm',.8,205],.36]], ['triceps', A, [['upArm',.3,142],['upArm',.8,150],.34]], ['triceps', A, [['upArm',.78,180],['upArm',1.02,180],.2]],
  ['forearm', F, [['foreArm',-.08,50],['foreArm',.6,30],.27]], ['forearm', F, [['foreArm',.02,320],['foreArm',.75,340],.3]], ['forearm', F, [['foreArm',.02,255],['foreArm',.75,280],.3]], ['forearm', F, [['foreArm',.02,130],['foreArm',.8,110],.32]], ['forearm', F, [['foreArm',.05,195],['foreArm',.8,190],.28]],
  ['quads', L, [['thigh',.14,5],['thigh',.86,0],.42]], ['quads', L, [['thigh',.2,62],['thigh',.9,45],.46]], ['quads', L, [['thigh',.56,322],['thigh',.95,325],.36]],
  ['adductors', L, [['thigh',.1,300],['thigh',.62,285],.42]], ['adductors', L, [['thigh',.12,255],['thigh',.6,262],.36]],
  ['hams', L, [['thigh',.24,150],['thigh',.98,140],.4]], ['hams', L, [['thigh',.24,205],['thigh',.98,215],.4]],
  ['calves', C, [['shin',.06,152],['shin',.5,155],.38]], ['calves', C, [['shin',.06,212],['shin',.55,208],.4]], ['calves', C, [['shin',.42,120],['shin',.85,165],.24]], ['calves', C, [['shin',.45,245],['shin',.85,200],.24]],
  ['shins', C, [['shin',.06,35],['shin',.8,15],.28]], ['shins', C, [['shin',.08,85],['shin',.82,95],.26]],
]
const ZONES = { torso: ['hips','spineLo','spineMid','chest','neck','clav'], arm: ['upArm','clav','chest'], fore: ['foreArm','wristTwist','upArm'], leg: ['thigh','hips'], calf: ['shin','thigh'] }
const strip = b => b.replace(/[LR]$/, '').replace('armRoot', 'upArm').replace('legRoot', 'thigh')

export function paint(m, N) {
  const H = n => m.head[BONES.indexOf(n)], P = m.pos, n = P.length, boneOf = m.skin.map(s => strip(BONES[s[0][0]])), left = P.map((p, i) => i).filter(i => P[i][0] >= -.02)
  const END = { upArm: 'foreArmL', foreArm: 'handL', thigh: 'shinL', shin: 'footL' }, ARMS = { upArm: ['upArm','clav','chest'], foreArm: ['foreArm','wristTwist'], thigh: ['thigh','hips'], shin: ['shin'] }
  const frame = b => { const a = H(b + 'L'), e = H(END[b]), d = norm(sub(e, a)), f = norm(sub([0,0,1], mul(d, d[2]))), o = cross(f, d); return { a, L: len(sub(e, a)), d, f, o: o[0] >= 0 ? o : mul(o, -1) } }
  const fr = Object.fromEntries(Object.keys(END).map(b => [b, frame(b)]))
  const at = c => {
    if (typeof c[0] === 'string') { const F0 = fr[c[0]], t = c[1], r = c[2] * Math.PI / 180, dir = add(mul(F0.f, Math.cos(r)), mul(F0.o, Math.sin(r))), ctr = add(F0.a, mul(F0.d, t * F0.L)); let best = null, bs = -1e9
      for (const i of left) { if (!ARMS[c[0]].includes(boneOf[i])) continue; const q = sub(P[i], ctr); if (Math.abs(dot(q, F0.d)) > .16) continue; const h = dot(q, dir), off = len(sub(sub(q, mul(dir, h)), mul(F0.d, dot(q, F0.d)))); if (h < 0) continue; const s = h - off * 3; if (s > bs) { bs = s; best = P[i] } } return best ?? ctr }
    let best = null, bs = 1e9; for (const i of left) { if (!ZONES.torso.includes(boneOf[i]) && boneOf[i] !== 'thigh' && boneOf[i] !== 'upArm') continue; const w = c[2]; if (w === 'f' && N[i][2] < .05 || w === 'b' && N[i][2] > -.05 || w === 's' && N[i][0] < .45) continue; const s = Math.hypot(P[i][0] - c[0], P[i][1] - c[1]); if (s < bs) { bs = s; best = P[i] } } return best }
  const S = M.map(([g, z, [a, b, r]]) => ({ g: GROUPS.indexOf(g), z: ZONES[z], a: at(a), b: at(b), r }))
  // 每块肌肉一个固定的“横跨纤维”方向，条纹才是顺着肌肉走的直线
  for (const s of S) { const c = mul(add(s.a, s.b), .5); let bi = 0, bd = 1e9; for (const i of left) { if (!s.z.includes(boneOf[i])) continue; const d = len(sub(P[i], c)); if (d < bd) { bd = d; bi = i } } s.across = norm(cross(N[bi], norm(sub(s.b, s.a)))) }
  const group = new Uint8Array(n), cell = new Uint8Array(n), edge = new Float32Array(n), belly = new Float32Array(n), fiber = P.map(() => [0,1,0])
  P.forEach((p0, i) => {
    const sgn = p0[0] < 0 ? -1 : 1, p = [Math.abs(p0[0]), p0[1], p0[2]], bn = boneOf[i]; let d1 = 9, d2 = 9, k = -1
    S.forEach((s, j) => { if (!s.z.includes(bn)) return; const ab = sub(s.b, s.a), t = Math.max(0, Math.min(1, dot(sub(p, s.a), ab) / dot(ab, ab))), q = add(s.a, mul(ab, t)), taper = .62 + .38 * Math.sin(Math.PI * (.12 + .76 * t)), d = len(sub(p, q)) / (s.r * taper); if (d < d1) { d2 = d1; d1 = d; k = j } else if (d < d2) d2 = d })
    // 两块肩胛骨中间、脊柱上那一小条离哪块都远，归给最近的那块：不然练了背，正中间还空着两个灰点
    const spine = k >= 0 && bn !== 'neck' && N[i][2] < -.05 && p[0] < .36 && p[1] > 4.3 && p[1] < 6.2
    if (spine) group[i] = S[k].g
    if (k < 0 || d1 > 1.75) return
    const s = S[k], fade = 1 - Math.max(0, Math.min(1, (d1 - 1.2) / .55)), gap = Math.min(d2 - d1, 1.75 - d1 + .1)
    cell[i] = k + 1; group[i] = d1 < 1.55 || spine ? s.g : 0; edge[i] = fade * Math.exp(-((Math.max(0, gap) / .17) ** 2)); belly[i] = fade * Math.max(0, 1 - (d1 / 1.25) ** 2)
    fiber[i] = [s.across[0] * sgn, s.across[1], s.across[2]]
  })
  return { group, cell, edge, belly, fiber, count: S.length }
}
/** 贴身短裤的范围。 */
export const isShorts = (p, bone) => /hips|thigh|legRoot|spineLo/.test(bone) && p[1] < 1.28 && p[1] > -.62 + .5 * Math.max(0, Math.abs(p[0]) - .4)
