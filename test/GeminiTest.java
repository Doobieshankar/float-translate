package app.floattranslate;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class GeminiTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    static JSONObject entry(String message, String to, String copied) {
        return new JSONObject().put("message", message).put("from", "kn").put("to", to).put("copied", copied);
    }

    public static void main(String[] a) {
        check(Gemini.answer("{\"steps\":[{\"type\":\"thought\"},{\"type\":\"model_output\",\"content\":"
                + "[{\"type\":\"text\",\"text\":\"How are \"},{\"type\":\"text\",\"text\":\"you?\"}]}]}").equals("How are you?"), "answer");
        boolean refused = false;
        try { Gemini.answer("{\"steps\":[]}"); } catch (JSONException e) { refused = true; }
        check(refused, "empty answer");
        check(Gemini.refusal("[{\"error\":{\"message\":\"no\"}}]", 403).equals("no (403)"), "error list");
        check(Gemini.refusal("<html>", 502).equals("Error 502"), "unreadable error");

        JSONArray saved = new JSONArray();
        for (int i = 1; i <= 12; i++) saved = History.withNewest(saved, entry("m" + i, "ta", ""));
        check(saved.length() == 10 && saved.getJSONObject(0).getString("message").equals("m12")
                && saved.getJSONObject(9).getString("message").equals("m3"), "keeps the newest 10");
        saved = History.withNewest(saved, entry("m5", "ta", "ok naanu maadtheeni"));
        check(saved.length() == 10 && saved.getJSONObject(0).getString("message").equals("m5"), "same message is not saved twice");
        check(History.find(saved, "m7", "kn", "ta").getString("message").equals("m7"), "find a message");
        check(History.find(saved, "m7", "kn", "en") == null, "other language is translated afresh");
        check(History.find(saved, "ok naanu maadtheeni", "kn", "ta").getString("message").equals("m5"), "my copied reply opens its message");
        check(History.samples(saved, "message", "kn", "m5").length() == 9, "samples leave out the message itself");
        check(History.samples(saved, "copied", "kn", "").length() == 1, "only real replies are samples");
        System.out.println("Gemini and History ok");
    }
}
