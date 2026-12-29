package app.gymlog.data

import kotlinx.serialization.Serializable

/** 一个动作的完整说明，写给没练过的人看。内置动作和 AI 新写的动作用同一份结构。 */
@Serializable
data class Guide(
    val id: String = "",
    val name: String = "",
    /** 部位分类：胸、背、肩、手臂、腿和臀、核心、有氧、热身、拉伸。 */
    val part: String = "",
    /** 要用的器械，例如“哑铃、平凳”。 */
    val gear: String = "",
    /** 难易，是 [Catalog.levels] 里的一档。按没练过的人第一次做能不能做对、力气够不够、做错会不会伤来定，不是按累不累。 */
    val level: String = "",
    /** 主要练哪里、同时练到哪里。 */
    val primary: String = "",
    val secondary: String = "",
    /** 先准备好。 */
    val setup: List<String> = emptyList(),
    /** 标准动作，分步写，含呼吸。 */
    val steps: List<String> = emptyList(),
    /** 怎么发力。 */
    val force: List<String> = emptyList(),
    /** 做对了的检查点。 */
    val standard: List<String> = emptyList(),
    /** 哪里该有感觉。 */
    val feel: String = "",
    val mistakes: List<String> = emptyList(),
    val tip: String = "",
)

/** 难易。AI 写的、以前导入的可能是别的词，那就当没写。 */
fun Guide.knownLevel(): String? = level.takeIf { it in Catalog.levels }

object ExerciseLibrary {
    val all: List<Guide> = GuidesChest + GuidesBack + GuidesShoulder + GuidesArm + GuidesLeg + GuidesCore + GuidesWarmUp
    private val byId = all.associateBy { it.id }
    private val byName = all.associateBy { it.name }

    fun find(id: String, name: String): Guide? = byName[name] ?: byId[id]
    fun has(id: String): Boolean = id in byId
}
