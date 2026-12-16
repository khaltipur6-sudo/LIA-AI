# LIA AI – Your Personal Female AI Assistant

Kotlin + Jetpack Compose (Material 3) Android app. Gemini is the AI brain. Version 1.0.0.

> **Honest status:** all the source code is written, but it has **not been compiled yet** (the environment it was written in has no Android SDK). Expect to fix a small compile error or two on the first build. If one appears, copy the red error lines and send them to me — I'll fix them.

---

## 1. Project architecture

```
UI (Jetpack Compose)  ──►  LiaViewModel  ──►  CommandRouter ──► AppController / Calculator / LocalStore (offline, instant)
 Voice · Chat · Settings        │                  │
 Memory · Permissions           │                  └─► (no local match) GeminiClient  (HTTPS + SSE streaming)
                                ├─► VoiceManager (SpeechRecognizer + TextToSpeech)
                                ├─► LiaAccessibilityService (tap / swipe / scroll / read screen)
                                └─► ScreenCapture (MediaProjection, one screenshot per consent)
```

Every spoken/typed message first goes to **CommandRouter**. Known commands (open apps, YouTube search, alarms, notes, calculator, time/date…) run locally, even offline. Everything else goes to Gemini with the last 20 turns of context.

## 2. Folder structure

```
LiaAI/
├── settings.gradle.kts, build.gradle.kts, gradle.properties
├── gradlew, gradlew.bat, gradle/wrapper/…
├── .github/workflows/build-apk.yml        ← builds the APK on GitHub for free
└── app/
    ├── build.gradle.kts, proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/ (values, xml/accessibility_service_config.xml, drawable, mipmap-anydpi-v26)
        └── java/com/lia/ai/
            ├── MainActivity.kt
            ├── data/     Models, SecureStore (encrypted API key), GeminiClient, LocalStore
            ├── voice/    VoiceManager
            ├── control/  CommandRouter, AppController, Calculator, LiaAccessibilityService,
            │             ScreenCapture, ReminderReceiver
            └── ui/       LiaViewModel, LiaApp, Theme, AiCore, Avatar, VoiceScreen,
                          ChatScreen, CodeView, SettingsScreens
```

## 3. Dependencies (app/build.gradle.kts)

Compose BOM 2024.06.00 (ui, material3, material-icons-extended), activity-compose 1.9.0, lifecycle 2.8.3, navigation-compose, androidx.security:security-crypto 1.1.0-alpha06 (encrypted key storage), kotlinx-coroutines-android 1.8.1. Android Gradle Plugin 8.5.2, Kotlin 1.9.24, Gradle 8.7, JDK 17, compileSdk/targetSdk 34, minSdk 26 (Android 8.0+).
Gemini is called with plain `HttpURLConnection`, so there is no extra SDK.

## 4. Permissions

| Permission | Why | How it's granted |
|---|---|---|
| INTERNET, ACCESS_NETWORK_STATE | Gemini, online/offline status | automatic |
| RECORD_AUDIO | voice commands | pop-up when you first tap the mic |
| POST_NOTIFICATIONS (Android 13+) | reminders | Settings → Permissions → Allow |
| SET_ALARM | alarm / timer | automatic |
| FOREGROUND_SERVICE(_MEDIA_PROJECTION) | screenshots | automatic; Android shows its own consent dialog every time |
| Accessibility service | tap / swipe / scroll / read screen | **you enable it manually** (see below) |

Saving code files uses Android's file picker, so no storage permission is needed.

### Enabling screen control (accessibility)
Settings → Accessibility → Installed apps → **LIA AI Screen Control** → turn on.
If Android greys it out: Settings → Apps → LIA AI → ⋮ (top right) → **Allow restricted settings**, then try again.
LIA never performs a screen action until you tap **Approve** on the card in the chat.

---

## 5. Getting an APK

### Option A — GitHub Actions (recommended, works entirely from your phone)
The official Android build tools only run on x86 Linux/Windows/Mac, which is why building directly on an ARM phone is unreliable. GitHub builds it for you for free:

1. Create a free account at github.com and a **new private repository**.
2. Upload the whole `LiaAI` folder contents (keep the folder structure, including `.github/workflows`).
   From Termux:
   ```bash
   pkg update && pkg install git -y
   cd ~/LiaAI
   git init && git add . && git commit -m "LIA AI"
   git branch -M main
   git remote add origin https://github.com/YOUR_NAME/lia-ai.git
   git push -u origin main        # use a Personal Access Token as the password
   ```
3. On GitHub open the **Actions** tab → *Build LIA AI debug APK* → **Run workflow**.
4. After ~5–8 minutes open the finished run → **Artifacts → LiaAI-debug-apk**, download the zip, extract `app-debug.apk`.

### Option B — Build directly in Termux (experimental, not tested)
This needs an ARM-compatible `aapt2`. Some phones manage it, many don't.

```bash
pkg update -y && pkg upgrade -y
pkg install -y openjdk-17 wget unzip git aapt2

# Android command-line tools
mkdir -p ~/android-sdk/cmdline-tools && cd ~/android-sdk/cmdline-tools
wget https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip commandlinetools-linux-*.zip && mv cmdline-tools latest

export ANDROID_HOME=$HOME/android-sdk
export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin
yes | sdkmanager --licenses
sdkmanager "platforms;android-34" "build-tools;34.0.0"
```
`sdkmanager`'s `build-tools` contain x86 binaries, so point Gradle at Termux's own aapt2:

```bash
cd ~/LiaAI
echo "sdk.dir=$HOME/android-sdk" > local.properties
echo "android.aapt2FromMavenOverride=$PREFIX/bin/aapt2" >> gradle.properties
chmod +x gradlew
./gradlew assembleDebug
```
APK path: `app/build/outputs/apk/debug/app-debug.apk`. If it fails with aapt2 / "Exec format error" / out-of-memory, use Option A, or build on any PC (`./gradlew assembleDebug`, with Android Studio or the SDK installed).

## 6. Installing the APK
1. Open `app-debug.apk` from your file manager / Downloads.
2. Android asks to allow "Install unknown apps" for that app — allow it.
3. Tap **Install**, then open **LIA AI**.

## 7. First run
1. Get a free key at **aistudio.google.com/apikey**.
2. LIA opens the API screen on first launch → paste the key → **Save key**. (Settings → Gemini → API key to change/remove it later.)
3. Settings → **Refresh model list**, pick a model (default `gemini-2.5-flash`; the free tier has quotas Google can change).
4. Tap the mic (allow microphone) and talk, or use the Chat tab.

## 8. What to say (examples)
- "Open WhatsApp / Chrome / Camera / Gallery / Settings / YouTube" or any installed app name
- "Play romantic songs on YouTube", "Play Hindi songs", "Search Arijit Singh on YouTube" → opens YouTube results; you tap the video (YouTube doesn't allow apps to auto-play). "Pause the music" sends the standard media-pause key to whichever app is playing.
- "Set alarm for 7 am", "Set timer 10 minutes", "Remind me to call mom in 30 minutes", "Take a note: buy milk", "Show my notes"
- "Remember that I like jazz" (memory is saved only when you ask; manage it in the Memory tab)
- "What time is it", "What's the date", "Am I online", "Calculate 25% of 480"
- "Summarize my clipboard", "Translate my clipboard to Bengali", "Search latest cricket score" (Gemini + Google Search grounding)
- "What's on my screen" (needs the accessibility service; otherwise it asks for screenshot consent), "Look at my screen"
- "Scroll down", "Swipe left", "Tap 540 1200", "Tap the Send button", "Go back", "Go home" → each asks for your approval first
- Code: "Write a Python script that…", then **Copy** or **Save** on the code block.

## 9. Known limits
- Speech recognition uses your phone's recognizer; Google's often needs internet. Bengali/Hindi voices must be installed in Android's Text-to-speech settings.
- Android doesn't expose voice gender, so "female" voices are guessed from voice names.
- LIA can't listen for a hands-free wake word ("Hey LIA") while the app is closed; you start voice with the mic button.
- Gestures/screenshots work on other apps because LIA minimises itself first; Android may stop LIA from re-opening itself afterwards on some phones — the answer is still saved in the chat.
- Banking and some secure apps block screenshots and accessibility reading; that's an Android protection.
