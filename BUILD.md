# 一日 · ONE DAY 0.1.0

面向 Android 12+ 的离线开发包，包名 `day.one.local`。本次优先验证 Redmi K60E 上的原生桌面小组件。当前是调试版本，未完成稳定版验收。

## 构建

使用 JDK 21、Android SDK Platform 35、Build Tools 34.0.0、Platform Tools。设置 JAVA_HOME 和 ANDROID_HOME 后在项目根目录运行以下命令。首次下载 Gradle 和依赖需要联网，运行应用无需联网。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

输出位于 app/build/outputs/apk/debug/app-debug.apk。测试报告见 app/build/reports/tests/testDebugUnitTest/index.html。Gradle 8.10.2 的 SHA-256 已写入 wrapper。AGP 8.7.3、Kotlin 2.0.21 及 AndroidX 版本见两级 build.gradle。

调试包用构建机本地 Android debug 证书签名，私钥不在项目里。保留相同的 Android 用户目录及密钥，用同包名、同签名和不降低的 versionCode 构建后可用 adb install -r 覆盖。正式发布前另建长期密钥并离线保管。切换签名无法直接覆盖，先导出 JSON 并核实可读，再卸载旧包、安装新包、导入。卸载会清除本地数据。

## 使用

第一次打开可添加固定任务，选择每周生效日期。点击任务文字编辑，拖动右侧六点排序。今日点圆圈或右滑完成，展开已完成或已跳过可恢复。明日回车可连续输入。调整刷新时间不改变当前周期的结束时刻。

长按桌面空白处，在小部件的 Android 小部件列表中找到一日，选择今日便签或明日规划。日期打开应用，圆圈完成，右上角刷新或添加，底部按逆序撤销。在系统限制后台执行时，通过设置页的 HyperOS 指引检查自启动及省电策略。强行停止后须重新打开应用。

## 数据与一致性

- Room 数据库 one.db 版本 1。Rule 按 UUID 保存模板，days 低七位从周一至周日，删除后保留规则。Task 按 UUID 保存标题快照，template 非空表示固定任务，custom 标记当天覆盖。date + template 和 date + source 分别建唯一索引，SQLite 允许多条 NULL。Omit 以 date + rule 为联合主键，记录明日跳过，恢复时移除记录。
- Settings 单行 JSON 保存当前周期、时区、待生效分界、排序模式、顺延处理、有效完成栈、外观及恢复代号。所有写入经 Local.transact 串行读改写。业务引用在业务层及导入时验证，未配置 SQL 级外键。清理 30 个已结束日之前的数据时清空失去来源的 source。
- 小组件使用 API 31 RemoteCollectionItems、稳定行 ID 和显式广播，便于直接控制每行点击及携带版本的 Intent。Glance 暂未进行同机对照，方案待实机验证。日期、恢复代号、UUID、revision 和状态共同防止旧操作重放。桌面渲染在事务提交后执行。使用非精确 AlarmManager 和 15 分钟 WorkManager 补偿，系统省电可能推迟执行。
- JSON 版本 1 包含导出时间和完整业务快照。恢复前检查结构、唯一性、引用和业务状态，二次确认后在同一事务中替换并更新恢复代号。备份为明文，请选择本地存储并妥善保管。不会恢复桌面布局或系统权限。

## 代码入口

Book.kt 管理日期和任务规则。Store.kt 管理 Room、导入校验和调度。Widgets.kt 管理桌面与广播。Ui.kt、Home.kt 和 Settings.kt 实现 Compose 主界面与独立的 Quick 浮层。测试位于 app/src/test。
