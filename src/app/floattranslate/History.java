package app.floattranslate;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// The last messages, newest first. Each: message, from, to, time, translation, replies [{text, meaning}], copied.
class History {
    static final int SIZE = 10;

    private static SharedPreferences file(Context context) {
        return context.getSharedPreferences("history", Context.MODE_PRIVATE);
    }

    static synchronized JSONArray all(Context context) {
        try {
            return new JSONArray(file(context).getString("messages", "[]"));
        } catch (JSONException damaged) {
            return new JSONArray();
        }
    }

    static synchronized void save(Context context, JSONObject entry) {
        file(context).edit().putString("messages", withNewest(all(context), entry).toString()).apply();
    }

    static synchronized void clear(Context context) {
        file(context).edit().clear().apply();
    }

    static JSONArray withNewest(JSONArray old, JSONObject entry) {
        JSONArray next = new JSONArray().put(entry);
        for (int i = 0; i < old.length() && next.length() < SIZE; i++) {
            JSONObject other = old.optJSONObject(i);
            if (!isFor(other, entry.optString("message"), entry.optString("from"), entry.optString("to"))) next.put(other);
        }
        return next;
    }

    // The saved message this copied text belongs to: the message itself, or the reply you copied for it.
    static JSONObject find(JSONArray messages, String copied, String from, String to) {
        for (int i = 0; i < messages.length(); i++) {
            if (isFor(messages.optJSONObject(i), copied, from, to)) return messages.optJSONObject(i);
        }
        for (int i = 0; i < messages.length(); i++) {
            if (copied.equals(messages.optJSONObject(i).optString("copied"))) return messages.optJSONObject(i);
        }
        return null;
    }

    // One field of the saved messages in this language, except the given message: samples of how you two write.
    static JSONArray samples(JSONArray messages, String field, String from, String exceptMessage) {
        JSONArray samples = new JSONArray();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject entry = messages.optJSONObject(i);
            String text = entry.optString(field);
            if (!text.isEmpty() && entry.optString("from").equals(from) && !entry.optString("message").equals(exceptMessage)) {
                samples.put(text);
            }
        }
        return samples;
    }

    private static boolean isFor(JSONObject entry, String message, String from, String to) {
        return entry.optString("message").equals(message) && entry.optString("from").equals(from)
                && entry.optString("to").equals(to);
    }
}
