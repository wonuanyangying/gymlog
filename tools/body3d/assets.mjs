// node assets.mjs 输出目录：生成 app 要的人体模型、着色器和每个动作的数据
import fs from 'node:fs'
import { MOVES } from './all.mjs'
import { body, pack } from './body.mjs'
import { PARENTS } from './rig.mjs'
import { bake } from './bake.mjs'
const out = process.argv[2].replace(/\/?$/, '/'), here = f => new URL(f, import.meta.url)
fs.rmSync(out + 'moves', { recursive: true, force: true }); fs.mkdirSync(out + 'moves', { recursive: true })
fs.writeFileSync(out + 'body.bin', pack()); fs.writeFileSync(out + 'body.json', JSON.stringify({ parents: PARENTS, heads: body().head.flat().map(x => +x.toFixed(4)) }))
for (const f of ['body.vert', 'body.frag', 'gear.vert', 'gear.frag']) fs.copyFileSync(here(f), out + f)
let size = 0; for (const id in MOVES) { const b = bake(id); size += b.length; fs.writeFileSync(`${out}moves/${id}.bin`, b) }
console.log(Object.keys(MOVES).length, '个动作，共', Math.round(size / 1024), 'KB')
