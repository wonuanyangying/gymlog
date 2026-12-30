// 健身房的长木棍：木棍绕肩、木棍贴背屈髋。木棍直径 2.5 厘米：绕肩用长的那根，1.7 米；贴背用短的，1.42 米
import { move, arms, stand, place, bodyAt } from '../move.mjs'
import { body } from '../body.mjs'
import { keys } from '../lib.mjs'
import { add, sub, mul, mix, mv, len, sin, cos } from '../math.mjs'
import { cyl } from '../gear.mjs'

const stick = (a, b) => cyl(a, b, .125, 7)

// ---------- 木棍绕肩 ----------
// 两手各离中间 63 厘米。握得宽，手臂是从身体两侧绕过去的，肩膀往后张的角度真人才做得到
const GRIP = 6.3, BEND = 7, SH = bodyAt('upArmL'), A1 = len(sub(bodyAt('foreArmL'), SH)), A2 = len(sub(bodyAt('handL'), bodyAt('foreArmL'))), REACH = Math.sqrt(A1 * A1 + A2 * A2 + 2 * A1 * A2 * cos(BEND))
const tall = { root: [0, 8.86, -.42], hips: [0], chest: [0], head: [0], ...stand(1.1, 8) }, moved = sub(tall.root, bodyAt('hips')), wide = (GRIP - SH[0]) / 5.9, tight = Math.sqrt(1 - wide * wide)
/**
 * 两手抓着棍子从身前绕到身后，手跟着翻将近一整圈，没有一个关节转得了这么多，只能几处分着转。棍子绕到多少度时 [大臂, 滚, 斜] 各是多少：
 *   大臂 绕自己转了多少：0 是垂着手、肘尖朝后，90 是侧平举、肘尖朝下。往上举时慢慢往外转，过了头顶就停在这附近，和手臂绕环一样多。再多，肩膀前面的皮肤会被拖歪，肘尖会跑到前面，像反关节
 *   滚   棍子在手里滚了多少。剩下的归前臂翻，可前臂翻到手心朝上就到头了，也就是 90 度，绕到 300 度差不多用完，后面全靠棍子在松开的手里滚
 *   斜   棍子斜着穿过手掌多少。握得宽，不斜的话手腕要往旁边掰过头；到身后手腕已经弯着，只能再斜一些
 * 肘尖在身后朝下、朝里，回不到起点的朝后，两条路都走不通：大臂往回转，前臂就得拧到 190 度，真人最多 90 度；大臂往前接着转一圈，肩膀的皮肤会在半路突然翻个面
 */
const TURN = [[20, [-20, 0, 36]], [90, [38, 0, 36]], [150, [67, 0, 36]], [180, [73, 6, 36]], [250, [71, 34, 42]], [300, [75, 62, 50]], [344, [84, 85, 65]]]
/** 棍子绕到 a 度时的两条手臂和棍子正中（mid）：0 正下方，90 正前方，180 头顶，270 正后方。棍子离肩膀多远（r）由“手肘只弯 7 度”算出来，肩膀抬高时棍子跟着高一点。 */
function around(a) {
  const [twist, roll, slant] = keys(a, TURN), ring = x => [0, -cos(x), sin(x)], out = ring(a), go = [0, sin(a), cos(a)], grip = ring(a - roll), q = a - twist
  // 棍子越滚越靠近指尖，最多挪 1.5 厘米，拇指和食指跟着收拢，在棍子外面合成一个圈：手是松松圈着棍子，不是攥死，也不是摊开托着
  const loose = roll / 85, mid = r => add([0, SH[1], SH[2]], mul(out, r)), at = (s, r) => add([s * GRIP, 0, 0], sub(mid(r), mul(grip, .15 * loose)))
  // 把手画粗一点（r）、拇指往手心收（thumbUp），拇指才扣在棍子外面，不从中间穿过去。curl 写 1 会被 check 当成攥拳，要求棍子和手掌垂直
  const arm = (s, r) => ({ on: 'chest', hand: at(s, r), bar: add([-s * cos(slant), 0, 0], mul(grip, sin(slant))), fingers: add([s * sin(slant), 0, 0], mul(grip, cos(slant))), pole: add(mul(add([s * tight, 0, 0], mul(out, -wide)), sin(q)), mul(go, -cos(q))), soft: 4, r: .23 - .04 * loose, curl: .99, thumbUp: -15 - 10 * loose, shrug: 4 * sin(a / 2) ** 2 })
  let r = 3.9; for (let i = 0; i < 8; i++) { const S = body().solve({ ...tall, armL: arm(1, r) }), wrist = add(add(at(1, r), moved), sub(S.P.handL, S.grip.L.o)); r += (REACH - len(sub(wrist, S.P.upArmL))) / tight }
  return { ...arms(s => arm(s, r)), mid: add(mid(r), moved) }
}
/** t 本来是两头慢、中间最快，正好快在最吃力的过头顶。先换算回“这一程的时间过了几成”，再自己排：身前往上快一点，从头顶到身后一直慢。 */
const spent = t => { let a = 0, b = 1; for (let i = 0; i < 40; i++) { const x = (a + b) / 2; x * x * x * (10 - 15 * x + 6 * x * x) < t ? a = x : b = x } return b }
const PATH = [[0, 21], [.1, 45], [.31, 142], [.41, 182], [.65, 255], [.8, 301], [.93, 336], [1, 340.5]]
// 从肚子前面绕到后腰后面，两头都离身体 1 厘米左右；握得这么宽，手臂垂直了棍子也只到裤腰上面，够不到屁股。只有肩膀在动，腰和头不动
move('stick-pass', { on: 'frontDelt sideDelt rearDelt chest / traps', cam: [22, 6], tempo: [4.4, .5, 4.4, .6], still: true, keys: 120, thumb: .22, work: () => .7,
  pose: t => ({ ...tall, ...around(keys(spent(t), PATH)) }),
  gear: S => stick(add(S.pose.mid, [-8.5, 0, 0]), add(S.pose.mid, [8.5, 0, 0])) })

// ---------- 木棍贴背屈髋 ----------
// 棍子竖在正中线上，z = BACK。躯干各段和棍子的夹角从头到尾不变，所以后脑勺、上背、屁股一直贴着它。髋多倾 9.1 度是腰自然的弯，脖子往后收 16.2 度是收下巴：这两个数和 BACK 是按三个点都正好碰到棍子（差不到半毫米）解出来的，改一个另外两个也要重解
const BACK = -.92, trunk = a => ({ hips: [a + 9.1], arch: 6, chest: [a], neck: [a - 16.2], head: [a] })
/** 膝盖弯 knee 度、重心又在脚掌中间时，髋该多高。 */
function hinged(knee, p) { let y = 8.75; for (let i = 0; i < 5; i++) y += (place({ ...p, root: [0, y, -.5] }).a.legL.knee - knee) * .011; return { ...p, root: [0, y, -.5] } }
// 右手从脖子后面握，手心朝前；左手从腰后面握，手背贴着腰。镜头放在左后方一点：正左边和左前方看，背和手臂会挡住棍子
move('stick-hinge', { on: 'hams glutes / lowBack', effort: 'back', cam: [108, 9], tempo: [2.4, .4, 1.6, .6], still: true,
  pose: t => hinged(mix(15, 21, t), { ...trunk(mix(0, 60, t)), ...stand(1.1, 4), balance: { z: mix(.42, .5, t) },
    armR: { on: 'chest', hand: [0, 14.5, BACK], bar: [0, -1, 0], fingers: [.93, -.3, -.22], pole: [-1, .4, .5], soft: 20, r: .135 },
    armL: { on: 'chest', hand: [0, 10.35, BACK], bar: [0, 1, 0], fingers: [-.87, -.28, .5], pole: [1, -.1, -.4], soft: 20, r: .135 } }),
  gear: S => { const at = y => add(S.P.chest, mv(S.R.chest, sub([0, y, BACK], bodyAt('chest')))); return stick(at(3.4), at(17.6)) } })
