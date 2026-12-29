// zsh see.sh sheet.mjs 1600 1280 起 止：很多动作排在一张图上，每个动作两格（起始、到位），快速扫一遍有没有画坏的
import fs from 'node:fs'
import { MOVES, OUT } from './all.mjs'
import { play, camera } from './move.mjs'
import { page } from './view.mjs'
const cells = []; for (const id of Object.keys(MOVES).slice(+process.argv[2], +process.argv[3])) { const m = MOVES[id], F = play(m), cam = camera(m, F), at = t => m.loop ? F[Math.round(t * 15)] : F.slice(0, 15).reduce((a, b) => Math.abs(b.t - t) < Math.abs(a.t - t) ? b : a); for (const t of [0, 1]) cells.push({ S: at(t).S, gear: at(t).gear, move: m, work: at(t).work, cam, label: t ? '' : id, floor: m.floor }) }
fs.writeFileSync(OUT + 'sheet.html', page(cells, { cols: 10, w: 160, h: 160 }))
