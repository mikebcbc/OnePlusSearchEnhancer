# OnePlusSwipeConfigure

An LSPosed module to configure the pull-down gesture on the OnePlus stock launcher (OxygenOS 16).

---

## ✨ Features

- **Gesture Redirection**: Redirect the home screen pull-down gesture to the app drawer search or any custom app by package name.
- **Enhanced Search (Credit to original author)**: 
    - Enter to launch the top result.
    - 2-row layout for search results.
    - Fuzzy matching algorithm.
    - Recent apps history row.

---

## 🛠️ Credits & Attribution

The core app-drawer search enhancement logic (fuzzy matching, layout modifications, history tracking) was originally created by **zhangbaoshengrio**. 

Original Repository: [OnePlusSearchEnhancer](https://github.com/zhangbaoshengrio/OnePlusSearchEnhancer)

---

## 📱 Requirements

- **Device**: OnePlus phone running OxygenOS 16
- **Launcher**: System Launcher 16.4.15 (`com.android.launcher`)
- **Environment**: Rooted + LSPosed

---

## 📥 Installation

1. Download and install the APK.
2. Enable **OnePlusSwipeConfigure** in LSPosed Manager.
3. Ensure both `OnePlus System Launcher` and the module itself are selected in the scope.
4. Restart the launcher or reboot.

---

## 🚀 Usage

1. Open the **OnePlusSwipeConfigure** app.
2. Select your preferred redirection target (System Search or Custom App).
3. If using a Custom App, enter the target package name (e.g., `com.google.android.googlequicksearchbox`).
4. Force-stop the launcher to apply changes: `adb shell am force-stop com.android.launcher`.

---

## 🛠️ Build from Source

Requires JDK 17 and Android SDK.

```bash
./gradlew assembleRelease
```

---

## 📜 License

[MIT](LICENSE)

---

**Author**: mikebcbc
