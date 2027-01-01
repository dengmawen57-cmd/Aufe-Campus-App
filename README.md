# 安财校园通（Aufé Campus App）

安徽财经大学校园数据聚合 App：一次登录（VPN + 本科教务系统），整合**课表查询（教师 / 班级 / 个人课表）**、**选课**、**一卡通**、**宿舍电费**、**成绩查询**、**第二课堂**、**培养方案**等校园数据，并提供桌面小卡片与上课通知提醒。

当前版本：**v1.33.0**（versionCode 103，包名 `cn.aufe.campus`，Android 7.0+ / minSdk 24）。

## 下载安装

- **最新 APK**：[aufe-campus-1.33.0.apk](https://github.com/dengmawen57-cmd/Aufe-Campus-App/releases/download/1.33.0/aufe-campus-1.33.0.apk)（约 22 MB，来自 [v1.33.0 Release](https://github.com/dengmawen57-cmd/Aufe-Campus-App/releases/tag/1.33.0)）
- 签名与 1.32.x 一致（SHA-256 `9f3941f8…2234da3f`），可直接覆盖安装升级
- 安装时如提示"未知来源应用"，请允许安装
- 首次打开需要登录：VPN 账号/密码 + 教务系统账号/密码（默认两者相同，可取消勾选分别填写）

## 版本更新说明

- [v1.33.0-更新说明.md](v1.33.0-更新说明.md)：新增**个人课表**（历年学期课表查询、学期切换、周次筛选、一键导出图片、全部课程信息）
- [v1.12.0-更新说明.md](v1.12.0-更新说明.md)：历史版本说明
- 完整版本包（源码 + APK + 改动说明）：[安财校园通-v1.33.0-全部.zip](安财校园通-v1.33.0-全部.zip)

## 功能分区

| 模块 | 内容 | 对应源码目录 |
|------|------|--------------|
| 课表查询 | **教师课表 / 班级课表 / 个人课表**三类；个人课表支持历年学期切换、周课表网格、周次筛选、课程详情、一键导出 PNG 图片与全部课程信息（v1.33.0 新增） | `ui/coursequery`、`ui/curriculum`、`data/api/PastScheduleMapper.kt` |
| 选课 | 方案内选课 / 自由选课 / 已选课程、课程详情、选课结果、教学评价 | `ui/select`、`ui/evaluation` |
| 成绩与绩点 | 教务成绩查询、绩点计算、培养方案 | `ui/exam`、`ui/score`、`ui/gpa`、`ui/plan` |
| 一卡通 / 电费 | 校园卡余额与消费明细、宿舍电费与缴费记录 | `ui/ykt`、`ui/electric` |
| 第二课堂 | 第二课堂成绩单、组织与团队页面 | `ui/secondclass` |
| 学习通 / 一站式 | 超星学习通课程与资料、一站式服务与失物招领 | `ui/chaoxing`、`chxtt`、`ui/onestop` |
| 其它服务 | 竞赛门户、宿舍报修、体测成绩、知新、仓库等 | `ui/competition`、`ui/repair`、`ui/fitness`、`ui/zhixin`、`ui/warehouse` |
| 设置与桌面组件 | 功能自定义、外观设置、关于应用、今日课程 / 一卡通余额小卡片、上课提醒 | `ui/settings`、`ui/appearance`、`widget`、`service` |

## 技术实现

- **原生 Android**：Kotlin 2.4.10 + Jetpack Compose + Material 3，AGP 8.13.2，compileSdk 36，targetSdk 34，JDK 17
- **登录与会话**：WebView 主通道完成 SSL VPN → CAS → 教务/爱安财 SSO，Cookie 按域分层隔离并持久化；OkHttp 静默通道支持会话过期自动重登与心跳探活
- **网络层**：OkHttp + 持久化 CookieJar，双客户端（默认 / 慢速）适配学校慢接口
- **架构**：单 Activity + Compose 导航；`CampusViewModel` / `FeatureViewModel` 驱动页面状态；`data/api` → `data/net` → `CampusRepository` → `ui` 分层
- **本地数据**：Room / SharedPreferences 本地存储，凭据与 Cookie 仅保存在本机，不经过第三方服务器

## 源码结构

```
AufeCampusApp/
├── app/
│   ├── build.gradle.kts             # applicationId cn.aufe.campus，versionCode 103
│   ├── keystore/                    # 固定签名密钥（未随公开仓库提交，见下方说明）
│   └── src/main/
│       ├── java/cn/aufe/campus/
│       │   ├── MainActivity.kt      # 导航入口
│       │   ├── auth/                # AuthManager / LoginController
│       │   ├── data/                # api / local / model / net / CampusRepository.kt
│       │   ├── service/ widget/ util/ update/
│       │   ├── ujing/               # 独立功能模块
│       │   └── ui/                  # 各功能页面（coursequery / select / exam / onestop / ...）
│       ├── assets/                  # JS 注入脚本与本地 JSON 数据
│       └── res/                     # 布局、drawable、values
├── competition/                     # 竞赛门户模块
├── gradle/  gradlew  gradlew.bat
└── build.gradle.kts  settings.gradle.kts  gradle.properties
```

## 构建方式

```bash
# 环境要求：JDK 17 + Android SDK（platforms;android-36、build-tools;36.0.0）

# 1) 在项目根目录创建 local.properties，写入 SDK 路径（已被 .gitignore 排除）
#    Windows:  sdk.dir=D\:\\Android\\Sdk
#    macOS:    sdk.dir=/Users/你的用户名/Library/Android/sdk
#    Linux:    sdk.dir=/home/你的用户名/Android/Sdk

# 2) 将固定签名密钥放到 app/keystore/debug.keystore（见下方说明）

./gradlew assembleRelease        # macOS / Linux
gradlew.bat assembleRelease      # Windows（或在 Android Studio 中直接 Run）
```

> **签名说明**：发布版使用 `app/keystore/debug.keystore` 固定签名（密码 `android`，别名 `androiddebugkey`），以保证覆盖安装兼容；由于本仓库为公开仓库，该密钥未提交，请从本地源码包或你自己保管的副本中放入。缺失该文件时 `assembleRelease` 无法产出与线上同签名的包。

## 使用说明与注意事项

1. **登录**：输入学号与密码（VPN 与教务系统默认同账号，不同则取消勾选分别输入）。勾选"记住密码"后，会话过期时才能后台静默重登。
2. **会话保持**：Cookie 仅保存在本机；有保存密码时过期自动重登，否则提示并回登录页。
3. **个人课表**（v1.33.0）：在「课表查询」顶部切换到"个人课表"，选择学期即可查询；支持按周次筛选、点击课程查看详情、导出课表图片。详见 [v1.33.0-更新说明.md](v1.33.0-更新说明.md)。
4. **数据安全**：所有凭据与 Cookie 仅存储于本机，不经过任何第三方服务器。
5. **关于应用 / 反馈**：由 26信工1班邓马文和 mawenbot 共同完成，可在应用内一键发邮件至 **1964689817@qq.com**。
