package app.floattranslate;

import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class OfflineTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    static void same(String got, String wanted) { check(got.equals(wanted), got + " instead of " + wanted); }

    static void letters() {
        same(EnglishLetters.spell("ನನಗೆ ಗೊತ್ತಿಲ್ಲ"), "nanage gottilla");
        same(EnglishLetters.spell("ಹೇಗಿದ್ದೀರಾ?"), "hegiddeeraa?");
        same(EnglishLetters.spell("ಸಂಜೆ ಬರ್ತೀನಿ, ok"), "sanje bartheeni, ok");
        same(EnglishLetters.spell("ಕೆಲಸಂ ೧೨"), "kelasam 12");
        same(EnglishLetters.spell("நான் வரேன்"), "naan varen");
        same(EnglishLetters.spell("कल घर पर हूँ"), "kal ghar par hoon");
        same(Text.withoutEmoji("super 😊👍🏽 alva"), "super   alva");
        check(Text.hasOtherLetters("சரி ok") && !Text.hasOtherLetters("ok, 12!"), "scripts");
    }

    static void parts() {
        check(NativeScript.parts("oota aaytha? naale barthira").equals(Arrays.asList("oota aaytha?", "naale barthira")), "sentences");
        String text = "tumba kelsa ide ".repeat(40).trim();
        List<String> parts = NativeScript.parts(text);
        check(parts.size() > 1 && String.join(" ", parts).equals(text), "long text is split without losing a word");
        for (String part : parts) check(part.length() <= 200, "part too long");
        check(NativeScript.parts("  ").isEmpty(), "nothing to convert");
    }

    // The server cuts the first download off half way, as a weak connection does.
    static void download() throws Exception {
        byte[] file = new byte[300_000];
        for (int i = 0; i < file.length; i++) file[i] = (byte) (i * 31);
        List<String> ranges = new ArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String range = exchange.getRequestHeaders().getFirst("Range");
            ranges.add(String.valueOf(range));
            int from = range == null ? 0 : Integer.parseInt(range.replaceAll("\\D", ""));
            exchange.sendResponseHeaders(range == null ? 200 : 206, file.length - from);
            exchange.getResponseBody().write(file, from, ranges.size() == 1 ? file.length / 2 : file.length - from);
            exchange.close();
        });
        server.start();
        Models.address = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        File folder = Files.createTempDirectory("models").toFile();
        File whole = new File(folder, "whole");
        Files.write(whole.toPath(), file);
        Models.Model good = new Models.Model("good", file.length, Models.sha256(whole));
        long[] last = new long[1];
        boolean stopped = false;
        try { Models.download(folder, (bytes, total) -> last[0] = bytes, good); } catch (IOException e) { stopped = true; }
        check(stopped && !new File(folder, "good").exists(), "half a file does not count");
        Models.download(folder, (bytes, total) -> last[0] = bytes, good);
        check(Arrays.equals(Files.readAllBytes(new File(folder, "good").toPath()), file) && last[0] == file.length, "whole file");
        check(ranges.get(1).startsWith("bytes=") && !ranges.get(1).equals("bytes=0-"), "goes on from where it stopped: " + ranges);
        Models.download(folder, (bytes, total) -> { }, good);
        check(ranges.size() == 2, "a finished file is not fetched again");
        boolean damaged = false;
        try { Models.download(folder, (bytes, total) -> { }, new Models.Model("bad", file.length, "00")); } catch (IOException e) { damaged = true; }
        check(damaged && !new File(folder, "bad").exists() && !new File(folder, "bad.part").exists(), "a damaged file is thrown away");
        server.stop(0);
    }

    // Needs the downloaded model: pass its folder.
    static void model(File folder) throws Exception {
        NativeScript model = new NativeScript(folder);
        same(model.convert("kn", "oota aaytha? nimma phone number kodi"), "ಊಟ ಆಯ್ತಾ? ನಿಮ್ಮ ಫೋನ್ ನಂಬರ್ ಕೊಡಿ");
        same(model.convert("ta", "naan naalaikku varen"), "நான் நாளைக்கு வரேன்");
        same(model.convert("kn", "ಊಟ ಆಯ್ತಾ?"), "ಊಟ ಆಯ್ತಾ?");
        System.out.println("model ok");
    }

    public static void main(String[] a) throws Exception {
        letters();
        parts();
        download();
        if (a.length > 0) model(new File(a[0]));
        System.out.println("Offline ok");
    }
}
