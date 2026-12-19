package app.ledger.twa;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Durable source shared by the web interface, native actions, and widget. */
final class LedgerRepository {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static final String[] TABLES = {"habits", "entries", "accounts", "transactions", "budgets", "settings", "tombstones"};
    static final Set<Runnable> listeners = new CopyOnWriteArraySet<>();

    private LedgerRepository() {}

    static String key(String kind, JSONObject record) {
        if ("entries".equals(kind)) return record.optString("habitId") + "/" + record.optString("date");
        return record.optString("settings".equals(kind) ? "key" : "id");
    }

    static JSONArray read(Context context, String kind) {
        JSONArray result = new JSONArray();
        for (LedgerRecord row : LedgerDatabase.get(context).records().all(kind)) {
            try { result.put(new JSONObject(row.json)); }
            catch (JSONException error) { throw new IllegalStateException("Invalid saved Ledger record", error); }
        }
        return result;
    }

    static void replace(Context context, String kind, JSONArray records) {
        LedgerDatabase database = LedgerDatabase.get(context);
        database.runInTransaction(() -> {
            Set<String> retained = new HashSet<>();
            for (int index = 0; index < records.length(); index++) {
                JSONObject record = records.optJSONObject(index);
                if (record == null) continue;
                String id = key(kind, record);
                if (id.isEmpty()) throw new IllegalArgumentException("Missing record identifier");
                retained.add(id);
                database.records().put(new LedgerRecord(kind, id, record.toString()));
            }
            for (LedgerRecord old : database.records().all(kind)) {
                if (!retained.contains(old.key)) database.records().delete(kind, old.key);
            }
            bump(database);
        });
        changed();
    }

    static JSONObject state(Context context) throws JSONException {
        synchronized (TodayHabitsWidgetStore.class) {
            TodayHabitsWidgetStore.ensureMigrated(context);
            LedgerDatabase database = LedgerDatabase.get(context);
            return database.runInTransaction(() -> {
                JSONObject result = new JSONObject();
                for (String kind : TABLES) result.put(kind, read(context, kind));
                LedgerRecord revision = database.records().find("_meta", "revision");
                result.put("revision", revision == null ? 0 : Long.parseLong(revision.json));
                LedgerRecord preferences = database.records().find("_meta", "browserPreferences");
                result.put("browserPreferences", preferences == null ? new JSONObject() : new JSONObject(preferences.json));
                result.put("browserMigrated", database.records().find("_meta", "browserMigrated") != null);
                return result;
            });
        }
    }

    static void apply(Context context, String operationId, JSONArray changes) {
        if (operationId == null || operationId.isEmpty()) throw new IllegalArgumentException("Missing operation id");
        synchronized (TodayHabitsWidgetStore.class) {
            TodayHabitsWidgetStore.ensureMigrated(context);
            LedgerDatabase database = LedgerDatabase.get(context);
            database.runInTransaction(() -> {
                if (database.records().find("_operations", operationId) != null) return;
                try {
                    for (int index = 0; index < changes.length(); index++) {
                        JSONObject change = changes.getJSONObject(index);
                        String kind = change.getString("table");
                        if (!Arrays.asList(TABLES).contains(kind)) throw new IllegalArgumentException("Unknown data table");
                        String id = change.getString("key");
                        if (id.isEmpty()) throw new IllegalArgumentException("Missing record identifier");
                        if (change.optBoolean("deleted")) {
                            database.records().delete(kind, id);
                            continue;
                        }
                        LedgerRecord old = database.records().find(kind, id);
                        JSONObject record = old == null ? new JSONObject() : new JSONObject(old.json);
                        JSONObject patch = change.getJSONObject("patch");
                        Iterator<String> names = patch.keys();
                        while (names.hasNext()) {
                            String name = names.next();
                            record.put(name, patch.get(name));
                        }
                        JSONArray unset = change.optJSONArray("unset");
                        if (unset != null) for (int i = 0; i < unset.length(); i++) record.remove(unset.getString(i));
                        if (!id.equals(key(kind, record))) throw new IllegalArgumentException("Record identifier changed");
                        database.records().put(new LedgerRecord(kind, id, record.toString()));
                    }
                    database.records().put(new LedgerRecord("_operations", operationId, "{}"));
                    bump(database);
                } catch (JSONException error) { throw new IllegalArgumentException("Invalid Ledger changes", error); }
            });
            changed();
        }
    }

    static void importBrowser(Context context, JSONObject backup) throws JSONException {
        synchronized (TodayHabitsWidgetStore.class) {
            TodayHabitsWidgetStore.ensureMigrated(context);
            LedgerDatabase database = LedgerDatabase.get(context);
            database.runInTransaction(() -> {
                for (String kind : TABLES) {
                    JSONArray rows = backup.optJSONArray(kind);
                    if (rows == null) continue;
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject record = rows.optJSONObject(i);
                        if (record == null) continue;
                        String id = key(kind, record);
                        if (id.isEmpty()) continue;
                        LedgerRecord old = database.records().find(kind, id);
                        try {
                            // Import missing records and newer versions; preserve offline widget work.
                            boolean appTheme = "settings".equals(kind) && "activeThemeId".equals(id);
                            if (appTheme && !WidgetTheme.MATCH_LEDGER.equals(WidgetTheme.selection(context))) continue;
                            if (!appTheme && old != null) {
                                JSONObject saved = new JSONObject(old.json);
                                if (saved.optLong("updatedAt") >= record.optLong("updatedAt")) {
                                    // Early widget snapshots did not carry the habit creation date.
                                    if (!saved.has("createdAt") && record.has("createdAt")) {
                                        saved.put("createdAt", record.get("createdAt"));
                                        database.records().put(new LedgerRecord(kind, id, saved.toString()));
                                    }
                                    continue;
                                }
                            }
                        } catch (JSONException error) { throw new IllegalStateException(error); }
                        database.records().put(new LedgerRecord(kind, id, record.toString()));
                    }
                }
                // Honor removals made in the previous app after its last widget snapshot.
                for (LedgerRecord marker : database.records().all("tombstones")) {
                    try {
                        JSONObject deletion = new JSONObject(marker.json);
                        String kind = deletion.getString("table");
                        String id = deletion.getString("key");
                        if (!Arrays.asList(TABLES).contains(kind)) continue;
                        if ("entries".equals(kind)) {
                            int split = id.lastIndexOf('|');
                            if (split >= 0) id = id.substring(0, split) + "/" + id.substring(split + 1);
                        }
                        LedgerRecord existing = database.records().find(kind, id);
                        if (existing != null && new JSONObject(existing.json).optLong("updatedAt") <= deletion.optLong("updatedAt")) {
                            database.records().delete(kind, id);
                        }
                    } catch (JSONException error) { throw new IllegalArgumentException("Invalid imported deletion", error); }
                }
                JSONObject preferences = backup.optJSONObject("browserPreferences");
                if (preferences != null) database.records().put(new LedgerRecord("_meta", "browserPreferences", preferences.toString()));
                database.records().put(new LedgerRecord("_meta", "browserMigrated", "true"));
                bump(database);
            });
            changed();
        }
    }

    private static void bump(LedgerDatabase database) {
        LedgerRecord old = database.records().find("_meta", "revision");
        long next = old == null ? 1 : Long.parseLong(old.json) + 1;
        database.records().put(new LedgerRecord("_meta", "revision", Long.toString(next)));
    }

    private static void changed() {
        for (Runnable listener : listeners) listener.run();
    }
}
