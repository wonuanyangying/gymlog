package app.gymlog.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.icu.text.BreakIterator
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gymlog.data.*
import app.gymlog.system.backupFolder
import app.gymlog.system.getsCopy
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ---------- 看和换 ----------

/** 圆头像。没设过图的，写昵称的第一个字。 */
@Composable
internal fun Avatar(name: String, picture: ImageBitmap?, size: Dp, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    Box(modifier.size(size).clip(CircleShape).background(colors.tertiaryContainer), contentAlignment = Alignment.Center) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize())
        // 旁边都写着昵称，读屏不用多念这一个字
        else Text(
            remember(name) { name.initial() }, Modifier.clearAndSetSemantics {}, style = Type.title.copy(fontSize = (size.value * 0.42f).sp),
            color = colors.onTertiaryContainer, maxLines = 1,
        )
    }
}

/** 昵称的第一个字。国旗、一家人这种表情是好几个字符拼成的，要整个取。 */
private fun String.initial(): String = trim().let { name ->
    name.take(BreakIterator.getCharacterInstance().apply { setText(name) }.next().coerceAtLeast(0)).uppercase()
}

@Composable
internal fun Users.rememberAvatar(user: User): ImageBitmap? = avatarFile(user).let { file -> remember(file) { file?.let(::readAvatar)?.asImageBitmap() } }

private fun readAvatar(file: File): Bitmap? = BitmapFactory.decodeFile(file.path)

/** “我的”页最上面：现在是谁。点左边改头像和昵称，点右边换人。 */
@Composable
fun ProfileCard(users: Users, nav: Nav, switchTo: (Int) -> Unit) = Block {
    val user = users.current
    var choosing by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.weight(1f).clip(FieldShape).clickable(role = Role.Button) { nav.open(Page.Profile(adding = false)) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Avatar(user.name, users.rememberAvatar(user), 52.dp)
            Column {
                Text(user.name, style = Type.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Hint("改头像和昵称")
            }
        }
        SecondaryButton("切换用户") { choosing = true }
    }
    if (choosing) UsersSheet(users, { choosing = false }, onAdd = { nav.open(Page.Profile(adding = true)) }, switchTo)
}

/** 选一个用户换过去，或者加一个。 */
@Composable
private fun UsersSheet(users: Users, onDismiss: () -> Unit, onAdd: () -> Unit, switchTo: (Int) -> Unit) {
    // 等面板收完再换：一换人整个界面就重来，面板会一下子消失
    var target by remember { mutableStateOf<Int?>(null) }
    Sheet("切换用户", { onDismiss(); target?.let(switchTo) }) { close ->
        Column {
            users.all.forEachIndexed { i, user ->
                val on = user.id == users.current.id
                if (i > 0) Line()
                Row(
                    Modifier.fillMaxWidth().clip(FieldShape).selectable(on, role = Role.RadioButton) { if (!on) target = user.id; close() }.heightIn(min = 64.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Avatar(user.name, users.rememberAvatar(user), 44.dp)
                    Text(user.name, Modifier.weight(1f), style = Type.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (on) Text("正在用", style = Type.small, color = MiuixTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
        SecondaryButton("加用户", Modifier.fillMaxWidth()) { close(); onAdd() }
        Hint("每个人的打卡、计划、身体数据、补剂和设置都分开存，互不影响。" + if (users.all.size > 1) "要删除哪个用户，先换过去，再点头像进去删。" else "")
    }
}

// ---------- 头像和昵称 ----------

/** 昵称哪里不行；没问题，或者还空着，就是 null。 */
private fun Users.problemWith(name: String, except: Int?): String? = when {
    hasName(name, except) -> "已经有叫「$name」的用户了"
    // 不在输入时拦：拼音打到一半会比最后的字长
    name.length > MAX_USER_NAME -> "最多 $MAX_USER_NAME 个字"
    else -> null
}

/**
 * 头像和昵称。改自己的，改了就存，没有另外的保存按钮；[adding] 时是加一个用户，填好再一起存，存完就换过去。
 * [leaveFor] 负责换走以前要做的事，[onDelete] 先备份再删掉现在这个用户。
 */
@Composable
fun ProfilePage(users: Users, store: Store, adding: Boolean, onBack: () -> Unit, leaveFor: (() -> Boolean) -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = if (adding) null else users.current
    var cropping by remember { mutableStateOf<Bitmap?>(null) }
    var deleting by remember { mutableStateOf(false) }
    // 加用户时，点“加好”以前先拿着
    var picked by remember { mutableStateOf<Bitmap?>(null) }
    val pick = rememberPicker(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            cropping = withContext(Dispatchers.IO) { context.readPicture(uri) }
            if (cropping == null) context.toast("这张图打不开，换一张试试。")
        }
    }
    val choose = { pick(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val setAvatar = { photo: Bitmap? ->
        if (user == null) picked = photo
        // 昵称用已经存下的那个，输入框里的可能才打到一半
        else if (!users.edit(user.id, user.name, photo?.let { NewAvatar.Picture(it.toJpeg()) } ?: NewAvatar.Letter)) context.toast(NOT_SAVED)
    }

    // 裁头像时表单整个收起来，填到一半的昵称要留着
    val form = rememberSaveableStateHolder()
    cropping?.let { photo ->
        CropPage(photo, { cropping = null }) { setAvatar(it); cropping = null }
        return
    }

    form.SaveableStateProvider("form") {
        SubPage(if (adding) "加用户" else "头像和昵称", onBack) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (user == null) NewUser(users, { name -> AvatarPicker(name, picked?.let { remember(it) { it.asImageBitmap() } }, choose) { setAvatar(null) } }) { name, mine ->
                    leaveFor {
                        (mine.isEmpty() || users.edit(users.current.id, mine, NewAvatar.Keep)) && users.add(name, picked?.let { NewAvatar.Picture(it.toJpeg()) } ?: NewAvatar.Letter)
                    }
                }
                else {
                    Block {
                        AvatarPicker(user.name, users.rememberAvatar(user), choose) { setAvatar(null) }
                        Rename(users, user)
                    }
                    if (users.all.size > 1) PageButton("删除这个用户", Modifier.fillMaxWidth()) { deleting = true }
                }
            }
        }
    }
    if (deleting && user != null) Confirm(
        "删除${user.name}？",
        "${user.name}的打卡、身体数据、补剂、计划和设置都会删掉，别的用户不受影响。" + when {
            store.data.getsCopy() -> "会先备份一份，在手机的“下载/${backupFolder(store.folder)}”。"
            store.data.autoBackup -> "现在还没记过什么，就不备份了。"
            else -> "没开自动备份，删了找不回来。"
        },
        "删除", { deleting = false },
    ) { deleting = false; onDelete() }
}

/** 大头像，点它或者下面的按钮都能换。 */
@Composable
private fun AvatarPicker(name: String, picture: ImageBitmap?, onChoose: () -> Unit, onClear: () -> Unit) =
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(
            name.ifEmpty { "?" }, picture, 96.dp,
            Modifier.clip(CircleShape).clickable(onClickLabel = "从相册选头像", onClick = onChoose).semantics { contentDescription = "头像" },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("从相册选", onClick = onChoose)
            if (picture != null) SecondaryButton("不用照片", onClick = onClear)
        }
    }

/** 改昵称，边打边存。打到一半不能用的，先还叫打开时的名字。 */
@Composable
private fun Rename(users: Users, user: User) {
    val context = LocalContext.current
    val opened = remember { user.name }
    var text by rememberSaveable { mutableStateOf(opened) }
    Hint("昵称", Modifier.padding(top = 14.dp, bottom = 6.dp))
    TextBox("昵称", text) {
        text = it
        val name = it.trim()
        val usable = name.isNotEmpty() && users.problemWith(name, user.id) == null
        if (!users.edit(user.id, if (usable) name else opened, NewAvatar.Keep)) context.toast(NOT_SAVED)
    }
    val problem = if (text.isBlank()) "没写昵称" else users.problemWith(text.trim(), user.id)
    if (problem != null) Warn("$problem，先还叫「$opened」。", Modifier.padding(top = 6.dp))
}

/** 加用户要填的。现在这个人还叫“我”的话，也请他起个昵称：两个人用，“我”就分不清是谁了。 */
@Composable
private fun NewUser(users: Users, avatar: @Composable (name: String) -> Unit, onAdd: (name: String, mine: String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var own by rememberSaveable { mutableStateOf("") }
    val name = text.trim()
    val mine = own.trim()
    val problem = users.problemWith(name, except = null)
    val ownProblem = users.problemWith(mine, except = users.current.id) ?: "两个人不能叫一样的".takeIf { mine.isNotEmpty() && mine.equals(name, ignoreCase = true) }
    val valid = name.isNotEmpty() && problem == null && ownProblem == null
    val add = { if (valid) onAdd(name, mine) }
    val unnamed = users.current.name == Users.FIRST_NAME
    Block {
        avatar(name)
        Hint("昵称", Modifier.padding(top = 14.dp, bottom = 6.dp))
        // 下面还有一格时，键盘上的“完成”只收起键盘，不然那一格还没看到就加好了
        TextBox("昵称", text, placeholder = "例如：小美", onDone = add.takeUnless { unnamed }) { text = it }
        if (problem != null) Warn("$problem。", Modifier.padding(top = 6.dp))
    }
    if (unnamed) Block {
        Text("你自己的昵称", style = Type.item)
        Hint("你现在叫“我”，两个人用会分不清。不改也行，以后点头像能改。", Modifier.padding(top = 2.dp, bottom = 8.dp))
        TextBox("你自己的昵称", own, placeholder = "例如：小明", onDone = add) { own = it }
        if (ownProblem != null) Warn("$ownProblem。", Modifier.padding(top = 6.dp))
    }
    PrimaryButton("加好并换过去", enabled = valid, onClick = add)
    Hint("新用户从头开始记，先放好一份新手计划，随时能改。", Modifier.padding(horizontal = 8.dp))
}

// ---------- 裁头像 ----------

/** 头像存成这么大的方图。 */
private const val AVATAR_SIDE = 512
/** 照片先缩到大约这么大再调整，不然占内存。 */
private const val PHOTO_SIDE = 2048

/** 调整头像：拖动、双指缩放，圆圈里的就是头像。 */
@Composable
private fun CropPage(photo: Bitmap, onCancel: () -> Unit, onDone: (Bitmap) -> Unit) {
    BackHandler(onBack = onCancel)
    var crop by remember(photo) { mutableStateOf(Crop(photo.width, photo.height)) }
    val image = remember(photo) { photo.asImageBitmap() }
    val shade = MiuixTheme.colorScheme.surface.copy(alpha = 0.7f)
    SubPage("调整头像", onCancel) {
        Column(Modifier.fillMaxSize().padding(horizontal = Margin).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(FieldShape).pointerInput(photo) {
                        detectTransformGestures(panZoomLock = true) { center, pan, zoom, _ -> crop = crop.moved(size.width.toFloat(), center.x, center.y, pan.x, pan.y, zoom) }
                    },
                ) {
                    val shown = crop
                    val scale = size.width / shown.side
                    withTransform({ scale(scale, scale, pivot = Offset.Zero); translate(-shown.left, -shown.top) }) { drawImage(image) }
                    drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(0f, 0f, size.width, size.height)); addOval(Rect(0f, 0f, size.width, size.height)) }, shade)
                }
            }
            Hint("拖动调位置，双指放大缩小。圆圈里的就是头像。", Modifier.align(Alignment.CenterHorizontally))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                PageButton("取消", Modifier.weight(1f), onCancel)
                PrimaryButton("用这张", Modifier.weight(1f)) { onDone(photo.cropped(crop)) }
            }
        }
    }
}

/** 裁下方框里的那一块。透明的地方垫白色，存成 JPEG 才不会变黑。 */
private fun Bitmap.cropped(crop: Crop): Bitmap {
    val out = Bitmap.createBitmap(AVATAR_SIDE, AVATAR_SIDE, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(out).run {
        drawColor(android.graphics.Color.WHITE)
        val scale = AVATAR_SIDE / crop.side
        scale(scale, scale)
        translate(-crop.left, -crop.top)
        drawBitmap(this@cropped, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
    }
    return out
}

private fun Bitmap.toJpeg(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()

/** 读相册里的照片，打不开返回 null。ImageDecoder 会按照片自带的方向转正，安卓 8 没有它，只能原样读。 */
private fun Context.readPicture(uri: Uri): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
        // 默认解到显存里，软件画布画不了
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / PHOTO_SIDE).coerceAtLeast(1))
    } else @Suppress("DEPRECATION") MediaStore.Images.Media.getBitmap(contentResolver, uri)
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}
