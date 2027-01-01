package app.floattranslate;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

// Translates Indian languages to English with AI4Bharat's IndicTrans2 (200M).
class ToEnglish {
    private static final int END = 2, UNKNOWN = 3; // END also starts a translation
    private static final int LAYERS = 18, LONGEST = 128;
    private static final String SPACE = "\u2581";
    private static final String[] PAST = {"decoder.key", "decoder.value", "encoder.key", "encoder.value"};

    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession encoder, firstWord, nextWord;
    private final Map<String, int[]> source = new HashMap<>(); // piece -> {token, order of joining}
    private final List<String> english = new ArrayList<>();
    final Set<String> englishWords = new HashSet<>();

    ToEnglish(File folder) throws OrtException, IOException {
        try (BufferedReader in = lines("/indictrans2/source.txt")) {
            for (String line; (line = in.readLine()) != null; ) {
                int tab = line.lastIndexOf('\t');
                source.put(line.substring(0, tab), new int[] {source.size(), Integer.parseInt(line.substring(tab + 1))});
            }
        }
        try (BufferedReader in = lines("/indictrans2/english.txt")) {
            for (String line; (line = in.readLine()) != null; ) {
                english.add(line);
                if (line.matches(SPACE + "[a-z]{2,}")) englishWords.add(line.substring(1));
            }
        }
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions();
                OrtSession.SessionOptions once = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(4);
            encoder = env.createSession(new File(folder, Models.READER.name).getPath(), options);
            nextWord = env.createSession(new File(folder, Models.WRITER.name).getPath(), options);
            once.setIntraOpNumThreads(4);
            once.addConfigEntry("session.disable_prepacking", "1"); // it runs once a message: save memory, not time
            firstWord = env.createSession(new File(folder, Models.STARTER.name).getPath(), once);
        }
    }

    static BufferedReader lines(String name) {
        return new BufferedReader(new InputStreamReader(
                ToEnglish.class.getResourceAsStream(name), StandardCharsets.UTF_8));
    }

    String translate(String language, String text) throws OrtException {
        StringBuilder all = new StringBuilder();
        for (String part : NativeScript.parts(text)) {
            if (all.length() > 0) all.append(' ');
            all.append(translatePart(tokens(language, part)));
        }
        return all.toString();
    }

    // Whether at least this share of the words is English and not a chat word (chat may be null).
    boolean isEnglish(String text, double share, ChatWords chat) {
        int all = 0, known = 0;
        for (String word : text.toLowerCase(Locale.ROOT).split("[^a-z'’]+")) {
            if (word.isEmpty()) continue;
            all++;
            if (chat != null && chat.has(word)) continue;
            if (word.equals("i") || word.matches(".*['’].*") || englishWords.contains(word)) known++;
        }
        return all > 0 && known >= all * share && !Text.hasOtherLetters(text);
    }

    long[] tokens(String language, String text) {
        List<Long> tokens = new ArrayList<>();
        tokens.add((long) source.get(tag(language))[0]);
        tokens.add((long) source.get("eng_Latn")[0]);
        String ready = likeHindi(Normalizer.normalize(text, Normalizer.Form.NFKC)).replaceAll("([^\\p{L}\\p{M}\\p{N}\\s])", " $1 ").trim();
        for (String word : ready.split("\\s+")) addWord(SPACE + word, tokens);
        tokens.add((long) END);
        return tokens.stream().mapToLong(token -> token).toArray();
    }

    private static String tag(String language) {
        switch (language) {
            case "bn": return "ben_Beng";
            case "gu": return "guj_Gujr";
            case "hi": return "hin_Deva";
            case "mr": return "mar_Deva";
            case "ta": return "tam_Taml";
            case "te": return "tel_Telu";
            default: return "kan_Knda";
        }
    }

    // The model reads every Indian script as Hindi's; Unicode gives the same letter the same place in each.
    private static String likeHindi(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c == 0x200C || c == 0x200D) continue;
            out.append(c >= 0x0980 && c < 0x0D80 && c != 0x0964 ? (char) (0x0900 + c % 0x80) : c);
        }
        return out.toString();
    }

    // Joins letters into the largest known pieces, in the order the model learned them.
    private void addWord(String word, List<Long> tokens) {
        List<String> pieces = new ArrayList<>();
        word.codePoints().forEach(c -> pieces.add(new String(Character.toChars(c))));
        while (true) {
            int best = -1, order = Integer.MAX_VALUE;
            for (int i = 0; i + 1 < pieces.size(); i++) {
                int[] joined = source.get(pieces.get(i) + pieces.get(i + 1));
                if (joined != null && joined[1] >= 0 && joined[1] < order) {
                    best = i;
                    order = joined[1];
                }
            }
            if (best < 0) break;
            pieces.set(best, pieces.get(best) + pieces.remove(best + 1));
        }
        for (String piece : pieces) {
            int[] known = source.get(piece);
            tokens.add(known == null ? (long) UNKNOWN : known[0]);
        }
    }

    private String translatePart(long[] tokens) throws OrtException {
        long[] mask = new long[tokens.length];
        Arrays.fill(mask, 1);
        Map<String, OnnxTensor> in = new HashMap<>();
        StringBuilder text = new StringBuilder();
        OrtSession.Result last = null;
        try (OnnxTensor ids = row(tokens); OnnxTensor attention = row(mask);
                OrtSession.Result encoded = encoder.run(NativeScript.both("input_ids", ids, "attention_mask", attention))) {
            long token = END;
            for (int step = 0; step < LONGEST; step++) {
                in.clear();
                in.put("encoder_attention_mask", attention);
                if (last == null) in.put("encoder_hidden_states", (OnnxTensor) encoded.get(0));
                else for (int i = 0; i < LAYERS * 4; i++) in.put("past_key_values." + i / 4 + "." + PAST[i % 4], (OnnxTensor) last.get(i + 1));
                OrtSession.Result result;
                try (OnnxTensor previous = row(token)) {
                    in.put("input_ids", previous);
                    result = (last == null ? firstWord : nextWord).run(in);
                }
                if (last != null) last.close();
                last = result;
                FloatBuffer scores = ((OnnxTensor) result.get(0)).getFloatBuffer();
                token = 0;
                for (int i = 1; i < scores.limit(); i++) if (scores.get(i) > scores.get((int) token)) token = i;
                if (token == END) break;
                if (token > UNKNOWN) text.append(english.get((int) token));
            }
        } finally {
            if (last != null) last.close();
        }
        return text.toString().replace(SPACE, " ").replaceAll(" +([.,?!;:)%])", "$1").replaceAll(" ?(['’]) ?", "$1").trim();
    }

    private OnnxTensor row(long... values) throws OrtException {
        return OnnxTensor.createTensor(env, LongBuffer.wrap(values), new long[] {1, values.length});
    }
}
