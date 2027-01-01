package app.floattranslate;

import android.content.Context;
import android.icu.util.ULocale;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import ai.onnxruntime.OrtException;

// Translates on the phone. Reading: English letters -> own script (ChatWords, NativeScript) -> English (ToEnglish)
// -> your language (Google ML Kit). Writing: English -> the friend's language (ML Kit) -> English letters.
// Its methods wait, so call them from a background thread.
class Offline {
    static class NotDownloaded extends IOException {
    }

    private static NativeScript nativeScript;
    private static ToEnglish toEnglish;
    private static final Map<String, ChatWords> chatWords = new HashMap<>();
    private static final Map<String, Translator> translators = new HashMap<>();

    static boolean ready(Context context, String from, String to) throws IOException {
        return Models.ready(context.getFilesDir()) && hasLanguage(from) && hasLanguage(to);
    }

    private static boolean hasLanguage(String code) throws IOException {
        return await(RemoteModelManager.getInstance().isModelDownloaded(new TranslateRemoteModel.Builder(code).build()));
    }

    static void download(Context context, String from, String to, Models.Progress progress) throws IOException {
        Models.download(context.getFilesDir(), progress, Models.ALL);
        for (String code : new String[] {from, to}) {
            await(RemoteModelManager.getInstance().download(new TranslateRemoteModel.Builder(code).build(),
                    new DownloadConditions.Builder().build()));
        }
    }

    // Opening the model takes a few seconds on a slow phone, so the floating button does it ahead of the first message.
    static synchronized ToEnglish toEnglish(Context context) throws IOException {
        if (!Models.ready(context.getFilesDir())) throw new NotDownloaded();
        try {
            if (toEnglish == null) toEnglish = new ToEnglish(context.getFilesDir());
            return toEnglish;
        } catch (OrtException e) {
            throw new IOException(e);
        }
    }

    // Opened only for a word that ChatWords does not know: it takes about 300 MB of memory.
    private static synchronized String spell(Context context, String language, String words) throws OrtException {
        if (nativeScript == null) nativeScript = new NativeScript(context.getFilesDir());
        return nativeScript.convert(language, words);
    }

    private static ChatWords chatWords(String language) throws IOException {
        if (!ChatWords.covers(language)) return null;
        synchronized (chatWords) {
            if (!chatWords.containsKey(language)) chatWords.put(language, new ChatWords(language));
            return chatWords.get(language);
        }
    }

    private static String english(Context context, String language, String text) throws IOException {
        ToEnglish model = toEnglish(context);
        ChatWords chat = chatWords(language);
        if (model.isEnglish(text, 1, chat)) return text;
        try {
            return model.translate(language, chat == null ? spell(context, language, text)
                    : chat.convert(text, model.englishWords, unknown -> spell(context, language, unknown)));
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    // Returns {translation, english}.
    static JSONObject read(Context context, String from, String to, String message) throws IOException, JSONException {
        if (!ready(context, from, to)) throw new NotDownloaded();
        String text = Text.withoutEmoji(message);
        String english = english(context, from, text);
        return new JSONObject().put("translation", translate("en", to, english)).put("english", to.equals("en") ? "" : english);
    }

    // Returns {text, meaning}: my words in the friend's language and English letters, and what that says.
    static JSONObject write(Context context, String from, String to, String myWords) throws IOException, JSONException {
        if (!ready(context, from, to)) throw new NotDownloaded();
        String words = Text.withoutEmoji(myWords), english;
        // A name or two does not make it my language in English letters, such as Tanglish.
        if (toEnglish(context).isEnglish(words, 0.75, chatWords(to))) {
            english = words;
        } else if (Arrays.asList(Languages.FRIENDS).contains(to)) {
            english = english(context, to, words);
        } else if (Text.hasOtherLetters(words) || "Latn".equals(ULocale.addLikelySubtags(new ULocale(to)).getScript())) {
            english = translate(to, "en", words);
        } else {
            english = words;
        }
        String theirs = translate("en", from, english);
        return new JSONObject().put("text", EnglishLetters.spell(theirs))
                .put("meaning", translate("en", to, english(context, from, theirs)));
    }

    private static String translate(String from, String to, String text) throws IOException {
        if (from.equals(to) || text.isEmpty()) return text;
        Translator translator;
        synchronized (translators) {
            translator = translators.computeIfAbsent(from + to, pair -> Translation.getClient(
                    new TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build()));
        }
        return await(translator.translate(text));
    }

    private static <T> T await(Task<T> task) throws IOException {
        try {
            return Tasks.await(task, 10, TimeUnit.MINUTES); // a language file waits for internet without an end
        } catch (TimeoutException e) {
            throw new IOException("It took too long", e);
        } catch (ExecutionException e) {
            throw new IOException(e.getCause() == null ? e.getMessage() : e.getCause().getMessage(), e);
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }
}
