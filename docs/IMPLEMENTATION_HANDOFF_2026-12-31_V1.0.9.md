# Android V2 v1.0.9 修复交接（2026-12-31）

## 基线与当前状态

- 正式基线：v1.0.8，发布源码 SHA：`b43c86ce5843645534773634de90749c659c0d4b`。
- 修复分支：`work/v1.0.9-p0-p1-fixes`。
- 代码修复最新提交（文档提交前）：`44d50598cbc7d9d593d8330a7556d6ee6e6f8583`。
- 目标版本：v1.0.9，versionCode 100011。此文档写入时，修复分支尚未提升到 main，main 精确 SHA 的 CI 和签名发布都仍待验证。
- 必须遵循根目录 `AGENTS.md`。静态源码修改、CI 编译通过、上游实际播放、真机行为必须分开记录，不能互相代替。

## 本轮修复范围

1. **MediaSession 安全与首页隔离**：MediaItem/Timeline getter 及 push listener 回调均剥离本地 Core proxy capability URL；无全屏正片时隐藏首页预览状态并阻止外部播放/准备命令。
2. **按需连接媒体服务**：只在全屏播放会话存在时连接 MediaController，避免首页推荐页主动拉起 PlaybackService。
3. **冷启和深链接竞态**：恢复/深链接路由完成前不允许首页预览起播；播放深链接采用挂起入口等待加载处理结束；详情页使用解析后的 `matchedDetail.card`，避免占位标题污染收藏/追更。
4. **后台生命周期**：点开剧集仍在解析时退后台，加载完成后不能立刻出声；通知栏/耳机主动续播时清理后台暂停标记。
5. **PiP 关闭**：关闭 PiP 后持久化快照强制 `fullscreenPlayer = null`，避免下次冷启重新弹出已关闭的视频。
6. **外部搜索深链接**：移除 `remember` 与 `rememberSaveable` 混用的 nonce，改用 query 消费回调。
7. **TV 常亮**：`keepScreenOn` 按真实 `state.playing` 更新，暂停/失败允许息屏。
8. **追更和写盘容错**：主检查失败会进入失败统计；Library/FollowUp 防抖写盘重抛取消异常、捕获普通写盘异常并保留 revision 以便后续重试。
9. **Surface 与实验室文案**：经典/队列播放模式不再因 warmup 槽存在就挂载双 TextureView；只有双核接力模式才挂双槽，非必要暖槽 Surface 不创建。DirectRAM 文案说明 Core Range 保留 0–4 MiB 元数据缓存。
10. **播放器 UI**：竖屏弹幕层下移约三行（首行接近原布局最后一行位置）；手机播放器控件可见时横竖屏均显示旋转按钮；旋转退出时不再由两个独立 effect 重复重置屏幕方向。

## 自动化验证要求

在合入 main 后绑定最终提交 SHA 执行：

```bash
bash scripts/fetch-core-v2-aar.sh
./gradlew --no-daemon testDebugUnitTest
./gradlew --no-daemon :app-mobile:assembleDebug :app-mobile:assembleRelease :app-tv:assembleDebug
```

要求：
- Android V2 CI 对精确 SHA 全绿，包含单测、mobile Debug/Release、TV Debug 构建、Core provenance 和 staging artifacts。
- 签名 Release 必须复用成功 CI 的精确源代码 SHA 与 Core provenance。
- 新增 MediaSession callback URL 脱敏/非全屏播放隔离回归测试和 FollowUp 失败计数回归测试均通过。

## 必须真机验证（不能以 CI 代替）

- 竖屏弹幕首行下移后与旧布局末行高度相近；横屏不会过度遮挡。
- 横屏能看到旋转按钮；横屏播放旋回竖屏至少重复 10 次，每次停留 30 秒，确认无闪退、黑屏、音频中断、Surface/进度控制异常。
- 首页预览不显示活跃媒体通知、不响应锁屏/蓝牙播放而在后台出声；进入正片后媒体通知与耳机控制可用。
- `beixiaoguo://play/<id>?episode=3` 冷启/加载期间退后台/进程重启，`session-v2.json` 不被洗空。
- `beixiaoguo://series/<id>` 详情加载完后标题、封面、收藏和追更操作均使用实际作品对象；Activity 重建后连续触发两次搜索深链接都执行。
- PiP 划掉关闭后再启动不恢复已关闭视频；TV 暂停/失败时系统屏幕可超时息屏。
- 存储空间不足时防抖写盘异常不会崩溃应用；追更检查的失败数和模拟失败路径一致。

## 接手步骤

新会话优先阅读本文件、`AGENTS.md`、`docs/HANDOFF.md`，确认 main 头部、对应 Actions run 和发布资产 SHA。不要只依据分支存在或提交消息就判断修复完成。未取得真机结果的项目必须继续标记为待验证。

## 最终发布结果（2026-12-31）

v1.0.9 已经发布为正式 Release：https://github.com/xiaobei206/beixiaoguo-android-v2/releases/tag/v1.0.9

- APK 构建源码 SHA：`af5c94997c9c67af3ed56c519cc5f6753f6f7477`
- Android CI：run 52927332861，成功：https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52927332861
- 签名 Release：run 52927687619，成功：https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52927687619
- 版本：`1.0.9`，versionCode `100011`
- 手机 APK SHA-256：`8a0bd6fceb847e46593ca6a5d13300c1723e089ce72bbf16baa9248670d2ec7b`
- TV APK SHA-256：`7e9eedac2f381bbb20a5a535596abb768824849938b5092c5737db3cae885d60`
- 手机下载：https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.9/beixiaoguo-android-mobile-v1.0.9.apk
- TV 下载：https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.9/beixiaoguo-android-TV-v1.0.9.apk
- 校验文件：https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.9/SHA256SUMS.txt

此前“等待 CI 和签名发布”的状态已过时，以上结果为准。CI 通过不代表真机验收完成；尤其横屏旋回竖屏是否还闪退，必须安装此 APK 后实际复测。弹幕高度、旋转控件、锁屏与蓝牙隔离、PiP 关闭和 TV 息屏同样仍须按设备清单验收。
