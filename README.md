# MMCR EOTP Edition

面向 Minecraft 1.21.1、NeoForge 21.1.265 和 Java 21 的非官方源码分支。一个工程同时提供 `mmcr`（`0.2.6-eotp.3`）和 `mmcr_extra`（`0.1.28-eotp.3`）。此分支由 EOTP 社区维护，未经 MMCR 上游背书。

**这是源码发布。** 代码可编译、测试并用于开发。运行整合包所需的私有贴图、界面资源、场景、配方脚本与配置已排除。请勿用生成的 `-code.jar` 替换正式版，更不要在真实存档上尝试三款已退役接口的自动迁移。

## 构建与使用

1. 按 [构建指南](BUILDING.md) 获取公开的第三方编译依赖，构建对应的 IceAndFire-CE 适配分支。
2. 在相邻目录编译 [EOTP Core 0.0.270-dev](https://github.com/dqyxuyu2778/EOTP-Core-Public)。本项目只读 Core 的编译产物。
3. 使用本仓库的 Gradle Wrapper 构建与运行单元测试。`gametestClasses` 只编译 GameTest。运行完整游戏仍需要配套资源与运行时依赖。

## 源码导览

| 位置 | 职责 |
| --- | --- |
| [MMCR](src/main/java/cn/howxu/mmcr) | 原生控制器、结构、事务、工厂和兼容层 |
| [公共 API](src/main/java/cn/howxu/mmcr/publicapi) | 扩展接口与类型 |
| [Extra](src/main/java/dev/mmcrextra) | 端口、共享工厂预算、扩展条件、工业附魔环境和界面适配 |
| [EOTP](src/main/java/dev/eotp/edition) | 机器规则、资源联动、世界结算与展示 |
| [说明](LICENSES/EOTP-EDITION.md) | 源码基线、实质改动、移植范围和署名 |
| [性能记录](docs/ae2-performance.md) | AE2 忙碌预收的已知开销和测试范围 |

## 已知限制

- 并行自动合成密集运行时，前版对照可复现主线程分配速率上升。现有忙碌预收、支付检查和工厂调度继续保留。等待上游更新后再复测。
- 独立 Extra 中的 9、36、144 槽二型样板接口已经退役，无自动 ID 映射。旧世界应先在原版本排空队列、结清退款、取出样板并完成手动更换。非二型 144 槽接口仍保留。
- 本项目与原版 MMCR、独立 Extra 共享模组 ID，不能同时加载。源码中的测试和编译通过记录不代表完整整包、所有可选附属、存档或性能已通过实机验收。

## 许可、作者与来源

基于 [Modular Machinery Community Refoxed](https://github.com/Nibelungorum/ModularMachinery-Community-Refoxed/tree/6d71046e437753f24177f623f5ce4b61865dd6d9) 和 [Modular Machinery CR Extra](https://github.com/dqyxuyu2778/Modular-Machinery-CR-Extra/tree/d46084f7c496c67b9e250eed177d0cbf28794bc2)。感谢 howxu、HellFirePvP、wiiv、KasumiNova、CZHMC、shifen0520、MMCE、MMCR 及各项目贡献者。

本分支与迁入的 EOTP 自有源码以 [GNU GPL 第 3 版](LICENSE)（`GPL-3.0-only`）发布。第三方作品保留各自许可。请一并查阅 [原上游声明](UPSTREAM-README.md)、[NOTICE](NOTICE)、[第三方清单](THIRD_PARTY_NOTICES.md) 和 [Extra 声明](LICENSES/extra/THIRD_PARTY_NOTICES.md)。公开整理日期为 2026-12-29。OpenAI Codex 协助移植、构建适配、审查、文档与测试。
