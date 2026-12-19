package app.ledger.twa;

import android.content.Intent;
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

        @Override public void onCreate() { load(); }
        @Override public void onDataSetChanged() { load(); }
        @Override public void onDestroy() { habits = null; }
        @Override public int getCount() { return habits == null ? 0 : habits.size(); }
        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return false; }

        @Override
        public RemoteViews getViewAt(int position) {
            if (habits == null || position < 0 || position >= habits.size()) return null;
            TodayHabitsWidgetStore.HabitRow habit = habits.get(position);
            RemoteViews row = new RemoteViews(getPackageName(), R.layout.widget_today_habit_row);
            row.setTextViewText(R.id.widget_habit_title, habit.title);
            row.setTextViewText(R.id.widget_habit_check, habit.completed ? "✓" : "");
            row.setInt(R.id.widget_habit_check, "setBackgroundResource",
                    habit.completed ? R.drawable.widget_check_done : R.drawable.widget_check_open);

            Intent fillIn = new Intent();
            fillIn.putExtra(TodayHabitsWidgetProvider.EXTRA_HABIT_ID, habit.id);
            fillIn.putExtra(TodayHabitsWidgetProvider.EXTRA_DATE, TodayHabitsWidgetStore.today());
            row.setOnClickFillInIntent(R.id.widget_habit_row, fillIn);
            return row;
        }

        private void load() {
            habits = TodayHabitsWidgetStore.getTodayHabits(TodayHabitsWidgetService.this);
        }
    }
}
