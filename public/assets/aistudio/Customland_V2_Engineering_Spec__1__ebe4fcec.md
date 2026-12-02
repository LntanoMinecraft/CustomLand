# CustomLand v2 工程重构技术规格书（AI Studio 实施文档）

> **文档角色**：本项目专属的**业务与架构技术规格书**。请将本文档与配套的通用工程规范（如 `Lntano Android M3 Expressive Design System.md` 及其他通用工程文档）一同提交给 AI Studio（Gemini）进行完整代码生成：
> - **本文档负责**：业务架构、Root/无障碍双模截屏、本地离线 OCR + 云端混合识别、通知直通提取、Android 16/17 Live Updates 与 HyperOS 焦点通知、Room 持久化、页面功能明细及项目专属 CI/CD 约定。
> - **设计规范文档负责**：全局 UI 视觉语言、Google Sans Flex 圆角字体（`ROND = 100`）与 `tnum`、悬浮胶囊导航栏、7 色色盘、纯白底柔光渐变自适应图标、关于页骨架与去 AI 味文案红线。

---

## 一、项目定位、代码继承与实施红线

### 1.1 项目背景与包名规范
- **项目名称**：CustomLand（中文副称可保留「灵动取件」或沿用 CustomLand，图标与文案保持极简克制）
- **仓库地址**：`https://github.com/LntanoMinecraft/CustomLand`（Fork 自已停更的 `MUKAPP/CustomLand`，继续遵循 **BSD 3-Clause** 开源协议，并在关于页/LICENSE 中保留原作者致谢）
- **包名与命名空间**：全面迁移为 **`com.lntano.customland`**（`applicationId = "com.lntano.customland"`，`namespace = "com.lntano.customland"`，彻底移除原包名目录与引用）；外部触发 Intent Action 同步统一为 **`com.lntano.customland.TRIGGER_SCREENSHOT`**（透明跳板 `TriggerActivity`）。
- **核心定位**：面向快递取件码、外卖取餐码、排队号与票务凭证的极速提取与“上岛”常驻工具。通过**本地离线 OCR 快路径 + 云端多模态兜底 + 通知直通提取 + Root 无感截屏**，实现毫秒级离线提取与原生 Android 16/17 Live Updates / HyperOS 焦点通知展示。

### 1.2 AI Studio 代码生成硬性红线
1. **完整可编译交付**：严禁输出 `TODO`、省略号、`...`、伪代码或未实现占位方法；所有类、资源文件、Gradle 脚本、Proguard 规则与 GitHub Actions 工作流均须完整可编译。
2. **彻底清除旧版技术债**：
   - 废弃原仓库全部 XML 布局、ViewBinding、`RecyclerView`、`BlurView`、`Longan` 与 `material:1.14.0-alpha09`，全面重构为 **Kotlin + Jetpack Compose + Material Design 3 Expressive + MVVM（单向数据流）**。
   - 彻底拆除原 `NotificationHandler.kt` 中的存储耦合，**严禁在主线程或通知构建路径中使用 `runBlocking`**，严禁读写非线程安全集合。
   - 清理原 `AndroidManifest.xml` 中多余的 `<uses-permission android:name="android.permission.BIND_ACCESSIBILITY_SERVICE" />`（仅在 `<service>` 声明 `android:permission`）以及滥用的 `tools:ignore`。
3. **规则冲突优先级**：UI 视觉、动效、导航栏、图标与文案严格遵循配套设计规范；业务逻辑、底层实现、预设服务商及 CI 构建配置严格遵循本文档。

---

## 二、技术栈与 Gradle 构建基线

| 配置项 | 规格要求 |
| :--- | :--- |
| **包名 / Namespace** | `com.lntano.customland` |
| **SDK 基线** | `minSdk = 30`（Android 11+），`compileSdk = 36`，`targetSdk = 36` |
| **语言与编译** | Kotlin `2.2.x` / `2.3.x`，JVM Target `17`（或与 AGP 兼容的 `11`/`17`），启用 `compose = true`、`buildConfig = true` |
| **ABI 过滤** | `ndk { abiFilters += listOf("arm64-v8a") }`（确保体积精简；Debug 变体可选附加 `x86_64`） |
| **混淆与瘦身** | `release` 强制开启 `isMinifyEnabled = true` 与 `isShrinkResources = true`，配置完整 `proguard-rules.pro` |
| **核心依赖** | Jetpack Compose BOM + Material 3（支持 Expressive 与 Dynamic Color）、`navigation-compose`、`lifecycle-viewmodel-compose` |
| **本地离线 OCR** | `com.google.android.gms:play-services-mlkit-text-recognition-chinese`（Unbundled 模式，APK 增量 < 100 KB；并封装接口层便于后续切换其他引擎） |
| **网络与序列化** | `com.squareup.okhttp3:okhttp` + `org.jetbrains.kotlinx:kotlinx-serialization-json`（替代原手写 `HttpURLConnection`） |
| **Root 管理** | `com.github.topjohnwu.libsu:core`（单例常驻 Root Shell，严禁每次命令重新 `Runtime.exec("su")`） |
| **数据存储** | `androidx.room`（KSP 注解处理，存储历史记录与诊断日志）+ `androidx.datastore:datastore-preferences`（常规配置）+ Android Keystore / `EncryptedSharedPreferences`（加密存储云端 API Key） |

### 2.1 标准包结构规划

```text
app/src/main/java/com/lntano/customland/
├── CustomLandApp.kt                 # Application，初始化 libsu、通知通道、依赖容器
├── TriggerActivity.kt               # 透明无历史跳板（响应 TRIGGER_SCREENSHOT & ACTION_SEND 图片分享）
├── data/
│   ├── db/                          # Room Database, PickupRecordEntity, ExtractionLogEntity, DAO
│   ├── prefs/                       # SettingsDataStore, SecureKeyStore (API Key 加密)
│   └── repository/                  # PickupRepository, SettingsRepository
├── core/
│   ├── root/                        # RootSessionManager (libsu), RootPermissionHelper, ForegroundAppResolver
│   ├── capture/                     # ScreenCaptureManager, RootScreencapEngine, AccessibilityCaptureEngine, ImagePreprocessor
│   ├── ocr/                         # LocalOcrEngine (ML Kit Chinese), PickupRuleParser (本地正则与打分器)
│   ├── ai/                          # CloudAiRecognizer (OkHttp OpenAI 兼容多服务商客户端与 Schema 校验)
│   ├── pipeline/                    # ExtractionCoordinator (统一编排：预处理 -> 本地快路径 -> 云端兜底 -> 落库 -> 上岛)
│   └── notification/                # IslandNotificationManager, LiveUpdateBuilder (Android 16+), HyperOsFocusAdapter, NotificationActionReceiver
├── service/
│   ├── ScreenshotAccessibilityService.kt   # 标准模式无障碍截屏服务
│   ├── ScreenshotTileService.kt            # 快捷设置磁贴（收起面板后延迟 280ms 触发截屏）
│   └── PickupNotificationListenerService.kt # 通知直通提取服务（免截屏自动上岛）
└── ui/
    ├── theme/                       # M3 Expressive Theme, Google Sans Flex ROND=100, 7 色盘
    ├── navigation/                  # 底部悬浮胶囊导航栏 + NavigationRail 宽屏适配
    ├── home/                        # 取件主页（活跃卡片、历史记录、手动触发）
    ├── engine/                      # 识别引擎页（策略切换、本地规则、云端模型、通知监听配置）
    ├── settings/                    # 设置页（运行模式、一键静默授权、外观、隐私清理、关于入口）
    ├── detail/                      # 识别详情与调试页（截图预览、OCR 原文、AI 耗时与 JSON、脱敏复制）
    └── about/                       # 标准独立关于二级页（严格按设计规范）
```

---

## 三、双模式运行架构与 Root 高阶能力

应用提供 **「标准模式（无障碍）」** 与 **「Root 极速模式」** 两种运行模式，用户可在设置页通过分段选择器切换；切换至 Root 模式时立即执行 `Shell.getShell().isRoot` 探针检测，无授权则平滑回弹至标准模式并弹出 Snackbar 说明。

### 3.1 Root 模式核心能力清单
1. **彻底“去无障碍化”的无感截屏（`RootScreencapEngine`）**：
   - 开启 Root 模式后，**无需开启系统无障碍服务**（避免无障碍引起的列表掉帧、辅助图标常驻与部分应用风控），并可直接绕过 `FLAG_SECURE` 截取受保护的票务/小程序页面。
   - **主路径（原始像素内存管道）**：通过常驻 Root Shell 或子进程直接读取 `screencap` 无参数原始输出流至内存（解析前 12/16 字节头部：`width`、`height`、`format`、`colorspace`，直接构造 `ARGB_8888` `Bitmap`），全程**零磁盘写入**，目标耗时 **50–120 ms**。
   - **自动回退路径**：若某些定制 ROM 的 `screencap` 头部格式异常导致解码失败，自动无缝回退至 `screencap -p` 内存 PNG 流解码（仍不落盘）。
2. **一键静默权限配置（`RootPermissionHelper`）**：
   - 在设置页提供「一键配置系统权限」按钮，点击后在 IO 线程顺序执行并返回每项检测状态：
     - `pm grant com.lntano.customland android.permission.POST_NOTIFICATIONS`
     - `appops set com.lntano.customland POST_PROMOTED_NOTIFICATIONS allow`（兼容 Android 16+ 推广通知权，执行失败时自动引导至系统授权页）
     - 授予通知监听服务权限（仅当用户开启“通知直通提取”时写入 `enabled_notification_listeners` 且严格保留原有已启用列表，严禁覆盖清空其他应用的监听服务）
     - `dumpsys deviceidle whitelist +com.lntano.customland`（加入电池优化白名单）
3. **栈顶应用上下文感知（`ForegroundAppResolver`）**：
   - 截屏瞬间通过常驻 Root Shell 读取当前栈顶前台应用包名（解析 `dumpsys activity activities` 中的 `mResumedActivity` / `topResumedActivity`），写入 `PickupRecordEntity.sourcePackage`。
   - 收益：通知栏可展示来源应用标识，且点击通知上的「打开原应用」可直接通过 `PackageManager.getLaunchIntentForPackage` 跳回对应的菜鸟、丰巢、微信或美团页面。
4. **Root 失败降级保障**：若运行期间 Root 权限失效，自动捕获异常并提示用户重新授权或切换回无障碍模式，绝不静默崩溃。

### 3.2 标准无障碍模式与多入口触发
- **标准无障碍截屏（`AccessibilityCaptureEngine`）**：调用 `AccessibilityService.takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, callback)`，读取 `HardwareBuffer` 转为软件 `Bitmap` 后立即 `close()` 释放原生缓冲，避免内存泄漏。
- **全部触发入口**：
  1. **快捷设置磁贴（`ScreenshotTileService`）**：点击后调用 `startActivityAndCollapse`（Android 14+ 使用 `PendingIntent` 重载）拉起透明 `TriggerActivity`，等待面板完全收起（可配置延迟，默认 `280ms`）后截屏。
  2. **外部 Intent 触发（`TriggerActivity`）**：响应 `com.lntano.customland.TRIGGER_SCREENSHOT`，供背面敲击、快捷手势或 Tasker 调用。
  3. **系统分享菜单识图**：`TriggerActivity` 同时接收 `ACTION_SEND`（`mimeType = "image/*"`），用户可将相册或微信里的任意截图直接“分享到 CustomLand”进行提取。
  4. **应用内手动选图**：首页提供系统 Photo Picker（`PickVisualMedia`，零存储权限）入口，随时选择截图测试或提取。

---

## 四、混合识别管线与通知直通提取

### 4.1 屏幕截图预处理（`ImagePreprocessor`）
1. **自动裁边**：按屏幕高度裁切顶部约 `5%`（状态栏区域，避免把时间 `20:48`、电量 `85%` 误识为取件码）和底部约 `4%`（手势导航条区域）。
2. **尺寸缩放**：将长边等比缩放到 `<= 1280px`（在保持汉字与数字清晰的前提下把 OCR 与网络传输耗时减半）。
3. **隐私存储策略**：
   - 默认**仅内存处理，不保存截图文件**。
   - 仅当用户在设置中显式开启「保存调试截图」时，异步以 `WEBP_LOSSY`（质量 80）存入 `context.filesDir/screenshots/`，并按设置自动清理（默认保留最近 20 张或超过 7 天自动删除）。

### 4.2 识别策略三档模式
用户可在「引擎」页自由切换：
- **`HYBRID_LOCAL_FIRST`（默认，本地优先）**：先走本地离线 OCR + 规则引擎；若命中高置信度凭证（`confidence >= 0.80`），立即完成上岛，**零网络请求**；若未命中或置信度不足，自动平滑降级至云端模型。
- **`LOCAL_ONLY`（纯本地离线）**：完全不发出任何网络请求，极致隐私与省流。
- **`CLOUD_VISION`（云端视觉直识）**：直接将预处理后的截图发送至配置的多模态视觉模型，适合复杂海报/非标准排版。

### 4.3 本地离线 OCR 与结构化规则引擎（`LocalOcrEngine` + `PickupRuleParser`）
- **OCR 引擎**：调用 `TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())`，获取完整文本块列表（含每块文字与 `boundingBox` 坐标）。
- **核心识别场景与正则规则**：
  - **快递取件码**：匹配常见驿站/快递柜格式，例如 `1-2-3045`、`A1-02-108`、`23-4-1502`、`6~8 位纯数字取件码`（必须结合邻近关键词如 `取件码`、`提货码`、`菜鸟`、`丰巢`、`兔喜`、`驿站`、`快递柜`、`货架`、`凭码` 触发，严禁无上下文裸抓手机号或订单号）。
  - **外卖 / 饮品取餐码**：匹配 `取餐码`、`取餐号`、`排号`、`餐号` 附近的字母+数字或短数字（如 `A032`、`C18`、`#42`、`805`），自动提取品牌/门店名（如瑞幸、霸王茶姬、麦当劳、美团外卖、淘宝闪购等）。
  - **票务 / 排队 / 核销码**：匹配 `座位号`、`检票口`、`登机口`、`排队号`、`核销码`、`验证码`（默认过滤银行/登录短信验证码，避免误上岛）。
- **结构化输出模型（`ExtractionResult`）**：
  ```kotlin
  @Serializable
  data class ExtractionResult(
      val category: RecordCategory,      // EXPRESS, FOOD, QUEUE, TICKET, OTHER
      val code: String,                  // 核心凭证，如 "3-2-4018" 或 "A032"
      val merchant: String,              // 驿站/门店/平台名，如 "菜鸟驿站"、"瑞幸咖啡"
      val shortTitle: String,            // 胶囊短标题（<= 12 字符），如 "取件 3-2-4018"
      val detailInfo: String,            // 补充信息（如地址、快递公司、柜号、桌号）
      val buttonText: String = "已取件",  // 主操作按钮文案
      val confidence: Float,             // 置信度 0f..1f
      val engineUsed: EngineType         // LOCAL_OCR, LOCAL_NOTIFICATION, CLOUD_VISION, CLOUD_TEXT
  )
  ```

### 4.4 云端模型引擎（`CloudAiRecognizer`）
- 使用 **OkHttp** 实现统一 OpenAI 兼容客户端，内置以下服务商一键预设（仅预填 Endpoint URL 与默认模型名，API Key 由用户自行填写并加密保存）：

| 服务商预设 | OpenAI 兼容端点（Endpoint） | 默认推荐模型 | 适用模式 |
| :--- | :--- | :--- | :--- |
| **阿里云百炼（Qwen）** | `https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions` | 视觉：`qwen-vl-plus` / 文本：`qwen-plus` | 视觉直识 & 本地 OCR + 文本精炼 |
| **DeepSeek** | `https://api.deepseek.com/chat/completions` | `deepseek-chat` | 本地 OCR + 云端文本精炼（纯文本模型） |
| **智谱 AI** | `https://open.bigmodel.cn/api/paas/v4/chat/completions` | `glm-4v-flash` | 视觉直识 & 文本精炼 |
| **硅基流动** | `https://api.siliconflow.cn/v1/chat/completions` | `Qwen/Qwen2.5-VL-7B-Instruct` | 视觉直识 & 文本精炼 |
| **Google Gemini** | `https://generativelanguage.googleapis.com/v1beta/openai/chat/completions` | `gemini-2.5-flash` | 视觉直识 & 文本精炼 |
| **自定义端点** | 用户手填（兼容 Ollama / OneAPI / 中转站） | 用户手填 | 自由选择 |

- **两阶段云端模式升级**：支持两种云端调用方式：
  1. **视觉直识**：发送压缩后的 Base64 图像 + 强约束 JSON System Prompt（当所选预设为纯文本服务商如 DeepSeek 时，UI 应自动提示或切换为“本地 OCR + 云端文本精炼”模式）。
  2. **本地 OCR + 云端文本精炼（省流模式）**：先用本地 ML Kit 提取纯文本，再仅将纯文本发给文本模型（如 DeepSeek / Qwen-Plus）做结构化抽取，彻底替代原项目耗时的“云端视觉 OCR + 云端文本”双次云端调用。
- **超时与容错**：配置 `connectTimeout = 10s`、`readTimeout = 25s`，支持自动剥离 Markdown ```json 代码块包裹，解析失败时记录完整诊断日志但不崩溃。

### 4.5 通知直通全自动提取（`PickupNotificationListenerService`）
- **默认关闭，用户按需开启**（Root 模式下可一键静默授权，非 Root 模式引导至系统“通知使用权”设置）。
- 收到系统通知时：
  1. 跳过自身包名（`com.lntano.customland`）与持续型系统通知。
  2. 按用户配置的监听范围过滤（默认覆盖短信、菜鸟、微信、支付宝、美团、淘宝、京东、顺丰等常见包名，支持自定义黑白名单）。
  3. 提取 `EXTRA_TITLE` + `EXTRA_TEXT` + `EXTRA_BIG_TEXT`，**仅送入本地 `PickupRuleParser` 解析**（严格本地执行，不上传云端）。
  4. **防抖去重**：若同一 `code` 在最近 30 分钟内已存在于活跃待取列表，则忽略重复触发；否则自动落库并直接推送上岛通知。

---

## 五、通知展示与交互闭环（Live Updates & HyperOS）

彻底解耦通知渲染层（`IslandNotificationManager`）与数据层（`PickupRepository`），所有读写操作通过协程在 `Dispatchers.IO` 异步执行。

### 5.1 Android 16/17 原生 Live Updates 优先适配（`LiveUpdateBuilder`）
- **权限与能力检测**：在 `API >= 36`（或兼容检查）上检测 `NotificationManager.canPostPromotedNotifications()`；未授权时在首页/设置页提供清晰跳转入口。
- **Promoted Ongoing Notification 构建规范**：
  - 使用 `NotificationCompat.Builder`，显式配置：
    - `setOngoing(true)`
    - `setRequestPromotedOngoing(true)`
    - `setShortCriticalText(result.shortTitle)`（严格控制在简短清晰的胶囊文本，例如 `3-2-4018` 或 `取餐 A032`，避免状态栏胶囊被系统截断）
    - `setContentTitle("${result.merchant} · ${result.code}")`
    - `setContentText(result.detailInfo)`
    - `setWhen(System.currentTimeMillis())`
    - 按 `RecordCategory` 区分矢量 `SmallIcon`（快递盒 / 餐杯 / 票务 / 通用标签）。
- **完整通知快捷操作（`NotificationActionReceiver`）**：
  1. **复制取件码**：点击后直接写入系统剪贴板并弹出短 Toast，**不关闭常驻通知**（方便在快递柜前粘贴或核对）。
  2. **已取件**：将 Room 数据库对应记录状态更新为 `PICKED_UP`，同步撤销该条通知。
  3. **打开原应用**（仅当 `sourcePackage` 存在时显示）：一键跳回来源 App。

### 5.2 小米 HyperOS 焦点通知兼容层（`HyperOsFocusAdapter`）
- 保留原仓库的 `notification_focus_protocol` 系统属性检测，将 `miui.focus.pics`、`miui.focus.param` 等私有参数构建完全隔离在独立适配器类中；仅在检测到 HyperOS 焦点协议且用户开启兼容开关时注入，确保不影响原生 Pixel / AOSP 的 Live Updates 渲染。

### 5.3 标准通知回退
- 在不支持 Live Updates 与 HyperOS 焦点通知的设备上，自动降级为高优先级常驻通知，保留全部三个快捷按钮（复制 / 已取件 / 打开原应用）。

---

## 六、数据模型与 Room 持久化

使用 Room 替代原 JSON 文件持久化，所有查询返回 `Flow` 驱动 Compose UI 实时更新：

| 数据表 | 核心字段 | 用途 |
| :--- | :--- | :--- |
| **`pickup_records`** | `id`, `category`, `code`, `merchant`, `shortTitle`, `detailInfo`, `status` (`ACTIVE` / `PICKED_UP` / `ARCHIVED`), `sourceType` (`SCREENSHOT` / `NOTIFICATION` / `SHARE`), `sourcePackage`, `engineUsed`, `screenshotPath` (可空), `notificationId`, `createdAt`, `updatedAt` | 首页待取卡片流、历史记录检索、防抖去重、一键重发上岛 |
| **`extraction_logs`** | `id`, `recordId` (可空), `triggerSource`, `engineUsed`, `durationMs`, `ocrRawText`, `aiRequestSummary`, `aiRawResponse`, `isSuccess`, `errorMessage`, `createdAt` | 详情调试页展示与脱敏诊断日志导出（滚动保留最近 100 条） |

---

## 七、界面结构与交互设计

全站严格遵循 **`Lntano Android M3 Expressive Design System.md`**（纯色调层级无硬边框、Google Sans Flex `ROND=100`、`tnum` 等宽数字、底部悬浮胶囊导航栏选中弹性展开、底部预留 `104dp + navigationBarsPadding()` 安全留白、去 AI 味文案）。

### 7.1 三大主导航 Tab
1. **取件（Home）**
   - **顶部运行状态条**：紧凑展示当前运行模式胶囊（`Root 极速` / `无障碍`）+ 识别引擎胶囊（`本地优先` / `纯本地` / `云端`）；若关键权限缺失，顶部展示一张克制的引导卡片（一键跳转或 Root 静默配置）。
   - **筛选芯片行**：`待取` / `已取` / `全部`（Edge-to-Edge 横向滚动防截断）。
   - **取件卡片（`PickupCard`）**：大圆角（`24.dp`）无边框 `surfaceContainer` 卡片；主视觉用醒目等宽数字（`tnum`）展示取件码/取餐码，辅以驿站/门店名、时间与来源标签；卡片底部提供直接操作按钮：`复制`、`重发上岛`（或 `已取件`），点击卡片进入 `DetailScreen`。
   - **快捷操作入口**：右上角或配合悬浮区提供「选图识别」入口；支持一键清理已取记录。
2. **引擎（Engine）**
   - **识别策略**：3 段式分段选择器（`本地优先` / `仅本地` / `仅云端`）。
   - **自动提取（通知直通）**：总开关 + 监听应用包名管理（预设快递/外卖/短信白名单 + 自定义增删）。
   - **本地规则引擎**：按类别开关（快递取件码 / 外卖取餐码 / 排队与票务），支持查看和自定义追加正则表达式。
   - **云端模型配置**：服务商预设（阿里云百炼 Qwen / DeepSeek / 智谱 AI / 硅基流动 / Google Gemini / 自定义）、Base URL、加密 API Key 输入框、模型名、调用方式（`视觉直识` / `本地 OCR + 云端文本`）、自定义提示词编辑，以及「测试连通性」按钮（实时返回延迟毫秒数）。
3. **设置（Settings）**
   - **运行模式**：分段切换 `标准无障碍` / `Root 极速`，Root 模式下展示「一键静默配置权限」与状态自检列表（通知权、推广通知权、通知监听、电池白名单）。
   - **截屏与通知**：磁贴收起延迟滑块（`150ms–600ms`）、状态栏自动裁边开关、HyperOS 焦点通知兼容开关、调试截图留存策略（默认关闭 / 保存最近 20 张）与一键清空缓存。
   - **外观**：遵循统一设计规范（深浅色 3 段选择、动态取色开关、7 色圆形色盘、语言切换）。
   - **关于入口**：底部放置标准「关于 CustomLand」入口卡片，进入独立 `AboutScreen`（展示 `v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})`、GitHub 仓库 `https://github.com/LntanoMinecraft/CustomLand` 与酷安主页 `https://www.coolapk.com/u/34054336`）。

### 7.2 独立二级页
- **详情与调试页（`DetailScreen`）**：自动隐藏底部悬浮导航栏；展示大号取件码与编辑修正功能、原始截图缩略图（若开启保存）、本地 OCR 原文、耗时统计（`tnum`，单位 `ms`）、云端 JSON 响应与「复制脱敏诊断日志」按钮（自动抹除 API Key）。

### 7.3 应用图标语义（对齐设计规范第五节）
- 遵循 **2026 新版 Google 纯白底（`#FFFFFF`）+ 中心 `46dp × 46dp` 安全区 + 无描边实心柔光渐变叠层**标准：
- **图形语义**：一个大圆角竖向/横向卡片（代表取件凭证），上方交叠一枚清透亮蓝 → 谷歌蓝 → 柔紫蓝渐变的横向悬浮胶囊条（代表灵动岛 / Live Updates 胶囊），提供配套纯白负空间 `ic_launcher_monochrome.xml` 与完整 `mdpi`–`xxxhdpi` 回退 PNG。

---

## 八、ProGuard 与 GitHub Actions CI/CD 规范

1. **R8 混淆规则（`app/proguard-rules.pro`）**：
   - 保留 `kotlinx.serialization` 注解与序列化器（`$$serializer`、`Companion`）。
   - 保留 Room Entity/DAO 生成类、OkHttp/Okio 相关规则及 ML Kit Text Recognition 反射入口，避免 Release 包运行时出现 `ClassNotFoundException` 或 JSON 解析为空。
2. **双轨 CI 工作流（`.github/workflows/android-ci.yml`）**：
   - 使用 `actions/setup-java@v5`（Temurin JDK 17/21）与 `gradle/actions/setup-gradle@v4`（`gradle-version: wrapper`），直接执行 `gradle` 命令。
   - `push` 到 `main` 分支：编译 Debug APK，版本号 `dev-<7位SHA>`，`versionCode = 10 + GITHUB_RUN_NUMBER`，上传至 Actions Artifact。
   - `release: types: [published]`：读取 GitHub Secrets（`SIGNING_KEY_BASE64`、`SIGNING_STORE_PASSWORD`、`SIGNING_KEY_ALIAS`、`SIGNING_KEY_PASSWORD`）还原 `.jks` 密钥库，以 Tag（去 `v` 前缀）作为 `versionName`，编译 R8 签名 Release APK，生成 `.sha256` 校验文件并自动上传至对应 Release 附件区。
   - `app/build.gradle.kts` 配置 `lint { checkReleaseBuilds = false; abortOnError = false }`，构建命令附带 `--no-configuration-cache`。
