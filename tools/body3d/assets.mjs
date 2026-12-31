// node assets.mjs 输出目录：生成 app 要的人体模型、着色器和每个动作的数据
import fs from 'node:fs'
import { MOVES } from './all.mjs'
import { body, pack } from './body.mjs'
import { PARENTS } from './rig.mjs'
import { bake } from './bake.mjs'
import { STAND } from './stand.mjs'
const out = process.argv[2].replace(/\/?$/, '/'), here = f => new URL(f, import.meta.url)
fs.rmSync(out + 'moves', { recursive: true, force: true }); fs.mkdirSync(out + 'moves', { recursive: true })
fs.writeFileSync(out + 'body.bin', pack()); fs.writeFileSync(out + 'body.json', JSON.stringify({ parents: PARENTS, heads: body().head.flat().map(x => +x.toFixed(4)) }))
for (const f of ['body.vert', 'body.frag', 'gear.vert', 'gear.frag']) fs.copyFileSync(here(f), out + f)
// “练了哪里”用的站姿，和每个动作练哪几块肌肉：[主要的, 顺带的]。单边的动作左右都要做，所以不分左右；只是绷着、搭把手的（brace）不算
const bare = L => [...new Set(L.map(g => g.split(':')[0]))]
fs.writeFileSync(out + 'stand.bin', bake(STAND.id, STAND))
fs.writeFileSync(out + 'muscles.json', `{"groups":${JSON.stringify(body().groups)},"moves":{\n${Object.keys(MOVES).sort().map(id => { const on = bare(MOVES[id].on), aid = bare(MOVES[id].aid.filter(g => !MOVES[id].brace.includes(g))).filter(g => !on.includes(g)); return `${JSON.stringify(id)}:${JSON.stringify([on, aid])}` }).join(',\n')}\n}}\n`)
let size = 0; for (const id in MOVES) { const b = bake(id); size += b.length; fs.writeFileSync(`${out}moves/${id}.bin`, b) }
console.log(Object.keys(MOVES).length, '个动作，共', Math.round(size / 1024), 'KB')
