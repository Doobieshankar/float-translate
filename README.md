# Float Translate Offline

A small Android app that floats a button over your chats. Copy a message typed in English letters, such as "oota aaytha?", tap the button, and read it in your language. After one download it works without internet.

Your friends can write in Bengali, Gujarati, Hindi, Kannada, Marathi, Tamil or Telugu. You can read in about 60 languages.

Other versions of this app are on the other branches: `main` uses the Google Translate website, and `gemini` uses the Gemini API. They are more accurate but need internet.

## How it works

1. [altslate/indic-chat-xlit-small](https://huggingface.co/altslate/indic-chat-xlit-small) (Apache-2.0) turns English letters into the language's own script, with ONNX Runtime.
2. [Google ML Kit](https://developers.google.com/ml-kit/language/translation) translates that into English, and then into your language.
3. Your own replies go the other way, and a few spelling rules write them in English letters.

## Use it

1. Choose the languages and tap **Download**. It fetches about 370 MB, once, and needs Wi-Fi or a large data plan.
2. Tap **Start** and allow **Display over other apps**.
3. In any chat, long-press a message and tap **Copy**, then tap the floating button.
4. Tap a quick reply to copy it, or write your own in English or your language.
5. The clock icon shows every message, 10 per page.

Requires Android 8.0 or newer and about 1 GB of free storage.

## Permissions and privacy

- The app does not use an accessibility service or screen capture, so it cannot read your screen.
- Messages are translated and saved on the phone only. Uninstalling the app deletes them.
- Google ML Kit sends Google [technical data about the app and phone](https://developers.google.com/ml-kit/android-data-disclosure), not your text.

## Build

You need a JDK (17 or newer) and the Android SDK with platform 34.

```bash
./gradlew assembleRelease
```

The app is then in `build/outputs/apk/release/`.

To run the checks, get `onnxruntime-1.32.0.jar` from Maven Central, then:

```bash
javac -cp onnxruntime-1.32.0.jar -d build/test src/app/floattranslate/{NativeScript,Models,EnglishLetters,Text}.java test/OfflineTest.java
java -cp build/test:onnxruntime-1.32.0.jar app.floattranslate.OfflineTest
python3 test/history_test.py
```

`OfflineTest` also checks the model when you pass its folder. On an Intel laptop, convert both model files with `test/unsigned_weights.py` first.

## Known limits

- Slang, unusual spellings and English words inside a message can come out wrong. The English text under each translation helps you notice.
- There are no reply ideas written for each message: that needs a larger model than most phones can run.
