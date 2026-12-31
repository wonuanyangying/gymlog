// “练了哪里”那张图用的站姿：正面、背面并排看，每块肌肉都露得出来。它不是动作，不放进 moves/，不用写说明，也没有小图。
import { arms, stand } from './move.mjs'
export const STAND = {
  id: 'stand', hold: true, on: [], aid: [], cam: [0, 5, .885],
  // 手臂离身体远一点，侧面的背阔肌才露得出来；手心朝着身体偏前，正面看得到大臂前侧，背面看得到大臂后侧
  pose: () => ({ ...arms(() => ({ plane: 6, elev: 17, elbow: 12, pron: -28, curl: .3 })), ...stand(1.3, 12), balance: { z: .45 } }),
}
