package app.floattranslate;

public class TranslateUrlTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        String u = TranslateUrl.build("kn", "ta", "yake & neevu?\n1+1 #ok");
        check(u.endsWith("sl=kn&tl=ta&text=yake%20%26%20neevu%3F%0A1%2B1%20%23ok"), u);
        check(TranslateUrl.build("auto", "kn", "").endsWith("&text="), "empty");
        String emojiAtCut = "x".repeat(TranslateUrl.MAX_CHARS - 1) + "\uD83D\uDE00";
        check(TranslateUrl.cut(emojiAtCut).length() == TranslateUrl.MAX_CHARS - 1, "emoji split in half");
        check(TranslateUrl.withoutEmoji("hegitheera \uD83D\uDE2A").equals("hegitheera"), "emoji");
        // thumbs up + skin tone, woman + joiner + laptop, heart + variation selector, keycap 1
        check(TranslateUrl.withoutEmoji("\uD83D\uDC4D\uD83C\uDFFD\uD83D\uDC69\u200D\uD83D\uDCBB\u2764\uFE0F1\uFE0F\u20E3").equals("1"), "emoji parts");
        check(TranslateUrl.withoutEmoji("\uD83D\uDE2A").isEmpty(), "only emoji");
        String kept = "\u0CB0\u200D\u0CCD\u0CAF \u0BA4\u0BAE\u0BBF\u0BB4\u0BCD ok? :) 2+2 \u20B950";
        check(TranslateUrl.withoutEmoji(kept).equals(kept), "normal text changed");
        check(TranslateUrl.throughEnglish("kn", "ta"), "Kannada to Tamil");
        check(!TranslateUrl.throughEnglish("kn", "en") && !TranslateUrl.throughEnglish("es", "pt"), "direct routes");
        check(TranslateUrl.cut("short").equals("short"), "short text changed");
        System.out.println("TranslateUrl ok");
    }
}
