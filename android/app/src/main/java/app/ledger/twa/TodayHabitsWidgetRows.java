package app.ledger.twa;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

/** Renders the same immutable rows for modern collections and the legacy service. */
final class TodayHabitsWidgetRows {
    private TodayHabitsWidgetRows() {}

    static RemoteViews render(Context context, WidgetTheme.Palette theme,
            TodayHabitsWidgetStore.HabitRow habit, String date) {
        RemoteViews row = new RemoteViews(context.getPackageName(),
                theme.layout(context, "widget_today_habit_row"));
        row.setTextViewText(R.id.widget_habit_title, habit.title);
        row.setImageViewResource(R.id.widget_habit_check,
                habit.completed ? theme.drawable(context, "widget_check_icon")
                        : android.R.color.transparent);
        row.setInt(R.id.widget_habit_check, "setBackgroundResource", theme.drawable(context,
                habit.completed ? "widget_check_done" : "widget_check_open"));
        row.setTextViewText(R.id.widget_habit_description, habit.description);
        row.setViewVisibility(R.id.widget_habit_description,
                habit.description.isEmpty() ? View.GONE : View.VISIBLE);
        row.setContentDescription(R.id.widget_habit_toggle, context.getString(habit.completed
                ? R.string.widget_undo_habit : R.string.widget_complete_habit, habit.title));
        Intent toggle = actionIntent(habit.id, date, TodayHabitsWidgetProvider.OP_TOGGLE);
        // Repeated taps on an unchanged row express the same desired state.
        toggle.putExtra(TodayHabitsWidgetProvider.EXTRA_COMPLETED, !habit.completed);
        row.setOnClickFillInIntent(R.id.widget_habit_toggle, toggle);

        row.setViewVisibility(R.id.widget_numeric_stepper,
                habit.targetValue > 0 ? View.VISIBLE : View.GONE);
        row.setTextViewText(R.id.widget_numeric_value, context.getString(R.string.widget_numeric_format,
                habit.currentValue, habit.targetValue, habit.unit).trim());
        row.setContentDescription(R.id.widget_decrease,
                context.getString(R.string.widget_decrease_habit, habit.title));
        row.setContentDescription(R.id.widget_increase,
                context.getString(R.string.widget_increase_habit, habit.title));
        row.setBoolean(R.id.widget_decrease, "setEnabled", habit.currentValue > 0);
        row.setBoolean(R.id.widget_increase, "setEnabled",
                habit.currentValue < Math.min(Integer.MAX_VALUE, (long) habit.targetValue * 2));
        row.setOnClickFillInIntent(R.id.widget_decrease,
                actionIntent(habit.id, date, TodayHabitsWidgetProvider.OP_DECREASE));
        row.setOnClickFillInIntent(R.id.widget_increase,
                actionIntent(habit.id, date, TodayHabitsWidgetProvider.OP_INCREASE));
        return row;
    }

    private static Intent actionIntent(String habitId, String date, String operation) {
        Intent intent = new Intent();
        intent.putExtra(TodayHabitsWidgetProvider.EXTRA_HABIT_ID, habitId);
        intent.putExtra(TodayHabitsWidgetProvider.EXTRA_DATE, date);
        intent.putExtra(TodayHabitsWidgetProvider.EXTRA_OPERATION, operation);
        return intent;
    }
}
