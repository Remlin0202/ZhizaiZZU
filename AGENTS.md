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
    │       │   ├── agent/                   # 智能体核心引擎 (基于 ohmypi 规范)
    │       │   │   ├── AgentEngine.kt       # 端侧 Prompt 组装与多轮工具调用循环
    │       │   │   ├── AgentMessage.kt      # 对话消息与 ToolCall 契约模型
    │       │   │   └── LlmClient.kt         # OkHttp 直连云端大模型与多模态解析
    │       │   └── plugin/                  # 类 Harness 标准化插件引擎
    │       │       ├── CampusPlugin.kt      # 插件抽象契约接口 (导出 JSON Schema)
    │       │       ├── PluginRegistry.kt    # 插件动态注册与统一分发中心
    │       │       ├── SchedulePlugin.kt    # 【插件1】教务课表查询与冲突检测
    │       │       ├── AlarmPlugin.kt       # 【插件2】自适应动态闹钟智能计算
    │       │       ├── TodoPlugin.kt        # 【插件3】智能待办增删改查
    │       │       ├── DormElectricityPlugin.kt # 【插件4】宿舍照明/空调电费预警
    │       │       └── CampusRadarPlugin.kt # 【插件5】官网竞赛与学术画像雷达
    │       ├── data/
    │       │   ├── db/                      # Room 本地持久化 (AppDatabase, TodoDao, CampusNewsDao)
    │       │   ├── model/                   # 核心领域实体 (Course, TodoItem, CampusNews, UserProfile)
    │       │   ├── eas/CourseRepository.kt  # 教务排课数据仓储
    │       │   ├── ecard/ElectricityRepository.kt # 宿舍电费数据仓储
    │       │   └── news/NewsRepository.kt   # 校园资讯抓取与种子仓储
    │       ├── ui/
    │       │   ├── theme/                   # Material 3 调色盘与 Material You 动态取色
    │       │   └── screens/
    │       │       ├── HomeScreen.kt        # 今日晨报 + 闹钟快捷入口 + 全景时间轴
    │       │       ├── ChatScreen.kt        # “灵犀”管家对话流 + Generative UI 卡片
    │       │       ├── TodoScreen.kt        # 分类待办清单与状态管理
    │       │       ├── NewsRadarScreen.kt   # 官网资讯画像雷达推荐页
    │       │       └── SettingsScreen.kt   # 大模型 API Key 配置与作息通勤参数
    │       ├── service/
    │       │   └── ShareImportActivity.kt   # 接收微信/QQ群通知截图的系统级 Intent
    │       └── widget/
    │           └── UnifiedTimelineWidget.kt # 课表待办合一桌面小组件 (RemoteViews)
```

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
