# 琴伴 ViolinMate · 开发 Agent 指南

适用于整个仓库。以下按 **v0.6.5** 的实现编写。版本与依赖以 [app/build.gradle](app/build.gradle) 为准，入口、权限与组件以 [AndroidManifest.xml](app/src/main/AndroidManifest.xml) 为准。行为变化时请同步修订本文件、[用户说明](README.md) 和 [真机验收清单](TESTING.md)。

## 先理解用户在做什么

琴伴面向使用纸质教材、常把手机或平板放在琴架上的小提琴学生。主要流程是 **导入教材 → 校正电子谱 → 标注弓指法 → 听示范或跟练 → 下次继续**。学生可能正双手持琴；应能看清现在练哪一段、下一步做什么、怎样立即停止。

- **本地优先。** 无账号、无网络也要能看谱、编辑、调音、演奏和练习。Nextcloud 是可选备份，不是启动依赖；不需要自建业务后端。
- **谱面优先。** 使用统一的白色谱面、墨绿色主操作和浅绿选中态。「听一句」也用浅色；不要把工具全部堆在主屏，也不要把开始、停止和退出藏到隐式手势里。
- **练习不改谱。** 练习偏好与曲谱属性分开。减速、循环、选段不应改写音符；在编谱和校对中用 `HeaderDialog` 修改调拍号。默认不改实音；仅当用户明确勾选修正时按新调号调整。
- **明确能力边界。** 当前是高音谱表、单声部练习工具。3–10 级是曲库分类，不是内置官方考级教材。识谱提供待校对的候选音，跟练按音高推进，并不评价节奏或给出演奏总分。

## 代码入口与模块边界

只有一个 Gradle 模块 `:app`，包名 `org.violinmate`。下表是**职责划分**，不是独立 Gradle 模块。生产代码在 [Java 源目录](app/src/main/java/org/violinmate)，使用 Java 8 语法、Android 原生 View 与 Canvas；不是 Compose、WebView 或 HTML 应用。以下链接可直接进入源码。

| 任务 | 从哪里读 | 责任与边界 |
|---|---|---|
| 启动、切换模式、返回、权限 | [Main](app/src/main/java/org/violinmate/Main.java) | 唯一启动 Activity。持有曲目 ID、播放会话、选段、工具状态；组织曲库、设置、导入结果与生命周期。 |
| 页面、工具栏、属性、悬浮快改 | [Studio](app/src/main/java/org/violinmate/Studio.java) | `render()` 组装导航、工作区、底栏；`update()` 刷新选音属性和原图定位。复用同一个 `ScoreView`，不要为每个页面另复制曲谱。 |
| 全屏曲库与批量整理 | [CatalogScreen](app/src/main/java/org/violinmate/CatalogScreen.java) · [CatalogActions](app/src/main/java/org/violinmate/CatalogActions.java) | `Main.catalog()` 离开编辑、停音并保存位置。原生 Dialog 的书架/练习/整理共享筛选与选择；宽屏详情和小屏弹窗共用操作。不要把管理控件挤进主谱面。 |
| 教材、练习单、预览 | [CatalogStore](app/src/main/java/org/violinmate/CatalogStore.java) · [CatalogArt](app/src/main/java/org/violinmate/CatalogArt.java) | 操作以不变的曲目 ID 为准；封面用 Canvas，预览只读后台解码，不改变练习页当前谱。复制正式谱与原图，不克隆未完成的草稿。 |
| 音符、节奏、调号、笔迹 | [ScoreData](app/src/main/java/org/violinmate/ScoreData.java) | 时间线与本地编解码；`prepare()` 重算小节、谱位、临时变音和有效连弓。 |
| 点击、拖动、编辑会话、持久化 | [ScoreView](app/src/main/java/org/violinmate/ScoreView.java) | 光标、选段、命中测试、手写、草稿、撤销重做、滚动及缩放。通过这里的编辑 API 修改数据。 |
| 谱面排版、绘制、PDF | [ScorePage](app/src/main/java/org/violinmate/ScorePage.java) | 谱面逻辑坐标、按小节换行、音符与标注绘制、分页导出。改几何布局时同时检查命中、笔迹和 PDF。 |
| 曲库文件、相机、照片 | [LibraryFiles](app/src/main/java/org/violinmate/LibraryFiles.java) · [Capture](app/src/main/java/org/violinmate/Capture.java) · [Photo](app/src/main/java/org/violinmate/Photo.java) | 系统文件选择器、相机授权、采样与方向校正、多页入库、追加和导出。`Capture` 只授予临时相机输出 URI，不暴露曲库目录。 |
| 识谱与原图对照 | [Scan](app/src/main/java/org/violinmate/Scan.java) · [StaffReader](app/src/main/java/org/violinmate/StaffReader.java) · [ProofView](app/src/main/java/org/violinmate/ProofView.java) | 位图降采样与灰度化、倾角修正、局部谱线拟合、符干/符头和节奏估计；原图异步读取、按索引高亮、平移缩放与复位。不应把识别不确定的结果当成完整复刻。 |
| 乐谱交换 | [MusicXml](app/src/main/java/org/violinmate/MusicXml.java) | MusicXML / MXL 导入、MusicXML 导出；首分谱首声部，复杂内容会简化。与本地存档格式分离。 |
| 示范、节拍器、试听 | [Player](app/src/main/java/org/violinmate/Player.java) · [Playback](app/src/main/java/org/violinmate/Playback.java) · [SampleBank](app/src/main/java/org/violinmate/SampleBank.java) | 依次负责工作线程与 `AudioTrack`、PCM 时间线与光标提示、采样加载和音高转换。音源与许可见 [SAMPLES.md](SAMPLES.md)。 |
| 收音、跟练、调音 | [Listener](app/src/main/java/org/violinmate/Listener.java) · [Practice](app/src/main/java/org/violinmate/Practice.java) · [TunerDialog](app/src/main/java/org/violinmate/TunerDialog.java) · [TunerView](app/src/main/java/org/violinmate/TunerView.java) | 分别处理麦克风/YIN、持续音高判定、调音器收放音互斥、刻度与反馈。调音和跟练的阈值不同。 |
| 语言与应用更新 | [Lang](app/src/main/java/org/violinmate/Lang.java) · [Updates](app/src/main/java/org/violinmate/Updates.java) | 应用内中英文选择、预设名称映射；用户主动检查 GitHub 最新正式版，交浏览器下载，不静默安装。 |
| Nextcloud 设置与通信 | [CloudDialog](app/src/main/java/org/violinmate/CloudDialog.java) · [CloudAccount](app/src/main/java/org/violinmate/CloudAccount.java) · [Nextcloud](app/src/main/java/org/violinmate/Nextcloud.java) | 分别负责表单/版本预览/确认、账号验证与密钥库、OkHttp WebDAV 请求及响应解析。 |
| 备份任务与恢复 | [CloudSync](app/src/main/java/org/violinmate/CloudSync.java) · [BackupJob](app/src/main/java/org/violinmate/BackupJob.java) · [LibraryArchive](app/src/main/java/org/violinmate/LibraryArchive.java) | 变更监听与串行执行、Android `JobScheduler` 联网重试、归档校验/去重/合并/失败恢复。 |

## 交互状态与不变量

`Main.screen` 表示工作区；`running`、`mode`、`echo` 等表示音频阶段，`quick`、`writing`、`fold`、`full` 是附加状态。**进入听一句页面不等于开始录音。** 新增入口应复用 `navigate()`、`prepare()`、`stop()`、`finishEdit()` 等路径，不要只改标签颜色或直接隐藏视图。

| 工作区 | 用户动作 | 开发时必须保留 |
|---|---|---|
| 练习 `PRACTICE` | 单击定位、滑动翻谱、示范、跟练、选段 | 普通拖动不改音。长按符头或点「快改」才开启就近工具栏；点空白或完成提交快改。全屏只读，有明确退出键。 |
| 听一句 `PHRASE` | 选乐句、上/下一句，点底部按钮先听后模仿 | `focus()` 只改变排版范围，保留原曲绝对索引。播放结束后留消音间隔再收音；停止、切换和后台都要作废旧回调。 |
| 编谱 `EDIT` | 连续选音、上下拖动、弓法指法、时值、增删、手写 | 拖动按当前调号逐谱位改变，± 按钮微调半音。松手只产生一步修改。单指写、双指翻谱，写字时不改音高。离开有修改的会话时允许保存、放弃或继续。 |
| 校对 `PROOF` | 看原图与当前小节、修音、换页、逐节确认 | 使用真实入库照片。缺原图时引导导入或追加；缺锚点时允许人工浏览。不要假定每次识谱都能准确定位。 |

- `Studio` 依据可用窗口宽高布局：宽度 ≥700 dp 用侧栏，否则属性面板在底部；高度 ≤520 dp 走短屏布局，宽度 <390 dp 有紧凑文案。属性栏可折叠。**与谱面缩放不是同一判断**：`ScoreView.onMeasure()` 在 `smallestScreenWidthDp ≥ 600` 时限制五线谱第一线到第五线最高 **50 dp**。大屏多排音符，不无限放大；保留手机横屏比例。`display.scoreSpacing` 是本机的自动/宽松/紧凑/密集档位。`ScoreView.layoutScore` 使用实际可用宽度和 density，`ScorePage` 按每音占位分行，绘制、光标、触控和批注共享坐标。PDF 和缩略图使用独立固定排版，不写曲谱或云备份。
- 播放、跟练时「停止」保持可见；返回先处理进行中的交互。旋转恢复曲目、光标、选段和工作区，不自动恢复播放或开麦。`onPause()` 停音、关调音器、安排待同步任务，不能把旋转当成放弃编辑。`onDestroy()` 注销监听并释放原图资源。
- 新增文案使用 `Lang.tr("中文", "English")`，包括弹窗、错误、无障碍提示和窄屏按钮。应用名另见 [默认资源](app/src/main/res/values/strings.xml) 和 [中文资源](app/src/main/res/values-zh/strings.xml)。系统中文走中文，其余默认英文；手动选择后重建 Activity。区分 `displayTitle()` 与 `rawTitle()`，不要把翻译写回用户曲名、文件名或协议字段。

## 数据如何流动

### 曲谱、编辑与原图

1. `Main.open(id)` → `ScoreView.load()` → `ScoreData.decode()/prepare()` → `ScorePage.layout()/draw()`。**音符、小节、照片页索引从 0 开始，选段两端均包含**；向用户显示时再加 1。音符索引包含休止，不等于小节号、屏幕行号或原图符头号。
2. `notes()` 给播放端 `[pitch, ticks]`；`fullNotes()` 的每行是 `[pitch, ticks, bow, finger, slur, position, region]`。`pitch` 为 MIDI，0 为休止；四分音符 12 ticks，全音符 48 ticks；下弓 1、上弓 -1、未设 0；指法 -1 未设，0 为空弦。`slur` 表示连接下一音。**这七列不是完整存档**，本地还保留休止还原音、照片页/符头锚点和笔迹。
3. `beginSession()` 使用正式谱为基线，只恢复基线相符的草稿。修改经 `commit()/changed()` 更新派生状态、历史和持久化。`endSession(true)` 提交；`false` 恢复原谱。撤销最多 40 步，跨重建保留的历史有体积预算。不要绕过会话直接写正式谱。
4. 照片经 `LibraryFiles → Photo → Scan` 转为候选音；一次最多 12 页，单曲最多 4096 个位置。用 `ProofView.decode()` 解码将入库的 JPEG，`StaffReader` 估计连梁、附点及部分休止；三连音等复杂节奏、弓指法仍需人工校对。`SignatureReader` 在纠偏坐标读取数字拍号、调号和临时记号，`PrintedHeading` 仅建议印刷序号和有限速度词。`Scan.Head.pitch` 是自然音，`fifths` 及 `accidental` 的 99 表示未知或未标注；选区经 `Scan.applyKey` 转为实际 MIDI 后再入库，不能重复套调号。单张图可按谱头分曲，续页保留现有调拍号。`Scan.suggestedLine()` 在首次导入的首页按谱距变化建议起始行，其余页默认从第一行开始。多图由 `Pages.firstPage/lastPage` 和各 `Sheet.from/to` 指定闭区间。预览、统计、谱头和保存必须使用同一选区；仅入库区间内原图，按相对页号加已有页数重建照片锚点，页内符头序号仍按整页。`ScoreView.importPhotoNotes()` 接收 `[pitch,ticks,photo,source,boundary,join]`（末两项可缺省），其中 `source` 是整页识别序号而非选区内偏移。`Studio.locate()` 优先按音符锚点定位，再用页级元数据回退。新增、删除、撤销都要检查原图与笔迹锚点。笔迹按音符及谱面相对坐标记录，不是屏幕像素。
5. `MusicXML` 不保存手写，PDF 保留渲染后的批注但不含教材照片；二者都不能替代完整备份。

| 存储位置 | 内容与兼容性 |
|---|---|
| `SharedPreferences: library` | 曲库 `name:<id>`、`grade:<id>`、`photos:<id>`、`pageStart:<id>:<页>`、`pageSize:<id>:<页>`，以及 `last`、速度、音色、参考音等。预置 ID 为 `scale`、`rieding`、`study03`，升级时不要覆盖用户修改。 |
| `violin_score_v1` / `violin_score_drafts_v1` | 按曲目 ID 分别存正式谱和草稿。偏好文件名中的 `v1` 不等于谱面 JSON 版本；当前为 `v:2`，仍需读取旧数组格式。 |
| `filesDir` / `cacheDir` | 入库原图为 `<id>.jpg`、`<id>-1.jpg` 等；相机临时文件和临时 ZIP 不是曲库。 |
| `display` / `vm_backup_state_v1` | 设备语言和同步状态，均不属于用户曲谱。账号记录在 `noBackupFilesDir`，由 Android Keystore 的 AES-GCM 密钥保护，不随曲库上传。 |

`library` 另有 `catalogBooks`、`catalogLists` 两个名称 StringSet 和 `catalog:<id>` 扁平 JSON（`book/lists/fav/trash/state/src/number/page/composer/tags/kind/op/tempo`）。一个曲目只属一本教材、可加入多张练习单；默认单内部键 `@default`。旧库缺字段时按需读取，不在启动时改写所有曲谱。回收站是可逆状态，不移除 name/原图，`seed()` 不会复活被移除的示例；曲库全空允许 `Main.id == null`。进度、最近时间与界面状态用设备独立的 `catalog_device`，不能单独触发云上传。`LibraryArchive` 无目录数据时仍可写 `library.v1`，有目录时使用 `library.v2`。两个版本均可读。元数据由严格白名单验证，新增字段必须同步更新归档与测试；恢复已存在的曲谱时本机已有元数据优先，不能因远端 trash 隐藏本机曲目。

`ScoreData.Note` 的本地 JSON 可选第 11 和 12 列分别为音前小节线和连向下一音的符梁（1 强制、-1 禁止、0 自动），没有照片时用 -1 占位两个照片列。`Rhythm` 统一小节与节拍分组，`prepare()` 派生 `bar` 和 `beamNext`。符梁不是连弓。`ScoreView.writeXml` 使用现有小节/连梁，导入用 `replace(song)` 保留独立的标记数组。曲库窗口与主窗口共用 `Main.immersive`；显示重名标识不得写入标题或用于查找。

新增音符字段时，逐项核对：默认值和旧数据迁移 → `row()` 与本地编解码 → 编辑、撤销与草稿 → 绘制、试听、PDF → MusicXML 是否可表达 → `LibraryArchive` 校验和往返测试。不要原地改变已有列的含义。

### 音频与生命周期

- `Player` 在主线程接收命令，工作线程通过 `Playback` 生成 44.1 kHz PCM，音乐、节拍、预备拍和光标共用时间线。保留 `Main.session`、播放器工作线程身份、`ScoreView.generation()` 的过期检查，避免停止后旧回调推进新曲。
- `Listener` 使用 `AudioRecord` 单声道 PCM，回主线程报告 Hz；`0` 是无有效音高，`-1` 是错误。收音会话使用代次隔离。麦克风只做实时本机分析，**不保存、不上传、不导入录音文件**。
- `Practice.accept()` 以目标 ±25 音分持续约 180 ms 为通过条件；同音重复要重新起音，休止由跟练流程跳过。调音器则自动选择最近空弦 G3/D4/A4/E5 或手动锁弦。A4 为 440–443 Hz，显示 ±15 音分，中间 **±5 音分为绿色区，占宽度 1/3**，±1 提示中心。超界仍显示实测偏差。播放标准音暂停测音，仅在之前已开启收音时恢复。

### Nextcloud：本机自动上传，用户主动合并恢复

- 未配置账号不调度云备份。连接后尝试首次快照；监听曲库、正谱、草稿，单独切换 `last` 不触发上传。后台任务要求联网，失败退避重试。`CloudSync.io` 串行执行；打包前后比较 `revision()`，上传中再次修改仍应保留待同步状态。不要在 UI 线程打包或请求网络。
- 使用站点根地址、用户 ID、应用密码。HTTPS 正常校验证书；兼容显式输入的 HTTP，**确认明文风险之前不能发送凭据**。清单允许明文不代表其他服务可自动降级。禁止跟随重定向、信任任意证书、在日志或测试夹具留下真实凭据。
- `Nextcloud` 在 `/remote.php/dav/files/<编码后的用户 ID>/ViolinMate/` 通过 `PROPFIND`、`MKCOL` 检查/建目录，临时 `PUT` 后 `MOVE` 发布，禁止覆盖。只接受匹配本站、目录和命名规则的快照。只清理本安装记录的成功自动备份，保留最近 5 份；不从远端列表推断删除对象，手动备份和其他设备版本不清理。
- ZIP 是服务器可读的全量快照，不是端到端加密或实时双向同步。`LibraryArchive.write()` 只打包已登记曲目、关联照片、草稿和白名单偏好。新增需要同步的存储项时检查监听、版本判断、打包、校验和恢复五处。
- 恢复顺序：下载 → `inspect()` → 用户确认 → `restore()` 再校验 → 合并。同 ID 相同内容跳过，重名 UUID 即使同内容也独立；冲突按原 ID 和内容派生副本 ID，本机已有设置优先。先写新增文件与谱面，最后发布曲库索引；保留恢复日志、失败回滚和中断回收。不能直接解压到用户目录或先清空本地库。保留大小、路径和完整性检查，限制见 [README](README.md)。

## 改动后如何验证

从仓库根目录执行。JDK 17，Android SDK 35，最低 API 26，目标 API 35。以下两条构建路径覆盖的测试不同：

```sh
# Gradle：构建调试包，运行 ui-tests/ 中的 JUnit 和 Robolectric 测试
./gradlew :app:assembleDebug :app:testDebugUnitTest
# 示例：只运行一个测试类
./gradlew :app:testDebugUnitTest --tests 'org.violinmate.EditSessionTest'

# Linux 独立路径：先设置 JAVA_HOME 和 ANDROID_HOME，再运行 tests/ 的五组主机测试并打包
./build-local.sh
```

[独立脚本](build-local.sh) 默认使用 Build Tools 35.0.0，可用 `BUILD_TOOLS`、`ANDROID_JAR` 覆盖。它通过 [webdav-deps.sh](webdav-deps.sh) 下载并校验 OkHttp/Okio，产出 `build/ViolinMate.apk`，**不运行** `ui-tests/`。改依赖、SDK、源码目录或资源用法时同时检查两条路径；独立脚本直接 `javac` 编译，不要假定 Gradle 生成的类可用。

| 改动 | 优先回归（类名对应 [ui-tests](ui-tests) 或 [tests](tests) 下的文件） |
|---|---|
| 启动、导航、尺寸、语言 | `ActivityTest`、`ScoreSpacingTest`、`StudioTest`、`BilingualStudioTest`、`BilingualExtrasTest`；检查中英文窄屏、手机横屏和 13 英寸级平板。 |
| 书架、练习单、整理、续练 | `CatalogScreenTest`、`CatalogArtTest`、`ResumeCatalogTest`、`LibraryArchiveTest`；测试空库恢复、跨教材移动、合并去重和旋转。 |
| 编辑、拖动、升级 | `DragTest`、`EditSessionTest`、`ScoreViewTest`、`UpgradeTest`；检查误触、旋转、撤销、放弃和重开。 |
| 照片、文件、排谱 | `StaffReaderTest`、`BarReaderTest`、`RhythmTest`、`BeamLayoutTest`、`HeaderDialogTest`、`SignatureReaderTest`、`DocumentsTest`、`ProofViewTest`、`RecognitionTest`、`SheetTest`、`MusicXmlTest`。用 [16 音照片](samples/Etude.png) 和 [四小节 MusicXML](samples/Study.musicxml) 验证。 |
| 音频、跟练、调音器 | `PlayerCallbackTest`、`TunerTest`、`PlayerTest`、`PracticeTest`；真机另测延迟、回声、拒绝授权和切后台。 |
| 云端与更新 | `CloudSyncTest`、`LibraryArchiveTest`、`NextcloudTest`、`UpdatesTest`；检查无账号、HTTP 取消、HTTPS、断网恢复、重复导入和冲突。模拟 WebDAV 不代表真实服务器或设备密钥库已验证。 |

## 提交和发布约定

1. 开始先看 `git status -sb`。只暂存本任务文件，检查 `git diff --cached --check` 和暂存清单。不要提交构建目录、密钥、凭据、用户教材、备份包或无关设计原型。不要把某台机器的绝对路径或未跟踪的辅助脚本写成项目依赖。
2. 修改功能要补相关回归测试。交付时区分已运行的测试、模拟环境与待真机验证项。仅改文档时检查链接、命令和代码约定，无需为此改版本或构建 APK。
3. **提交源码不等于发布。** 仅在明确要求发布时打标签或创建 Release。升级必须沿用 `org.violinmate` 和既有签名，提高 `versionCode`，同步 `versionName`。独立脚本缺少本地签名文件时会新建调试密钥；发布前必须核对证书，不能假设新环境生成的包可覆盖安装。
4. `Updates` 读取 `cnwuzhh/ViolinMate` 的 GitHub `releases/latest`，按三段数字版本比较。正式标签使用 `vX.Y.Z`，上传完成的资产必须名为 `ViolinMate.apk` 才能直接下载。发布时附校验值、示例和验收单；核对 latest、公开下载包与本地已验证包一致。不要建议用户为解决签名冲突而卸载应用。
