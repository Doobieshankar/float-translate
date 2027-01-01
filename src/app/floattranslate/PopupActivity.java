package app.floattranslate;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.database.SQLException;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class PopupActivity extends Activity {
    private static final int[] SCREENS = {R.id.message_screen, R.id.write_screen, R.id.history_screen};

    private interface Work {
        JSONObject run() throws IOException, JSONException;
    }

    private interface Done {
        void with(JSONObject answer);
    }

    private String from, to;
    private JSONObject entry;
    private boolean readClipboard = true;
    private int request;
    private int page;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.popup);
        getWindow().setLayout(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        getWindow().setGravity(Gravity.BOTTOM);

        onClick(R.id.close, this::finish);
        onClick(R.id.back, this::showMessage);
        onClick(R.id.history, this::showHistory);
        onClick(R.id.newer, () -> turnTo(page - 1));
        onClick(R.id.older, () -> turnTo(page + 1));
        onClick(R.id.clear, () -> new AlertDialog.Builder(this)
                .setMessage(getString(R.string.clear_question, History.count(this)))
                .setNegativeButton(R.string.keep, null)
                .setPositiveButton(R.string.delete, (dialog, button) -> {
                    History.clear(this);
                    entry = null;
                    turnTo(0);
                }).show());
        onClick(R.id.again, () -> translate(entry.optString("message")));
        onClick(R.id.write, this::showWrite);
        onClick(R.id.translate, this::translateMyWords);
    }

    private void onClick(int id, Runnable action) {
        findViewById(id).setOnClickListener(v -> action.run());
    }

    private void text(int id, CharSequence text) {
        TextView view = findViewById(id);
        view.setText(text);
        view.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void visible(int id, boolean visible) {
        findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void screen(int shown, String title) {
        for (int id : SCREENS) visible(id, id == shown);
        text(R.id.title, title);
        visible(R.id.back, shown != R.id.message_screen && entry != null);
        visible(R.id.history, shown == R.id.message_screen);
        visible(R.id.clear, shown == R.id.history_screen && History.count(this) > 0);
    }

    @Override
    public void onBackPressed() {
        if (findViewById(R.id.back).getVisibility() == View.VISIBLE) showMessage();
        else super.onBackPressed();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        readClipboard = true;
        if (hasWindowFocus()) openClipboard();
    }

    // Android 10+ only lets an app read the clipboard while its window has focus.
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && readClipboard) openClipboard();
    }

    private void openClipboard() {
        readClipboard = false;
        page = 0;
        from = Languages.from(this);
        to = Languages.to(this);
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        // "android.content.extra.IS_SENSITIVE" is how password managers mark a copied password.
        boolean secret = clip != null && clip.getDescription().getExtras() != null
                && clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE");
        CharSequence copied = clip == null || secret || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
        String message = copied == null ? "" : copied.toString().trim();
        if (message.isEmpty()) {
            showHistory();
            return;
        }
        entry = History.find(this, message, from, to);
        if (entry != null) showMessage();
        else translate(message);
    }

    // Screen 1: the message, its translation and reply ideas.

    private void translate(String message) {
        entry = newEntry(message);
        showMessage();
        text(R.id.status, getString(R.string.translating));
        visible(R.id.again, false);
        JSONObject mine = entry;
        String friends = from, mineLanguage = to;
        ask(R.id.status, () -> {
            JSONObject answer = Offline.read(getApplicationContext(), friends, mineLanguage, message);
            mine.put("translation", answer.getString("translation")).put("english", answer.getString("english"));
            History.save(getApplicationContext(), mine); // saved here so that closing the popup early loses nothing
            return mine;
        }, answer -> showMessage(), () -> visible(R.id.again, true));
    }

    private JSONObject newEntry(String message) {
        try {
            return new JSONObject().put("message", message).put("from", from).put("to", to)
                    .put("time", System.currentTimeMillis()).put("copied", "");
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    private void showMessage() {
        request++;
        String translation = entry.optString("translation");
        screen(R.id.message_screen, getString(R.string.direction, Languages.name(from), Languages.name(to)));
        text(R.id.message, entry.optString("message"));
        text(R.id.translation, translation);
        text(R.id.english, entry.optString("english"));
        visible(R.id.google, !translation.isEmpty());
        text(R.id.status, "");
        visible(R.id.again, translation.isEmpty());
        JSONArray replies = translation.isEmpty() ? new JSONArray() : replyIdeas();
        showReplies(R.id.replies, replies);
        visible(R.id.replies_label, replies.length() > 0);
        visible(R.id.write, !translation.isEmpty());
    }

    // The reply you used for this message, your latest other replies, then ready-made ones.
    private JSONArray replyIdeas() {
        JSONArray ideas = new JSONArray();
        Set<String> used = new HashSet<>();
        addIdea(ideas, used, entry.optString("copied"), entry.optString("meaning"));
        JSONArray replied = History.replied(this, from);
        for (int i = 0; i < replied.length() && ideas.length() < 5; i++) {
            JSONObject other = replied.optJSONObject(i);
            addIdea(ideas, used, other.optString("copied"), other.optString("meaning"));
        }
        if (from.equals("kn")) {
            for (String ready : getResources().getStringArray(R.array.kannada_replies)) {
                String[] parts = ready.split("\\|");
                addIdea(ideas, used, parts[0], parts[1]);
            }
        }
        return ideas;
    }

    private static void addIdea(JSONArray ideas, Set<String> used, String words, String meaning) {
        if (words.isEmpty() || !used.add(words)) return;
        try {
            ideas.put(new JSONObject().put("text", words).put("meaning", meaning));
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    private void showReplies(int id, JSONArray replies) {
        ViewGroup list = findViewById(id);
        list.removeAllViews();
        for (int i = 0; i < replies.length(); i++) {
            JSONObject reply = replies.optJSONObject(i);
            if (reply == null) continue;
            String words = reply.optString("text");
            View card = getLayoutInflater().inflate(R.layout.reply, list, false);
            card.<TextView>findViewById(R.id.reply_text).setText(words);
            card.<TextView>findViewById(R.id.reply_meaning).setText(reply.optString("meaning"));
            boolean used = words.equals(entry.optString("copied"));
            card.setBackgroundResource(used ? R.drawable.reply_used : R.drawable.reply);
            card.<ImageView>findViewById(R.id.reply_icon).setImageResource(used ? R.drawable.check : R.drawable.copy);
            card.setOnClickListener(v -> copy(words, reply.optString("meaning")));
            list.addView(card);
        }
    }

    private void copy(String words, String meaning) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), words));
        try {
            entry.put("copied", words).put("meaning", meaning);
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
        History.save(this, entry);
        Toast.makeText(this, R.string.copied, Toast.LENGTH_LONG).show();
        finish();
    }

    // Screen 2: your own words, in your friend's language.

    private void showWrite() {
        request++;
        screen(R.id.write_screen, getString(R.string.write));
        text(R.id.replying_to, entry.optString("message"));
        text(R.id.write_status, "");
        this.<EditText>findViewById(R.id.my_words).setHint(getString(Arrays.asList(Languages.FRIENDS).contains(to) ? R.string.my_words_letters : R.string.my_words, Languages.name(to)));
        showReplies(R.id.written, new JSONArray());
        EditText words = findViewById(R.id.my_words);
        words.setText("");
        words.requestFocus();
    }

    private void translateMyWords() {
        String words = this.<EditText>findViewById(R.id.my_words).getText().toString().trim();
        if (words.isEmpty()) {
            text(R.id.write_status, getString(R.string.type_first));
            return;
        }
        String friends = from, mineLanguage = to;
        text(R.id.write_status, getString(R.string.translating));
        showReplies(R.id.written, new JSONArray());
        ask(R.id.write_status, () -> Offline.write(getApplicationContext(), friends, mineLanguage, words), answer -> {
            text(R.id.write_status, "");
            showReplies(R.id.written, new JSONArray().put(answer));
        }, () -> { });
    }

    // Screen 3: every saved message, 10 at a time.

    private void turnTo(int newPage) {
        page = newPage;
        showHistory();
        findViewById(R.id.scroll).scrollTo(0, 0);
    }

    private void showHistory() {
        request++;
        JSONArray messages = History.page(this, page);
        int count = History.count(this);
        int first = page * History.PAGE;
        screen(R.id.history_screen, getString(R.string.history));
        text(R.id.history_hint, count == 0 ? getString(R.string.history_empty)
                : getString(R.string.history_hint, first + 1, first + messages.length(), count));
        visible(R.id.pages, count > History.PAGE);
        findViewById(R.id.newer).setVisibility(page > 0 ? View.VISIBLE : View.INVISIBLE);
        findViewById(R.id.older).setVisibility(first + messages.length() < count ? View.VISIBLE : View.INVISIBLE);
        ViewGroup list = findViewById(R.id.messages);
        list.removeAllViews();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject saved = messages.optJSONObject(i);
            View row = getLayoutInflater().inflate(R.layout.history_row, list, false);
            row.<TextView>findViewById(R.id.row_message).setText(saved.optString("message"));
            row.<TextView>findViewById(R.id.row_translation).setText(saved.optString("translation"));
            String copied = saved.optString("copied");
            row.<TextView>findViewById(R.id.row_note).setText(copied.isEmpty()
                    ? DateUtils.getRelativeTimeSpanString(saved.optLong("time")) : getString(R.string.you_copied, copied));
            row.setOnClickListener(v -> {
                entry = saved;
                from = saved.optString("from");
                to = saved.optString("to");
                showMessage();
            });
            list.addView(row);
        }
    }

    // Asking for a translation, for screens 1 and 2.

    private void ask(int status, Work work, Done done, Runnable failed) {
        int mine = ++request;
        new Thread(() -> {
            try {
                JSONObject answer = work.run();
                runOnUiThread(() -> {
                    if (mine == request) done.with(answer);
                });
            } catch (IOException | JSONException | IllegalArgumentException | SQLException e) {
                runOnUiThread(() -> {
                    if (mine != request) return;
                    text(status, e instanceof Offline.NotDownloaded ? getString(R.string.not_downloaded)
                            : getString(R.string.failed, e.getMessage()));
                    failed.run();
                });
            }
        }).start();
    }

    @Override
    protected void onDestroy() {
        request++;
        super.onDestroy();
    }
}
