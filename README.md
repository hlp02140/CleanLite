# 全盘清（CleanLite）

<p align="center">
  <strong>一款极致轻量化（~1.5 MB）的原生 Android 全量文件检索、查重与清理工具</strong>
</p>

<p align="center">
  <a href="https://github.com/hlp02140/CleanLite/actions/workflows/build-apk.yml">
    <img src="https://github.com/hlp02140/CleanLite/actions/workflows/build-apk.yml/badge.svg" alt="Build Android APK" />
  </a>
  <a href="https://github.com/hlp02140/CleanLite/releases/latest">
    <img src="https://img.shields.io/github/v/release/hlp02140/CleanLite?label=Release" alt="Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Android-7.0%20--%2015%20(API%2024--35)-3DDC84?logo=android&logoColor=white" alt="Android API 24-35" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <a href="./LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="MIT License" />
  </a>
</p>

---

## 为什么做 CleanLite？

手机自带的「垃圾清理」普遍只依赖系统 `MediaStore` 或硬编码规则，导致**第三方软件下载的音视频、图片、文档以及隐藏在 `.nomedia` 或 `Android/data` 里的缓存文件完全检索不出来**。

**全盘清（CleanLite）** 采用纯原生 Kotlin + Jetpack Compose 打造，无广告、无后台常驻、Release 包仅 **1.58 MB**，直接从文件系统底层解决「找不到、看不清、不敢删」三大痛点。

## 核心功能

| 模块 | 能力说明 |
| :--- | :--- |
| **全量目录直扫** | 直接遍历内部存储树（`/storage/emulated/0`），完全绕过 `.nomedia` 隐藏屏蔽，支持检索隐藏目录（非递归栈防爆栈 + 目录级 `Os.lstat` 防符号链接死循环） |
| **Shizuku 深度穿透与分身扫描** | 授权 Shizuku 后在独立特权进程穿透 `Android/data`、`Android/obb`、`Android/media` 及系统**应用分身空间**（如用户 `999` `/storage/emulated/999`），通过 `ParcelFileDescriptor.createPipe()` 管道实时流式回传进度，支持秒停与私有目录缩略图直出 |
| **本地快照持久化与时间节点** | 全盘扫描及全盘/单应用查重结果均以字符串池化 + GZIP 原子快照落盘保存并记录精确时间节点；切后台、杀后台或重启后秒级恢复无需重扫，删除/清缓存/卸载后自动同步更新快照，由用户按需决定是否重新扫描 |
| **全盘文件头魔数与聊天媒体识别** | 对 ≥ 512B 的无后缀或未识别缓存文件自动嗅探文件头魔数（跳过日志/数据库提速），支持 `.jpg_`/`.apk.1`/`.tmp` 改名还原；支持 QQ、微信、抖音聊天记录一键筛选、哈希分桶目录折叠、完整 `yyyy-MM-dd` 日期与「目录分组 / 全局平铺」排序 |
| **7 大全量分类 + 归属映射** | 覆盖 **图片 / 视频 / 音频 / 文档 / 压缩包 / 安装包 / 其他文件**；自动识别常见应用共享目录（含 `Pictures`/`Download`/`Movies`/`DCIM`）及本机已装应用名，清晰展示文件所属文件夹与软件 |
| **手机存储空间智能分析** | 环形占比图 + 多段彩色结构条可视化展示外存与系统内部占用，附带清理潜力诊断及「应用 Top 10 / 目录 Top 10 / 超大文件 Top 20」排行 |
| **后台重复文件一键清理（全盘 + 单应用）** | 三阶段精确查重（体积初筛 → 首尾 16KB 特征，≤16KB 小文件免二次哈希 → 全量 SHA-256，支持 Shizuku 就地算哈希）；全盘与各单应用结果独立缓存并保留各自时间节点，退出或切后台持续运行并挂载通知栏进度条 |
| **全盘应用与分身专项清理** | 分离展示 **有产生文件 / 应用分身 / 用户应用 / 系统应用 / 已卸载残留**，兼容国产 ROM「读取应用列表」限制；支持单应用/分身独立清缓存、查重、跳转系统存储与安全卸载 |
| **清理建议、风险预警与目录跳转** | 三档色标（建议清理 / 按需确认 / 高风险慎删），高风险文件删除前弹窗二次预警；支持一键跳转系统或第三方文件管理器（自动复制路径兜底） |

## 下载与安装

前往 [Releases 页面](https://github.com/hlp02140/CleanLite/releases/latest) 下载 `CleanLite-v2.4.0-release.apk`（约 1.58 MB），传至安卓手机直接安装即可。

### 权限说明

1. **所有文件访问权限（`MANAGE_EXTERNAL_STORAGE`）**：必需，用于绕过 `MediaStore` 直接扫描手机全部目录与执行删除。
2. **Shizuku 权限（可选，Android 11+ 强烈推荐）**：如需穿透扫描微信、QQ、Telegram 等位于 `Android/data` 与应用分身空间的私有文件，请先安装并启动 [Shizuku](https://shizuku.rikka.app/)（支持系统无线调试免 Root 启动），再在应用首页点击「去授权」。
3. **通知权限（`POST_NOTIFICATIONS`，可选）**：用于在全盘扫描或重复文件查重挂载后台运行时在状态栏展示实时进度通知。
4. **读取应用列表权限（`GET_INSTALLED_APPS`，国产 ROM 可选）**：如未启用 Shizuku 且系统拦截了应用列表读取，可在应用列表页点击「去授权」放行以完整显示所有已装应用。

## 项目结构

```text
app/src/main/
├── aidl/com/cleanlite/app/shizuku/
│   └── IStorageUserService.aidl         # Shizuku 特权进程 AIDL 接口
└── java/com/cleanlite/app/
    ├── CleanLiteApp.kt                  # Application 与 Coil 图片/视频/图标加载器
    ├── MainActivity.kt                  # 单 Activity 入口与权限/路由协调
    ├── model/FileModels.kt              # 文件、分类、重复组、应用/分身存储与风险模型
    ├── scanner/
    │   ├── StorageScanner.kt            # 全盘直扫、Shizuku 管道流式穿透与分身空间扫描引擎
    │   ├── ScanSnapshotStore.kt         # 字符串池化 + GZIP 原子二进制快照存储与删后裁剪
    │   ├── DuplicateScanner.kt          # 三阶段精确查重引擎（小文件免二次全量哈希）
    │   ├── FileHasher.kt                # 首尾采样 + 全量 SHA-256 哈希
    │   ├── AppInventoryScanner.kt       # 全盘主空间/分身应用与已卸载残留关联扫描
    │   ├── InstalledAppResolver.kt      # 抗 OEM 限制的多层已装应用解析器
    │   ├── ChatMediaDetector.kt         # QQ/微信/抖音聊天记录媒体目录识别器
    │   ├── DirectoryGrouper.kt          # 哈希分桶目录折叠与按排序模式重排引擎
    │   ├── CleanAdvisor.kt              # 清理建议与三档风险规则引擎
    │   ├── FolderMapper.kt              # 文件夹与归属软件映射（含多用户空间）
    │   ├── FileClassifier.kt            # 7 大类扩展名与 MIME 分类器
    │   ├── MagicSniffer.kt              # 文件头魔数嗅探器（含 SILK/AMR 语音）
    │   └── ScanLineCodec.kt             # ParcelFileDescriptor 流式编解码
    ├── service/
    │   └── ScanForegroundService.kt     # 后台扫描与查重前台进度通知服务
    ├── shizuku/
    │   ├── StorageUserService.kt        # Shizuku 独立进程服务（扫描/哈希/删除/多用户包/卸载）
    │   └── ShizukuBridge.kt             # Shizuku 绑定与生命周期桥接
    ├── util/
    │   ├── FileOpener.kt                # 元数据解析、系统打开与多 ROM 文件管理跳转
    │   ├── ShizukuThumbnailFetcher.kt   # Shizuku 媒体缩略图 / APK 与应用图标加载器
    │   └── Formatters.kt                # 体积、完整年月日时间与时长格式化
    ├── vm/CleanerViewModel.kt           # Application 级常驻状态管理、快照恢复与后台任务调度
    └── ui/                              # Jetpack Compose Material 3 界面
```

## 本地构建与测试

### 环境要求

- JDK 17（如 Eclipse Temurin 17）
- Android SDK（`compileSdk 35`、`build-tools 35.0.0`）
- Gradle 8.9（或 Android Studio Ladybug 2024.2+）

> **Windows 提示**：本地编译时请将项目放在**纯英文路径**下，避免 Windows 版 `aidl.exe` 将中文路径以 GBK 写入 `.d` 依赖文件导致 AGP UTF-8 解析报错。

### 常用命令

```bash
# 运行全部单元测试
gradle testDebugUnitTest

# 构建 Debug 与 R8 压缩版 Release APK
gradle assembleDebug assembleRelease
```

### GitHub Actions 自动构建与发版

- 推送到 `main` / `master` 或发起 PR 时自动运行单元测试并构建 APK 产物；
- 推送 `v*` 格式标签（如 `v2.1.0`）时自动运行测试、编译 APK 并发布到 GitHub Releases。

## 隐私与安全声明

- 本项目**完全离线运行**，无任何网络请求权限（`INTERNET` 未声明）、无数据上报、无广告 SDK。
- 批量删除采用「二次确认直接永久删除」，请务必留意高风险预警提示（如相机原片、数据库与数据包），删除前建议点击文件预览确认用途。

## 参与贡献

欢迎提交 Issue 反馈机型兼容性问题或发起 Pull Request，详见 [CONTRIBUTING.md](./CONTRIBUTING.md)。版本变更记录请参阅 [CHANGELOG.md](./CHANGELOG.md)。

## 开源协议

本项目基于 [MIT License](./LICENSE) 开源。
