# ✈️ NotiFly

**NotiFly** — an Android messenger with voice and video messages, calls, reminders, and a flexible theme system.

## Features

- 💬 **Direct chats** — text, photos, video, voice messages
- 📞 **Calls** — audio and video, incoming calls with notifications and a ring screen
- 🎙 **Voice notes** — record and playback of compressed audio
- ⏰ **Reminders** — personal time-based notifications
- 👥 **Contacts** — added manually by email address (the "New chat" button); the contact list is empty by default and is tied to your account
- 🤖 **AI assistant** — powered by the OpenAI API (the key is set separately and is not stored in the repository)
- 🎨 **Themes** — 5 color themes (blue, green, orange, purple, red) + dark mode; selectable in "Settings"
- 🌐 **Languages** — interface languages: Russian, English, German, Armenian; selectable in "Settings"
- 🔔 **Push notifications** — Firebase Cloud Messaging

## Technologies

| Component | Usage |
|---|---|
| Language | Java |
| Platform | Android (minSdk 26, targetSdk 34) |
| Backend | Firebase: Authentication, Firestore, Storage, FCM |
| UI | Material Components, RecyclerView, View Binding |
| Build | Gradle (Kotlin DSL) |

## Structure

```
app/src/main/java/com/example/notifly/
├── UsersActivity.java      — contact list, chat creation by email
├── ChatActivity.java       — message and media exchange
├── CallActivity.java       — audio/video calls
├── IncomingCallActivity.java — incoming call screen
├── SettingsActivity.java   — theme and language selection
├── ThemeManager.java       — theme management
├── LocaleManager.java      — interface language management
└── ...
```

## Build

1. Clone the repository and open the project in Android Studio.
2. Create a `local.properties` file next to `settings.gradle.kts`:

   ```properties
   sdk.dir=C:\\Path\\to\\Android\\Sdk
   OPENAI_API_KEY=sk-...   # OpenAI key (optional; AI features are disabled without it)
   ```

3. Release signing is configured via `keystore.properties` and `app/notifly-release.jks`
   (passwords are stored in `keystore.properties`).
4. Build:

   ```bash
   ./gradlew assembleRelease
   ```

## Prebuilt APK

The latest signed build is in the repository: [`app/release/app-release.apk`](app/release/app-release.apk).

> ⚠️ If an old APK is installed on your device, remove it before installing the new one — the signing certificate has changed.

## Project Author

**Project creator — [Jan](https://github.com/jan1003)** — idea, design, development, and project maintenance.

**Built with AI:** the **Qwen 4** model (AI assistant) also took part in development —
help with code, refactoring, and bug fixes.

---

© 2026 NotiFly. All rights reserved.