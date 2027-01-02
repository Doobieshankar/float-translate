package app.floattranslate;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class MainActivity extends Activity {
    private boolean startWhenAllowed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);

        List<String> to = Arrays.asList(Languages.codesByName());
        List<String> from = new ArrayList<>(to);
        from.add(0, Languages.DETECT);
        languagePicker(R.id.from, from, "from", Languages.from(this));
        languagePicker(R.id.to, to, "to", Languages.to(this));

        this.<TextView>findViewById(R.id.key).setText(Languages.saved(this).getString("key", ""));
        this.<TextView>findViewById(R.id.nvidia).setText(Languages.saved(this).getString("nvidia", ""));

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
        for (String code : codes) {
            names.add(code.equals(Languages.DETECT) ? getString(R.string.detect) : Languages.name(code));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        Spinner spinner = findViewById(id);
        spinner.setAdapter(adapter);
        spinner.setSelection(codes.indexOf(chosen));
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long row) {
                Languages.saved(MainActivity.this).edit().putString(key, codes.get(position)).apply();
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
        if (startWhenAllowed && Settings.canDrawOverlays(this)) start();
        startWhenAllowed = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        String key = this.<TextView>findViewById(R.id.key).getText().toString().trim();
        String nvidia = this.<TextView>findViewById(R.id.nvidia).getText().toString().trim();
        Languages.saved(this).edit().putString("key", key).putString("nvidia", nvidia).remove("groq").apply(); // version 2.2 kept a Groq key
    }

    private void show(boolean on) {
        this.<Button>findViewById(R.id.toggle).setText(on ? R.string.stop : R.string.start);
        this.<TextView>findViewById(R.id.status).setText(on ? R.string.status_on : R.string.status_off);
    }
}
