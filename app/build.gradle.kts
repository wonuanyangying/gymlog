import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/** 只在这台电脑上有的设置，不进仓库。 */
val local = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asBytes.orNull?.inputStream()?.use(::load)
}

/** 用方法调用初始化，Kotlin 和 Java 才会读字段，换设置后不会沿用抄进调用类的旧值。 */
fun runtimeString(value: String): String {
    val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "\\r").replace("\n", "\\n")
    return "String.valueOf(\"$escaped\")"
}

fun coachSetting(key: String, debug: Boolean): String {
    val base = local.getProperty("gymlog.$key", "")
    val value = if (debug) local.getProperty("gymlog.debug.$key", base) else base
    return runtimeString(value.trim())
}

android {
    namespace = "app.gymlog"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.gymlog"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        // 用这个 app 以前就练过的日子，例如 gymlog.earlierDays=2026-01-05,2026-01-07，第一次安装时先标在日历上。没写就不标
        buildConfigField("String", "EARLIER_DAYS", runtimeString(local.getProperty("gymlog.earlierDays", "")))
    }

    buildTypes {
        all {
            buildConfigField("String", "COACH", coachSetting("coach", name == "debug"))
            buildConfigField("String", "COACH_TOKEN", coachSetting("coachToken", name == "debug"))
            buildConfigField("String", "COACH_CERT", coachSetting("coachCert", name == "debug"))
        }
        // 测试版单独一个包名，和手机上的正式版互不影响
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // 只给自己用，不上架，用本机的调试签名即可
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    // 单元测试直接读 app 内置的计划文件
    sourceSets["test"].resources.srcDir("src/main/assets")
    // 控件库 Miuix 0.8.8 的源码（Apache 2.0）：https://github.com/compose-miuix-ui/miuix
    sourceSets["main"].java.srcDir("src/miuix/java")
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
