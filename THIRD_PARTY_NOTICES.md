# 开源引用声明与第三方许可（Third-Party Notices）

本项目（**《智在郑大》 / ZhizaiZZU**）基于 **MIT License** 开源，见根目录 [LICENSE](LICENSE)。  
在架构设计、校园网关协议研究以及客户端原生工程实现过程中，参考、借鉴并使用了以下开源项目与第三方库，在此逐一声明并致以诚挚谢意。

---

## 一、 上游灵感与协议参考项目（Upstream & Architectural References）

| 项目名称 | 作者 / 仓库地址 | 开源协议 | 参考与借鉴范围 |
| :--- | :--- | :---: | :--- |
| **ZZUPocket** | [`3beuml/ZZUPocket`](https://github.com/3beuml/ZZUPocket) | **MIT License** | 参考郑州大学 Android 客户端与校园服务直连设计思路（CAS 统一身份认证握手流程、教务课表与空教室查询接口结构、一卡通与宿舍双电表查询及六大校区楼栋电表编码规则）；客户端 UI 与智能体引擎均在本仓库重写为端侧模块化实现。 |
| **ZZU.Py** | [`Illustar0/ZZU.Py`](https://github.com/Illustar0/ZZU.Py) | **MIT License** | 间接参考（经 `ZZUPocket` 协议研究）：郑州大学 CAS 统一身份认证及教务系统公开接口协议分析。 |
| **ZZU-Electricity-Monitor** | [`Elykia093/ZZU-Electricity-Monitor`](https://github.com/Elykia093/ZZU-Electricity-Monitor) | **MIT License** | 间接参考（经 `ZZUPocket` 协议研究）：郑州大学宿舍照明/空调双表查询协议思路。 |
| **oh-my-pi (`ohmypi`)** | [`can1357/oh-my-pi`](https://github.com/can1357/oh-my-pi) | **MIT License** | 借鉴端侧智能体 Tool Calling 循环调度与插件化 Harness 契约设计规范（对应本仓库 `core/agent` 与 `core/plugin` 模块）。 |

---

## 二、 第三方开源依赖库清单（Gradle Dependencies）

下表对应 `gradle/libs.versions.toml` 与 `app/build.gradle.kts` 中实际集成的第三方开源组件（不含仅声明未引入的条目）：

| 依赖库 / 组件 | Maven Artifact | 开源协议 | 用途说明 |
| :--- | :--- | :---: | :--- |
| **Kotlin & Coroutines / Serialization** | `org.jetbrains.kotlin:*`、`kotlinx-coroutines-*`、`kotlinx-serialization-json` | **Apache-2.0** | Kotlin 2.0 编译器、异步协程调度与 JSON 序列化。 |
| **AndroidX & Jetpack Compose / M3** | `androidx.core:core-ktx`、`androidx.lifecycle:*`、`androidx.activity:activity-compose`、`androidx.compose.*`、`androidx.navigation:navigation-compose` | **Apache-2.0** | Material 3 原生 UI、边缘滑动与预见式返回、生命周期感知状态流。 |
| **AndroidX Room / DataStore / Security / WorkManager** | `androidx.room:*`、`androidx.datastore:datastore-preferences`、`androidx.security:security-crypto`、`androidx.work:work-runtime-ktx` | **Apache-2.0** | 本地 SQLite 缓存、AES-256-GCM 硬件密钥沙盒与后台闲时巡检调度。 |
| **OkHttp & Logging Interceptor** | `com.squareup.okhttp3:okhttp`、`okhttp-logging-interceptor` | **Apache-2.0** | 端侧直连校内门户、官网公告与多协议云端大模型 API。 |
| **jsoup** | [`jhy/jsoup`](https://github.com/jhy/jsoup) (`org.jsoup:jsoup`) | **MIT License** | 郑州大学官网与学生工作网通知公告 HTML 解析。 |
| **Rive Android Runtime** | [`rive-app/rive-android`](https://github.com/rive-app/rive-android) (`app.rive:rive-android`) | **MIT License** | 「智友」伴侣悬浮球 Rive 矢量表情与循环动画渲染。 |
| **MaterialKolor / Material Color Utilities** | [`jordond/materialkolor`](https://github.com/jordond/materialkolor) (`com.materialkolor:material-color-utilities`)；上游算法源于 [`material-foundation/material-color-utilities`](https://github.com/material-foundation/material-color-utilities) | **MIT License** / **Apache-2.0** | 基于壁纸主色的 Material You 动态调色盘生成。 |
| **JUnit 4** | `junit:junit` | **EPL-1.0** | 端侧业务规则、算法与状态机单元测试。 |

---

## 三、 合规声明

1. 本项目不向任何自建第三方中转服务器上传学校账密、教务数据或一卡通流水；
2. 郑州大学官网与学生工作网资讯抓取仅读取校内公开网页栏目；
3. 若任何上游参考项目或权利人对引用方式有任何建议或意见，欢迎通过仓库 Issue 联系调整或补充声明。
