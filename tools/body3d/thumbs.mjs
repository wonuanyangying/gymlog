// 小图：每个动作最有代表性的一刻，透明底。zsh thumbs.sh 输出目录 会截图、切开、存成 webp，浅色深色各一套
import fs from 'node:fs'
import { MOVES, OUT } from './all.mjs'
import { play, camera } from './move.mjs'
import { page } from './view.mjs'
const COLS = 14, W = 240, ids = Object.keys(MOVES).sort(), cells = ids.map(id => { const m = MOVES[id], F = play(m), t = m.thumb ?? 1, f = m.loop ? F[Math.round(t * 30) % 30] : F.slice(0, 15).reduce((a, b) => Math.abs(b.t - t) < Math.abs(a.t - t) ? b : a); return { S: f.S, gear: f.gear, move: m, work: .8, cam: camera(m, F, [f]), floor: m.floor } })
const opt = { cols: COLS, w: W, h: W, bg: [0, 0, 0, 0], labels: false }
fs.writeFileSync(OUT + 'thumbs.html', page(cells, opt)); fs.writeFileSync(OUT + 'thumbs-dark.html', page(cells, { ...opt, gearDark: process.argv[2].split(',').map(Number) }))
fs.writeFileSync(OUT + 'thumbs.txt', ids.join(' ')); console.log(COLS * W, Math.ceil(ids.length / COLS) * W)
