# Miuix 源码（部分）

- 来源：https://github.com/compose-miuix-ui/miuix ，版本 0.8.8（Maven `top.yukonga.miuix.kmp:miuix-android:0.8.8` 的源码包），Apache 2.0，全文见 `LICENSE`。
- 为什么放源码：写的时候那台电脑下载不了依赖，只能用本机已缓存的库（Compose 1.9、activity-compose 1.11.0），而 0.8.8 的成品包要求 Compose 1.10、navigationevent 等。所以把用得到的文件放进来和 app 一起编译。
- 以后能下载依赖了，把整个 `src/miuix` 删掉，去掉 `build.gradle.kts` 里的 `srcDir` 那一行，换成正式依赖即可，业务代码的 import 不用动。换之前先看下面“行为和原版不同”，这几处要另外补上。

包名、目录、版权头都和原版一致，没有保留的替身。改过的地方在代码里用“改动：”开头的注释标出。

## 带了哪些

- `theme`：MiuixTheme、Colors、TextStyles、ContentColor、DismissState、SmoothRounding
- `basic`：Button、Card、Checkbox、Divider、Dropdown、Icon、IconButton、ListPopup、NavigationBar、ProgressIndicator、Scaffold、Slider、Surface、Switch、Text、TextField
- `extra`：WindowBottomSheet、WindowDialog、WindowListPopup，以及它们各自的 Layout
- `anim`、`icon`、`interfaces`、`utils`：上面这些控件依赖的部分

## 行为和原版不同

| 文件 | 改动 | 原因 |
| --- | --- | --- |
| `theme/MiuixTheme.kt` | 多提供一个 `LocalContentColor`（onSurface） | 原版只有 Scaffold、Surface、Card 会提供。二级页面和弹层里没指定颜色的文字会变成黑色，深色模式看不见 |
| `extra/BottomSheetContentLayout.kt` | 面板内容底部加导航栏边距 | 原版要调用方自己留，不留的话最下面的按钮会被手势条盖住 |
| `basic/NavigationBar.kt` | 每一项的高度从固定 64dp 改成最小 64dp | 系统字体放大时文字会被裁掉 |
| `utils/Utils.kt` | 弹窗窗口的系统栏图标深浅跟随 Activity | 弹窗是单独的窗口，不会自动沿用 Activity 的设置（按代码推断，没有真机对比过） |
| `extra/*Layout.kt` | 返回手势用 `BackHandler` | 没有 navigationevent 库。返回键照样能关，只是没有跟手的预览动画 |
| `theme/SmoothRounding.kt` | 一律用 `RoundedCornerShape` / `CircleShape` | 没有 `com.kyant.shapes` 库。圆角大小不变，只是没有平滑过渡 |

## 为了能编译做的改动，行为不变

- `utils/Utils.kt`：expect/actual 合并成普通安卓实现，去掉只有 SearchBar 用的 `hasFocusReassignBug`。
- `containerDpSize` 是 Compose 1.10 的接口，换成 `containerSize`：`extra/BottomSheetContentLayout.kt`、`extra/DialogContentLayout.kt`、`utils/Overscroll.kt`、`utils/OverscrollFactory.kt`。
- `theme/MiuixTheme.kt`、`basic/Switch.kt`：去掉 Monet 动态取色（ThemeController 等），没有 material-color-utilities 库，app 也用固定配色。
- `basic/Scaffold.kt`、`theme/DismissState.kt`：去掉 `Super*` 系列弹层的宿主和引用，app 只用 `Window*` 系列。
- `utils/Overscroll.kt`、`utils/OverscrollFactory.kt`：去掉和下拉刷新联动的分支，没带下拉刷新。
- `basic/NavigationBar.kt`：去掉 FloatingNavigationBar。

其余文件和原版逐字一致。
