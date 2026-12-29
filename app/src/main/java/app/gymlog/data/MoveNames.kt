package app.gymlog.data

/** 常见的别名 → 目录里的名字。只收肯定是同一个动作的，“卧推”“深蹲”这种分不清的不收。 */
private val ALIASES = """
哑铃卧推=平板哑铃卧推,哑铃平板卧推,平卧哑铃卧推,哑铃平卧推
杠铃卧推=平板杠铃卧推,杠铃平板卧推,平卧杠铃卧推,杠铃平卧推
上斜哑铃卧推=哑铃上斜卧推,上斜板哑铃卧推
坐姿推胸=器械推胸,坐姿器械推胸,器械坐姿推胸,推胸机,坐姿推胸机
蝴蝶机夹胸=蝴蝶机,器械夹胸,坐姿蝴蝶机夹胸
绳索夹胸=龙门架夹胸,龙门架绳索夹胸,站姿绳索夹胸
哑铃飞鸟=平板哑铃飞鸟,哑铃平板飞鸟,仰卧哑铃飞鸟,哑铃仰卧飞鸟
俯卧撑=标准俯卧撑,徒手俯卧撑,自重俯卧撑
双杠臂屈伸=自重双杠臂屈伸
高位下拉=坐姿高位下拉,绳索高位下拉,高位绳索下拉
引体向上=自重引体向上
直臂下压=绳索直臂下压,直臂绳索下压,站姿直臂下压,直臂下拉,绳索直臂下拉
坐姿划船=坐姿绳索划船,绳索坐姿划船
单臂哑铃划船=单臂划船,哑铃单臂划船,单手哑铃划船,哑铃单手划船
杠铃划船=俯身杠铃划船,杠铃俯身划船
山羊挺身=罗马椅挺身,罗马椅山羊挺身
哑铃推举=坐姿哑铃推举,哑铃坐姿推举,哑铃推肩,哑铃肩推,坐姿哑铃推肩,坐姿哑铃肩推,哑铃肩上推举
杠铃推举=站姿杠铃推举,杠铃站姿推举,杠铃推肩,杠铃肩推,杠铃肩上推举
坐姿推肩=器械推肩,坐姿器械推肩,器械坐姿推肩,器械肩推,坐姿器械肩推,推肩机,坐姿推肩机
侧平举=哑铃侧平举,站姿侧平举,站姿哑铃侧平举,哑铃站姿侧平举
前平举=哑铃前平举,站姿前平举,站姿哑铃前平举,哑铃站姿前平举
俯身飞鸟=哑铃反向飞鸟,俯身哑铃飞鸟,哑铃俯身飞鸟,俯身侧平举,俯身哑铃侧平举,哑铃俯身侧平举
绳索面拉=面拉,站姿绳索面拉
哑铃耸肩=站姿哑铃耸肩
哑铃弯举=站姿哑铃弯举,哑铃二头弯举,哑铃站姿弯举
锤式弯举=哑铃锤式弯举,锤式哑铃弯举
杠铃弯举=站姿杠铃弯举,杠铃二头弯举,杠铃站姿弯举
绳索弯举=绳索二头弯举,站姿绳索弯举
绳索下压=三头绳索下压,绳索三头下压,三头下压,三头肌下压,三头肌绳索下压,绳索三头肌下压,肱三头肌下压,绳索肱三头肌下压,肱三头肌绳索下压
颈后臂屈伸=哑铃颈后臂屈伸,颈后哑铃臂屈伸
仰卧臂屈伸=杠铃仰卧臂屈伸,仰卧杠铃臂屈伸
凳上臂屈伸=板凳臂屈伸,凳上反屈伸
自重深蹲=徒手深蹲
高脚杯深蹲=哑铃高脚杯深蹲,高脚杯哑铃深蹲
杠铃深蹲=杠铃颈后深蹲,颈后杠铃深蹲,杠铃背蹲
硬拉=杠铃硬拉,传统硬拉,杠铃传统硬拉,传统杠铃硬拉
罗马尼亚硬拉=rdl,哑铃rdl,哑铃罗马尼亚硬拉,罗马尼亚哑铃硬拉
原地分腿蹲=静态分腿蹲,原地分腿深蹲
保加利亚分腿蹲=保加利亚蹲,保加利亚单腿蹲,保加利亚分腿深蹲
弓步蹲=箭步蹲,弓箭步蹲,自重弓步蹲,徒手弓步蹲
登台阶=上台阶
腿举=器械倒蹬,45度倒蹬,45度腿举,斜板倒蹬,器械腿举,腿举机,倒蹬,倒蹬机
腿屈伸=坐姿腿屈伸,器械腿屈伸,坐姿器械腿屈伸
腿弯举=坐姿腿弯举,器械腿弯举,坐姿器械腿弯举
髋外展=坐姿髋外展,器械髋外展,坐姿器械髋外展
臀推=杠铃臀推,臀冲,杠铃臀冲
臀桥=徒手臀桥,自重臀桥
提踵=站姿提踵,自重提踵,徒手提踵,站姿自重提踵
坐姿提踵=坐姿哑铃提踵,哑铃坐姿提踵
卷腹=仰卧卷腹,徒手卷腹
死虫式=死虫
平板支撑=平板撑
侧平板支撑=侧平板,侧平板撑,侧桥
俄罗斯转体=俄式转体,坐姿俄罗斯转体
仰卧举腿=仰卧抬腿
鸟狗式=鸟狗
猫牛式=猫牛,猫牛伸展
最伟大拉伸=世界最伟大拉伸,最伟大的拉伸,世界上最伟大的拉伸
手臂绕环=手臂环绕,手臂画圈
髋铰链练习=髋铰链,徒手髋铰链
史密斯卧推=史密斯平板卧推,史密斯机卧推
上斜杠铃卧推=杠铃上斜卧推,上斜杠铃推胸
史密斯上斜卧推=史密斯上斜推胸,史密斯机上斜卧推
下斜杠铃卧推=杠铃下斜卧推,下斜杠铃推胸
上斜推胸机=上斜器械推胸,器械上斜推胸,上斜坐姿推胸,上斜推胸
低位绳索夹胸=低位龙门架夹胸,由下往上绳索夹胸,低位夹胸
上斜哑铃飞鸟=上斜飞鸟,哑铃上斜飞鸟
哑铃仰卧上拉=哑铃上拉,仰卧哑铃上拉
跪姿俯卧撑=跪式俯卧撑,膝盖俯卧撑
上斜俯卧撑=手垫高俯卧撑
下斜俯卧撑=脚垫高俯卧撑
辅助双杠臂屈伸=双杠臂屈伸辅助机,器械辅助双杠臂屈伸,助力双杠臂屈伸
窄握高位下拉=V 把下拉,对握高位下拉
反握高位下拉=反手高位下拉
单臂高位下拉=单手高位下拉
反握引体向上=反手引体向上,反手引体
辅助引体向上=助力引体向上,辅助引体
坐姿器械划船=胸托划船机,器械划船,坐姿划船机,器械坐姿划船,胸托划船
单臂绳索划船=单手绳索划船,单臂坐姿划船
T 杠划船=T杆划船
俯身哑铃划船=双手哑铃划船,双臂哑铃划船
上斜俯卧哑铃划船=俯卧哑铃划船,胸托哑铃划船
反向划船=澳洲引体,澳式引体向上,仰卧划船
站姿哑铃推举=站姿哑铃推肩,站立哑铃推举
阿诺德推举=阿诺德推肩,阿诺德哑铃推举
史密斯推举=史密斯推肩,史密斯肩推,史密斯机推举
地雷管推举=地雷管推肩,地雷架推举,单臂地雷管推举
绳索侧平举=单臂绳索侧平举,龙门架侧平举
侧平举机=坐姿侧平举机,器械侧平举
杠铃片前平举=杠铃片前举,抱片前平举,杠铃片平举
直立划船=杠铃直立划船,杠铃提拉,站姿提拉
绳索反向飞鸟=龙门架反向飞鸟,绳索后束飞鸟
反向蝴蝶机=反向夹胸机,蝴蝶机反向飞鸟,器械反向飞鸟
弹力带拉开=弹力带水平拉开,弹力带外展,弹力带扩胸
绳索肩外旋=绳索外旋,单臂绳索外旋,肩外旋
杠铃耸肩=杠铃耸肩练习
上斜哑铃弯举=上斜弯举,斜板哑铃弯举,哑铃上斜弯举
集中弯举=坐姿集中弯举,哑铃集中弯举,单臂集中弯举
曲杆弯举=曲杆二头弯举,EZ杆弯举,W杆弯举
牧师凳弯举=牧师椅弯举,牧师凳二头弯举,托臂弯举,斜板弯举
绳索锤式弯举=绳子锤式弯举,绳索绳子弯举
掌心朝下弯举=反握弯举,杠铃反握弯举,正握弯举
坐姿弯举机=器械弯举,二头弯举机,坐姿器械弯举,牧师椅弯举机
直杆下压=直杆绳索下压,直杆三头下压,短杆下压
单臂绳索下压=单手绳索下压,单臂下压,绳索单臂下压
绳索过头臂屈伸=绳索颈后臂屈伸,绳索头后臂屈伸,过头绳索臂屈伸
俯身臂屈伸=哑铃俯身臂屈伸,哑铃臂屈伸后伸,俯身哑铃臂屈伸
窄握卧推=窄距卧推,杠铃窄握卧推,窄距杠铃卧推,杠铃窄距卧推,窄握杠铃卧推
坐姿臂屈伸机=坐姿双杠臂屈伸机,坐姿三头下压机,器械臂屈伸
钻石俯卧撑=菱形俯卧撑
腕弯举=杠铃腕弯举,坐姿腕弯举,正手腕弯举
反向腕弯举=反握腕弯举,背屈腕弯举
哑铃深蹲=哑铃蹲
哑铃相扑深蹲=哑铃宽站距深蹲
哑铃火箭推=火箭推,哑铃深蹲推举,深蹲推举
箱式深蹲=箱子深蹲,坐箱深蹲,箱式蹲
杠铃前蹲=颈前深蹲,前深蹲
史密斯深蹲=史密斯机深蹲,史密斯蹲,史密斯机蹲
哈克深蹲=哈克机深蹲,哈克蹲,哈克深蹲机
史密斯分腿蹲=史密斯机分腿蹲
后撤步弓步蹲=后撤弓步蹲,后撤箭步蹲,反向弓步蹲,反弓步蹲,后弓步
行走弓步蹲=行走箭步蹲,弓步走,箭步走,行走弓箭步
侧弓步=侧弓步蹲,侧箭步蹲,侧向弓步,侧蹲
靠墙静蹲=靠墙蹲,靠墙坐,靠墙深蹲
坐姿蹬腿机=坐姿腿举,坐式蹬腿,坐姿蹬腿,坐姿腿举机,水平腿举,坐姿倒蹬
俯卧腿弯举=俯身腿弯举,趴姿腿弯举,卧姿腿弯举,俯卧勾腿
站姿腿弯举机=站姿单腿弯举,站式勾腿机
相扑硬拉=宽站距硬拉
六角杠硬拉=六角杠铃硬拉
杠铃罗马尼亚硬拉=杠铃RDL,杠铃rdl
单腿罗马尼亚硬拉=单腿硬拉,单腿RDL,单腿哑铃硬拉
早安式=杠铃早安式
壶铃摇摆=壶铃甩摆,壶铃荡摆,壶铃摆荡,壶铃摆动,壶铃挥摆,壶铃甩
绳索髋屈伸=绳索胯下拉
史密斯臀推=史密斯机臀推
臀推机=器械臀推,坐姿臀推机
单腿臀桥=单腿臀部桥
后踢腿机=臀部后踢机,器械后踢腿
绳索后踢腿=绳索臀后踢
跪姿后踢腿=驴踢,跪姿后抬腿,跪姿臀踢
绳索髋外展=绳索侧抬腿,龙门架髋外展
髋内收=大腿内收机,坐姿夹腿
弹力带侧走=弹力带横走,弹力带螃蟹步,弹力带侧步走,螃蟹步,弹力带横向行走
蚌式开合=蚌式,贝壳式,侧卧蚌式,蚌式开腿
侧卧抬腿=侧躺抬腿,侧卧外展,侧卧腿外展,侧卧髋外展
站姿提踵机=站式提踵机,站姿小腿机
史密斯提踵=史密斯机提踵,史密斯站姿提踵
腿举机提踵=倒蹬机提踵,腿举机小腿推
坐姿提踵机=坐式提踵机,坐姿小腿机
空中自行车=自行车卷腹,单车卷腹,仰卧蹬车,蹬自行车
反向卷腹=反向卷体
仰卧起坐=起坐
两头起=V字两头起,V字起身,V字卷腹,V字起坐
绳索卷腹=跪姿绳索卷腹,绳索跪姿卷腹
卷腹机=坐姿卷腹机,器械卷腹
悬垂提膝=悬挂提膝,悬垂屈膝举腿,单杠提膝
悬垂举腿=悬挂举腿,直腿悬垂举腿,单杠举腿
罗马椅提膝=提膝架举腿
平板摸肩=平板支撑摸肩,俯撑摸肩,平板拍肩,高位平板摸肩
空心支撑=空心身体支撑,空心体,空心体支撑,空心支撑保持
登山跑=登山者,登山式,登山步
健腹轮=跪姿健腹轮,腹肌轮,健腹轮滚动
超人式=俯卧两头起,超人飞,超人
绳索伐木=绳索劈砍,高位绳索伐木,绳索劈柴,绳索砍柴,伐木
抗旋推=帕洛夫推,绳索抗旋转推,帕罗夫推,抗旋转推
哑铃体侧屈=哑铃侧屈,负重体侧屈,体侧屈,侧屈
农夫行走=农夫走,农夫步行,农夫走路
划船机=划船器,划船机有氧,室内划船机
动感单车=室内单车,健身单车,健身车,固定单车,固定自行车,室内骑行
爬楼机=楼梯机,登楼机,爬楼梯机,登阶机
跑步机爬坡走=跑步机爬坡,爬坡走,坡度走,上坡走,跑步机坡度走,跑步机上坡走,跑步机爬坡快走,跑步机坡度快走,跑步机快走,跑步机走路
战绳=甩绳,格斗绳,战绳交替波浪,甩战绳
开合跳=开合跳跃,跳跃开合
高抬腿=原地高抬腿,高抬腿跑,原地高抬腿跑
波比跳=波比,立卧撑跳,立卧撑
胸部拉伸=靠墙胸部拉伸,扶墙拉胸,胸大肌拉伸,门框拉胸,胸肌拉伸,门框胸部拉伸
肩后侧拉伸=横臂肩部拉伸,抱臂拉肩,肩部拉伸,肩膀拉伸,三角肌拉伸
大臂后侧拉伸=肱三头肌拉伸,三头拉伸,三头肌拉伸,手臂拉伸
背阔肌拉伸=扶杠背部拉伸,背部拉伸
颈部侧拉=颈侧拉伸,脖子侧拉,颈部拉伸,脖子拉伸
婴儿式=儿童式,大拜式
眼镜蛇式=眼镜蛇拉伸
大腿前侧拉伸=站姿股四头肌拉伸,站姿大腿前侧拉伸,股四头肌拉伸,大腿前侧肌肉拉伸
大腿后侧拉伸=坐姿单腿体前屈,腘绳肌拉伸,腿后侧拉伸,坐姿体前屈,大腿后侧肌肉拉伸
髋前侧拉伸=髂腰肌拉伸,跪姿髋屈肌拉伸,弓步髋部拉伸,髋屈肌拉伸,髋部拉伸
鸽子式=鸽子式拉伸
仰卧 4 字拉伸=仰卧四字拉伸,仰卧臀部拉伸,臀大肌拉伸,臀部拉伸,仰卧四字臀部拉伸
坐姿蝴蝶拉伸=蝴蝶式拉伸,蝴蝶坐,大腿内侧拉伸,内收肌拉伸
小腿拉伸=扶墙小腿拉伸,靠墙小腿拉伸,小腿肚拉伸,腓肠肌拉伸
站姿转体=站立转体,站姿体转,转体,上身转体
前后摆腿=前后踢腿热身,前后腿摆,腿部摆动
左右摆腿=侧向摆腿
髋绕环=站姿髋绕环,髋关节绕环
毛毛虫爬行=毛毛虫,毛毛虫爬
踝关节活动=踝关节背屈活动,跪姿踝关节活动,踝关节活动度,脚踝活动
胸椎旋转=跪姿胸椎旋转,四点跪姿胸椎旋转,胸椎转体,胸椎旋转活动
俯卧 Y 字抬手=俯卧Y字上举,趴着 Y 字抬手,俯卧Y字,俯身Y字抬手,俯卧Y举
泡沫轴滚上背=泡沫轴滚背,泡沫轴滚背部,泡沫轴滚上背部,泡沫轴放松背部,泡沫轴放松上背,泡沫轴放松上背部,泡沫轴上背放松,泡沫轴背部放松,泡沫轴滚动背部,背部泡沫轴放松,滚泡沫轴（背）,滚泡沫轴（上背）
泡沫轴滚大腿前侧=泡沫轴滚大腿前面,泡沫轴滚股四头肌,泡沫轴放松大腿前侧,泡沫轴放松股四头肌,泡沫轴大腿前侧放松,泡沫轴滚动大腿前侧,大腿前侧泡沫轴放松,股四头肌泡沫轴放松,滚泡沫轴（大腿前侧）
泡沫轴滚大腿后侧=泡沫轴滚大腿后面,泡沫轴滚腘绳肌,泡沫轴放松大腿后侧,泡沫轴放松腘绳肌,泡沫轴大腿后侧放松,泡沫轴滚动大腿后侧,大腿后侧泡沫轴放松,腘绳肌泡沫轴放松,滚泡沫轴（大腿后侧）
泡沫轴滚小腿=泡沫轴滚小腿肚,泡沫轴滚小腿后侧,泡沫轴放松小腿,泡沫轴放松小腿肚,泡沫轴放松小腿后侧,泡沫轴小腿放松,泡沫轴滚动小腿,小腿泡沫轴放松,滚泡沫轴（小腿）
"""

/** AI 常用的英文名。目录里的英文 id（例如 lat-pulldown）本身就认得，db 和 dumbbell、单复数算一样，都不用再写；“bench press”这种分不清器械的一样不收。 */
private val ENGLISH_NAMES = """
哑铃卧推=dumbbell bench press,dumbbell bench,flat dumbbell bench press,flat dumbbell press,dumbbell chest press
杠铃卧推=flat barbell bench press
上斜哑铃卧推=incline dumbbell press,incline dumbbell bench press
坐姿推胸=machine chest press,seated chest press,seated machine chest press
蝴蝶机夹胸=pec deck fly,pec deck machine
绳索夹胸=cable fly,cable chest fly
哑铃飞鸟=dumbbell fly,dumbbell flye,dumbbell chest fly
高位下拉=cable lat pulldown,lat pull down
直臂下压=straight arm lat pulldown,straight arm cable pulldown
坐姿划船=seated cable row
单臂哑铃划船=one arm dumbbell row,single arm dumbbell row
杠铃划船=bent over barbell row,barbell bent over row
哑铃推举=dumbbell shoulder press,seated dumbbell shoulder press,dumbbell overhead press
杠铃推举=barbell shoulder press
坐姿推肩=machine shoulder press,seated machine shoulder press
侧平举=dumbbell lateral raise,side lateral raise
前平举=dumbbell front raise
俯身飞鸟=bent over reverse fly,dumbbell reverse fly,bent over lateral raise
绳索面拉=cable face pull
哑铃耸肩=dumbbell shrug
哑铃弯举=dumbbell curl,dumbbell bicep curl
锤式弯举=dumbbell hammer curl
杠铃弯举=barbell bicep curl
绳索弯举=cable bicep curl
绳索下压=tricep pushdown,cable tricep pushdown,tricep rope pushdown,rope pushdown
颈后臂屈伸=dumbbell overhead tricep extension
仰卧臂屈伸=lying tricep extension
自重深蹲=bodyweight squat
高脚杯深蹲=dumbbell goblet squat
杠铃深蹲=barbell back squat
硬拉=barbell deadlift,conventional deadlift
罗马尼亚硬拉=dumbbell romanian deadlift,dumbbell rdl
腿弯举=seated leg curl
腿屈伸=seated leg extension
臀推=barbell hip thrust
提踵=standing calf raise
史密斯卧推=smith machine bench press
上斜杠铃卧推=incline barbell bench press,incline bench press
史密斯上斜卧推=smith machine incline press,smith machine incline bench press
下斜杠铃卧推=decline barbell bench press,decline bench press
上斜推胸机=incline machine press,machine incline chest press
低位绳索夹胸=low to high cable fly,low cable crossover
上斜哑铃飞鸟=incline dumbbell flyes
跪姿俯卧撑=knee push-up
下斜俯卧撑=feet elevated push-up
辅助双杠臂屈伸=assisted dip,assisted dips
窄握高位下拉=close grip lat pulldown,v-bar pulldown
反握高位下拉=reverse grip lat pulldown,underhand lat pulldown
单臂高位下拉=one arm lat pulldown,single arm lat pulldown
辅助引体向上=assisted pull up machine
坐姿器械划船=seated machine row,chest supported machine row
单臂绳索划船=single arm cable row,one arm seated cable row
T 杠划船=landmine row
俯身哑铃划船=dumbbell bent over row
上斜俯卧哑铃划船=chest supported dumbbell row
反向划船=australian pull-up,bodyweight row
站姿哑铃推举=standing dumbbell shoulder press
阿诺德推举=arnold dumbbell press
史密斯推举=smith machine shoulder press,smith machine overhead press
地雷管推举=half kneeling landmine press
绳索侧平举=single arm cable lateral raise
侧平举机=machine lateral raise
杠铃片前平举=weight plate front raise
直立划船=barbell upright row
绳索反向飞鸟=cable rear delt fly
反向蝴蝶机=reverse machine fly,rear delt machine
弹力带拉开=resistance band pull apart
绳索肩外旋=external rotation with cable
上斜哑铃弯举=incline curl
集中弯举=dumbbell concentration curl
曲杆弯举=ez curl
牧师凳弯举=ez bar preacher curl,barbell preacher curl
绳索锤式弯举=cable hammer curl,cable rope curl
掌心朝下弯举=reverse barbell curl
坐姿弯举机=machine bicep curl,preacher curl machine
直杆下压=bar tricep pushdown,tricep bar pushdown
单臂绳索下压=one arm tricep pushdown,single arm tricep pushdown,single arm cable pushdown
绳索过头臂屈伸=cable overhead tricep extension,overhead cable tricep extension,rope overhead tricep extension
俯身臂屈伸=dumbbell kickback
坐姿臂屈伸机=seated dip machine,tricep dip machine,tricep extension machine
钻石俯卧撑=triangle push-up
腕弯举=barbell wrist curl
反向腕弯举=barbell reverse wrist curl
哑铃相扑深蹲=dumbbell sumo squat,plie dumbbell squat
哑铃火箭推=thruster
箱式深蹲=bodyweight box squat
杠铃前蹲=barbell front squat
史密斯深蹲=smith machine squat
哈克深蹲=hack squat machine
史密斯分腿蹲=smith machine split squat
后撤步弓步蹲=dumbbell reverse lunge,backward lunge
侧弓步=lateral lunge
坐姿蹬腿机=horizontal leg press
俯卧腿弯举=prone leg curl
站姿腿弯举机=standing hamstring curl
六角杠硬拉=hex bar deadlift
杠铃罗马尼亚硬拉=barbell romanian deadlift
单腿罗马尼亚硬拉=single leg romanian deadlift
早安式=barbell good morning
壶铃摇摆=russian kettlebell swing
史密斯臀推=smith machine hip thrust
臀推机=machine hip thrust,glute drive
后踢腿机=machine glute kickback
绳索后踢腿=cable glute kickback
绳索髋外展=standing cable hip abduction
髋内收=hip adduction machine,seated hip adduction,thigh adductor
弹力带侧走=banded lateral walk,band side walk
侧卧抬腿=side lying hip abduction
站姿提踵机=standing calf raise machine,machine standing calf raise
史密斯提踵=smith machine calf raise
腿举机提踵=calf press
坐姿提踵机=seated calf raise machine,machine seated calf raise
空中自行车=air bike
两头起=jackknife sit-up
绳索卷腹=kneeling cable crunch
卷腹机=ab crunch machine,machine crunch
罗马椅提膝=vertical knee raise
平板摸肩=shoulder taps
空心支撑=hollow body hold
健腹轮=ab wheel rollout,ab roller
超人式=superman exercise
绳索伐木=high to low woodchop
抗旋推=cable anti-rotation press
哑铃体侧屈=dumbbell side bend
农夫行走=farmer carry
划船机=indoor rower,ergometer
动感单车=indoor cycling,stationary bike
爬楼机=stairmaster,stepmill
跑步机爬坡走=incline treadmill walk,treadmill incline walk,incline walk,treadmill walk
跳绳=rope skipping,skipping rope
战绳=battle rope waves
开合跳=star jump
高抬腿=high knee run
胸部拉伸=doorway chest stretch,wall chest stretch
肩后侧拉伸=cross-body shoulder stretch,posterior shoulder stretch
大臂后侧拉伸=overhead triceps stretch
背阔肌拉伸=standing lat stretch,bent-over lat stretch
颈部侧拉=side neck stretch,upper trap stretch
眼镜蛇式=cobra stretch,cobra pose
大腿前侧拉伸=standing quad stretch
大腿后侧拉伸=seated hamstring stretch
髋前侧拉伸=kneeling hip flexor stretch,half-kneeling hip flexor stretch
鸽子式=pigeon pose
仰卧 4 字拉伸=supine figure 4 stretch
坐姿蝴蝶拉伸=seated butterfly stretch
小腿拉伸=wall calf stretch,standing calf stretch
站姿转体=standing torso twist,trunk rotation
前后摆腿=front to back leg swing
左右摆腿=side to side leg swing,lateral leg swing
髋绕环=standing hip circle
毛毛虫爬行=walkout
踝关节活动=half kneeling ankle mobilization
胸椎旋转=quadruped thoracic rotation,t-spine rotation
泡沫轴滚上背=foam roll upper back,foam rolling upper back,foam roller upper back,foam rolling back,upper back foam roll,upper back foam rolling
泡沫轴滚大腿前侧=foam roll quadriceps,foam rolling quads,foam roller quads,quad foam roll,quad foam rolling
泡沫轴滚大腿后侧=foam roll hamstrings,foam rolling hamstrings,foam roller hamstrings,hamstring foam roll,hamstring foam rolling
泡沫轴滚小腿=foam roll calf,foam rolling calves,foam roller calves,calf foam roll,calf foam rolling
"""

/** 括号里这些话不影响是哪个动作。别的备注一律当成另一种做法，不去猜。 */
private val HARMLESS = Regex("主项|重点|可选|选做|推荐|新动作|新增|替代|每侧|每边|两侧|左右|热身|收尾|放慢|慢速|轻重量|中等重量|大重量|负重|加重|公斤|kg|[0-9.,，、~～–—\\-\\s各用组次秒]")
private val ENGLISH = Regex("[a-z]+")
private val GEAR_WORDS = mapOf("dumbbell" to "哑铃", "db" to "哑铃", "barbell" to "杠铃")
/** 中文名字里夹着的英文器械名。 */
private val ENGLISH_GEAR = GEAR_WORDS + mapOf("bb" to "杠铃", "smith" to "史密斯", "cable" to "绳索", "kettlebell" to "壶铃", "kb" to "壶铃")
private val REMARK = Regex("[（(【\\[]([^）)】\\]]*)[）)】\\]]?")
private fun nameKey(name: String) = name.lowercase().replace(Regex("[\\s（）()【】\\[\\]·\\-]"), "")

/** 一个动作的其他叫法，动作库搜索时也认。 */
private val otherNames: Map<String, String> = ALIASES.trim().lines().associate { it.substringBefore('=') to it.substringAfter('=') }
fun otherNamesOf(name: String): String = otherNames[name].orEmpty()

private val catalogNames: Map<String, String> = buildMap {
    ALIASES.trim().lines().forEach { line -> line.substringAfter('=').split(',').forEach { put(nameKey(it), line.substringBefore('=')) } }
    (Catalog.all.map { it.exercise.name } + Catalog.warmUps.map { it.name }).forEach { put(nameKey(it), it) }
}

private fun englishKey(name: String) = Regex("[a-z]+").findAll(name.lowercase()).joinToString("") { word ->
    when (word.value) { "db" -> "dumbbell"; "bb" -> "barbell"; else -> word.value.removeSuffix("s") }
}

private val englishNames: Map<String, String> = buildMap {
    ENGLISH_NAMES.trim().lines().forEach { line -> line.substringAfter('=').split(',').forEach { put(englishKey(it), line.substringBefore('=')) } }
    (Catalog.all.map { it.exercise.id to it.exercise.name } + Catalog.warmUps.map { it.id to it.name }).forEach { (id, name) -> putIfAbsent(englishKey(id), name) }
}

/** 换成目录里的标准名字。认不准就返回 null，当作目录外的动作。 */
fun catalogName(written: String): String? {
    catalogNames[nameKey(written)]?.let { return it }
    // 整个名字都是英文，例如“Dumbbell Bench Press”
    if (written.none { it.isLetter() && it.lowercaseChar() !in 'a'..'z' }) englishNames[englishKey(written.replace(REMARK, ""))]?.let { name -> return name.takeIf { REMARK !in written || catalogName(REMARK.find(written)!!.groupValues[1]) == name } }
    // “DB 卧推”“Smith 深蹲”：只有器械写成了英文
    val local = ENGLISH_GEAR.entries.fold(written.lowercase()) { text, (word, gear) -> text.replace(Regex("(?<![a-z])$word(?![a-z])"), gear) }
    if (local != written.lowercase()) catalogNames[nameKey(local)]?.let { return it }
    val remark = REMARK.findAll(written).joinToString(" ") { it.groupValues[1] }.lowercase().replace(HARMLESS, " ")
    val extra = remark.replace(ENGLISH, "")
    val bare = written.replace(REMARK, "")
    // “Cable Woodchop 绳索伐木”：中英文写在一起，两边说的是同一个才认
    val latin = ENGLISH.findAll(bare.lowercase()).joinToString(" ") { it.value }
    if (latin.isNotEmpty() && remark.isBlank()) catalogNames[nameKey(bare.lowercase().replace(ENGLISH, "").trim(' ', '/', '-', '|', '：', ':'))]?.let { if (englishNames[englishKey(latin)] == it) return it }
    // “卧推（哑铃）”就是“哑铃卧推”，“哑铃卧推（上斜）”就是“上斜哑铃卧推”
    val name = catalogNames[nameKey(extra + bare)] ?: return null
    val id = Catalog.idOf(name)!!.replace("-", "")
    // 英文备注要和目录动作的英文 id 对得上
    val sameMove = ENGLISH.findAll(remark).map { it.value }.all { word ->
        word in id || catalogNames[word] == name || GEAR_WORDS[word]?.let { it in name || catalogNames[nameKey(it + name)] == name } == true
    }
    // 对不上时，英文说的可能是更具体的那一个：“提踵 (Seated Calf Raise)”是坐姿提踵，“罗马尼亚硬拉 (Barbell RDL)”是杠铃的
    return if (sameMove) name else englishNames[englishKey(remark)]?.takeIf { name in it }
}

/** 有没有 3D 示范：写了说明的都有。 */
fun has3D(id: String) = ExerciseLibrary.has(id)
