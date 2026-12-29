// 登记 moves 目录里的动作。FILES=chest,back 只载入这几个文件；不写就全部载入。任何文件出错都直接报出来。
import fs from 'node:fs'
import { fileURLToPath } from 'node:url'
import { MOVES } from './move.mjs'
const dir = new URL('./moves/', import.meta.url), list = process.env.FILES ? process.env.FILES.split(',').map(f => f + '.mjs') : fs.readdirSync(dir).filter(f => f.endsWith('.mjs')).sort()
/** 每个动作来自哪个文件。 */
export const FROM = {}
for (const f of list) { const before = new Set(Object.keys(MOVES)); try { await import(new URL(f, dir)) } catch (e) { e.message = `${f}：${e.message}`; throw e } for (const id in MOVES) if (!before.has(id)) FROM[id] = f }
/** 出图放哪：每人用自己的 WHO，互不覆盖。 */
export const OUT = fileURLToPath(new URL(`./out/${process.env.WHO ?? 'me'}/`, import.meta.url))
fs.mkdirSync(OUT, { recursive: true })
export { MOVES }
