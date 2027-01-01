package app.floattranslate;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// Gives common chat words, such as "maadthidini", their proper spelling: ToEnglish needs it to understand them.
// The words and verb endings are in resources/chat, for Kannada and Tamil.
class ChatWords {
    interface Speller {
        String spell(String words) throws Exception;
    }

    private final Map<String, String> words = new HashMap<>(), loose = new HashMap<>(); // loose: double letters typed once
    private final Set<String> listed = new HashSet<>();
    private final List<String[]> phrases = new ArrayList<>();

    static boolean covers(String language) {
        return language.equals("kn") || language.equals("ta");
    }

    ChatWords(String language) throws IOException {
        List<String[]> endings = new ArrayList<>();
        try (BufferedReader in = ToEnglish.lines("/chat/" + language + ".txt")) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] parts = line.split(" ");
                switch (line.charAt(0)) {
                    case '#':
                        break;
                    case '=':
                        phrases.add(line.substring(2).split(" \\| "));
                        break;
                    case '+':
                        endings.add(parts);
                        break;
                    case '*':
                        for (int i = 1; i < parts.length; i++) addVerb(parts[i].split(":"), endings);
                        break;
                    default:
                        int typed = 1;
                        while (parts[typed].charAt(0) > 0x7F) typed++; // a few are two words when spelled properly
                        for (int i = typed; i < parts.length; i++) add(parts[i], line.substring(0, line.indexOf(" " + parts[typed])));
                }
            }
        }
    }

    boolean has(String word) {
        return listed.contains(word.toLowerCase(Locale.ROOT));
    }

    private void addVerb(String[] verb, List<String[]> endings) {
        for (String[] ending : endings) {
            if (!ending[1].equals(verb[0])) continue;
            for (String stem : verb[2].split(",")) {
                for (String typed : ending[3].split(",")) add(stem + typed.replace("-", ""), verb[1] + ending[2].replace("-", "").replace('_', ' '));
            }
        }
    }

    private void add(String typed, String proper) {
        listed.add(typed);
        String key = key(typed);
        words.putIfAbsent(key, proper);
        loose.putIfAbsent(single(key), proper);
    }

    // Words it knows get their proper spelling, English words stay, and the speller does the rest.
    String convert(String text, Set<String> english, Speller speller) throws Exception {
        StringBuilder all = new StringBuilder(), unknown = new StringBuilder();
        for (String word : text.split("(?<=[A-Za-z])(?![A-Za-z])|(?<![A-Za-z])(?=[A-Za-z])")) {
            String proper = word;
            if (word.matches("[A-Za-z]+")) {
                // "saree" is English although it sounds like "sari", OK.
                if (has(word) || !english.contains(word.toLowerCase(Locale.ROOT))) proper = proper(word);
            } else if (word.trim().isEmpty() && unknown.length() > 0) {
                proper = null;
            }
            if (proper == null) {
                unknown.append(word);
            } else {
                all.append(spell(unknown, speller)).append(proper);
            }
        }
        String result = all.append(spell(unknown, speller)).toString();
        for (String[] phrase : phrases) result = result.replace(phrase[0], phrase[1]);
        return result;
    }

    private static String spell(StringBuilder unknown, Speller speller) throws Exception {
        String words = unknown.toString();
        unknown.setLength(0);
        return words.isEmpty() ? "" : speller.spell(words) + (words.endsWith(" ") ? " " : "");
    }

    // Null for a word it does not know.
    private String proper(String typed) {
        String key = key(typed), proper = words.get(key);
        return proper != null ? proper : loose.get(single(key));
    }

    // Spellings that people mix freely become one.
    private static String key(String typed) {
        return typed.toLowerCase(Locale.ROOT).replaceAll("(.)\\1{2,}", "$1$1").replace("zh", "l")
                .replaceAll("([tdbgkp])h", "$1").replace("sh", "s").replace("ch", "c").replace('w', 'v').replace('z', 'j')
                .replace("aa", "a").replace("ee", "i").replace("ii", "i").replace("oo", "u").replace("uu", "u")
                .replaceAll("ay(?![aeiou])", "ai").replaceAll("^ye(?=..)", "e");
    }

    private static String single(String key) {
        return key.replaceAll("(.)\\1", "$1");
    }
}
