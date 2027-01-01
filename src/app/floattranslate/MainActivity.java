package app.floattranslate;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import com.google.mlkit.nl.translate.TranslateLanguage;

import java.io.IOException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean startWhenAllowed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);

        List<String> to = Arrays.asList(Languages.byName(TranslateLanguage.getAllLanguages().toArray(new String[0])));
        List<String> from = Arrays.asList(Languages.byName(Languages.FRIENDS));
        languagePicker(R.id.from, from, "from", Languages.from(this));
        languagePicker(R.id.to, to, "to", Languages.to(this));

        findViewById(R.id.download).setOnClickListener(v -> download());

        findViewById(R.id.toggle).setOnClickListener(v -> {
            if (BubbleService.running) {
                stopService(new Intent(this, BubbleService.class));
                show(false);
            } else {
                start();
            }
        });
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 0);
    }

    private void languagePicker(int id, List<String> codes, String key, String chosen) {
        List<String> names = new ArrayList<>();
        for (String code : codes) names.add(Languages.name(code));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        Spinner spinner = findViewById(id);
        spinner.setAdapter(adapter);
        spinner.setSelection(codes.indexOf(chosen));
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long row) {
                Languages.saved(MainActivity.this).edit().putString(key, codes.get(position)).apply();
                showDownload(); // another language may need its own download
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void start() {
        if (Settings.canDrawOverlays(this)) {
            startForegroundService(new Intent(this, BubbleService.class));
            show(true);
        } else {
            startWhenAllowed = true;
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        show(BubbleService.running);
        showDownload();
        if (startWhenAllowed && Settings.canDrawOverlays(this)) start();
        startWhenAllowed = false;
    }

    // Static, so that it goes on while this screen is closed or turned.
    private static volatile boolean downloading;
    private static volatile int percent;
    private static volatile String problem = "";

    private void download() {
        if (downloading) return;
        downloading = true;
        percent = 0;
        problem = "";
        Context app = getApplicationContext();
        String from = Languages.from(this), to = Languages.to(this);
        new Thread(() -> {
            try {
                Offline.download(app, from, to, (bytes, total) -> percent = (int) (bytes * 100 / total));
            } catch (IOException e) {
                problem = e instanceof UnknownHostException ? app.getString(R.string.offline)
                        : app.getString(R.string.download_failed, e.getMessage());
            }
            downloading = false;
        }).start();
        showDownload();
    }

    private void showDownload() {
        TextView status = findViewById(R.id.download_status);
        ProgressBar bar = findViewById(R.id.download_bar);
        View button = findViewById(R.id.download);
        handler.removeCallbacksAndMessages(null);
        bar.setVisibility(downloading ? View.VISIBLE : View.GONE);
        if (downloading) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); // phones cut off apps in the background
            button.setVisibility(View.GONE);
            ready(false);
            bar.setIndeterminate(percent == 100);
            bar.setProgress(percent);
            status.setText(percent < 100 ? getString(R.string.downloading, percent) : getString(R.string.downloading_languages));
            handler.postDelayed(this::showDownload, 500);
            return;
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String from = Languages.from(this), to = Languages.to(this);
        new Thread(() -> {
            boolean ready;
            try {
                ready = Offline.ready(getApplicationContext(), from, to);
            } catch (IOException e) {
                ready = false;
            }
            boolean all = ready;
            handler.post(() -> {
                if (downloading || !from.equals(Languages.from(this)) || !to.equals(Languages.to(this))) return;
                button.setVisibility(all ? View.GONE : View.VISIBLE);
                status.setText(all ? getString(R.string.downloaded) : problem.isEmpty() ? getString(R.string.download_help, Models.missing(getFilesDir()) / 1_000_000 + 60) : problem);
                ready(all);
            });
        }).start();
    }

    private void ready(boolean ready) {
        View toggle = findViewById(R.id.toggle);
        toggle.setEnabled(ready || BubbleService.running);
        toggle.setAlpha(toggle.isEnabled() ? 1 : 0.4f);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacksAndMessages(null);
    }

    private void show(boolean on) {
        this.<Button>findViewById(R.id.toggle).setText(on ? R.string.stop : R.string.start);
        this.<TextView>findViewById(R.id.status).setText(on ? R.string.status_on : R.string.status_off);
    }
}
