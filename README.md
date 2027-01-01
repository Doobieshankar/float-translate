# Float Translate

A small Android app that floats a button over your chats. Copy a message, tap the button, and read it in your language.

It was made for friends who type Kannada in English letters ("hegitheera?"), and works with about 100 languages.

## Versions

| Branch | Translates with | Needs |
|---|---|---|
| `main`, `google-translate` | The Google Translate website, in a popup | Internet |
| `gemini` | The Gemini API | Internet and your own free API key |

## Use it

1. Choose the language your friends write in and the language you want.
2. Tap **Start** and allow **Display over other apps**.
3. In any chat, long-press a message and tap **Copy**, then tap the floating button.

Requires Android 8.0 or newer.

## Permissions and privacy

- The app does not use an accessibility service or screen capture, so it cannot read your screen.
- Copied text is sent to Google only when you tap the button or its notification. Text marked as a password is skipped.

## Build

You need a JDK (11 or newer) and the Android SDK with platform 34 and build-tools 34.0.0.

```bash
./build.sh
```

This runs the self-check and creates `float-translate.apk`.

## Known limits

- Translation quality is Google's. Slang and unusual spellings can come out wrong.
- The `google-translate` version depends on the layout of Google's website.
- Up to 1,000 characters are translated at a time.
