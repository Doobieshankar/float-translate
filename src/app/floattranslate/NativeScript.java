package app.floattranslate;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

// Turns chat typed in English letters into the language's own script, with altslate/indic-chat-xlit-small.
class NativeScript {
    private static final int END = 1, FIRST_BYTE = 3; // ByT5: a token is a UTF-8 byte + 3
    private static final int LAYERS = 4, HEADS = 6, HEAD_SIZE = 64;
    private static final int MAX_BYTES = 200; // the model was trained on up to about 380

    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession encoder, decoder;

    NativeScript(File folder) throws OrtException {
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(4);
            options.addConfigEntry("session.disable_prepacking", "1"); // less memory
            options.setMemoryPatternOptimization(false);
            options.setCPUArenaAllocator(false);
            encoder = env.createSession(new File(folder, Models.ENCODER.name).getPath(), options);
            decoder = env.createSession(new File(folder, Models.DECODER.name).getPath(), options);
        }
    }

    String convert(String language, String text) throws OrtException {
        StringBuilder all = new StringBuilder();
        for (String part : parts(text)) {
            if (all.length() > 0) all.append(' ');
            all.append(part.matches("(?s).*[A-Za-z].*") ? convertPart(language, part) : part);
        }
        return all.toString();
    }

    // Sentences, and pieces of a sentence that is too long for the model.
    static List<String> parts(String text) {
        List<String> parts = new ArrayList<>();
        for (String sentence : text.trim().split("(?<=[.?!])\\s+|\\s*\\n\\s*")) {
            StringBuilder part = new StringBuilder();
            for (String word : sentence.split("\\s+")) {
                if (part.length() > 0 && bytes(part + " " + word) > MAX_BYTES) {
                    parts.add(part.toString());
                    part.setLength(0);
                }
                if (part.length() > 0) part.append(' ');
                part.append(word);
            }
            if (part.length() > 0) parts.add(part.toString());
        }
        return parts;
    }

    private static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private String convertPart(String language, String text) throws OrtException {
        byte[] bytes = (language + ": " + text).getBytes(StandardCharsets.UTF_8);
        long[] tokens = new long[bytes.length + 1];
        long[] mask = new long[tokens.length];
        for (int i = 0; i < bytes.length; i++) tokens[i] = (bytes[i] & 0xFF) + FIRST_BYTE;
        tokens[bytes.length] = END;
        Arrays.fill(mask, 1);

        try (OnnxTensor ids = row(tokens); OnnxTensor attention = row(mask);
                OrtSession.Result encoded = encoder.run(both("input_ids", ids, "attention_mask", attention))) {
            return decode(attention, (OnnxTensor) encoded.get(0), 4 * tokens.length + 32);
        }
    }

    private String decode(OnnxTensor attention, OnnxTensor encoded, int limit) throws OrtException {
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        OrtSession.Result first = null, last = null;
        List<OnnxTensor> empty = new ArrayList<>();
        try {
            long token = 0;
            for (int step = 0; step < limit; step++) {
                Map<String, OnnxTensor> in = new HashMap<>(both("encoder_attention_mask", attention, "encoder_hidden_states", encoded));
                for (int layer = 0; layer < LAYERS; layer++) {
                    for (String part : new String[] {"decoder.key", "decoder.value", "encoder.key", "encoder.value"}) {
                        String name = layer + "." + part;
                        OnnxTensor past;
                        if (first == null) {
                            past = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), new long[] {1, HEADS, 0, HEAD_SIZE});
                            empty.add(past);
                        } else {
                            // The message's own part is computed only in the first step; what is said so far grows.
                            past = (OnnxTensor) (part.startsWith("encoder") ? first : last).get("present." + name).get();
                        }
                        in.put("past_key_values." + name, past);
                    }
                }
                OrtSession.Result result;
                try (OnnxTensor ids = row(token); OnnxTensor cached = OnnxTensor.createTensor(env, new boolean[] {first != null})) {
                    in.put("input_ids", ids);
                    in.put("use_cache_branch", cached);
                    result = decoder.run(in);
                }
                if (first == null) first = result;
                else if (last != first) last.close();
                last = result;

                FloatBuffer scores = ((OnnxTensor) result.get("logits").get()).getFloatBuffer();
                token = 0;
                for (int i = 1; i < scores.limit(); i++) if (scores.get(i) > scores.get((int) token)) token = i;
                if (token == END) break;
                if (token >= FIRST_BYTE && token < FIRST_BYTE + 256) written.write((int) token - FIRST_BYTE);
            }
        } finally {
            if (last != null && last != first) last.close();
            if (first != null) first.close();
            for (OnnxTensor tensor : empty) tensor.close();
        }
        return new String(written.toByteArray(), StandardCharsets.UTF_8);
    }

    private OnnxTensor row(long... values) throws OrtException {
        return OnnxTensor.createTensor(env, LongBuffer.wrap(values), new long[] {1, values.length});
    }

    static Map<String, OnnxTensor> both(String name1, OnnxTensor value1, String name2, OnnxTensor value2) {
        Map<String, OnnxTensor> map = new HashMap<>();
        map.put(name1, value1);
        map.put(name2, value2);
        return Collections.unmodifiableMap(map);
    }
}
