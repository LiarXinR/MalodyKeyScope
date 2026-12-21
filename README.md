<div align="center">

<img src="res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="KeyScope 图标">

# MalodyKeyScope

**给 Malody V 安卓玩家的谱面分析与回放工具**

选歌时找难段，打歌时看难度，打完查哪一键抢了拍。

[**下载 APK · 1.0.0-preview**](https://github.com/LiarXinR/MalodyKeyScope/releases/download/v1.0.0-preview/KeyScope-1.0.0-preview-release.apk)　·　[全部版本](https://github.com/LiarXinR/MalodyKeyScope/releases)　·　[使用指南](GUIDE.md)

</div>

## 安装

需要 **Android 9 或以上版本**，设备须支持 **ARM64**。手机和平板都可以直接安装 APK。

- **只想看谱**　打开「KeyScope 谱面分析」→「打开谱面预览」，选择本地 `.mc` 或 `.osu` 文件。无需 Root 或 LSPosed。
- **想在游戏里用**　需要支持 libxposed API 102 的 LSPosed。启用「KeyScope 谱面分析」，作用域只选 **Malody V**，完全退出游戏后重新打开。

> 用过早期「谱析」测试版的玩家，请先在 LSPosed 中停用旧模块，避免出现两张卡片。旧版设置和缓存不会自动迁移。

## 能帮你做什么？

### 选歌 · 找到最难的几秒

选中难度，卡片会显示预估段位、星数和主要键型。双击难度曲线，拖动框选最密的一段，看看它比整首歌难多少。想降速练习，还能先试算不同倍率的难度。

### 游玩 · 看懂自己卡在哪里

靠边的小窗会随歌曲进度更新，分别显示单点和长条难度。打歌时想保持画面干净？可以只在观看回放时开启小窗。

### 复盘 · 找出抢拍和慢拍

在「成绩回放」里点一个音符，就能看到按早或按晚了多少毫秒。选两次相同难度的成绩，还能直接跳到判定变好或变差的那一键。

---

这是独立开发的非官方工具。难度和成绩换算仅供练习参考，请遵守游戏及赛事规则。感谢 Malody Insight、ManiaMapAnalyser、ManiaLiveDan 等上游项目和作者。

[常见问题](GUIDE.md#常见问题)　·　[反馈问题](https://github.com/LiarXinR/MalodyKeyScope/issues)　·　[构建与测试](BUILD.md)　·　[MIT 许可](LICENSE)　·　[第三方声明](assets/THIRD_PARTY_NOTICES.txt)
