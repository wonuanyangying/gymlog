package app.gymlog

import app.gymlog.data.*
import org.junit.Assert.*
import org.junit.Test

/** AI 直接写的 Markdown、从聊天软件里复制出来的文字，也要能一键导入。样本都照着豆包、DeepSeek、ChatGPT 这些真实的写法来。 */
class MarkdownTest {
    private val current = AppData(plan = plan)
    private fun read(text: String, data: AppData = current) = parseImport(text, data) as Imported.NewPlan
    private fun failure(text: String) = assertThrows(ImportException::class.java) { parseImport(text, current) }.message!!

    /** 一个动作一行：id 组数×次数 重量 休息。没写在文字里的，应该是目录里的默认值。 */
    private fun Exercise.brief(): String = if (isCardio) "$id $minutes 分钟" else listOf(
        id, "$sets${setsMax?.let { "-$it" }.orEmpty()}×${reps.distinct().joinToString("-")}${if (hold) "秒" else ""}${if (perSide) "/侧" else ""}",
        mapOf("perHand" to "每只", "total" to "总重", "bodyweight" to "自重").getValue(weightType) + weight.distinct().joinToString("-", transform = ::formatNumber),
        "歇${restSeconds ?: "?"}",
    ).joinToString(" ")

    /** 整份计划写成几行字，和手写的预期一对照就知道哪里读错了。热身没写、沿用原计划的，记成“照旧”。 */
    private fun Imported.NewPlan.brief(data: AppData = current): String = buildString {
        plan.days.forEach { day ->
            appendLine("${WEEKDAY_NAMES[day.weekday]} ${day.title}${if (day.optional) "（可选）" else ""}")
            if (day.warmUp.isNotEmpty()) appendLine(if (data.plan.days.any { it.warmUp == day.warmUp }) "热身照旧" else "热身 " + day.warmUp.joinToString("；") { "${it.id} ${it.amount}".trim() })
            day.exercises.forEach { appendLine(it.brief()) }
        }
        skipped.forEach { appendLine("没读懂 $it") }
    }.trim()

    private fun check(text: String, expected: String, data: AppData = current) = assertEquals(expected.trimIndent().trim(), read(text, data).brief(data))
    private fun Imported.NewPlan.notes() = plan.days.flatMap { d -> d.exercises.filter { it.note != null || it.cues.isNotEmpty() }.map { "${it.name}：${it.note.orEmpty()}${it.cues.joinToString("") { c -> "〔$c〕" }}" } }

    // ---------- 整段回复 ----------

    /** 豆包：先列一周安排，再写每天；热身、正式训练、拉伸是编号，动作缩进在下面。 */
    private val doubao = """
        # 新手增肌训练计划（8周）

        根据你的情况（每周 4 练、每次 60 分钟），我把胸、背、腿、肩分到四天里，每天都有热身和拉伸，动作以哑铃和固定器械为主，比较容易上手。

        ## 一、每周安排
        - **周一**：休息或散步
        - **周二**：胸 + 三头
        - **周三**：背 + 二头
        - **周四**：腿 + 核心
        - **周五**：肩 + 手臂
        - **周六、周日**：休息

        ## 二、详细训练内容

        ### （一）周二：胸 + 三头（约60分钟）
        1. **热身（8分钟）**
            - 原地踏步：3分钟，由慢到快
            - 手臂绕环：往前、往后各10次
            - 猫牛式：8次
        2. **正式训练**
            - **哑铃卧推**：3组，每组8 - 12次，每只10kg，组间休息120秒。肩胛骨收紧，手肘和身体约45度。
            - **上斜哑铃卧推**：3组，每组8 - 12次，每只8kg，组间休息120秒。
            - **蝴蝶机夹胸**：3组，每组12 - 15次，25kg，组间休息75秒。
            - **绳索下压**：3组，每组12 - 15次，10kg，组间休息60秒。
        3. **拉伸放松（5分钟）**
            - 胸部拉伸：每侧30秒
            - 肱三头肌拉伸：每侧30秒

        ### （二）周三：背 + 二头（约60分钟）
        1. **热身（8分钟）**
            - 原地踏步：3分钟
            - 猫牛式：10次
        2. **正式训练**
            - **高位下拉**：4组，每组8 - 12次，35kg，组间休息90秒。
            - **坐姿划船**：3组，每组10 - 12次，30kg，组间休息90秒。
            - **单臂哑铃划船**：每侧3组，每组10次，每只12kg，组间休息60秒。
            - **哑铃弯举**：3组，每组12次，每只6kg，组间休息60秒。
        3. **拉伸放松（5分钟）**
            - 背阔肌拉伸：每侧30秒

        ### （三）周四：腿 + 核心（约60分钟）
        1. **热身（8分钟）**
            - 最伟大拉伸：每侧3次
            - 自重深蹲：10次
        2. **正式训练**
            - **高脚杯深蹲**：3组，每组10次，12kg，组间休息120秒。
            - **罗马尼亚硬拉**：3组，每组10次，每只8kg，组间休息120秒。
            - **腿举**：3组，每组12次，40kg，组间休息90秒。
            - **平板支撑**：3组，每组30 - 45秒，组间休息45秒。
        3. **拉伸放松（5分钟）**
            - 大腿前侧、后侧拉伸：每侧30秒

        ### （四）周五：肩 + 手臂（约60分钟）
        1. **热身（8分钟）**
            - 手臂绕环：前后各10次
            - 靠墙天使：8次
        2. **正式训练**
            - **哑铃推举**：3组，每组8 - 12次，每只8kg，组间休息120秒。
            - **侧平举**：3组，每组12 - 15次，每只3kg，组间休息60秒。
            - **绳索面拉**：3组，每组15次，7.5kg，组间休息60秒。
            - **锤式弯举**：3组，每组12次，每只6kg，组间休息60秒。
        3. **拉伸放松（5分钟）**
            - 肩部拉伸：每侧30秒

        ## 三、注意事项
        1. **循序渐进**：每次能轻松完成 3 组 × 12 次时，下次加 2.5kg。
        2. **饮食搭配**：每天蛋白质 100 - 120g，多喝水。
        3. **充分休息**：每晚睡 7 - 8 小时，同一肌群间隔 48 小时再练。
        4. 如果肩膀不舒服，把哑铃推举换成侧平举 4 组 × 15 次。

        要不要我再帮你配一份饮食计划？
    """.trimIndent()

    @Test fun 豆包_先列安排再写每天() {
        check(doubao, """
            周二 胸 + 三头
            热身 原地踏步 3分钟，由慢到快；arm-circle 往前、往后各10次；cat-cow 8次
            db-bench-press 3×8-12 每只10 歇120
            incline-db-press 3×8-12 每只8 歇120
            pec-deck 3×12-15 总重25 歇75
            cable-pushdown 3×12-15 总重10 歇60
            周三 背 + 二头
            热身 原地踏步 3分钟；cat-cow 10次
            lat-pulldown 4×8-12 总重35 歇90
            seated-row 3×10-12 总重30 歇90
            one-arm-db-row 3×10/侧 每只12 歇60
            db-curl 3×12 每只6 歇60
            周四 腿 + 核心
            热身 greatest-stretch 每侧3次；air-squat 10次
            goblet-squat 3×10 总重12 歇120
            romanian-deadlift 3×10 每只8 歇120
            leg-press 3×12 总重40 歇90
            plank 3×30-45秒 自重 歇45
            周五 肩 + 手臂
            热身 arm-circle 前后各10次；wall-angel 8次
            db-shoulder-press 3×8-12 每只8 歇120
            lateral-raise 3×12-15 每只3 歇60
            face-pull 3×15 总重7.5 歇60
            hammer-curl 3×12 每只6 歇60
        """)
        val r = read(doubao)
        assertEquals("新手增肌训练计划（8周）", r.plan.planName)
        assertEquals(8, r.plan.cycleWeeks)
        assertEquals(listOf(1, 6, 0), r.plan.restDays)
        assertEquals(listOf("哑铃卧推：肩胛骨收紧，手肘和身体约45度"), r.notes())
    }

    /** DeepSeek：总览表、每天一张表，最后还有饮食表和进阶规则。 */
    private val deepseek = """
        好的！根据你的情况（新手、每周4练、每次1小时），我为你设计了一份**四分化训练计划**，请查收 👇

        ---

        ### 📅 **每周训练安排**

        | 星期 | 训练部位 | 时长 |
        |------|----------|------|
        | 周一 | 休息 | - |
        | 周二 | 胸 + 三头 | 60分钟 |
        | 周三 | 背 + 二头 | 60分钟 |
        | 周四 | 腿 + 臀 | 60分钟 |
        | 周五 | 肩 + 核心 | 60分钟 |
        | 周六 | 户外快走或慢跑 | 30分钟 |
        | 周日 | 休息 | - |

        ---

        ### 🔥 **周二：胸 + 三头**

        **热身（5-8分钟）**：原地踏步3分钟、手臂绕环10次×2、猫牛式8次

        | 动作 | 组数 | 次数 | 建议重量 | 组间休息 | 动作要点 |
        |------|:----:|:----:|----------|----------|----------|
        | 哑铃卧推 | 3 | 8-12 | 10kg/只 | 90-120秒 | 肩胛骨收紧，手肘45° |
        | 上斜哑铃卧推 | 3 | 8-12 | 8kg/只 | 90-120秒 | 凳子调到30° |
        | 绳索夹胸 | 3 | 12-15 | 每侧5kg | 60秒 | 顶峰停1秒 |
        | 绳索下压 | 3 | 12-15 | 10-15kg | 60秒 | 大臂夹紧 |

        **拉伸（5分钟）**：胸部、三头各30秒

        ---

        ### 🔥 **周三：背 + 二头**

        **热身（5-8分钟）**：猫牛式10次、靠墙天使8次

        | 动作 | 组数 | 次数 | 建议重量 | 组间休息 | 动作要点 |
        |------|:----:|:----:|----------|----------|----------|
        | 高位下拉 | 4 | 8-12 | 35-40kg | 90秒 | 下拉到锁骨 |
        | 坐姿划船 | 3 | 10-12 | 30kg | 90秒 | 挺胸，不要后仰 |
        | 单臂哑铃划船 | 3 | 每侧10 | 12kg | 75秒 | 手肘贴近身体 |
        | 哑铃弯举 | 3 | 12 | 6kg/只 | 60秒 | 不要借力 |

        **拉伸（5分钟）**：背部、二头各30秒

        ---

        ### 🔥 **周四：腿 + 臀**

        **热身（5-8分钟）**：最伟大拉伸每侧3次、自重深蹲15次

        | 动作 | 组数 | 次数 | 建议重量 | 组间休息 | 动作要点 |
        |------|:----:|:----:|----------|----------|----------|
        | 高脚杯深蹲 | 4 | 10-12 | 12-16kg | 120秒 | 膝盖对脚尖 |
        | 罗马尼亚硬拉（哑铃） | 3 | 10-12 | 8-10kg/只 | 120秒 | 臀部往后坐 |
        | 保加利亚分腿蹲 | 2 | 8/侧 | 自重 | 90秒 | 前脚踩稳 |
        | 站姿提踵 | 3 | 15-20 | 自重 | 45秒 | 顶峰停1秒 |

        **拉伸（5分钟）**：大腿前后侧各30秒

        ---

        ### 🔥 **周五：肩 + 核心**

        **热身（5-8分钟）**：手臂绕环10次×2、靠墙天使8次

        | 动作 | 组数 | 次数 | 建议重量 | 组间休息 | 动作要点 |
        |------|:----:|:----:|----------|----------|----------|
        | 坐姿哑铃推举 | 3 | 8-12 | 8kg/只 | 120秒 | 不要耸肩 |
        | 哑铃侧平举 | 3 | 12-15 | 3-5kg/只 | 60秒 | 手肘微弯 |
        | 俯身飞鸟 | 3 | 12-15 | 3kg/只 | 60秒 | 背部挺直 |
        | 平板支撑 | 3 | 30-60秒 | 自重 | 60秒 | 身体成一条直线 |

        **拉伸（5分钟）**：肩部、腹部各30秒

        ---

        ### 🥗 **饮食建议**

        | 营养素 | 每日摄入 | 食物来源 |
        |--------|----------|----------|
        | 蛋白质 | 120g | 鸡胸肉、鸡蛋、牛奶 |
        | 碳水 | 250g | 米饭、燕麦 |
        | 脂肪 | 60g | 坚果、橄榄油 |

        ### 📈 **进阶规则**
        - 当某个动作3组都能做到12次时，下次加2.5kg
        - 每4周减载一周，组数减半，例如3组减到2组
        - 新手期（第1-4周）重点学动作，RPE 控制在 6-7

        坚持 8 周后，你会看到明显的变化！💪
    """.trimIndent()

    @Test fun DeepSeek_每天一张表_总览和饮食表不算() {
        check(deepseek, """
            周二 胸 + 三头
            热身 原地踏步 3分钟；arm-circle 10次×2；cat-cow 8次
            db-bench-press 3×8-12 每只10 歇120
            incline-db-press 3×8-12 每只8 歇120
            cable-crossover 3×12-15 每只5 歇60
            cable-pushdown 3×12-15 总重10-15 歇60
            周三 背 + 二头
            热身 cat-cow 10次；wall-angel 8次
            lat-pulldown 4×8-12 总重35-40 歇90
            seated-row 3×10-12 总重30 歇90
            one-arm-db-row 3×10/侧 每只12 歇75
            db-curl 3×12 每只6 歇60
            周四 腿 + 臀
            热身 greatest-stretch 每侧3次；air-squat 15次
            goblet-squat 4×10-12 总重12-16 歇120
            romanian-deadlift 3×10-12 每只8-10 歇120
            bulgarian-split-squat 2×8/侧 自重 歇90
            calf-raise 3×15-20 自重 歇45
            周五 肩 + 核心
            热身 arm-circle 10次×2；wall-angel 8次
            db-shoulder-press 3×8-12 每只8 歇120
            lateral-raise 3×12-15 每只3-5 歇60
            reverse-fly 3×12-15 每只3 歇60
            plank 3×30-60秒 自重 歇60
            周六 户外快走或慢跑
            cardio-sat 30 分钟
        """)
        val r = read(deepseek)
        assertEquals("没有一级标题就用默认名字", Plan().planName, r.plan.planName)
        assertEquals("坚持 8 周后、每 4 周都不是周期", Plan().cycleWeeks, r.plan.cycleWeeks)
        assertEquals("肩胛骨收紧，手肘45°", r.plan.exercise("db-bench-press").note)
        assertEquals("顶峰停1秒", r.plan.exercise("cable-crossover").note)
    }

    /** ChatGPT：Day 1 后面括号里写周几，每个动作下面一层小点写组数、次数、重量、休息。 */
    private val chatgpt = """
        # 12 周增肌训练计划

        下面是按“每周四练、每次 60 分钟”安排的版本。前 4 周以学动作为主。

        ---

        ## Day 1 - 推（周二）

        **热身 8 分钟**

        * 原地踏步 3 分钟
        * 手臂绕环：前后各 10 次
        * 靠墙天使：8 次

        **正式训练**

        1. **哑铃卧推**
           * 组数：3 组
           * 次数：8–12 次
           * 重量：每只 10–12 kg
           * 休息：120 秒
           * 要点：肩胛收紧，下放 2–3 秒

        2. **哑铃推举（坐姿）**
           * 组数：3 组
           * 次数：8–12 次
           * 重量：每只 8 kg
           * 休息：90–120 秒

        3. **哑铃侧平举**
           * 组数：3–4 组
           * 次数：12–15 次
           * 重量：每只 3 kg
           * 休息：60 秒
           * 备注：最后一组可以做到接近力竭

        ---

        ## Day 2 - 拉（周三）

        **热身 8 分钟**

        * 猫牛式：8 次
        * 靠墙天使：8 次

        **正式训练**

        1. **高位下拉**
           * 组数：3 组
           * 次数：8–12 次
           * 重量：35 kg
           * 休息：90 秒

        2. **单臂哑铃划船**
           * 组数：每侧 3 组
           * 次数：10 次
           * 重量：12 kg
           * 休息：60 秒

        3. **单杠悬垂**
           * 组数：3 组
           * 时长：20–30 秒
           * 休息：1 分 30 秒

        ---

        ## Day 3 - 腿（周五）

        **热身 8 分钟**

        * 髋铰链练习：10 次

        **正式训练**

        1. **杠铃深蹲**
           * 组数：4 组
           * 次数：6–8 次
           * 重量：20 kg（空杆）起
           * 休息：2–3 分钟

        2. **弓步蹲**
           * 组数：2 组
           * 次数：每条腿 10 次
           * 重量：自重
           * 休息：90 秒

        **有氧**

        * 户外快走 15 分钟

        ---

        ## 进阶方式

        * 三组都能做到 12 次后，每只加 1–2 kg。
        * 睡眠 7–9 小时，蛋白质每公斤体重 1.6–2.0 g。
    """.trimIndent()

    @Test fun ChatGPT_动作下面一层写组数次数() {
        check(chatgpt, """
            周二 推
            热身 原地踏步 3 分钟；arm-circle 前后各 10 次；wall-angel 8 次
            db-bench-press 3×8-12 每只10-12 歇120
            db-shoulder-press 3×8-12 每只8 歇120
            lateral-raise 3-4×12-15 每只3 歇60
            周三 拉
            热身 cat-cow 8 次；wall-angel 8 次
            lat-pulldown 3×8-12 总重35 歇90
            one-arm-db-row 3×10/侧 每只12 歇60
            单杠悬垂 3×20-30秒 自重 歇90
            周五 腿
            热身 hip-hinge 10 次
            barbell-squat 4×6-8 总重20 歇180
            lunge 2×10/侧 自重 歇90
            cardio-walk 15 分钟
        """)
        val r = read(chatgpt)
        assertEquals("12 周增肌训练计划", r.plan.planName)
        assertEquals(12, r.plan.cycleWeeks)
        assertEquals("肩胛收紧，下放 2–3 秒", r.plan.exercise("db-bench-press").note)
        assertEquals("最后一组可以做到接近力竭", r.plan.exercise("lateral-raise").note)
    }

    /** ChatGPT 的另一种排法：动作名单独一行，下面几行只有数字，没有小点。 */
    @Test fun ChatGPT_数字单独成行() = check("""
        可以，按每次 60 分钟安排。

        # 周二｜胸 + 三头

        ### 热身：8 分钟

        - 原地踏步：3 分钟
        - 手臂绕环：前后各 10 次

        ### 正式训练

        1. **哑铃卧推**
           3 组 × 8–12 次
           每只 10–12 kg
           组间休息 120 秒

        2. **史密斯卧推**
           3 组 × 10 次
           20 kg
           组间休息 90 秒

        3. **绳索下压**
           3 组 × 10–15 次
           10 kg
           组间休息 60 秒

        ### 有氧：10 分钟

        户外快走，能说话但有点喘。

        # 周四｜腿

        ### 正式训练

        1. **腿举**
           3 组 × 10–15 次
           40 kg
           组间休息 120 秒

        2. **俯卧腿弯举**
           3 组 × 12 次
           15 kg
           组间休息 90 秒
    """.trimIndent(), """
        周二 胸 + 三头
        热身 原地踏步 3 分钟；arm-circle 前后各 10 次
        db-bench-press 3×8-12 每只10-12 歇120
        smith-bench-press 3×10 总重20 歇90
        cable-pushdown 3×10-15 总重10 歇60
        cardio-tue 10 分钟
        周四 腿
        热身照旧
        leg-press 3×10-15 总重40 歇120
        lying-leg-curl 3×12 总重15 歇90
    """)

    /** Kimi：第一天、第二天，没有周几，按顺序放到现在练的那几天。 */
    @Test fun Kimi_第几天没写周几_按现在的训练日排() = check("""
        **第一天：胸部训练**
        1. 平板哑铃卧推：4组，每组8-12次，组间休息60-90秒
        2. 上斜哑铃卧推：3组，每组10-12次
        3. 蝴蝶机夹胸：3组，每组12-15次
        4. 俯卧撑：3组，做到力竭

        **第二天：背部训练**
        1. 引体向上（可用弹力带辅助）：3组，每组6-8次
        2. 高位下拉：4组，每组10-12次
        3. 坐姿绳索划船：3组，每组10-12次

        **第三天：休息**

        **第四天：腿部训练**
        1. 杠铃深蹲：4组，每组8-10次，组间休息2分钟
        2. 坐姿腿屈伸：3组，每组12-15次
        3. 坐姿腿弯举：3组，每组12-15次

        **第五天：肩部训练**
        1. 哑铃肩推：4组，每组8-12次
        2. 哑铃侧平举：3组，每组12-15次

        **注意事项：**
        - 训练前热身5-10分钟，训练后拉伸5-10分钟
        - 每周训练4次，每次45-60分钟
        - 组间休息60-90秒
    """.trimIndent(), """
        周二 胸部训练
        热身照旧
        db-bench-press 4×8-12 每只10 歇90
        incline-db-press 3×10-12 每只8 歇120
        pec-deck 3×12-15 总重20 歇75
        push-up 3×8-15 自重 歇90
        周三 背部训练
        热身照旧
        pull-up 3×6-8 自重 歇120
        lat-pulldown 4×10-12 总重35 歇90
        seated-row 3×10-12 总重30 歇90
        周四 腿部训练
        热身照旧
        barbell-squat 4×8-10 总重20 歇120
        leg-extension 3×12-15 总重20 歇75
        leg-curl 3×12-15 总重15 歇90
        周五 肩部训练
        热身照旧
        db-shoulder-press 4×8-12 每只8 歇120
        lateral-raise 3×12-15 每只3 歇60
    """)

    /** 通义：训练日 A、B，周几写在前面的安排里；还有 RPE、节奏、百分比这些干扰数字。 */
    @Test fun 通义_训练日AB按安排对上周几() {
        val text = """
            ## 📌 一周安排（第1-4周）
            - 周二：训练日A
            - 周四：训练日B
            - 周六：训练日A
            - 其余时间休息

            ## 训练日A：胸 + 背
            🔸 **热身**：快走5分钟 + 手臂绕环15次

            1. **杠铃卧推** 4组 × 6–8次 @ RPE 8，40kg，休息 2–3 分钟
               - 节奏：3-1-1-0（下放3秒，底部停1秒）
               - 强度约 75% 1RM，留 2 次余力（RIR 2）
            2. **杠铃划船** 4组 × 8次，40kg，休息90秒
            3. **双杠臂屈伸** 3组 × 力竭，休息90秒
            4. **面拉** 3组 × 15次，7.5kg，休息60秒

            ## 训练日B：腿
            🔸 **热身**：猫牛式10次 → 臀桥15次

            1. **硬拉** 3组 × 5次 @ RPE 7，60kg，休息3分钟
            2. **腿举** 3组 × 12次，80kg，休息120秒
            3. **单腿罗马尼亚硬拉** 每侧2组 × 10次，每只6kg，休息60秒
            4. **卷腹** 3组 × 20次，节奏 2-0-2

            ## ⚠️ 提醒
            训练时间 18:30–19:40，12月29日开始。第1周每个动作少做1组。
        """.trimIndent()
        check(text, """
            周二 胸 + 背
            热身 快走 5分钟；arm-circle 15次
            barbell-bench-press 4×6-8 总重40 歇180
            barbell-row 4×8 总重40 歇90
            dips 3×6-12 自重 歇90
            face-pull 3×15 总重7.5 歇60
            周四 腿
            热身 cat-cow 10次；glute-bridge 15次
            deadlift 3×5 总重60 歇180
            leg-press 3×12 总重80 歇120
            single-leg-rdl 2×10/侧 每只6 歇60
            crunch 3×20 自重 歇60
            周六 胸 + 背
            热身 快走 5分钟；arm-circle 15次
            barbell-bench-press 4×6-8 总重40 歇180
            barbell-row 4×8 总重40 歇90
            dips 3×6-12 自重 歇90
            face-pull 3×15 总重7.5 歇60
        """)
        assertEquals("读不成数字的话留在备注里", "RPE 8；节奏：3-1-1-0（下放3秒，底部停1秒）；强度约 75% 1RM，留 2 次余力（RIR 2）", read(text).plan.exercise("barbell-bench-press").note)
        assertEquals(8, read(text).plan.cycleWeeks)
    }

    /** 从聊天软件里长按复制：表格变成制表符，标题的井号和加粗都没了。 */
    private val tabs = "周二 胸 + 肩（约60分钟）\n热身\n原地踏步 3分钟\n猫牛式 8次\n正式训练\n动作\t组数\t次数\t重量\t休息\n哑铃卧推\t3\t8-12\t每只10kg\t120秒\n哑铃推举\t3\t8-12\t每只8kg\t120秒\n" +
        "侧平举\t3\t12-15\t每只3kg\t60秒\n拉伸\n胸部拉伸 30秒\n肩部拉伸 30秒\n\n周三 背（约60分钟）\n热身\n猫牛式 8次\n正式训练\n动作\t组数\t次数\t重量\t休息\n高位下拉\t3\t8-12\t35kg\t90秒\n" +
        "坐姿划船\t3\t8-12\t30kg\t90秒\n哑铃弯举\t3\t10-15\t每只6kg\t60秒\n有氧\n户外快走 10分钟\n\n周四 休息\n\n注意事项\n每组留2-3次余力，组间休息不要超过2分钟。\n蛋白质每天120克。"

    @Test fun 聊天软件复制出来的_表格变成制表符() = check(tabs, """
        周二 胸 + 肩
        热身 原地踏步 3分钟；cat-cow 8次
        db-bench-press 3×8-12 每只10 歇120
        db-shoulder-press 3×8-12 每只8 歇120
        lateral-raise 3×12-15 每只3 歇60
        周三 背
        热身 cat-cow 8次
        lat-pulldown 3×8-12 总重35 歇90
        seated-row 3×8-12 总重30 歇90
        db-curl 3×10-15 每只6 歇60
        cardio-walk 10 分钟
    """)

    /** 一张大表：一行一个动作，同一天只在第一行写周几。 */
    @Test fun 一张大表_同一天只写一次周几() = check("""
        ## 四练计划表

        | 训练日 | 部位 | 动作名称 | 组数×次数 | 重量 | 间歇 |
        |:--|:--|:--|:--|:--|:--|
        | **周二** | 胸 | 哑铃卧推 | 3×8~12 | 单只10kg | 2分钟 |
        | | | 上斜哑铃卧推 | 3×8~12 | 单只8kg | 2分钟 |
        | | 三头 | 绳索下压 | 3×12~15 | 10kg | 60s |
        | **周三** | 背 | 高位下拉 | 4×10 | 35kg | 90s |
        | | | 单臂哑铃划船 | 3×10/侧 | 单只12kg | 60s |
        | | 有氧 | 户外慢跑 | 15min | - | - |
        | **周五** | 腿 | 高脚杯深蹲 | 4×12 | 12kg | 90s |
        | | | 臀桥 | 3×15 | 自重 | 60s |
        | | 核心 | 平板支撑 | 3×45s | 自重 | 45s |
        | 周六/周日 | 休息 | - | - | - | - |

        说明：单只指每只哑铃的重量。
    """.trimIndent(), """
        周二 胸 + 三头
        热身照旧
        db-bench-press 3×8-12 每只10 歇120
        incline-db-press 3×8-12 每只8 歇120
        cable-pushdown 3×12-15 总重10 歇60
        周三 背 + 有氧
        热身照旧
        lat-pulldown 4×10 总重35 歇90
        one-arm-db-row 3×10/侧 每只12 歇60
        cardio-jog 15 分钟
        周五 腿 + 核心
        热身照旧
        goblet-squat 4×12 总重12 歇90
        glute-bridge 3×15 自重 歇60
        plank 3×45秒 自重 歇45
    """)

    /** 一行就是一整天，动作挤在一个格子里，用 <br> 或顿号隔开。 */
    @Test fun 一行一整天_动作挤在一个格子里() = check("""
        | 星期 | 训练重点 | 训练内容 | 组间休息 |
        |---|---|---|---|
        | 周一 | 休息 | 散步或拉伸 | - |
        | 周二 | 胸+三头 | 1. 哑铃卧推 3×10<br>2. 上斜哑铃卧推 3×10<br>3. 绳索下压 3×12 | 90秒 |
        | 周三 | 背+二头 | 高位下拉 3×10、坐姿划船 3×10、哑铃弯举 3×12 | 90秒 |
        | 周四 | 有氧 | 户外慢跑 30 分钟 | - |
        | 周五 | 腿 | 高脚杯深蹲 4×10；腿举 3×12；提踵 3×20 | 60-90秒 |
        | 周末 | 休息 | 休息 | - |
    """.trimIndent(), """
        周二 胸+三头
        热身照旧
        db-bench-press 3×10 每只10 歇90
        incline-db-press 3×10 每只8 歇90
        cable-pushdown 3×12 总重10 歇90
        周三 背+二头
        热身照旧
        lat-pulldown 3×10 总重35 歇90
        seated-row 3×10 总重30 歇90
        db-curl 3×12 每只6 歇90
        周四 有氧
        cardio-jog 30 分钟
        周五 腿
        热身照旧
        goblet-squat 4×10 总重12 歇90
        leg-press 3×12 总重40 歇90
        calf-raise 3×20 自重 歇90
    """)

    /** “星期｜训练内容｜具体动作”：练哪里和动作分在两栏，表头叫什么的都有。 */
    @Test fun 大表里练哪里和动作分两栏() {
        val rows = "| 周二 | 胸+三头 | 哑铃卧推 4×8-12；绳索下压 3×12 |\n| 周三 | 腿部训练日 | 杠铃深蹲 4×6-8；腿弯举 3×12 |\n| 周日 | 休息 | — |"
        val want = """
            周二 胸+三头
            热身照旧
            db-bench-press 4×8-12 每只10 歇120
            cable-pushdown 3×12 总重10 歇60
            周三 腿部训练日
            热身照旧
            barbell-squat 4×6-8 总重20 歇150
            leg-curl 3×12 总重15 歇90
        """.trimIndent()
        listOf(
            "| 星期 | 训练内容 | 具体动作 |", "| 日期 | 训练计划 | 动作安排 |", "| 周几 | 练什么 | 动作 |", "| 星期 | 训练部位 | 具体动作 |", "| 星期 | 目标肌群 | 训练动作 |", "| 星期 | 训练类型 | 动作 |", "| 星期 | 训练内容 | 动作（组数×次数） |", "| 星期 | 安排 | 动作与组数 |",
            "| 训练日 | 内容 | 动作清单 |", "| 星期 | 训练重点 | 训练内容 |", "| 星期 | 计划 | 详细内容 |", "| 星期 | | 动作 |", "| | 训练内容 | 具体动作 |", "| Day | Focus | Exercises |",
        ).forEach { h ->
            listOf("$h\n|---|---|---|\n$rows", "$h\n$rows".replace(Regex("(?m)^\\| *| *\\|$"), "").replace(Regex(" *\\| *"), "\t")).forEach { text ->
                val r = read(text)
                assertEquals(text, want, r.brief())
                assertEquals("练哪里不进备注：$text", emptyList<String>(), r.notes())
            }
        }
        fun days(text: String) = read(text).let { r -> r.plan.days.map { "${it.title}${if (it.optional) "（可选）" else ""}：${it.exercises.joinToString("、") { e -> e.name }}" } + r.notes() }
        assertEquals(listOf("推（胸/肩/三头）：哑铃卧推、绳索下压", "背+二头：高位下拉、哑铃弯举", "主动恢复（可选）：快走"), days("| 星期 | 训练内容 | 具体动作 | 组间休息 |\n|---|---|---|---|\n| 周二 | 推（胸/肩/三头） | 哑铃卧推 4×8-12<br>绳索下压 3×12 | 90秒 |\n| 周四 | 背+二头（60分钟） | 高位下拉 4×10、哑铃弯举 3×12 | 90秒 |\n| 周六 | 主动恢复 | 快走30分钟 | - |"))
        assertEquals("整天的时长不要，整天的强度每个动作都写上", listOf("胸+三头：哑铃卧推、绳索下压", "有氧：户外慢跑", "哑铃卧推：RPE 7；肩胛收紧", "绳索下压：RPE 7；肩胛收紧"), days("| 星期 | 训练内容 | 具体动作 | 时长 | 强度 | 备注 |\n|---|---|---|---|---|---|\n| 周二 | 胸+三头 | 哑铃卧推 4×10；绳索下压 3×12 | 60分钟 | RPE 7 | 肩胛收紧 |\n| 周四 | 有氧 | 户外慢跑 30 分钟 | - | - | - |"))
        assertEquals("练哪里只写在总览表里", listOf("胸+三头：哑铃卧推", "腿：杠铃深蹲"), days("| 星期 | 训练内容 |\n|---|---|\n| 周二 | 胸+三头 |\n| 周四 | 腿 |\n\n### 周二\n1. 哑铃卧推 4×10\n### 周四\n1. 杠铃深蹲 4×8"))
        assertEquals("一行一个动作", listOf("胸 + 三头：哑铃卧推、绳索下压", "背：高位下拉"), days("| 星期 | 训练内容 | 动作 | 组数 | 次数 |\n|---|---|---|---|---|\n| 周二 | 胸 | 哑铃卧推 | 4 | 10 |\n| 周二 | 三头 | 绳索下压 | 3 | 12 |\n| 周四 | 背 | 高位下拉 | 4 | 10 |"))
        assertEquals("不是部位的字还是备注，不当标题", listOf("训练：哑铃卧推、绳索下压", "哑铃卧推：中，肩胛收紧", "绳索下压：低，大臂夹紧"), days("| 星期 | 动作 | 组数 | 次数 | 难度 | 小窍门 |\n|---|---|---|---|---|---|\n| 周二 | 哑铃卧推 | 4 | 10 | 中 | 肩胛收紧 |\n| | 绳索下压 | 3 | 12 | 低 | 大臂夹紧 |"))
    }

    @Test fun 一行一天_动作分在好几栏() {
        val want = """
            周二 胸+三头
            热身 原地踏步 5 分钟；arm-circle 10 次
            db-bench-press 4×10 每只10 歇90
            cable-crossover 3×12 每只5 歇90
            cable-pushdown 3×12 总重10 歇90
            cardio-tue 10 分钟
        """
        check("| 星期 | 部位 | 热身 | 主训练 | 有氧 | 拉伸 | 组间休息 |\n|---|---|---|---|---|---|---|\n| 周二 | 胸+三头 | 原地踏步 5 分钟<br>手臂绕环 10 次 | 哑铃卧推 4×10<br>绳索夹胸 3×12<br>绳索下压 3×12 | 快走 10 分钟 | 胸部拉伸 30秒 | 90秒 |", want)
        val three = "\n周二 胸+三头\n热身照旧\ndb-bench-press 4×10 每只10 歇120\ncable-crossover 3×12 每只5 歇75\ncable-pushdown 3×12 总重10 歇60"
        check("| 星期 | 部位 | 动作1 | 动作2 | 动作3 |\n|---|---|---|---|---|\n| 周二 | 胸+三头 | 哑铃卧推 4×10 | 绳索夹胸 3×12 | 绳索下压 3×12 |", three)
        check("| 星期 | 训练内容 | 主项 | 辅助动作 |\n|---|---|---|---|\n| 周二 | 胸+三头 | 哑铃卧推 4×10 | 绳索夹胸 3×12<br>绳索下压 3×12 |", three)
        assertEquals("没安排的格子不影响", listOf("db-bench-press", "cable-pushdown"), read("| 星期 | 力量 | 有氧 |\n|---|---|---|\n| 周二 | 哑铃卧推 4×10；绳索下压 3×12 | 无 |").plan.days.single().exercises.map { it.id })
    }

    /** 格子里不能换行，AI 就自己编号；从聊天软件里复制，换行也会丢。 */
    @Test fun 几个动作编了号写在一行里() {
        val want = """
            周二 胸+肩
            热身照旧
            db-bench-press 4×8-12 每只18 歇120
            db-shoulder-press 3×10 每只8 歇120
            lateral-raise 3×15 每只3 歇60
        """
        listOf("① %a② %b③ %c", "①%a ②%b ③%c", "1. %a 2. %b 3. %c", "1) %a；2) %b；3) %c", "1、%a 2、%b 3、%c", "（%a）②%b③%c".replace("（%a）", "①%a")).forEach { list ->
            val moves = list.replace("%a", "哑铃卧推 4×8-12（每只18kg）").replace("%b", "哑铃推举 3×10").replace("%c", "侧平举 3×15")
            check("| 星期 | 部位 | 动作 |\n|---|---|---|\n| 周二 | 胸+肩 | $moves |", want)
            check("| 星期 | 训练重点 | 训练内容 |\n|---|---|---|\n| 周二 | 胸+肩 | $moves |", want)
            check("周二（胸+肩）：$moves", want)
            check("周二：胸+肩\n$moves", want)
        }
        assertEquals("要点里编的号不拆", listOf("哑铃卧推：①肩胛收紧 ②手肘45度", "绳索夹胸：RPE 8. 慢放 2 秒"), read("周二\n1. 哑铃卧推 4×10\n   - 要点：①肩胛收紧 ②手肘45度\n2. 绳索夹胸 3×12 @ RPE 8. 慢放 2 秒").notes())
    }

    /** 两天练一样的内容，写在一个标题里。 */
    @Test fun 两天写在一个标题里_两天都有() = check("""
        **周二 / 周五：胸 + 三头**
        - 哑铃卧推：3 x 8-12，10kg*2，组间休息 90s
        - 双杠臂屈伸：3 x 8，组间休息 90s
        - 绳索下压：3 x 12-15，10kg，组间休息 60s
          - 要点：大臂夹紧身体
          - 顶端停 1 秒

        **周三、周六：背 + 二头**
        - 引体向上：4 x 6，组间休息 2min
        - 坐姿划船：3 x 10，30kg，组间休息 90s
        - 杠铃弯举：3 x 10，15kg，组间休息 60s

        **周一、周四、周日：休息**
    """.trimIndent(), """
        周二 胸 + 三头
        热身照旧
        db-bench-press 3×8-12 每只10 歇90
        dips 3×8 自重 歇90
        cable-pushdown 3×12-15 总重10 歇60
        周三 背 + 二头
        热身照旧
        pull-up 4×6 自重 歇120
        seated-row 3×10 总重30 歇90
        barbell-curl 3×10 总重15 歇60
        周五 胸 + 三头
        热身照旧
        db-bench-press 3×8-12 每只10 歇90
        dips 3×8 自重 歇90
        cable-pushdown 3×12-15 总重10 歇60
        周六 背 + 二头
        热身照旧
        pull-up 4×6 自重 歇120
        seated-row 3×10 总重30 歇90
        barbell-curl 3×10 总重15 歇60
    """)

    /** 中英文混着写，重量有磅的。 */
    @Test fun 中英文混写_磅不当成公斤() {
        val text = """
            # Push / Pull / Legs 三分化

            ### Tuesday – Push 推

            **Warm-up (5–8 min)**
            - Arm circles 手臂绕环 10 reps each direction
            - 靠墙天使 Wall Angel 8 reps

            **Main workout**
            1. Dumbbell Bench Press（哑铃卧推） – 3 sets × 8–12 reps, 10 kg each, rest 120s
            2. 上斜哑铃卧推 (Incline DB Press) – 3 x 10, 20 lb
            3. Lateral Raise 侧平举: 3 sets of 15 reps, 3kg per hand, rest 45-60 sec
            4. Tricep Pushdown – 3 × 12, 25 lbs (11 kg), rest 60s

            ### Thursday – Pull 拉
            1. Lat Pulldown – 4 x 10, 35 kg, rest 90 sec
            2. Seated Cable Row 坐姿绳索划船 – 3 x 10, 30 kg, rest 90 sec
            3. Hammer Curl – 3 x 12, 6 kg/hand

            ### Saturday – Legs 腿
            1. Goblet Squat 高脚杯深蹲 – 4 x 10, 12 kg, rest 2 min
            2. Romanian Deadlift (RDL) – 3 x 10, 8 kg each
            3. Leg Press – 3 x 12, 40 kg
            4. Plank – 3 x 45 sec

            **Cool-down**: stretch 5 min
        """.trimIndent()
        check(text, """
            周二 Push 推
            热身 arm-circle 10 reps each direction；wall-angel 8 reps
            db-bench-press 3×8-12 每只10 歇120
            incline-db-press 3×10 每只8 歇120
            lateral-raise 3×15 每只3 歇60
            cable-pushdown 3×12 总重11 歇60
            周四 Pull 拉
            热身照旧
            lat-pulldown 4×10 总重35 歇90
            seated-row 3×10 总重30 歇90
            hammer-curl 3×12 每只6 歇60
            周六 Legs 腿
            热身照旧
            goblet-squat 4×10 总重12 歇120
            romanian-deadlift 3×10 每只8 歇120
            leg-press 3×12 总重40 歇120
            plank 3×45秒 自重 歇60
        """)
        assertEquals("Push / Pull / Legs 三分化", read(text).plan.planName)
        assertEquals("磅数留在备注里", "20 lb", read(text).plan.exercise("incline-db-press").note)
    }

    /** 手机上看着像聊天的写法：没有任何记号，组数用汉字。 */
    @Test fun 没有任何记号_组数用汉字() = check("""
        星期二 胸肩
        热身：原地踏步三分钟，手臂绕环十次，猫牛式八次
        哑铃卧推 三组 每组十次 每只10公斤 组间休息一分半
        哑铃推举 三组 每组八到十二次 每只8公斤 组间休息两分钟
        侧平举 三组 每组十五次 每只3公斤 组间休息一分钟
        练完拉伸五分钟

        星期四 背腿
        热身：猫牛式八次，自重深蹲十次
        高位下拉 四组 每组十次 35公斤 组间休息90秒
        单臂哑铃划船 左右各三组 每组十次 每只12公斤
        高脚杯深蹲 三组 每组十二次 12公斤
        平板支撑 三组 每组三十秒
        最后快走十分钟

        星期六 星期天 休息
    """.trimIndent(), """
        周二 胸肩
        热身 原地踏步 3分钟；arm-circle 10次；cat-cow 8次
        db-bench-press 3×10 每只10 歇90
        db-shoulder-press 3×8-12 每只8 歇120
        lateral-raise 3×15 每只3 歇60
        周四 背腿
        热身 cat-cow 8次；air-squat 10次
        lat-pulldown 4×10 总重35 歇90
        one-arm-db-row 3×10/侧 每只12 歇75
        goblet-squat 3×12 总重12 歇120
        plank 3×30秒 自重 歇60
        cardio-thu 10 分钟
    """)

    /** Claude：热身一行用箭头串起来，表头写“组 × 次”。 */
    @Test fun Claude_热身用箭头串起来() {
        val text = """
            # 四分化训练计划

            **目标**：增肌 | **频率**：每周 4 次 | **时长**：约 60 分钟

            > 重量是起始建议，做满次数上限再往上加。

            ## 周二 · 胸 + 三头

            *热身 8 分钟：原地踏步 3 分钟 → 手臂绕环 前后各 10 次 → 轻重量哑铃卧推 2 × 10*

            | 动作 | 组 × 次 | 重量 | 休息 | 备注 |
            |---|---|---|---|---|
            | 哑铃卧推 | 3 × 8–12 | 每只 10–12 kg | 120 秒 | 主项 |
            | 坐姿推胸 | 3 × 10–12 | 20 kg | 90 秒 | |
            | 颈后臂屈伸 | 3 × 12–15 | 8 kg | 60 秒 | 双手握一只哑铃 |

            **收尾**：户外快走 10 分钟

            ## 周四 · 腿 + 核心

            *热身 8 分钟：最伟大拉伸 每侧 3 次 → 臀桥 12 次*

            | 动作 | 组 × 次 | 重量 | 休息 | 备注 |
            |---|---|---|---|---|
            | 腿举 | 4 × 10–15 | 40 kg | 120 秒 | 主项 |
            | 坐姿腿弯举 | 3 × 12–15 | 15 kg | 90 秒 | |
            | 死虫 | 2 × 8–10/侧 | — | 60 秒 | 腰贴地 |

            **收尾**：户外快走或慢跑 20 分钟

            ## 怎么进阶

            | 阶段 | 组数 | 次数 | 强度 |
            |---|---|---|---|
            | 第 1–2 周 | 2 | 12 | RPE 6 |
            | 第 3–8 周 | 3 | 8–12 | RPE 7–8 |
        """.trimIndent()
        check(text, """
            周二 胸 + 三头
            热身 原地踏步 3 分钟；arm-circle 前后各 10 次；轻重量哑铃卧推 2 × 10
            db-bench-press 3×8-12 每只10-12 歇120
            chest-press-machine 3×10-12 总重20 歇90
            overhead-triceps-extension 3×12-15 总重8 歇60
            cardio-tue 10 分钟
            周四 腿 + 核心
            热身 greatest-stretch 每侧 3 次；glute-bridge 12 次
            leg-press 4×10-15 总重40 歇120
            leg-curl 3×12-15 总重15 歇90
            dead-bug 2×8-10/侧 自重 歇60
            cardio-thu 20 分钟
        """)
        assertEquals("四分化训练计划", read(text).plan.planName)
        assertEquals(listOf("颈后臂屈伸：双手握一只哑铃", "死虫式：腰贴地"), read(text).notes().filter { "主项" !in it })
    }

    /** 每天只有一行，动作用逗号隔开。 */
    @Test fun 每天一行() = check("""
        帮你排好啦～
        1. 周二（胸）：哑铃卧推 3×10，上斜哑铃卧推 3×10，绳索夹胸 3×12
        2. 周三（背）：高位下拉 3×10，坐姿划船 3×10，哑铃弯举 3×12
        3. 周四：休息
        4. 周五（腿+肩）：高脚杯深蹲 3×10，哑铃推举 3×10，侧平举 3×15
        5. 周六（可选）：户外慢跑 30分钟
        6. 周日：休息
        每次练完记得拉伸哦！
    """.trimIndent(), """
        周二 胸
        热身照旧
        db-bench-press 3×10 每只10 歇120
        incline-db-press 3×10 每只8 歇120
        cable-crossover 3×12 每只5 歇75
        周三 背
        热身照旧
        lat-pulldown 3×10 总重35 歇90
        seated-row 3×10 总重30 歇90
        db-curl 3×12 每只6 歇60
        周五 腿+肩
        热身照旧
        goblet-squat 3×10 总重12 歇120
        db-shoulder-press 3×10 每只8 歇120
        lateral-raise 3×15 每只3 歇60
        周六 训练（可选）
        cardio-jog 30 分钟
    """)

    /** 格式全丢：每个数字单独一行，连缩进都没有；还有认不出来的动作。 */
    @Test fun 缩进全丢_数字各占一行() {
        val text = """
            训练计划
            周二：胸部
            1. 哑铃卧推
            组数：3组
            次数：8–12次
            重量：每只 8–10 kg
            休息：90秒
            要点：肩胛收紧
            2. 坐姿推胸
            组数：3组
            次数：10次
            重量：20kg
            休息：60秒
            3. 神秘器械推胸
            4. 俯卧撑
            次数：15次
            周五：背部
            1. 高位下拉
            组数：4组
            次数：10次
            重量：35kg
            休息：90秒
            2. T杠划船
            组数：3组
            次数：8次
            重量：20kg
            休息：2分钟
            要点：背挺直
            要点：手肘贴近身体
            饮食建议
            训练后30分钟内补充蛋白质30克
        """.trimIndent()
        check(text, """
            周二 胸部
            热身照旧
            db-bench-press 3×8-12 每只8-10 歇90
            chest-press-machine 3×10 总重20 歇60
            push-up 3×15 自重 歇90
            周五 背部
            热身照旧
            lat-pulldown 4×10 总重35 歇90
            t-bar-row 3×8 总重20 歇120
            没读懂 神秘器械推胸
        """)
        assertEquals(listOf("哑铃卧推：肩胛收紧", "T 杠划船：背挺直；手肘贴近身体"), read(text).notes())
    }

    /** 横着排的周计划：一列是一天。 */
    @Test fun 横着排的表_一列一天() = check("""
        | 周二 | 周三 | 周四 | 周五 |
        |---|---|---|---|
        | 胸 | 背 | 休息 | 腿 |
        | 哑铃卧推 3×10 | 高位下拉 3×10 | | 腿举 3×12 |
        | 哑铃飞鸟 3×12 | 坐姿划船 3×10 | | 腿屈伸 3×15 |
        | 绳索下压 3×12 | 哑铃弯举 3×12 | | 提踵 3×20 |
    """.trimIndent(), """
        周二 胸
        热身照旧
        db-bench-press 3×10 每只10 歇120
        db-fly 3×12 每只6 歇75
        cable-pushdown 3×12 总重10 歇60
        周三 背
        热身照旧
        lat-pulldown 3×10 总重35 歇90
        seated-row 3×10 总重30 歇90
        db-curl 3×12 每只6 歇60
        周五 腿
        热身照旧
        leg-press 3×12 总重40 歇120
        leg-extension 3×15 总重20 歇75
        calf-raise 3×20 自重 歇60
    """)

    /** 分 A、B、C 几段，超级组的轮数和休息写在小标题上。 */
    @Test fun 字母分段和超级组() = check("""
        周二（胸+三头，60min）
        A. 热身 8min
        - 椭圆机 5min
        - 弹力带肩外旋 2×15
        B. 主项
        1) 哑铃卧推 4x8-10 RPE7 休2min
        2) 上斜哑铃卧推 3x10-12 休90s
        C. 辅助
        3) 绳索下压 3x12-15 休60s
        D. 拉伸 5min

        ### 周五：手臂
        **超级组 1（4 轮，组间休息 75 秒）**
        - A1. 哑铃弯举 12 次
        - A2. 绳索下压 12 次

        **超级组 2（2 轮，组间休息 45 秒）**
        - B1. 锤式弯举 15 次
        - B2. 颈后臂屈伸 15 次
    """.trimIndent(), """
        周二 胸+三头
        热身 椭圆机 5min；弹力带肩外旋 2×15
        db-bench-press 4×8-10 每只10 歇120
        incline-db-press 3×10-12 每只8 歇90
        cable-pushdown 3×12-15 总重10 歇60
        周五 手臂
        热身照旧
        db-curl 4×12 每只6 歇75
        cable-pushdown 4×12 总重10 歇75
        hammer-curl 2×15 每只6 歇45
        overhead-triceps-extension 2×15 总重8 歇45
    """)

    /** 每个动作一张卡片：动作名是小标题，下面一栏一栏写。 */
    @Test fun 动作名写成小标题() {
        val text = """
            ## 周二：胸部

            #### 1. 哑铃卧推（主项）
            - **组数**：4
            - **次数**：8-12
            - **重量**：10kg/只
            - **休息**：120秒
            - **动作要点**：
              - 肩胛骨后缩下沉
              - 下放时吸气，推起时呼气

            #### 2. 史密斯卧推
            - **组数/次数**：3 组 / 10 次
            - **重量**：选择能完成 12 次的重量
            - **目标肌群**：胸大肌

            #### 有氧
            - 快走 15 分钟
        """.trimIndent()
        check(text, """
            周二 胸部
            热身照旧
            db-bench-press 4×8-12 每只10 歇120
            smith-bench-press 3×10 总重20 歇90
            cardio-tue 15 分钟
        """)
        assertEquals(listOf("哑铃卧推：肩胛骨后缩下沉；下放时吸气，推起时呼气", "史密斯卧推：重量：选择能完成 12 次的重量"), read(text).notes())
    }

    /** 热身和正式训练各一张表；同一格里用 <br> 写了好几个动作，组数次数也一行对一行。 */
    @Test fun 一天两张表_和一格对一格的表() = check("""
        ## 周二：胸 + 肩
        ### 热身（8 分钟）
        | 热身动作 | 时长/次数 | 说明 |
        |---|---|---|
        | 原地踏步 | 3 分钟 | 由慢到快 |
        | 手臂绕环 | 前后各 10 次 | 幅度逐渐加大 |
        ### 正式训练
        | 动作 | 组数 | 次数 | 休息 |
        |---|---|---|---|
        | 哑铃卧推 | 3 组 | 8 - 12 次 | 90 秒 |
        ### 拉伸（5 分钟）
        | 动作 | 时长 |
        |---|---|
        | 胸部拉伸 | 每侧 30 秒 |

        ## 其他几天
        | 星期 | 部位 | 动作 | 组数 | 次数 |
        |---|---|---|---|---|
        | 周四 | 背 | 高位下拉<br>坐姿划船 | 4<br>3 | 10<br>12 |
        | 周六 | 腿 | 腿举 | 3 | 15 |
    """.trimIndent(), """
        周二 胸 + 肩
        热身 原地踏步 3 分钟，由慢到快；arm-circle 前后各 10 次，幅度逐渐加大
        db-bench-press 3×8-12 每只10 歇90
        周四 背
        热身照旧
        lat-pulldown 4×10 总重35 歇90
        seated-row 3×12 总重30 歇90
        周六 腿
        热身照旧
        leg-press 3×15 总重40 歇120
    """)

    /** 大表里周几单独占一行；没写重量的格子是一条横线。 */
    @Test fun 大表里周几单独占一行() = check("""
        | 动作 | 组数 | 次数 | 重量 |
        |---|---|---|---|
        | **周二 胸** | | | |
        | 哑铃卧推 | 3 | 10 | 每只12kg |
        | 俯卧撑 | 3 | 15 | - |
        | **周四 背** | | | |
        | 高位下拉 | 3 | 10 | 40kg |

        组间休息自己掌握。
    """.trimIndent(), """
        周二 胸
        热身照旧
        db-bench-press 3×10 每只12 歇120
        push-up 3×15 自重 歇90
        周四 背
        热身照旧
        lat-pulldown 3×10 总重40 歇90
    """)

    /** 表格复制出来一格占了一行；一组一组写的。 */
    @Test fun 一格占一行_一组占一行() = check("""
        周二 胸
        动作
        组数
        次数
        重量
        休息
        哑铃卧推
        3
        8-12
        12kg/只
        90秒
        绳索下压
        4
        15
        10kg
        45秒
        周四 背
        高位下拉
        第1组：30kg × 12次
        第2组：35kg × 10次
        第3组：40kg × 8次
        坐姿划船：第一组12次，第二组10次
    """.trimIndent(), """
        周二 胸
        热身照旧
        db-bench-press 3×8-12 每只12 歇90
        cable-pushdown 4×15 总重10 歇45
        周四 背
        热身照旧
        lat-pulldown 3×8-12 总重30-40 歇90
        seated-row 2×10-12 总重30 歇90
    """)

    @Test fun 导入页上的例子() = check("周二 胸\n哑铃卧推 3组 8-12次 10kg\n上斜哑铃卧推 3组 8-12次", """
        周二 胸
        热身照旧
        db-bench-press 3×8-12 每只10 歇120
        incline-db-press 3×8-12 每只8 歇120
    """)

    // ---------- 天和周几 ----------

    private fun weekdays(text: String, data: AppData = current) = read(text, data).plan.days.map { it.weekday to it.title }

    @Test fun 日期标题的各种写法() {
        mapOf(
            "### 周二：胸 + 肩" to "胸 + 肩", "**星期二 · 胸肩（约60分钟）**" to "胸肩", "周二（12月29日）胸" to "胸", "Day 1 - 推（周二）" to "推", "一、周二 胸" to "胸",
            "【周二】胸" to "胸", "💪 **周二｜胸部训练** 💪" to "胸部训练", "第一天（周二）：胸 + 三头" to "胸 + 三头", "周二（胸+三头）：" to "胸+三头", "礼拜二胸部训练" to "胸部训练",
            "## 1. 周二 – 推（胸、肩、三头）" to "推（胸、肩、三头）", "周二 18:30–19:40 胸" to "胸", "Tue: Chest" to "Chest", "### 胸部训练（周二）" to "胸部训练", "> **周二**" to "训练",
            "- **周二**（Day 1）：胸" to "胸", "第1周 周二：胸" to "胸", "周二练胸" to "胸", "周二 训练A：胸" to "胸", "★ 周二 ★ 胸" to "胸", "### 2.1 周二：胸" to "胸", "训练日：周二" to "训练", "TUESDAY: CHEST" to "CHEST",
        ).forEach { (head, title) -> assertEquals(head, listOf(2 to title), weekdays("$head\n哑铃卧推 3×10")) }
    }

    /** 提示词里写了今天几号，AI 常把日期一起写进标题。 */
    @Test fun 标题里带日期也认得出周几() {
        mapOf(
            "12月29日 周二：胸" to "胸", "### 12月29日 周二 胸" to "胸", "2026-12-29 周二：胸" to "胸", "12/29 周二 胸" to "胸", "12-29 周二：胸" to "胸", "2026.12.29 周二 胸" to "胸", "2026/12/29（周二）胸" to "胸", "### 2026年12月29日 星期二 胸" to "胸",
            "12月29日（周二）：胸 + 三头" to "胸 + 三头", "### 12月29日（周二）：胸 + 三头" to "胸 + 三头", "- 12月29日 周二：胸" to "胸", "1. 12月29日 周二：胸" to "胸", "📅 12月29日 · 周二 · 胸" to "胸", "### 12月29日 周二｜胸" to "胸", "12月29日周二 胸" to "胸",
            "【12月29日 周二】胸" to "胸", "**12月29日，周二：胸**" to "胸", "29号（周二）：胸" to "胸", "日期：12月29日 周二" to "训练", "第1周 12月29日 周二：胸" to "胸", "今天（周二）：胸" to "胸", "明天（12月29日 周二）：胸" to "胸",
            "第1天（12月29日 周二）：胸" to "胸", "第一天 12月29日 周二 胸" to "胸", "### Day 1（12/29 周二）：胸" to "胸", "### Day 1 · 12月29日（周二）· 胸" to "胸", "### 胸（12月29日 周二）" to "胸", "### 胸 + 三头 | 12月29日 周二" to "胸 + 三头",
            "周二（12月29日）：胸" to "胸", "周二，12月29日：胸" to "胸", "### 周二 12/29：胸" to "胸", "### 周二（约60分钟）：胸 + 三头" to "胸 + 三头",
            "第一天（周二，约60分钟）：胸" to "胸", "12月29日（周二，胸 + 三头）" to "胸 + 三头", "### Day 1（周二，12月29日）：胸" to "胸",
            "### Tuesday, December 29 – Push" to "Push", "Tue, Dec 29: Push" to "Push", "Dec 29 (Tue): Chest" to "Chest", "### December 29 (Tuesday) – Push" to "Push", "12/29 Tue: Chest" to "Chest",
        ).forEach { (head, title) ->
            val day = read("$head\n哑铃卧推 3×10\n高位下拉").plan.days.single()
            assertEquals(head, 2 to title, day.weekday to day.title)
            assertEquals("日期里的数字不当组数：$head", listOf("3×10-10", "3×8-12"), day.exercises.map { "${it.sets}×${it.lower}-${it.upper}" })
        }
        val body = "周二：胸\n- 哑铃卧推 3×10\n周四：背\n- 高位下拉 3×10"
        listOf("12月29日 周二开始执行，先按这个练两周。", "从 12月29日 周二开始，每周练四次。", "3-4 周日常活动照旧。", "8-12 周一个周期。", "周二 3-4 组就够了。").forEach { assertEquals("这是一句话：$it", listOf(2 to "胸", 4 to "背"), weekdays("$it\n\n$body")) }
        assertEquals("几点几分不是日期", listOf(2 to "胸", 4 to "胸"), weekdays("周二、周四 12:00 胸\n- 哑铃卧推 3×10"))
    }

    @Test fun 表格里日期和周几写在一格() {
        val want = """
            周二 胸
            热身照旧
            db-bench-press 4×10 每只10 歇120
            cable-crossover 3×12 每只5 歇75
            周三 腿
            热身照旧
            barbell-squat 4×8 总重20 歇150
            leg-curl 3×12 总重15 歇90
        """
        check("| 日期 | 部位 | 动作 |\n|---|---|---|\n| 12月29日 周二 | 胸 | 哑铃卧推 4×10；绳索夹胸 3×12 |\n| 12月30日 周三 | 腿 | 杠铃深蹲 4×8；腿弯举 3×12 |", want)
        check("| 日期 | 部位 | 动作 | 组数×次数 |\n|---|---|---|---|\n| 12/29<br>周二 | 胸 | 哑铃卧推<br>绳索夹胸 | 4×10<br>3×12 |\n| 12/30<br>周三 | 腿 | 杠铃深蹲<br>腿弯举 | 4×8<br>3×12 |", want)
        check("| 12月29日 周二 | 12月30日 周三 |\n|---|---|\n| 胸 | 腿 |\n| 哑铃卧推 4×10 | 杠铃深蹲 4×8 |\n| 绳索夹胸 3×12 | 腿弯举 3×12 |", want)
    }

    @Test fun 认不出是哪天的标题_下面的动作要告诉用户() {
        fun text(head: String, moves: String) = "### 周二：胸\n1. 哑铃卧推 4×10\n$head\n$moves\n### 周四：背\n1. 高位下拉 4×10\n\n### 注意事项\n- 哑铃卧推 3×12 能做满就加重\n"
        fun check(head: String, moves: String, vararg skipped: String) = read(text(head, moves)).let {
            assertEquals(head, listOf(2 to 1, 4 to 1), it.plan.days.map { d -> d.weekday to d.exercises.size })
            assertEquals(head, skipped.toList(), it.skipped)
        }
        check("### 星期叁：腿", "1. 杠铃深蹲 4×8\n2. 腿弯举 3×12", "星期叁：腿", "杠铃深蹲 4×8", "腿弯举 3×12")
        check("### 12月30日：腿", "| 动作 | 组数 | 次数 |\n|---|---|---|\n| 杠铃深蹲 | 4 | 8 |", "12月30日：腿", "杠铃深蹲 | 4 | 8")
        check("### 小结", "这两天练上肢，记得多喝水。")
        check("### 通用热身", "- 猫牛式 8 次\n- 手臂绕环 10 次")
        check("### 动作讲解", "- 杠铃深蹲：膝盖对着脚尖，慢慢蹲下去。\n- 腿弯举：慢放。")
    }

    @Test fun 一个标题写了好几天() {
        val body = "\n- 哑铃卧推 3×10"
        mapOf(
            "周二 / 周五：胸" to listOf(2, 5), "周二、周五" to listOf(2, 5), "周二和周四" to listOf(2, 4), "周一三五：全身" to listOf(1, 3, 5), "周二/四/六" to listOf(2, 4, 6),
            "周一至周三" to listOf(1, 2, 3), "周六日" to listOf(6, 0), "周末" to listOf(6, 0), "Mon & Thu" to listOf(1, 4), "Day 1（周二、周五）" to listOf(2, 5),
        ).forEach { (head, days) -> assertEquals(head, days, read(head + body).plan.days.map { it.weekday }) }
    }

    @Test fun 没写周几的_先排现在的训练日_再排别的() {
        fun text(n: Int) = (1..n).joinToString("\n\n") { "Day $it：练$it\n- 哑铃卧推 3×${it + 5}" }
        assertEquals(listOf(2, 3, 4, 5), read(text(4)).plan.days.map { it.weekday })
        assertEquals("多出来的从周一开始补", listOf(1, 2, 3, 4, 5, 6), read(text(6)).plan.days.map { it.weekday })
        assertEquals("第五天排到周一", listOf(10), read(text(6)).plan.dayOn(1)!!.exercises.single().reps)
        val many = read(text(9))
        assertEquals(7, many.plan.days.size)
        assertEquals("一周放不下的要告诉用户", listOf("Day 8：练8", "Day 9：练9"), many.skipped)
        assertEquals("没有计划就从周一排", listOf(1, 2), read(text(2), AppData()).plan.days.map { it.weekday })
        assertEquals("写了周几的先占位", listOf(2 to "乙", 3 to "甲"), weekdays("Day 1：甲\n- 哑铃卧推 3×10\n\n周二：乙\n- 哑铃卧推 3×10"))
        assertEquals("训练A、B 也一样", listOf(2 to "胸", 3 to "背"), weekdays("训练A：胸\n- 哑铃卧推 3×10\n训练B：背\n- 高位下拉 3×10"))
        assertEquals("推日、拉日也一样", listOf(2 to "推日", 3 to "拉日"), weekdays("### 推日\n- 哑铃卧推 3×10\n### 拉日\n- 高位下拉 3×10"))
        assertEquals("安排里写了哪天练哪个就听它的", listOf(4 to "推日", 6 to "拉日"), weekdays("- 周四：推日\n- 周六：拉日\n\n### 推日\n- 哑铃卧推 3×10\n### 拉日\n- 高位下拉 3×10"))
        assertEquals("训练 A、B 写成一个字母", listOf(2 to "胸", 3 to "背", 5 to "胸", 6 to "背"), weekdays("- 周二 / 周五：A\n- 周三 / 周六：B\n\nA（胸）\n- 哑铃卧推 3×10\n\nB（背）\n- 高位下拉 3×10"))
        assertEquals("安排写成一句话，后面只写部位", listOf(2 to "胸", 5 to "腿"), weekdays("安排：周二练胸，周五练腿。\n\n【胸】\n哑铃卧推 3×10\n【腿】\n腿举 3×10"))
        assertEquals("“全身”那天下面的“胸部”不是另一天", listOf(2 to "全身", 4 to "胸"), weekdays("- 周二：全身\n- 周四：胸\n\n### 周二：全身\n胸部：\n- 哑铃卧推 3×10\n背部：\n- 高位下拉 3×10\n\n### 周四：胸\n- 哑铃飞鸟 3×12"))
        assertEquals("小标题和安排里写的一样，也对得上", listOf(4 to "胸+三头", 6 to "背+二头"), weekdays("- 周四：胸 + 三头\n- 周六：背 + 二头\n\n### 胸+三头\n- 哑铃卧推 3×10\n### 背+二头\n- 高位下拉 3×10"))
    }

    @Test fun 同一天写了两份() {
        val a = "周二：胸\n- 哑铃卧推 3×10\n"
        listOf("$a\n周二：背\n- 高位下拉 3×10", "## A 周\n$a\n## B 周\n周二：背\n- 高位下拉 3×10").forEach { assertEquals("周二出现了两次，一天只能有一份安排。只留一份再导入，或者让 AI 改好重新发一遍。", failure(it)) }
        assertEquals("一模一样的只算一份", listOf(2 to "胸"), weekdays("$a\n$a"))
        assertEquals("总览不算", listOf(2 to "胸"), weekdays("- 周二：胸\n- 周三：休息\n\n$a"))
    }

    /** 每周写一遍同样的几天。第 w 周每个动作做 w + 2 组，读出来是几组就知道读的是哪一周。 */
    private fun weekly(n: Int = 4, day: String = "### ", head: (Int) -> String) = (1..n).joinToString("\n") { w -> "${head(w)}\n${day}周二：胸\n- 哑铃卧推 ${w + 2}×10\n${day}周四：背\n- 高位下拉 ${w + 2}×10" }
    private fun sets(text: String) = read(text).plan.days.map { d -> "${WEEKDAY_NAMES[d.weekday]} ${d.title} ${d.exercises.joinToString("、") { "${it.name} ${it.sets} 组" }}" }

    @Test fun 好几周的计划先导第一周() {
        val han = "一二三四"
        val first = listOf("周二 胸 哑铃卧推 3 组", "周四 背 高位下拉 3 组")
        val later = listOf("第 2–4 周的安排没有导入。练完第 1 周，再单独复制第 2 周的内容来导入")
        listOf<(Int) -> String>({ "## 第 $it 周" }, { "## 第${han[it - 1]}周（适应期）" }, { "### 第 $it 周：打基础" }, { "## 📅 第${it}周训练计划" }, { "## Week $it: Foundation" }, { "**第${it}周**" }, { "## ${han[it - 1]}、第${han[it - 1]}周\n这一周重点学动作，每组留 2 次余力。\n" }).forEach { head ->
            val text = "下面是完整的 4 周方案。\n\n# 四周增肌方案\n" + weekly(head = head) + "\n## 常见问题\n- 酸痛还能练吗？轻微的可以。"
            assertEquals(text, first, sets(text))
            assertEquals(text, later, read(text).skipped)
        }
        listOf(weekly(day = "") { "第${it}周：" }, weekly(day = "") { "第 $it 周（适应期）" }, weekly(day = "**") { "**第${it}周**" }.replace(Regex("(?m)^(\\*\\*周.*)$"), "$1**"), "## 每周安排\n- 周二：胸\n- 周四：背\n- 周六：休息\n\n" + weekly { "## 第 $it 周" }).forEach { assertEquals(it, first to later, sets(it) to read(it).skipped) }
        fun each(line: (Int) -> String) = (1..4).joinToString("\n", transform = line)
        mapOf(
            "周次和周几写在一起" to each { "### 第${it}周 周二：胸\n- 哑铃卧推 ${it + 2}×10\n### 第${it}周 周四：背\n- 高位下拉 ${it + 2}×10" },
            "每周一张表" to each { "### 第${it}周\n| 星期 | 部位 | 动作 |\n|---|---|---|\n| 周二 | 胸 | 哑铃卧推 ${it + 2}×10 |\n| 周四 | 背 | 高位下拉 ${it + 2}×10 |\n" },
            "一张大表" to "| 周次 | 星期 | 部位 | 动作 |\n|---|---|---|---|\n" + each { "| 第${it}周 | 周二 | 胸 | 哑铃卧推 ${it + 2}×10 |\n| 第${it}周 | 周四 | 背 | 高位下拉 ${it + 2}×10 |" },
            "周次只写一次" to "| 周次 | 星期 | 部位 | 动作 |\n|---|---|---|---|\n" + each { "| **第${it}周** | 周二 | 胸 | 哑铃卧推 ${it + 2}×10 |\n| | 周四 | 背 | 高位下拉 ${it + 2}×10 |" },
            "一行一周、一列一天" to "| 周次 | 周二（胸） | 周四（背） |\n|---|---|---|\n" + each { "| 第${it}周 | 哑铃卧推 ${it + 2}×10 | 高位下拉 ${it + 2}×10 |" },
            "没写周几" to each { "## 第${it}周\n### Day 1：胸\n- 哑铃卧推 ${it + 2}×10\n### Day 2：背\n- 高位下拉 ${it + 2}×10" }.replace("Day 2", "Day 3"),
            "第几天一直往后数" to each { "## 第${it}周\n### Day ${it * 2 - 1}：胸\n- 哑铃卧推 ${it + 2}×10\n### Day ${it * 2}：背\n- 高位下拉 ${it + 2}×10" },
        ).forEach { (why, text) ->
            assertEquals(why, first.map { it.drop(3) }, sets(text).map { it.drop(3) })
            assertEquals(why, later, read(text).skipped)
            assertEquals("周次不进备注：$why", emptyList<String>(), read(text).notes())
        }
    }

    @Test fun 按几周一段或者几个阶段分的也先导第一段() {
        fun skipped(text: String) = read(text).also { assertEquals(text, listOf(3, 3), it.plan.days.map { d -> d.exercises.single().sets }) }.skipped.single()
        assertEquals("第 3–4 周的安排没有导入。练完第 1–2 周，再单独复制第 3–4 周的内容来导入", skipped(weekly(2) { "## 第 ${it * 2 - 1}–${it * 2} 周：加量" }))
        assertEquals("第 5–12 周的安排没有导入。练完第 1–4 周，再单独复制第 5–8 周的内容来导入", skipped(weekly(3) { "## 第${"一二三"[it - 1]}阶段：增肌（第${it * 4 - 3}-${it * 4}周）" }))
        assertEquals("第二阶段、第三阶段的安排没有导入。练完第一阶段，再单独复制第二阶段的内容来导入", skipped(weekly(3) { "## 第${"一二三"[it - 1]}阶段：增肌" }))
        assertEquals("第 4 周的安排没有导入。练完第 3 周，再单独复制第 4 周的内容来导入", skipped(weekly(2) { "## 第 ${it + 2} 周" }))
        assertEquals("前面那份没写第几周", "第 2 周的安排没有导入。练完这一份，再单独复制第 2 周的内容来导入", skipped(weekly(2) { if (it == 1) "" else "## 第 2 周" }))
        assertEquals("第二周只写了怎么改", "第 2–3 周的安排没有导入。练完第 1 周，再单独复制第 3 周的内容来导入", skipped(weekly(1) { "## 第1周" } + "\n## 第2周\n每个动作加 1 组，其余不变。\n## 第3周\n### 周二：胸\n- 哑铃卧推 4×12"))
        assertEquals("后两周只写了怎么改", "第 2–4 周的安排没有导入。练完第 1 周，再单独复制第 2 周的内容来导入", skipped(weekly(2) { "**第${it}周**" } + "\n**第3周（强度周）**\n每个动作加 2.5kg。\n**第4周（减载周）**\n组数减半。"))
        val inside = "### 周二：胸\n%1\n- 哑铃卧推 3×10\n%3\n- 哑铃卧推 4×8\n- 绳索夹胸 3×12\n### 周四：背\n%1\n- 高位下拉 3×10\n%3\n- 杠铃划船 4×8"
        listOf("#### 第1-2周" to "#### 第3-4周", "**第1-2周**" to "**第3-4周**", "第1-2周：" to "第3-4周：").forEach { (a, b) ->
            assertEquals("每天里再分周", "第 3–4 周的安排没有导入。练完第 1–2 周，再单独复制第 3–4 周的内容来导入", skipped(inside.replace("%1", a).replace("%3", b)))
        }
    }

    @Test fun 提到第几周但不是分段的照常读() {
        val plan = weekly(1) { "" }
        listOf(
            "## 第1-4周\n$plan", "## 四周安排\n- 第1周：学动作\n- 第2周：每个动作 3 组\n- 第3周：加重\n\n$plan", "$plan\n## 进阶安排\n| 阶段 | 组数 | 次数 |\n|---|---|---|\n| 第 1–2 周 | 2 | 12 |\n| 第 3–8 周 | 3 | 8–12 |", "$plan\n第2周：每组多做 2 次\n第3周：加 2.5kg\n第4周：减载",
            plan.replace("### 周四", "  - 第2周：4×10\n### 周四"), "$plan\n\n> 第 1 周小结：记录体重和感受，睡够 7 小时，蛋白质 120 g。",
        ).forEach { text -> assertEquals(text, listOf("周二 胸 哑铃卧推 3 组", "周四 背 高位下拉 3 组") to emptyList<String>(), sets(text) to read(text).skipped) }
        val stages = listOf("周二：胸" to "哑铃卧推", "周四：背" to "高位下拉").joinToString("\n") { (head, move) -> "### $head\n#### 第一阶段：热身（5分钟）\n- 猫牛式 8次\n#### 第二阶段：正式训练\n- $move 3×10\n#### 第三阶段：核心\n- 卷腹 3×15" }
        listOf(stages, stages.replace("####", "").replace("### ", ""), stages.replace(Regex("(?m)^#### (.*)$"), "**$1**")).forEach { text ->
            assertEquals("一天里面分的几个阶段：$text", listOf("周二 胸 哑铃卧推 3 组、卷腹 3 组", "周四 背 高位下拉 3 组、卷腹 3 组") to emptyList<String>(), sets(text) to read(text).skipped)
            assertTrue(text, read(text).plan.days.all { it.warmUp.single().name == "猫牛式" })
        }
        listOf(
            "$plan\n## 第一周注意事项\n- 哑铃卧推先用 8kg 找感觉\n- 高位下拉：3 组就够\n- 哑铃卧推：手肘不要外展", "$plan\n## 第1周重量参考\n| 动作 | 重量 |\n|---|---|\n| 哑铃卧推 | 每只 8kg |\n| 高位下拉 | 30kg |",
            plan.replace("### 周四", "#### 第1周重量参考\n- 哑铃卧推：每只 8kg\n### 周四"),
        ).forEach { text -> assertEquals(text, listOf("周二 胸 哑铃卧推 3 组", "周四 背 高位下拉 3 组") to emptyList<String>(), sets(text) to read(text).skipped) }
        assertEquals("最后又回头说第一周", emptyList<String>(), read("## 第1周\n### 周二：胸\n- 哑铃卧推 3×10\n## 第2周\n### 周三：背\n- 高位下拉 3×10\n## 第1周注意事项\n- 哑铃卧推 3×10 先用轻的").skipped)
        assertEquals("表格里提了一句第一周，后面接着写动作，不能崩", listOf(2), read("### 周二：胸\n- 哑铃卧推 3×10\n\n| 周四 | 周五 |\n|---|---|\n| 第一周 | 第一周 |\n\n- 高位下拉 3×10").plan.days.map { it.weekday })
        assertEquals("两周练的不是同样几天，照旧都读", 4, read(weekly(1) { "## 第1周" } + "\n" + weekly(1) { "## 第2周" }.replace("周二", "周三").replace("周四", "周五")).plan.days.size)
    }

    @Test fun 有安排没动作的日子要告诉用户() {
        val r = read("- 周二：胸 + 三头\n- 周四：背 + 二头\n- 周六：休息\n\n### 周二：胸 + 三头\n- 哑铃卧推 3×10\n\n其余几天按同样的方式安排，需要我继续写吗？")
        assertEquals(listOf(2), r.plan.days.map { it.weekday })
        assertEquals(listOf("周四：背 + 二头"), r.skipped)
    }

    @Test fun 休息日不当训练日() {
        val body = "周二：胸\n- 哑铃卧推 3×10\n"
        listOf("周三：休息", "周三：休息或散步 20 分钟", "周三 休息日", "周三（休息）", "周三：完全休息", "周三：Rest", "周三：休息日\n- 全身拉伸 15 分钟\n- 散步 30 分钟", "周三（元旦）：休息", "1月1日 周三：元旦休息", "周三：放假").forEach {
            val r = read("$body$it")
            assertEquals(it, listOf(2), r.plan.days.map { d -> d.weekday })
            assertEquals("休息日不用提示：$it", emptyList<String>(), r.skipped)
        }
        val easy = read("$body\n周三：主动恢复\n- 快走 30 分钟").plan.dayOn(3)!!
        assertTrue("主动恢复练不练都行", easy.optional)
        assertEquals(30, easy.exercises.single().minutes)
        assertEquals("“休息90秒”是组间休息，不是休息日", listOf(2), read("| 星期 | 动作 | 组数 | 次数 | 间歇 |\n|---|---|---|---|---|\n| 周二 | 哑铃卧推 | 3 | 10 | 休息90秒 |").plan.days.map { it.weekday })
    }

    // ---------- 一行动作 ----------

    private fun one(line: String) = read("周二\n$line").also { assertEquals(line, emptyList<String>(), it.skipped) }.plan.days.single().exercises.single().brief()

    @Test fun 组数次数的各种写法() {
        listOf(
            "哑铃卧推 3×10", "哑铃卧推 3x10", "哑铃卧推 3X10", "哑铃卧推 3*10", "哑铃卧推 3 ✕ 10", "哑铃卧推３×１０", "哑铃卧推：3组10次", "哑铃卧推 3组×10次", "哑铃卧推 3组*10次", "哑铃卧推 3组，每组10次",
            "哑铃卧推 每组10次，共3组", "哑铃卧推 10次×3组", "哑铃卧推 10次 × 3", "哑铃卧推 10×3组", "哑铃卧推 三组，每组十次", "哑铃卧推 3 sets of 10 reps", "哑铃卧推 3组10个", "哑铃卧推 3组×10下", "3组×10次 哑铃卧推",
            "哑铃卧推（3组×10次）", "哑铃卧推【3×10】", "**哑铃卧推**：**3**组 × **10**次", "- [ ] 哑铃卧推 3×10", "① 哑铃卧推 3×10", "1️⃣ 哑铃卧推 3×10", "（1）哑铃卧推 3×10", "1)哑铃卧推 3×10", "A1. 哑铃卧推 3×10",
            "动作一：哑铃卧推 3×10", "哑铃卧推\t3\t10", "| 哑铃卧推 | 3 | 10 |", "哑铃卧推 | 3×10", "哑铃卧推 3 组 / 10 次", "哑铃卧推 10×3", "`哑铃卧推` 3×10", "•哑铃卧推 3×10", "哑铃卧推 3组 10", "平板哑铃卧推 3\\*10",
        ).forEach { assertEquals(it, "db-bench-press 3×10 每只10 歇120", one(it)) }
        mapOf(
            "哑铃卧推 3-4组×8-12次" to "3-4×8-12", "哑铃卧推 3～4组×8～12次" to "3-4×8-12", "哑铃卧推 3组×8至12次" to "3×8-12", "哑铃卧推 4*8-10" to "4×8-10", "哑铃卧推 3×8‑12" to "3×8-12",
            "哑铃卧推 4组：12/10/8/6次" to "4×6-12", "哑铃卧推 12-10-8" to "3×8-12", "哑铃卧推 5×5" to "5×5", "哑铃卧推 3×8-12RM" to "3×8-12", "哑铃卧推 两组 每组十五次" to "2×15", "哑铃卧推 3 × 12, 10, 8" to "3×8-12",
            "哑铃卧推：5组（热身2组+正式3组），每组8次" to "5×8", "哑铃卧推 3x12 - 10kg" to "3×12", "哑铃卧推 (10kg x 12) x 3" to "3×12", "哑铃卧推 3 8-12 10kg/只 120秒" to "3×8-12",
        ).forEach { (line, want) -> assertEquals(line, "db-bench-press $want 每只10 歇120", one(line)) }
    }

    @Test fun 左右分开和按秒坚持() {
        listOf("每侧3组×10次", "3组×10次/侧", "3组×10次（每侧）", "3×10/边", "每边10次，3组", "3组，左右各10次", "3组×20次（左右各10次）", "3×10 each side", "3组 每条腿10次")
            .forEach { assertEquals(it, "单腿圆木硬拉 3×10/侧 总重 歇?", one("单腿圆木硬拉 $it")) }
        mapOf(
            "平板支撑 3组 × 30-45秒" to "plank 3×30-45秒 自重 歇60", "平板支撑 3×1分钟" to "plank 3×60秒 自重 歇60", "平板支撑 1分钟" to "plank 3×60秒 自重 歇60", "平板支撑 3×45" to "plank 3×45秒 自重 歇60",
            "侧平板支撑 每侧2组×20秒，休息30秒" to "side-plank 2×20秒/侧 自重 歇30", "靠墙静蹲 3组×1分30秒" to "wall-sit 3×90秒 自重 歇60", "俯卧撑 3组×30s" to "push-up 3×30秒 自重 歇90", "平板支撑 3组×10次" to "plank 3×10 自重 歇60",
            "高抬腿 30秒×3组" to "high-knees 3×30秒 自重 歇40",
        ).forEach { (line, want) -> assertEquals(line, want, one(line)) }
    }

    /** DeepSeek 一栏一栏写，按时间做的动作会写成“组数×时间”。 */
    @Test fun 组数乘时间() {
        fun one(name: String, field: String) = read("### 周五：肩 + 核心\n1. **哑铃推举**\n   - 组数×次数：3×8-12\n2. **$name**\n   - $field\n   - 组间休息：45秒").plan.days.single().exercises.last()
        fun check(want: String, name: String, vararg fields: String) = fields.forEach { f -> one(name, f).let { assertEquals(f, want, it.brief()); assertNull("读懂了就不留在备注里：$f", it.note) } }
        check("plank 4×60秒 自重 歇45", "平板支撑", "组数×时间：4×60秒", "组数×时长：4×60秒", "组数×秒数：4×60", "组数 × 时间：4 组 × 60 秒", "组数/时间：4组/60秒", "组数和时间：4组，每组60秒", "组数×时间（秒）：4×60", "组数×持续时间：4×60s", "组数×每组时间：4×1分钟",
            "组×时间：4×60秒", "组数×次数/时间：4×60秒", "组数×时间/次数：4×60秒", "组数、时间：4组、60秒", "时间×组数：60秒×4", "时长×组数：60秒×4组", "Sets × Time：4×60s", "Sets x Duration: 4 x 60 sec")
        check("plank 3×60秒 自重 歇45", "平板支撑", "每组时间：60秒", "每组时长：60秒", "坚持时间：60秒", "保持时间：60秒", "单次时长：60秒", "次数/时间：60秒", "次数或时间：60秒", "时间：60秒")
        // 平时按次数做的动作，写了时间也按秒，不能当成休息
        check("push-up 4×40秒 自重 歇45", "俯卧撑", "组数×时间：4×40秒", "组数×时间（秒）：4×40", "组数/时间：4组/40秒", "组数×时长：4×40")
        check("push-up 4×12 自重 歇45", "俯卧撑", "组数×次数：4×12", "组数×次数/时间：4×12", "次数×组数：12×4", "次数×组数：12次×4组")
        val table = read("## 周五\n| 动作 | 组数×时间（秒） | 休息 |\n|---|---|---|\n| 平板支撑 | 4×60 | 45秒 |\n| 俯卧撑 | 3×40 | 60秒 |\n| 侧平板支撑 | 3×30秒/侧 | 45秒 |")
        assertEquals(listOf("plank 4×60秒 自重 歇45", "push-up 3×40秒 自重 歇60", "side-plank 3×30秒/侧 自重 歇45"), table.plan.days.single().exercises.map { it.brief() })
        listOf("60秒×4", "60×4", "4×60秒").forEach { assertEquals("表头是时间×组数：$it", 4 to listOf(60), read("## 周五\n| 动作 | 时间×组数 |\n|---|---|\n| 平板支撑 | $it |").plan.exercise("plank").let { e -> e.sets to e.reps }) }
        listOf("推荐组数×次数" to "4×12", "每个动作组数×次数" to "4×12", "建议次数×组数" to "12×4", "组数×次数×休息" to "4×12").forEach { (head, cell) -> assertEquals("表头前面多几个字：$head", 4 to listOf(12), read("## 周五\n| 动作 | $head |\n|---|---|\n| 哑铃推举 | $cell |").plan.exercise("db-shoulder-press").let { e -> e.sets to e.reps }) }
        listOf("推荐组数×次数：4×12", "推荐组数：4\n   - 目标次数：12").forEach { check("push-up 4×12 自重 歇45", "俯卧撑", it) }
        assertEquals("写在一行里也一样", listOf("plank 4×60秒 自重 歇45", "db-shoulder-press 3×10 每只8 歇90"), read("周五\n平板支撑：组数×时间：4×60秒，休息45秒\n哑铃推举：组数×次数 3×10，休息90秒").plan.days.single().exercises.map { it.brief() })
    }

    @Test fun 重量的各种写法() {
        listOf("每只10kg", "10kg/只", "10kg（每只）", "单只10公斤", "每只哑铃10千克", "10kg×2", "10KG*2", "2×10kg", "两只10kg哑铃", "10kg哑铃一对", "每手10kg", "10 kg each", "哑铃每只 10 kg", "每边哑铃10kg", "建议重量：每只10kg", "每只 10 kg（22 lb）")
            .forEach { assertEquals(it, "哑铃硬拉 3×10 每只10 歇?", one("哑铃硬拉 3×10，$it")) }
        mapOf(
            "高位下拉 3×10×35kg" to "总重35", "高位下拉 35kg×10×3" to "总重35", "高位下拉 3×10，35-40公斤" to "总重35-40", "高位下拉 3×10，35kg～40kg" to "总重35-40", "高位下拉 3×10 @35kg" to "总重35", "高位下拉 3×10，下次加5kg" to "总重35",
        ).forEach { (line, want) -> assertEquals(line, "lat-pulldown 3×10 $want 歇90", one(line)) }
        assertEquals("没填进去的写在备注里", "每边 10 kg", read("周二\n杠铃卧推 3×10，每边10kg").plan.exercise("barbell-bench-press").note)
        assertEquals("杠铃两边各加多少，不是总重", "barbell-bench-press 3×10 总重30 歇150", one("杠铃卧推 3×10，每边10kg"))
        assertEquals("磅不当成公斤", "barbell-bench-press 3×10 总重30 歇150", one("杠铃卧推 3×10，95磅"))
        assertEquals("斤也不猜", "barbell-bench-press 3×10 总重30 歇150", one("杠铃卧推 3×10，80斤"))
        assertEquals("没说每只，也没说哑铃，就当总重量", "romanian-deadlift 3×10 总重30 歇120", one("罗马尼亚硬拉 3×10 30kg"))
        assertEquals("air-squat 3×15 自重 歇75", one("深蹲（自重）3×15"))
        assertEquals("自重 弓步蹲", "lunge 2×10/侧 自重 歇90", one("弓步蹲 2×10 徒手"))
        assertEquals("说了每只，就是哑铃的", "db-bench-press 3×10 每只10 歇120", one("卧推 3×10 每只10kg"))
        assertEquals("barbell-bench-press 3×10 总重40 歇150", one("卧推 | 3×10 | 杠铃 40kg"))
    }

    /** 练的时候常常每组重量不同，AI 照着写很自然。重量、次数取最小到最大，每组多少留在备注里。 */
    @Test fun 每组重量不一样() {
        fun one(line: String) = read("周二\n$line").also { assertEquals(line, emptyList<String>(), it.skipped) }.plan.days.single().exercises.single()
        fun check(want: String, note: String?, vararg lines: String) = lines.forEach { l -> one(l).let { assertEquals(l, want, it.brief()); assertEquals(l, note, it.note) } }
        val fly = "db-fly 3×8-12 每只10-14 歇90"
        check(fly, "10kg×12、12kg×10、14kg×8", "哑铃飞鸟：10kg×12、12kg×10、14kg×8，休息 90 秒", "哑铃飞鸟 3组：10kg×12、12kg×10、14kg×8，休息 90 秒", "哑铃飞鸟 3组×8-12次（10kg×12、12kg×10、14kg×8），休息 90 秒", "- 哑铃飞鸟\n  - 10kg×12、12kg×10、14kg×8\n  - 休息：90秒")
        check(fly, "10kg×12，12kg×10，14kg×8", "哑铃飞鸟：10kg×12，12kg×10，14kg×8；休息 90 秒", "哑铃飞鸟\n10kg×12，12kg×10，14kg×8\n休息 90 秒")
        check(fly, "10kg×12次、12kg×10次、14kg×8次", "哑铃飞鸟：10kg×12次、12kg×10次、14kg×8次，休息 90 秒", "哑铃飞鸟：10kg*12次、12kg*10次、14kg*8次，休息 90 秒".replace("*", "×"))
        check(fly, "10kg×12→12kg×10→14kg×8", "哑铃飞鸟：10kg×12→12kg×10→14kg×8，休息 90 秒", "哑铃飞鸟：10kg×12➡️12kg×10➡️14kg×8，休息 90 秒")
        check(fly, "12次×10kg、10次×12kg、8次×14kg", "哑铃飞鸟：12次×10kg、10次×12kg、8次×14kg，休息 90 秒")
        check(fly, "第1组 10kg×12，第2组 12kg×10，第3组 14kg×8", "哑铃飞鸟：第1组 10kg×12，第2组 12kg×10，第3组 14kg×8，休息 90 秒")
        listOf(
            "10 kg × 12 / 12 kg × 10 / 14 kg × 8", "10kg×12+12kg×10+14kg×8", "10kgx12 12kgx10 14kgx8", "10kg*12、12kg*10、14kg*8", "10公斤×12、12公斤×10、14公斤×8", "12×10kg、10×12kg、8×14kg", "12次（10kg）、10次（12kg）、8次（14kg）", "10kg 12次、12kg 10次、14kg 8次",
            "10kg/12次、12kg/10次、14kg/8次", "每只 10 kg × 12，每只 12 kg × 10，每只 14 kg × 8", "10kg/只×12、12kg/只×10、14kg/只×8", "第1组：10kg，12次；第2组：12kg，10次；第3组：14kg，8次", "第一组12次 10kg，第二组10次 12kg，第三组8次 14kg",
        ).forEach { assertEquals(it, fly, one("哑铃飞鸟：$it，休息90秒").brief()) }
        check(fly, "第1组：10kg × 12；第2组：12kg × 10；第3组：14kg × 8", "哑铃飞鸟\n- 第1组：10kg × 12\n- 第2组：12kg × 10\n- 第3组：14kg × 8\n- 休息90秒")
        check(fly, "10kg × 12；12kg × 10；14kg × 8", "1. 哑铃飞鸟\n   - 10kg × 12\n   - 12kg × 10\n   - 14kg × 8\n   - 休息90秒", "1. 哑铃飞鸟 3组\n   - 10kg × 12\n   - 12kg × 10\n   - 14kg × 8\n   - 休息90秒")
        check("db-fly 3×12 每只10 歇90", null, "1. 哑铃飞鸟 3组\n   - 10kg × 12\n   - 休息90秒")
        assertEquals("一组占一栏", fly, one("| 动作 | 第1组 | 第2组 | 第3组 | 休息 |\n|---|---|---|---|---|\n| 哑铃飞鸟 | 10kg×12 | 12kg×10 | 14kg×8 | 90秒 |").brief())
        assertEquals("app 发给 AI 的记录就是这么写的", "barbell-squat 4×9-12 总重25-35 歇150", one("杠铃深蹲：25 kg × 12，30 kg × 10，35 kg × 9，35 kg × 9").brief())
        assertEquals("同一个重量做两组", "db-fly 4×8-12 每只10-12 歇75", one("哑铃飞鸟：10kg×12×2组，12kg×8×2组").brief())
        assertEquals("第几到第几组", "db-fly 4×8-12 每只10-12 歇75", one("哑铃飞鸟：第1-2组 10kg×12，第3-4组 12kg×8").brief())
        check("barbell-squat 3×8 总重45 歇180", "第1组 20kg×12（热身），第2-4组 45kg×8", "杠铃深蹲：第1组 20kg×12（热身），第2-4组 45kg×8，组间休息2-3分钟")
        check("barbell-squat 3×9 总重45 歇150", "第1组热身 20kg×12，第2-4组 45kg×9", "杠铃深蹲：第1组热身 20kg×12，第2-4组 45kg×9")
        assertEquals("磅不当成公斤，次数照样认", "db-fly 3×8-12 每只6 歇75", one("哑铃飞鸟：20lb×12、25lb×10、30lb×8").brief())

        val bench = "barbell-bench-press 4×8 总重40-50 歇150"
        check(bench, "40kg→45kg→50kg→50kg", "杠铃卧推：4组×8次（40kg→45kg→50kg→50kg）", "杠铃卧推：4组*8次（40kg→45kg→50kg→50kg）", "杠铃卧推 40kg→45kg→50kg→50kg 4组×8次", "杠铃卧推：每组8次，40kg→45kg→50kg→50kg", "杠铃卧推\n- 组数：4组\n- 次数：8次\n- 重量：40kg→45kg→50kg→50kg", "| 动作 | 组数 | 次数 | 重量 |\n|---|---|---|---|\n| 杠铃卧推 | 4 | 8 | 40kg→45kg→50kg→50kg |")
        check(bench, "40/45/50/50kg", "杠铃卧推：4组×8次（40/45/50/50kg）", "杠铃卧推：4×8 @ 40/45/50/50kg", "| 动作 | 组数 | 次数 | 重量 |\n|---|---|---|---|\n| 杠铃卧推 | 4 | 8 | 40/45/50/50 |")
        check(bench, "第1组40kg，第2组45kg，第3组50kg，第4组50kg", "杠铃卧推：4组×8次（第1组40kg，第2组45kg，第3组50kg，第4组50kg）", "杠铃卧推：每组8次，第1组40kg，第2组45kg，第3组50kg，第4组50kg")
        listOf("40kg->45kg->50kg", "40 kg → 45 kg → 50 kg", "40kg/45kg/50kg", "40kg、45kg、50kg", "40、45、50kg", "40-45-50kg", "40kg-45kg-50kg", "前两组40kg，后两组50kg", "重量递增：40kg→45kg→50kg").forEach { assertEquals(it, bench, one("杠铃卧推：4组×8次，$it").brief()) }
        assertEquals("每只的也一样", "db-bench-press 3×8 每只10-14 歇120", one("哑铃卧推：3组×8次（10kg/只→12kg/只→14kg/只）").brief())
        assertEquals("一行几个动作，各写各的重量", listOf("db-bench-press 3×12 每只10 歇120", "cable-crossover 3×12 每只5 歇75", "cable-pushdown 3×10-12 总重10 歇60"), read("周二：哑铃卧推 10kg×12、绳索夹胸 5kg×12、绳索下压 10kg×10-12").plan.days.single().exercises.map { it.brief() })
    }

    @Test fun 只写了一个重量的不当成每组不一样() {
        fun check(line: String, want: String, note: String?) = read("周二\n$line").plan.days.single().exercises.single().let { assertEquals(line, want, it.brief()); assertEquals(line, note, it.note) }
        check("哑铃卧推 3×10，10kg×2", "db-bench-press 3×10 每只10 歇120", null)
        check("高位下拉 35kg×10×3", "lat-pulldown 3×10 总重35 歇90", null)
        check("高位下拉 3×10，35kg～40kg", "lat-pulldown 3×10 总重35-40 歇90", null)
        check("高位下拉 3×10，35kg，下次 37.5kg×10", "lat-pulldown 3×10 总重35 歇90", "下次 37.5kg×10")
        check("高位下拉 3×10，35kg +2.5kg/周", "lat-pulldown 3×10 总重35 歇90", "2.5kg/周")
        check("高位下拉 3×10×35kg，休息60秒，第2周 40kg×10", "lat-pulldown 3×10 总重35 歇60", "第2周 40kg×10")
        check("高位下拉：热身 20kg×15，正式 35kg×10×4组", "lat-pulldown 4×10 总重35 歇90", "热身 20kg×15")
        check("| 动作 | 第1周 | 第2周 |\n|---|---|---|\n| 高位下拉 | 35kg×10 | 40kg×8 |", "lat-pulldown 3×10 总重35 歇90", "第2周 40kg×8")
        check("| 动作 | 组数 | 次数 | 新手重量 | 进阶重量 |\n|---|---|---|---|---|\n| 高位下拉 | 3 | 10 | 35kg | 50kg |", "lat-pulldown 3×10 总重35 歇90", "50kg")
    }

    @Test fun 休息时间的各种写法() {
        listOf("休息90秒", "组间休息 90s", "组间休息：60-90秒", "间歇1.5分钟", "休息1分30秒", "休息一分半", "90秒休息", "组间90秒", "rest 90 sec", "休息 1-1.5 分钟", "休息 1:30", "歇90秒")
            .forEach { assertEquals(it, "barbell-bench-press 3×10 总重30 歇90", one("杠铃卧推 3×10，$it")) }
        assertEquals("db-bench-press 3×10 每只10 歇45", one("哑铃卧推 3×10，休息45秒，动作间休息2分钟"))
        assertEquals("一天只写一次休息，管全天", listOf(80, 80), read("周二\n组间休息 80 秒\n- 哑铃卧推 3×10\n- 高位下拉 3×10").plan.days.single().exercises.map { it.restSeconds })
        assertEquals(listOf(80, 80), read("周二\n- 哑铃卧推 3×10\n- 高位下拉 3×10\n组间休息：80 秒").plan.days.single().exercises.map { it.restSeconds })
    }

    @Test fun 每个动作做几组写在前面() =
        assertEquals(listOf("3×12", "4×12"), read("周二\n正式训练（每个动作3组，每组12次，组间休息60秒）\n- 哑铃卧推\n- 高位下拉 4组").plan.days.single().exercises.map { "${it.sets}×${it.lower}" })

    @Test fun 所有动作做几组写在最后() =
        assertEquals(listOf("4×12", "4×12"), read("周二\n哑铃卧推\n周四\n高位下拉\n以上每个动作做 4 组，每组 12 次，组间休息 75 秒。").plan.days.map { d -> d.exercises.single().let { "${it.sets}×${it.lower}" } })

    @Test fun 名字里的英文和器械() {
        mapOf(
            "TRX划船" to "TRX划船", "Smith 深蹲" to "史密斯深蹲", "反向飞鸟 (Reverse Pec Deck)" to "反向飞鸟", "Cable Woodchop 绳索伐木" to "绳索伐木", "史密斯卧推（主项）" to "史密斯卧推", "核心训练" to "核心训练",
            "提踵 (Seated Calf Raise)" to "坐姿提踵", "哑铃卧推（下斜）" to "哑铃卧推（下斜）", "高位下拉（反握）" to "反握高位下拉",
        ).forEach { (written, name) -> assertEquals(written, name, read("周二\n$written 3×12\n平板支撑 3×30秒").plan.days.single().exercises.first().name) }
        mapOf("哑铃卧推（控制离心）" to "db-bench-press", "引体向上（可用弹力带辅助）" to "pull-up", "上斜哑铃卧推（30°）" to "incline-db-press", "深蹲（空杆开始）" to "barbell-squat", "DB Bench Press" to "db-bench-press", "Seated DB Shoulder Press / 坐姿哑铃推举" to "db-shoulder-press")
            .forEach { (written, id) -> assertEquals(written, id, one("$written 3×12").substringBefore(' ')) }
    }

    @Test fun 日期时间和强度不当成组数() {
        listOf("RPE 8", "RIR 2", "节奏 3-1-1", "tempo 3010", "75% 1RM", "第1-4周", "18:30–19:40", "12月29日", "留2次余力", "离心3秒", "顶峰停2秒", "每周2次", "心率120-140", "最后一组力竭", "2026-12-29", "每周加重2.5kg", "45度角")
            .forEach { noise ->
                assertEquals(noise, "db-bench-press 3×10 每只10 歇120", one("哑铃卧推 3×10，$noise"))
                assertEquals("放在前面也不影响", "db-bench-press 3×10 每只10 歇120", one("哑铃卧推（$noise）3×10"))
            }
    }

    @Test fun 有氧() {
        mapOf(
            "快走 20 分钟" to "cardio-tue 20 分钟", "有氧：户外慢跑15min" to "cardio-jog 15 分钟", "户外快走10-15分钟" to "cardio-tue 15 分钟", "20分钟快走" to "cardio-tue 20 分钟", "骑车 30分钟，心率120-140" to "cardio-bike 30 分钟",
            "**有氧（20分钟）**：快走或慢跑" to "cardio-tue 20 分钟", "跑步机坡度走 30 min（坡度 8–10，速度 5）" to "treadmill-incline 30 分钟", "跑步机慢跑 20 分钟" to "cardio-tue 20 分钟", "跑步机 20 分钟" to "cardio-tue 20 分钟", "练完后快走 10 分钟" to "cardio-tue 10 分钟", "HIIT 15 分钟" to "cardio-tue 15 分钟", "半小时慢跑" to "cardio-tue 30 分钟",
        ).forEach { (line, want) -> assertEquals(line, want, one(line)) }
        // 沙袋、踏板只在热身目录里，练完了再做、写了多少分钟，就是走时间的，不是“3 组，每组 600 秒”
        fun after(vararg lines: String) = read("周二\n哑铃卧推 3×10\n" + lines.joinToString("\n")).plan.days.single().exercises.drop(1).map { "${it.name} ${if (it.isCardio) "${it.minutes}分钟" else "${it.sets}×${it.reps}"}" }
        mapOf("拳击沙袋 10 分钟" to "拳击沙袋 10分钟", "打沙袋 10 分钟" to "轻打沙袋 10分钟", "有氧：踏板上下 15 分钟" to "上下踏板 15分钟", "有氧\n- 打沙袋 3 分钟" to "轻打沙袋 3分钟", "打沙袋 3 组，每组 2 分钟" to "轻打沙袋 3×[120]")
            .forEach { (lines, want) -> assertEquals(lines, listOf(want), after(lines)) }
        for ((name, want) in listOf("打沙袋" to "轻打沙袋", "快走" to "快走")) assertEquals("表格里组数写 1，还是有氧", listOf("$want 10分钟"), after("| 动作 | 组数 | 次数/时间 |\n|---|---|---|\n| $name | 1 | 10 分钟 |"))
        assertEquals("写在“有氧”下面、没写多久，说没读懂", listOf("打沙袋"), read("周二\n- 哑铃卧推 3×10\n有氧\n- 打沙袋").skipped)
        assertEquals("一天两样，也要导得进来", listOf("轻打沙袋 10分钟", "上下踏板 10分钟"), after("打沙袋 10 分钟", "上下踏板 10 分钟"))
        assertEquals("一两分钟的照旧", listOf("猫牛式 3×[60]", "胸椎旋转 3×[60]"), after("猫牛式 1 分钟", "胸椎旋转 1 分钟"))
        val had = AppData(plan = read("周二\n哑铃卧推 3×10\n打沙袋 10 分钟\n上下踏板 10 分钟").plan)
        assertEquals("换着顺序再导一次，新编的 id 不能和沿用的撞上", 4, read("周二\n哑铃卧推 3×10\n上下踏板 10 分钟\n快走 10 分钟\n打沙袋 10 分钟", had).plan.days.single().exercises.map { it.id }.toSet().size)
        // 排在最前面、没写“热身”两个字的，长短都是热身，后面几步也跟着是
        assertEquals(listOf("上下踏板 6 分钟", "猫牛式 8 次", "手臂绕环 10 次"), read("周二\n- 上下踏板 6 分钟、猫牛式 8 次、手臂绕环 10 次\n- 哑铃卧推 3×10").plan.days.single().warmUp.map { "${it.name} ${it.amount}" })
        assertEquals(listOf("猫牛式", "轻打沙袋", "手臂绕环"), read("周二\n猫牛式 8 次\n打沙袋 10 分钟\n手臂绕环 10 次\n哑铃卧推 3×10").plan.days.single().warmUp.map { it.name })
        assertEquals("这天只有它，和以前一样是有氧", "拳击沙袋 20", read("周一\n拳击沙袋 20 分钟\n周二\n哑铃卧推 3×10").plan.dayOn(1)!!.exercises.single().let { "${it.name} ${it.minutes}" })
        assertEquals("读不成一天的要说出来，不能悄悄没了", listOf("周一"), read("周一\n打沙袋 20 分钟\n周二\n哑铃卧推 3×10").skipped)
        mapOf("跳绳 5组×1分钟" to 5, "跳绳 10分钟" to 10, "跳绳 6组×30秒" to 3, "跳绳 3组×200次" to 6, "动感单车 20分钟" to 20, "划船机 2组×5分钟" to 10).forEach { (line, minutes) ->
            assertEquals("分组做的合成总时长：$line", minutes, read("周二\n$line").plan.days.single().exercises.single().minutes)
        }
        assertEquals("怎么分组的写进备注", listOf("跳绳：5 组，每组 1 分钟"), read("周二\n跳绳 5组×1分钟").notes())
        val two = read("周二\n快走 5 分钟\n哑铃卧推 3×10\n慢跑 10 分钟").plan.days.single().exercises
        assertEquals("一天两段有氧，id 不能一样", 3, two.map { it.id }.toSet().size)
        assertEquals("公里数换不成分钟，要告诉用户", listOf("慢跑 5 公里"), read("周二\n哑铃卧推 3×10\n慢跑 5 公里").skipped)
    }

    @Test fun 一行写了几个动作() {
        fun ids(line: String) = read("周二\n$line").plan.days.single().exercises.map { "${it.id} ${it.sets}×${it.lower}" }
        assertEquals(listOf("db-curl 3×12", "cable-pushdown 3×12"), ids("超级组：哑铃弯举 3×12 + 绳索下压 3×12"))
        assertEquals(listOf("push-up 3×15", "glute-bridge 3×15"), ids("俯卧撑、臀桥各3组×15次"))
        assertEquals("都写在最后，也是一起算", listOf("db-bench-press 4×12", "db-fly 4×12", "cable-pushdown 4×12"), ids("哑铃卧推，哑铃飞鸟，绳索下压 各4组12次"))
        assertEquals("二选一就取第一个", listOf("lat-pulldown 3×10"), ids("高位下拉或引体向上 3×10"))
        assertEquals("哑铃/杠铃卧推，也取第一个", listOf("db-bench-press 3×10"), ids("哑铃/杠铃卧推 3×10"))
        assertEquals("说明写在前面，组数在最后", listOf("db-bench-press 3×10"), ids("哑铃卧推：平躺在凳子上，双手各握一只哑铃，慢慢推起。3组×10次。"))
    }

    @Test fun 小点里的话跟着上面的动作() {
        fun notes(text: String) = read("周二\n$text").notes()
        assertEquals(listOf("哑铃卧推：肩胛收紧；手肘不要外展"), notes("1. 哑铃卧推 3×10\n   - 要点：肩胛收紧\n   - 手肘不要外展"))
        assertEquals("替代动作只写进备注，不多加一个动作", listOf("哑铃卧推：替代：俯卧撑 3×15"), notes("1. 哑铃卧推 3×10\n   - 替代：俯卧撑 3×15"))
        assertEquals("二选一的另一个写进备注", listOf("高位下拉：高位下拉或引体向上；挺胸"), notes("高位下拉或引体向上 3×10，挺胸"))
        assertEquals("中英文用斜杠隔开的不是二选一", emptyList<String>(), notes("Lateral Raise / 侧平举 3×10"))
        assertEquals("收尾的客气话不是说明", emptyList<String>(), notes("1. 哑铃卧推 3×10\n本日总组数：6 组\n以上就是周二的安排，加油！"))
        assertEquals("好几栏的，按第一栏练，别的栏写进备注", listOf("哑铃卧推：第2周 3×12 @8kg"), notes("| 动作 | 第1周 | 第2周 |\n|---|---|---|\n| 哑铃卧推 | 3×10 @8kg | 3×12 @8kg |"))
        assertEquals("没读成数字的话原样留着", listOf("平板支撑：可选", "哑铃卧推：12kg 3×8"), notes("平板支撑 3×30秒（可选）\n哑铃卧推：10kg 3×12；12kg 3×8"))
        assertEquals("目录外的动作写成要领", listOf("圆木推举：〔站稳〕〔往斜上方推〕"), notes("1. 圆木推举 3×10\n   - 要点：站稳\n   - 要点：往斜上方推"))
        assertEquals("栏目里数字以外的话也留着", listOf("引体向上：力竭", "哑铃卧推：最后一组做到力竭；控制离心"), notes("1. 引体向上\n   - 组数×次数：3×力竭\n   - 休息：约 90 秒左右\n2. 哑铃卧推\n   - 组数：共 3 组\n   - 次数：8-12 次，最后一组做到力竭\n   - 重量：每只 10kg，控制离心"))
        val warm = read("周二\n1. 哑铃卧推\n   - 热身组：2组×15次（5kg）\n   - 正式组：4组×8次（12kg）").plan.days.single().exercises.single()
        assertEquals("热身组不算进正式组", "db-bench-press 4×8 每只12 歇120", warm.brief())
    }

    @Test fun 动作后面不相干的话不进备注() {
        fun notes(tail: String) = read("## 周五：肩 + 核心\n1. 哑铃推举 3×8-12，每只 8kg\n2. 平板支撑 3×30秒\n$tail").also { assertEquals(tail, 2, it.plan.days.single().exercises.size); assertEquals(tail, emptyList<String>(), it.skipped) }.notes()
        listOf(
            "\n**进阶：** 能连续两次做满就加 2.5 kg。\n**营养：** 每天 120–150 g 蛋白质，2500 大卡。", "\n蛋白质：每天 120-150g\n碳水：每天 250g\n热量：2500 大卡", "\n**Progression:** Add 2.5 kg when you hit the top of the range.\n**Nutrition:** 120–150 g protein/day, 2,500 kcal.",
            "营养：每天 120–150 g 蛋白质，2500 大卡。", "饮食：训练后 30 分钟内补充 30g 蛋白质", "训练后营养：乳清蛋白 30g 加一根香蕉", "蛋白质：每天 1.6g/kg", "碳水化合物：每天 250g", "热量摄入：2500 大卡", "补剂：肌酸每天 5g", "睡眠：每晚 7-8 小时", "喝水：每天 2 升", "Protein: 120 g per day",
            "\n**进阶：** 能做满就加重。\n**心态：** 慢慢来，别着急。\n**建议：** 每周练 4 次。", "\n今天的重点是肩部。\n练完记得放松。\n早点睡觉。",
        ).forEach { assertEquals(it, emptyList<String>(), notes(it)) }
        assertEquals("说的是这个动作的还留着", listOf("平板支撑：收紧腹部；不要塌腰"), notes("   - 收紧腹部\n   - 不要塌腰"))
        assertEquals("空一行，但缩进在下面的也留着", listOf("平板支撑：收紧腹部；不要塌腰"), notes("\n   - 收紧腹部\n   - 不要塌腰\n\n**心态：** 慢慢来。\n**营养：** 吃够。"))
        assertEquals("紧跟着写的也留着", listOf("平板支撑：收紧腹部；不要塌腰"), notes("收紧腹部\n不要塌腰"))
        assertEquals("夹在两个动作中间的，说的是上面那个；最后一个动作后面隔了空行的，不一定", listOf("哑铃卧推：肩胛收紧，手肘不要外展；下放慢一点", "绳索夹胸：顶峰停1秒"),
            read("### 周二：胸\n\n1. 哑铃卧推 4×8-12\n\n肩胛收紧，手肘不要外展。\n下放慢一点。\n\n2. 绳索夹胸 3×12\n\n要点：顶峰停一秒\n\n接下来练三头：\n\n3. 绳索下压 3×12\n\n今天就到这里，早点睡觉。").notes())
    }

    @Test fun 名字和组数之间空了一行() {
        fun moves(text: String) = read("### 周二：胸\n\n$text").plan.days.single().exercises.map { it.brief() }
        val want = listOf("db-bench-press 4×8-12 每只12 歇100", "cable-crossover 3×12-15 每只5 歇70")
        val a = listOf("组数：4", "次数：8–12", "重量：每只12kg", "休息：100秒"); val b = listOf("组数：3", "次数：12–15", "休息：70秒")
        listOf("**1. 哑铃卧推**" to "**2. 绳索夹胸**", "1. 哑铃卧推" to "2. 绳索夹胸", "哑铃卧推" to "绳索夹胸").forEach { (x, y) ->
            listOf<(List<String>) -> String>({ f -> f.joinToString("\n") { "- $it" } }, { f -> f.joinToString("\n") }, { f -> f.joinToString("，") { it.replace("组数：", "").replace("次数：", "组 × ").replace("重量：", "次，") }.replace("，组", "组") }).forEach { list ->
                val text = "$x\n\n${list(a)}\n\n$y\n\n${list(b)}"
                assertEquals(text, want, moves(text))
            }
        }
        assertEquals("名字列完了再写的，是每个动作都这么做", listOf("4×12", "4×12", "4×12"), read("周二 胸\n哑铃卧推\n绳索夹胸\n哑铃飞鸟\n\n组数：4\n次数：12").plan.days.single().exercises.map { "${it.sets}×${it.lower}" })
    }

    @Test fun 总重和单位读走以后不剩半截() {
        fun check(line: String, want: String, note: String? = null) = read("周五\n$line").plan.days.single().exercises.single().let { assertEquals(line, want, it.brief()); assertEquals(line, note, it.note) }
        listOf("3组，每组12次，总重20公斤", "3组，每组12次，总重量：20公斤", "3组，每组12次，总重约20公斤", "3组，每组12次（总重 20 kg）", "3组，每组12次，合计20公斤", "3组，每组12次，总共20公斤", "3×12，两侧总重 20kg", "总重20公斤 3组12次", "总重20kg，3×12")
            .forEach { check("绳索夹胸 $it", "cable-crossover 3×12 总重20 歇75") }
        listOf("目标重量 35kg", "工作重量 35kg", "参考重量：35kg", "配重 35kg", "配重片 35kg", "推荐重量：35kg").forEach { check("高位下拉 3×12，$it", "lat-pulldown 3×12 总重35 歇90") }
        check("哑铃卧推 3×10，每只10kg，总重20kg", "db-bench-press 3×10 每只10 歇120", "总重20kg")
        check("罗马尼亚硬拉 3×10，两只共 20kg", "romanian-deadlift 3×10 总重20 歇120")
        listOf("3–4 kg each hand", "3–4 kg per hand", "3–4 kg in each hand", "3–4 kg (each hand)", "3–4 kg each arm", "3–4 kg each side", "3–4 kg each dumbbell", "each hand 3–4 kg", "3–4 kg dumbbells", "3–4 kg 每只手").forEach { check("侧平举 3 × 12–15, $it, rest 60 s", "lateral-raise 3×12-15 每只3-4 歇60") }
        check("单臂哑铃划船 3 × 10 each arm, 12 kg", "one-arm-db-row 3×10/侧 每只12 歇75")
    }

    /** AI 有时只列改动：“原来｜现在”。照改了以后的练，不能把原来的导进去。 */
    @Test fun 改动表读改了以后的() {
        listOf("原来" to "现在", "调整前" to "调整后", "原计划" to "新计划", "之前" to "之后", "目前" to "建议", "现在" to "调整后", "旧" to "新", "Before" to "After", "原来的组数×次数" to "新的组数×次数").forEach { (old, new) ->
            val want = listOf("db-bench-press 4×8-10 每只10 歇120", "lateral-raise 3×12-15 每只3 歇60")
            val r = read("### 周二：胸 + 肩\n\n| 动作 | $old | $new | 原因 |\n|---|---|---|---|\n| 哑铃卧推 | 3×8-12 | 4×8-10 | 力量涨了 |\n| 侧平举 | 3×10-15 | 3×12-15 | |")
            assertEquals("$old | $new", want, r.plan.days.single().exercises.map { it.brief() })
            assertEquals("$old | $new", listOf("哑铃卧推：力量涨了"), r.notes())
            assertEquals("周几写在表里：$old | $new", want, read("| 星期 | 动作 | $old | $new |\n|---|---|---|---|\n| 周二 | 哑铃卧推 | 3×8-12 | 4×8-10 |\n| 周二 | 侧平举 | 3×10-15 | 3×12-15 |").plan.days.single().exercises.map { it.brief() })
        }
        assertEquals("换了动作的读新动作，加了重量的读新重量", listOf("db-bench-press 3×10 每只12 歇120"), read("### 周二\n| 原动作 | 新动作 | 组数 | 次数 | 当前重量 | 建议重量 |\n|---|---|---|---|---|---|\n| 杠铃卧推 | 哑铃卧推 | 3 | 10 | 每只10kg | 每只12kg |").plan.days.single().exercises.map { it.brief() })
        assertEquals("只有一栏的不算改动", "db-bench-press 3×10 每只10 歇120", one("| 动作 | 目前重量 | 组数 | 次数 |\n|---|---|---|---|\n| 哑铃卧推 | 每只10kg | 3 | 10 |"))
    }

    @Test fun 没读懂的要说出来() {
        fun skipped(text: String) = read("周二\n- 哑铃卧推 3×10\n$text").skipped
        assertEquals(listOf("器械夹背"), skipped("- 器械夹背"))
        assertEquals("组数离谱", listOf("深蹲 30组×10次"), skipped("- 深蹲 30组×10次"))
        assertEquals("同一天写了两遍，留第一个", listOf("哑铃卧推 5×5"), skipped("- 哑铃卧推 5×5"))
        assertEquals("只列一遍名字的不算", emptyList<String>(), skipped("- 哑铃卧推"))
        assertEquals("表格里读不懂的，给看原来那一行", listOf("深蹲 | 30 | 10"), read("周二\n| 动作 | 组数 | 次数 |\n|---|---|---|\n| 哑铃卧推 | 3 | 10 |\n| 深蹲 | 30 | 10 |").skipped)
        assertEquals("最多八行", 8, skipped((1..12).joinToString("\n") { "- 器械夹背$it 号" }).size)
        assertEquals("拉伸、说明不算动作", emptyList<String>(), skipped("- 胸部拉伸 每侧30秒\n- 记得多喝水\n- 每个动作之间休息2分钟"))
    }

    @Test fun 热身写在一行或一串里() {
        fun warm(text: String) = read("周二\n$text\n正式训练\n- 哑铃卧推 3×10").plan.days.single().warmUp.map { "${it.name} ${it.amount}".trim() }
        assertEquals(listOf("猫牛式 8次", "手臂绕环 前后各10次"), warm("热身（8分钟）：猫牛式 8次、手臂绕环 前后各10次"))
        assertEquals(listOf("猫牛式 8次", "臀桥 12次"), warm("#### 热身\n- 猫牛 8次\n- 臀桥 12次"))
        assertEquals(listOf("快走 5分钟", "动态拉伸"), warm("热身：5分钟快走 + 动态拉伸"))
        assertEquals("说明跟着动作走", listOf("手臂绕环 10 次，幅度慢慢加大"), warm("热身\n- 手臂绕环 10 次，幅度慢慢加大"))
        assertEquals(listOf("快走 5 分钟"), read("周二\n1. 快走热身 5 分钟\n2. 哑铃卧推 3×10").plan.days.single().warmUp.map { "${it.name} ${it.amount}" })
        assertEquals("只写了几分钟就沿用现在的", plan.dayOn(2)!!.warmUp.map { "${it.name} ${it.amount}" }, warm("热身 5-10 分钟"))
        assertEquals("没有小标题，热身不能把正式动作也吃掉", listOf("db-bench-press", "lat-pulldown"), read("周二\n热身\n猫牛式 8次\n手臂绕环 10次\n哑铃卧推 3组×10次 每只10kg\n高位下拉 3组×10次").plan.days.single().exercises.map { it.id })
    }

    /** “泡沫轴”也是练后放松的说法。写在热身里的是热身；写在练后的照旧不读，写了几组也不能变成力量动作。 */
    @Test fun 泡沫轴写在热身里是热身_写在练后不算动作() {
        val main = "- 哑铃卧推 3×10\n- 高位下拉 3×10"
        fun tuesday(text: String) = read("周二 胸\n$text").plan.days.single()
        fun warm(text: String) = tuesday("$text\n正式训练\n$main").warmUp.map { "${it.id} ${it.amount}" }
        listOf(
            "热身\n- 泡沫轴滚上背 1 分钟\n- 猫牛式 8 次", "热身（8分钟）：泡沫轴滚背 1 分钟、猫牛式 8 次", "#### 热身\n1. 泡沫轴放松背部：1 分钟\n2. 猫牛式：8 次", "热身\n- 滚泡沫轴（背）1 分钟\n- 猫牛式 8 次",
        ).forEach { assertEquals(it, listOf("foam-roll-back 1 分钟", "cat-cow 8 次"), warm(it)) }
        assertEquals(listOf("foam-roll-quads 1 分钟", "foam-roll-hams 1 分钟", "foam-roll-calves 1 分钟"), warm("热身：泡沫轴放松股四头肌 1 分钟 → 泡沫轴放松腘绳肌 1 分钟 → 泡沫轴放松小腿 1 分钟"))
        assertEquals("没写做多少，用目录里的", listOf("foam-roll-back 1 分钟，慢慢来回滚"), warm("热身\n- 泡沫轴滚上背"))
        assertEquals("没说滚哪里的，照原话留着", listOf("泡沫轴放松 3 分钟", "cat-cow 8 次"), warm("热身\n- 泡沫轴放松 3 分钟\n- 猫牛式 8 次"))
        assertEquals("没写“热身”，排在最前面的也是热身", listOf("foam-roll-back 2组×60秒"), tuesday("- 泡沫轴滚上背 2组×60秒\n$main").run { assertEquals(2, exercises.size); warmUp.map { "${it.id} ${it.amount}" } })

        listOf(
            "拉伸放松\n- 泡沫轴放松大腿前侧 1 分钟\n- 泡沫轴滚小腿 2组×60秒", "放松：泡沫轴滚小腿 2 组 × 1 分钟", "泡沫轴放松\n- 大腿前侧 1 分钟\n- 小腿 1 分钟",
            "- 泡沫轴放松小腿 1 分钟", "- 泡沫轴滚大腿后侧 2组×60秒", "- 泡沫轴放松小腿\n  - 每侧 1 分钟，慢慢滚", "- Foam roll quads 2x60s",
        ).forEach { after ->
            val d = tuesday("$main\n$after")
            assertEquals(after, listOf("db-bench-press 3×10 每只10 歇120", "lat-pulldown 3×10 总重35 歇90"), d.exercises.map { it.brief() })
            assertEquals("$after：说明不能记到前面的动作上", listOf(null, null), d.exercises.map { it.note })
            assertEquals("$after：热身沿用现在的", plan.dayOn(2)!!.warmUp, d.warmUp)
        }
        val table = read("周二 腿\n| 环节 | 动作 | 组数 | 次数 |\n|---|---|---|---|\n| 热身 | 泡沫轴滚大腿前侧 | 1 | 60秒 |\n| 正式 | 哑铃卧推 | 3 | 10 |\n| 放松 | 泡沫轴滚小腿 | 1 | 60秒 |").plan.days.single()
        assertEquals(listOf("foam-roll-quads"), table.warmUp.map { it.id })
        assertEquals(listOf("db-bench-press"), table.exercises.map { it.id })
    }

    // ---------- 不是计划 ----------

    @Test fun 不是计划的文字不能导入() {
        listOf(
            "今天天气不错，周二我去健身房练了胸，做了3组卧推，每组10次，感觉很好。周四打算再去一次，练练背。",
            """
                周末采购清单
                - 鸡胸肉 2kg
                - 鸡蛋 30个
                - 牛奶 250ml×12
                - 矿泉水 2×6 瓶
                - 香蕉 6根
                - 哑铃一对 10kg×2
                周二 取快递
                - 蛋白粉 2 桶
                - 弹力带 3 条
            """,
            """
                # 番茄炒蛋
                ## 食材
                - 番茄 3个
                - 鸡蛋 4个
                - 盐 2克
                ## 步骤
                1. 番茄切块，鸡蛋打散，搅拌 30 次。
                2. 热锅倒油，炒鸡蛋 1 分钟，盛出。
                3. 炒番茄 3 分钟，加盐，倒回鸡蛋，翻炒 10 下。
                第一天做好，第二天热一下也好吃。
            """,
            """
                # 为什么新手应该先练深蹲
                很多人第一天进健身房就去练卧推，其实深蹲更重要。研究发现，每周练 2 次、每次 3-5 组、每组 8-12 次，增肌效果最好。
                ## 组数和次数怎么定
                - 力量：3-5 组 × 3-5 次
                - 增肌：3-4 组 × 8-12 次
                - 耐力：2-3 组 × 15-20 次
                ## 多久练一次
                周一练胸、周三练背的老办法不一定适合你。关键是每个部位每周有 10 组以上的训练量。
                哑铃卧推 3×10 和杠铃卧推 5×5 哪个好？看你的目标。
            """,
            """
                # 一周减脂食谱
                周一：早餐 鸡蛋2个 + 燕麦50g；午餐 鸡胸肉150g；晚餐 蔬菜沙拉
                周二：早餐 牛奶250ml + 全麦面包2片；午餐 牛肉100g；晚餐 清蒸鱼
                周三：早餐 玉米1根；午餐 糙米饭100g；晚餐 豆腐200g
            """,
            """
                | 时间 | 周一 | 周二 | 周三 |
                |---|---|---|---|
                | 8:00-9:40 | 高等数学 | 大学英语 | 线性代数 |
                | 10:00-11:40 | 大学物理 | 体育 | 程序设计 |
            """,
            """
                本周待办
                周一：10:00 开需求评审会，30 分钟
                周二：写技术方案，改 3 个 bug
                周三：背单词 3 组，每组 20 个
                周四：代码评审 2 次
            """,
            """
                第一天：上海出发，高铁 2 小时到杭州，下午西湖骑车 1 小时，晚上河坊街。
                第二天：灵隐寺，爬山 90 分钟，中午素斋。
                第三天：返程。
            """,
            """
                周一：语文 抄写生字 3 遍，每遍 10 个
                周二：数学 口算 2 组，每组 20 题
                周三：英语 跟读 3 次，每次 10 分钟；跳绳 3 组，每组 1 分钟
            """,
            """
                Monday: kickoff meeting, 30 min
                Tuesday: design review, 2 rounds x 45 min
                Thursday: run regression, 3 sets of tests
            """,
            "哑铃卧推 3×10\n高位下拉 3×10\n每次练 60 分钟",
        ).forEach { text -> assertTrue(text.trimIndent().take(12), "没找到" in failure(text.trimIndent())) }
    }

    @Test fun 没找到时说清楚要怎么写() {
        val message = failure("今天天气不错")
        listOf("周几", "动作", "组数", "交给 AI 调整").forEach { assertTrue("$it 没出现在：$message", it in message) }
    }

    // ---------- 和 JSON 的关系 ----------

    @Test fun 有JSON就用JSON() {
        val json = """{"planName":"JSON 的","days":[{"weekday":4,"title":"背","exercises":[{"name":"高位下拉","sets":3,"reps":[8,12]}]}]}"""
        assertEquals("JSON 的", read("周二：胸\n- 哑铃卧推 3×10\n```json\n$json\n```").plan.planName)
        assertEquals("说明里的大括号不碍事", listOf(2 to "胸"), weekdays("加油{你可以的}\n周二：胸\n- 哑铃卧推 3×10 {主项}"))
        assertEquals("不相干的 JSON 也不碍事", listOf(2 to "胸"), weekdays("{\"a\":1}\n周二：胸\n- 哑铃卧推 3×10"))
        listOf(json.dropLast(30), json.substringBefore("}"), "周二：胸\n- 哑铃卧推 3×10\n" + json.dropLast(3)).forEach { assertTrue(it, "不完整" in failure(it)) }
    }

    // ---------- 换个样子还是同一份 ----------

    /** 同一份计划，十几种标题、十来种列法两两配一遍，读出来都一样。 */
    @Test fun 换着写法写_读出来都一样() {
        val days = listOf(Triple("二", "胸 + 三头", listOf("哑铃卧推", "绳索下压", "史密斯卧推")), Triple("五", "背 + 二头", listOf("高位下拉", "哑铃弯举", "器械夹背")))
        val kg = mapOf("哑铃卧推" to "每只12kg", "绳索下压" to "15kg", "史密斯卧推" to "20kg", "高位下拉" to "40kg", "哑铃弯举" to "每只7kg", "器械夹背" to "25kg")
        val heads = listOf<(Int, String, String) -> String>(
            { _, d, t -> "### 周$d：$t" }, { _, d, t -> "**星期$d · $t（约60分钟）**" }, { i, d, t -> "## Day ${i + 1} - $t（周$d）" }, { _, d, t -> "【周$d】$t" }, { i, d, t -> "${"一二"[i]}、周$d $t" }, { _, d, t -> "周$d $t" },
            { _, d, t -> "- **周$d：$t**" }, { i, d, t -> "#### 2.${i + 1} 周$d – $t" }, { _, d, t -> "💪 **周$d｜$t** 💪" }, { i, d, t -> "第${"一二"[i]}天（周$d）：$t" }, { _, d, t -> "> **周$d**（$t）" },
        )
        fun fields(m: String) = "组数：3组\n次数：8–12次\n重量：${kg[m]}\n休息：80秒"
        val lists = listOf<(List<String>) -> String>(
            { ms -> ms.withIndex().joinToString("\n") { (i, m) -> "${i + 1}. **$m** 3组×8–12次，${kg[m]}，休息80秒" } }, { ms -> ms.joinToString("\n") { "- $it：3 x 8-12，${kg[it]}，组间休息 80s" } }, { ms -> ms.joinToString("\n") { "• $it | 3×8~12 | ${kg[it]} | 歇80秒" } },
            { ms -> ms.joinToString("\n") { "$it 三组 每组八到十二次 ${kg[it]} 休息80秒" } }, { ms -> ms.withIndex().joinToString("\n") { (i, m) -> "${i + 1}. **$m**\n" + fields(m).lines().joinToString("\n") { "   - $it" } } }, { ms -> ms.withIndex().joinToString("\n") { (i, m) -> "${i + 1}. $m\n" + fields(m) } },
            { ms -> ms.joinToString("\n\n") { "$it\n3组 × 8-12次\n${kg[it]}\n组间休息80秒" } }, { ms -> "| 动作 | 组数 | 次数 | 重量 | 休息 |\n|---|:-:|:-:|---|---|\n" + ms.joinToString("\n") { "| $it | 3 | 8-12 | ${kg[it]} | 80秒 |" } },
            { ms -> "| 间歇 | 建议重量 | 组数×次数 | 动作名称 |\n|---|---|---|---|\n" + ms.joinToString("\n") { "| 80s | ${kg[it]} | 3×8-12 | **$it** |" } }, { ms -> "动作\t组数\t次数\t重量\t休息\n" + ms.joinToString("\n") { "$it\t3\t8-12\t${kg[it]}\t80秒" } },
        )
        val warms = listOf("", "**热身（8分钟）**：猫牛式 8次、手臂绕环 10次\n**正式训练**\n", "#### 热身\n- 猫牛式 8次\n- 手臂绕环 10次\n\n#### 正式训练\n")
        val want = """
            周二 胸 + 三头
            db-bench-press 3×8-12 每只12 歇80
            cable-pushdown 3×8-12 总重15 歇80
            smith-bench-press 3×8-12 总重20 歇80
            周五 背 + 二头
            lat-pulldown 3×8-12 总重40 歇80
            db-curl 3×8-12 每只7 歇80
            器械夹背 3×8-12 总重25 歇80
        """.trimIndent()
        for ((h, head) in heads.withIndex()) for ((l, list) in lists.withIndex()) {
            val text = days.withIndex().joinToString("\n\n") { (i, d) -> head(i, d.first, d.second) + "\n" + warms[(h + l) % 3] + list(d.third) + "\n\n**拉伸（5分钟）**：胸部、背部各30秒" } + "\n\n### 注意事项\n- 每次能做满 3 组 × 12 次，下次加 2.5kg"
            val r = read(text)
            assertEquals(text, want, r.brief().lines().filterNot { it.startsWith("热身") }.joinToString("\n"))
            if ((h + l) % 3 > 0) assertEquals(text, listOf("cat-cow", "arm-circle"), r.plan.days.first().warmUp.map { it.id })
        }
    }

    @Test fun 换行符全角数字和加粗不影响结果() {
        listOf(doubao, deepseek, chatgpt, tabs).forEach { text ->
            val want = read(text)
            fun same(why: String, changed: String) = assertEquals(why, want.plan.days.map { d -> d.weekday to d.exercises.map { it.brief() } }, read(changed).plan.days.map { d -> d.weekday to d.exercises.map { it.brief() } })
            same("Windows 换行", text.replace("\n", "\r\n"))
            same("全角数字", text.map { if (it in '0'..'9') it + 0xFEE0 else it }.joinToString(""))
            same("没有加粗", text.replace("**", ""))
            same("不换行空格", text.replace(Regex("(?<=\\S) (?=\\S)"), "\u00A0"))
            same("放在代码块里", "```markdown\n$text\n```")
            same("整段引用", text.lines().joinToString("\n") { "> $it" })
            same("英文标点", text.replace('：', ':').replace('，', ',').replace('（', '(').replace('）', ')'))
        }
    }

    @Test fun 很长的乱文字很快就能判断() {
        val start = System.nanoTime()
        failure("周二 3组 哑铃（（（，，，、、、----".repeat(5000))
        failure("周二\n" + "- 一二三四五六七八九十（1-2-3-4、热身5、每侧）\n".repeat(2000))
        failure(("1-2-3-4-5-6-7-8-9-".repeat(80) + "\n").repeat(40))
        assertEquals("合计很长的计划也读得完", 1, read("周二\n" + "- 哑铃卧推 3组×8-12次，每只10kg，休息90秒，肩胛收紧（上斜 30 度）\n".repeat(1300)).plan.days.single().exercises.size)
        assertTrue("不能卡住界面", System.nanoTime() - start < 3_000_000_000)
    }

    @Test fun 目录里的动作和英文名都认得() {
        Catalog.all.filter { !it.exercise.isCardio }.forEach { assertEquals(it.exercise.name, it.exercise.id, one("${it.exercise.name} 3×10").substringBefore(' ')) }
        mapOf("Barbell Bench Press" to "barbell-bench-press", "Pull-ups" to "pull-up", "Seated Row" to "seated-row", "Face Pulls" to "face-pull", "Bulgarian Split Squat" to "bulgarian-split-squat", "Hip Thrust" to "hip-thrust", "Dead Bug" to "dead-bug")
            .forEach { (name, id) -> assertEquals(name, id, one("$name 3x10").substringBefore(' ')) }
    }

    @Test fun `组数前面先写动作快慢的_名字不能带上半截`() {
        for (line in listOf("哑铃卧推 下放速度 3 秒，3组×10次", "- 哑铃卧推（离心速度 3 秒）：3组×10次")) {
            val e = (parseImport("周二 胸\n俯卧撑 3组×12次\n$line", AppData()) as Imported.NewPlan).plan.days.single().exercises.last()
            assertEquals(line, listOf("db-bench-press", "哑铃卧推", 3), listOf(e.id, e.name, e.sets)); assertTrue(line, "速度 3 秒" in e.note!!)
        }
    }
}
