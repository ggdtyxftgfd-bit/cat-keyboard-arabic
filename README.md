# 🐱 Cat Keyboard (`CatIME`) v1.0.0

> **Crafted by X: `@maobao_ai`**  
> A 100% offline, zero-internet-permission Android keyboard where an animated cat strikes every key you press with elastic dual paws, real-time eye tracking, sweat drops, angry delete eyes, combo popups, and password blindfold privacy mode.

[English](#-english-guide) | [简体中文](#-中文使用教程)

---

## ✨ Features

- **4 Selectable Cats** (instant switch inside the keyboard toolbar or app):
  - **Black Cat (`小黑猫`)** — Classic shadow silhouette with whiskers & bean-feet
  - **Tabby (`大橘猫`)** — Warm orange tabby stripes & soft cream bib
  - **Calico (`三花猫`)** — Two-tone orange & charcoal paws + dual-color paw prints
  - **Siamese (`暹罗猫`)** — Cream coat, chocolate mask/paws & sapphire blue eyes
- **Procedural 60/120fps Cat Physics**:
  - Dual-paw strike scheduler (simultaneous left + right strikes on rapid typing) with soft curved whip retraction
  - Real-time pupil gaze tracking toward every tapped key
  - High-speed typing sweat drops, angry squinted eyes on Backspace delete, and `×30 / ×50 / ×100` combo popups
  - **Password Privacy Mode**: Automatically covers its eyes with both paws and suppresses paw prints in password fields
- **3 Built-in Layouts + Bilingual UI (EN / 中文)**:
  - **English 26-Key** (auto-default on English devices, double-space `. ` support)
  - **Pinyin 26-Key** (uppercase key display, offline Chinese + Emoji dictionary)
  - **Pinyin 9-Grid (T9)** (one-hand big keys + dynamic left-column syllable filter)
- **Privacy & Performance**:
  - Zero `INTERNET` permission — 100% local offline execution
  - Low-latency `SoundPool` key audio with automatic Bluetooth mute (prevents 200ms BT audio lag)
  - Auto-sleeps animation loop when hidden for 0% background battery drain

---

## 🇺🇸 English Guide

### Download & Install (`v1.0.0`)

1. Download **`CatKeyboard-v1.0.0.apk`** from [Releases](../../releases/tag/v1.0.0) (or `releases/CatKeyboard-v1.0.0.apk`).
2. Tap the APK on your Android phone (Android 7.0+ / API 24+) and allow installing unknown apps if prompted.
3. Open **Cat Keyboard**:
   - **Step 1**: Tap **Enable in System Settings** and turn on **Cat Keyboard**.
   - **Step 2**: Tap **Switch to Cat Keyboard** and select **Cat Keyboard**.
4. Test right inside the **Live Typing Playground** (normal box + password box) or open any app!

### Quick Tips

- Tap the **Cat icon** in the top toolbar to switch between all 4 cats anytime.
- Tap the **Keyboard icon** in the top toolbar to switch between **English 26-Key**, **Pinyin 26-Key**, and **Pinyin 9-Grid**.
- Tap the **Gear icon** for Key Sound, Haptics, BT Auto-Mute, Dark Mode, and UI Language (`Auto / EN / 中文`).
- In any sub-panel, tap **`←`** (or swipe Back) to return directly to typing.

---

## 🇨🇳 中文使用教程

### 下载与安装（`v1.0.0`）

1. 在 [Releases](../../releases/tag/v1.0.0)（或仓库内 `releases/CatKeyboard-v1.0.0.apk`）下载 **`CatKeyboard-v1.0.0.apk`**。
2. 在安卓手机（Android 7.0 及以上）点击安装（若系统提示未知来源，允许安装即可）。
3. 打开 **「猫咪输入法」** App：
   - **第 1 步**：点击「在系统设置中开启」，打开「猫咪输入法」开关。
   - **第 2 步**：返回 App 点击「切换为猫咪输入法」，选中「猫咪输入法」。
4. 直接在首页「即时手感测试」里体验，或打开微信/备忘录等任意 App 开始打字！

### 玩法与快捷功能

- **换猫**：点击键盘顶栏第 3 个 **猫头图标**（或在 App 首页）随时切换 **小黑猫 / 大橘猫 / 三花猫 / 暹罗猫**。
- **切换键盘布局**：点击顶栏第 2 个 **键盘图标**，支持 **拼音 9 宫格 / 拼音 26 键（全大写）/ 英文 26 键** 一键切换；底部 `中/英` 键支持双向记忆切换。
- **彩蛋动作**：快速连打触发**蓝色汗珠 + 双爪齐发**；长按退格触发**半月生气眯眼**；累计敲击 30/50/100 次触发橙色连击；点进**密码输入框**小猫自动**双手捂眼防窥**。
- **设置**：点击左上角 **齿轮图标** 可在键盘内直接开关音效、震动、蓝牙自动静音、深色模式及界面语言（`Auto / EN / 中文`）。

---

## 🧠 How It's Built (Concise Dev Breakdown)

- **3-Layer Offline Stack (Pure Kotlin, Zero NDK, Zero Internet)**:
  1. **IME & Canvas Keyboard (`CatInputMethodService` + `CatKeyboardView`)**: Single-Canvas key rendering firing on `ACTION_DOWN` (zero key-preview popups to avoid blocking paws), supporting English 26-Key, uppercase Pinyin 26-Key, and T9 Pinyin 9-Grid.
  2. **Offline Pinyin + T9 + Emoji Engine (`OfflinePinyinEngine`)**: Pre-indexed 3,757 chars + phrases + emojis built via Python, supporting both full Pinyin and T9 digit-to-syllable filtering.
  3. **Procedural Cat Overlay (`CatOverlayView` + `CatVectorDrawer`)**: Non-intercepting transparent Canvas layer driving 4 vector cat breeds at 60/120fps.
- **4 Tricks That Make the Cat Feel Alive**:
  - **Dual-Paw Scheduler & Whip Curve**: Dispatches the idle paw on rapid taps for simultaneous dual-strikes; straight 38ms snap strike + 120ms quadratic Bezier whip retraction.
  - **Eye Tracking & Expression FSM**: Pupils lerp toward every struck key; 1.4s rolling tap rate triggers sweat drops; Backspace triggers slanted angry eyes; password fields trigger blindfold privacy mode.
  - **Zero-GC Particles & 0% Idle CPU**: 40-slot object pool for paw prints; `Choreographer` and blink timers auto-stop on `onWindowVisibilityChanged(GONE)`.
  - **Zero-Lag Audio (`CatSoundEngine`)**: `SoundPool` + `AudioDeviceCallback` cached Bluetooth detection (zero Binder IPC on key press, auto-mutes on BT headphones to avoid 200ms latency).
- **3 Real Android IME Pitfalls Fixed**:
  - Overrode `onMeasure()` + `onEvaluateFullscreenMode() = false` so the transparent overlay never stretches the IME window fullscreen.
  - Implemented UTF-16 grapheme/ZWJ deletion (`deleteOneGraphemeBeforeCursor`) so Backspace never breaks multi-codepoint emojis (`🤷‍♂️`, `8️⃣`).
  - Overrode `onUpdateSelection()` to prevent ghost composing pinyin when tapping elsewhere or clearing host chat boxes.

---

## 🛠 Build from Source

Requirements: JDK 17 + Android SDK 34 (`compileSdk = 34`, `minSdk = 24`).

```bash
git clone <repo-url>
cd CatIME
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk
# For a signed release APK, configure keystore.properties and run:
# ./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release.apk
```
