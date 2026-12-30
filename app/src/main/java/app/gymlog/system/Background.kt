package app.gymlog.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import app.gymlog.BuildConfig

/**
 * 这些牌子的手机，离开 app 几秒就把它整个冻住：前台服务停在原地，闹钟推迟三天，休息到点不震，训练日提醒也发不出来。
 * 一加 PKR110（安卓 16）上量过：锁屏 8 秒、回桌面 6 秒就冻，换成闹钟时钟、过了系统的“始终在后台运行？”授权框都没用，
 * 只有用户在系统的“耗电管理”里选“完全允许后台行为”才行，选了以后两种情况 30 秒都没再冻。
 */
private val FREEZERS = setOf("oneplus", "oppo", "realme", "xiaomi", "vivo", "huawei", "honor")

/** 测试版可以假装是别的牌子：adb shell settings put global gymlog_maker oneplus */
private val Context.maker get() = ((if (BuildConfig.DEBUG) Settings.Global.getString(contentResolver, "gymlog_maker") else null) ?: Build.MANUFACTURER).lowercase()

/** 跟着手机走，不跟着用户和备份走。 */
internal val Context.phone get() = getSharedPreferences("phone", Context.MODE_PRIVATE)

/** 离开 app 以后，上一次到点准不准。还没试过是 null。 */
var Context.backgroundWorks: Boolean?
    get() = if ("backgroundWorks" in phone) phone.getBoolean("backgroundWorks", false) else null
    set(value) = phone.edit().putBoolean("backgroundWorks", value!!).apply()

/** 选了“完全允许后台行为”，系统就把这个 app 放进电池白名单。 */
private val Context.allowed get() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

/** 离开以后多半会被冻住：还没允许后台运行，而且试过没准时，或者是那些牌子、还没试过。 */
fun Context.getsFrozen() = !allowed && !(backgroundWorks ?: (maker !in FREEZERS))

/**
 * 更新 app、重启手机以后，这些牌子会清掉闹钟，又把“更新完了”“开机了”的通知拦下来，不打开 app 就没法重新定提醒。
 * 更新这一条在一加 PKR110 上量过；重启走的是同一种通知，没单独试。
 */
fun Context.losesAlarms() = maker in FREEZERS

/** 到系统设置里点哪里。 */
fun Context.backgroundTip() =
    if (maker in setOf("oneplus", "oppo", "realme")) "点“耗电管理”，选“完全允许后台行为”" else "找到电池或省电的设置，允许它在后台运行"

/** 打开系统里这个 app 的设置页。 */
fun Context.openAppSettings() {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    RestService.wasFrozen = false
}

/** 提过一次要不要允许后台运行，就不再主动提。 */
var Context.askedBackground: Boolean
    get() = phone.getBoolean("askedBackground", false)
    set(value) = phone.edit().putBoolean("askedBackground", value).apply()
