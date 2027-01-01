package app.floattranslate;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

class TranslateUrl {
    // shortcut: text travels in the page address, which has a length limit; use the paid Cloud API for longer text
    static final int MAX_CHARS = 1000;

    // One emoji makes Google spell Kanglish out instead of translating it. Cn covers emoji newer than the phone;
    // the joiner goes only after an emoji, because Kannada script uses it too.
    static String withoutEmoji(String text) {
        return text.replaceAll(
                "[\\p{So}\\p{Cn}\\x{1F3FB}-\\x{1F3FF}\\x{FE0F}\\x{20E3}\\x{E0020}-\\x{E007F}]+\\x{200D}?", " ").trim();
    }

    // Measured for Kannada only: its direct route loses questions and phrases that the route through English keeps.
    static boolean throughEnglish(String from, String to) {
        return from.equals("kn") && !to.equals("en");
    }

    static String cut(String text) {
        if (text.length() <= MAX_CHARS) return text;
        return text.substring(0, Character.isHighSurrogate(text.charAt(MAX_CHARS - 1)) ? MAX_CHARS - 1 : MAX_CHARS);
    }

    static String build(String from, String to, String text) {
        try {
            return "https://translate.google.com/?op=translate&sl=" + from + "&tl=" + to + "&text="
                    + URLEncoder.encode(text, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        }
    }
}
