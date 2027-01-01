package app.floattranslate;

// Spells Kannada, Tamil, Telugu, Hindi, Marathi, Bengali and Gujarati the way people type them in chats.
class EnglishLetters {
    // Unicode lays these scripts out alike, 128 places apart, so one table serves them all.
    private static final int FIRST = 0x0900, LAST = 0x0CFF;
    private static final String[] VOWELS = {"a", "aa", "i", "ee", "u", "oo", "ru", "l", "e", "e", "e", "ai", "o", "o", "o", "au"}; // from 05
    private static final String[] CONSONANTS = ("k kh g gh n ch ch j jh n t th d dh n th th d dh n n p f b bh m y r r l l l v sh sh s h")
            .split(" "); // from 15
    private static final String[] SIGNS = {"aa", "i", "ee", "u", "oo", "ru", "ru", "e", "e", "e", "ai", "o", "o", "o", "au"}; // from 3E

    static String spell(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < FIRST || c > LAST) {
                if (c != '\u200C' && c != '\u200D') out.append(c); // joiners only shape letters
                continue;
            }
            int place = (c - FIRST) % 0x80;
            if (place >= 0x05 && place <= 0x14) {
                out.append(VOWELS[place - 0x05]);
            } else if (place >= 0x15 && place <= 0x39) {
                int next = placeAt(text, i + 1);
                if (next == 0x3C) next = placeAt(text, i + 2); // a dot that changes the consonant
                String letters = CONSONANTS[place - 0x15];
                // A doubled sound: "gottilla" and "bacche", not "goththilla" and "bachche".
                boolean doubled = next == 0x4D && placeAt(text, i + 2) == place;
                boolean second = i >= 2 && placeAt(text, i - 1) == 0x4D && placeAt(text, i - 2) == place;
                out.append(doubled ? letters.substring(0, 1) : second && letters.equals("th") ? "t" : letters);
                boolean hasSign = next >= 0x3E && next <= 0x4D;
                if (!hasSign && !(next < 0 && dropsLastA(c, text, i))) out.append('a');
            } else if (place >= 0x3E && place <= 0x4C) {
                out.append(SIGNS[place - 0x3E]);
            } else if (place == 0x01 || place == 0x02) {
                out.append(nasal(text, i));
            } else if (place == 0x03) {
                out.append('h');
            } else if (place >= 0x66 && place <= 0x6F) {
                out.append((char) ('0' + place - 0x66));
            } else if (place == 0x64 || place == 0x65) {
                out.append('.');
            }
        }
        return out.toString();
    }

    private static int placeAt(String text, int i) {
        return i < text.length() ? place(text.charAt(i)) : -1;
    }

    private static int place(char c) {
        return c < FIRST || c > LAST ? -1 : (c - FIRST) % 0x80;
    }

    // "m" before a lip sound, "n" elsewhere, as in "sanje". At the end, "kelasam" in the south but "hoon" in the north.
    private static String nasal(String text, int i) {
        int next = placeAt(text, i + 1);
        if (next < 0) return text.charAt(i) < 0x0B00 ? "n" : "m";
        return next >= 0x2A && next <= 0x2E ? "m" : "n";
    }

    // Hindi, Marathi, Bengali and Gujarati do not say the last "a" of a word; the southern languages do.
    private static boolean dropsLastA(char c, String text, int i) {
        boolean oneLetter = i == 0 || place(text.charAt(i - 1)) < 0;
        return c < 0x0B00 && !oneLetter;
    }
}
