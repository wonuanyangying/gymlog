// 蹲和弓步：杠铃、史密斯、哈克机、哑铃、徒手，还有行走类的周期动作
import { move, arms, legs, both, stand, toes, flat, ankle, middle, place, bodyAt, ANKLE } from '../move.mjs'
import { plane } from '../fit.mjs'
import { hang, lane, keys } from '../lib.mjs'
import { add, sub, mul, mix, mv, mt, bump, hop, ramp, norm, cross, euler, sin, cos, X, Y, Z } from '../math.mjs'
import { barbell, smith, dumbbell, dumbbells, box, cyl, tube, plate, wall, cable, step } from '../gear.mjs'

// 杠架在肩膀前面，两手交叉搭在杠上压住，手肘朝前抬高；上身比后背深蹲直得多
move('front-squat', { on: 'quads glutes / abs~ midBack~ adductors', effort: 'back', cam: [48, 9], ref: 'Front_Barbell_Squat',
  pose: t => ({ root: [0, mix(8.72, 4.4, t), 0], hips: [mix(1, 24, t)], chest: [mix(-1, 15, t)], head: [mix(0, 6, t)],
    ...arms(s => ({ on: 'chest', ...flat(s, [-s * 1.45, 14.35, 1.72], [-s * .8, .35, -.6], Y), curl: .3, pole: [s * .35, s > 0 ? .15 : -.55, 1] })),
    ...stand(2, 24), balance: { z: .4, loads: S => [[middle(S).o, 80]] } }),
  gear: S => barbell(middle(S).o) })

// 史密斯：杠只能沿竖轨上下，所以每一刻都把身体前后挪到让杠正好在轨道上；脚放在杠前面一点
const onRail = p => ({ ...p, root: add(p.root, [0, 0, -middle(place(p)).o[2]]) })
const backBar = arms(s => ({ on: 'chest', hand: [s * 3.45, 13.6, -.95], bar: [-s, 0, 0], pole: [s * 1.5, -1, -.6], fingers: [0, 1, -.7], soft: 20 }))
move('smith-squat', { on: 'quads glutes / hams~ adductors', effort: 'back', cam: [48, 9], ref: 'Smith_Machine_Squat',
  pose: t => onRail({ root: [0, mix(8.6, 4.45, t), 0], hips: [mix(1, 23, t)], chest: [mix(3, 20, t)], head: [mix(1, 7, t)], ...backBar, ...stand(1.9, 18, 2.1) }),
  gear: S => smith(0, middle(S).o[1]) })

// 史密斯分腿蹲：前后脚都不动，杠直上直下
move('smith-split-squat', { on: 'quads:L glutes:L / adductors:L hams:L', effort: 'back', cam: [58, 8], ref: 'Smith_Single-Leg_Split_Squat',
  pose: t => onRail({ root: [0, mix(8.05, 4.86, t), 0], hips: [mix(5, 9, t)], chest: [mix(4, 8, t)], head: [mix(1, 3, t)], ...backBar, legL: { foot: [1.06, ANKLE, 3.85], out: 4 }, legR: toes(-1.06, -3.4, mix(50, 70, t), { pole: [-.04, -.25, 1] }) }),
  gear: S => smith(0, middle(S).o[1]).filter((_, i) => i !== 11) })

// 两手各一只哑铃垂在身侧，手臂只是挂着
move('db-squat', { on: 'quads glutes / adductors hams~', effort: 'back', cam: [44, 9], ref: 'Dumbbell_Squat',
  pose: t => ({ root: [0, mix(8.74, 4.6, t), 0], hips: [mix(1, 33, t)], chest: [mix(2, 27, t)], head: [mix(1, 9, t)], ...hang({ dir: [mix(.2, .36, ramp(t, .1, .8)), -1, 0], elbow: 7, curl: 1 }), ...stand(1.55, 16), balance: { z: .5, loads: S => [[S.grip.L.o, 12], [S.grip.R.o, 12]] } }),
  gear: S => dumbbells(S) })

// 宽站、脚尖外开，两手托着哑铃上面那片，哑铃竖着垂在两腿之间
move('sumo-squat', { on: 'glutes adductors / quads hams~', effort: 'back', cam: [24, 8], ref: 'Plie_Dumbbell_Squat',
  pose: t => { const c = mix(2, 20, t); return { root: [0, mix(8.4, 4.75, t), 0], hips: [mix(3, 24, t)], chest: [c], head: [mix(1, 6, t)],
    ...arms(s => ({ on: 'chest', hand: add([0, 13.42, .16], add(mul([0, -cos(c), sin(c)], mix(5.3, 5.45, t)), mul([0, sin(c), cos(c)], mix(1.75, 1.1, t)))), fingers: [-s * .3, -cos(c), sin(c)], bar: [0, sin(c), cos(c)], r: .72, pole: [s, 0, -.4], curl: .75, soft: 7 })), ...legs(s => ({ foot: [s * 3.4, ANKLE, 0], out: 42, pole: [s * 1.4, 0, 1] })), balance: { z: .45 } } },
  gear: S => { const m = middle(S).o; return dumbbell(sub(m, [0, .7, 0]), Y, .66) } })

// 屁股往后坐，轻轻碰到箱子就站起来
const BOX = box([0, 1.74, -3.05], [2.3, 1.74, 1.95], 7, X, Y, .1)
move('box-squat', { on: 'glutes quads / hams~ adductors', keys: 56, effort: 'back', cam: [58, 9], ref: 'Box_Squat', tempo: [2.1, .4, 1.4, .6],
  pose: (t, k) => ({ root: [0, mix(8.74, 4.72, ramp(t, .2, 1)), 0], hips: [mix(1, 38, ramp(t, 0, .6))], chest: [mix(1, 32, ramp(t, 0, .6))], head: [mix(0, 11, t)],
    ...arms(s => ({ world: true, plane: mix(60, 86, t), elev: mix(8, 86, k.lag(.05)), elbow: mix(10, 8, t), pron: mix(18, 62, t), curl: .25, ext: mix(0, 6, t) })), ...stand(2.1, 20), balance: { z: .1 } }),
  gear: () => BOX })

// 后背贴墙，大腿水平、小腿竖直，坐住不动
const WALL = -2.25, wallFace = plane([0, 8, WALL + .1], Z, X, 7, 10)
move('wall-sit', { on: 'quads / glutes~ adductors', hold: true, cam: [56, 8],
  pose: () => ({ root: [0, 4.95, -.9], hips: [-2], chest: [0], head: [0], ...arms(s => ({ world: true, dir: [.16, -1, .1], elbow: 14, pron: 10, curl: .35 })), ...legs(s => ({ foot: [s * 1.35, ANKLE, 2.85], out: 8, pole: [s * .1, 1, .4] })), fit: [['torso', wallFace, .06]] }),
  gear: () => wall(WALL, 6, 9) })

// 哈克机：背和肩贴着滑板，滑板沿斜轨上下，脚踩在斜踏板上不动
const LEAN = 34, V = [0, cos(LEAN), -sin(LEAN)], N = [0, sin(LEAN), cos(LEAN)], HF = [0, 2.35, 3.6], TIP = 24, BACK = -1.3
const sled = (v, n, x = 0) => add(HF, add([x, 0, 0], add(mul(V, v), mul(N, n - 2.2)))), up = t => mix(7.45, 4.3, t)
move('hack-squat', { on: 'quads glutes / adductors hams~', effort: 'back', cam: [58, 9], ref: 'Hack_Squat',
  pose: t => { const root = sled(up(t), 0); const pad = plane(sled(up(t) + 4, BACK), N, X, 1.7, 9); return { root, hips: [-LEAN], chest: [-LEAN + 1], head: [-LEAN + 4],
    ...arms(s => ({ on: 'chest', hand: [s * 2.75, 12.9, 2.6], bar: [0, 1, -.2], pole: [s * .5, -1, -.4], soft: 20 })), ...legs(s => ({ foot: [s * 1.75, HF[1], HF[2]], footRot: [-TIP, s * 12, 0], pole: [s * .32, .4, 1] })), fit: [['torso', pad, .1]] } },
  gear: (S, t) => { const at = (x, v, n) => sled(up(t) + v, n, x), n = [0, cos(TIP), -sin(TIP)], f = [0, sin(TIP), cos(TIP)], foot = add(HF, add(mul(n, -.86), mul(f, .5))), low = .9, high = 15.6, q = -2.38
    return [box(at(0, 3.9, BACK - .3), [1.5, 5, .3], 0, X, V, .16), box(at(0, 3.9, BACK - .74), [2.4, 4.6, .14], 1, X, V, .05), box(at(0, 7.45, BACK + .24), [.85, .6, .26], 0, X, V, .16),
      ...both(s => { const h = S.grip[s > 0 ? 'L' : 'R'], u = add(h.o, mul(h.g, .6)); return [box(at(s * 1.45, 6.02, -.15), [.72, .34, 1.15], 0, X, V, .16), cyl(add(h.o, mul(h.g, -.65)), u, .16, 6), ...tube([u, add(u, mul(N, -3.2)), at(s * 2.2, 5.6, BACK - .74)], .13),
        cyl(at(s * 2.4, 6.2, BACK - .74), at(s * 4.4, 6.2, BACK - .74), .14, 3), plate(at(s * 3.4, 6.2, BACK - .74), X, 1.9, .42),
        cyl(sled(low, q, s * 2), sled(high, q, s * 2), .2, 3), ...tube([sled(high, q, s * 2), [s * 2, .22, sled(high, q)[2] + .6], [s * 2, .22, 5.6]], .22), ...tube([[s * 2, 1.95, 5.4], [s * 2, .22, 5.4]], .2)] }),
      ...tube([sled(high, q, -2), sled(high, q, 2)], .22), ...tube([[-2, .22, -7.6], [2, .22, -7.6]], .2), box(foot, [3, .14, 2.3], 1, X, n)] } })

// 两手在胸前合住，帮身体保持平衡
const clasp = (y = 12.2, z = 2.9) => arms(s => ({ on: 'chest', hand: [0, y, z], r: .3, bar: [s * .25, 1, .1], pole: [s * .7, -1, 0], curl: .55, soft: 20 }))

// 往左跨一大步，屁股往后坐到左脚上方；右脚不动，右腿伸直
move('side-lunge', { on: 'quads:L glutes:L / adductors hams:L', keys: 72, effort: 'back', cam: [22, 9], tempo: [2.0, .3, 1.7, .5],
  pose: t => { const go = ramp(t, 0, .44), down = ramp(t, .08, 1); const y = mix(8.72, 4.85, ramp(t, .14, 1)), z = mix(0, -2.05, down), tilt = mix(1, 36, down), h = add([0, y, z], mv(euler([tilt]), sub(bodyAt('thighR'), bodyAt('hips'))))
    // 迈出去的时候重心留在右脚附近，左脚踩实了身体才坐过去；坐下去以后右腿伸直，髋往左多远由右腿的长度决定
    const far = -1.1 - h[0] + Math.sqrt(Math.max(0, 8.26 ** 2 - (h[1] - ANKLE) ** 2 - h[2] ** 2)), x = mix(3 * go, far, ramp(t, .2, .76)); return { root: [x, y, z], hips: [tilt], chest: [mix(1, 29, down)], head: [mix(0, 8, down)], ...clasp(),
    legL: { foot: [mix(1.1, 8.4, go), ANKLE + .8 * hop(go), 0], out: mix(6, 18, go) }, legR: { foot: [-1.1, ANKLE, 0], out: 4 } } } })

// 行走弓步：人留在原地，地面往后走（像在传送带上），左右各一步是一圈。落脚、下沉、站起、后脚迈到前面
const STEP = 8.3, LOW = .13, LIFT = .78, EASE = .8, G = p => 2 * STEP * (p - EASE * Math.sin(4 * Math.PI * (p - LOW)) / (4 * Math.PI)), GV = p => 2 * STEP * (1 - EASE * Math.cos(4 * Math.PI * (p - LOW)))
const LAND = 3.9 + G(LOW) - G(0), ground = p => LAND - (G(p) - G(0))
function walk(x, p) {
  p = ((p % 1) + 1) % 1; if (p < LIFT) return { ...toes(x, ground(p) + 1.42, 68 * ramp(p, .37, .62), { pole: [0, -.15, 1] }), out: 3 }
  const w = 1 - LIFT, u = (p - LIFT) / w, a = ground(LIFT), h = (2 * u ** 3 - 3 * u * u + 1) * a + (u ** 3 - 2 * u * u + u) * -GV(LIFT) * w + (3 * u * u - 2 * u ** 3) * LAND + (u ** 3 - u * u) * -GV(0) * w
  return { ...toes(x, h + 1.42, mix(68, 0, ramp(u, 0, .8)), { pole: [0, -.15 * (1 - u), 1] }), foot: [x, ANKLE + 1.1 * bump(u ** .9), h], out: 3 }
}
move('walking-lunge', { on: 'quads glutes / hams adductors calves', cam: [62, 8], loop: 3.8, thumb: LOW, ref: 'Bodyweight_Walking_Lunge', belt: t => [0, G(0) - G(t)],
  gear: (S, t) => lane(t, { L: STEP, d: x => G(x) - G(0), per: 2, half: 9.4 }),
  pose: t => { const w = .5 - .5 * Math.cos(4 * Math.PI * (t - LOW)), side = Math.cos(2 * Math.PI * (t - LOW)); return { root: [0, mix(4.95, 8.72, w), 0], hips: [mix(7, 3, w), -side * 4], chest: [mix(6, 3, w), side * 5], head: [2], ...arms(s => ({ world: true, dir: [.24, -1, .04 - .34 * side * s], elbow: 28 + 8 * side * -s, pron: 8, curl: .45 })), legL: walk(1.0, t), legR: walk(-1.0, t + .5) } } })

// 弹力带侧走：一直半蹲，左脚往左跨开、右脚慢慢跟上，再右脚往右跨、左脚跟回来；两脚始终不并拢
const WIDE = 2.2, ring = S => { const side = s => { const a = S.P['thigh' + s], b = S.P['shin' + s], d = norm(sub(b, a)), k = s === 'L' ? 1 : -1; return { c: mix(a, b, .8), d, w: norm(cross(X, d)), k } }, L = side('L'), R = side('R'), arcs = q => [[-90, .74], [-42, .85], [0, .83], [40, .93], [66, .99], [95, .98]].map(([a, r]) => add(q.c, add([q.k * r * cos(a), 0, 0], mul(q.w, -r * sin(a))))), pts = [...arcs(L).map(p => [p, L.d]), ...arcs(R).reverse().map(p => [p, R.d])]
  return [-.21, -.07, .07, .21].flatMap(h => pts.map(([p, d], i) => { const [q, e] = pts[(i + 1) % pts.length]; return { ...cyl(add(p, mul(d, h)), add(q, mul(e, h)), .085, 8, .08), thin: 1 } })) }
move('band-walk', { on: 'glutes / quads~', cam: [24, 9], loop: 5.2, ref: 'Monster_Walk', thumb: .25,
  pose: t => { const r = (a, b) => ramp(t, a, b), out = r(.05, .2), follow = r(.3, .45), back = r(.55, .7), close = r(.8, .95), l = out - close, q = follow - back, up = (a, b) => .45 * (hop(a) + hop(b))
    // 身体左右在哪：抬哪只脚之前，先移到另一只脚上方
    const x = keys(t, [[0, -1.75], [.12, -1.85], [.25, 0], [.36, 1.85], [.5, 1.75], [.62, 1.85], [.75, 0], [.86, -1.85], [1, -1.75]])
    return { root: [x, 6.9, 0], hips: [24, 0, 0], chest: [20], head: [6], ...clasp(13.1, 3.3),
      legL: { foot: [1.8 + WIDE * (l - .5), ANKLE + up(out, close), 0], out: 6 }, legR: { foot: [-1.8 + WIDE * (q - .5), ANKLE + up(follow, back), 0], out: 6 }, balance: { z: .5 } } },
  gear: S => ring(S) })

// 跳绳：大臂贴着身体、几乎不动，两手跟着身体一起上下，只有手腕画小圈；前脚掌起跳落地，脚离地两三厘米，绳子从脚下过
const HANDS = [2.75, -.1, 2.6], TURN = t => 360 * (.5 - t)
move('jump-rope', { on: 'calves / quads forearm', cam: [34, 7, .9, -.04], loop: .75, ref: 'Rope_Jumping',
  pose: t => { const air = Math.max(0, 1 - ((t - .5) / .27) ** 2), sink = .5 + .5 * Math.cos(2 * Math.PI * t), a = TURN(t), y = 9.42 + .2 * air - .42 * sink; return { root: [0, y, .6], hips: [3], chest: [3], head: [2],
    ...arms(s => ({ hand: add([s * HANDS[0], y + HANDS[1], HANDS[2]], [0, -.14 * cos(a), .14 * sin(a)]), bar: [s, .25, .3], pole: [s * .1, -.6, -1], soft: 20 })),
    ...legs(s => { const q = toes(s * .52, 1.4, mix(30, 18, sink), { pole: [s * .1, 0, 1] }); return { ...q, foot: add(q.foot, [0, .28 * air, 0]) } }) } },
  gear: (S, t) => { const a = TURN(t), D = [0, -cos(a), sin(a)], ends = both(s => { const h = S.grip[s > 0 ? 'L' : 'R']; return [[add(h.o, mul(h.g, -.6)), add(h.o, mul(h.g, .75))]] }), [L, R] = ends.map(e => e[1]), mid = mix(L, R, .5), n = 18
    const at = i => { const q = -1 + 2 * i / n, base = mix(R, L, (q + 1) / 2); return add(base, mul(D, (mid[1] - .1) * (1 - Math.abs(q) ** 4.6))) }
    return [...ends.map(([p, q]) => cyl(p, q, .17, 8)), ...Array.from({ length: n }, (_, i) => cable(at(i), at(i + 1), .07, 0))] } })
