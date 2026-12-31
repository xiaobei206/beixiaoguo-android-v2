# V2 文档导航

本目录是 Android V2 的开发接力入口。状态判断以当前主分支源码、与该提交 SHA 完全匹配的 CI 和可保存的真机证据为准。

## 推荐阅读顺序

1. **[HANDOFF.md](HANDOFF.md)**：新接手者先看这里，包含架构入口、构建命令、约束和接手步骤。
2. **[PROJECT_STATUS.md](PROJECT_STATUS.md)**：当前哪些部分已实现、哪些已由 CI 验证、哪些仍未验收。
3. **[V1_TO_V2_UI_MIGRATION.md](V1_TO_V2_UI_MIGRATION.md)**：逐项对照 V1 独立 UI 文件和 V2 对应文件，避免把“V2 有一套页面”误判为“V1 已完整移植”。
4. **[DEVICE_VALIDATION.md](DEVICE_VALIDATION.md)**：手机、TV、播放、遥控器、接力和性能验收记录表。
5. **[NEXT_STEPS.md](NEXT_STEPS.md)**：按 P0/P1 排序的下一阶段执行计划。

根目录仍保留 [README.md](../README.md)、[AGENTS.md](../AGENTS.md)、[CORE_V2_GAPS.md](../CORE_V2_GAPS.md) 与 [DEPENDENCY-LICENSES.md](../DEPENDENCY-LICENSES.md)，分别作为项目快速介绍、工程红线、Core 能力边界和许可证依据。

## 崩溃诊断 Debug 包

复现播放闪退时，按 [CRASH_DIAGNOSTICS_DEBUG.md](CRASH_DIAGNOSTICS_DEBUG.md) 安装独立 Debug APK，并在复现后导出崩溃现场文件。

## 状态用语

- **已实现（源码）**：在当前源码中找到对应实现；不代表实机无缺陷。
- **CI 通过**：成功的 GitHub Actions run 的 head SHA 与被审查提交完全一致。
- **待验收**：缺少足够的自动化或真实设备证据。
- **未实现/未配置**：当前代码或发布配置中没有可证明的完整实现。
- **阻塞**：依赖设备、密钥、上游契约或其他当前不可替代的条件。

不要把估算百分比、文件存在、编译成功或旧 SHA 的成功 CI 当作交付完成证据。每次接力更新都应记录检查日期、HEAD SHA、匹配 CI run，以及仍未完成的项目。

## Latest handoff (2026-12-31)
- [Full closure implementation handoff](IMPLEMENTATION_HANDOFF_2026-12-31.md): source scope, exact-SHA CI/Release verification, physical-device checks and continuation steps.
- [HANDOFF.md](HANDOFF.md): latest implementation summary and architecture invariants.

## Published release status
- v1.0.8 [Release](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/tag/v1.0.8) — CI run 52896342871 and signed release run 52897192959 passed for source SHA `b43c86ce5843645534773634de90749c659c0d4b`.
- Check `HANDOFF.md`, `IMPLEMENTATION_HANDOFF_2026-12-31.md` and `DEVICE_VALIDATION.md` for assets, checksums and remaining device validation.

## v1.0.9 current handoff

当前修复清单及新会话交接请看 [IMPLEMENTATION_HANDOFF_2026-12-31_V1.0.9.md](IMPLEMENTATION_HANDOFF_2026-12-31_V1.0.9.md)。
