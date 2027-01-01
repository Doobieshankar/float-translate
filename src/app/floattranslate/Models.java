package app.floattranslate;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

// Fetches the files for NativeScript. A download that was cut off goes on from where it stopped.
class Models {
    interface Progress {
        void at(long bytes, long total);
    }

    static class Model {
        final String name, sha256;
        final long size;

        Model(String name, long size, String sha256) {
            this.name = name;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    // One fixed revision, so the files always match the sizes and checksums below.
    static String address = "https://huggingface.co/altslate/indic-chat-xlit-small/resolve/7a3303a0f895b3f4cac82b168ceb7e3427da9a9c/onnx/";
    static final Model ENCODER = new Model("encoder_model_quantized.onnx", 218815159,
            "9d32f16e1bd9f4dd6e3a08763ed0831648b3accf1a752dcb4b9d8c104c7cfce6");
    static final Model DECODER = new Model("decoder_model_merged_quantized.onnx", 83401436,
            "d594098ea3edebc990f32d152541a252f76deb63a6f01415ebe7e4de17852e37");

    static boolean ready(File folder) {
        return new File(folder, ENCODER.name).exists() && new File(folder, DECODER.name).exists();
    }

    static void download(File folder, Progress progress, Model... models) throws IOException {
        long total = 0, before = 0;
        for (Model model : models) total += model.size;
        for (Model model : models) {
            File done = new File(folder, model.name);
            if (!done.exists()) {
                File part = new File(folder, model.name + ".part");
                long start = before, all = total;
                fetch(model, part, bytes -> progress.at(start + bytes, all));
                if (!sha256(part).equals(model.sha256)) {
                    part.delete();
                    throw new IOException("The downloaded file was damaged");
                }
                if (!part.renameTo(done)) throw new IOException("Could not save " + model.name);
            }
            before += model.size;
            progress.at(before, total);
        }
    }

    private interface Count {
        void at(long bytes);
    }

    private static void fetch(Model model, File part, Count count) throws IOException {
        long have = part.length();
        if (have >= model.size) return; // the checksum decides whether it is good
        HttpURLConnection http = (HttpURLConnection) new URL(address + model.name).openConnection();
        try {
            http.setConnectTimeout(15_000);
            http.setReadTimeout(30_000);
            if (have > 0) http.setRequestProperty("Range", "bytes=" + have + "-");
            int status = http.getResponseCode();
            if (status != 200 && status != 206) throw new IOException("The download server answered " + status);
            if (status == 200) have = 0; // it sends the whole file again
            try (InputStream in = http.getInputStream(); OutputStream out = new FileOutputStream(part, have > 0)) {
                byte[] some = new byte[64 * 1024];
                for (int n; (n = in.read(some)) > 0; ) {
                    out.write(some, 0, n);
                    have += n;
                    if (have > model.size) break;
                    count.at(have);
                }
            }
        } finally {
            http.disconnect();
        }
        if (have < model.size) throw new IOException("The download stopped early");
    }

    static String sha256(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] some = new byte[64 * 1024];
            for (int n; (n = in.read(some)) > 0; ) digest.update(some, 0, n);
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
