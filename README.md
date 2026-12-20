# VTGOOGLE

在 vivo 国行 OriginOS 上使用 Google 钱包、数字助理、即圈即搜、FCM 推送和原生实时更新。模块也可以把航班和 12306 行程整理成 Google 钱包能尝试导入的卡券。

[下载 1.2.0-beta.2](https://github.com/xkkabishou/VTGOOGLE/releases/tag/121-1.2.0-beta.2) · [反馈问题](https://github.com/xkkabishou/VTGOOGLE/issues) · [旧版 1.1.0](https://github.com/xkkabishou/VTGOOGLE/releases/tag/v1.1.0) · [GPL-3.0](LICENSE)

> **旧版用户请先看这里**
>
> 本次测试版的包名是 `io.github.xkkabishou.vtgoogle`，使用独立长期签名。早期 `io.github.vtgoogle` 与本版无法覆盖升级，偏好和卡券历史也不会自动迁移。若旧版启用了后台省电，请先在旧版里关闭该功能并核对相关系统设置。停用旧模块后，再启用本版。请勿同时启用两版。

## 支持范围

面向国行 OriginOS 的 Android 16–17 版本，主要适配基线为 vivo X200 Ultra、OriginOS 7、Android 17。系统修改依赖 [Vector](https://github.com/JingMatrix/Vector) 或支持相应 Xposed 接口和跨进程偏好的 LSPosed 框架。需自行安装并配置必要的 Google 服务。

本次新包名版本已完成构建、单元测试与发布包检查，尚未单独装机验证。功能基线来自旧包名的开发版。系统与插件升级可能改变内部接口。

## 选用功能

| 功能 | 默认状态 | 效果与限制 |
| --- | --- | --- |
| Google 系统特性 | 开启 | 在运行时调整国行系统向应用报告的特性，保留系统分区。 |
| 电源键 | 开启 | 双击打开钱包，可选择其他应用或关闭。按住约半秒调用默认数字助理，保留系统截屏组合和长按电源菜单。 |
| 即圈即搜 | 开启 | 长按底部手势条发起上下文搜索。手势组件版本变化时会重新匹配目标方法。 |
| 密码输入 | 开启 | 允许当前输入法和自动填充服务接管密码框。偏好系统安全键盘时可关闭此项。 |
| FCM 推送 | 开启 | 调整 Google Play 服务与接收方的唤醒限制。可排除使用系统推送或自有通道的应用，减少重复提醒。 |
| 实时更新 | 开启 | 让支持 Android 实时更新的应用有机会显示原生进度通知与原子岛。仍需应用实际发送符合条件的通知。 |
| 钱包行程导入 | 自动识别关闭 | 手动分享图片、粘贴行程文字，或按需开启通知与截屏识别。 |
| 后台省电 | 关闭 | 分组管理 Google Play 服务组件、后台扫描和诊断设置。需要 Root。 |
| 其他选项 | 关闭 | Android Auto USB 握手、隐藏智慧引擎通知、阻止系统自动将 QQ 加回省电白名单，分别控制。 |

## 锁屏推送与 VPN

公开版 1.2.0-beta.1 用户可直接覆盖安装。请检查已保存的 FCM 排除名单和 VivoPush 自动排除选项。新安装默认允许所有应用按需接收推送。

收到 FCM 后，模块为接收应用在 10 秒内新提交的即时作业放行后台配额，并单独处理 Gmail 的推送同步。保留温控、通知权限和手动强停。Google Play 服务的单次心跳和重连闹钟按原计划运行，Google 自行决定间隔。网络断流仍可能导致延迟。

如需 FCM 跟随 VPN，请在框架中勾选 Google Play 服务，确保 VPN 接管该服务，并检查 VPN 内的分流规则。未连接 VPN 时允许直连。此功能不更改其他应用的网络设置。升级后需重新加载系统框架和 Google Play 服务。

## 安装与作用域

1. 从发布页下载 `VTGOOGLE-1.2.0-beta.2.apk`，核对校验值后安装。
2. 在框架管理器中为主用户启用 VTGOOGLE。需要完整功能时勾选下表五项，单独使用行程导入可以跳过此步。
3. 按框架说明重新加载相关进程。涉及系统框架时需重新加载系统框架。临时 Root 设备整机重启后可能失去 Root。
4. 打开 VTGOOGLE，核对首页的激活状态、系统钩子和手势组件匹配情况。调整系统特性开关后需要重新加载系统框架。

| 作用域 | 负责的功能 |
| --- | --- |
| 系统框架 `android` | 系统特性、电源键、上下文搜索、输入法、FCM、实时更新、可选省电策略与车载握手 |
| Google Play 服务 `com.google.android.gms` | 让 FCM 推送连接跟随当前 VPN |
| 系统手势 `com.vivo.upslide` | 长按底部手势条 |
| 系统界面 `com.android.systemui` | 实时更新、原子岛插件衔接与可选的智慧引擎通知过滤 |
| 系统界面插件 `com.vivo.systemuiplugin` | 原子岛进程中的二次资格判断 |

无需勾选银行应用、Google 钱包、播放器或每一个需要接收 FCM 的应用。

## 权限与数据

- **应用列表**　实时更新检查会读取已安装应用声明的权限，包含无桌面入口的应用。修复已有应用的授权时会列出目标清单，经用户确认后调用 Root。停用模块不会自动撤销已经写入的系统授权。
- **行程通知**　自动识别需要系统通知使用权，可读取相关应用通知中显示的短信或出行信息。仅手动导入时无需授予通知使用权。
- **截图与识别**　自动扫描还需要照片访问权限。使用 Google Play 服务提供的端侧条码和中文识别模型，首次使用可能需要联网下载模型。依赖库在最终安装包中声明了网络权限。参见 [ML Kit 条码识别](https://developers.google.com/ml-kit/vision/barcode-scanning/android?hl=zh-cn) 和 [文字识别](https://developers.google.com/ml-kit/vision/text-recognition/v2/android?hl=zh-cn)。
- **本地记录**　近期行程摘要最多保存 15 条，生成的卡券保存在本机应用缓存。打开导入界面时会将对应文件交给 Google 钱包。清除应用数据会同时清除偏好和历史。请勿在公开反馈中上传票面、姓名、订单号或条码。
- **卡券限制**　生成的 `.pkpass` 未经承运人签名，能否导入取决于钱包版本。无原始条码的卡片用于查看行程，乘车、登机请使用承运人认可的凭证。

## 省电与恢复

省电总开关默认关闭，分组初始为全选。**启用前先检查分组**，依赖个人安全服务、离线设备查找、附近共享或跨设备连接的用户应保留相应组件。关闭后台扫描也会改变系统级 Wi-Fi 与蓝牙扫描设置。QQ 白名单选项可能影响熄屏收信，智慧引擎过滤会隐藏该应用的全部通知，包括耗电提醒。

启用省电后，模块会以 Root 应用所选设置，并在可用时写入 `98_xkkabishou_vtgoogle_gms_power.sh`。关闭该功能会移除本版脚本，将受管组件切回系统默认状态，并按预设恢复扫描和诊断设置。恢复值可能与开启前的个人设置不同。

移除模块前，先在模块内恢复省电设置，按需撤销系统通知使用权和照片权限，再在框架中停用并重新加载相应进程。系统更新后出现异常，可先停用相关作用域，保留机型、系统版本和脱敏后的错误信息。

## 构建

使用 JDK 17、Android SDK 35、Build Tools 35.0.1 和仓库中的 Gradle Wrapper。

```sh
./gradlew testDebugUnitTest testReleaseUnitTest lintDebug lintRelease
./gradlew assembleDebug assembleRelease
```

具备合法取得的本机手势组件时，可将其放在仓库本地的 `work/framework/UpSlide.apk` 运行真实文件匹配测试。没有该文件时只跳过这一项，其他单元测试仍会执行。请勿提交系统组件。

发布构建启用 R8，输出 `app/build/outputs/apk/release/app-release-unsigned.apk`。持续集成只检查构建，不持有发布密钥。公开测试版在本机签名。使用 `apksigner verify --print-certs` 可核对证书 SHA-256。

```text
787b12cacd71a2cab33bfa9946043e880f021a773302b6ff1348e1144ae75804
```

项目代码按 [GPL-3.0-only](LICENSE) 发布。[第三方组件说明](app/src/main/assets/licenses/NOTICE.txt) 随 APK 提供。本项目由社区独立开发，与 Google、vivo 和框架维护团队无隶属关系。
