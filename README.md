# Float Translate

A small Android app that floats a button over your chats. Copy a message, tap the button, and read it in your language.

It was made for friends who type Kannada in English letters ("hegitheera?"), and works with about 100 languages.

## Versions

| Branch | Translates with | Needs |
|---|---|---|
| `main`, `google-translate` | The Google Translate website, in a popup | Internet |
| `gemini` | The Gemini API | Internet and your own free API key |

## Gemini key

Create a free key at https://aistudio.google.com/apikey and paste it into the app. It is saved only on your phone, so never commit one to this repository.

On the free tier, Google may use the text you translate to improve its products. See the [Gemini API pricing page](https://ai.google.dev/gemini-api/docs/pricing).

## Use it

1. Choose the language your friends write in and the language you want.
2. Tap **Start** and allow **Display over other apps**.
3. In any chat, long-press a message and tap **Copy**, then tap the floating button.
4. Read the translation and tap one of the three reply ideas to copy it, or write your own. Replies follow your friend's way of typing.
5. The clock icon shows your last 10 messages.

Requires Android 8.0 or newer.

## Permissions and privacy

- The app does not use an accessibility service or screen capture, so it cannot read your screen.
- Text is sent to Google only when you tap the button, its notification, or ask for a translation. Text marked as a password is skipped.
- The last 10 messages are saved on the phone. They are sent along with each request so that replies match your style. The bin icon deletes them.

## Build

You need a JDK (11 or newer) and the Android SDK with platform 34 and build-tools 34.0.0.

```bash
./build.sh
```

To run the self-check as well, point it to an `org.json` jar: `JSON_JAR=/path/to/json.jar ./build.sh`

This creates `float-translate-gemini.apk`. It installs next to the Google Translate version.

## Known limits

- Slang and unusual spellings can come out wrong.
- All chats share one list of 10 messages, so reply styles mix if you use it with several friends.
- The free tier limits how many messages you can translate.
