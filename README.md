# VTGOOGLE

[English](README_EN.md) | 简体中文

面向 vivo **OriginOS（CN ROM / Android 16–17）** 的轻量级 Xposed / Vector / LSPosed 模块，用于在保留国行系统稳定性的同时恢复完整原生 Google 生态与交互体验，配备 **Material 3 设置前端**、**`com.vivo.upslide` 动态字节码自适应** 与 **GitHub Actions 自动构建**。

---

## 核心功能

| 功能 | 作用域 | 说明 |
|---|---|---|
| **恢复谷歌系统特性** | `android` | 运行时移除 `cn.google.services`，注入 `GOOGLE_EXPERIENCE` 与 `CONTEXTUAL_SEARCH`（无需修改 `/product` 分区，改开关需软重启生效） |
| **双击电源键重映射** | `android` | 默认打开 **Google 钱包**（支持自定义应用或关闭），自动处理锁屏唤醒与解锁；100% 保留「电源键 + 音量下」截屏 |
| **长按电源键 0.5 秒唤起 Gemini** | `android` | 替换 Jovi 语音为原生 Google 助理 / Gemini 浮层，完整保留长按 3 秒电源菜单 |
| **长按底部小白条唤起即圈即搜** | `android` + `com.vivo.upslide` | 动态识别 `UpSlide` 混淆符号并取消桌面最近任务动画，可调 `0–150 ms` 等待延迟防闪屏 |
| **禁用安全键盘密码劫持** | `android` | 令 `VivoInputMethodManagerServiceImpl.isSecImsOn()` 返回 `false`，恢复 Google 密码管理器与自动填充内联建议 |
| **解锁完整原生 FCM 推送** | `android` | 豁免 C2DM/FCM 广播过滤、禁止系统冻结 GMS、允许 FCM 唤醒非恶意冻结应用并放行冷启动拉起 |
| **全应用解锁原生 Live Updates** | `android` + `com.android.systemui` | **三锁全解**：解除 `system_server` 与 `SystemUI`（原子岛）双重国行白名单限制 + 拦截新安装应用时默认关闭 `OP_POST_PROMOTED_NOTIFICATIONS`（AppOps `163`）；前端另附存量应用一键检测/修复（Root） |
| **Android Auto USB 握手（默认关闭）** | `android` | 可选开关，在国行 ROM 上转发 GMS 车载投屏 USB 握手至 `IUsbManager` |

---

## 动态特征自适应（UpSlide）

OriginOS 每次小版本更新都会重新混淆 `com.vivo.upslide` 内部类名与方法名。`VTGOOGLE` 内置纯 JVM DEX 字节码扫描器（零 `.so` 原生库依赖），基于稳定日志字符串与字节码调用序列在首次加载时自动解析全部 15 个目标符号，并按 `UpSlide.apk` 路径/大小/时间戳缓存结果。

---

## 安装与使用

1. 确保设备已安装 **LSPosed** 或 **Vector**（Zygisk Next / KernelSU 等环境）。
2. 安装 `VTGOOGLE` APK，并在 Xposed 管理器中启用模块，勾选作用域：
   - **系统框架 (`android`)**
   - **`com.vivo.upslide`**
   - **系统界面 (`com.android.systemui`)**
3. 执行一次**软重启（Soft Reboot）**。
4. 打开 **VTGOOGLE** 应用：
   - 确认顶部状态卡片显示「模块已激活」及 Hook 健康计数。
   - 若升级前已安装过支持原生 Live Updates 的应用（如 Google Maps、Google Wallet 等），点击底部「**检测并修复存量应用权限（Root）**」即可一键放行 `POST_PROMOTED_NOTIFICATIONS`。

---

## 本地构建与 GitHub Actions

### 本地构建

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

### GitHub Actions 签名配置（可选）

仓库内置 `.github/workflows/build.yml`，每次推送或打 `v*` 标签会自动构建并上传 APK。如需发布正式签名包，可在仓库 **Settings → Secrets and variables → Actions** 中添加：

- `KEYSTORE_BASE64`：`.jks` / `.keystore` 文件的 Base64 编码
- `KEYSTORE_PASSWORD`：Keystore 密码
- `KEY_ALIAS`：密钥别名
- `KEY_PASSWORD`：密钥密码

未配置上述 Secret 时，CI 会自动使用 debug 签名生成可直接安装的测试构建包。

---

## 免责声明

本项目基于 [GNU General Public License v3.0](LICENSE) 开源，仅供学习与个人设备研究使用。修改系统框架行为可能因系统更新产生兼容性差异，使用前请做好数据备份。
