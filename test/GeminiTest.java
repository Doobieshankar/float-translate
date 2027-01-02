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

    // Stands in for Google and NVIDIA. Each step is a status code, or an exception to throw instead of answering.
    static final ArrayDeque<Object> steps = new ArrayDeque<>();
    static final List<String> models = new ArrayList<>();
    static String nvidiaSays;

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
            boolean nvidia = url.getHost().equals("integrate.api.nvidia.com");
            check(nvidia == (getRequestProperty("x-goog-api-key") == null), "the Gemini key goes only to Google");
            check(!nvidia || !body.toString().contains("earlier"), "NVIDIA does not get earlier messages");
            Object step = steps.remove();
            if (step instanceof IOException) throw (IOException) step;
            if (step instanceof JSONException) throw (JSONException) step;
            return status = (Integer) step;
        }

        @Override public InputStream getInputStream() {
            if (url.getHost().equals("integrate.api.nvidia.com")) {
                return new ByteArrayInputStream(("{\"choices\":[{\"message\":{\"content\":"
                        + "\"{\\\"translation\\\":\\\"" + nvidiaSays + "\\\",\\\"replies\\\":[]}\"}}]}").getBytes());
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

    static String read(String nvidiaKey, int requests, Object... answers) {
        return read("key", nvidiaKey, requests, answers);
    }

    static String read(String geminiKey, String nvidiaKey, int requests, Object... answers) {
        steps.clear();
        models.clear();
        for (Object answer : answers) steps.add(answer);
        String result;
        try {
            result = Gemini.read(geminiKey, nvidiaKey, "Kannada", "Tamil", "hegitheera",
                    new JSONArray().put("earlier"), new JSONArray().put("earlier")).getString("translation");
        } catch (IOException | JSONException e) {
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
        check(read(5, 503, 429, 404, new JSONException("cut off"), 200).equals("hi") && models.get(4).equals("gemini-3.1-flash-lite"), "every Gemini model is tried");
        check(read(5, 503, 503, 503, 503, 503).equals("Refused"), "all busy");
        nvidiaSays = "nvidia";
        check(read("nv", 1, 200).equals("hi"), "NVIDIA is not asked when Gemini answers");
        check(read("nv", 6, 429, 429, 429, 429, 429, 200).equals("nvidia"), "NVIDIA helps when Gemini is used up");
        check(read("nv", 3, new SocketTimeoutException(), new SocketTimeoutException(), 200).equals("nvidia"), "NVIDIA helps when Gemini is silent");
        check(read("nv", 1, 400).equals("Refused"), "a wrong Gemini key is shown, not hidden by NVIDIA");
        check(read("nv", 1, new UnknownHostException()).equals("UnknownHostException"), "offline does not ask NVIDIA");
        check(read("nv", 6, 429, 429, 429, 429, 429, 401).equals("Refused"), "a wrong NVIDIA key is shown");
        check(read("nv", 7, 429, 429, 429, 429, 429, new JSONException("cut off"), 200).equals("nvidia"), "NVIDIA gets a second try");
        check(read("", "nv", 1, 200).equals("nvidia"), "NVIDIA alone is enough");
        nvidiaSays = "";
        check(read("nv", 7, 429, 429, 429, 429, 429, 200, 200).equals("JSONException"), "an empty answer is not a translation");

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
