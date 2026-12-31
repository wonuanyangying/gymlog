// 俯卧撑板：板横放在胸下面，两个握把插在板上，握着它撑，手腕不用往手背那边折
import { move, arms, legs, both, toes, boardAt } from '../move.mjs'
import { add, mul, mix, bump, sin, cos, X, Y } from '../math.mjs'
import { box, cyl, tube, mat } from '../gear.mjs'

// 握把离中间约 25 厘米、离地 11 厘米，略微内八（靠头那端往里收），手肘朝斜后方时小臂不用拧到底。on 是横杆上的点，k 正数往大拇指那头
const TOE = -7.6, GZ = 3.15, IN = 16, along = s => [-s * cos(IN), 0, sin(IN)], on = (s, k, y = 1.1) => add([s * 2.58, y, GZ], mul(along(s), k))
const handle = s => [cyl(on(s, -.7), on(s, .7), .2, 6, .06), ...both(k => [cyl(on(s, k * .56), on(s, k * .64), .22, 8, .02), ...tube([on(s, k * .68), on(s, k * .39, .3)], .1, 2), cyl(on(s, k * .39, .19), on(s, k * .39, .28), .15, 8, .03)])]
// 板上的孔：握把插在蓝色那组里，绿的、粉的是把手放窄用的
const hole = ([x, , z], c) => cyl([x, .19, z], [x, .215, z], .13, c, .01), holes = both(s => [[2.58, 8], [1.55, 10], [.56, 9]].flatMap(([x, c]) => [-.39, .39].map(k => hole(add([s * x, 0, GZ], mul(along(s), k)), c))))
// 手指朝下、往前偏 w 度，手掌压在横杆上，拳头只跟着小臂轻轻晃：手腕角度写死的话拳头会在杆上来回滚，拳头钉死的话到底时手腕又会往后折 22 度
const fist = (s, w) => ({ hand: on(s, .04), bar: along(s), r: .2, fingers: [s * sin(IN) * sin(w), -cos(w), cos(IN) * sin(w)] })
// 整个人像一块板绕着前脚掌转，脚跟也跟着往前滚：肩膀往前送，小臂才能一直接近竖直。boardAt 的膝盖弯着 12 度，身体往头那边挪 4 毫米腿就直了
const plank = t => { const heel = mix(50, 68, 1 - (1 - t) ** 3), { root, pitch } = boardAt(mix(7.15, 3.4, t), TOE, heel); return { root: add(root, mul([0, cos(pitch), sin(pitch)], .037)), hips: [pitch], chest: [pitch], head: [pitch - 12], ...legs(s => toes(s * .8, TOE, heel, { pole: [0, -1, .2] })) } }
move('handle-push-up', { on: 'chest / frontDelt triceps abs~', effort: 'back', still: true, cam: [44, 16], ref: 'Pushups', thumb: .35, tempo: [2.3, .3, 1.3, .6],
  pose: t => ({ ...plank(t), ...arms(s => ({ ...fist(s, mix(18, 7.5, t) + 12 * bump(t)), pole: [s * mix(.6, .72, t), .4, -1], soft: 8 })) }),
  gear: () => [mat(-9, GZ - 1.5), box([0, .1, GZ], [3.15, .1, 1.25], 0, X, Y, .05), ...holes, ...both(handle)] })
