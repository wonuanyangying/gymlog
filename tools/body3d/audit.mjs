// node audit.mjs：check.mjs 看不出来的三类毛病：细杠的中心线穿进身体、手或背穿进墙里、握着东西时手腕折得太厉害；再列出手臂最直的时候手肘还弯几度，撑着不动时弯得多的也写出来
import { MOVES } from './all.mjs'
import { play } from './move.mjs'
import { body } from './body.mjs'
import { add, sub, mul, dot, cross, len, norm } from './math.mjs'
const B = body(), skin = B.flesh.part('torso', '', 5).concat(B.flesh.part('legs', '', 5), B.flesh.part('head', '', 7)), all = B.flesh.part('body', '', 9)
for (const id of process.argv[2] ? process.argv[2].split(',') : Object.keys(MOVES)) {
  const m = MOVES[id], F = play(m), out = []; let bar = [0], wall = [0], wrist = [0]
  const straight = Math.min(...F.map(f => Math.min(f.S.a.armL.elbow, f.S.a.armR.elbow)))
  // 手撑着不动、又在肩膀下方的那些帧，手肘一般弯多少：“最直”只看一瞬间，一直弯着撑的看不出来
  const held = Math.max(0, ...['L','R'].map(s => { const e = F.filter((f, i) => { const h = f.S.P['hand' + s]; return len(sub(h, F[(i + 1) % F.length].S.P['hand' + s])) < .03 && h[1] < 6 && h[1] < f.S.P['upArm' + s][1] - 3.6 }).map(f => f.S.a['arm' + s].elbow).sort((a, b) => a - b); return e.length < 4 ? 0 : e[e.length >> 1] }))
  F.forEach((f, fi) => {
    for (const s of ['L','R']) if (f.S.curl[s] >= 1 && f.S.grip[s].r < .4) { const e = f.S.a['arm' + s].ext; if (Math.abs(e) > Math.abs(wrist[0])) wrist = [e, f.t] }
    if (fi % 3) return
    const walls = f.gear.filter(g => g.c === 5), rods = f.gear.filter(g => g.k === 'c' && !g.thin && g.r < .22 && len(sub(g.b, g.a)) > 2.2 && f.gear.every(() => 1))
    if (walls.length) { const P = B.flesh.points(f.S, all); for (const w of walls) { const A = [w.x, w.y, cross(w.x, w.y)], i = w.h.indexOf(Math.min(...w.h)), c = sub(f.S.P.chest, w.o), n = mul(A[i], Math.sign(dot(c, A[i]))); for (const p of P) { const d = w.h[i] - dot(sub(p, w.o), n), u = A[(i + 1) % 3], v = A[(i + 2) % 3]; if (d > wall[0] && Math.abs(dot(sub(p, w.o), u)) < w.h[(i + 1) % 3] && Math.abs(dot(sub(p, w.o), v)) < w.h[(i + 2) % 3]) wall = [d, f.t] } } }
    if (!rods.length) return
    const P = B.flesh.points(f.S, skin), N = skin.map(i => { const q = f.S.dual[B.skin[i][0][0]].q, v = B.N[i], u = [q[0], q[1], q[2]]; return add(v, mul(cross(u, add(cross(u, v), mul(v, q[3]))), 2)) })
    f.gear.forEach((g, gi) => { if (!rods.includes(g)) return; const L = len(sub(g.b, g.a)), n = Math.ceil(L / .3); for (let k = 0; k <= n; k++) { const p = add(g.a, mul(sub(g.b, g.a), k / n)); let j = -1, d = 1.1; P.forEach((q, i) => { const l = Math.abs(q[0] - p[0]) > d ? 9 : len(sub(q, p)); if (l < d) { d = l; j = i } }); if (j < 0) continue; const h = -dot(sub(p, P[j]), N[j]); if (h > bar[0] && h > d * .5) bar = [h, f.t, gi, B.flesh.dom[skin[j]], g.c] } })
  })
  if (bar[0] > .12) out.push(`t=${bar[1].toFixed(1)} 第 ${bar[2]} 个零件（颜色 ${bar[4]}）的中心线在 ${bar[3]} 里面 ${(bar[0] * 10).toFixed(1)} 厘米`)
  if (wall[0] > .12) out.push(`t=${wall[1].toFixed(1)} 穿进墙 ${(wall[0] * 10).toFixed(1)} 厘米`)
  if (Math.abs(wrist[0]) > 48) out.push(`t=${wrist[1].toFixed(1)} 握着东西手腕折了 ${Math.round(wrist[0])} 度`)
  console.log(id.padEnd(28), '最直 ' + String(Math.round(straight)).padStart(3), held > 17 ? `撑着时弯 ${Math.round(held)}` : '', out.length ? ' ! ' + out.join('；') : '')
}
