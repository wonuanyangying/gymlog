// node check.mjs [动作id,...]：整段动作扫一遍，挑出看得见的毛病。没写 ! 的是参考数字，写了 ! 的要改。
import { MOVES, FROM } from './all.mjs'
import { bake } from './bake.mjs'
import { play, camera } from './move.mjs'
import { body, BONES } from './body.mjs'
import { gap, FLOOR, center } from './fit.mjs'
import { partMatrix } from './gear.mjs'
import { add, sub, mul, dot, cross, len, norm, mix, angle, clamp } from './math.mjs'
const B = body(), LIMIT = { elbow: [0, 152], ext: [-75, 68], dev: [-34, 26], elev: [0, 184], knee: [0, 152], flex: [-32, 135], abd: [-28, 62], ankle: [-40, 74] }, r1 = x => x.toFixed(1)
/** 零件之间的距离：圆柱、方块到一个点有多远，里面是负数。 */
const solidOf = g => { const { m, s } = partMatrix(g); return { A: [m.slice(0, 3), m.slice(4, 7), m.slice(8, 11)], o: m.slice(12, 15), s, k: g.k } }
const away = (q, p) => { const d = sub(p, q.o), x = q.A.map(a => dot(d, a)); if (q.k === 'c') { const a = Math.hypot(x[0], x[2]) - q.s[0], b = Math.abs(x[1]) - q.s[1]; return Math.min(Math.max(a, b), 0) + Math.hypot(Math.max(a, 0), Math.max(b, 0)) } const e = x.map((v, i) => Math.abs(v) - q.s[i]); return Math.min(Math.max(...e), 0) + Math.hypot(...e.map(v => Math.max(v, 0))) }
const shell = q => { const L = []; if (q.k === 'c') { const n = Math.max(2, Math.ceil(q.s[1] * 2 / .35)); for (let i = 0; i <= n; i++) for (let j = 0; j < 9; j++) { const a = j * Math.PI / 4, r = j < 8 ? q.s[0] : 0; L.push(add(q.o, add(mul(q.A[1], q.s[1] * (2 * i / n - 1)), add(mul(q.A[0], r * Math.cos(a)), mul(q.A[2], r * Math.sin(a)))))) } return L }
  const n = [0, 1, 2].map(i => Math.max(1, Math.min(14, Math.ceil(q.s[i] * 4)))); for (let i = 0; i <= n[0]; i++) for (let j = 0; j <= n[1]; j++) for (let k = 0; k <= n[2]; k++) { const I = [i, j, k]; if (I.some((v, x) => v === 0 || v === n[x])) L.push(I.reduce((p, v, x) => add(p, mul(q.A[x], q.s[x] * (2 * v / n[x] - 1))), q.o)) } return L }
/** 没和地面、手、身体连上的零件：从每个零件出发，挨着的算一伙，一伙里没有一个碰到地、拿在手里、也不是套在身上的弹力带，就是悬在半空。 */
function loose({ gear, S }) {
  const P = gear.map(solidOf), L = P.map(shell), big = P.map(q => Math.hypot(q.s[0], q.s[1], q.s[2])), n = P.length, seen = new Set(), out = [], skin = B.flesh.points(S, B.flesh.part('body', '', 5))
  const touch = (i, j) => len(sub(P[i].o, P[j].o)) < big[i] + big[j] + .2 && (L[i].some(p => away(P[j], p) < .06) || L[j].some(p => away(P[i], p) < .06))
  for (let i = 0; i < n; i++) { if (seen.has(i)) continue; const Q = [i], C = []; seen.add(i); while (Q.length) { const a = Q.pop(); C.push(a); for (let b = 0; b < n; b++) if (!seen.has(b) && touch(a, b)) { seen.add(b); Q.push(b) } }
    if (!C.some(c => L[c].some(p => p[1] < .12) || ['L', 'R'].some(s => away(P[c], S.grip[s].o) < .4) || (gear[c].c === 8 && skin.some(p => away(P[c], p) < .12)))) out.push(C) }
  return out
}
export function check(id) {
  const m = MOVES[id], F = play(m), bad = [], say = [], few = F.filter((_, i) => i % 3 === 0), worst = (f, L = F) => Math.max(...L.map(f)), cm = x => (x * 10).toFixed(1)
  for (const g of [...m.on, ...m.aid]) if (B.groups.indexOf(g.replace(/:[LR]$/, '')) < 1) bad.push(`没有这个肌群 ${g}`)
  // 能不能打包进 app：每一帧的零件数量、种类、尺寸都要一样，总数别太多
  const kind = g => g.k + g.c + (g.k === 'c' ? g.r.toFixed(3) : g.h.map(x => x.toFixed(3))) + g.e.toFixed(3), odd = F.find(f => f.gear.length !== F[0].gear.length || f.gear.some((g, i) => kind(g) !== kind(F[0].gear[i])))
  if (odd) bad.push(`t=${odd.t.toFixed(1)} 的零件和第一帧对不上（数量、种类、粗细、颜色每一帧都要一样）`); if (F[0].gear.length > 60) bad.push(`零件 ${F[0].gear.length} 个，超过 60`)
  if (!bad.length) try { bake(id) } catch (e) { bad.push('打包失败：' + e.message) }
  // 器械有没有哪一段悬在半空；垫子有没有垫到头、背、小腿和脚
  for (const f of [F[0], F.reduce((a, b) => b.t > a.t + 1e-3 ? b : a)]) for (const C of loose(f)) { const w = `第 ${C.join('、')} 个零件悬在半空，没连到架子上`; if (!bad.includes(w)) bad.push(w) }
  { const pad = F[0].gear.find(g => g.k === 'b' && g.c === 4 && g.h[1] < .02); let w = [0]; if (pad) for (const [name, part] of [['头', 'head'], ['背和屁股', 'torso'], ['小腿', 'shins'], ['脚', 'feet']]) { const L = B.flesh.part(part, '', 3); for (const f of few) for (const p of B.flesh.points(f.S, L)) { const d = p[1] > .12 ? 0 : Math.max(Math.abs(p[2] - pad.o[2]) - pad.h[2], Math.abs(p[0] - pad.o[0]) - pad.h[0]); if (d > w[0]) w = [d, name, f.t] } } if (w[0] > .15) bad.push(`t=${w[2].toFixed(1)} ${w[1]}在垫子外面 ${cm(w[0])} 厘米`) }
  // 手脚够不够得着
  for (const [k, n] of [['handL','左手'],['handR','右手'],['footL','左脚'],['footR','右脚']]) { const d = worst(f => f.S.miss[k] ?? 0), prop = F.some(f => f.S.prop?.[k.at(-1)]) && k.startsWith('hand'); if (d > (prop ? .12 : .07)) bad.push(`${prop ? n[0] + '手肘' : n}差 ${cm(d)} 厘米够不到目标`) }
  // 贴合
  for (const f of [F[0], F.find(x => x.t > .98) ?? F[0]]) for (const [part, p, press = .08, side] of f.S.pose.fit ?? []) { if (part === 'prop') continue; const g = gap(f.S, part, p, side); if (g === null) bad.push(`t=${f.t.toFixed(1)} ${part} 不在面的范围里`); else if (g > .05 || g < -.3) bad.push(`t=${f.t.toFixed(1)} ${part} ${g > 0 ? '悬空' : '陷进'} ${cm(Math.abs(g))} 厘米`) }
  // 地面：不能有东西插进地里；不动的脚要踩实
  const low = few.map(f => { let y = 9, who = ''; for (const part of ['hands','fore','feet','shins','legs','torso','head']) { const g = gap(f.S, part, FLOOR); if (g !== null && g < y) { y = g; who = part } } return [y, who, f.t] }).sort((a, b) => a[0] - b[0])[0]
  if (low[0] < -.1) bad.push(`t=${low[2].toFixed(1)} ${low[1]} 插进地里 ${cm(-low[0])} 厘米`); 
  { const tip = B.flesh.part('hands', '', 2); let w = [0]; for (const f of few) B.flesh.points(f.S, tip).forEach((p, i) => { if (p[1] < w[0]) w = [p[1], B.flesh.dom[tip[i]], f.t] }); if (w[0] < -.07) bad.push(`t=${w[2].toFixed(1)} 手（${w[1]}）戳进地里 ${cm(-w[0])} 厘米`) }
  // 挂着、撑着双杠、躺在凳上，本来就离地；其余的必须踩着地
  const still = s => worst(f => len(sub(f.S.grip[s].o, F[0].S.grip[s].o))) < .05, held = F[0].S.pose.fit?.some(f => f[1]?.hw) || m.air || (still('L') && still('R') && F[0].S.grip.L.o[1] > 3)
  if (low[0] > .12 && !held) bad.push(`整个人离地最近还有 ${cm(low[0])} 厘米`)
  for (const s of ['L','R']) {
    const P = F.map(f => f.S.P['toe' + s]), move = Math.max(...P.map(p => len(sub(p, P[0])))); const y = Math.min(...F.map(f => gap(f.S, 'feet', FLOOR, s)))
    if (F[0].S.pose.balance && move < .06 && y > .1 && y < .6 && !F[0].S.pose['leg' + s]?.heel) bad.push(`${s === 'L' ? '左' : '右'}脚悬空 ${cm(y)} 厘米`)
    if (move < .5 && move > .12 && y < .5 && !m.loop) bad.push(`${s === 'L' ? '左' : '右'}脚在滑，挪了 ${cm(move)} 厘米`)
  }
  // 手脚贴着地的那几段不能滑：慢动作一帧隔得久，按时间加密抽样；人在原地走的，扣掉地面自己的移动
  { const G = play(m, Math.max(30, Math.min(240, Math.ceil(play(m, 2)[1].s * 2 * 20)))), n = G.length, belt = m.belt ?? (() => [0, 0]), turn = sub([...belt(1), 0], [...belt(0), 0])
    for (const [who, part] of [['左手', 'handL'], ['右手', 'handR'], ['左脚', 'toeL'], ['右脚', 'toeR']]) {
      const list = B.flesh.part(part.startsWith('hand') ? 'hands' : 'feet', part.at(-1), 3), low = G.map(f => B.flesh.points(f.S, list).reduce((y, p) => Math.min(y, p[1]), 9)), at = (i, laps) => { const f = G[i], q = belt(f.t); return [f.S.P[part][0] - q[0] - laps * turn[0], f.S.P[part][2] - q[1] - laps * turn[1]] }; let worst = [0]
      for (let i = 0; i < n; i++) { const o = at(i, 0); for (let j = i + 1; j < i + n && low[(j - 1) % n] < .035 && low[j % n] < .035; j++) { const q = at(j % n, j >= n ? 1 : 0), d = Math.hypot(q[0] - o[0], q[1] - o[1]); if (d > worst[0]) worst = [d, G[i].t] } }
      if (worst[0] > .36) bad.push(`t=${worst[1].toFixed(2)} 起${who}贴着地滑了 ${cm(worst[0])} 厘米`)
    } }
  // 器械插进身体
  const pts = B.flesh.part('body', '', 13), solid = f => f.gear.map((g, i) => [g, i]).filter(([g]) => !g.thin && g.c !== 5 && !(g.k === 'c' && g.r < .11)); let deep = [0]
  for (const f of F) { const V = B.flesh.points(f.S, pts); for (const [g, i] of solid(f)) { const { m: M, s } = partMatrix(g), ax = [M.slice(0, 3), M.slice(4, 7), M.slice(8, 11)], o = M.slice(12, 15); for (let q = 0; q < V.length; q++) { const d = sub(V[q], o); if (Math.abs(d[0]) > 12 || len(d) > Math.hypot(s[0], s[1], s[2])) continue; const l = ax.map(a => Math.abs(dot(d, a))), depth = g.k === 'c' ? (g.e > g.r * .9 ? g.r - Math.hypot(l[0], Math.max(0, l[1] - s[1] + g.r), l[2]) : Math.min(s[0] - Math.hypot(l[0], l[2]), s[1] - l[1])) : Math.min(s[0] - l[0], s[1] - l[1], s[2] - l[2]); if (depth <= 0) continue; const who = B.flesh.dom[pts[q]].replace(/[LR]$/, ''); if (/^(hand|f\d)/.test(who) && (g.r ?? 9) < .3) continue; const over = depth - (g.c === 0 || g.c === 4 ? .32 : .1); if (over > deep[0]) deep = [over, who, i, f.t, depth, g] } } }
  if (deep[0] > 0) bad.push(`t=${deep[3].toFixed(1)} 第 ${deep[2]} 个零件（${deep[5].k === 'c' ? '圆柱' : '方块'}，颜色 ${deep[5].c}）插进 ${deep[1]} ${cm(deep[4])} 厘米`)
  // 手穿进身体：每一帧先粗查，可疑的再用密一些的点细查，免得误报
  const near = (f, a, b) => {
    const A = B.flesh.points(f.S, a), C = B.flesh.points(f.S, b), n = b.map(i => { const q = f.S.dual[B.skin[i][0][0]].q, v = B.N[i], u = [q[0], q[1], q[2]]; return add(v, mul(cross(u, add(cross(u, v), mul(v, q[3]))), 2)) }); let w = [0]
    A.forEach((p, i) => { let k = -1, d = .5; C.forEach((q, j) => { const l = Math.abs(p[0] - q[0]) > d || Math.abs(p[1] - q[1]) > d ? 9 : len(sub(p, q)); if (l < d) { d = l; k = j } }); if (k >= 0) { const h = -dot(sub(p, C[k]), n[k]); if (h > w[0]) w = [h, B.flesh.dom[a[i]], B.flesh.dom[b[k]], f] } }); return w
  }, hands = (i, j) => B.flesh.part('hands', '', i).concat(B.flesh.part('fore', '', j)), skins = (i, j, k) => B.flesh.part('torso', '', i).concat(B.flesh.part('legs', '', j), B.flesh.part('head', '', k)), rough = [hands(17, 23), skins(11, 13, 17)], fine = [hands(4, 6), skins(3, 3, 5)]
  const inside = F.map(f => near(f, ...rough)).filter(w => w[0] > .07).sort((x, y) => y[0] - x[0]).slice(0, 4).map(w => near(w[3], ...fine)).sort((x, y) => y[0] - x[0])[0]
  if (inside?.[0] > .14) bad.push(`t=${inside[3].t.toFixed(1)} ${inside[1]} 穿进 ${inside[2]} ${cm(inside[0])} 厘米`)
  // 器械本身合不合理：硬杆不会伸缩；两手握同一根杆时手不能在上面滑；钢缆不穿身体；一拉配重就要动；绳头不能从手的一头跳到另一头
  { let long = [0]; F[0].gear.forEach((g, i) => { if (g.k !== 'c' || g.thin || g.aside) return; const L = F.map(f => len(sub(f.gear[i].b, f.gear[i].a))), d = Math.max(...L) - Math.min(...L); if (d > long[0]) long = [d, i, Math.min(...L), Math.max(...L)] }); if (long[0] > .25) bad.push(`第 ${long[1]} 个零件是硬杆，长度却从 ${cm(long[2])} 变到 ${cm(long[3])} 厘米，摆臂用 rod`)
    const on = (g, h) => { const d = norm(sub(g.b, g.a)), q = sub(h.o, g.a), t = dot(q, d); return t > 0 && t < len(sub(g.b, g.a)) && len(sub(q, mul(d, t))) < .16 && Math.abs(dot(d, h.g)) > .9 }, one = F[0].gear.some(g => g.k === 'c' && !g.thin && g.r < .25 && on(g, F[0].S.grip.L) && on(g, F[0].S.grip.R)) && F[0].S.curl.L > .8 && F[0].S.curl.R > .8, w = F.map(f => len(sub(f.S.grip.L.o, f.S.grip.R.o))); if (one && Math.max(...w) - Math.min(...w) > .15) bad.push(`两手握着同一根杆，手距却从 ${cm(Math.min(...w))} 变到 ${cm(Math.max(...w))} 厘米`)
    const slack = F.map(f => Math.max(0, ...f.gear.map(g => g.slack ?? 0))); if (Math.max(...slack) > .2) bad.push(`钢缆比静止长度短 ${cm(Math.max(...slack))} 厘米，开头一段配重不会动，把 pull 的第二个数改小`)
    F[0].gear.forEach((g, i) => { if (g.end && F.some(f => f.gear[i].end !== g.end)) bad.push('绳子的球头中途从手的一头跳到了另一头') })
    let cut = [0]; const all = B.flesh.part('trunk', '', 4).concat(B.flesh.part('legs', '', 4), B.flesh.part('head', '', 4), B.flesh.part('upper', '', 4)); for (const f of few) { const ropes = f.gear.filter(g => g.thin && g.k === 'c' && len(sub(g.b, g.a)) > 1); if (!ropes.length) break; const V = B.flesh.points(f.S, all); for (const g of ropes) { const L = len(sub(g.b, g.a)), u = norm(sub(g.b, g.a)); for (let t = .5; t < L - .5; t += .25) { const p = add(g.a, mul(u, t)); let k = -1, d = .9; V.forEach((q, j) => { if (Math.abs(q[0] - p[0]) > d || Math.abs(q[1] - p[1]) > d) return; const l = len(sub(q, p)); if (l < d) { d = l; k = j } }); if (k < 0) continue; const q = f.S.dual[B.skin[all[k]][0][0]].q, v = B.N[all[k]], c = [q[0], q[1], q[2]], h = -dot(sub(p, V[k]), add(v, mul(cross(c, add(cross(c, v), mul(v, q[3]))), 2))); if (h > cut[0] && h > d * .4) cut = [h, B.flesh.dom[all[k]], f.t] } } } if (cut[0] > .14) bad.push(`t=${cut[2].toFixed(1)} 钢缆从 ${cut[1]} 里面穿过去 ${cm(cut[0])} 厘米`)
    const sunk = Math.min(...few.map(f => B.flesh.points(f.S, B.flesh.part('upper', '', 5)).reduce((y, p) => Math.min(y, p[1]), 9))); if (sunk < -.26) bad.push(`大臂压进地里 ${cm(-sunk)} 厘米`) }
  // 手和小臂插进对侧的手臂：抱胸、交叉手的动作互相压着 3 厘米以内看不出来，再深就是插进去了
  const pairs = (i, j, k) => ['L', 'R'].map((s, n) => [B.flesh.part('hands', s, i).concat(B.flesh.part('fore', s, j)), B.flesh.part('upper', 'RL'[n], k).concat(B.flesh.part('fore', 'RL'[n], k))]), arms = [pairs(15, 21, 9), pairs(5, 7, 3)]
  const other = F.flatMap(f => arms[0].map(p => near(f, ...p))).filter(w => w[0] > .15).sort((x, y) => y[0] - x[0]).slice(0, 3).flatMap(w => arms[1].map(p => near(w[3], ...p))).sort((x, y) => y[0] - x[0])[0]
  if (other?.[0] > .34) bad.push(`t=${other[3].t.toFixed(2)} ${other[1]} 插进对侧 ${other[2]} ${cm(other[0])} 厘米`)
  // 并着腿、交叉腿时，一只脚插进另一只脚或小腿里
  { const pair = (i, j) => ['L', 'R'].map(k => B.flesh.part('feet', k, i).concat(B.flesh.part('shins', k, j))), rough = pair(7, 11), fine = pair(2, 4), top = few.map(f => near(f, ...rough)).filter(w => w[0] > .04).sort((x, y) => y[0] - x[0]).slice(0, 3).map(w => near(w[3], ...fine)).sort((x, y) => y[0] - x[0])[0]
    if (top?.[0] > .14) bad.push(`t=${top[3].t.toFixed(2)} ${top[1]} 插进另一条腿的 ${top[2]} ${cm(top[0])} 厘米`) }
  // 关节角度
  const rng = (limb, k) => { const v = F.map(f => f.S.a[limb][k]); return [Math.min(...v), Math.max(...v)] }, show = (limb, k) => rng(limb, k).map(x => Math.round(x)).join('~')
  for (const limb of ['armL','armR','legL','legR']) for (const k in F[0].S.a[limb]) { if (!LIMIT[k]) continue; const [a, b] = rng(limb, k); let [lo, hi] = LIMIT[k]; if (k === 'ext' && JSON.stringify(F[0].S.pose[limb] ?? {}).includes('fingers')) hi = m.wrist ?? 105; if (a < lo - .5 || b > hi + .5) bad.push(`${limb} ${k} 到了 ${Math.round(a < lo ? a : b)}，人做不到（${lo}~${hi}）`) }
  say.push(['L','R'].map(s => `${s} 肩抬 ${show('arm' + s, 'elev')} 肘 ${show('arm' + s, 'elbow')} 腕 ${show('arm' + s, 'ext')} | 屈髋 ${show('leg' + s, 'flex')} 膝 ${show('leg' + s, 'knee')} 踝 ${show('leg' + s, 'ankle')}`).join('\n    '))
  // 连贯：相邻两帧转得太猛，或者忽快忽慢
  const turn = BONES.map((b, i) => F.map((f, j) => { const p = F[(j + 1) % F.length].S.bones[i].q, q = f.S.bones[i].q; return 2 * Math.acos(clamp(Math.abs(p.reduce((t, x, k) => t + x * q[k], 0)))) * 180 / Math.PI })); let jump = [0]
  turn.forEach((L, i) => { if (/^f\d/.test(BONES[i])) return; L.forEach((x, j) => { const near = (L[(j + 29) % 30] + L[(j + 1) % 30]) / 2, d = x - near * 1.6; if (d > jump[0]) jump = [d, BONES[i], F[j].t, x] }) }); if (jump[0] > (m.snap ?? 9)) bad.push(`t=${jump[2].toFixed(1)} ${jump[1]} 突然转了 ${r1(jump[3])} 度，动作不连贯`)
  // 手里真的有东西
  for (const s of ['L','R']) { const f = few.find(f => f.S.curl[s] >= 1 && f.S.grip[s].r < .4 && !f.gear.some(g => g.k === 'c' && (() => { const h = f.S.grip[s], d = norm(sub(g.b, g.a)), q = sub(h.o, g.a), t = clamp(dot(q, d), 0, len(sub(g.b, g.a))); return len(sub(q, mul(d, t))) < .15 && (g.r > .5 || Math.abs(dot(d, h.g)) > .94) })())); if (f) bad.push(`t=${f.t.toFixed(1)} ${s === 'L' ? '左' : '右'}手握着拳，但手里没有把手`) }
  // 只有脚着地时，重心离脚踩的那块地方多远。迈步、跑跳那一瞬间本来就在外面，所以只写数字：慢动作里超过 15 厘米，真人会倒
  { const free = s => worst(f => len(sub(f.S.grip[s].o, F[0].S.grip[s].o))) > .05 || F[0].S.curl[s] < .8, foot = B.flesh.part('feet', '', 3), else_ = B.flesh.part('legs', '', 7).concat(B.flesh.part('torso', '', 9), B.flesh.part('head', '', 13), B.flesh.part('hands', '', 9))
    if (!F[0].S.pose.fit && !m.hold && !m.air && free('L') && free('R') && !F[0].gear.some(g => g.c === 5 || g.c === 0)) {
      const side = (o, a, b) => (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]), half = L => { const h = []; for (const p of L) { while (h.length > 1 && side(h.at(-2), h.at(-1), p) <= 0) h.pop(); h.push(p) } h.pop(); return h }; let far = [0]
      for (const f of F) { const on = B.flesh.points(f.S, foot).filter(p => p[1] < .12).map(p => [p[0], p[2]]).sort((a, b) => a[0] - b[0] || a[1] - b[1]); if (on.length < 4 || B.flesh.points(f.S, else_).some(p => p[1] < .4)) continue
        const h = [...half(on), ...half([...on].reverse())], c = center(f.S, f.S.pose.balance?.loads?.(f.S)), q = [c[0], c[2]]; if (h.every((a, i) => side(a, h[(i + 1) % h.length], q) >= 0)) continue
        const d = Math.min(...h.map((a, i) => { const b = h[(i + 1) % h.length], e = [b[0] - a[0], b[1] - a[1]], t = clamp(((q[0] - a[0]) * e[0] + (q[1] - a[1]) * e[1]) / (e[0] ** 2 + e[1] ** 2 || 1)); return Math.hypot(q[0] - a[0] - e[0] * t, q[1] - a[1] - e[1] * t) })); if (d > far[0]) far = [d, f] }
      if (far[0] > .5) say.push(`重心最远在脚外 ${cm(far[0])} 厘米（t=${far[1].t.toFixed(2)}，第 ${far[1].s.toFixed(1)} 秒）`)
    } }
  // 站着时重心在不在脚上
  if (F[0].S.pose.balance) { const { loads } = F[0].S.pose.balance, z = F.map(f => center(f.S, loads?.(f.S))[2]); say.push(`重心前后 ${r1(Math.min(...z))}~${r1(Math.max(...z))}`) }
  return { bad, say, frames: F, cam: camera(m, F) }
}
if (process.argv[1]?.endsWith('check.mjs')) {
  const ids = process.argv[2] ? process.argv[2].split(',') : Object.keys(MOVES); let n = 0
  for (const id of ids) { if (!MOVES[id]) { console.log(`! 没有 ${id}`); continue } const { bad, say, cam } = check(id); n += bad.length; console.log(`${id}  镜头高 ${cam[5]}`); say.forEach(x => console.log('    ' + x)); bad.forEach(x => console.log('  ! ' + x)) }
  console.log(`${ids.length} 个动作，${n} 处要改`)
}
