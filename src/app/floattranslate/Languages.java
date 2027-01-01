package app.floattranslate;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.Locale;

class Languages {
    static final String DETECT = "auto";

    // Google Translate's codes; "iw" is its code for Hebrew.
    private static final String[] CODES = ("af sq am ar hy as az eu be bn bs bg ca ceb zh-CN zh-TW hr cs da nl en eo et fi fr gl"
            + " ka de el gu ht ha iw hi hu is ig id ga it ja kn kk km rw ko ku ky lo lv lt lb mk mg ms ml mt mi mr mn my ne"
            + " no or ps fa pl pt pa ro ru gd sr sn sd si sk sl so es su sw sv tg ta tt te th tr tk uk ur ug uz vi cy xh yi"
            + " yo zu").split(" ");

    static String name(String code) {
        return Locale.forLanguageTag(code).getDisplayName();
    }

    // For the prompt: the phone's own language may not be English.
    static String englishName(String code) {
        return code.equals(DETECT) ? "a language you should detect" : Locale.forLanguageTag(code).getDisplayName(Locale.ENGLISH);
    }

    static String[] codesByName() {
        String[] sorted = CODES.clone();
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
