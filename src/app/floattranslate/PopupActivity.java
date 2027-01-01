package app.floattranslate;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONException;

import java.io.IOException;

public class PopupActivity extends Activity {
    private String from, to, target;
    private String friendsMessage = "";
    private boolean replying;
    private boolean readClipboard = true;
    private int request;
    private EditText message;
    private TextView result;
    private View copy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.popup);
        getWindow().setLayout(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        getWindow().setGravity(Gravity.BOTTOM);
        message = findViewById(R.id.message);
        result = findViewById(R.id.result);
        copy = findViewById(R.id.copy);

        from = Languages.from(this);
        to = Languages.to(this);
        button(R.id.to, Languages.name(to), () -> read(to));
        button(R.id.english, Languages.name("en"), () -> read("en"));
        if (to.equals("en")) findViewById(R.id.english).setVisibility(View.GONE);
        button(R.id.reply, getString(R.string.reply, Languages.name(from)), this::startReply);
        if (from.equals(Languages.DETECT)) findViewById(R.id.reply).setVisibility(View.GONE);
        button(R.id.close, getString(R.string.close), this::finish);
        button(R.id.translate, getString(R.string.translate), this::translate);
        button(R.id.copy, getString(R.string.copy), () -> getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), result.getText())));
    }

    private void button(int id, String label, Runnable action) {
        Button button = findViewById(id);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        readClipboard = true;
        if (hasWindowFocus()) translateClipboard();
    }

    // Android 10+ only lets an app read the clipboard while its window has focus.
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && readClipboard) translateClipboard();
    }

    private void translateClipboard() {
        readClipboard = false;
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        // "android.content.extra.IS_SENSITIVE" is how password managers mark a copied password.
        boolean secret = clip != null && clip.getDescription().getExtras() != null
                && clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE");
        CharSequence copied = clip == null || secret || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
        friendsMessage = copied == null ? "" : copied.toString().trim();
        message.setText(friendsMessage);
        read(to);
    }

    private void read(String language) {
        if (replying) message.setText(friendsMessage);
        replying = false;
        target = language;
        translate();
    }

    private void startReply() {
        request++;
        replying = true;
        target = from;
        message.setText("");
        message.requestFocus();
        show(getString(R.string.type_reply, Languages.name(from)), false);
    }

    private void translate() {
        int mine = ++request;
        String words = message.getText().toString().trim();
        String key = Languages.saved(this).getString("key", "");
        if (key.isEmpty()) {
            show(getString(R.string.no_key), false);
            return;
        }
        if (words.isEmpty()) {
            show(getString(R.string.nothing_copied), false);
            return;
        }
        String instruction = replying
                ? Gemini.replyInstruction(Languages.englishName(target), friendsMessage)
                : Gemini.readInstruction(Languages.englishName(from), Languages.englishName(target));
        show(getString(R.string.translating), false);
        new Thread(() -> {
            String shown;
            boolean worked = false;
            try {
                shown = Gemini.translate(key, instruction, words);
                worked = true;
            } catch (IOException | JSONException | IllegalArgumentException e) {
                shown = getString(R.string.failed, e.getMessage());
            }
            String text = shown;
            boolean ok = worked;
            runOnUiThread(() -> {
                if (mine == request) show(text, ok);
            });
        }).start();
    }

    private void show(String text, boolean isTranslation) {
        result.setText(text);
        copy.setVisibility(isTranslation ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onDestroy() {
        request++;
        super.onDestroy();
    }
}
