# Float Translate

A small Android app that floats a button over your chats. Copy a message, tap the button, and read it in your language.

It was made for friends who type Kannada in English letters ("hegitheera?"), and works with about 100 languages.

## Versions

| Branch | Translates with | Needs |
|---|---|---|
| `main`, `google-translate` | The Google Translate website, in a popup | Internet |
| `gemini` | The Gemini API, with NVIDIA as an optional backup | Internet and your own free API key |

## Gemini key

Create a free key at https://aistudio.google.com/apikey and paste it into the app. It is saved only on your phone, so never commit one to this repository.

On the free tier, Google may use the text you translate to improve its products. See the [Gemini API pricing page](https://ai.google.dev/gemini-api/docs/pricing).

## More free messages

The app tries several models and moves to the next when one is busy or used up. Each has its own daily limit. On the free tiers in January 2027 these were about 20 messages each for Gemini Helium, 3.8 Flash and 3.6 Flash, and 500 each for Gemini 3.5 and 3.1 Flash-Lite. [See your own limits](https://aistudio.google.com/rate-limit).

For a backup when all of them are busy or used up, create a free key at https://build.nvidia.com and paste it into the second key field. It also works without a Gemini key. It uses Inkling 2 Small, which is slower and less accurate. NVIDIA's free access is meant for trying things out, reportedly with 40 requests a minute and 10,000 a day.

## Use it

1. Choose the language your friends write in and the language you want.
2. Tap **Start** and allow **Display over other apps**.
3. In any chat, long-press a message and tap **Copy**, then tap the floating button.
4. Read the translation and tap one of the three reply ideas to copy it, or write your own. Replies follow your friend's way of typing.
5. The clock icon shows every message with its reply ideas, 10 per page.

Requires Android 8.0 or newer.

## Permissions and privacy

- The app does not use an accessibility service or screen capture, so it cannot read your screen.
- Text is sent to Google, and to NVIDIA if you added its key and Gemini cannot answer or has no key, only when you tap the button, its notification, or ask for a translation. Text marked as a password is skipped.
- All messages are saved on the phone until you delete them with the bin icon or uninstall the app. Up to 10 earlier messages and 10 of your replies are sent along with each request so that replies match your style. NVIDIA gets only the message you translate or answer, and your own words; it [records them and may use them to improve its products](https://build.nvidia.com/nvidia/nemotron-3.5-decision-8b).

## Build

You need a JDK (11 or newer) and the Android SDK with platform 34 and build-tools 34.0.0.

```bash
./build.sh
```

To run the self-check as well, you also need Python 3 and an `org.json` jar: `JSON_JAR=/path/to/json.jar ./build.sh`

This creates `float-translate-gemini.apk`. It installs next to the Google Translate version.

## Known limits

- Slang and unusual spellings can come out wrong.
- All chats share one history, so reply styles mix if you use it with several friends.
- The free tier limits how many messages you can translate.
