package app.ledger.twa;

import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.List;

public class TodayHabitsWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new HabitsFactory();
    }

    private final class HabitsFactory implements RemoteViewsFactory {
        private List<TodayHabitsWidgetStore.HabitRow> habits;
        private WidgetTheme.Palette theme;

        @Override public void onCreate() {
            // Service creation runs on the main thread. Android loads rows through
            // onDataSetChanged on the binder worker before reading the collection.
            theme = WidgetTheme.get(TodayHabitsWidgetService.this);
            habits = java.util.Collections.emptyList();
        }
        @Override public void onDataSetChanged() { load(); }
        @Override public void onDestroy() { habits = null; }
        @Override public int getCount() { return habits == null ? 0 : habits.size(); }
        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return WidgetTheme.all(TodayHabitsWidgetService.this).size(); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return false; }

        @Override
        public RemoteViews getViewAt(int position) {
            if (habits == null || position < 0 || position >= habits.size()) return null;
            TodayHabitsWidgetStore.HabitRow habit = habits.get(position);
            RemoteViews row = new RemoteViews(getPackageName(),
                    theme.layout(TodayHabitsWidgetService.this, "widget_today_habit_row"));
            row.setTextViewText(R.id.widget_habit_title, habit.title);
            row.setImageViewResource(R.id.widget_habit_check,
                    habit.completed ? theme.drawable(TodayHabitsWidgetService.this, "widget_check_icon")
                            : android.R.color.transparent);
            row.setInt(R.id.widget_habit_check, "setBackgroundResource",
                    theme.drawable(TodayHabitsWidgetService.this,
                            habit.completed ? "widget_check_done" : "widget_check_open"));

            row.setTextViewText(R.id.widget_habit_description, habit.description);
            row.setViewVisibility(R.id.widget_habit_description,
                    habit.description.isEmpty() ? View.GONE : View.VISIBLE);
            row.setContentDescription(R.id.widget_habit_toggle, getString(habit.completed
                    ? R.string.widget_undo_habit : R.string.widget_complete_habit, habit.title));
            row.setOnClickFillInIntent(R.id.widget_habit_toggle,
                    actionIntent(habit.id, TodayHabitsWidgetProvider.OP_TOGGLE));

            row.setViewVisibility(R.id.widget_numeric_stepper,
                    habit.targetValue > 0 ? View.VISIBLE : View.GONE);
            row.setTextViewText(R.id.widget_numeric_value, getString(R.string.widget_numeric_format,
                    habit.currentValue, habit.targetValue, habit.unit).trim());
            row.setContentDescription(R.id.widget_decrease,
                    getString(R.string.widget_decrease_habit, habit.title));
            row.setContentDescription(R.id.widget_increase,
                    getString(R.string.widget_increase_habit, habit.title));
            row.setBoolean(R.id.widget_decrease, "setEnabled", habit.currentValue > 0);
            row.setBoolean(R.id.widget_increase, "setEnabled",
                    habit.currentValue < Math.min(Integer.MAX_VALUE, (long) habit.targetValue * 2));
            row.setOnClickFillInIntent(R.id.widget_decrease,
                    actionIntent(habit.id, TodayHabitsWidgetProvider.OP_DECREASE));
            row.setOnClickFillInIntent(R.id.widget_increase,
                    actionIntent(habit.id, TodayHabitsWidgetProvider.OP_INCREASE));
            return row;
        }

        private Intent actionIntent(String habitId, String operation) {
            Intent intent = new Intent();
            intent.putExtra(TodayHabitsWidgetProvider.EXTRA_HABIT_ID, habitId);
            intent.putExtra(TodayHabitsWidgetProvider.EXTRA_DATE, TodayHabitsWidgetStore.today());
            intent.putExtra(TodayHabitsWidgetProvider.EXTRA_OPERATION, operation);
            return intent;
        }

        private void load() {
            theme = WidgetTheme.get(TodayHabitsWidgetService.this);
            habits = TodayHabitsWidgetStore.getTodayHabits(TodayHabitsWidgetService.this);
        }
    }
}
