# CustomLand

> [!NOTE]
> 本仓库基于已停止维护的 [MUKAPP/CustomLand](https://github.com/MUKAPP/CustomLand) 进行二次维护与 v2.0 架构全面重构（包名已独立迁移至 `com.lntano.customland`，保留 BSD 3-Clause 开源协议与原作者致谢）。

CustomLand 是一款面向 Android 的快递取件码、外卖取餐码、排队叫号与票务凭证极速提取工具，支持将提取结果以 **Android 16+ 原生 Live Updates（实时更新胶囊）** 或 **小米 HyperOS 焦点通知** 形态常驻展示，并支持一键复制、标记已取与跳回原应用。

v2.0 采用**本地离线优先 + 云端多模型兜底 + 通知直通提取**的混合架构：

- **本地离线快路径**：内置 Google ML Kit 中文离线 OCR 与本地正则规则引擎，常见菜鸟、丰巢、外卖页面毫秒级离线出结果，零流量且保护隐私。
- **云端多模态 / 文本精炼兜底**：本地未命中或复杂排版时自动回退至 OpenAI 兼容接口（支持视觉直识与“本地 OCR + 云端文本精炼”两种调用方式），支持思考强度（Thinking Effort）调节与自动拉取 `/models` 模型列表。
- **通知直通自动上岛**：可选开启通知监听服务，收到快递或外卖推送/短信时纯本地解析取件码，免截屏自动上岛。

## 功能特性

- **双模截屏引擎**：
  - **Root 极速模式**：基于 `libsu` 常驻会话通过内存管道直接调用 `screencap`（零磁盘写入、可绕过 `FLAG_SECURE`、无需常驻无障碍服务），支持自动静默补齐所需权限与栈顶来源应用感知。
  - **标准无障碍模式**：免 Root 使用 Android 11+ 无障碍原生 `takeScreenshot` 截屏。
- **多入口触发**：支持快捷设置磁贴、外部 Intent（`com.lntano.customland.TRIGGER_SCREENSHOT`）、系统分享菜单识图、应用内 Photo Picker 选图以及通知直通自动提取。
- **本地离线 OCR + 云端混合引擎**：支持「本地优先 / 仅本地 / 仅云端」三档策略，内置阿里云百炼（Qwen）、DeepSeek、智谱 AI、Google Gemini、硅基流动及自定义 OpenAI 兼容端点预设。
- **思考强度控制与模型自动拉取**：支持按服务商动态注入思考强度参数（默认 / 关闭 / 低 / 中 / 高），遇 HTTP 400 自动降级重试；支持一键 `GET /models` 拉取远端可用模型列表。
- **原生 Live Updates 与 HyperOS 焦点通知**：优先适配 Android 16/17 `POST_PROMOTED_NOTIFICATIONS` 实时更新胶囊，独立隔离 HyperOS 焦点通知兼容层；通知支持「复制」「已取件」「打开原应用」快捷操作。
- **全局运行日志中心**：内置独立日志页面，分类记录软件运行、权限/Root 设置与脱敏后的云端 API 调用详情（含思考过程），支持搜索筛选、一键复制与 SAF 导出。
- **Material Design 3 Expressive 界面**：全面采用 Jetpack Compose 重构，支持动态取色、7 色自定义色盘、深浅色切换、无边框色阶卡片与列表选择弹窗交互。

## 适用场景

- 快递取件码（菜鸟驿站、丰巢、兔喜、京东、顺丰等）
- 外卖与饮品取餐码（美团、淘宝、瑞幸、霸王茶姬等）
- 登机口、检票口、座位号与排队叫号
- 各类需要从屏幕或通知中提取核心凭证并常驻展示的场景

## 运行要求

- Android 11 及以上（推荐 Android 16 / 17 以获得完整原生 Live Updates 体验）
- 最低 SDK：30
- 编译 SDK：36
- Target SDK：36
- JDK 17

## 技术栈

- Kotlin + Jetpack Compose + Material Design 3 Expressive
- Kotlin Coroutines & Flow
- Room（取件记录、提取详情与全局日志持久化）
- DataStore Preferences + Android Keystore（加密存储 API Key）
- Google ML Kit Text Recognition（Chinese，Unbundled）
- OkHttp + Kotlinx Serialization
- libsu（单例常驻 Root Shell）
- Coil（Compose 图像加载）
- Gradle Kotlin DSL + R8 代码混淆与资源压缩

## 工作流程

1. 用户通过快捷磁贴、外部 Intent、系统分享/选图，或收到已监听应用的快递/外卖通知触发提取。
2. 截屏链路根据运行模式选择 **Root 内存管道 `screencap`** 或 **无障碍 `takeScreenshot`**，并对图像自动裁边（剔除状态栏/导航条）与缩放。
3. `ExtractionCoordinator` 按当前策略执行提取：
   - **本地优先 / 仅本地**：先由 ML Kit 本地离线 OCR 与 `PickupRuleParser` 提取结构化凭证；高置信度直接命中。
   - **云端兜底 / 仅云端**：通过 `CloudAiRecognizer` 调用配置的视觉模型或“本地 OCR + 云端文本精炼”接口（按需附带思考强度参数）输出标准 JSON。
4. 结果写入 Room 数据库，并由 `IslandNotificationManager` 渲染为 Android 16+ Live Updates、HyperOS 焦点通知或标准常驻通知。
5. 用户可在通知栏直接复制取件码、跳回原应用或标记已取，也可在应用内查看历史、提取详情与全局脱敏运行日志。

## 快速开始

### 1. 下载安装

前往本仓库的 [Releases](https://www.google.com/search?q=https://github.com/LntanoMinecraft/CustomLand/releases) 页面下载最新正式签名的 `*-release.apk` 安装。

### 2. 从源码构建

```bash
git clone https://github.com/LntanoMinecraft/CustomLand.git
cd CustomLand
```

构建调试包：

```bash
./gradlew assembleDebug
```

构建正式包（开启 R8 混淆与资源压缩）：

```bash
./gradlew assembleRelease
```

### 3. 首次配置

1. **Root 设备**：在「设置」中切换至「Root 极速模式」并授予 Root 权限，应用将自动静默补齐通知、推广通知、通知监听与电池白名单权限，无需开启无障碍服务。
2. **非 Root 设备**：保持「标准无障碍模式」，按首页提示授予通知权限、无障碍服务权限（及可选的通知使用权）。
3. **可选云端配置**：本地离线 OCR 开箱即用；如需云端兜底，在「引擎 → 云端模型」中选择服务商预设、填入 API Key，可点击「模型名称 → 获取列表」自动拉取可用模型并测试连通性。

## 使用说明

### 方式一：快捷设置磁贴

将 CustomLand 磁贴添加到系统快捷设置面板，在取件码/取餐码页面下拉点击即可触发识别并上岛。

### 方式二：外部 Intent 调起

应用导出了透明跳板 `TriggerActivity`，供背面敲击、手势软件、Tasker 或 `adb` 触发。

- **包名**：`com.lntano.customland`
- **Action**：`com.lntano.customland.TRIGGER_SCREENSHOT`

示例：

```bash
adb shell am start -n com.lntano.customland/.TriggerActivity -a com.lntano.customland.TRIGGER_SCREENSHOT
```

### 方式三：通知直通与图片分享

- 在「引擎」页开启「自动提取通知凭证」并通过「监听应用」列表勾选快递、外卖或短信应用后，收到取件推送时纯本地自动解析上岛。
- 也可在相册或微信中直接将截图通过系统「分享」发送给 CustomLand，或在首页点击「选图识别」。

## 配置说明

- **识别策略**：支持 `本地优先`（默认）、`仅本地离线`、`仅云端` 三档切换。
- **云端服务商预设**：内置阿里云百炼（Qwen）、DeepSeek、智谱 AI、Google Gemini、硅基流动及自定义 OpenAI 兼容端点；支持**视觉直识**与**本地 OCR + 文本精炼**双模式。
- **思考强度（Thinking Effort）**：支持 `默认 / 关闭 / 低 / 中 / 高`（默认关闭以追求低延迟），自动适配阿里云百炼 `enable_thinking` + `thinking_budget`、智谱 `thinking` 及通用 `reasoning_effort`，遇到不兼容的 400 响应自动降级重试。
- **模型自动拉取**：在模型列表弹窗中支持通过推导 `/models` 端点一键抓取当前服务商的可用模型。

## 权限说明

- `android.permission.POST_NOTIFICATIONS`：展示取件码通知与状态提示。
- `android.permission.POST_PROMOTED_NOTIFICATIONS`：适配 Android 16+ 原生 Live Updates 实时更新胶囊。
- `android.permission.INTERNET`：仅在使用云端模型兜底、连通性测试或拉取模型列表时使用（纯本地模式零联网）。
- `android.permission.FOREGROUND_SERVICE`：保障截屏与提取流程稳定执行。
- **无障碍服务（可选）**：仅非 Root 标准模式截屏需要。
- **通知使用权（可选）**：仅开启「通知直通自动提取」时需要，解析全程在本地完成。

## Root 模式说明

Root 权限为完全可选项，开启后可解锁以下体验：

- **去无障碍化截屏**：直接走常驻 `libsu` + `screencap` 内存管道截屏，免开无障碍服务，可截取 `FLAG_SECURE` 受保护页面。
- **默认自动静默授权**：开启或启动检测到权限缺失时自动补齐通知、推广通知、通知监听（安全追加不覆盖其他应用）与电池白名单，所有命令与退出码均记入日志中心。
- **前台应用感知**：截屏时同步记录栈顶应用包名，支持在通知栏点击「打开原应用」一键返回。

## 数据存储与隐私

- **取件记录与运行日志**：本地 Room 数据库（`pickup_records`、`extraction_logs`、`app_logs`，全局日志自动滚动保留最近 500 条）。
- **配置与密钥**：常规配置存储于 DataStore Preferences；云端 API Key 经 Android Keystore 加密存储。
- **截图留存**：默认仅在内存中处理，**不落盘、不写入系统相册**；仅在用户主动开启「保存调试截图」时以 WebP 格式暂存至应用私有目录并自动过期清理。
- **日志脱敏**：所有落库、展示、复制及 SAF 导出的日志均经 `LogSanitizer` 自动抹除鉴权 Token、API Key 与超长 Base64 图像流。

## 项目结构

```text
app/src/main/java/com/lntano/customland/
├── CustomLandApp.kt                 # Application 入口，初始化 libsu、通知通道与日志底座
├── TriggerActivity.kt               # 外部 Intent 与系统图片分享透明跳板
├── data/
│   ├── db/                          # Room 数据库、实体（取件记录/识别日志/全局日志）与 DAO
│   ├── prefs/                       # DataStore 配置与加密 Key 存储
│   └── repository/                  # 数据仓库层
├── core/
│   ├── log/                         # AppLogger、LogSanitizer 与 SAF 日志导出
│   ├── root/                        # Root 会话管理、自动静默授权与栈顶应用解析
│   ├── capture/                     # Root 内存截屏、无障碍截屏与图像裁边预处理
│   ├── ocr/                         # ML Kit 中文离线 OCR 与本地规则打分引擎
│   ├── ai/                          # OkHttp 多服务商客户端、思考强度适配与 /models 拉取
│   ├── pipeline/                    # 统一混合识别编排器
│   └── notification/                # Android 16+ Live Updates 与 HyperOS 焦点通知适配
├── service/
│   ├── ScreenshotAccessibilityService.kt    # 标准模式无障碍截屏服务
│   ├── ScreenshotTileService.kt             # 快捷设置磁贴服务
│   └── PickupNotificationListenerService.kt # 通知直通提取服务
└── ui/
    ├── theme/                       # Material 3 Expressive 主题、字体与 7 色盘
    ├── components/                  # 无边框填充输入框、列表选择弹窗、悬浮胶囊导航栏
    ├── home/                        # 取件主页
    ├── engine/                      # 识别引擎与云端模型配置页
    ├── settings/                    # 设置与权限管理页
    ├── logs/                        # 全局运行日志中心
    ├── detail/                      # 记录详情与调试页
    └── about/                       # 独立关于页
```

## 致谢

- 原项目：**[MUKAPP/CustomLand](https://github.com/MUKAPP/CustomLand)**（原作者酷安：[@MUKAPP](https://www.coolapk.com/u/1105973)）
- 当前分支维护：**[LntanoMinecraft/CustomLand](https://github.com/LntanoMinecraft/CustomLand)**（维护者酷安：[@Lntano](https://www.google.com/search?q=https://www.coolapk.com/u/34054336)）

## License

本项目继续遵循原仓库的 **BSD 3-Clause License**，详见仓库根目录 `LICENSE` 文件。