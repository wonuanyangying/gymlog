// 把动作打包成 app 读的小文件：开头一段 json，后面是 16 位整数。骨骼只存相对父骨的旋转，不动的骨头和零件只存一份。
import { MOVES, play, clock, camera } from './move.mjs'
import { body, BONES } from './body.mjs'
import { PARENTS } from './rig.mjs'
import { qmul, qinv, quat, cols, cross } from './math.mjs'
/** 一个循环存多少个关键帧。动作快、步骤多的在动作里写 keys 加密。 */
const KEYS = 40
export function bake(id, m = MOVES[id]) {
  const F = play(m, m.keys ?? KEYS), B = body(), n = F.length, nums = [], P = v => Math.max(-32767, Math.min(32767, Math.round(v * 1000))), Q = v => Math.max(-32767, Math.min(32767, Math.round(v * 32767)))
  const put = list => { const at = nums.length; nums.push(...list); return at }, same = L => L.every(v => v.every((x, i) => Math.abs(x - L[0][i]) < 2e-4))
  // 相邻两帧的四元数取同一侧，插值才不会绕远路
  const local = BONES.map((_, b) => { let last; return F.map(({ S }) => { const q0 = S.bones[b].q, p = PARENTS[b]; let q = p < 0 ? q0 : qmul(qinv(S.bones[p].q), q0); if (last && q.reduce((t, x, i) => t + x * last[i], 0) < 0) q = q.map(x => -x); return last = q }) })
  const root = same(F.map(f => f.S.P.hips)) ? [put(F[0].S.P.hips.map(P)), 0] : [put(F.flatMap(f => f.S.P.hips.map(P))), 1]
  const bones = local.map(L => same(L) ? [put(L[0].map(Q)), 0] : [put(L.flat().map(Q)), 1])
  const parts = F[0].gear.map((g, i) => {
    const L = F.map(f => f.gear[i]); if (L.some(x => !x || x.k !== g.k)) throw Error(`${id}: 第 ${i} 个零件不是每一帧都有`)
    if (g.k === 'c') { const v = L.map(x => [...x.a, ...x.b]), s = same(v); return { k: 1, c: g.c, r: g.r, e: g.e, at: put((s ? v[0] : v.flat()).map(P)), move: s ? 0 : 1 } }
    let last; const v = L.map(x => { let q = quat(cols(x.x, x.y, cross(x.x, x.y))); if (last && q.reduce((t, y, j) => t + y * last[j], 0) < 0) q = q.map(y => -y); last = q; return [...x.o, ...q] }), s = same(v)
    return { k: 0, c: g.c, h: g.h.map(x => +x.toFixed(3)), e: g.e, at: put((s ? [v[0]] : v).flatMap(x => [...x.slice(0, 3).map(P), ...x.slice(3).map(Q)])), move: s ? 0 : 1 }
  })
  // 肌群的编号，只有左侧加 100、只有右侧加 200
  const groups = L => L.map(x => { const [name, side] = x.split(':'), g = B.groups.indexOf(name); if (g < 1) throw Error(`${id}: 没有这个肌群 ${x}`); return g + (side === 'L' ? 100 : side === 'R' ? 200 : 0) })
  const head = { T: +clock(m).T.toFixed(3), n, cam: camera(m, F), on: groups(m.on), aid: groups(m.aid), work: F.map(f => +f.work.toFixed(2)), root, bones, parts, ...(m.floor ? { floor: m.floor } : {}) }
  const text = Buffer.from(JSON.stringify(head)), pad = (4 - text.length % 4) % 4, out = Buffer.alloc(4 + text.length + pad + nums.length * 2); out.writeUInt32LE(text.length, 0); text.copy(out, 4); nums.forEach((x, i) => out.writeInt16LE(x, 4 + text.length + pad + i * 2)); return out
}
