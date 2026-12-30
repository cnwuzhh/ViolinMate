# 琴伴 ViolinMate · Android 0.6.5

面向使用纸质教材的小提琴学生。Android 8.0+，本机运行；无需账号或自建后端，练琴和识谱可离线使用。当前是单声部练习工具，不是专业排谱或考级评分软件。

## 安装与更新

[下载最新 APK](https://github.com/cnwuzhh/ViolinMate/releases/latest/download/ViolinMate.apk) · [版本记录](https://github.com/cnwuzhh/ViolinMate/releases)

在「更多」中点「检查更新」；0.3.1 需要先点空白处，0.1.1–0.3.0 使用顶部工具栏。仅在主动检查更新时请求 GitHub。未连接 Nextcloud 时资料只存本机。开启同步后会向你指定的服务器上传曲库与原图，不包含麦克风录音。发现新版后由用户选择在浏览器下载并确认安装，无后台安装。0.1.0 用户需手动下载一次。若系统提示签名冲突，请勿直接卸载，避免丢失本地曲库。

## 曲库 / Library

点击琴谱左上角「曲库」，打开独立全屏曲库。顶部在**书架、练习、整理**之间切换，返回时不会把管理工具留在练琴页。三个视图共享数据，原型里的演示教材、成绩和乐谱不会自动写入你的设备。

- **书架**：新建教材，点封面进入目录，长按封面或点目录的「⋯」管理教材。未分组的旧曲谱保留在「未归类」。打开教材后点「＋」新建或导入，保存时默认选中该教材。每首曲谱只归一本教材，可按教材序号排序。
- **练习**：从上次保存的音符继续。将不同教材的曲目加入一张或多张练习单，移出练习单不删除原谱。曲目可单独设定 30–240 BPM，留空沿用全局速度。练习状态由用户标记，不是自动评分。
- **整理**：平板右侧显示详情；手机点曲目或「⋯」查看。在详情中修改曲名、教材序号、页码、级别、作曲家、作品编号、类型、技巧标签和状态，查看谱面、拍号与小节数。可复制已保存曲谱（含原图和标注，不含草稿），或前往续页、导出。长按曲目或点「多选」进行批量操作。
- **分类与查找**：按曲名、教材、作曲家、标签搜索，按级别、状态、来源筛选。窄屏可左右滑动分类栏、书架和批量操作栏。拍照导入的曲目先归入「待校对」，在校对页面点「完成」后转为「练习中」。
- **回收站**：暂存移除的曲谱、原图、草稿和笔迹，不自动清空。可恢复，不是释放空间。解散教材可以只移除分组，也可把其中曲谱一起移至回收站。曲库为空时仍能打开曲库恢复曲谱或导入新谱。

**升级提示**：可从 0.5.1 或 0.6.0 测试包直接覆盖安装，无需卸载。旧曲目的级别和原始内容保留；旧版未记录的教材、来源、练习进度不会凭空推断。测试识谱改进时请把原始照片作为新曲重新导入，不要覆盖旧谱。新版能恢复旧备份；**含曲库分类信息的新版备份需要新版 App**，请先升级其他设备再恢复。

**English:** Open Library → Books, Practice or Manage. Long-press to organize multiple scores. Books group scores; practice lists reference them. Trash is reversible. Scores and annotations stay local unless you enable backup. Update all devices before restoring new-format library backups.

## 语言与 Nextcloud / Language & backup

- **更多 → 语言 / Language**：默认跟随系统（中文或英文），也可指定简体中文、English。自建曲名、导出文件名和乐谱内容不翻译。
- **更多或曲库 → Nextcloud 同步**：默认仅本地，不会读取手机上其他 App 的账号。填写最终 HTTPS 或 HTTP 站点根地址（如 `https://example.org/nextcloud`，不是文件分享或 WebDAV 地址）、用户 ID 和在 Nextcloud 网页「个人设置 → 安全」创建的应用密码。账号在本机由 Android Keystore 加密保护；HTTP 需要确认明文传输风险（包括应用密码和自动备份），仅建议用于可信内网，如 `http://192.168.1.10:8080/nextcloud`。HTTPS 仍校验证书，不跟随重定向或自动降级。
- 连接后立即尝试备份。以后随更改由 Android 在有网络时自动运行，系统省电或后台限制可能延迟；可用「立即备份」手动触发。断开账号保留本机与云端资料。自动备份可使用移动数据，**每次上传整个曲库**。
- 云端 `/ViolinMate/` 是普通 ZIP 快照，不是端到端加密；使用可信服务器。每次安装独立保留最近 5 份成功的自动快照，手动备份和其他设备的快照不自动清理。备份包括曲库内的电子谱、弓指法、笔迹、草稿、教材照片、页码、练习偏好、教材、练习单成员、收藏、回收站状态和曲目资料；最近打开时间、续练位置及界面选择仅保留在本机。不备份录音、密码、导入前的外部文件或设备语言。
- **从 Nextcloud 恢复**：选版本，看日期、曲谱和图片数量，再合并。内容相同的跳过，冲突保留副本；本机设置优先。这是本机自动上传、按需拉取的版本备份，不是多设备实时双向编辑。只导入可信备份，确保设备有足够空间。单张图上限 16 MiB、原图共 512 MiB、谱与草稿等索引 12 MiB，最多 4096 首、8192 页。超限将报错，不做部分备份。

**English**: More → Language switches between System, Chinese and English. More or Library → Nextcloud sync connects to your HTTPS or HTTP site with a user ID and app password. HTTP transfers credentials and data unencrypted; use only on a trusted network. Your library stays local. Automatic snapshots use `/ViolinMate/` on your server; to transfer scores, choose **Restore from Nextcloud** and confirm the merge. Archives are readable by the server. This is not real-time collaboration.

## 调整每行的小节数

进入「更多 → 练习设置 → 排谱密度」，选择后查看当前曲谱首行的预计小节数，点「应用」。默认为**自动**，按谱面的实际可用宽度、屏幕像素密度、音符和标记分行。**宽松**保留较宽的点选和批注空间；**紧凑**和**密集**适合平板连续读谱。优先保持完整小节，过长时优先在符梁组之间换行。带临时升降、附点或复杂标注的行可能少放几小节。

偏好只保存在当前设备上，不改变音乐小节、练习选段、音高、时值或 PDF。English: More → Practice settings → Score spacing → Auto, Roomy, Compact or Dense.

## 多张照片指定导入范围

「导入照片（可多选）」和「追加教材页 → 从相册选择」均可按本次照片顺序指定起始页、起始行、结束页和结束行，首尾行均包含。页码从 1 开始，按系统选择器返回的照片顺序编号，不是纸面印刷页码；行号按每页检测到的五线谱行编号。

例如从第 2 页第 6 行至第 4 页第 3 行：取第 2 页第 6 行到页末、第 3 页全部、第 4 页前 3 行。翻页后可用「本页从 / 本页至」微调。只保存范围内的原图，首尾页仍保留完整照片供校对。「只加原图」也按选定的页范围保存。未检测到谱行的页可作为原图保留。

## 从一页照片中选择曲目

单张照片里有多首曲子时，导入窗口会根据重新出现的拍号等谱头信息建议分段。点「本页选曲」选择一首，检查绿色选区、曲名、拍号和调号，必要时手动改起止谱行或调拍号。每次保存一首；要保存同页另一首，再导入原图选择另一段。不需要先裁图。已有旧谱不会被重新识别。

- 能读出时会建议印刷编号和常见速度术语（例如 Moderato），不是任意标题的文字识别，也不据此猜测 BPM。
- 调号会影响实际音高，例如一个升号时各八度的 F 演奏为 F♯。临时记号按当前小节、同一八度生效。拍号决定小节长度。请在保存前校正；编谱中更改调号不自动移调。
- 没读出的项目标为「未识别」，临时建议值仅供确认。跨曲段、调拍号冲突时建议分次导入；续页保留现有曲谱的调拍号。一首曲谱只存一套拍号和调号。

## 修正谱头、符梁和小节线

1. 在「编谱」或「校对」中选中音符，点底栏「谱头」。修改全曲拍号或调号，默认保留实际音高。若照片漏识调号，可勾选「按新调号修正音高」；这与全曲移调不同。曲名和教材编号在曲库的「编辑曲目信息」修改。
2. 只修一处：选中小节首音，在「当前音前的小节线」选择添加、去掉或恢复自动；选中同小节内可连接的两个短音中的前一个，修改「与下一音的符梁」。多项修改点一次应用，可整步撤销。符梁不等于连弓，后者用弧线表示。
3. 整曲拍号识别错且需重新分小节时，可勾选「按拍号重排全曲小节线」，会清除原图和手动小节线。默认优先保留原图分界，缺线时按时值推算。屏幕换行不是新小节。旧曲谱缺少原图分组时自动按节拍连梁，要重新识别原图请另建导入。
4. 练习页和曲库都使用沉浸式全屏。允许重名曲谱；仅在重名时显示短标识帮助区分，标识不写入曲名。收藏、编辑、备份与恢复按内部 ID 区分，复制同名曲谱也不会覆盖原件。

## v0.6.5 快速试用

[真机验收清单](TESTING.md) · [测试照片](samples/Etude.png) · [换弦小练习 MusicXML](samples/Study.musicxml) · [采样来源与许可](SAMPLES.md)

顶部是「练习、听一句、编谱、校对」，右侧是调音和更多。练习时点音定位，滑动翻谱，播放和跟练时「停止」始终可见。平板上五线谱从第一线到第五线最高 50 dp。全屏只读，点空白或「退出全屏」返回。

1. **打开示例**：「曲库 → 换弦小练习」。四小节包括弓法、指法、休止、三连音及附点。3–10 级用于自定义分类，不代表内置官方考级曲库。
2. **示范**：点音色切换小提琴 / 钢琴（27 个离线实录样本）。BPM 设置速度、伴拍、预备拍、细分、循环提速及 A4。节拍器在「更多」。
3. **分段练习**：「选段」可按小节或音符指定范围。「听一句」先选乐句再点下方同名按钮，先示范、后模仿。跟练只等待音高，±25 音分保持约 180 ms 即推进，休止自动跳过，同音需停弓。
4. **调音**：开启麦克风后单独拉 G、D、A、E 空弦，自动选择最近空弦或手动锁弦。中央绿色区域为 ±5 音分，±1 音分提示对准中心。超出 ±15 音分保留实测数值。A4 可在 440–443 Hz 切换。标准音播放时暂停收音。关闭或切后台会停止输入。没有录音文件导入。
5. **快改**：长按音符或点「快改」，上下拖动按调号逐谱位调整，± 按钮微调半音。弓向、指法直接点选，可试听和撤销，点空白或「完成」保存。
6. **编谱**：平板侧栏、手机底部属性栏均可收起；可上下滚动查看时值、增删、连弓、批量弓法、把位和弓段。支持多步撤销、重做。「谱头」默认不改实际音高，可选择按新调号修正。手写时单指写，双指滚动。编辑暂存为独立草稿，完成后写入正式曲谱；退出可放弃。
7. **校对**：「曲库 → ＋ → 新建曲谱 / 拍照 / 导入文件」导入教材照片（一次最多 12 页）。先核对预览中的绿色选区；每页可选起止谱行，避免把页首练习混入正文。保存后进入原图对照。旧版已识别的曲目不会自动重算，请从照片重新导入为新曲目。选择音符跟随原图，双指放大、拖动和复位。原图框选是按识别顺序估算的，漏识或旧照片缺索引时请手动核对或换页。没有原图的谱可以追加原图。
8. **文件**：「更多 → 文件、导入与导出」可追加照片、导入 MusicXML / MXL、导出 MusicXML 或含手写批注的 PDF。导出不是完整备份，勿卸载旧版或清除数据。

## 能力边界

- 拍照针对单声部高音谱表，按局部五线谱位置估计自然音高。支持轻微倾斜、纸页弯曲和加线，尝试区分单双连梁、四分音符、二分音符、附点、八分和四分休止。时值不确定时可能按四分音符导入。单独符尾、三连音、复杂节奏、模糊或过小的符头仍可能误判；拍号、调号、升降、弓指法与手写需要人工校对。
- MusicXML 面向 score-partwise 首分谱首声部，最多 4096 音，建议音域 G3–C7。多声部、和弦、装饰音、变拍变调、跨小节长音等会简化。导入保留小节边界和主符梁分组，导出使用谱面的小节和符梁，不自动拆分跨小节长音。把位与弓段使用自定义标记，第三方软件可能不保留。
- 谱面重新排版，不还原教材版式。手写以起笔附近音符为锚，跨音符笔迹在换行后可能偏移。手写不进 MusicXML，原图不进 PDF 或 MusicXML。弓法与指法为教学提示，不驱动音色或自动评分。无复杂双音识别、考级评分或实时多人协作。

## 教材和谱源

- [Carl Schroeder · Handbook of violin playing](https://www.gutenberg.org/ebooks/73023)：历史教学参考，[插图版](https://www.gutenberg.org/cache/epub/73023/pg73023-images.html)，可查弓法和技巧，不是现行考纲。
- [Trinity College London 小提琴曲目表](https://www.trinitycollege.com/qualifications/music/grade-exams/strings/repertoire-violin)：可查作曲家、曲名、曲集和出版信息；该体系至 8 级，不能套用到国内 9–10 级。
- [里丁 Op.35 小提琴与钢琴分谱](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys) · [巴赫 BWV 1001](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/BachJS/BWV1001) · [维瓦尔第《春》](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/VivaldiA/O8/spring/spring-lys) · [帕格尼尼 Op.1](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/PaganiniN/O1)。这些是 LilyPond 源谱，不是可直接导入的照片。请逐份核对版本及授权，除所述里丁片段外未内置。

## 开源开发

- JDK 17、Android SDK 35。Android Studio 打开项目根目录，或 `./gradlew :app:assembleDebug :app:testDebugUnitTest`。首次 Gradle 同步需网络。`ui-tests` 测试平板、手机横竖屏、种子谱时值和编辑持久化。
- 无 Gradle 缓存时也能用 `JAVA_HOME=... ANDROID_HOME=... ./build-local.sh`，需要 Linux、SDK build-tools 35.0.0、平台 35。可用 `BUILD_TOOLS` 和 `ANDROID_JAR` 覆盖位置。这个独立脚本运行合成音高、谱表、跟练及图样测试，在 build 目录生成本地调试签名 APK。不要用测试密钥发布正式版。Gradle 与独立脚本的签名可能不同，使用不同密钥不能覆盖安装。
- `Main`、`Studio` 负责主界面，`CatalogScreen/CatalogActions/CatalogArt/CatalogStore` 负责曲库，`Photo/Capture/Scan/StaffReader` 负责照片输入，`ScoreView` 管理谱面与持久化，`Listener/Practice` 负责收音和推进，`Player` 生成 PCM。Nextcloud 通信使用 OkHttp 3.14.9 和 Okio 1.17.2（Apache 2.0）；独立构建首次运行需联网下载并验证依赖，以后可复用缓存。`ScoreData` 负责音符、笔迹与版本迁移，`ScorePage` 负责布局与 PDF，`MusicXml` 负责乐谱交换。

## 许可

音源样本采用 CC0 1.0，详见 [SAMPLES.md](SAMPLES.md)。本项目自有代码及原创测试谱采用 [Apache-2.0](LICENSE)。Gradle Wrapper 保留上游许可。内置里丁片段单独署名：Oskar Rieding, Concerto in B minor Op.35；[Mutopia #1781 原谱](https://github.com/MutopiaProject/MutopiaProject/blob/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys/rieding_opus_35_violin.ly#L14-L17)，排谱 Michael Fischer v. Mollard © 2011；摘取第一乐章第 5–8 小节小提琴旋律，转为 MIDI 音高与时值，简化连线、省略力度及部分标记。[原始声明](https://github.com/MutopiaProject/MutopiaProject/blob/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys/header.ly)元数据为 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)，其旧页脚另列 [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)，在此均予保留。
