# AppLabelExporter

通过 Android `PackageManager` 读取手机已安装应用的名称，并导出 CSV。面向一加 13 等 Android 设备；APK 由 GitHub Actions 云端编译，Windows 电脑通过 ADB 拉取结果。

## 功能

- `PackageManager.getInstalledApplications()` 获取应用列表。
- `PackageManager.getApplicationLabel()` 读取 Android 当前配置/语言环境解析出的应用标签。
- 区分系统应用、更新过的系统应用和普通用户应用（更新过的系统应用仍归为系统应用）。
- 导出序号、应用名称、包名、应用类型、版本名称、版本号。
- CSV 使用 UTF-8 BOM，便于 Windows Excel 识别中文。
- Android 10 及以上写入公共 `Download/AppList.csv`；Android 8/9 使用应用专属外部目录。

## 云端编译

1. 将本项目文件放入 `NajmLew/AppLabelExporter` 仓库根目录。
2. 推送到 `main` 或 `master`，或在 GitHub 的 **Actions → Android APK Build → Run workflow** 手动运行。
3. 等待工作流成功。
4. 打开该次运行记录，在 **Artifacts** 下载 `AppLabelExporter-debug`，解压得到 `app-debug.apk`。

编译环境：JDK 17、Gradle 8.7、Android Gradle Plugin 8.6.1、compileSdk 35。

## 手机端准备

1. 一加 13 开启开发者选项和 USB 调试。
2. USB 连接电脑，并在手机弹窗中允许 USB 调试。
3. 安装 APK。首次启动会自动导出；也可以点“重新导出 CSV”。
4. Android 10 及以上结果位于手机 `Download/AppList.csv`。

应用声明 `QUERY_ALL_PACKAGES`，用于完整枚举已安装应用。该权限可能受 Google Play 发布政策限制；本项目面向个人侧载使用，不以 Play 商店上架为目标。

## Windows 端导出

1. 准备能在本机 Windows 版本运行的 `adb.exe`（以及其所需 DLL）。
2. 从 Actions 下载 APK，放到 `windows` 文件夹并命名为 `app-debug.apk`。
3. 用 Windows PowerShell 运行：

```powershell
Set-ExecutionPolicy -Scope Process Bypass
cd .\windows
.\Install-And-Export.ps1
```

也可显式指定 ADB 和 APK：

```powershell
.\Install-And-Export.ps1 -Adb "C:\Android\platform-tools\adb.exe" -ApkPath ".\app-debug.apk"
```

结果保存在 `windows\output\AppList.csv`。

## Windows 10 32 位兼容性说明

APK 在 GitHub 云端编译，电脑不需要 Android Studio 或 JDK。真正需要在电脑运行的是 ADB 和 Windows PowerShell 5.1。

**注意：** Google 当前 Platform-Tools 的 Windows 包可能不适用于所有 32 位 Windows 10 环境。本仓库不捆绑未经验证的 adb.exe。请使用确认可在该电脑运行的 32 位 ADB 构建，并通过 `-Adb` 指定路径。若 `adb.exe` 报“不是有效的 Win32 应用程序”，需要更换 32 位构建；这不是 APK 的问题。

## 已知边界

- `getApplicationLabel()` 返回的是 Android 当前资源配置解析出的标签；如果某个应用没有提供中文资源，系统可能显示其默认语言名称，不会自动翻译。
- 部分系统组件可能没有普通桌面启动入口，但仍会出现在安装包列表中。
- 当前版本未做签名发布；Ace适合个人测试和侧载。
- 代码尚未在真实一加 13 设备上完成端到端验证。首次运行后请检查手机状态文字和 CSV 内容。

## 项目结构

```text
.github/workflows/android-build.yml
app/src/main/AndroidManifest.xml
app/src/main/java/com/najmlew/applabelexporter/MainActivity.java
app/build.gradle
build.gradle
settings.gradle
gradle.properties
windows/Install-And-Export.ps1
```
