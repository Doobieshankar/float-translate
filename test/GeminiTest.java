package app.floattranslate;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.net.UnknownHostException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

public class GeminiTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    static JSONObject entry(String message, String to, String copied) {
        return new JSONObject().put("message", message).put("from", "kn").put("to", to).put("copied", copied);
    }

    // Stands in for Google. Each step is a status code, or an exception to throw instead of answering.
    static final ArrayDeque<Object> steps = new ArrayDeque<>();
    static final List<String> models = new ArrayList<>();

    static class FakeGoogle extends HttpURLConnection {
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        int status;

        FakeGoogle(URL url) { super(url); }

        @Override public OutputStream getOutputStream() { return sent; }

        @Override public int getResponseCode() throws IOException {
            if (status != 0) return status;
            check("close".equals(getRequestProperty("Connection")), "connection must not be reused");
            models.add(new JSONObject(sent.toString()).getString("model"));
            Object step = steps.remove();
            if (step instanceof IOException) throw (IOException) step;
            return status = (Integer) step;
        }

        @Override public InputStream getInputStream() {
            JSONObject text = new JSONObject().put("type", "text").put("text", "{\"translation\":\"hi\",\"replies\":[]}");
            JSONObject output = new JSONObject().put("type", "model_output").put("content", new JSONArray().put(text));
            return new ByteArrayInputStream(new JSONObject().put("steps", new JSONArray().put(output)).toString().getBytes());
        }

        @Override public InputStream getErrorStream() {
            return new ByteArrayInputStream("{\"error\":{\"message\":\"no\"}}".getBytes());
        }

        @Override public void disconnect() { }
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() { }
    }

    // Returns the translation, or the exception's name; expects this many requests.
    static String read(int requests, Object... answers) {
        steps.clear();
        models.clear();
        for (Object answer : answers) steps.add(answer);
        String result;
        try {
            result = Gemini.read("key", "Kannada", "Tamil", "hegitheera", new JSONArray(), new JSONArray()).getString("translation");
        } catch (IOException e) {
            result = e.getClass().getSimpleName();
        }
        check(models.size() == requests, "requests: " + models);
        return result;
    }

    public static void main(String[] a) {
        URL.setURLStreamHandlerFactory(protocol -> !protocol.equals("https") ? null : new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL url) { return new FakeGoogle(url); }
        });
        check(read(1, 200).equals("hi"), "first try");
        check(read(2, new SocketTimeoutException(), 200).equals("hi") && !models.get(0).equals(models.get(1)), "timeout, then backup");
        check(read(2, 429, 200).equals("hi"), "over the limit, then backup");
        check(read(2, 503, 200).equals("hi"), "busy, then backup");
        check(read(1, 400).equals("Refused"), "a wrong key is not retried");
        check(read(1, new UnknownHostException()).equals("UnknownHostException"), "offline is not retried");
        check(read(2, new SocketTimeoutException(), new SocketTimeoutException()).equals("SocketTimeoutException"), "gives up after two");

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
