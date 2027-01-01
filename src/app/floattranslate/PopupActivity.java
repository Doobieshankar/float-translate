package app.floattranslate;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.ViewGroup.LayoutParams;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;

public class PopupActivity extends Activity {
    // The page's own copies of the typed text and of the English result; null until the result is there.
    private static final String SOURCE_AND_ENGLISH = "(function () {"
            + "var source = document.querySelector('textarea'), english = document.querySelector('textarea[lang=en]');"
            + "return english && english.value ? [source.value, english.value] : null; })()";

    private WebView web;
    private int request;
    private String from;
    private String text = "";
    private boolean readClipboard = true;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout buttons = new LinearLayout(this);
        from = Languages.from(this);
        String to = Languages.to(this);
        addButton(buttons, Languages.name(to), () -> read(to));
        if (!to.equals("en")) addButton(buttons, Languages.name("en"), () -> read("en"));
        if (!from.equals(Languages.DETECT)) {
            addButton(buttons, getString(R.string.reply, Languages.name(from)), () -> load("auto", from, ""));
        }
        addButton(buttons, getString(R.string.close), this::finish);

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                boolean google = "https".equals(request.getUrl().getScheme()) && host != null && host.endsWith(".google.com");
                return !google;
            }
        });

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(buttons);
        page.addView(web, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(page);
        getWindow().setLayout(LayoutParams.MATCH_PARENT, getResources().getDisplayMetrics().heightPixels * 3 / 4);
        getWindow().setGravity(Gravity.BOTTOM);
    }

    private void addButton(LinearLayout row, String label, Runnable action) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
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
        text = copied == null ? "" : TranslateUrl.withoutEmoji(copied.toString());
        if (text.isEmpty()) Toast.makeText(this, R.string.nothing_copied, Toast.LENGTH_LONG).show();
        if (text.length() > TranslateUrl.MAX_CHARS) Toast.makeText(this, R.string.too_long, Toast.LENGTH_LONG).show();
        text = TranslateUrl.cut(text);
        read(Languages.to(this));
    }

    private void read(String to) {
        boolean throughEnglish = TranslateUrl.throughEnglish(from, to) && !text.isEmpty();
        load(from, throughEnglish ? "en" : to, text);
        if (throughEnglish) continueFromEnglish(request, to, "", SystemClock.uptimeMillis() + 20_000);
    }

    private void load(String from, String to, String words) {
        request++;
        web.loadUrl(TranslateUrl.build(from, to, words));
    }

    // shortcut: reads Google's page, so a redesign there brings back the direct route; use the paid Cloud API if it does
    private void continueFromEnglish(int mine, String to, String previous, long deadline) {
        web.postDelayed(() -> {
            if (mine != request) return;
            web.evaluateJavascript(SOURCE_AND_ENGLISH, json -> {
                if (mine != request) return;
                String english = englishFor(text, json);
                if (!english.isEmpty() && english.equals(previous)) load("en", to, english);
                else if (SystemClock.uptimeMillis() > deadline) load(from, to, text);
                else continueFromEnglish(mine, to, english, deadline);
            });
        }, 400);
    }

    // Empty unless the page already shows this message, not the one before it.
    private static String englishFor(String asked, String json) {
        try {
            JSONArray page = new JSONArray(json);
            boolean same = page.getString(0).replaceAll("\\s", "").equals(asked.replaceAll("\\s", ""));
            return same ? page.getString(1) : "";
        } catch (JSONException notReady) {
            return "";
        }
    }

    @Override
    protected void onDestroy() {
        request++;
        web.destroy();
        super.onDestroy();
    }
}
