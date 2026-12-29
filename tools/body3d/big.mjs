// zsh see.sh big.mjs 1600 行数*400 动作id [水平角,水平角] [t,t,t,t]：一个动作放大看，一个角度一行四格。t 不写就取 0 .35 .7 1；周期动作取一圈里的四个时刻
import fs from 'node:fs'
import { MOVES, OUT } from './all.mjs'
import { play, camera } from './move.mjs'
import { page } from './view.mjs'
const m = MOVES[process.argv[2]], cam = camera(m, play(m)), F = play(m, 120), up = m.loop ? F : F.slice(0, F.findIndex(f => f.t > .999) + 1), yaws = (process.argv[3] ?? `${cam[0]},${cam[0] + 90}`).split(',').map(Number), ts = (process.argv[4] ?? (m.loop ? '0,.25,.5,.75' : '0,.35,.7,1')).split(',').map(Number), cells = []
for (const y of yaws) for (const t of ts) { const f = m.hold ? F[0] : up.reduce((a, b) => Math.abs(b.t - t) < Math.abs(a.t - t) ? b : a); cells.push({ S: f.S, gear: f.gear, move: m, work: f.work, cam: [y, cam[1], ...cam.slice(2)], label: `t=${f.t.toFixed(2)} ${y}°`, floor: m.floor }) }
fs.writeFileSync(OUT + 'big.html', page(cells, { cols: 4, w: 400, h: 400 }))
