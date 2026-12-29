package app.gymlog.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.gymlog.data.AppData
import app.gymlog.data.Store
import app.gymlog.data.Catalog
import app.gymlog.data.Exercise
import app.gymlog.data.ExerciseLibrary
import app.gymlog.data.Guide
import app.gymlog.data.MoveFilter
import app.gymlog.data.Pinyin
import app.gymlog.data.knownLevel
import app.gymlog.data.otherNamesOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Catalog.custom 给自己起名字的动作用的 id 前缀，去掉就是名字。 */
const val CUSTOM_ID = "custom-"
private const val MAX_QUERY = 20

/** 动作库：按部位、器械和难易浏览，点进去看说明。 */
@Composable
fun LibraryPage(store: Store, nav: Nav) = SubPage("动作库", nav::back) {
    val own = remember { store.data.ownMoves() }
    MoveList(own + Catalog.library, emptySet(), nav, onClick = { nav.detail(it.id) }) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(end = 6.dp).size(22.dp), MiuixTheme.colorScheme.onSurfaceVariantActions)
    }
}

/** 从动作库里挑动作加进计划。只存 id，中途去看说明再回来，选中的还在。 */
@Composable
fun PickPage(store: Store, page: Page.Pick, nav: Nav) = key(page) {
    // 页面状态是按层数存的，加上 key，下一次来挑动作时才不会带着上一次选的
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var created by rememberSaveable { mutableStateOf(emptyList<String>()) }
    fun finish(ids: List<String>) {
        nav.back()
        page.onPicked(ids.map { Catalog.find(it) ?: Catalog.custom(it.removePrefix(CUSTOM_ID)) })
    }
    fun toggle(id: String) = when {
        page.single -> finish(listOf(id))
        id in picked -> picked = picked - id
        else -> picked = picked + id
    }
    val before = remember { store.data.ownMoves() }
    val own = created.filter { id -> before.none { it.exercise.id == id } }.map { ownMove(it) } + before

    SubPage(page.title, nav::back) {
        MoveList(
            own + Catalog.all, page.exclude, nav, onClick = { toggle(it.id) }, first = page.part,
            onCreate = { name -> Catalog.custom(name).id.let { created = created + it; toggle(it) } },
        ) { exercise ->
            if (page.single) Text("选这个", Modifier.padding(horizontal = 6.dp), style = Type.item, color = MiuixTheme.colorScheme.onTertiaryContainer)
            else DoneMark(exercise.id in picked, "选 ${exercise.name}", "+", next = false, MiuixTheme.colorScheme.secondaryContainer) { toggle(exercise.id) }
        }
        if (!page.single) Box(Modifier.background(MiuixTheme.colorScheme.surface).padding(horizontal = Margin, vertical = 10.dp)) {
            PrimaryButton(if (picked.isEmpty()) "加动作" else "加 ${picked.size} 个动作", enabled = picked.isNotEmpty()) { finish(picked) }
        }
    }
}

private fun ownMove(id: String, level: String? = null) = Catalog.Entry("自己加的动作", "其他", Catalog.custom(id.removePrefix(CUSTOM_ID)), level)

/** 用户自己起名字加过的动作，计划里哪天有、以前哪天练过，都能再挑，不用重新建一遍。 */
private fun AppData.ownMoves(): List<Catalog.Entry> {
    val planned = plan.days.flatMap { it.exercises }
    return (planned.map { it.id } + sessions.asReversed().flatMap { s -> s.items.map { it.exerciseId } + s.extra.map { it.id } })
        .filter { it.startsWith(CUSTOM_ID) }.distinct().map { id -> ownMove(id, planned.find { it.id == id }?.guide?.knownLevel()) }
}

private fun guideOf(e: Exercise): Guide? = ExerciseLibrary.find(e.id, e.name)

/** 主要练哪里；没有说明就写部位。 */
private fun Catalog.Entry.focus(): String = guideOf(exercise)?.primary?.ifBlank { null } ?: part

/** 名字里有关键词的排前面，其次是别的叫法、部位、器械和练哪里对得上的；两拨各自还是按拼音。 */
private fun search(entries: List<Catalog.Entry>, query: String): List<Catalog.Entry> = entries
    // id 就是英文名，例如 goblet-squat，搜 squat、goblet squat 都找得到
    .filter { e -> listOf(e.exercise.name, otherNamesOf(e.exercise.name), e.exercise.id.replace('-', ' '), e.part, e.kit, guideOf(e.exercise)?.gear.orEmpty(), e.focus()).any { it.contains(query, ignoreCase = true) } }
    .sortedByDescending { it.exercise.name.contains(query, ignoreCase = true) }

/** 选中了某一档，列表最上面说一句这一档是什么意思。 */
private val LEVEL_NOTES = mapOf(
    "简单" to "没练过也能直接做，先从这些练起。",
    "中等" to "有一两个要点得先学会，刚开始轻一点、慢一点。",
    "较难" to "有的要力气大，有的做错容易伤，先把前两档练熟。",
)

private val FilterSaver = listSaver<MoveFilter, String?>({ listOf(it.part, it.kit, it.level) }) { (part, kit, level) -> MoveFilter(part, kit, level) }

/** 超过这么多个才按字母分段，不然一两个动作一段，太碎。 */
private const val FEW = 12
/** 滑过这么多个，才出现“回到顶部”。 */
private const val FAR = 8

/** 搜索框，部位、器械、难易三排标签，按拼音排的列表。浏览和挑选共用。不给 onCreate 就不能新建。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.MoveList(
    entries: List<Catalog.Entry>, planned: Set<String>, nav: Nav, onClick: (Exercise) -> Unit, first: String? = null, onCreate: ((String) -> Unit)? = null,
    trailing: @Composable (Exercise) -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(MoveFilter(first)) }
    val list = rememberLazyListState()
    val folding = rememberFolding().apply { canScroll = { list.canScrollForward || list.canScrollBackward } }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val query = typed.trim()
    // 搜着词时，器械、难易两排也只列对得上这个词的
    val sorted = remember(entries) { Pinyin.sort(entries) { it.exercise.name } }
    val matched = remember(sorted, query) { search(sorted, query) }
    val found = remember(matched, filter) { matched.filter(filter::fits) }
    val parts = remember(entries) { entries.map { it.part }.distinct() }
    fun toTop() { folding.show(); list.requestScrollToItem(0) }
    fun show(new: MoveFilter) { filter = new; toTop() }

    // 打字时键盘占了半屏，没用上的筛选先收起来，多露几个动作。看的是键盘弹出来那一刻：那时选了的一直留着，中途放开了也看得到变成“不限”
    val typing = WindowInsets.isImeVisible
    val used = remember(typing) { filter }
    // 搜索框跟着列表收走时，键盘也收掉，不然看不到在往哪里打字
    if (typing) LaunchedEffect(Unit) { snapshotFlow { folding.hidden }.first { it > 0f }; focus.clearFocus() }
    FoldingTop(folding) {
        SearchBox(typed) { typed = it; toTop() }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Margin, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            (listOf<String?>(null) + parts).forEach { p -> Choice(p ?: "全部", filter.part == p, Modifier.shownWhen(filter.part == p)) { show(filter.toPart(p, entries)) } }
        }
        Column(Modifier.padding(bottom = 6.dp)) {
            AnimatedVisibility(!typing || used.kit != null) {
                TextTabs("不限器械", remember(matched, filter) { filter.kitsIn(matched) }, filter.kit) { show(filter.copy(kit = it)) }
            }
            AnimatedVisibility(!typing || used.level != null) {
                TextTabs("不限难度", remember(matched, filter) { filter.levelsIn(matched) }, filter.level) { show(filter.copy(level = it)) }
            }
        }
    }

    val note = LEVEL_NOTES[filter.level]?.takeIf { query.isEmpty() }
    // 搜着词时按对不对得上排，不分字母
    val groups: Map<Char?, List<Catalog.Entry>> = remember(found, query) { found.groupBy { if (query.isEmpty() && found.size > FEW) Pinyin.letterOf(it.exercise.name) else null } }
    val letters = groups.keys.filterNotNull()
    Box(Modifier.weight(1f).fillMaxWidth().nestedScroll(folding)) {
        val bar = letters.size > 1 && !typing
        LazyColumn(
            Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(start = Margin, end = if (bar) LetterBarWidth else Margin, bottom = if (found.size > FAR) 76.dp else 20.dp),
        ) {
            note?.let { item(key = "note") { Hint(it, Modifier.padding(start = 2.dp, bottom = 10.dp)) } }
            groups.forEach { (letter, moves) ->
                if (letter != null) item(key = "letter-$letter") { Hint("$letter", Modifier.padding(start = Inset, top = if (letter == letters.first()) 0.dp else 14.dp, bottom = 6.dp)) }
                itemsIndexed(moves, key = { _, e -> e.exercise.id }) { i, entry ->
                    val exercise = entry.exercise
                    val isPlanned = exercise.id in planned
                    MoveRow(
                        entry, isFirst = i == 0, isLast = i == moves.lastIndex, isPlanned,
                        onDetail = { nav.detail(exercise.id) }, onClick = { onClick(exercise) },
                    ) { if (isPlanned) Hint("已在计划里", Modifier.padding(end = 6.dp)) else trailing(exercise) }
                }
            }
            if (found.isEmpty()) item {
                val within = listOfNotNull(filter.part, filter.kit, filter.level).joinToString("、")
                Block {
                    Text((if (within.isEmpty()) "动作库里" else "「$within」里") + "没有「$query」", Modifier.padding(bottom = 6.dp), style = Type.heading)
                    when {
                        within.isNotEmpty() -> SecondaryButton("在全部动作里找", Modifier.fillMaxWidth()) { show(MoveFilter()) }
                        onCreate == null -> Hint("换个词试试，例如“胸”或“卧推”。")
                        else -> {
                            Hint("可以自己新建一个。新建的没有示范和说明，组数和重量以后都能改。", Modifier.padding(bottom = 12.dp))
                            SecondaryButton("新建「$query」", Modifier.fillMaxWidth()) { onCreate(query) }
                        }
                    }
                }
            }
        }
        if (bar) LetterBar(letters, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp), onRelease = { scope.launch { folding.fold() } }) { letter ->
            // 每一段前面各有一行字母
            list.requestScrollToItem((if (note != null) 1 else 0) + letters.takeWhile { it != letter }.sumOf { groups.getValue(it).size + 1 })
        }
        val far by remember { derivedStateOf { list.firstVisibleItemIndex > FAR } }
        // 放中间：靠右会压住每行的“+”
        ToTopButton(far, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)) {
            folding.show()
            scope.launch { list.animateScrollToItem(0) }
        }
    }
}

/** 横着滚的一排标签，点了只露出一半的那个，就滑到看得全，两边再露一点，看得出还有别的。 */
@Composable
private fun Modifier.shownWhen(on: Boolean): Modifier {
    val bring = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val peek = with(LocalDensity.current) { 40.dp.toPx() }
    LaunchedEffect(on) { if (on) bring.bringIntoView(Rect(-peek, 0f, size.width + peek, size.height.toFloat())) }
    return bringIntoViewRequester(bring).onSizeChanged { size = it }
}

/** 器械、难易的筛选：一行文字，选中的变色。比部位那行轻，主次才分得开。[any] 是不筛的那一项；没得选就整行不要，例如自己加的动作没有难易。 */
@Composable
private fun TextTabs(any: String, options: List<String>, selected: String?, onSelect: (String?) -> Unit) = if (options.isEmpty()) Unit else Row(
    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Margin - 10.dp),
) {
    (listOf<String?>(null) + options).forEach { option ->
        val on = option == selected
        Box(
            Modifier.shownWhen(on).clip(FieldShape).selectable(on, role = Role.Tab) { onSelect(option) }.heightIn(min = 44.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center,
        ) { Text(option ?: any, style = Type.body, color = if (on) MiuixTheme.colorScheme.onTertiaryContainer else MiuixTheme.colorScheme.onSurfaceVariantSummary) }
    }
}

@Composable
private fun SearchBox(text: String, onChange: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val focus = LocalFocusManager.current
    Row(
        Modifier.padding(horizontal = Margin).fillMaxWidth().heightIn(min = 48.dp).background(colors.surfaceContainer, FieldShape).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(22.dp), colors.onSurfaceVariantSummary)
        BasicTextField(
            text, { if (it.length <= MAX_QUERY) onChange(it) }, Modifier.weight(1f).semantics { contentDescription = "搜动作" },
            textStyle = Type.item.copy(color = colors.onSurface), singleLine = true, cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text("搜动作或部位", style = Type.item, color = colors.onSurfaceVariantSummary, maxLines = 1)
                    field()
                }
            },
        )
        if (text.isNotEmpty()) IconButton({ onChange("") }, minWidth = 48.dp, minHeight = 48.dp) {
            Icon(Icons.Filled.Close, "清空搜索", Modifier.size(20.dp), colors.onSurfaceVariantSummary)
        }
    }
}

/** 列表很长，要按行加载，不能整块放进一张卡片；首尾两行圆角，拼起来看是一张。 */
@Composable
private fun MoveRow(
    entry: Catalog.Entry, isFirst: Boolean, isLast: Boolean, isPlanned: Boolean,
    onDetail: () -> Unit, onClick: () -> Unit, trailing: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val exercise = entry.exercise
    val top = if (isFirst) 18.dp else 0.dp
    val bottom = if (isLast) 18.dp else 0.dp
    Column(Modifier.clip(RoundedCornerShape(top, top, bottom, bottom)).background(colors.surfaceContainer)) {
        if (!isFirst) Line(Modifier.padding(horizontal = Inset))
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !isPlanned, onClick = onClick).heightIn(min = 78.dp)
                .padding(start = Inset, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MoveThumb(guideOf(exercise)?.id ?: exercise.id, exercise.name, onDetail)
            Column(Modifier.weight(1f)) {
                // 名字太长、排不下时，难易整个挪到下一行，不把名字挤断
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(exercise.name, Modifier.alignByBaseline(), style = Type.item, color = if (isPlanned) colors.onSurfaceVariantSummary else colors.onSurface)
                    entry.level?.let { Hint(it, Modifier.alignByBaseline()) }
                }
                Hint(entry.focus())
            }
            trailing()
        }
    }
}
