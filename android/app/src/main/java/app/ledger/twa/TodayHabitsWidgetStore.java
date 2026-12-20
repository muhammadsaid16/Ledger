package app.ledger.twa;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Android-owned habit and completion data used directly by the home-screen widget. */
final class TodayHabitsWidgetStore {
    enum Change { NONE, UPDATED, COMPLETED }
    private static final String PREFS = "today_habits_widget";
    private static final String HABITS_KEY = "android_habits_v2";
    private static final String ENTRIES_KEY = "android_entries_v2";
    private static final String LAST_SYNC_KEY = "ledger_last_sync_at";
    private static final String LEGACY_SNAPSHOT_KEY = "snapshot";
    private static final String LEGACY_ACTIONS_KEY = "pending_actions";

    static final class HabitRow {
        final String id;
        final String title;
        final String description;
        final int targetValue;
        final int currentValue;
        final String unit;
        final List<Integer> scheduleDays;
        final boolean completed;
        final boolean scheduledToday;

        HabitRow(String id, String title, String description, int targetValue, int currentValue, String unit,
                List<Integer> scheduleDays, boolean completed, boolean scheduledToday) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.targetValue = targetValue;
            this.currentValue = currentValue;
            this.unit = unit;
            this.scheduleDays = Collections.unmodifiableList(scheduleDays);
            this.completed = completed;
            this.scheduledToday = scheduledToday;
        }
    }

    private TodayHabitsWidgetStore() {}

    static final class Snapshot {
        final String date;
        final String displayDate;
        final long revision;
        final boolean hasHabits;
        final List<HabitRow> habits;

        Snapshot(Calendar now, long revision, List<HabitRow> allHabits) {
            date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.getTime());
            displayDate = new SimpleDateFormat("EEEE, MMM d", Locale.US).format(now.getTime());
            this.revision = revision;
            hasHabits = !allHabits.isEmpty();
            List<HabitRow> scheduled = new ArrayList<>();
            for (HabitRow habit : allHabits) if (habit.scheduledToday) scheduled.add(habit);
            habits = Collections.unmodifiableList(scheduled);
        }
    }

    static synchronized Snapshot snapshot(Context context) {
        ensureMigrated(context);
        LedgerDatabase database = LedgerDatabase.get(context);
        return database.runInTransaction(() -> {
            Calendar now = Calendar.getInstance();
            LedgerRecord revision = database.records().find("_meta", "revision");
            return new Snapshot(now, revision == null ? 0 : Long.parseLong(revision.json),
                    getAllHabits(context, now));
        });
    }

    static synchronized boolean hasHabits(Context context) {
        return getAllHabits(context).size() > 0;
    }

    static synchronized long getLastSyncAt(Context context) {
        return preferences(context).getLong(LAST_SYNC_KEY, 0L);
    }

    static synchronized List<HabitRow> getAllHabits(Context context) {
        return getAllHabits(context, Calendar.getInstance());
    }

    private static List<HabitRow> getAllHabits(Context context, Calendar now) {
        ensureMigrated(context);
        JSONArray habits = readArray(context, HABITS_KEY);
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.getTime());
        Map<String, JSONObject> entries = getTodayEntries(context, date);
        int androidDay = now.get(Calendar.DAY_OF_WEEK);
        int day = androidDay == Calendar.SUNDAY ? 7 : androidDay - 1;
        List<HabitRow> rows = new ArrayList<>();
        for (int i = 0; i < habits.length(); i++) {
            JSONObject habit = habits.optJSONObject(i);
            if (habit == null || habit.optBoolean("archived", false)) continue;
            String id = habit.optString("id", "");
            if (id.isEmpty()) continue;
            JSONArray storedDays = habit.optJSONArray("scheduleDays");
            List<Integer> scheduleDays = new ArrayList<>();
            if (storedDays != null) {
                for (int j = 0; j < storedDays.length(); j++) {
                    int value = storedDays.optInt(j, -1);
                    if (value >= 1 && value <= 7 && !scheduleDays.contains(value)) {
                        scheduleDays.add(value);
                    }
                }
            }
            JSONObject entry = entries.get(id);
            boolean completed = entry != null && entry.optBoolean("completed");
            int targetValue = Math.max(0, habit.optInt("targetValue", 0));
            int currentValue = entry == null ? 0
                    : Math.max(0, entry.optInt("currentValue", completed ? targetValue : 0));
            if (completed) currentValue = Math.max(currentValue, targetValue);
            rows.add(new HabitRow(
                    id,
                    habit.optString("title", "Habit"),
                    habit.optString("description", ""),
                    targetValue,
                    currentValue,
                    habit.optString("unit", ""),
                    scheduleDays,
                    completed,
                    isScheduled(habit.optJSONArray("scheduleDays"), day)));
        }
        return rows;
    }

    static synchronized List<HabitRow> getTodayHabits(Context context) {
        List<HabitRow> result = new ArrayList<>();
        for (HabitRow row : getAllHabits(context)) {
            if (row.scheduledToday) result.add(row);
        }
        return result;
    }

    static synchronized Change toggle(Context context, String habitId, String date) {
        if (habitId == null || !today().equals(date)) return Change.NONE;
        HabitRow selected = null;
        for (HabitRow row : getTodayHabits(context)) {
            if (row.id.equals(habitId)) {
                selected = row;
                break;
            }
        }
        if (selected == null) return Change.NONE;
        writeCompletion(context, selected, !selected.completed,
                selected.completed ? 0 : Math.max(1, selected.targetValue));
        return selected.completed ? Change.UPDATED : Change.COMPLETED;
    }

    static synchronized Change setCompleted(Context context, String habitId, String date, boolean completed) {
        if (habitId == null || !today().equals(date)) return Change.NONE;
        for (HabitRow row : getTodayHabits(context)) {
            if (row.id.equals(habitId)) {
                if (row.completed == completed) return Change.NONE;
                writeCompletion(context, row, completed, completed ? Math.max(1, row.targetValue) : 0);
                return completed ? Change.COMPLETED : Change.UPDATED;
            }
        }
        return Change.NONE;
    }

    static synchronized Change stepValue(Context context, String habitId, String date, int delta) {
        if (habitId == null || !today().equals(date) || (delta != -1 && delta != 1)) return Change.NONE;
        for (HabitRow habit : getTodayHabits(context)) {
            if (!habit.id.equals(habitId) || habit.targetValue <= 0) continue;
            long maximum = Math.min(Integer.MAX_VALUE, (long) habit.targetValue * 2);
            int next = (int) Math.max(0L, Math.min(maximum,
                    (long) habit.currentValue + delta));
            if (next == habit.currentValue) return Change.NONE;
            writeCompletion(context, habit, next >= habit.targetValue, next);
            return !habit.completed && next >= habit.targetValue ? Change.COMPLETED : Change.UPDATED;
        }
        return Change.NONE;
    }

    static synchronized boolean addHabit(Context context, String title, String description,
            int targetValue, String unit, List<Integer> scheduleDays) {
        String cleaned = title == null ? "" : title.trim();
        if (cleaned.isEmpty() || scheduleDays == null || scheduleDays.isEmpty()) return false;
        ensureMigrated(context);
        JSONArray habits = readArray(context, HABITS_KEY);
        JSONObject habit = new JSONObject();
        try {
            JSONArray days = toJsonDays(scheduleDays);
            habit.put("id", UUID.randomUUID().toString());
            habit.put("title", cleaned);
            habit.put("scheduleDays", days);
            String cleanedDescription = description == null ? "" : description.trim();
            String cleanedUnit = unit == null ? "" : unit.trim();
            if (!cleanedDescription.isEmpty()) habit.put("description", cleanedDescription);
            if (targetValue > 0) {
                habit.put("targetValue", targetValue);
                if (!cleanedUnit.isEmpty()) habit.put("unit", cleanedUnit);
            }
            habit.put("source", "android");
            habit.put("updatedAt", System.currentTimeMillis());
            habit.put("createdAt", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                    .format(new Date()));
            habits.put(habit);
            writeArray(context, HABITS_KEY, habits);
            return true;
        } catch (JSONException error) {
            return false;
        }
    }

    static synchronized boolean updateHabit(Context context, String habitId, String title,
            String description, int targetValue, String unit, List<Integer> scheduleDays) {
        String cleaned = title == null ? "" : title.trim();
        if (habitId == null || cleaned.isEmpty() || scheduleDays == null || scheduleDays.isEmpty()) {
            return false;
        }
        ensureMigrated(context);
        JSONArray habits = readArray(context, HABITS_KEY);
        for (int i = 0; i < habits.length(); i++) {
            JSONObject habit = habits.optJSONObject(i);
            if (habit == null || !habitId.equals(habit.optString("id"))) continue;
            try {
                habit.put("title", cleaned);
                habit.put("scheduleDays", toJsonDays(scheduleDays));
                String cleanedDescription = description == null ? "" : description.trim();
                String cleanedUnit = unit == null ? "" : unit.trim();
                if (cleanedDescription.isEmpty()) habit.remove("description");
                else habit.put("description", cleanedDescription);
                if (targetValue > 0) {
                    habit.put("targetValue", targetValue);
                    if (cleanedUnit.isEmpty()) habit.remove("unit");
                    else habit.put("unit", cleanedUnit);
                } else {
                    habit.remove("targetValue");
                    habit.remove("unit");
                }
                habit.put("updatedAt", System.currentTimeMillis());
                writeArray(context, HABITS_KEY, habits);
                return true;
            } catch (JSONException error) {
                return false;
            }
        }
        return false;
    }

    static synchronized boolean setScheduleDay(Context context, String habitId, int day,
            boolean active) {
        if (habitId == null || day < 1 || day > 7) return false;
        ensureMigrated(context);
        JSONArray habits = readArray(context, HABITS_KEY);
        for (int i = 0; i < habits.length(); i++) {
            JSONObject habit = habits.optJSONObject(i);
            if (habit == null || !habitId.equals(habit.optString("id"))) continue;
            JSONArray storedDays = habit.optJSONArray("scheduleDays");
            List<Integer> days = new ArrayList<>();
            if (storedDays != null) {
                for (int j = 0; j < storedDays.length(); j++) {
                    int value = storedDays.optInt(j, -1);
                    if (value >= 1 && value <= 7 && !days.contains(value)) days.add(value);
                }
            }
            if (active && !days.contains(day)) days.add(day);
            if (!active) days.remove(Integer.valueOf(day));
            if (days.isEmpty()) return false;
            try {
                habit.put("scheduleDays", toJsonDays(days));
                habit.put("updatedAt", System.currentTimeMillis());
                writeArray(context, HABITS_KEY, habits);
                return true;
            } catch (JSONException error) {
                return false;
            }
        }
        return false;
    }

    static synchronized boolean archiveHabit(Context context, String habitId) {
        if (habitId == null) return false;
        ensureMigrated(context);
        JSONArray habits = readArray(context, HABITS_KEY);
        for (int i = 0; i < habits.length(); i++) {
            JSONObject habit = habits.optJSONObject(i);
            if (habit == null || !habitId.equals(habit.optString("id"))) continue;
            try {
                habit.put("archived", true);
                habit.put("updatedAt", System.currentTimeMillis());
                writeArray(context, HABITS_KEY, habits);
                return true;
            } catch (JSONException error) {
                return false;
            }
        }
        return false;
    }

    private static Map<String, JSONObject> getTodayEntries(Context context, String date) {
        JSONArray entries = readArray(context, ENTRIES_KEY);
        Map<String, JSONObject> result = new HashMap<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null && date.equals(entry.optString("date"))) {
                result.put(entry.optString("habitId"), entry);
            }
        }
        return result;
    }

    private static void writeCompletion(Context context, HabitRow habit, boolean completed, int value) {
        JSONArray entries = readArray(context, ENTRIES_KEY);
        JSONArray retained = new JSONArray();
        String today = today();
        JSONObject previous = null;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;
            if (habit.id.equals(entry.optString("habitId")) && today.equals(entry.optString("date"))) {
                previous = entry;
            } else {
                retained.put(entry);
            }
        }
        try {
            JSONObject entry = previous == null ? new JSONObject() : new JSONObject(previous.toString());
            entry.put("habitId", habit.id);
            entry.put("date", today);
            entry.put("completed", completed);
            entry.put("completedAt", completed
                    ? new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date())
                    : JSONObject.NULL);
            entry.put("currentValue", value);
            entry.put("updatedAt", System.currentTimeMillis());
            retained.put(entry);
            writeArray(context, ENTRIES_KEY, retained);
        } catch (JSONException ignored) {
        }
    }

    static void ensureMigrated(Context context) {
        SharedPreferences prefs = preferences(context);
        LedgerDatabase database = LedgerDatabase.get(context);
        if (database.records().find("_meta", "preferencesMigrated") != null) return;
        if (prefs.contains(HABITS_KEY)) {
            try {
                migrateArrays(context, new JSONArray(prefs.getString(HABITS_KEY, "[]")),
                        new JSONArray(prefs.getString(ENTRIES_KEY, "[]")));
                return;
            } catch (JSONException error) { throw new IllegalStateException("Could not migrate saved habits", error); }
        }
        JSONArray habits = new JSONArray();
        JSONArray entries = new JSONArray();
        String raw = prefs.getString(LEGACY_SNAPSHOT_KEY, "{}");
        try {
            JSONObject snapshot = new JSONObject(raw);
            JSONArray oldHabits = snapshot.optJSONArray("habits");
            if (oldHabits != null) habits = oldHabits;
            JSONArray oldEntries = snapshot.optJSONArray("entries");
            if (oldEntries != null && snapshot.has("date")) {
                String oldDate = snapshot.optString("date");
                for (int i = 0; i < oldEntries.length(); i++) {
                    JSONObject oldEntry = oldEntries.optJSONObject(i);
                    if (oldEntry == null) continue;
                    JSONObject entry = new JSONObject();
                    entry.put("habitId", oldEntry.optString("habitId"));
                    entry.put("date", oldDate);
                    entry.put("completed", oldEntry.optBoolean("completed"));
                    entries.put(entry);
                }
            }
            entries = applyLegacyActions(prefs.getString(LEGACY_ACTIONS_KEY, "[]"), entries);
        } catch (JSONException ignored) {
        }
        migrateArrays(context, habits, entries);
    }

    private static void migrateArrays(Context context, JSONArray habits, JSONArray entries) {
        LedgerDatabase database = LedgerDatabase.get(context);
        database.runInTransaction(() -> {
            LedgerRepository.replace(context, "habits", habits);
            LedgerRepository.replace(context, "entries", entries);
            if (!WidgetTheme.MATCH_LEDGER.equals(WidgetTheme.selection(context))) {
                JSONObject setting = new JSONObject();
                try {
                    setting.put("key", "activeThemeId").put("value", WidgetTheme.get(context).id)
                            .put("updatedAt", System.currentTimeMillis());
                } catch (JSONException error) { throw new IllegalStateException(error); }
                database.records().put(new LedgerRecord("settings", "activeThemeId", setting.toString()));
            }
            database.records().put(new LedgerRecord("_meta", "preferencesMigrated", "true"));
        });
    }

    private static JSONArray applyLegacyActions(String raw, JSONArray entries) throws JSONException {
        JSONArray actions = new JSONArray(raw);
        for (int i = 0; i < actions.length(); i++) {
            JSONObject action = actions.optJSONObject(i);
            if (action == null || !today().equals(action.optString("date"))) continue;
            String habitId = action.optString("habitId");
            JSONArray retained = new JSONArray();
            for (int j = 0; j < entries.length(); j++) {
                JSONObject entry = entries.optJSONObject(j);
                if (entry != null && !(habitId.equals(entry.optString("habitId"))
                        && today().equals(entry.optString("date")))) retained.put(entry);
            }
            JSONObject entry = new JSONObject();
            entry.put("habitId", habitId);
            entry.put("date", today());
            entry.put("completed", action.optBoolean("completed"));
            retained.put(entry);
            entries = retained;
        }
        return entries;
    }

    private static JSONArray readArray(Context context, String key) {
        ensureMigrated(context);
        return LedgerRepository.read(context, HABITS_KEY.equals(key) ? "habits" : "entries");
    }

    private static void writeArray(Context context, String key, JSONArray value) {
        LedgerRepository.replace(context, HABITS_KEY.equals(key) ? "habits" : "entries", value);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean isScheduled(JSONArray days, int day) {
        if (days == null) return false;
        for (int i = 0; i < days.length(); i++) if (days.optInt(i) == day) return true;
        return false;
    }

    private static JSONArray toJsonDays(List<Integer> values) {
        List<Integer> ordered = new ArrayList<>();
        for (Integer value : values) {
            if (value != null && value >= 1 && value <= 7 && !ordered.contains(value)) {
                ordered.add(value);
            }
        }
        Collections.sort(ordered);
        JSONArray result = new JSONArray();
        for (Integer value : ordered) result.put(value);
        return result;
    }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

}
