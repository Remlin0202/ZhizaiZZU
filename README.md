# 智在郑大 (ZhizaiZZU)

> 郑州大学首届 AI 智能体创新应用大赛参赛项目  
> **赛道方向**：AI + 校园服务与治理（自主命题）  
> **项目定位**：基于纯原生 Android 与端侧插件化智能体的全场景校园学习生活管家

[![Android](https://img.shields.io/badge/Android-12%2B-3ddc84?style=flat&logo=android&logoColor=white)](#技术栈)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7f52ff?style=flat&logo=kotlin&logoColor=white)](#技术栈)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-M3-4285F4?style=flat&logo=jetpackcompose&logoColor=white)](#技术栈)
[![Agent](https://img.shields.io/badge/Agent-ohmypi%20Architecture-FF6F00?style=flat)](#三-技术架构与规范)
[![Privacy](https://img.shields.io/badge/Privacy-100%25%20On--Device-success?style=flat)](#四-隐私合规与安全承诺)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg?style=flat)](LICENSE)
[![Reference: ZZUPocket](https://img.shields.io/badge/Reference-ZZUPocket-2ea44f?style=flat)](THIRD_PARTY_NOTICES.md)

---

## 一、 项目背景与设计哲学

在校大学生的日常学习生活中普遍面临四大高频痛点：
1. **系统孤岛化**：课表、空教室、电费查询分散在各教务与后勤系统中，频繁登录切换；
2. **通知碎片化**：社群通知与作业琐碎易漏，手动提取 Deadline 繁琐；
3. **作息自适应缺失**：大学课表非朝八晚五，手动调节早起闹钟容易调错或起晚；
4. **资讯触达脱节**：学校官网高价值的竞赛、讲座与保研公告难以及时精准触达。

《智在郑大》坚决摒弃脆弱且成本高昂的自建中转服务器，推行 **“纯原生高性能 + 100% 端侧离线闭环 + 用户自主直连大模型 API + 基于 ohmypi 的插件扩展生态”**，打造真正服务郑大师生的下一代智能管家。

---

## 二、 四大核心杀手级功能

### 1. 课表待办双流合一桌面小组件 (Unified Timeline)
- 结合教务课表与紧迫 Todo，在 Android 桌面生成一条直观的“今日时间轴”；
- 采用原生 `RemoteViews` 实现，零常驻后台开销，抬手即览。

### 2. 课表自适应动态闹钟 (Adaptive Smart Alarm)
- 每日晚间 Agent 自动扫描次日课表与教室位置，结合通勤与洗漱缓冲时间，通过系统 `AlarmManager` 智能设定早起闹钟；
- 次日全天无课或节假日自动静默安睡，规避起晚与误响。

### 3. 微信/QQ群聊通知截图多模态转待办 (Vision-to-Todo)
- 系统级接入 Android 分享面板（Share Sheet）；
- 在微信/QQ中长按通知截图一键分享至《智在郑大》，大模型多模态能力精准抽取任务主体、截止时间与提交要求，自动生成本地待办提醒。

### 4. 官网资讯画像雷达 (Campus Radar)
- 闲时抓取学校教务处、学工部等公开公告；
- 结合学生的学院、年级与兴趣偏好（竞赛/保研/奖助）进行相关度打分与要点摘要，精准推送。

---

## 三、 技术架构与规范

```
┌─────────────────────────────────────────────────────────────┐
│                   表现层 (Client App)                       │
│    Kotlin 2.0 + Jetpack Compose + Material 3 (120Hz 高刷体验)│
└──────────────────────────────┬──────────────────────────────┘
                               │
┌──────────────────────────────▼──────────────────────────────┐
│        端侧轻量 Agent 核心引擎 (基于 ohmypi 规范设计)          │
│   · 意图识别与任务规划 (Tool Calling / Function Calling)      │
│   · 多模态视觉解析 (Vision-to-Todo 截图转换)                │
│   · 本地情境感知 (用户专业画像、通勤参数、教学周次)           │
└──────────────┬──────────────────────────────┬───────────────┘
               │                              │
┌──────────────▼──────────────┐┌──────────────▼───────────────┐
│     校园 RAG 资讯雷达层     ││       标准化插件引擎 (Harness)  │
│ · 官网公告抓取与结构化清洗   ││ · SchedulePlugin (课表查询)   │
│ · 语义匹配度打分与一句话摘要 ││ · AlarmPlugin (自适应闹钟)    │
│ · 本地 Room 缓存离线即查    ││ · TodoPlugin (待办管理)        │
│                             ││ · DormElectricityPlugin(电费) │
│                             ││ · 开放开放者 API (第三方扩展)  │
└─────────────────────────────┘└──────────────────────────────┘
```

---

## 四、 隐私合规与安全承诺

- **零自建服务器**：不经过任何自建中转服务器，彻底杜绝中间人攻击与运维成本；
- **凭据硬件级隔离**：学生身份凭据严格保存在手机系统级硬件加密沙盒（Keystore / EncryptedSharedPreferences）中，绝不上云；
- **大模型自主可控**：默认适配 DeepSeek-V4.1-Flash，支持学生自定义输入自己的 API Key，充分享受低成本与高算力。

---

## 五、 本地构建与运行

### 依赖环境
- **JDK**：OpenJDK 17
- **Android SDK**：API 34 (Android 14) / Build-Tools 34.0.0
- **Gradle**：8.9 (内置国内镜像源加速)

### 编译调试
```bash
# 克隆仓库
git clone https://github.com/<your-org-or-user>/AGENTS_Contest.git
cd AGENTS_Contest

# 编译 Debug APK
./gradlew assembleDebug

# 安装至手机设备
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 六、 开源协议与引用致谢

本项目基于 **[MIT License](LICENSE)** 开源发布。

在研发过程中，本项目借鉴了以下优秀开源项目的架构思想与校内协议研究，并对所集成的第三方开源组件深表感谢（完整版本与许可明细请见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)）：

- **[ZZUPocket](https://github.com/3beuml/ZZUPocket)**（MIT License）：参考郑州大学校园客户端的 CAS 登录、教务课表/空教室查询、一卡通与六大校区宿舍电表编码规则思路（含对 `Illustar0/ZZU.Py` 与 `Elykia093/ZZU-Electricity-Monitor` 协议研究的致谢）；
- **[oh-my-pi (`ohmypi`)](https://github.com/can1357/oh-my-pi)**（MIT License）：借鉴端侧 Tool Calling 循环调度与插件化 Harness 规范；
- **核心第三方库**：Jetpack Compose / AndroidX（Apache-2.0）、Kotlin / Coroutines / Serialization（Apache-2.0）、OkHttp（Apache-2.0）、jsoup（MIT）、Rive Android（MIT）、MaterialKolor / `material-color-utilities`（MIT / Apache-2.0）、JUnit 4（EPL-1.0）。
