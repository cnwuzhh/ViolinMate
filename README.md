# 琴伴 ViolinMate · Android 0.8.0

面向小提琴学生的 MusicXML 练习工具。Android 8.0+，无需账号或自建后端，练琴与乐谱交换可离线使用。支持小提琴单声部练习和钢琴二重奏，不是专业排谱或考级评分软件。

## 安装与更新

[下载最新 APK](https://github.com/cnwuzhh/ViolinMate/releases/latest/download/ViolinMate.apk) · [版本记录](https://github.com/cnwuzhh/ViolinMate/releases)

在「更多」中点「检查更新」；0.3.1 需要先点空白处，0.1.1–0.3.0 使用顶部工具栏。仅在主动检查更新时请求 GitHub。未连接 Nextcloud 时资料只存本机。开启同步后会向你指定的服务器上传曲库、导入的原始 MusicXML / MXL 文件与参考图，不包含麦克风录音。发现新版后由用户选择在浏览器下载并确认安装，无后台安装。0.1.0 用户需手动下载一次。若系统提示签名冲突，请勿直接卸载，避免丢失本地曲库。

## 导入、编辑与原件

1. 用外部工具将纸质教材转换成 MusicXML，再从「曲库 → ＋ → 导入 MusicXML / MXL 或新建曲谱 → 导入 MusicXML / MXL」或「更多 → 文件、导入与导出」选择 `.musicxml`、`.xml` 或 `.mxl`。App 不再访问相机或从图片生成乐谱。
2. 在预览中核对谱头、速度、小节和简化提示。不符合双分谱合练条件的多分谱文件点「切换分谱」选择小提琴或其他分谱。可以更改曲名、作曲家、作品号、级别和所属教材。保存后，原始文件与可编辑练习谱分别保存在本机。试用：[晴窗 MusicXML](samples/Duet.musicxml) · [晴窗 MXL](samples/Duet.mxl)。
3. 编辑后在文件菜单选「导出当前谱 · MusicXML」或「导出当前谱 · MXL」。输出单分谱的当前练习版本，不包含图片和手写。要保留原始排版、伴奏和完整符号，请用「原样导出源文件」，它不会包含后续编辑。点「从原文件重新导入为新曲」可以选择另一个分谱或从头开始，现有修改不会被覆盖。
4. 连弓与延音线独立。选中两个相邻同音中的第一个，点「延音线」。示范时延音不重复起音，跟练不要求重复拉奏，光标仍按原音符顺序播放。速度标记优先读取 sound tempo，必要时换算节拍器标记；仅在 30–240 BPM 范围内预设单曲练习速度。导出保留原始速度标记，没标速度的谱可以使用单曲速度。

**English:** Import a MusicXML or MXL file and choose one part to practice. Export the edited single-voice version or save the exact original separately. Attached images are references only.

## 曲库 / Library

点击琴谱左上角「曲库」，打开独立全屏曲库。顶部在**书架、练习、整理**之间切换，返回时不会把管理工具留在练琴页。三个视图共享数据，原型里的演示教材、成绩和乐谱不会自动写入你的设备。

- **书架**：新建教材，点封面进入目录，长按封面或点目录的「⋯」管理教材。未分组的旧曲谱保留在「未归类」。打开教材后点「＋」新建或导入，保存时默认选中该教材。每首曲谱只归一本教材，可按教材序号排序。
- **练习**：从上次保存的音符继续。将不同教材的曲目加入一张或多张练习单，移出练习单不删除原谱。曲目可单独设定 30–240 BPM，留空沿用全局速度。练习状态由用户标记，不是自动评分。
- **整理**：平板右侧显示详情；手机点曲目或「⋯」查看。在详情中修改曲名、教材序号、页码、级别、作曲家、作品编号、类型、技巧标签和状态，查看谱面、拍号与小节数。可复制已保存曲谱（含原文件、参考图和标注，不含草稿），或前往关联原图、导出。长按曲目或点「多选」进行批量操作。
- **分类与查找**：按曲名、教材、作曲家、标签搜索，按级别、状态、来源筛选。窄屏可左右滑动分类栏、书架和批量操作栏。旧版曲目如处于「待校对」，在校对页面点「完成」后转为「练习中」。
- **回收站**：暂存移除的曲谱、原图、草稿和笔迹，不自动清空。可恢复，不是释放空间。解散教材可以只移除分组，也可把其中曲谱一起移至回收站。曲库为空时仍能打开曲库恢复曲谱或导入新谱。

**升级提示**：请覆盖安装，不要卸载。旧曲谱、原图、草稿及批注继续保留。旧版未保存的 MusicXML 源文件无法追溯，可从外部重新导入为独立曲目。含乐谱原件的快照需要 0.7.0 或更新版本恢复。

**English:** Open Library → Books, Practice or Manage. Long-press to organize multiple scores. Books group scores; practice lists reference them. Trash is reversible. Scores and annotations stay local unless you enable backup. Update all devices before restoring new-format library backups.

## 语言与 Nextcloud / Language & backup

- **更多 → 语言 / Language**：默认跟随系统（中文或英文），也可指定简体中文、English。自建曲名、导出文件名和乐谱内容不翻译。
- **更多或曲库 → Nextcloud 同步**：默认仅本地，不会读取手机上其他 App 的账号。填写最终 HTTPS 或 HTTP 站点根地址（如 `https://example.org/nextcloud`，不是文件分享或 WebDAV 地址）、用户 ID 和在 Nextcloud 网页「个人设置 → 安全」创建的应用密码。账号在本机由 Android Keystore 加密保护；HTTP 需要确认明文传输风险（包括应用密码和自动备份），仅建议用于可信内网，如 `http://192.168.1.10:8080/nextcloud`。HTTPS 仍校验证书，不跟随重定向或自动降级。
- 连接后立即尝试备份。以后随更改由 Android 在有网络时自动运行，系统省电或后台限制可能延迟；可用「立即备份」手动触发。断开账号保留本机与云端资料。自动备份可使用移动数据，**每次上传整个曲库**。
- 云端 `/ViolinMate/` 是普通 ZIP 快照，不是端到端加密；使用可信服务器。每次安装独立保留最近 5 份成功的自动快照，手动备份和其他设备的快照不自动清理。备份包括曲库内的电子谱、弓指法、笔迹、草稿、教材照片、保留的原始乐谱文件、页码、练习偏好、教材、练习单成员、收藏、回收站状态和曲目资料；最近打开时间、续练位置及界面选择仅保留在本机。不备份录音、密码、未关联的外部文件或设备语言。
- **从 Nextcloud 恢复**：选版本，看日期、曲谱和图片数量，再合并。内容相同的跳过，冲突保留副本；本机设置优先。这是本机自动上传、按需拉取的版本备份，不是多设备实时双向编辑。只导入可信备份，确保设备有足够空间。单张图上限 16 MiB、乐谱原件最多 8 MiB、原图与原件共 512 MiB、谱与草稿等索引 12 MiB，最多 4096 首、8192 页。超限将报错，不做部分备份。

**English**: More → Language switches between System, Chinese and English. More or Library → Nextcloud sync connects to your HTTPS or HTTP site with a user ID and app password. HTTP transfers credentials and data unencrypted; use only on a trusted network. Your library stays local. Automatic snapshots use `/ViolinMate/` on your server; to transfer scores, choose **Restore from Nextcloud** and confirm the merge. Archives are readable by the server. This is not real-time collaboration.

## 调整每行的小节数

进入「更多 → 练习设置 → 排谱密度」，选择后查看当前曲谱首行的预计小节数，点「应用」。默认为**自动**，按谱面的实际可用宽度、屏幕像素密度、音符和标记分行。**宽松**保留较宽的点选和批注空间；**紧凑**和**密集**适合平板连续读谱。优先保持完整小节，过长时优先在符梁组之间换行。带临时升降、附点或复杂标注的行可能少放几小节。

偏好只保存在当前设备上，不改变音乐小节、练习选段、音高、时值或 PDF。English: More → Practice settings → Score spacing → Auto, Roomy, Compact or Dense.

## 修正谱头、符梁和小节线

1. 在「编谱」或「校对」中选中音符，点底栏「谱头」。修改全曲拍号或调号，默认保留实际音高。若导入的调号有误，可勾选「按新调号修正音高」；这与全曲移调不同。曲名和教材编号在曲库的「编辑曲目信息」修改。
2. 只修一处：选中小节首音，在「当前音前的小节线」选择添加、去掉或恢复自动；选中同小节内可连接的两个短音中的前一个，修改「与下一音的符梁」。多项修改点一次应用，可整步撤销。符梁不等于连弓，后者用弧线表示。
3. 整曲拍号有误且需重新分小节时，可勾选「按拍号重排全曲小节线」，会清除导入和手动小节线。默认优先保留导入分界，缺线时按时值推算。屏幕换行不是新小节。旧曲谱缺少分组时自动按节拍连梁。
4. 练习页和曲库都使用沉浸式全屏。允许重名曲谱；仅在重名时显示短标识帮助区分，标识不写入曲名。收藏、编辑、备份与恢复按内部 ID 区分，复制同名曲谱也不会覆盖原件。

## v0.8.0 · 第一次合练

1. 导入[晴窗 MXL](samples/Duet.mxl) 或含小提琴与钢琴的 MusicXML。预览中选自己的乐器，保存为一条曲目。旧曲可从曲库详情点「启用合练 / 关联总谱」，确认原件与当前小提琴谱匹配；不会清除现有指法和笔迹。如原件本身不适用，请导入修正后的双分谱为新曲。
2. 单练可点乐器换角色，点「示范」听当前声部。点「跟练」直接等待小提琴音高；钢琴双手不做音高识别。首次收音仍需系统授权。
3. 点「合练」留在谱面，沿用速度与选段。可切换我的分谱、完整总谱和伴奏分谱，调整伴奏音量，或「听合奏」。准备好后点「开始合练」，软件只演奏另一方，不等待纠错。想听完整前奏先点「回首」。循环从完整选段开头重播。「节拍声」可随时切换，不会静音伴奏。
4. **录音默认关闭**。跟练或合练开始前点亮「录音」，建议戴耳机。停止后选起止小节回听麦克风实际声音，可循环或再练一次。仅保留最近一次临时录音，循环录制按最新轮次，最长 10 分钟，内存较小时更短。换曲或活动销毁（包括旋转重建）清除；不写录音文件、不上传、不评分。
5. 钢琴可保留双手、和弦与低音；总谱为练习排版，不逐一还原复杂多声部刻谱。小提琴可编辑，钢琴为只读分谱，可分别导出 XML/MXL。双分谱需拍号稳定、逐小节时间一致。若不对齐会提示检查，仍可按一般单分谱导入。改动小提琴时值导致错位时，校正后再合练。

## 快速试用

[真机验收清单](TESTING.md) · [参考图片](samples/Etude.png) · [换弦小练习 MusicXML](samples/Study.musicxml) · [采样来源与许可](SAMPLES.md)

顶部是「练习、听一句、编谱、校对」，右侧是调音和更多。练习时点音定位，滑动翻谱，播放和跟练时「停止」始终可见。平板上五线谱从第一线到第五线最高 50 dp。全屏只读，点空白或「退出全屏」返回。

1. **打开示例**：「曲库 → 换弦小练习」。四小节包括弓法、指法、休止、三连音及附点。3–10 级用于自定义分类，不代表内置官方考级曲库。
2. **示范**：点音色切换小提琴 / 钢琴（27 个离线实录样本）。BPM 设置速度、伴拍、预备拍、细分、循环提速及 A4。节拍器在「更多」。
3. **分段练习**：「选段」可按小节或音符指定范围。「听一句」先选乐句再点下方同名按钮，先示范、后模仿。跟练只等待音高，±25 音分保持约 180 ms 即推进，休止自动跳过，独立重复同音需停弓。
4. **调音**：开启麦克风后单独拉 G、D、A、E 空弦，自动选择最近空弦或手动锁弦。中央绿色区域为 ±5 音分，±1 音分提示对准中心。超出 ±15 音分保留实测数值。A4 可在 440–443 Hz 切换。标准音播放时暂停收音。关闭或切后台会停止输入。没有录音文件导入。
5. **快改**：长按音符或点「快改」，上下拖动按调号逐谱位调整，± 按钮微调半音。弓向、指法直接点选，可试听和撤销，点空白或「完成」保存。
6. **编谱**：平板侧栏、手机底部属性栏均可收起；可上下滚动查看时值、增删、连弓、批量弓法、把位和弓段。支持多步撤销、重做。「谱头」默认不改实际音高，可选择按新调号修正。手写时单指写，双指滚动。编辑暂存为独立草稿，完成后写入正式曲谱；退出可放弃。
7. **校对**：「校对 → 选择原图」关联参考图（一次最多 12 张），可缩放、拖动、换页和逐小节确认，不会生成或改写音符。旧谱仍可按历史页关联换页，不再从头分析照片或定位符头。
8. **文件**：「更多 → 文件、导入与导出」还可导出带批注的 PDF。单个文件不是完整备份，勿卸载旧版或清除数据。

## 能力边界

- 导入 score-partwise 或 score-timewise（XML ≤4 MiB、MXL ≤8 MiB、至多 64 个分谱）。普通单声部导入取所选分谱的首声部，最多 4096 个音符和休止，建议 G3–C7。超音域会移到边界。和弦只保留首音，不展开反复；中途变拍、变调、变速仅取初始或单一标记，装饰音、力度、复杂指法等可能被简化或略去。导出 score-partwise 4.0，保留常用符梁、连弓、同音延音、弓指法和标准三连音。
- 谱面重新排版，不还原教材版式。手写以起笔附近音符为锚，跨音符笔迹在换行后可能偏移。手写不进 MusicXML，原图不进 PDF 或 MusicXML。弓法与指法为教学提示，不驱动音色或自动评分。无复杂双音识别、考级评分或实时多人协作。

## 教材和谱源

- [Carl Schroeder · Handbook of violin playing](https://www.gutenberg.org/ebooks/73023)：历史教学参考，[插图版](https://www.gutenberg.org/cache/epub/73023/pg73023-images.html)，可查弓法和技巧，不是现行考纲。
- [Trinity College London 小提琴曲目表](https://www.trinitycollege.com/qualifications/music/grade-exams/strings/repertoire-violin)：可查作曲家、曲名、曲集和出版信息；该体系至 8 级，不能套用到国内 9–10 级。
- [里丁 Op.35 小提琴与钢琴分谱](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys) · [巴赫 BWV 1001](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/BachJS/BWV1001) · [维瓦尔第《春》](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/VivaldiA/O8/spring/spring-lys) · [帕格尼尼 Op.1](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/PaganiniN/O1)。这些是 LilyPond 源谱，不是可直接导入的照片。请逐份核对版本及授权，除所述里丁片段外未内置。

## 开源开发

- JDK 17、Android SDK 35。Android Studio 打开项目根目录，或 `./gradlew :app:assembleDebug :app:testDebugUnitTest`。首次 Gradle 同步需网络。`ui-tests` 测试平板、手机横竖屏、种子谱时值和编辑持久化。
- 无 Gradle 缓存时也能用 `JAVA_HOME=... ANDROID_HOME=... ./build-local.sh`，需要 Linux、SDK build-tools 35.0.0、平台 35。可用 `BUILD_TOOLS` 和 `ANDROID_JAR` 覆盖位置。这个独立脚本运行跟练、MusicXML 和音频测试，在 build 目录生成本地调试签名 APK。不要用测试密钥发布正式版。Gradle 与独立脚本的签名可能不同，使用不同密钥不能覆盖安装。
- `Main`、`Studio` 负责主界面，`CatalogScreen/CatalogActions/CatalogArt/CatalogStore` 负责曲库，`Photo/ProofView` 负责原图读取与对照，`ScoreView` 管理谱面与持久化，`Listener/Practice` 负责收音和推进，`Player` 生成 PCM。Nextcloud 通信使用 OkHttp 3.14.9 和 Okio 1.17.2（Apache 2.0）；独立构建首次运行需联网下载并验证依赖，以后可复用缓存。`ScoreData` 负责音符、笔迹与版本迁移，`ScorePage` 负责布局与 PDF，`MusicXml` 负责乐谱交换。

## 许可

音源样本采用 CC0 1.0，详见 [SAMPLES.md](SAMPLES.md)。本项目自有代码及原创测试谱采用 [Apache-2.0](LICENSE)。Gradle Wrapper 保留上游许可。内置里丁片段单独署名：Oskar Rieding, Concerto in B minor Op.35；[Mutopia #1781 原谱](https://github.com/MutopiaProject/MutopiaProject/blob/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys/rieding_opus_35_violin.ly#L14-L17)，排谱 Michael Fischer v. Mollard © 2011；摘取第一乐章第 5–8 小节小提琴旋律，转为 MIDI 音高与时值，简化连线、省略力度及部分标记。[原始声明](https://github.com/MutopiaProject/MutopiaProject/blob/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys/header.ly)元数据为 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)，其旧页脚另列 [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)，在此均予保留。
