// 热身区的立式沙袋：轻打沙袋，左直拳、右直拳，护着停一下
import { move, both, onBall, ANKLE } from '../move.mjs'
import { body } from '../body.mjs'
import { twisted } from '../lib.mjs'
import { add, sub, mul, mix, norm, sin, cos, ramp, bump, X } from '../math.mjs'
import { cyl, box, tube, turn } from '../gear.mjs'

// ---------- 沙袋 ----------
// 照着他健身房那个画：黑圆柱直径 40 厘米，从 45 到 180 厘米高；底座是黑圆墩。身上的数字圈画成白圆片，隔 60 度一列。HIT 拳头打在多高
const BZ = 11.15, RB = 2, HIT = 12.5
const disc = (a, y) => { const at = k => [k * sin(a), y, BZ + k * cos(a)]; return cyl(at(RB - .16), at(RB + .03), .64, 3, .06) }
const BAG = [cyl([0, 4.4, BZ], [0, 18, BZ], RB, 0, .12), ...[120, 180, 240, 300].flatMap(a => [15.2, HIT, 9.8, 7.1].map(y => disc(a, y)))]
const BASE = [cyl([0, 0, BZ], [0, .95, BZ], 3, 2, .14), cyl([0, .2, BZ], [0, 4.5, BZ], 2.75, 2, 1)]

// ---------- 拳套 ----------
/** 握点到拳套最前面多远。 */
const FRONT = .78
/** 蓝色拳头加拇指，白色护腕，跟着手走。手本来就在拳套里，写 thin，检查时不算器械插进身体。 */
const gloves = S => both(s => {
  const k = s > 0 ? 'L' : 'R', h = S.grip[k], w = S.P['hand' + k], f = norm(sub(w, S.P['foreArm' + k])), at = (d, g, p) => add(h.o, add(mul(h.d, d), add(mul(h.g, g), mul(h.palm, p))))
  return [box(at(FRONT - .8, 0, -.1), [.68, .64, .8], 8, h.g, h.palm, .56), cyl(at(-.95, 0, -.15), at(.05, 0, -.08), .58, 8, .3), ...tube([at(-.6, .55, .2), at(.05, .72, .3)], .29, 8), cyl(add(w, mul(f, .1)), add(w, mul(f, -.85)), .53, 3, .1)].map(g => ({ ...g, thin: 1 }))
})
/** 手腕不折：先解一遍看小臂朝哪，拳头再顺着它摆。roll 0 是两手手心相对，90 是手心朝下。 */
function straight(p) {
  for (let i = 0; i < 3; i++) { const P = body().solve(p).P; for (const s of [1, -1]) { const k = s > 0 ? 'L' : 'R', a = p['arm' + k], f = norm(sub(P['hand' + k], P['foreArm' + k])); a.bar = add(mul(norm([0, f[2], -f[1]]), cos(a.roll)), mul(norm([-s * f[2], 0, s * f[0]]), sin(a.roll))) } }
  return p
}

// ---------- 出拳 ----------
/** go：从 a 到 b 秒出去，c 到 d 秒回来。kick：沙袋挨一下轻轻一晃，不来回摆。 */
const go = (x, a, b, c, d) => ramp(x, a, b) * (1 - ramp(x, c, d)), kick = x => x > 0 ? x / .12 * Math.exp(1 - x / .12) : 0
const T = 3, JAB = .6, CROSS = 1.45
/** 第 c 秒每一部分走到哪。右拳的力气从脚来：脚跟和胯先转，肩膀跟上，拳头最后到；左拳只带一点肩（lead）。rest 是停的时候吸一口气。 */
const beat = c => ({ jab: go(c, .2, JAB, .64, 1.04), lead: go(c, .16, .56, .64, 1.04), foot: go(c, .96, 1.34, 1.5, 1.95), hip: go(c, .98, 1.38, 1.5, 1.95), chest: go(c, 1.02, 1.43, 1.5, 1.92), cross: go(c, 1.05, CROSS, 1.49, 1.89), rest: bump((c - 1.92) / 1.08) })
move('bag-punch', { on: 'frontDelt obliques / triceps chest calves:R', cam: [-68, 9, 1.14, .015], loop: T, thumb: .2, keys: 100, snap: 30, still: true,
  work: t => { const { jab, cross } = beat(t * T); return .55 + .4 * Math.max(jab, cross) },
  pose: t => {
    const { jab, lead, foot, hip, chest, cross, rest } = beat(t * T)
    const p = { root: [.15 * hip, 8.42 - .08 * hip - .08 * rest, -.75 + .49 * lead + .385 * hip], hips: [2 + 2 * hip, -26 - 5 * lead + 44 * hip], chest: twisted(6 + 3 * lead + 7 * chest - 1.5 * rest, -32 - 14 * lead + 64 * chest), arch: -8, head: [9 + 2 * chest, -4 + 4 * chest],
      legL: { foot: [1.1, ANKLE, 2.3], out: -12 }, legR: onBall(-1, -1.9, -2.2, { out: mix(38, 0, foot), heel: mix(14, 40, foot) }) }
    // 护着的时候两个手肘都垂在肋骨前面：胸口是侧着的，左肘要跟着胸口转，不然会张到身体外面去
    const down = chest => [mix(-.2, .2, chest), mix(.1, -.2, chest)]
    // 护手的位置跟着头：右手挨着下巴，左手在前面半个拳套，出右拳时左手也收到下巴边。拳头从这里走直线，落在沙袋正面偏 7 度的地方，小臂正好对着沙袋中心
    const o = body().solve(p).P.head, arm = (s, guard, e) => ({ hand: mix(add(o, guard), [s * sin(7) * (RB + FRONT), HIT, BZ - cos(7) * (RB + FRONT)], e), bar: X, roll: mix(-10, 90, ramp(e, .3, 1)), pole: [s * mix(s > 0 ? down(chest)[0] : .2, .7, e), -1, mix(s > 0 ? down(chest)[1] : -.2, 0, e)], soft: 8, reach: 7 * e, shrug: 4 * e + 2 * rest })
    return straight({ ...p, armL: arm(1, [1.1, -.95, 2.1 - .4 * chest], jab), armR: arm(-1, [-1.2, -.95, 1.45], cross) })
  },
  gear: (S, t) => [BASE, turn(BAG, kick(t * T - JAB) + 1.4 * kick(t * T - CROSS), [0, 4.5, BZ], X), gloves(S)] })
