// 真人动作照片（free-exercise-db，公有领域），只用来对照，不进 app。
//   node refs.mjs find 关键词...            按英文名找编号（会联网读一次动作清单）
//   zsh see.sh refs.mjs 1600 行数*300 编号,...        看起始和到位的照片，一行两个动作
//   zsh see.sh refs.mjs 1600 行数*300 =动作id,...     左边照片，右边我们画的（要在动作里写 ref）
import fs from 'node:fs'
import { OUT } from './all.mjs'
const url = (id, n) => `https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises/${id}/${n}.jpg`, a = process.argv.slice(2)
if (a[0] === 'find') { const DB = await (await fetch('https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/dist/exercises.json')).json(), w = a.slice(1).map(x => x.toLowerCase()); for (const x of DB) if (w.every(q => (x.name + ' ' + (x.equipment ?? '') + ' ' + x.primaryMuscles).toLowerCase().includes(q))) console.log(x.id, '|', x.equipment, '|', x.primaryMuscles.join('/')) }
else if (a[0].startsWith('=')) {
  const { MOVES } = await import('./all.mjs'), { play, camera } = await import('./move.mjs'), { page } = await import('./view.mjs'), ids = a[0].slice(1).split(','), cells = []
  for (const id of ids) { const m = MOVES[id], F = play(m), cam = camera(m, F), end = F.reduce((x, y) => y.t > x.t + 1e-3 ? y : x); for (const f of [F[0], end]) cells.push({ S: f.S, gear: f.gear, move: m, work: f.work, cam, label: id }) }
  fs.writeFileSync(OUT + 'refs.html', page(cells, { cols: 2, w: 300, h: 300 }).replace('<canvas', `<section style="position:absolute;left:640px;top:0">${ids.map((id, i) => `<div style="position:absolute;top:${i * 300}px;left:0;width:960px">${[0,1].map(n => MOVES[id].ref ? `<img style="height:280px;max-width:470px" src="${url(MOVES[id].ref, n)}">` : '没有照片').join('')}</div>`).join('')}</section><canvas`))
} else fs.writeFileSync(OUT + 'refs.html', `<body style="margin:0;font:13px sans-serif;background:#fff">${a[0].split(',').map(id => `<div style="display:inline-block;width:795px;height:300px;vertical-align:top"><b>${id}</b><br>${[0,1].map(n => `<img style="height:275px;max-width:390px" src="${url(id, n)}">`).join('')}</div>`).join('')}`)
