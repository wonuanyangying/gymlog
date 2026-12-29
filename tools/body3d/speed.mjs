// node speed.mjs 动作id 骨头,骨头：每一帧某根骨头转多少度，找突然加速的地方
import { MOVES } from './all.mjs'
import { play } from './move.mjs'
import { BONES } from './body.mjs'
import { clamp } from './math.mjs'
const [id, list] = process.argv.slice(2), F = play(MOVES[id])
for (const n of list.split(',')) { const i = BONES.indexOf(n); console.log(n.padEnd(11), F.map((f, j) => { const p = F[(j + 1) % F.length].S.bones[i].q, q = f.S.bones[i].q; return String(Math.round(2 * Math.acos(clamp(Math.abs(p.reduce((t, x, k) => t + x * q[k], 0)))) * 57.3)).padStart(3) }).join(' ')) }
console.log('t×100'.padEnd(11), F.map(f => String(Math.round(f.t * 100)).padStart(3)).join(' ')); console.log('肘'.padEnd(10), F.map(f => String(Math.round(f.S.a.armL.elbow)).padStart(3)).join(' ')); console.log('腕转'.padEnd(9), F.map(f => String(Math.round(f.S.a.armL.pron)).padStart(3)).join(' '))
