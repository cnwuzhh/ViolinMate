# 琴伴 ViolinMate · Android 0.1.1

面向使用纸质教材的小提琴学生。Android 8.0+，本机运行；无需账号或自建后端，练琴和识谱可离线使用。首版是单声部练习工具，不是专业排谱或考级评分软件。

## 安装与更新

[下载最新 APK](https://github.com/cnwuzhh/ViolinMate/releases/latest/download/ViolinMate.apk) · [版本记录](https://github.com/cnwuzhh/ViolinMate/releases)

从 0.1.1 起，向左滑动顶部工具栏，点「检查更新」。仅此操作会联网请求 GitHub 最新正式版信息，不上传照片、乐谱或录音。发现新版后由用户选择在浏览器下载并确认安装，无后台安装。0.1.0 用户需手动下载一次。若系统提示签名冲突，请勿直接卸载，避免丢失本地曲库。

## 5 分钟试用

1. 启动默认进入里丁 Op.35。点「示范」听合成音色，按「停止」后点「回首」，点「小提琴」切换为钢琴，再播放。点乐谱可选择示范起点。播放时可开伴拍和全曲循环，更改设置后重新开始。
2. 点速度按钮选择 30–240 BPM、2/4、3/4 或 4/4。节拍器每小节第一拍加重。调音与跟练基准可在 440–443 Hz 间设置，示范固定 440 Hz。
3. 点「调音」授权麦克风，逐根拉空弦 G3、D4、A4、E5。显示最近半音与偏差，正数偏高。点「曲库」切到 D 大调音阶，点「跟练」，先拉 D4。偏差在 ±25 音分内约 180 ms 后前进，连续同音需短暂停弓。仅判断音高，不评节奏、指法、弓向或揉弦。
4. 点「导入照片」选择 [测试谱](samples/Etude.png)，也可打印后用「拍照」。正对一页拍摄，光线均匀，谱线尽量水平。命名后选 3–10 级或不分级。数字仅供自定义分类，并非内置各级曲库。测试谱预期两行共 16 音：E4 F4 G4 A4 B4 A4 G4 F4 / G4 A4 B4 C5 D5 C5 B4 G4。
5. 照片会在设备上缩小、旋转并保存一份 JPEG 对照图，点图放大。**请保留原始照片**。横滑编辑工具栏查看所有动作；点音符后可升降半音、换时值、插入、删除、撤销。标记上弓或下弓；点同一个按钮取消。连弓连到下一音，多次分别添加可连多个音；指法依次切换 0–4 和空白。所有修改自动存本机。未识别出音符会保留对照图并给出一个可修改的 A4，不会伪造旋律。
6. 手机横屏下节拍器和音色与编辑按钮合并为一排，可左右滑动。切到后台会停止收音和播放。麦克风音频只在内存中分析，不保存。相机使用系统相机应用，导入通过系统文件选择器。卸载或清除数据会丢失自建乐谱；本版没有导出或云备份。

## 能力边界与迭代

- 当前识谱用灰度阈值、水平投影、五线间距与符头形状估算高音谱表的实心单音符头。只输出自然音，默认四分音符；调号、升降、时值、弓法均需手动校对。手机斜拍、阴影、手写、成组符尾可能导致漏音或误判。每次导入单页。
- 编辑器范围 G3–C7，升号拼写，八分到全音符及部分附点时值。当前是连续音列，不是保留原版式的小节编辑器。弓法与指法属于提示，不改变合成奏法。钢琴与小提琴为合成音，不是真人录音或伴奏。
- 下一步：多页及透视校正、曲库导出和 MusicXML、休止符与调拍号、小节循环、十六分音符、换把与分层手写；随后评估真实教材的双音与复杂节奏。优先收集有使用权限的 3–10 级样本，按具体考试机构和年份记录，不跨体系推定级别。

## 教材和谱源

- [Carl Schroeder · Handbook of violin playing](https://www.gutenberg.org/ebooks/73023)：历史教学参考，[插图版](https://www.gutenberg.org/cache/epub/73023/pg73023-images.html)，可查弓法和技巧，不是现行考纲。
- [Trinity College London 小提琴曲目表](https://www.trinitycollege.com/qualifications/music/grade-exams/strings/repertoire-violin)：可查作曲家、曲名、曲集和出版信息；该体系至 8 级，不能套用到国内 9–10 级。
- [里丁 Op.35 小提琴与钢琴分谱](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys) · [巴赫 BWV 1001](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/BachJS/BWV1001) · [维瓦尔第《春》](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/VivaldiA/O8/spring/spring-lys) · [帕格尼尼 Op.1](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/PaganiniN/O1)。这些是 LilyPond 源谱，不是可直接导入的照片。请逐份核对版本及授权，除所述里丁片段外未内置。

## 开源开发

- JDK 17、Android SDK 35。Android Studio 打开项目根目录，或 `./gradlew :app:assembleDebug :app:testDebugUnitTest`。首次 Gradle 同步需网络。`ui-tests` 测试平板、手机横竖屏、种子谱时值和编辑持久化。
- 无 Gradle 缓存时也能用 `JAVA_HOME=... ANDROID_HOME=... ./build-local.sh`，需要 Linux、SDK build-tools 35.0.0、平台 35。可用 `BUILD_TOOLS` 和 `ANDROID_JAR` 覆盖位置。这个独立脚本运行合成音高、谱表、跟练及图样测试，在 build 目录生成本地调试签名 APK。不要用测试密钥发布正式版。Gradle 与独立脚本的签名可能不同，使用不同密钥不能覆盖安装。
- `Main` 负责界面和曲库，`Photo/Capture/Scan` 负责照片输入，`ScoreView` 管理谱面与持久化，`Listener/Practice` 负责收音和推进，`Player` 生成 PCM。无应用运行时第三方依赖。建议后续将谱面模型从 View 中拆出并加入迁移测试。

## 许可

本项目自有代码及原创测试谱采用 [Apache-2.0](LICENSE)。Gradle Wrapper 保留上游许可。内置里丁片段单独署名：Oskar Rieding, Concerto in B minor Op.35；[Mutopia #1781 原谱](https://github.com/MutopiaProject/MutopiaProject/blob/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys/rieding_opus_35_violin.ly#L14-L17)，排谱 Michael Fischer v. Mollard © 2011；摘取第一乐章第 5–8 小节小提琴旋律，转为 MIDI 音高与时值，简化连线、省略力度及部分标记。[原始声明](https://github.com/MutopiaProject/MutopiaProject/blob/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys/header.ly)元数据为 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)，其旧页脚另列 [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)，在此均予保留。
