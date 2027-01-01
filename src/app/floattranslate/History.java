package app.floattranslate;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// Every translated message, kept until you delete it. An entry: message, from, to, time, translation,
// replies [{text, meaning}], copied, and its id once saved.
class History extends SQLiteOpenHelper {
    static final int PAGE = 10;

    // test/history_test.py runs these. The first columns are copies of what is in entry, to search by.
    private static final String CREATE = "CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, message TEXT NOT NULL,"
            + " source TEXT NOT NULL, target TEXT NOT NULL, copied TEXT NOT NULL, entry TEXT NOT NULL)";
    private static final String INDEX_MESSAGE = "CREATE INDEX by_message ON messages (message)";
    private static final String INDEX_COPIED = "CREATE INDEX by_copied ON messages (copied)";
    private static final String ON_PAGE = "SELECT id, entry FROM messages ORDER BY id DESC LIMIT 10 OFFSET ?";
    private static final String BY_MESSAGE = "SELECT id, entry FROM messages WHERE message = ? AND source = ? AND target = ?"
            + " ORDER BY id DESC LIMIT 1";
    private static final String BY_COPIED = "SELECT id, entry FROM messages WHERE copied = ? ORDER BY id DESC LIMIT 1";
    private static final String FRIEND_MESSAGES = "SELECT message FROM messages WHERE source = ? AND message <> ?"
            + " ORDER BY id DESC LIMIT 10";
    private static final String MY_REPLIES = "SELECT copied FROM messages WHERE source = ? AND message <> ? AND copied <> ''"
            + " ORDER BY id DESC LIMIT 10";

    private static History open;

    private final Context context;

    private History(Context context) {
        super(context, "history.db", null, 1);
        this.context = context;
    }

    private static synchronized SQLiteDatabase database(Context context) {
        if (open == null) open = new History(context.getApplicationContext());
        return open.getWritableDatabase();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(CREATE);
        db.execSQL(INDEX_MESSAGE);
        db.execSQL(INDEX_COPIED);
        // Up to version 2.1 the last 10 messages were kept in this file, newest first.
        try {
            JSONArray old = new JSONArray(context.getSharedPreferences("history", Context.MODE_PRIVATE).getString("messages", "[]"));
            for (int i = old.length() - 1; i >= 0; i--) db.insertOrThrow("messages", null, row(old.getJSONObject(i)));
        } catch (JSONException damaged) {
            // nothing readable is left to bring over
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int from, int to) {
    }

    private static ContentValues row(JSONObject entry) {
        ContentValues row = new ContentValues();
        row.put("message", entry.optString("message"));
        row.put("source", entry.optString("from"));
        row.put("target", entry.optString("to"));
        row.put("copied", entry.optString("copied"));
        row.put("entry", entry.toString());
        return row;
    }

    // Adds a new entry, or updates the one that was saved before.
    static void save(Context context, JSONObject entry) {
        long id = entry.optLong("id");
        if (id != 0) {
            database(context).update("messages", row(entry), "id = ?", new String[] {String.valueOf(id)});
            return;
        }
        id = database(context).insertOrThrow("messages", null, row(entry));
        try {
            entry.put("id", id);
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    static void clear(Context context) {
        database(context).delete("messages", null, null);
        context.getSharedPreferences("history", Context.MODE_PRIVATE).edit().clear().apply();
    }

    static int count(Context context) {
        try (Cursor rows = database(context).rawQuery("SELECT COUNT(*) FROM messages", null)) {
            rows.moveToFirst();
            return rows.getInt(0);
        }
    }

    // Page 0 holds the newest messages.
    static JSONArray page(Context context, int page) {
        return entries(context, ON_PAGE, String.valueOf(page * PAGE));
    }

    // The saved message this copied text belongs to: the message itself, or the reply you copied for it.
    static JSONObject find(Context context, String copied, String from, String to) {
        JSONObject found = entries(context, BY_MESSAGE, copied, from, to).optJSONObject(0);
        return found != null ? found : entries(context, BY_COPIED, copied).optJSONObject(0);
    }

    // Samples of how you two write, from the other messages in this language.
    static JSONArray friendMessages(Context context, String from, String exceptMessage) {
        return texts(context, FRIEND_MESSAGES, from, exceptMessage);
    }

    static JSONArray myReplies(Context context, String from, String exceptMessage) {
        return texts(context, MY_REPLIES, from, exceptMessage);
    }

    private static JSONArray entries(Context context, String query, String... values) {
        JSONArray entries = new JSONArray();
        try (Cursor rows = database(context).rawQuery(query, values)) {
            while (rows.moveToNext()) entries.put(new JSONObject(rows.getString(1)).put("id", rows.getLong(0)));
        } catch (JSONException e) {
            throw new AssertionError(e); // only row() writes them
        }
        return entries;
    }

    private static JSONArray texts(Context context, String query, String... values) {
        JSONArray texts = new JSONArray();
        try (Cursor rows = database(context).rawQuery(query, values)) {
            while (rows.moveToNext()) texts.put(rows.getString(0));
        }
        return texts;
    }
}
