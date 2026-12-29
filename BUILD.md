# Windows 本地构建

普通用户直接安装 [Releases](https://github.com/LiarXinR/MalodyKeyScope/releases) 中的签名 APK。下文供开发者使用。

## 准备

- Windows x64、PowerShell、.NET Framework 4.x、JDK 23、Python 3.11。确保 `java`、`javac`、`jar`、`keytool` 和 `python` 在 PATH 中。
- Android SDK Platform 36、Build Tools 36.1.0、NDK r27d。设置 `ANDROID_HOME` 指向 SDK。原生场景读取器依赖对应 Build Tools 提供的 LLVM 工具。
- 从 Maven Central 获取 [libxposed API 102.0.0](https://central.sonatype.com/artifact/io.github.libxposed/api/102.0.0)，将 AAR 放在 `build/api-102.0.0.aar`，或使用本机 Gradle 缓存。构建脚本会核对 SHA-256。API 由框架在运行时提供。
- 准备 Android 标准调试密钥库 `%USERPROFILE%\.android\debug.keystore`。可以先在 Android Studio 构建任意本地调试项目来生成。请勿提交自己的签名密钥。

首次构建需要下载 Shizuku API 13.1.5 的四个 AAR，脚本会校验 SHA-256。apksig 来自 Build Tools 的 apksigner.jar。调试签名与发布签名不同，无法覆盖发布版。免 Root 加载器会校验 KeyScope 签名，本地调试包不具备发布签名。

## 编译和测试

在仓库根目录打开 PowerShell。NDK 可以放在 `build/android-ndk-r27d`，也可以指定实际的绝对路径。

```powershell
.\build.ps1 -Ndk 'C:\Android\android-ndk-r27d'
python -B tests/check_apk.py
node tests/test_analysis.cjs
python -B tests/test_rating_cache.py
```

生成 `KeyScope-1.0.4-preview-debug.apk`。构建时会检查签名、ARM64、16 KiB 对齐、模块入口和作用域。自行构建的调试包不能覆盖公开发布的签名包。

算法测试使用 Node.js 22.12 及以上。常规构建使用仓库中的 `native/analysis.js`，不需要在线下载模型。要对照上游重新测试分段，请将 [ManiaMapAnalyser 对应提交](https://github.com/LeoBlackMT/osumania_map_analyser/tree/cd8b1813caf44d69742c322ff52b3a33732c7288) 的源码放到 `build/mma` 下，确认有 `build/mma/ManiaMapAnalyser by Leo_Black/js`，再执行 `node tests/test_live.mjs`。更新 JS 包时还需要 esbuild 和 `python engine/bundle.py`。

`tests/test_library.py` 和 `tests/test_rating_cache.py` 依赖本地 Gradle 缓存中的 Gson 2.10.1。部分交叉验证脚本依赖另外准备的 PC 版 MalodyV 卡片视图 v2.8.10、上游模型和工具，这些文件未随仓库分发。
