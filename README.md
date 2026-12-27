# 琴伴 ViolinMate · Android 0.3.1

面向使用纸质教材的小提琴学生。Android 8.0+，本机运行；无需账号或自建后端，练琴和识谱可离线使用。当前是单声部练习工具，不是专业排谱或考级评分软件。

## 安装与更新

[下载最新 APK](https://github.com/cnwuzhh/ViolinMate/releases/latest/download/ViolinMate.apk) · [版本记录](https://github.com/cnwuzhh/ViolinMate/releases)

从 0.1.1 起，轻点谱面空白处，在「更多」中点「检查更新」（0.3.0 及以前在顶部工具栏）。仅此操作会联网请求 GitHub 最新正式版信息，不上传照片、乐谱或录音。发现新版后由用户选择在浏览器下载并确认安装，无后台安装。0.1.0 用户需手动下载一次。若系统提示签名冲突，请勿直接卸载，避免丢失本地曲库。

## v0.3.1 快速试用

[真机验收清单](TESTING.md) · [测试照片](samples/Etude.png) · [换弦小练习 MusicXML](samples/Study.musicxml) · [采样来源与许可](SAMPLES.md)

默认全屏显示乐谱，轻点空白处显示或隐藏控制层。上方「文件」用于拍照、导入、续页与导出，「更多」包含调音器、节拍器和检查更新。下方「工具」每次只展开一类操作。若需停止示范，先轻点空白处，再点「停止」。

直接按住符头上下拖动，按当前调号逐线、逐间调整，预览音名，松手保存。可立即点提示中的「撤销」，或稍后在「工具 → 音符与时值」中撤销或微调半音。滑动空白处只滚动乐谱；示范、跟练和手写时不改音高。

1. **打开示例**：「曲库 → 换弦小练习」。这首原创四小节包括连弓、休止、三连音、十六分和附点。另有 D 大调音阶、里丁片段。3–10 级用于自定义分类，不代表已收录官方考级曲库。
2. **示范**：点「小提琴」切换为钢琴。两种音色用 27 个 VSCO 2 CE 实录样本离线演奏。点 BPM 改速度（30–240）、拍号、调号、预备拍、细分、每轮提速和 A4（440–443 Hz）。速度按拍号分母计拍。调号不改变绝对音高。
3. **分段练习**：选中音符，点「本小节」或分别设置 A、B。点「听一句」先示范选区（未选择时为当前小节）再等待模仿；循环提速对循环示范、听一句的示范有效。「跟练」按音准等待，不考核节奏，±25 音分保持约 180 ms 即推进，休止自动跳过，同音需停弓。麦克风只在本机分析，不保存录音。
4. **调音**：可锁定 G3、D4、A4、E5 或自动找最近半音。下排播放标准音，播放时暂停收音。调音基准为十二平均律。
5. **拍照与续页**：正对纸面保持水平，或从「文件」一次导入最多 12 张照片，按文件选择器返回顺序拼接为连续音列。「续页」也可仅追加原图。点「原图」换页或隐藏，点图片放大。照片缩小、矫正方向后存入应用私有目录，请另存原件。
6. **编辑与标注**：工具栏可左右滑动。轻点空白处呼出控制层，点「工具」切换练习、音符、弓法或批注。点音符后编辑，三连音逐音切换；弓向与指法重复点击切换。选择 A–B 后能连弓和自动交替弓向，未选段自动弓向应用于全曲。把位 I–VII，弓段支持全弓、上半、下半、弓尖、弓中、弓根。手写时单指写、双指滚动。编辑自动保存，支持最近 40 步撤销，切歌后撤销栈清空。
7. **文件**：可导入 MusicXML / MXL，导出 MusicXML 或含手写标注的分页 PDF。旧版数据首次载入自动转换；不建议降级。导出不是完整备份，卸载或清除数据会丢失应用内资料。

## 能力边界

- 拍照只估计高音谱表中实心单音符头的自然音高，默认四分音符。不识别时值、调号、升降、手写或弓法。斜拍、阴影和密集符尾可能导致漏音或误判，请对照原图校正。
- MusicXML 面向 score-partwise 首分谱首声部，最多 4096 音，建议音域 G3–C7。多声部、和弦、装饰音、变拍变调、跨小节长音等会简化。小节按累计时值生成，不自动拆分跨小节长音。把位与弓段使用自定义标记，第三方软件可能不保留。
- 谱面重新排版，不还原教材版式。手写以起笔附近音符为锚，跨音符笔迹在换行后可能偏移。手写不进 MusicXML，原图不进 PDF 或 MusicXML。弓法与指法为教学提示，不驱动音色或自动评分。无复杂双音识别、考级评分和云同步。

## 教材和谱源

- [Carl Schroeder · Handbook of violin playing](https://www.gutenberg.org/ebooks/73023)：历史教学参考，[插图版](https://www.gutenberg.org/cache/epub/73023/pg73023-images.html)，可查弓法和技巧，不是现行考纲。
- [Trinity College London 小提琴曲目表](https://www.trinitycollege.com/qualifications/music/grade-exams/strings/repertoire-violin)：可查作曲家、曲名、曲集和出版信息；该体系至 8 级，不能套用到国内 9–10 级。
- [里丁 Op.35 小提琴与钢琴分谱](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys) · [巴赫 BWV 1001](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/BachJS/BWV1001) · [维瓦尔第《春》](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/VivaldiA/O8/spring/spring-lys) · [帕格尼尼 Op.1](https://github.com/MutopiaProject/MutopiaProject/tree/master/ftp/PaganiniN/O1)。这些是 LilyPond 源谱，不是可直接导入的照片。请逐份核对版本及授权，除所述里丁片段外未内置。

## 开源开发

- JDK 17、Android SDK 35。Android Studio 打开项目根目录，或 `./gradlew :app:assembleDebug :app:testDebugUnitTest`。首次 Gradle 同步需网络。`ui-tests` 测试平板、手机横竖屏、种子谱时值和编辑持久化。
- 无 Gradle 缓存时也能用 `JAVA_HOME=... ANDROID_HOME=... ./build-local.sh`，需要 Linux、SDK build-tools 35.0.0、平台 35。可用 `BUILD_TOOLS` 和 `ANDROID_JAR` 覆盖位置。这个独立脚本运行合成音高、谱表、跟练及图样测试，在 build 目录生成本地调试签名 APK。不要用测试密钥发布正式版。Gradle 与独立脚本的签名可能不同，使用不同密钥不能覆盖安装。
- `Main` 负责界面和曲库，`Photo/Capture/Scan` 负责照片输入，`ScoreView` 管理谱面与持久化，`Listener/Practice` 负责收音和推进，`Player` 生成 PCM。无应用运行时第三方依赖。`ScoreData` 负责音符、笔迹与版本迁移，`ScorePage` 负责布局与 PDF，`MusicXml` 负责乐谱交换。

## 许可

音源样本采用 CC0 1.0，详见 [SAMPLES.md](SAMPLES.md)。本项目自有代码及原创测试谱采用 [Apache-2.0](LICENSE)。Gradle Wrapper 保留上游许可。内置里丁片段单独署名：Oskar Rieding, Concerto in B minor Op.35；[Mutopia #1781 原谱](https://github.com/MutopiaProject/MutopiaProject/blob/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys/rieding_opus_35_violin.ly#L14-L17)，排谱 Michael Fischer v. Mollard © 2011；摘取第一乐章第 5–8 小节小提琴旋律，转为 MIDI 音高与时值，简化连线、省略力度及部分标记。[原始声明](https://github.com/MutopiaProject/MutopiaProject/blob/master/ftp/RiedingO/O35/rieding_opus_35/rieding_opus_35-lys/header.ly)元数据为 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)，其旧页脚另列 [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)，在此均予保留。
