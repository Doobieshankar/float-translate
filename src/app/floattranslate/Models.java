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

// Fetches the files for NativeScript and ToEnglish. A download that was cut off goes on from where it stopped.
class Models {
    interface Progress {
        void at(long bytes, long total);
    }

    static class Model {
        final String address, name, sha256;
        final long size;

        Model(String address, String name, long size, String sha256) {
            this.address = address;
            this.name = name;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    // Fixed revisions, so the files always match the sizes and checksums below.
    private static final String SCRIPT = "https://huggingface.co/altslate/indic-chat-xlit-small/resolve/7a3303a0f895b3f4cac82b168ceb7e3427da9a9c/onnx/",
            ENGLISH = "https://huggingface.co/hari31416/indictrans2-indic-en-dist-200M-ONNX-int8/resolve/a7ecdc0ba73148c6e1d051ca372332471d8aff4f/";
    static final Model ENCODER = new Model(SCRIPT, "encoder_model_quantized.onnx", 218815159,
            "9d32f16e1bd9f4dd6e3a08763ed0831648b3accf1a752dcb4b9d8c104c7cfce6");
    static final Model DECODER = new Model(SCRIPT, "decoder_model_merged_quantized.onnx", 83401436,
            "d594098ea3edebc990f32d152541a252f76deb63a6f01415ebe7e4de17852e37");
    static final Model READER = new Model(ENGLISH, "encoder_model.onnx", 831436,
            "79dd1c3d9f90f8bbd48effcc2d150616ac3a97525c8081481f14cd5095567ca6");
    static final Model STARTER = new Model(ENGLISH, "decoder_model.onnx", 1585382,
            "845cdbaf0ee97d3c8ddff249a2e2d6e475d7ae1781157fcc6d0d651405bb8dd6");
    static final Model WRITER = new Model(ENGLISH, "decoder_with_past_model.onnx", 1398395,
            "bcc818db56bc681fab2d50ca31b99dbcb5f82abbce4dccc92946edf5906fa86e");
    // ToEnglish opens these two through the three above.
    private static final Model READER_DATA = new Model(ENGLISH, "encoder_model.onnx.data", 120068096,
            "6c402df00dfc45a69607e0231e1e5fd884508b19ca664836c94dd61bfa1ba137"),
            WRITER_DATA = new Model(ENGLISH, "decoder_shared.onnx.data", 110052040,
            "abe939ce4d60bcbb9744790640188686c8af084083eb50d63bdbb7266a325d9a");
    static final Model[] ALL = {ENCODER, DECODER, READER, STARTER, WRITER, READER_DATA, WRITER_DATA};

    static boolean ready(File folder) {
        for (Model model : ALL) if (!new File(folder, model.name).exists()) return false;
        return true;
    }

    static long missing(File folder) {
        long bytes = 0;
        for (Model model : ALL) {
            if (!new File(folder, model.name).exists()) bytes += model.size - new File(folder, model.name + ".part").length();
        }
        return bytes;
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
        HttpURLConnection http = (HttpURLConnection) new URL(model.address + model.name).openConnection();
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
