package app.floattranslate;

class Text {
    // Translators spell words out or repeat themselves around emoji. Cn covers emoji newer than the phone;
    // the joiner goes only after an emoji, because Kannada script uses it too.
    static String withoutEmoji(String text) {
        return text.replaceAll(
                "[\\p{So}\\p{Cn}\\x{1F3FB}-\\x{1F3FF}\\x{FE0F}\\x{20E3}\\x{E0020}-\\x{E007F}]+\\x{200D}?", " ").trim();
    }

    static boolean hasOtherLetters(String text) {
        return text.codePoints().anyMatch(c -> Character.isLetter(c)
                && Character.UnicodeScript.of(c) != Character.UnicodeScript.LATIN);
    }
}
