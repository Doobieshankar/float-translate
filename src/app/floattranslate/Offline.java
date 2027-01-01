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
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import ai.onnxruntime.OrtException;

// Translates on the phone: English letters -> own script (NativeScript) -> English -> your language (Google ML Kit).
// Its methods wait, so call them from a background thread.
class Offline {
    static class NotDownloaded extends IOException {
    }

    private static NativeScript nativeScript;
    private static final Map<String, Translator> translators = new HashMap<>();

    static boolean ready(Context context, String from, String to) throws IOException {
        return Models.ready(context.getFilesDir()) && hasLanguage(from) && hasLanguage(to);
    }

    private static boolean hasLanguage(String code) throws IOException {
        return await(RemoteModelManager.getInstance().isModelDownloaded(new TranslateRemoteModel.Builder(code).build()));
    }

    static void download(Context context, String from, String to, Models.Progress progress) throws IOException {
        Models.download(context.getFilesDir(), progress, Models.ENCODER, Models.DECODER);
        for (String code : new String[] {from, to}) {
            await(RemoteModelManager.getInstance().download(new TranslateRemoteModel.Builder(code).build(),
                    new DownloadConditions.Builder().build()));
        }
    }

    // Opening the model takes a few seconds on a slow phone, so the floating button does it ahead of the first message.
    static synchronized NativeScript nativeScript(Context context) throws IOException {
        if (!Models.ready(context.getFilesDir())) throw new NotDownloaded();
        try {
            if (nativeScript == null) nativeScript = new NativeScript(context.getFilesDir());
            return nativeScript;
        } catch (OrtException e) {
            throw new IOException(e);
        }
    }

    // Returns {translation, english}.
    static JSONObject read(Context context, String from, String to, String message) throws IOException, JSONException {
        if (!ready(context, from, to)) throw new NotDownloaded();
        String text = Text.withoutEmoji(message);
        try {
            text = nativeScript(context).convert(from, text);
        } catch (OrtException e) {
            throw new IOException(e);
        }
        String english = translate(from, "en", text);
        return new JSONObject().put("translation", translate("en", to, english)).put("english", to.equals("en") ? "" : english);
    }

    // Returns {text, meaning}: my words in the friend's language and English letters, and what that says.
    static JSONObject write(Context context, String from, String to, String myWords) throws IOException, JSONException {
        if (!ready(context, from, to)) throw new NotDownloaded();
        String words = Text.withoutEmoji(myWords);
        boolean mine = "Latn".equals(ULocale.addLikelySubtags(new ULocale(to)).getScript()) || Text.hasOtherLetters(words);
        String theirs = translate("en", from, translate(mine ? to : "en", "en", words));
        return new JSONObject().put("text", EnglishLetters.spell(theirs))
                .put("meaning", translate("en", to, translate(from, "en", theirs)));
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
