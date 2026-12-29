// zsh see.sh rows.mjs 2240 行数*280 动作id,...：每个动作一行：主镜头的四个时刻，正面、侧面的起始和到位
import fs from 'node:fs'
import { MOVES, OUT } from './all.mjs'
import { play, camera } from './move.mjs'
import { page } from './view.mjs'
const ids = process.argv[2].split(','), cells = []
for (const id of ids) {
  const m = MOVES[id]; if (!m) { console.error('没有', id); continue }
  const F = play(m), cam = camera(m, F), at = t => m.loop ? F[Math.round(t * 29)] : F.slice(0, 15).reduce((a, b) => Math.abs(b.t - t) < Math.abs(a.t - t) ? b : a)
  const put = (f, c, label) => cells.push({ S: f.S, gear: f.gear, move: m, work: f.work, cam: c, label, floor: m.floor })
  for (const t of [0, .35, .7, 1]) put(at(t), cam, t ? `${t}` : id)
  for (const y of [0, 90]) for (const t of [0, 1]) put(at(t), [y, 5, ...cam.slice(2, 5), cam[5] * 1.04], (y ? '侧' : '正') + t)
}
fs.writeFileSync(OUT + 'rows.html', page(cells, { cols: 8, w: 280, h: 280 }))
