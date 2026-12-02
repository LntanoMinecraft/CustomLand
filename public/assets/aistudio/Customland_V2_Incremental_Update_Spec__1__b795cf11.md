# CustomLand v2 增量改进整合规格书（AI Studio 一次性修订文档）

> **文档角色**：针对现有 `com.lntano.customland` 代码库的**全量增量迭代规格书**，一次性整合「云端模型思考强度」「全局运行/权限/云端 API 日志中心」「Root 默认自动静默授权」「全局列表选择交互模式」与「UI 视觉精修及关于页完善」五项改进。请直接基于当前工程完整落地，**严禁留存任何 `TODO`、省略号或未实现占位符**。

---

## 一、云端模型「思考强度（Thinking Effort）」配置与多服务商适配

### 1.1 配置枚举与持久化
- 在设置模型与 `SettingsDataStore` 中新增枚举 `ThinkingEffort`：`AUTO`（跟随默认）、`OFF`（关闭 / 极速，**默认值**，保证取件码提取低延迟）、`LOW`（低）、`MEDIUM`（中）、`HIGH`（高）。
- 持久化键名：`cloud_thinking_effort`，反序列化异常时安全回退至 `ThinkingEffort.OFF`。

### 1.2 多服务商请求协议层适配（`CloudAiRecognizer`）
选择 `AUTO` 时**不注入**任何思考参数；选择非 `AUTO` 时，按当前服务商 Endpoint 动态注入 JSON 请求字段：

| 服务商 / 端点特征 | `OFF`（关闭） | `LOW` / `MEDIUM` / `HIGH` |
| :--- | :--- | :--- |
| **阿里云百炼（`dashscope.aliyuncs.com`）** | `"enable_thinking": false` | `"enable_thinking": true`，附带 `"thinking_budget"`（低 `512`、中 `2048`、高 `4096`） |
| **智谱 AI（`bigmodel.cn`）** | `"thinking": { "type": "disabled" }` | `"thinking": { "type": "enabled" }` |
| **Google Gemini（OpenAI 兼容）、DeepSeek、硅基流动及自定义端点** | `"reasoning_effort": "none"` | `"reasoning_effort": "low"` / `"medium"` / `"high"` |

### 1.3 协议容错与响应分离
1. **HTTP 400 自动降级重试**：若远端接口因不识别思考字段返回 HTTP `400`，自动剥离思考参数后**静默重试 1 次**，并将降级事件写入云端 API 日志，确保取件码提取不中断。
2. **响应分离**：严格仅从 `choices[0].message.content` 解析取件码 JSON（自动剥离 Markdown 代码块）；若存在 `reasoning_content`，单独存入 `ExtractionLogEntity.reasoningContent` 与云端 API 日志，并在 `DetailScreen` 中以默认折叠的「模型思考过程」卡片展示。

---

## 二、全局运行、权限与云端 API 日志中心（独立 `LogScreen`）

### 2.1 统一日志底座与 Room 持久化
建立全局单例协程安全日志记录器 `AppLogger`（全量异步落库 `Dispatchers.IO`），写入 Room 新表 `app_logs`，自动滚动保留最近 **500 条**（超限时自动清理最旧记录）。

#### 数据表模型：`AppLogEntity`（`app_logs`）

| 字段名 | 类型 | 说明 |
| :--- | :--- | :--- |
| `id` | `Long`（自增主键） | 日志唯一 ID |
| `timestamp` | `Long` | 毫秒级时间戳 |
| `category` | `LogCategory` | `APP_RUNTIME`（软件运行）、`PERMISSION_SETTINGS`（权限与设置）、`CLOUD_API`（云端 API 推送与调用） |
| `level` | `LogLevel` | `DEBUG`、`INFO`、`WARN`、`ERROR` |
| `tag` | `String` | 模块短标签（如 `RootCapture`、`LocalOcr`、`LiveUpdate`、`CloudApi`） |
| `title` | `String` | 简短单行标题（20 字内） |
| `summary` | `String` | 关键摘要（耗时、命中码、命令退出码、HTTP 状态码） |
| `detailPayload` | `String?` | 完整脱敏详情（命令回显、异常堆栈、云端请求摘要与响应正文、`reasoning_content`） |
| `durationMs` | `Long?` | 耗时（毫秒，UI 以 `tnum` 展示） |
| `httpStatus` | `Int?` | 仅 `CLOUD_API` 记录 HTTP 状态码 |

### 2.2 三大日志全链路埋点与隐私脱敏（`LogSanitizer`）
1. **软件运行日志（`APP_RUNTIME`）**：应用初始化、截屏路径与耗时（Root 原始流 / PNG 回退 / 无障碍）、本地 OCR 耗时与规则命中、本地未命中回退云端原因、通知监听捕获与防抖跳过、Live Updates / HyperOS 焦点通知发送与点击 Action 回调。
2. **权限与系统设置日志（`PERMISSION_SETTINGS`）**：各权限自检快照（通知权、推广通知权、无障碍、通知监听、电池白名单）、Root 探针结果、Root 自动授权每条 Shell 命令（执行命令、退出码、stdout/stderr 回显），以及运行模式、识别策略、思考强度、服务商等关键设置变更记录。
3. **云端 API 推送与调用日志（`CLOUD_API`）**：覆盖每次云端识别与连通性测试——记录服务商、Endpoint、模型名、调用模式、`ThinkingEffort` 档位、是否触发 `400` 降级重试、HTTP 状态码、耗时（`ms`）、脱敏请求摘要（Base64 图片折叠为 `"[IMAGE_BASE64_OMITTED, WxH, XX KB]"`）、完整响应正文及 `reasoning_content` / 异常堆栈。
4. **全局脱敏红线**：所有日志在落库、展示、复制和导出前必须经 `LogSanitizer` 抹除 `Authorization: Bearer ...`、`api_key` 等明文密钥（仅保留首尾 4 位）。

### 2.3 独立日志页面（`LogScreen`）
- **入口**：在「设置」页新增「运行日志」入口行（展示 `tnum` 总条数或异常徽章与 `>`），点击进入独立二级页（自动隐藏底部悬浮导航栏）；引擎页「测试连通性」失败提示支持一键直达 `LogScreen` 并自动筛选 `CLOUD_API`。
- **交互**：顶部返回键 +「运行日志」+ 操作菜单（`复制脱敏日志`、`SAF 导出 .txt`（免存储权限）、`清空日志`）；下方无边框填充式搜索框 + 横向防截断筛选芯片（`全部` / `软件运行` / `权限设置` / `云端 API` + `仅看异常`）；`LazyColumn` 展示无边框 `24.dp` 折叠卡片（`ERROR` 用柔和 `errorContainer` 标识），点击弹簧展开 `detailPayload` 并支持单条复制。

---

## 三、Root 权限下默认自动授予所有必要权限（`RootPermissionHelper`）

- **自动静默授权时机**：
  1. 用户切换并成功开启「Root 极速模式」时立即自动执行；
  2. Root 模式下每次冷启动或进入主界面、检测到存在未授予的必要权限时，**默认在后台 `Dispatchers.IO` 自动静默补齐全部所需权限**，无需用户手动逐项点击；
  3. 设置页同时保留「重新检测并补齐权限」按钮以便随时复查。
- **自动执行清单**（全部结果写入 `PERMISSION_SETTINGS` 日志）：
  - `pm grant com.lntano.customland android.permission.POST_NOTIFICATIONS`
  - `appops set com.lntano.customland POST_PROMOTED_NOTIFICATIONS allow`
  - 将 `com.lntano.customland/com.lntano.customland.service.PickupNotificationListenerService` **安全追加**至 `enabled_notification_listeners`（严格保留原有其他应用监听列表，严禁覆盖清空）
  - `dumpsys deviceidle whitelist +com.lntano.customland`

---

## 四、全局改为「单行列表入口 + 底部弹窗列表选择」模式

1. **禁止平铺多行标签云与按钮墙**：
   - 将所有需要选择的配置项——包括**识别策略、监听应用列表、云端服务商预设、模型选择、调用方式、思考强度**——全部改为卡片内紧凑的**单行标准列表项**（左标题 + 副标题展示当前选中值或已选数量 + 右侧 `>` 箭头），点击弹出 M3 Expressive `ModalBottomSheet` 垂直列表进行单选或多选（模型名称支持在列表弹窗中选择预设模型或切换手动输入）。
2. **监听应用列表（`AppPickerBottomSheet`）具体规格**：
   - **页面入口行**：标题「监听应用」，副标题精简显示 `已选 N 个应用（菜鸟、微信、美团等）`，右侧 `>`。
   - **弹窗布局**：顶部提供无边框填充式搜索框（支持按中文应用名或包名搜索）+ `已启用 / 全部` 筛选 +「手动添加包名」按钮；列表（`LazyColumn`）每行展示**真实应用图标（通过 `PackageManager.getApplicationIcon` 加载，未安装用默认占位图标）+ 应用中文名（粗体主标题，如菜鸟、微信、支付宝、美团、淘宝、丰巢、短信）+ 完整包名（次级灰色小字，如 `com.cainiao.wireless`）+ 右侧 `Checkbox` / `Switch`**。
   - **排序与去重**：已勾选应用自动置顶，严格按完整包名去重（彻底消除之前 `messaging` 重复出现的问题），自定义添加的包名支持移除。

---

## 五、全站 UI 排版精修、阴影修复与关于页完善

1. **保留现有星星图标**：底部「引擎」Tab 及首页「本地优先」徽章**保留已有的星星图标（`Icons.Rounded.AutoAwesome`）**，不要删除或替换。
2. **修复浅色模式底部悬浮导航栏阴影异常**：
   - 移除悬浮胶囊导航栏外层任何未裁切的 `Modifier.shadow(...)` 与 `BorderStroke` 描边。
   - 统一仅在 `Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp, tonalElevation = 0.dp)` 上渲染阴影（若使用自定义阴影，必须显式传入 `shape = CircleShape` 并使用极淡柔和透明度 `ambientColor = Color.Black.copy(alpha = 0.06f)`、`spotColor = Color.Black.copy(alpha = 0.12f)`），彻底消除浅色模式胶囊底部边缘的矩形灰斑。
3. **全局彻底清除浅白色/灰色生硬描边**：
   - 删除首页、引擎页、设置页、日志页及深色模式关于页（含底部链接卡片）中所有卡片与芯片的 `BorderStroke`，完全依靠 `surface` → `surfaceContainerLow` → `surfaceContainerHigh` 色阶建立层次。
   - **禁用 `OutlinedTextField`**：将全部表单输入框（自定义正则、接口地址、API Key、模型名称、自定义提示词、搜索框）统一替换为**无边框填充式 `TextField`**（`shape = RoundedCornerShape(16.dp)`、`containerColor = MaterialTheme.colorScheme.surfaceContainerHigh`、`focusedIndicatorColor = Color.Transparent`、`unfocusedIndicatorColor = Color.Transparent`）。
   - **引擎页分组收拢**：将「识别策略」「通知自动提取」「本地规则引擎」「云端模型」各自装入独立的 `RoundedCornerShape(24.dp)`、`surfaceContainerLow` 无边框圆角卡片（间距 `16.dp`，内边距 `16.dp–20.dp`），底部预留 `104.dp + navigationBarsPadding()` 防遮挡留白。
4. **文案去 AI 味与「关于」页链接完善（`AboutScreen`）**：
   - 首页权限提示：`权限未开启` / `需授予通知与截屏权限`（按钮 `去设置`）；空状态：`暂无待取码` / `通过磁贴、分享或选图提取`。
   - 引擎页标签与说明：`API Key`（去除括号解释）、正则说明 `每行一条正则，默认提取首个分组`、提示词说明 `留空则使用默认提示词`、思考强度说明 `关闭可降低延迟，复杂截图可调高`。
   - **关于页（`AboutScreen`）**：
     - 简介与开源声明保持简洁：`本地取件码提取与实时通知` 与 `BSD 3-Clause · 基于 MUKAPP/CustomLand`。
     - 底部无边框 `RoundedCornerShape(24.dp)`、`surfaceContainer` 分组卡片（深浅色均无描边，内容较多时允许页面整体平滑纵向滚动）承载四条链接（均通过 `Intent.ACTION_VIEW` 打开，酷安链接优先唤起酷安 App，无酷安时自动回退浏览器）：
       1. **项目主页（GitHub）**：副文本 `LntanoMinecraft/CustomLand`，跳转 `https://github.com/LntanoMinecraft/CustomLand`
       2. **开发者酷安**：副文本**仅保留作者名 `Lntano`**，跳转 `https://www.coolapk.com/u/34054336`
       3. **原项目地址（GitHub）**：副文本 `MUKAPP/CustomLand`，跳转 `https://github.com/MUKAPP/CustomLand`
       4. **原作者酷安**：副文本简洁显示 `MUKMIUI控`，跳转 `https://www.coolapk.com/u/1105973`

---

## 六、Room 数据库迁移与 R8 混淆补充

1. **Room 数据库升级**：递增 `AppDatabase` 版本号，补充 `app_logs` 建表与 `extraction_logs` 新增 `reasoningContent TEXT` 列的 `Migration`，并配置安全降级保护。
2. **R8 混淆规则（`app/proguard-rules.pro`）**：确保新增的 `ThinkingEffort`、`LogCategory`、`LogLevel`、`AppLogEntity`、`AppLogDao` 及 `kotlinx.serialization` 序列化器在 Release 混淆压缩构建下完整保留。
