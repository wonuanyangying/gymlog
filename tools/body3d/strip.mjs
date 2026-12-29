// zsh see.sh strip.mjs 1600 行数*250 动作id 水平角 [格数 起 止]：按时间顺序把一整圈切成一格一格，看中间过程用。起、止是 0 到 1，只看其中一段
import fs from 'node:fs'
import { MOVES, OUT } from './all.mjs'
import { play, camera } from './move.mjs'
import { page } from './view.mjs'
const [id, yaw, n = 16, a = 0, b = 1] = process.argv.slice(2), m = MOVES[id], cam = camera(m, play(m)), F = play(m, 240), whole = +a === 0 && +b === 1
fs.writeFileSync(OUT + 'strip.html', page(Array.from({ length: +n }, (_, i) => { const f = F[Math.min(239, Math.round((+a + (b - a) * i / (n - (whole ? 0 : 1))) * 240))]; return { S: f.S, gear: f.gear, move: m, work: f.work, cam: [+yaw, cam[1], ...cam.slice(2)], label: `${f.s.toFixed(2)}s t=${f.t.toFixed(2)}`, floor: m.floor } }), { cols: 8, w: 200, h: 250 }))
