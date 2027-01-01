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

    // Stands in for Google and Groq. Each step is a status code, or an exception to throw instead of answering.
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
            JSONObject body = new JSONObject(sent.toString());
            models.add(body.getString("model"));
            boolean groq = url.getHost().equals("api.groq.com");
            check(groq == body.has("messages"), "each service gets its own format");
            // getRequestProperty hides Authorization, so this looks for the other service's key only.
            check(groq == (getRequestProperty("x-goog-api-key") == null), "the Gemini key goes only to Google");
            Object step = steps.remove();
            if (step instanceof IOException) throw (IOException) step;
            return status = (Integer) step;
        }

        @Override public InputStream getInputStream() {
            if (url.getHost().equals("api.groq.com")) {
                return new ByteArrayInputStream(("{\"choices\":[{\"message\":{\"content\":"
                        + "\"{\\\"translation\\\":\\\"groq\\\",\\\"replies\\\":[]}\"}}]}").getBytes());
            }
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
        return read("key", "", requests, answers);
    }

    static String read(String geminiKey, String groqKey, int requests, Object... answers) {
        steps.clear();
        models.clear();
        for (Object answer : answers) steps.add(answer);
        String result;
        try {
            result = Gemini.read(geminiKey, groqKey, "Kannada", "Tamil", "hegitheera", new JSONArray(), new JSONArray()).getString("translation");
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
        check(read(4, 503, 429, 404, 200).equals("hi") && models.get(3).equals("gemini-3.5-flash-lite"), "every Gemini model is tried");
        check(read(4, 503, 503, 503, 503).equals("Refused"), "all busy");
        check(read("key", "groq", 4, 429, 429, 429, 200).equals("groq"), "Groq helps out");
        check(read("key", "groq", 2, 400, 200).equals("groq"), "Groq still works when the Gemini key is wrong");
        check(read("key", "groq", 5, 429, 429, 429, 401, 200).equals("hi"), "Gemini still works when the Groq key is wrong");
        check(read("", "groq", 1, 200).equals("groq"), "Groq alone is enough");

        check(Gemini.answer("{\"steps\":[{\"type\":\"thought\"},{\"type\":\"model_output\",\"content\":"
                + "[{\"type\":\"text\",\"text\":\"How are \"},{\"type\":\"text\",\"text\":\"you?\"}]}]}").equals("How are you?"), "answer");
        boolean refused = false;
        try { Gemini.answer("{\"steps\":[]}"); } catch (JSONException e) { refused = true; }
        check(refused, "empty answer");
        check(Gemini.refusal("[{\"error\":{\"message\":\"no\"}}]", 403).equals("no (403)"), "error list");
        check(Gemini.refusal("<html>", 502).equals("Error 502"), "unreadable error");

        System.out.println("Gemini ok");
    }
}
