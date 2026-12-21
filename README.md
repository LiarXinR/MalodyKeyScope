# MalodyKeyScope · KeyScope 谱面分析

给 **Android 版 Malody V** 玩家的非官方谱面分析工具。选歌时查看难段，游玩时跟踪当前难度，打完逐键复盘。计算在设备本地完成。

**[下载 1.0.0-preview 的签名 APK](https://github.com/LiarXinR/MalodyKeyScope/releases/tag/v1.0.0-preview)** · [构建与测试](BUILD.md) · [第三方声明](assets/THIRD_PARTY_NOTICES.txt)

## 怎么用

| 想做什么 | 操作 |
| --- | --- |
| 看一张谱的整体难度 | 打开 App → 打开谱面预览，选择示例或明文 `.mc` / `.osu` |
| 找出最难的几秒 | 双击难度曲线，拖动框选区间，查看平均难度和峰值 |
| 试算降速练习 | 关闭「跟随游戏」，将倍率调至 0.50×–2.00×。卡片只做试算，游戏速度需在游戏内调整 |
| 看当前段难度 | 分别开启游玩或观看回放时的难度小窗，可移动和缩放 |
| 查某一键早了还是晚了 | 在「成绩回放」里点时间轴上的音符，查看按下和松开的毫秒误差 |
| 找出两次成绩的差异 | 选择「对比同谱成绩」，在同一难度的两次记录之间查找进步和退步的按键 |

## 安装与联动

1. 使用 **Android 9 或以上、ARM64** 的手机或平板。下载 Releases 中以 `-release.apk` 结尾的安装包，直接安装，无需 Python。独立预览不需要 LSPosed。
2. 游戏内卡片及自动读取游戏记录需要兼容 **libxposed API 102** 的 LSPosed 环境。仅为 **Malody V**（`me.mugzone.emiria`）启用作用域，然后完全退出并重新打开游戏。
3. 进入歌曲详情选择具体难度。卡片标题可以拖动，右下角可以缩放。隐藏后双击游戏左上角空白处可唤回卡片。没有显示时，先看 App 里的「联动检查」。
4. 如果用过旧测试模块 `dev.malody.insight`，请先在 LSPosed 停用旧模块。新包名为 `app.keyscope.rhythm`，旧设置和缓存不会自动迁移。相同包名的调试签名版与发布签名版不能直接相互覆盖。

## 怎样看分析结果

- **整谱估算**提供 Mixed、Sunny、Azusa、Roxy、Daniel、Companella、XDC1、Polaris 和 Proj7k。默认使用 Mixed。App 可选三个常用算法，卡片点「更多」可切换其他算法。部分估算器共用 Sunny 星数，段位可以不同。段位只供练习参考。
- **分段分析**可跟随游玩小窗的自适应分段，也可单独计算所选区间。单点和长条分别估算，支持 Vibro 密集叠键段和 SV 变速识别。不同算法、区间和倍率下的结果可能有差异。
- **回放复盘**支持检索历史成绩、最近 5 局、同谱对比和全屏预览。缓存最多保留 8 份分析，内存紧张时会提前淘汰。完整的 4K Key 回放可调 OD 和长条尾判，结果仅供参考，不会更改游戏判定或成绩。

## 预览版说明

- 游戏更新可能导致选谱、倍率或回放读取失效。多人房间缺谱时，需要先在游戏里手动下载。遇到异常可停用模块并重启游戏。
- 联动时会在游戏进程内读取选中谱面、游玩状态及本地回放。App 与模块通过本机通道交换分析数据。APK 未声明网络权限。反馈问题时请附上版本、复现步骤和脱敏截图，请勿公开设备标识、账号或个人回放。
- 本项目独立于 Malody 官方和 PC 版 Malody Insight。使用前请确认游戏及赛事规则，尤其是联机、排名与比赛场景。

## 许可与致谢

Android 新增代码采用 [MIT 许可](LICENSE)，署名 LiarXinR。移植和第三方内容保留各自的版权及许可。

感谢 [Malody Insight 贡献者](assets/LICENSE-Insight.txt)、[ManiaMapAnalyser](https://github.com/LeoBlackMT/osumania_map_analyser)、[osu!mania Toolkit](https://github.com/LeoBlackMT/nonebot-plugin-osumania-toolkit)、[ManiaLiveDan](https://github.com/M1ra1Fx/ManiaLiveDan)、[Companella](https://github.com/leyna64/companella)、[Etterna](https://github.com/etternagame/etterna)、[QuickJS](https://bellard.org/quickjs/) 及各算法作者。详见[第三方来源和许可](assets/THIRD_PARTY_NOTICES.txt)。
