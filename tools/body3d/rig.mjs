// 骨骼求解：给出躯干姿态、手和脚怎么放，算出每根骨头的朝向和位置。
import { BONES } from './mesh.mjs'
import { X, Y, Z, add, sub, mul, dot, cross, len, norm, orth, deg, sin, cos, clamp, mix, ramp, angle, mv, mt, mm, cols, axis, euler, basis, between, quat, slerp, twist } from './math.mjs'

const UP = { spineLo: 'hips', spineMid: 'spineLo', chest: 'spineMid', neck: 'chest', head: 'neck', clav: 'chest', armRoot: 'clav', upArm: 'clav', foreArm: 'upArm', wristTwist: 'foreArm', hand: 'wristTwist', legRoot: 'hips', thigh: 'hips', shin: 'thigh', foot: 'shin', toe: 'foot', ...Object.fromEntries([1,2,3,4,5].flatMap(k => [[`f${k}A`, 'hand'], [`f${k}B`, `f${k}A`], [`f${k}C`, `f${k}B`]])) }
export const parentOf = b => { if (UP[b]) return UP[b]; const s = b.at(-1), a = UP[b.slice(0, -1)]; return a && (UP[a + s] || !['chest','hips'].includes(a) ? a + s : a) }
export const PARENTS = BONES.map(b => BONES.indexOf(parentOf(b) ?? ''))

/** 肩胛的配合：手臂每抬 2 度肩胛约转 1 度，前伸时肩胛往前，手肘拉到身后时往后收。dir 是上臂方向（胸口坐标），抬高、前伸的角度都按左边算。 */
function scapula(dir, a) {
  const e = deg(Math.acos(clamp(-dir[1], -1, 1))), z = dir[2]
  return { lift: 21 * ramp(e, 35, 170) + (a.shrug ?? 0), fwd: (z > 0 ? 7 * z * z : -15 * z * z) + (a.reach ?? 0) }
}

export function makeRig(m) {
  const H = Object.fromEntries(BONES.map((b, i) => [b, m.head[i]])), dir = (a, b) => norm(sub(H[b], H[a])), G = {}
  for (const s of ['L','R']) {
    const d = dir('hand' + s, 'f3A' + s), g = orth(sub(m.joint(`finger2-1.${s}____head`), m.joint(`finger5-1.${s}____head`)), d), palm = s === 'L' ? cross(d, g) : cross(g, d)
    const at = v => { const q = sub(v, H['hand' + s]); return [dot(q, d), dot(q, g), dot(q, palm)] }, tip = k => add(H[`f${k}C${s}`], sub(m.joint(`finger${k}-3.${s}____tail`), m.joint(`finger${k}-3.${s}____head`)))
    // 每根手指在手掌坐标（手指方向、小指到食指、手心）里的四个点：指根、两个指节、指尖
    const F = Object.fromEntries([1,2,3,4,5].map(k => [k, [H[`f${k}A${s}`], H[`f${k}B${s}`], H[`f${k}C${s}`], tip(k)]]))
    G[s] = { d, g, palm, frame: cols(d, g, cross(d, g)), F: Object.fromEntries(Object.entries(F).map(([k, v]) => [k, v.map(at)])), fingers: Object.fromEntries([1,2,3,4,5].flatMap(k => [0,1,2].map(j => [`f${k}${'ABC'[j]}`, norm(sub(F[k][j + 1], F[k][j]))]))) }
    G[s].wrap = memo(r => wrap(G[s], r))
  }
  const L1 = len(sub(H.foreArmL, H.upArmL)), L2 = len(sub(H.handL, H.foreArmL)), K1 = len(sub(H.shinL, H.thighL)), K2 = len(sub(H.footL, H.shinL))
  const chord = (a, b, flex) => Math.sqrt(a * a + b * b + 2 * a * b * cos(flex))
  const mirror = (v, S) => [v[0] * S, v[1], v[2]]

  /**
   * 躯干：root 髋的位置，hips/chest/head 都是 [前倾, 左转, 左倒]。neck 一般不写，跟着头走一半；躺着枕住的时候由 headOn 算，脖子往后靠、脸还是朝天花板。
   * 手臂两种写法：
   *   按角度：plane 抬起的方向（0 侧面，90 正前，负数往后），elev 抬多高（0 垂着，180 过头顶），rot 上臂外旋，elbow 屈肘，pron 手心朝向（0 相对，90 朝下/朝后，-90 朝上/朝前），ext 手背屈，dev 往拇指侧偏
   *   按方向：aim 上臂朝哪，fold 前臂往哪边弯，都是地面坐标（写了 on 就跟着那块骨头），左右各写各的；elbow pron ext dev 同上。躯干有转动、手臂要指向天花板这类时用
   *   按位置：hand 握点，bar 杠的方向（小指指向食指），pole 手肘朝哪边，ext、soft 手肘最少弯多少，fingers 手指方向（撑地时用），tilt 握把绕小臂斜多少度（曲杆 23），on 跟着哪块骨头动
   *   按手肘：prop 手肘放在哪个点上（垫子、地面、大腿），elbow 屈肘角度（pole 是肘尖朝哪，前臂往反方向弯）或 fore 直接给前臂方向，再用 bar 或 pron 说手怎么转
   *   共有：r 把手半径，curl 手指弯曲（1 握紧，.3 放松，0 伸平），thumbUp 拇指往手背那侧抬多少度（手掌平放时不让它戳进地里），shrug 耸肩，reach 往前送肩
   *   blend: [甲, 乙, w]：两种写法各解一遍，按关节角度从甲过渡到乙，用在“手离开地面”这种地方；lift 是中途多弯多少度。腿也能用
   * 腿两种写法：
   *   按角度：flex 屈髋，abd 外展，rot 外旋，knee 屈膝，ankle 绷脚尖为正（坐着时 abd 就是膝盖往两边打开），toe 脚趾往脚背翻（跪着脚尖点地时用）
   *   按位置：foot 脚踝，pole 膝盖朝向，out 外八，heel 抬脚跟（前脚掌不动），footRot 直接给朝向，on 跟着哪块骨头动
   */
  return function solve(p) {
    const R = {}, P = {}, S = { R, P, grip: {}, miss: {}, a: {} }
    const fk = b => { const a = parentOf(b); P[b] = add(P[a], mv(R[a], sub(H[b], H[a]))) }
    const hips = euler(p.hips), chest = euler(p.chest ?? p.hips), lean = p.chest?.[0] ?? p.hips?.[0] ?? 0
    // 没写头的朝向：往前俯身时比胸口少低四分之一，躺着时和胸口一致
    const head = p.head ? euler(p.head) : lean > 0 ? slerp(chest, euler([0, p.chest?.[1] ?? 0, 0]), .25) : chest
    R.hips = hips; P.hips = p.root ?? H.hips; R.spineLo = slerp(hips, chest, .36); R.spineMid = mm(slerp(hips, chest, .72), axis(X, -(p.arch ?? 0))); R.chest = chest; R.neck = p.neck ? euler(p.neck) : slerp(chest, head, .45); R.head = head
    ;['spineLo','spineMid','chest','neck','head'].forEach(fk)
    const world = (o, v) => add(P[o], mv(R[o], sub(v, H[o])))
    // 先腿后手：手可以按住膝盖、抓住脚
    for (const s of ['L','R']) leg(s, p['leg' + s] ?? {}); for (const s of ['L','R']) arm(s, p['arm' + s] ?? {})
    S.bones = BONES.map(b => ({ q: quat(R[b]), p: P[b] }))
    return S

    function arm(s, a) {
      const k = s === 'L' ? 1 : -1, h = G[s], u0 = dir('upArm' + s, 'foreArm' + s), f0 = dir('foreArm' + s, 'hand' + s), n0 = norm(cross(u0, f0)), C = R.chest
      if (a.on) a = { ...a, hand: a.hand && world(a.on, a.hand), prop: a.prop && world(a.on, a.prop), aim: a.aim && mv(R[a.on], a.aim), fold: a.fold && mv(R[a.on], a.fold), fore: a.fore && mv(R[a.on], a.fore), bar: a.bar && mv(R[a.on], a.bar), pole: a.pole && mv(R[a.on], a.pole), fingers: a.fingers && mv(R[a.on], a.fingers) }
      let u, f, n, HR, hold = h.wrap(a.r ?? .15)
      if (a.blend) {
        const [A, B, w] = a.blend, one = q => { arm(s, { ...a, blend: undefined, ...q }); const g = S.raw[s]; return { ...g, bend: angle(g.u, g.f), rel: mm(mt(basis(g.f, g.n)), g.HR), miss: S.miss['hand' + s] } }, x = one(A), y = one(B), U = slerp(basis(x.u, x.n), basis(y.u, y.n), w), of = (key, d) => mix(A[key] ?? a[key] ?? d, B[key] ?? a[key] ?? d, w)
        a = { ...a, shrug: of('shrug', 0), reach: of('reach', 0), curl: of('curl', 1), thumbUp: of('thumbUp', 0) }; hold = h.wrap(+of('r', .15).toFixed(3))
        u = mv(U, X); n = mv(U, Y); f = mv(axis(n, mix(x.bend, y.bend, w) + (a.lift ?? 0) * sin(180 * w)), u); HR = mm(basis(f, n), slerp(x.rel, y.rel, w)); shoulder(u); pose(); S.miss['hand' + s] = w < .01 ? x.miss : w > .99 ? y.miss : 0
      } else if (a.prop) {
        shoulder(norm(sub(a.prop, add(P.chest, mv(C, sub(H['upArm' + s], H.chest)))))); for (let i = 0; i < 4; i++) { u = norm(sub(a.prop, P['upArm' + s])); shoulder(u) }
        // 手肘朝 pole 那边鼓，前臂往另一边弯。给 elbow 就按角度弯，给 fore 就直接朝那个方向
        const n1 = norm(cross(u, mul(orth(a.pole ?? mv(C, [k * .4, -1, -.35]), u), -1))); if (a.fore) { f = norm(a.fore); n = norm(add(cross(u, f), mul(n1, .06))) } else { n = n1; f = mv(axis(n, a.elbow ?? 90), u) }
        if (a.bar) { const g = mv(axis(f, k * (a.tilt ?? 0)), orth(a.bar, f)), d = mv(axis(g, k * (a.ext ?? 0)), f); HR = mm(cols(d, g, cross(d, g)), mt(h.frame)) } else HR = turned(a, u, f, n)
        pose(); S.miss['hand' + s] = Math.abs(len(sub(a.prop, P['upArm' + s])) - L1); (S.prop ??= {})[s] = { to: a.prop, L: L1 }
      } else if (a.hand) {
        const soft = chord(L1, L2, a.soft ?? 6), bar = norm(a.bar), pole = a.pole ?? mv(C, [k * .4, -1, -.35]); let to = a.hand
        shoulder(norm(sub(to, add(P.chest, mv(C, sub(H['upArm' + s], H.chest)))))); f = norm(sub(to, P['upArm' + s]))
        for (let i = 0; i < 12; i++) {
          const g = a.fingers ? orth(bar, norm(a.fingers)) : a.tilt ? mv(axis(f, k * a.tilt), bar) : bar, d = mv(axis(g, k * (a.ext ?? 0)), a.fingers ? norm(a.fingers) : orth(f, bar))
          HR = mm(cols(d, g, cross(d, g)), mt(h.frame)); const sh = P['upArm' + s], v = sub(sub(to, mv(HR, hold.grip)), sh), D = Math.min(len(v), soft), w = norm(v), x = (L1 * L1 - L2 * L2 + D * D) / (2 * D), out = orth(pole, w)
          const el = add(sh, add(mul(w, x), mul(out, Math.sqrt(Math.max(0, L1 * L1 - x * x))))); u = norm(sub(el, sh)); f = norm(sub(add(sh, mul(w, D)), el)); n = norm(cross(u, mul(out, -1)))
          pose(); const off = sub(a.hand, S.grip[s].o); S.miss['hand' + s] = len(off); if (i > 3) to = add(to, mul(off, .6)); shoulder(u)
        }
      } else if (a.aim) {
        const fl = Math.max(a.elbow ?? 8, .5), q = orth(a.fold, u = norm(a.aim)); f = add(mul(u, cos(fl)), mul(q, sin(fl))); n = norm(cross(u, q)); HR = turned(a, u, f, n); shoulder(u); pose(); S.miss['hand' + s] = 0
      } else {
        const base = a.world ? euler([0, p.chest?.[1] ?? p.hips?.[1] ?? 0, 0]) : C, e = a.elev ?? 6, pl = a.plane ?? 0, d = a.dir ? norm(mirror(a.dir, k)) : [k * sin(e) * cos(pl), -cos(e), sin(e) * sin(pl)], fl = Math.max(a.elbow ?? 8, .5)
        const fwd = mv(between([0,-1,0], d), Z), turn = mv(axis(d, -k * (a.rot ?? 0)), fwd); u = mv(base, d); const q = mv(base, turn)
        f = add(mul(u, cos(fl)), mul(q, sin(fl))); n = norm(cross(u, q)); HR = turned(a, u, f, n); shoulder(u); pose(); S.miss['hand' + s] = 0
      }
      (S.raw ??= {})[s] = { u, f, n, HR }
      function shoulder(u) { const w = scapula(mirror(mv(mt(C), u), k), a); R['clav' + s] = mm(C, mm(axis(Y, -k * w.fwd), axis(Z, k * w.lift))); fk('clav' + s); fk('upArm' + s) }
      /** 手相对前臂转多少：pron 手心朝向，ext 手背屈，dev 往拇指侧偏。 */
      function turned(a, u, f, n) {
        const g0 = norm(cross(n, f)), g = mv(axis(f, k * (a.pron ?? 0)), g0), palm = k > 0 ? cross(f, g) : cross(g, f), e1 = a.ext ?? 0, d1 = add(mul(f, cos(e1)), mul(palm, -sin(e1))), dv = a.dev ?? 0, hd = add(mul(d1, cos(dv)), mul(g, sin(dv))), hg = add(mul(g, cos(dv)), mul(d1, -sin(dv)))
        return mm(cols(hd, hg, cross(hd, hg)), mt(h.frame))
      }
      // 手指：1 是握住把手，0 是伸平，中间是放松的手，小指比食指弯得多
      const c = a.curl ?? 1, relax = [0, .6, .8, 1, 1.12, 1.25]
      ;(S.curl ??= {})[s] = c
      for (const j of [1,2,3,4,5]) for (const part of ['A','B','C']) {
        const goal = hold.goal[`f${j}${part}`], from = h.fingers[`f${j}${part}`], w = cross(from, goal), full = deg(Math.atan2(len(w), dot(from, goal))), b = `f${j}${part}${s}`
        const bend = axis(w, full * (j === 1 && (a.r ?? 0) > .4 ? 1 : clamp(c * mix(relax[j], 1, c)))); R[b] = mm(HR, j === 1 && a.thumbUp ? mm(axis(h.d, -k * a.thumbUp), bend) : bend); fk(b)
      }
      function pose() {
        R['upArm' + s] = mm(basis(u, n), mt(basis(u0, n0))); let root = twist(R['upArm' + s], R['clav' + s], u) * k; if (root > 140) root -= 360; root *= k;   // 手臂举过头一定是往外旋上去的，不会从里面绕
        R['armRoot' + s] = mm(axis(u, -root * .65), R['upArm' + s]); P['armRoot' + s] = P['upArm' + s]; fk('foreArm' + s)
        // 前臂的旋转分给两段，手腕不会拧成麻花
        const F = mm(basis(f, n), mt(basis(f0, n0))), t = twist(HR, F, f); R['foreArm' + s] = mm(axis(f, t * .25), F); fk('wristTwist' + s); R['wristTwist' + s] = mm(axis(f, t * .7), F); fk('hand' + s); R['hand' + s] = HR
        S.grip[s] = { r: a.r ?? .15, o: add(P['hand' + s], mv(HR, hold.grip)), g: mv(HR, h.g), palm: mv(HR, h.palm), d: mv(HR, h.d) }
        const l = mv(mt(C), u), hd = S.grip[s].d, pm = S.grip[s].palm
        S.a['arm' + s] = { elev: deg(Math.acos(clamp(-l[1], -1, 1))), plane: deg(Math.atan2(l[2], l[0] * k)), elbow: angle(u, f), ext: deg(Math.atan2(dot(f, pm), dot(f, hd))), dev: deg(Math.asin(clamp(-dot(f, S.grip[s].g), -1, 1))), pron: t }
      }
    }
    function leg(s, l) {
      const k = s === 'L' ? 1 : -1; fk('thigh' + s)
      if (l.blend) {
        const [A, B, w] = l.blend, one = q => { leg(s, { ...l, blend: undefined, ...q }); const g = S.raw['leg' + s], T = mt(basis(g.f, g.n)); return { ...g, bend: angle(g.u, g.f), rel: mm(T, R['foot' + s]), tip: mm(T, R['toe' + s]), miss: S.miss['foot' + s] } }, x = one(A), y = one(B), U = slerp(basis(x.u, x.n), basis(y.u, y.n), w)
        const u = mv(U, X), n = mv(U, Y), f = mv(axis(n, mix(x.bend, y.bend, w) + (l.lift ?? 0) * sin(180 * w)), u), F = basis(f, n); R['foot' + s] = mm(F, slerp(x.rel, y.rel, w)); R['toe' + s] = mm(F, slerp(x.tip, y.tip, w)); S.miss['foot' + s] = w < .01 ? x.miss : w > .99 ? y.miss : 0; return bones(u, f, n)
      }
      if (l.on) l = { ...l, foot: world(l.on, l.foot), pole: l.pole && mv(R[l.on], l.pole) }
      if (l.foot) {
        const out = l.out ?? 9, yaw = axis(Y, k * out + (l.turn ?? 0)), hp = P['thigh' + s]; let foot = l.foot
        R['foot' + s] = l.footRot ? euler(l.footRot) : mm(yaw, axis(X, l.heel ?? 0))
        // 抬脚跟：前脚掌踩着不动，脚踝绕它转上去
        if (l.heel) foot = add(l.foot, sub(mv(yaw, BALL), mv(R['foot' + s], BALL)))
        const v = sub(foot, hp), D = Math.min(len(v), chord(K1, K2, l.soft ?? 3)), w = norm(v), x = (K1 * K1 - K2 * K2 + D * D) / (2 * D), bend = orth(l.pole ?? mv(yaw, Z), w), kn = add(hp, add(mul(w, x), mul(bend, Math.sqrt(Math.max(0, K1 * K1 - x * x)))))
        S.miss['foot' + s] = Math.abs(len(v) - D); R['toe' + s] = l.toeRot ? euler(l.toeRot) : l.heel ? yaw : R['foot' + s]
        return bones(norm(sub(kn, hp)), norm(sub(add(hp, mul(w, D)), kn)), norm(cross(w, mul(bend, -1))))
      }
      const T = mm(R.hips, mm(axis(X, -(l.flex ?? 0)), axis(Z, k * (l.abd ?? 0)))), u = mv(T, [0,-1,0]), n = mv(mm(T, axis(Y, k * (l.rot ?? 0))), X), f = mv(axis(n, l.knee ?? 0), u); S.miss['foot' + s] = 0
      R['foot' + s] = mm(axis(n, l.ankle ?? 0), mm(basis(f, n), mt(basis([0,-1,0], X)))); R['toe' + s] = l.toe ? mm(axis(n, -l.toe), R['foot' + s]) : R['foot' + s]; bones(u, f, n)

      /** u 大腿方向，f 小腿方向，n 膝盖转轴。 */
      function bones(u, f, n) {
        (S.raw ??= {})['leg' + s] = { u, f, n }; R['thigh' + s] = mm(basis(u, n), mt(basis(dir('thigh' + s, 'shin' + s), X)))
        const tw = twist(R['thigh' + s], hips, u); R['legRoot' + s] = mm(axis(u, -tw * .6), R['thigh' + s]); fk('legRoot' + s); fk('shin' + s); R['shin' + s] = mm(basis(f, n), mt(basis(dir('shin' + s, 'foot' + s), X))); fk('foot' + s); fk('toe' + s)
        const d = mv(mt(hips), u), toe = mv(R['foot' + s], Z); S.a['leg' + s] = { flex: deg(Math.atan2(d[2], -d[1])), abd: deg(Math.asin(clamp(d[0] * k, -1, 1))), knee: angle(u, f), ankle: angle(mul(f, -1), toe) - 90 }
      }
    }
  }
}
const memo = f => { const m = new Map(); return k => { if (!m.has(k)) m.set(k, f(k)); return m.get(k) } }
/** 握住半径 r 的把手：杠心贴着掌心，四指一节一节绕过去，拇指从另一侧扣在食指上。返回杠心位置和每节手指的方向。 */
function wrap({ d, g, palm, F }, r) {
  const out = v => add(add(mul(d, v[0]), mul(g, v[1])), mul(palm, v[2])), c = [F[3][0][0] - .12, .25 + r], goal = {}
  for (const k of [2,3,4,5]) {
    // 每个指节都落在绕着杠心的圆上，越靠指尖贴得越紧。从指根一直往同一个方向绕
    let p = [F[k][0][0], F[k][0][2]]
    for (const j of [0,1,2]) {
      const a = Math.hypot(F[k][j+1][0] - F[k][j][0], F[k][j+1][2] - F[k][j][2]), b = r + [.105, .09, .06][j], v = [c[0] - p[0], c[1] - p[1]], D = Math.hypot(...v) || 1e-6, x = clamp((a * a - b * b + D * D) / (2 * D), -a, a), y = Math.sqrt(Math.max(0, a * a - x * x))
      const q = [p[0] + v[0] / D * x + v[1] / D * y, p[1] + v[1] / D * x - v[0] / D * y]; goal[`f${k}${'ABC'[j]}`] = norm(out([q[0] - p[0], 0, q[1] - p[1]])); p = q
    }
  }
  // 拇指：从静止的弯曲形状出发，把指尖一点点拉到食指中节外面；抱球这种大东西时贴在球面上
  const J = F[1].map(v => [...v]), L = [0,1,2].map(j => len(sub(J[j+1], J[j]))), root = J[0]; let T = [c[0] - .02, F[2][0][1] - .1, c[1] + r + .24]
  // 抱球：拇指顺着球面往上贴，指尖落在正好伸得到的地方
  if (r > .4) { const full = (L[0] + L[1] + L[2]) * .97; let best = 9; for (let q = 5; q < 100; q += 3) { const p = [c[0] + sin(q) * (r + .17) * .25, sin(q) * (r + .17) * .97, c[1] - cos(q) * (r + .17)], d = Math.abs(len(sub(p, root)) - full); if (d < best) { best = d; T = p } } for (const j of [1,2]) J[j] = mix(root, T, j / 3).map((x, i) => x - (i === 2 ? .25 : 0)) }
  for (let i = 0; i < 30; i++) { J[3] = T; for (let j = 2; j >= 0; j--) J[j] = add(J[j+1], mul(norm(sub(J[j], J[j+1])), L[j])); J[0] = root; for (let j = 0; j < 3; j++) J[j+1] = add(J[j], mul(norm(sub(J[j+1], J[j])), L[j])) }
  for (const j of [0,1,2]) goal[`f1${'ABC'[j]}`] = norm(out(sub(J[j+1], J[j])))
  return { grip: out([c[0], 0, c[1]]), goal }
}
/** 脚趾根的关节相对脚踝的位置（静止时）。踮脚时整只脚绕着它转，脚趾留在地上不动。 */
export const BALL = [0, -.41, 1.38]
