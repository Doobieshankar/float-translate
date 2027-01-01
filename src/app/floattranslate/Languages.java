package app.floattranslate;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.Locale;

class Languages {
    // Those that both NativeScript and ML Kit know, and EnglishLetters can spell.
    static final String[] FRIENDS = {"bn", "gu", "hi", "kn", "mr", "ta", "te"};

    static String name(String code) {
        return Locale.forLanguageTag(code).getDisplayName();
    }

    static String[] byName(String[] codes) {
        String[] sorted = codes.clone();
        Arrays.sort(sorted, (a, b) -> name(a).compareToIgnoreCase(name(b)));
        return sorted;
    }

    static SharedPreferences saved(Context context) {
        return context.getSharedPreferences("languages", Context.MODE_PRIVATE);
    }

    static String from(Context context) {
        return saved(context).getString("from", "kn");
    }

    static String to(Context context) {
        return saved(context).getString("to", "ta");
    }
}
