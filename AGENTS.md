# AGENTS.md - 《智在郑大》项目智能体与团队交接指南

本文档专为后续接入本项目的 **AI Agent（代码助手）** 以及 **团队研发成员** 编写，旨在提供全方位的项目架构、设计哲学、环境配置、开发规范与交接备忘，确保无缝交接与高效协作。

---

## 1. 项目基础信息

- **项目名称**：《智在郑大》（ZhizaiZZU）
- **所属赛事**：郑州大学首届 AI 智能体创新应用大赛
- **赛道方向**：AI + 校园服务与治理（自主命题）
- **核心理念**：
  1. **纯原生移动端高性能**：坚持 Kotlin 2.0 + Jetpack Compose + Material 3 开发，拒绝 Web 套壳与跨平台掉帧，支持 120Hz 高刷与原生小组件；
  2. **端侧轻量智能体闭环**：底层基于开源项目 `ohmypi` 的架构思想，实现端侧 Function Calling 调度循环与工具注册；
  3. **零自建中转服务器（Zero-Server / Serverless）**：全流程离线闭环，账号凭据与校园数据不出手机，开发运维成本为零，合规性天衣无缝；
  4. **用户直连大模型 API**：默认适配 `DeepSeek-V4.1-Flash` / `DeepSeek-Chat`，兼容任何标准 OpenAI 格式端点，API Key 用户自行填写或由学校额度下发。

---

## 2. 核心业务痛点与四大杀手级功能

| 功能模块 | 解决痛点 | 关键代码实现 |
| :--- | :--- | :--- |
| **今日全景时间轴小组件** | 传统课表与待办 App 割裂，桌面占用空间大 | `UnifiedTimelineWidget.kt`<br>`widget_unified_timeline.xml` |
| **课表自适应动态闹钟** | 大学生作息非朝八晚五，手动调闹钟易误调起晚 | `AlarmPlugin.kt`<br>`Android AlarmManager` |
| **微信/QQ截图多模态转待办** | 社群通知多为长图与@所有人文字，手动输入繁琐 | `ShareImportActivity.kt`<br>`LlmClient.analyzeScreenshotToTodo` |
| **官网资讯画像雷达** | 学校多部门官网公告信息孤岛，错失竞赛与保研加分 | `CampusRadarPlugin.kt`<br>`NewsRadarScreen.kt` |

---

## 3. 工程目录与架构拓扑

```
AGENTS_Contest/
├── AGENTS.md                                # [本文档] 智能体与开发者交接指南
├── README.md                                # 项目开源与面向用户文档
├── build.gradle.kts                         # 根构建脚本 (Gradle 8.9)
├── settings.gradle.kts                      # 国内阿里云镜像加速配置
├── gradle.properties                        # JVM 内存与编译参数配置
├── gradle/libs.versions.toml                # 统一依赖版本控制 (Version Catalog)
├── 文档资料/                                 # 大赛通知、附件1需求清单、申报表模板
├── 郑州大学首届AI智能体创新应用大赛项目申报表_智在郑大.docx  # 官方申报表定稿
└── app/
    ├── build.gradle.kts                     # App 模块依赖 (Compose, Room, OkHttp, KSP)
    ├── src/main/
    │   ├── AndroidManifest.xml              # 系统组件声明、Share Sheet 与小组件注册
    │   ├── assets/rooms.json                # 郑大六大校区 59 栋宿舍电表规律离线规则
    │   ├── res/                             # 原生资源（图标、主题、RemoteViews 布局）
    │   └── java/com/zzu/zhizai/
    │       ├── ZhizaiApplication.kt         # 全局 Application 入口
    │       ├── MainActivity.kt              # 底部 5 Tab 导航主框架
    │       ├── core/
    │       │   ├── AppGraph.kt              # 全局单例依赖注入容器 (极速零反射)
    │       │   ├── AppError.kt              # 统一校园接口异常 (ReLoginRequired / 网络不可达)
    │       │   ├── ScheduleText.kt          # 课表文本格式化
    │       │   ├── WeekAlignment.kt         # 教学周对齐计算
    │       │   ├── crypto/Crypto.kt         # Keystore 派生密钥的本地加密
    │       │   ├── net/HttpClients.kt       # cas / eas / ecard / web 四个 OkHttp 实例
    │       │   ├── agent/                   # 智能体核心引擎 (基于 ohmypi 规范)
    │       │   │   ├── AgentEngine.kt       # 端侧 Prompt 组装与多轮工具调用循环
    │       │   │   ├── AgentMessage.kt      # 对话消息与 ToolCall 契约模型
    │       │   │   └── LlmClient.kt         # OkHttp 直连云端大模型与多模态解析
    │       │   └── plugin/                  # 类 Harness 标准化插件引擎
    │       │       ├── CampusPlugin.kt      # 插件抽象契约接口 (导出 JSON Schema)
    │       │       ├── PluginRegistry.kt    # 插件动态注册与统一分发中心
    │       │       ├── SchedulePlugin.kt    # 【插件1】教务课表查询与冲突检测
    │       │       ├── EmptyRoomPlugin.kt   # 【插件2】空教室查询
    │       │       ├── AlarmPlugin.kt       # 【插件3】自适应动态闹钟智能计算
    │       │       ├── TodoPlugin.kt        # 【插件4】智能待办增删改查
    │       │       ├── DormElectricityPlugin.kt # 【插件5】宿舍照明/空调电费预警
    │       │       └── CampusRadarPlugin.kt # 【插件6】官网竞赛与学术画像雷达
    │       ├── data/
    │       │   ├── db/                      # Room 持久化 (CampusEntities: 待办/资讯/课程/节次/电量/流水)
    │       │   ├── model/                   # 领域实体 (Course, TodoItem, CampusNews, EmptyClassroom, UserProfile)
    │       │   ├── auth/                    # CAS 登录 (CasClient, AuthRepository, TokenStore)
    │       │   ├── prefs/AppPrefsStore.kt   # 偏好与同步时间戳持久化
    │       │   ├── room/RoomCatalog.kt      # 宿舍电表编码规则 (取代 assets/rooms.json)
    │       │   ├── eas/                     # 教务直连 (EasClient, UndergradIdentityProbe, CourseRepository)
    │       │   ├── ecard/                   # 一卡通与电费 (EcardClient, ElectricityRepository)
    │       │   └── news/                    # 官网抓取与画像打分 (CampusNewsScraper, NewsScorer, NewsRepository)
    │       ├── domain/                      # AcademicTrack (本/非本科判定) · EnergyStats (能耗与余额)
    │       ├── ui/
    │       │   ├── theme/                   # Material 3 调色盘与 Material You 动态取色
    │       │   └── screens/
    │       │       ├── HomeScreen.kt        # 今日晨报 + 闹钟快捷入口 + 全景时间轴
    │       │       ├── ChatScreen.kt        # “灵犀”管家对话流 + Generative UI 卡片
    │       │       ├── TodoScreen.kt        # 分类待办清单与状态管理
    │       │       ├── NewsRadarScreen.kt   # 官网资讯画像雷达推荐页
    │       │       ├── SettingsScreen.kt    # 大模型 API Key 配置与作息通勤参数
    │       │       ├── CasLoginDialog.kt    # 统一身份认证登录弹窗
    │       │       └── RoomPickerDialog.kt  # 电表房间选择弹窗
    │       ├── service/
    │       │   └── ShareImportActivity.kt   # 接收微信/QQ群通知截图的系统级 Intent
    │       └── widget/
    │           └── UnifiedTimelineWidget.kt # 课表待办合一桌面小组件 (RemoteViews)
    └── src/test/java/com/zzu/zhizai/        # 6 个单元测试 (课表/闹钟/资讯/电表/加密/周次)
```

---

### 3.1 悬浮小球「灵犀」模块（Rive 矢量动画）

| 文件 | 职责 |
| :--- | :--- |
| `app/src/main/res/raw/assistant_ball.riv` | 小球表情动画资源（Artboard：`Artboard 1`；动画共 5 段：`idle`（常驻循环，自带眨眼/呼吸）/ `click` / `thinking` / `start_thinking` / `lookAround`；无 `wink`） |
| `ui/assistant/AssistantBall.kt` | `BallMood` 情绪状态机 + `BallRiveController`（legacy `RiveAnimationView` 封装）+ `AssistantBallOverlay` 悬浮球 Composable；`SWAY_SPECS` 定义「摇头联动」（面部摆头时小球跟着晃） |
| `MainActivity.kt` | 根 `Box` 叠加悬浮球；`assistantOpen` 控制全屏对话页；`BackHandler` 优先关闭对话页 |
| `core/agent/AgentEngine.kt` | 对外暴露 `isThinking: StateFlow<Boolean>`，驱动小球思考动画 |

状态机约定：`IDLE`（**常驻 `idle` 循环**，不再停到无动画；idle **每走完一圈**有 **20%** 概率插播一次 `lookAround`，靠 `RiveFileController.Listener.notifyLoop` 事件驱动，不是定时器）→ `CLICK`（点击）→ `THINKING_START`（start_thinking 单次，播完或 2.5s 超时切下一态）→ `THINKING_LOOP`（thinking 循环）→ 思考结束**直接跳回 `IDLE`**（美术没做退场动画，靠 idle 第 0 帧的中性姿态接住）。

> **静止时绝对不要 `stop()`（这是“播完 `lookAround` 后眼睛消失”的根因）。**
> `RiveArtboardRenderer.advance()` 在没有任何动画实例时会 `stopThread()` 停掉渲染线程，TextureView 只剩上一帧缓冲，画面会冻结在残缺帧上——大色块（蓝色圆盘）留着、小图形（眼睛白条）没了，且下一次随机表情要等 6~14s 才来，看起来就像“永久消失”。
> 已排除资产问题：逐帧渲染 `lookAround`，末帧眼睛白像素 3686，中性帧 3714，全程都有眼睛（旧资产 `wink` 在 25% 附近是闭眼相 759，新资产已删掉这段动画）。
> 因此 `IDLE` 一律走 `BallRiveController.toIdle()` 播常驻 `idle` 循环；`stopAll()` 只在资产缺 `idle` 时兜底，`rewindToNeutral()` / `resetToDefault()` 退化为旧路径的兜底。

**摇头联动（`SWAY_SPECS`）**：`click`（左右摆头「右-左-右-左」）与 `lookAround`（右上 30° 摆头「右-左」）播放时，整个小球跟着做同频位移：

- 用**位移**不用旋转——小球本体是整块纯色圆，圆自己旋转几乎看不出来（只有眼睛会歪），而 6% 球径（92dp ≈ 5.5dp）的位移立刻能读出“在摇”；
- **波形是实测包络，不是正弦**：把资产按秒逐帧渲染（`Animator.scrub()` 的第二个参数单位是**秒**，不是 0~1，写错只会采到片段最前面 1 秒），量「两眼连线倾角」随时间的曲线，减去中性基线、按峰值归一化后等距重采样成 `CLICK_SWAY`（33 点 / 2.5s）与 `LOOK_AROUND_SWAY`（25 点 / 4.0s）。早期版本用 `sin(2π·cycles·p)` 均匀铺满整段，和真实摆头错拍，表现为「先剧烈抖两下、再慢慢摇头」——这就是它被推翻的原因；
- 实测节奏：`click` 0.45s 摆右 → 0.85s 甩左 → 1.2s 再摆 → 1.5s 再甩，**2.05s 之后完全静止到 2.5s**（所以包络尾部是一串 0，摇晃会自然收手）；`lookAround` 0.6s 内偏到位 → 保持到 3.2s → 0.8s 收回；
- 符号约定「正 = 与摆头同向（屏幕向右）」，两个数组都是实测倾角取反后的值；`lookAround` 的位移沿 `axisDeg = 30°` 上抬，与它「抬头看」的摆头平面一致；幅度都是 `0.06f`（5%~7% 区间内）；
- 节拍以包络自带的 `durationMs` 为准，起播后从 `controller.animations.firstOrNull()` 读 `effectiveDurationInSeconds` 存进 `BallRiveController.lastClipDurationMs` 做交叉校验，**相差超过 15% 会打 `Log.w` 提示重跑采样**——美术若改了动画时长，包络必须跟着重采，不能只改毫秒数；
- **`speed` 会改变实际播放时长，而 `effectiveDurationInSeconds` 不含 speed 倍率**：资产里 `lookAround` 的 `speed = 0.8`，240 帧（4.0s 动画时间）实际要播 **5.0s**，所以 `SwaySpec.durationMs` 填的是**播放**时长（`5_000`），交叉校验用 `durationMs * speed` 去比。`start_thinking` 也是 `speed = 2`（40 帧 → 0.333s），要改动画速度时这两处都要跟着改；
- 进度在 `graphicsLayer {}` 里读（绘制期读取），每帧只触发重绘不触发重组；片段结束时 `cancelAndJoin()` + `snapTo(0f)` 归零，不会残留偏移。

技术要点与坑：

1. 使用 legacy `RiveAnimationView`（`@Deprecated` 但可用）而非 `app.rive` 新 Compose API —— 新 API 只暴露状态机，无法播放线性动画；
2. **线性动画被 `stop()` 打断后 Artboard 不会复位属性**，会停在最后一帧：`thinking` 循环停掉会留下“托手”动作、眼睛停在中间帧。控制器用 `poseDirty` 标记姿态残留；
3. **复位优先靠常驻 `idle` 动画，其次靠倒放，最后才 `reset()`**。已逐帧核对上一版 `.riv`：`idle` 每一帧都是中性姿态；`lookAround` / `click` 的末帧也接近中性姿态；只有 `start_thinking` 的末帧是「钩状眼（看起来像眼睛坏了）+ 抬手」，而它的**首帧才是中性姿态**，并且是唯一同时打了眼睛和抬手骨骼的动画。所以「打断表情」这种偶发场景仍用 `Direction.BACKWARDS` 倒放 `start_thinking` 做过渡（见 `BallRiveController.rewindToNeutral()`），但常态由 idle 收口。**前提是 idle 把每一个会被表情改动过的属性都打了关键帧**（眼睛 + 抬手），否则「思考完直接跳 idle」会残留上一个表情的骨骼值——Rive 线性动画只写有 keyframe 的属性，没打的骨骼沿用上一段动画的末值；
4. **`controller.animations` 只含「活跃」实例**（已按 rive-android 11.16.3 字节码核对）：oneshot 播完或被 `stop()` 后实例立即移出列表。因此倒放复位**不能**去列表里找之前播过的旧实例（找到的概率为零，会恒退化为 reset() 冻帧 —— 这正是“对话结束/待机动画后小球表情消失”的根因）；正确做法是直接 `play("start_thinking", ONESHOT, BACKWARDS)`，库对不在活跃列表的新实例会自动 `time = endTime` 从末帧起倒放，`play()` 同步返回后再把活跃实例 `time(end * 0.35f)` 跳过抬手静止段；
5. `RiveAnimationView.reset()` 只能当兜底：`RiveArtboardRenderer.advance()` 在没有任何动画播放时会主动 `stopThread()` 停掉渲染线程，`reset()` 内部是 stop → 重新 `selectArtboard` → start，之后往往只剩一帧能画出来，没画成就会冻在上一帧的残留姿态上（这正是“复位了但眼睛/托手还在”的原因）；另外 `reset()` 选回的是**文件里的第一个 artboard**（可能是空的 `Watermark` 画板），若走到兜底必须手动 `selectArtboard(ARTBOARD_NAME)` 纠正；
6. 本项目这份 `.riv` 里有一个闲置的 `Watermark` artboard（含 `State Machine 1`），但 `Artboard 1` 上**没有任何状态机**，5 段动画全是线性动画，因此只能走 legacy API；
7. 小球基准尺寸固定 92dp，切换对话页只做 `graphicsLayer` 缩放：TextureView 尺寸变化会重建 Surface，若此时没有动画在播，容易出现空白/残缺帧；
8. 文件内动画名若与代码不一致，首次播放时 Logcat 会打印 `AssistantBall: Rive 资源就绪 artboard=... animations=[...] stateMachines=[...]`，据此校准名称。

> 复现/取证工具：`@rive-app/canvas`（高层 API）可以在 Node + Playwright Chromium 里把 `.riv` 的任意帧渲染成 PNG，用来核对首末帧姿态。低层 `@rive-app/canvas-advanced` 2.49 版的 canvas2d 渲染器在无头环境里画不出内容，别用它。

---

## 4. 开发环境与构建指令

### 4.1 关键环境与工具路径
- **操作系统**：Windows 11 / WSL2 (Ubuntu 24.04 LTS)
- **Java JDK**：OpenJDK 17 (`/usr/lib/jvm/java-17-openjdk-amd64`)
- **Android SDK**：`D:\Files\Android\sdk\`（WSL 路径：`/mnt/d/Files/Android/sdk`）
  - `platforms;android-34`
  - `build-tools;34.0.0`
  - `platform-tools` (adb)
- **编译镜像源**：
  - Gradle 发行包：华为云镜像 (`https://mirrors.huaweicloud.com/gradle/gradle-8.9-bin.zip`)
  - 依赖库：阿里云 Maven 镜像 (`https://maven.aliyun.com/repository/...`)

### 4.2 常用构建与调试命令
```bash
# 1. 确保环境变量有效（已写入 ~/.bashrc）
export ANDROID_HOME=/mnt/d/Files/Android/sdk
export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools

# 2. 编译调试 APK
cd /mnt/d/Files/AGENTS_Contest
./gradlew assembleDebug

# 3. 安装到已连接的手机真机
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 4. 运行单元测试
./gradlew test
```

### 4.3 Windows IDE 协作
团队成员在 Windows 端使用 **Android Studio** 时：
1. 打开 `D:\Files\AGENTS_Contest`；
2. 在 `File -> Project Structure -> SDK Location` 将 Android SDK 设置为 `D:\Files\Android\sdk`；
3. 将 JDK 选择为 JDK 17，即可无缝进行界面预览、Compose 交互与真机断点调试。

---

## 5. 扩展规范：如何新增第三方插件 (Harness Plugin)

新增插件极为简便，无需改动智能体核心循环：

1. **新建类实现 `CampusPlugin` 接口**：
   ```kotlin
   class BusSchedulePlugin : CampusPlugin {
       override val id: String = "query_campus_bus"
       override val name: String = "校车班次查询"
       override val description: String = "查询郑州大学校本部至各校区通勤班车时刻表与上车点"
       override val parameterSchema: JsonObject = buildJsonObject { ... }

       override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
           // 实现业务逻辑...
           return PluginResult(success = true, textResult = "...", uiPayload = ...)
       }

       override fun toToolDefinition(): JsonObject = ...
   }
   ```
2. **在 `AppGraph.kt` 中注册**：
   ```kotlin
   pluginRegistry.register(BusSchedulePlugin())
   ```
3. 注册完成后，大模型会在相关用户自然语言提问时**自动识别意图并触发 Function Call**，无需编写任何额外 if-else 逻辑。

---

## 6. 后续演进路线（Roadmap for Finals）

- [ ] **真机联调与演示视频录制**：连接真实 Android 手机，录制微信截图一键生成待办、动态闹钟自适应设定流程的演示视频备用；
- [ ] **教务实时解析增强**：若后续团队获取稳定 CAS 登录 Cookie，可在 `CourseRepository` 中直接替换 sample 数据，接入 live 网络解析；
- [ ] **决赛路演 PPT 制作**：基于四大核心痛点与纯原生架构优势，准备 15 分钟专家答辩材料。
