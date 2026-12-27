# PowerFocus v1.3.12

## Fixes
- **彻底修复「设置」与其他所有模块之间切换时底栏滑块与页面动画消失的问题**：合并 `SkinnableChrome.kt` 中 `SkinAppShell` 的两个重复 `native()` Compose 调用点，避免进出「设置」（`forceNative = true`）时销毁重建整棵 Composition 子树，所有 5 个主板块（时间轴 / 专注 / 记账 / AI 助手 / 设置）之间切换现已全程丝滑弹簧滑动。
