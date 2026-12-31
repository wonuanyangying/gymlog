package app.gymlog.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable

/**
 * 一个用户。打卡、计划、身体数据、补剂和设置都在他自己的文件夹里，用户之间互相看不到。
 * avatar 是头像的文件名，没有就用昵称的第一个字；folder 是自动备份放在哪个子文件夹，加用户时定下来，以后改昵称也不变。
 */
@Serializable
data class User(val id: Int, val name: String, val avatar: String? = null, val folder: String = "")

private val notInFileNames = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
internal fun String.fileNamePart() = trim().replace(notInFileNames, "").trim('.', ' ')

/** 用户名单。next 是下一个用户的编号，删掉的编号不再用，新用户才不会碰到以前的东西。 */
@Serializable
private data class UserList(val current: Int, val users: List<User>, val next: Int)

const val MAX_USER_NAME = 12

/** 新头像：不动、换回文字头像，或者换成这张图。 */
sealed interface NewAvatar {
    data object Keep : NewAvatar
    data object Letter : NewAvatar
    class Picture(val bytes: ByteArray) : NewAvatar
}

/** 所有用户，和正在用的那一个。[open] 给一个文件夹和备份子文件夹，打开里面的数据。 */
class Users(private val root: File, private val open: (dir: File, folder: String) -> Store) {
    private val file = File(root, LIST)
    private var saved by mutableStateOf(readList(root) ?: rebuilt())

    /** 同一个人只能有一份 Store：自动备份在后台写完还会改它，两份会互相覆盖。 */
    private val stores = mutableMapOf<Int, Store>()

    val all: List<User> get() = saved.users
    val current: User get() = all.first { it.id == saved.current }
    /** 现在这个用户的昵称；只有一个人用时是 null，界面上就不用写是谁。 */
    val who: String? get() = current.name.takeIf { all.size > 1 }
    val store: Store get() = stores.getOrPut(saved.current) { open(dirOf(root, saved.current), current.folder) }

    fun avatarFile(user: User): File? = user.avatar?.let { File(dirOf(root, user.id), it) }

    fun hasName(name: String, except: Int? = null): Boolean = all.any { it.id != except && it.name.equals(name.trim(), ignoreCase = true) }

    fun switchTo(id: Int): Boolean = id == saved.current || (all.any { it.id == id } && write(saved.copy(current = id)))

    /** 加一个用户，并且换过去。返回 false 表示没存上。 */
    fun add(name: String, avatar: NewAvatar): Boolean {
        val id = saved.next
        val dir = dirOf(root, id).apply { mkdirs() }
        val done = try {
            write(UserList(id, all + User(id, name.trim(), putAvatar(id, avatar), folderFor(name, id)), id + 1))
        } catch (_: IOException) {
            false
        }
        if (!done) dir.deleteRecursively()
        return done
    }

    /** 改昵称和头像。 */
    fun edit(id: Int, name: String, avatar: NewAvatar): Boolean {
        val old = all.first { it.id == id }
        val picture = try {
            if (avatar == NewAvatar.Keep) old.avatar else putAvatar(id, avatar)
        } catch (_: IOException) {
            return false
        }
        if (!write(saved.copy(users = all.map { if (it.id == id) it.copy(name = name.trim(), avatar = picture) else it }))) return false
        if (picture != old.avatar) avatarFile(old)?.delete()
        return true
    }

    /** 删掉这个用户和他的全部数据，换到剩下的第一个。只能删正在用的：删以前要等备份写完，等的时候万一换了人，不能删错。最后一个不能删。 */
    fun delete(id: Int): Boolean {
        val gone = current
        val left = all - gone
        if (gone.id != id || left.isEmpty()) return false
        val store = store
        if (!write(saved.copy(current = left.first().id, users = left))) return false
        // 先停掉再删文件，不然后台备份写完又会存一份回来
        store.close()
        stores -= gone.id
        val dir = dirOf(root, gone.id)
        if (gone.id == FIRST) dir.listFiles().orEmpty().filter { file -> file.isFile && OWN_FILES.any { file.name.startsWith(it) } }.forEach(File::delete)
        else dir.deleteRecursively()
        return true
    }

    private fun putAvatar(id: Int, avatar: NewAvatar): String? {
        val bytes = (avatar as? NewAvatar.Picture)?.bytes ?: return null
        // 每次换个文件名，界面上才不会还显示旧图
        return "avatar-${System.currentTimeMillis()}.jpg".also { File(dirOf(root, id), it).writeSafely(bytes) }
    }

    /** 备份的子文件夹用昵称，手机里翻文件时认得出是谁的；重名就加编号，加完还重再加，两个人的备份不能放到一起。 */
    private fun folderFor(name: String, id: Int): String {
        val plain = name.fileNamePart().ifEmpty { "用户$id" }
        return generateSequence(plain) { "$it$id" }.first { folder -> all.none { it.folder.equals(folder, ignoreCase = true) } }
    }

    private fun write(next: UserList): Boolean {
        try {
            file.writeSafely(next.text())
        } catch (_: IOException) {
            return false
        }
        saved = next
        return true
    }

    /** 第一次用，或者名单坏了：每个人的数据都还在文件夹里，照着重新列一份，昵称要自己再改。 */
    private fun rebuilt(): UserList {
        val broken = file.exists() && file.renameTo(File(root, "users-broken-${System.currentTimeMillis()}.json"))
        val others = File(root, FOLDER).listFiles().orEmpty().mapNotNull { it.name.toIntOrNull() }.sorted()
        val first = listOf(User(FIRST, FIRST_NAME)).filter { others.isEmpty() || File(root, "gymlog.json").exists() }
        val users = first + others.map { User(it, "用户$it", folder = "用户$it") }
        return UserList(users.first().id, users, users.maxOf { it.id } + 1).also { if (broken) runCatching { file.writeSafely(it.text()) } }
    }

    private fun UserList.text() = AppJson.encodeToString(UserList.serializer(), this).toByteArray()

    companion object {
        /** 第一个用户：加这个功能以前的数据就是他的，文件留在原来的位置，不搬。 */
        const val FIRST = 1
        /** 他改昵称以前叫这个。 */
        const val FIRST_NAME = "我"
        private const val LIST = "users.json"
        private const val FOLDER = "users"
        private val OWN_FILES = listOf("gymlog", "avatar-")

        private fun dirOf(root: File, id: Int) = if (id == FIRST) root else File(root, "$FOLDER/$id")

        private fun readList(root: File): UserList? = try {
            File(root, LIST).takeIf { it.exists() }?.let { AppJson.decodeFromString(UserList.serializer(), it.readText()) }
                ?.takeIf { list -> list.users.any { it.id == list.current } && list.users.distinctBy { it.id }.size == list.users.size && list.users.all { it.id < list.next } }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IOException) {
            null
        }

        fun open(context: Context, opened: (Store) -> Unit): Users = Users(context.filesDir) { dir, folder -> Store.open(context, dir, folder).also(opened) }

        /** 只读每个人的数据，不改文件。给后台提醒用。读不出来的跳过。 */
        fun peek(context: Context): List<Pair<User, AppData>> {
            val root = context.filesDir
            return (readList(root)?.users ?: listOf(User(FIRST, FIRST_NAME))).mapNotNull { user -> Store.peek(dirOf(root, user.id))?.let { user to it } }
        }
    }
}
