# 汽水广告助手（qishui-helper）

安卓无障碍小工具：在汽水音乐里自动完成「金币面板 → 继续领 → 看激励广告 → 领取成功 → 领取奖励」的循环，领免费听时长 / VIP 奖励。

- 手机上点一次「一键运行」即可，**不需要电脑、不需要 Root、不需要 AScript / xposed**
- 纯本机运行，中文 OCR 模型打包在 APK 内，**不联网上传任何内容**
- 只用无障碍服务做界面点击：不读账号、不解包、不伪造请求

## 工作原理

1. 控件树里找到播放页右上角的「金币入口」节点 → 点击打开金币面板
2. 面板 / 广告页 / 弹窗没有可读的控件文本 → 用 `AccessibilityService.takeScreenshot()` 截屏 + ML Kit 中文 OCR
3. 按白名单识别按钮并模拟点击：`领取奖励` > `领取成功` > `继续领` > `跳过` > `继续观看`
   - 倒计时文案（`33秒后可领取奖励 ×`）先排除，避免误点
   - 白字绿底的「继续领」常被 OCR 认错，用同行文案「再看N次领第N天VIP」当锚点推算按钮位置
   - 停在面板认不出按钮时自动轻微上下滑动重试（最多 3 次）
4. 只在汽水音乐（`com.luna.music`）位于前台时工作；切到其他 App 不截图、不点击

## 环境要求

| 项 | 要求 |
|---|---|
| 系统 | Android 11+（`minSdk 30`，`targetSdk 35`） |
| 实测设备 | Redmi K70 / HyperOS，1440×3200 |
| 汽水音乐 | 已安装并登录（包名 `com.luna.music`） |

## 安装与使用

1. 到 Releases 下载 `app-debug.apk`，传到手机安装（允许安装未知来源应用）
2. **开启无障碍**：设置 → 更多设置 → 无障碍 → 已下载的应用 → 汽水广告助手 → 开启
   - 小米 / 红米若提示「受限设置」，先去应用详情页允许受限设置再回来开
3. 打开 App → 允许通知 → 点 **一键运行**，自动跳进汽水音乐开始循环
4. 想停：回 App 点 **停止**，或关闭无障碍里的「汽水广告助手」
5. 建议：把本应用的省电策略设为「无限制」、自启动打开，避免被系统冻结

## 权限说明

| 权限 | 用途 |
|---|---|
| 无障碍服务（`BIND_ACCESSIBILITY_SERVICE`） | 读取界面节点、截屏 OCR、模拟点击 |
| 通知（`POST_NOTIFICATIONS`） | 前台服务常驻通知 |
| 前台服务 `specialUse` | 防止进程被系统冻结 |

## 已知限制

- 汽水音乐改版（按钮文案变化）可能需要更新关键词
- 锚点兜底按屏幕比例算位置，极端分辨率可能点偏
- 不支持息屏 / 锁屏下运行（广告必须在前台可见才会发奖励）
- 不支持锁屏自动唤醒，需要每天打开一次或点一次「一键运行」

## 构建

需要 JDK 17、Android SDK 35、Gradle 8.9（或使用仓库里的 `gradlew`）：

```bash
export JAVA_HOME=<jdk17 目录>
export ANDROID_HOME=<Android SDK 目录>
./gradlew assembleDebug
# Windows: gradlew.bat assembleDebug

adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 项目结构

| 文件 | 作用 |
|---|---|
| `app/src/main/java/cn/bai/qishuihelper/MainActivity.java` | 界面：一键运行 / 停止 / 无障碍设置入口 |
| `app/src/main/java/cn/bai/qishuihelper/AdClickService.java` | 无障碍服务：节点点击 + 截屏 OCR + 手势点击 |
| `app/src/main/AndroidManifest.xml` | 无障碍服务、前台服务、`com.luna.music` 包可见性声明 |
| `app/src/main/res/xml/accessibility_service.xml` | 无障碍能力：截屏、手势、读取窗口内容 |

## 免责声明

本项目为个人学习 / 自动化研究用途，与汽水音乐官方无关。使用自动化脚本可能违反目标应用的用户协议，由此产生的账号限制等风险由使用者自行承担。

## License

[MIT](LICENSE)
