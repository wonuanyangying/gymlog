# 健身打卡（GymLog）

自用的安卓打卡 app，使用 Kotlin 和 Jetpack Compose，不上架。打卡记录和备份都在手机上。会联网的只有三件事：让 AI 看看我的动作、读体测单、写健身报告，都只连你配置的那台机器。没有配置就不显示这些入口，app 也不会联网。

## 改完代码后装到手机

先把目标设备的序列号放进 `serial`。

```bash
./gradlew --offline testDebugUnitTest assembleRelease && adb -s "$serial" install -r app/build/outputs/apk/release/app-release.apk
```

- 要带 `--offline`：开发用的那台电脑，联网编译会卡在全局 Gradle 配置上。用到的依赖本机都有，离线能编译。在别的电脑上第一次编译，去掉 `--offline`，让它把依赖下下来。
- `local.properties` 里可以写一行 `gymlog.earlierDays=2026-01-05,2026-01-07`：用这个 app 以前就练过的日子，第一次安装时先标在日历上。这个文件不进仓库，没写就不标。
- 签名用本机的 `~/.android/debug.keystore`。换电脑要带上这个文件，否则没法覆盖安装，只能先在 app 里导出备份再重装。
- 装完要在手机上打开一次 app：一加更新 app 时会清掉提醒的闹钟，打开以后才会重新定上。
- 装不上时不要直接卸载，卸载会清掉手机里的打卡记录。
- 测试版包名是 `app.gymlog.debug`，和正式版的数据互不影响。可以指定日期打开：`adb -s "$serial" shell am start -n app.gymlog.debug/app.gymlog.MainActivity --es date 2026-12-29`

## 让 AI 看看我的动作

在本机的 `local.properties` 填好 `gymlog.coach`（自己机器的 HTTPS 地址）、`gymlog.coachToken`（令牌）、`gymlog.coachCert`（叶子证书 DER 的 SHA-256 十六进制指纹，可以带冒号），重新编译。测试版优先读 `gymlog.debug.coach`、`gymlog.debug.coachToken`、`gymlog.debug.coachCert`。三项都有效才显示入口。安装包带有令牌，只给自己用。

打开一个非有氧动作的说明，在标签下面点“让 AI 看看我的动作”。选好视频后可以拖动框挑 12 秒，也可以写一句想问的话。点“发给 AI 看”才发送动作名称、要领、备注和选段的截帧。发送时会把活动范围裁出来，再按画面比例拼成最多六张大图。结论里的小图用相同的范围，点开可看完整原图。原视频留在手机上。点了发送就可以锁屏，或者切去别的 app：通知栏会挂一条“AI 在看你的……”，接着发、接着等，有了结果换成“看完了”；被系统打断的，回来自动接着发，不用再点。机器一次只看一段，前一段没看完，后面的先排队。看完了、没看成，app 开着就会弹一句，今天页最上面也有提醒，点“去看”打开，点“知道了”收起。没看成的，截好的画面在手机里留一天，点“再发一次”就行，不用重新选视频。备份带文字，恢复后仍能读结论。

服务端在 `tools/coach/`，装在自己的 Linux 机器上，由那台机器上登录好的 `agy` 看图；怎么装、接口、额度用完怎么办，见 [tools/coach/README.md](tools/coach/README.md)。

在开发电脑运行 `python3 tools/coach/fake.py`（需要 Python 3 和 `openssl`），把提示文件里的三行复制到 `local.properties`，编译测试版并在安卓模拟器里选一段测试视频。可以用 `--port`、`--token` 改端口和令牌。默认返回正常结论。备注只填“没问题”“看不清”“不是这个动作”“排队”“失败”“很慢”“排满了”或“额度用完”，就能试对应情况。假服务只监听本机，每次启动都会生成新证书。

## 体测报告和 AI 健身报告

在“我的”的“身体”卡片里拍一张或选一张体测单（健身房 InBody 那种纸），点“读数并记下来”，AI 读出数字，自动记好，体重也进体重曲线。单子上的数能互相验算，例如体重等于去脂体重加体脂肪；对不上的、AI 说看不清的标成待核对，核对以前不画进曲线、不进体重记录。改数、改日期、删掉一份，由它记的那条体重跟着变，自己称的不动。照片留在手机上，备份里只有数字。

在“我的”的累计天数卡片里点“AI 健身报告”，可以让 AI 写一份：带上最近五周练了什么、现在的计划、身高体重和腰围、体测数字、吃了哪些补剂、上一份报告定的目标，还有你写的那句话，不带昵称。满四周，或者上一份以后又录了新的体测，今天页会提醒；打开“每 4 周自动出一份”就不用再点。报告不会自己改计划，要改就点“拿这份去调计划”，还是复制粘贴那一套。

## 改计划不用改代码

在 app 的“计划”页里编辑，或者点“导入计划”，把 AI 的整段回复粘贴进去（Markdown 的标题、列表、表格和 JSON 都认）。只有加新功能、加目录里没有的 3D 动作时才需要重新编译。

## 看月报、年报

在“我的”累计天数卡片里点“看月报、年报”，可以翻看练过的日子、记下的时长、练到的部位和有进步的动作。点动作能看自己的记录。安卓 10 及以上可以把整份报告存成一张长图，在相册的“健身打卡”里找。文件按年月命名，其他用户的图会在文件名末尾加上昵称。

上个月练过，换月后“今天”页会提醒一次，过完十二月提醒看年报。看过那份报告或点“不看了”，这条提醒就收起来。

## 代码在哪

`app/src/main/java/app/gymlog/` 下：

- `data/Logic.kt`：训练规则、历史和纪录、计时、时长估算；今天没开表、也没记过时长，打第一个勾（热身也算）后还有动作要做，就自动开始计时。先开跑步机倒计时也会顺带开表。当天的勾全撤了，跑步机倒计时也结束了，就收回自动计时。`data/Store.kt`：读写数据。`data/PlanEdit.kt`：编辑计划。`data/Worked.kt`：练了哪里，只照打了勾的组数算。热身的勾不算；当正式动作记的有氧、拉伸、滚泡沫轴也不算，界面上会说没画上去。动作库里没有的动作，先从 AI 写的说明里认，再看名字像哪个动作；还认不出就明说，“没练到”也改成“可能没练到”。`data/Supplements.kt`：补剂的记录和增删改。`data/Cardio.kt`：跑步机的坡度和速度、有氧倒计时；写在计划备注最前面的“坡度 6%，速度 5 km/h”读进来时会挪到单独两格，界面上才能改，后面的话不动。
- `data/Look.kt` 整理动作结论和发送状态，`data/LookFiles.kt` 管每个用户的截帧，`data/LookFraming.kt` 算活动范围和宫格。`system/LookVideo.kt` 截图，`system/Coach.kt` 连自己的机器，`system/LookWork.kt` 管排队、断了接着发和查询结果，`system/LookService.kt` 让它离开 app 以后也能联网做完，页面在 `ui/LookPages.kt`。体测单和健身报告走的是同一条路：`data/BodyTest.kt` 是单子上的数和验算，`data/Advice.kt` 是健身报告、什么时候该出、发给 AI 的材料，页面在 `ui/BodyTestPages.kt` 和 `ui/AdvicePages.kt`。
- `data/Users.kt`：用户名单和切换。第一个用户的数据就在 `files/gymlog.json`，加这个功能以前就在那里，没有搬；其余的在 `files/users/编号/`。名单是 `files/users.json`，坏了会按文件夹重新列一份。同一个用户在进程里只能有一份 `Store`。
- `data/PlanImport.kt`：导入计划和备份。`data/MarkdownPlan.kt`：把普通 Markdown 认成计划。`data/AiPrompt.kt`：给 AI 的提示词。
- `data/Catalog.kt`：动作库，每个动作的部位、器械、默认组数、次数、重量。`data/Guides*.kt`：每个动作的详细说明和难易（简单、中等、较难）。`data/MoveFilter.kt`：动作库按部位、器械、难易筛选。`data/MoveNames.kt`：动作的别名（中文、英文、缩写），导入计划时靠它认动作。`data/Pinyin.kt`：动作库按拼音排、分字母；加了首字是多音字的动作，要在里面写明念哪个音，`PinyinTest` 会提醒。
- `system/`：训练日提醒（每个用户一个闹钟，通知只占一条，几个人同时要练就写到一起）、组间休息和有氧倒计时（锁屏或切走以后在通知栏和锁屏上接着倒数，到点震动；一加、小米这类手机会把后台 app 整个冻住，要用户在系统的“耗电管理”里允许后台行为才震得了，见 `Background.kt`）、自动备份。
- `ui/`：界面。配色和字体在 `ui/Theme.kt`：四套主题色，每套都有浅色和深色。前三套只有一个主色；“谷歌”按内容分成四色（`Hues`）：蓝是训练和所有按钮，黄是热身和纪录，绿是身体（体重、补剂），红用在常见错误。已练天数的每位数字轮着用蓝、红、绿，休息进度条四色都有。新写界面时按内容取颜色，不要直接用主色。`ThemeTest` 会查每个主题的字看不看得清。3D 里橙红表示发力的肌肉，所以主色避开红橙。`ui/DoneMark.kt` 是打卡的圈，`ui/Calendar.kt` 是日历。`ui/TimerBall.kt` 是离开今天页以后的计时悬浮球，挂在所有页面上面，面板弹出来时让到面板上面；新写面板、确认框用 `Common.kt` 里的 `Sheet`、`Confirm`，直接用 Miuix 的弹窗、或者在页面底部固定一块内容，要加 `Modifier.covering(true)`，球才知道让开。`ui/Body3D.kt` 是播放 3D 动作的渲染器，也能并排画几个人、指定哪几块肌肉亮；`ui/WorkedPage.kt` 是“练了哪里”，“我的”页日历下面的卡片和从小结、日历点进去的那一页是同一块。

其他地方：

- `app/src/main/assets/default_plan.json`：内置计划，和 `plans/优化版计划.json` 是同一份，现在是第五版。第一次打开时使用；更新 app 时，没改过计划的会自动换成它，旧的留着能换回，自己改过或导入过的不动。第五版比第四版只换了热身，所以多做一步：哪天的热身和第四版自带的一字不差，就换成新的，动作改没改过都换，旧热身不另存。`plan_v1.json`、`plan_v2.json`、`plan_v4.json` 是以前的内置计划，用来认出没改过计划的旧数据，不要删（第三版只差热身里的泡沫轴，没单独存；坡度和速度后来从备注挪到单独两格，没算新的一版，旧数据读进来先整理成一样的再比）。再换内置计划时：把现在这份存成 `plan_v5.json`，`Store.BUILT_IN_PLAN` 加 1，在 `upgraded()` 里加一步，`UpgradeTest` 里照着加一条。
- 桌面图标：白底，微笑壶铃，红黄绿蓝绕着走一圈。由 `tools/icon/make.py` 生成，改颜色、改造型都在那里，运行一次就写进 `res/drawable/`。脸要画成白的，不能挖洞：深色模式的启动画面会去掉白底。
- `app/src/main/res/font/`：圆体，汉字来自 975 圆体，数字来自 Google Sans Flex（都是 OFL，许可在 `assets/licenses/`）。只收了常用的 6763 个汉字，生僻字用系统字体。重新生成的办法见 `tools/font/README.md`。
- 自动备份存在手机的“下载/健身打卡备份”，一天一个文件，留最近 30 份。第二个用户起放在里面以昵称命名的子文件夹，加用户时定下来，改昵称不会跟着变。清空、恢复备份、删除用户以前，会先另存一份，存上了才动。
- `app/src/main/assets/body3d/`：3D 人体、212 个动作和小图，由 `tools/body3d/` 生成。`stand.bin` 是“练了哪里”用的站姿，`muscles.json` 是每个动作练哪几块肌肉，都是跟着一起生成的，不要手改。加动作、改姿势、检查姿势标不标准的步骤都在 `tools/body3d/README.md`。人体模型来自 MakeHuman（CC0）。
- `app/src/debug/`：只在测试版里的页面，把 3D 动作挨个放一遍，改完动作后用它检查。
- 底部导航的哑铃图标（`ui/Theme.kt`）和 `design/miuix-preview.html` 里的图标来自 [Google Material Icons](https://github.com/google/material-design-icons)（Apache 2.0）。
- `app/src/miuix/`：界面控件库 [Miuix](https://github.com/compose-miuix-ui/miuix)（Apache 2.0）的源码，只拷了用到的部分。
- `plans/`：最初的计划，想换回去可以在 app 里导入。
