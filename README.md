# 一日 · ONE DAY

每天都要做的事，只写一次。其余的，留给今天和明天。

**Android 12+ · 为 HyperOS 桌面设计 · 离线使用 · GPL-3.0-only**

一日把今天没做完的事放在桌面上。点任务前的圆圈即可完成，点底部的「撤销」可以按相反顺序逐项恢复。即使任务已经全部完成，撤销入口也会保留到当天结束。

| 还有一项 | 全部完成 | 撤销后 |
|:---:|:---:|:---:|
| ![桌面上还剩一项固定任务](evidence/p0.png) | ![全部完成后仍可撤销](evidence/p1.png) | ![连续撤销后两项任务回到原位](evidence/p3.png) |

*Redmi K60E 实机截图，画面使用测试任务。*

## 从桌面开始

1. 打开「一日」，添加第一项固定任务。默认每天重复，也可以只选工作日。
2. 长按桌面空白处，依次选择「小部件 → 全部应用 → 安卓小部件 → 一日」。如果当前页空间不足，长按便签拖到空白页。不同 HyperOS 版本的菜单可能有差异。
3. 在「今日便签」点 ＋ 加一件临时任务。想提前安排明天，可以再放一个「明日规划」。

明天想休息一天？在「明日」展开每日固定，点「明日跳过」，之后的安排保持不变。昨天没做完的临时任务可以选择顺延。夜里工作的人还可以把一天的分界调到凌晨四点。

## 开发状态

当前为 **0.1.0 Beta**。在 Redmi K60E、Android 14、HyperOS 2.0 上验证了 4×3 桌面便签、快速添加和连续撤销。锁屏跨日和连续七日稳定性仍待验证。系统省电策略可能推迟刷新。

[构建与安装](BUILD.md) · [实测记录](TESTS.md) · [隐私说明](PRIVACY.md) · [更新日志](CHANGELOG.md) · [参与开发](CONTRIBUTING.md)

## English

One Day is an offline Android task list designed for the HyperOS home screen. Set a weekly routine once, plan tomorrow, and check off tasks directly from a widget. Undo completed tasks in reverse order, even after the list is empty. No account, ads or internet permission.

Requires Android 12 or later. The interface is currently in Simplified Chinese. See [build instructions](BUILD.md) and [device tests](TESTS.md) for the beta's current limits.

## 作者与开发说明

**作者 · Ucri**

本项目在开发过程中使用了 **ChatGPT-6.3 Astra**，协助编写代码、调试和整理文档。

Developed by **Ucri** with assistance from **ChatGPT-6.3 Astra** for coding, debugging and documentation.

Copyright © 2026 Ucri. 本项目采用 [GNU GPL 第 3 版](LICENSE)（GPL-3.0-only）。第三方组件保留各自的许可证。
