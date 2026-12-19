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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Persistent state shared by the launcher widget and the TWA message bridge. */
final class TodayHabitsWidgetStore {
    private static final String PREFS = "today_habits_widget";
    private static final String SNAPSHOT_KEY = "snapshot";
    private static final String ACTIONS_KEY = "pending_actions";

    static final class HabitRow {
        final String id;
        final String title;
        final boolean completed;

        HabitRow(String id, String title, boolean completed) {
            this.id = id;
            this.title = title;
            this.completed = completed;
        }
    }

    private TodayHabitsWidgetStore() {}

    static boolean hasSnapshot(Context context) {
        return preferences(context).contains(SNAPSHOT_KEY);
    }

    static JSONObject getSnapshot(Context context) {
        String raw = preferences(context).getString(SNAPSHOT_KEY, "{}");
        try {
            return new JSONObject(raw);
        } catch (JSONException ignored) {
            return new JSONObject();
        }
    }

    static void saveSnapshot(Context context, JSONObject snapshot) {
        preferences(context).edit().putString(SNAPSHOT_KEY, snapshot.toString()).commit();
    }

    static List<HabitRow> getTodayHabits(Context context) {
        JSONObject snapshot = getSnapshot(context);
        JSONArray habits = snapshot.optJSONArray("habits");
        JSONArray entries = snapshot.optString("date").equals(today())
                ? snapshot.optJSONArray("entries") : null;
        Map<String, Boolean> completed = new HashMap<>();
        if (entries != null) {
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry != null) completed.put(entry.optString("habitId"), entry.optBoolean("completed"));
            }
        }

        JSONArray pending = getPendingActions(context);
        if (pending != null) {
            String today = today();
            for (int i = 0; i < pending.length(); i++) {
                JSONObject action = pending.optJSONObject(i);
                if (action != null && today.equals(action.optString("date"))) {
                    completed.put(action.optString("habitId"), action.optBoolean("completed"));
                }
            }
        }

        List<HabitRow> rows = new ArrayList<>();
        if (habits == null) return rows;
        int currentDay = dayOfWeek();
        for (int i = 0; i < habits.length(); i++) {
            JSONObject habit = habits.optJSONObject(i);
            if (habit == null || !isScheduled(habit.optJSONArray("scheduleDays"), currentDay)) continue;
            String id = habit.optString("id");
            rows.add(new HabitRow(id, habit.optString("title", "Habit"), Boolean.TRUE.equals(completed.get(id))));
        }
        return rows;
    }

    static boolean toggle(Context context, String habitId, String date) {
        if (!today().equals(date)) return false;
        HabitRow selected = null;
        for (HabitRow row : getTodayHabits(context)) {
            if (row.id.equals(habitId)) {
                selected = row;
                break;
            }
        }
        if (selected == null) return false;

        JSONArray actions = getPendingActions(context);
        if (actions == null) actions = new JSONArray();
        JSONObject action = new JSONObject();
        try {
            action.put("actionId", UUID.randomUUID().toString());
            action.put("habitId", habitId);
            action.put("date", date);
            action.put("completed", !selected.completed);
            action.put("createdAt", System.currentTimeMillis());
            actions.put(action);
            preferences(context).edit().putString(ACTIONS_KEY, actions.toString()).commit();
            return true;
        } catch (JSONException ignored) {
            return false;
        }
    }

    static JSONArray getPendingActions(Context context) {
        String raw = preferences(context).getString(ACTIONS_KEY, "[]");
        try {
            return new JSONArray(raw);
        } catch (JSONException ignored) {
            return new JSONArray();
        }
    }

    static void acknowledgeActions(Context context, JSONArray actionIds) {
        if (actionIds == null || actionIds.length() == 0) return;
        java.util.HashSet<String> acknowledged = new java.util.HashSet<>();
        for (int i = 0; i < actionIds.length(); i++) acknowledged.add(actionIds.optString(i));

        JSONArray current = getPendingActions(context);
        JSONArray remaining = new JSONArray();
        for (int i = 0; i < current.length(); i++) {
            JSONObject action = current.optJSONObject(i);
            if (action != null && !acknowledged.contains(action.optString("actionId"))) remaining.put(action);
        }
        preferences(context).edit().putString(ACTIONS_KEY, remaining.toString()).commit();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean isScheduled(JSONArray days, int day) {
        if (days == null) return false;
        for (int i = 0; i < days.length(); i++) if (days.optInt(i) == day) return true;
        return false;
    }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static int dayOfWeek() {
        int androidDay = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        return androidDay == Calendar.SUNDAY ? 7 : androidDay - 1;
    }
}
