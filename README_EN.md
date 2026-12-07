# VTGOOGLE

English | [简体中文](README.md)

A lightweight Xposed / Vector / LSPosed module for vivo **OriginOS (CN ROM / Android 16–17)** that restores native Google ecosystem features and gestures, featuring a **Material 3 settings UI**, **dynamic `com.vivo.upslide` bytecode matching**, and **GitHub Actions CI**.

---

## Features

| Feature | Scope | Description |
|---|---|---|
| **Restore Google System Features** | `android` | Removes `cn.google.services` and injects `GOOGLE_EXPERIENCE` + `CONTEXTUAL_SEARCH` at runtime without touching `/product` overlays (soft-reboot required on toggle) |
| **Power Double-Tap Remap** | `android` | Launches **Google Wallet** (or a custom app / off), handles lockscreen wakeup & keyguard dismissal, and preserves `Power + VolDown` screenshots |
| **0.5s Power Hold → Gemini** | `android` | Replaces Jovi with the native Google Assistant / Gemini overlay while keeping the 3s power menu intact |
| **Nav-Bar Long-Press → Circle to Search** | `android` + `com.vivo.upslide` | Dynamically resolves obfuscated `UpSlide` symbols, cancels Launcher recents animations cleanly, and offers a `0–150 ms` settle-delay slider |
| **Disable SecIME Password Hijack** | `android` | Forces `VivoInputMethodManagerServiceImpl.isSecImsOn()` to `false` so Google Password Manager & Autofill inline suggestions work on password fields |
| **Full Native FCM Push Delivery** | `android` | Exempts C2DM/FCM broadcasts, prevents GMS freezing, unfreezes non-virus apps on FCM receipt, and allows cold GMS push bringup |
| **All-App Android Live Updates** | `android` + `com.android.systemui` | Unlocks all three CN ROM gates: bypasses both `system_server` and `SystemUI`/Origin Island allowlists, prevents `checkWhenPackageChanged` from disabling `OP_POST_PROMOTED_NOTIFICATIONS` (AppOps `163`) on app install, and includes a one-tap Root audit/fix (`--uid allow`) for pre-existing apps |
| **Android Auto USB Handshake (Default OFF)** | `android` | Optional toggle forwarding `PROJECTION_STARTED` handshake to `IUsbManager` on CN ROMs |

---

## Dynamic `UpSlide` Deobfuscation

Because `com.vivo.upslide` is R8-obfuscated and changes across OriginOS updates, `VTGOOGLE` ships a zero-native-dependency pure-JVM DEX bytecode analyzer (`DexParser` + `UpSlideSignatureResolver`). It locates all 15 target classes and methods via stable log strings and bytecode invocation sequences, caching results per `UpSlide.apk` fingerprint.

---

## Installation

1. Install **LSPosed** or **Vector** on your rooted OriginOS device.
2. Install the `VTGOOGLE` APK and enable it in your Xposed manager with scope:
   - **System Framework (`android`)**
   - **`com.vivo.upslide`**
   - **System UI (`com.android.systemui`)**
3. Perform a **Soft Reboot**.
4. Open **VTGOOGLE**:
   - Verify the status card reports **Module Active** and inspect live hook health & resolved `UpSlide` symbols.
   - For apps installed before activating `VTGOOGLE`, tap **Audit & Fix Existing Apps (Root)** to grant `POST_PROMOTED_NOTIFICATIONS` (`appops allow`).

---

## Building & CI

### Local Build

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

### GitHub Actions Signing Secrets (Optional)

`.github/workflows/build.yml` runs unit tests and builds Debug + Release APKs on pushes, PRs, and `v*` tags. To sign releases with your own keystore, configure:

- `KEYSTORE_BASE64`: Base64-encoded keystore file
- `KEYSTORE_PASSWORD`: Keystore password
- `KEY_ALIAS`: Key alias
- `KEY_PASSWORD`: Key password

If omitted, Release builds fall back to debug signing so CI artifacts remain immediately installable.

---

## License

Licensed under the [GNU General Public License v3.0](LICENSE).
