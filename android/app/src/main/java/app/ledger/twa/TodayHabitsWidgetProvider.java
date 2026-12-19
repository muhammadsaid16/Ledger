package app.ledger.twa;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.RemoteViews;

import java.util.List;

public class TodayHabitsWidgetProvider extends AppWidgetProvider {
    static final String ACTION_TOGGLE = "app.ledger.twa.action.TOGGLE_TODAY_HABIT";
    static final String EXTRA_HABIT_ID = "habit_id";
    static final String EXTRA_DATE = "habit_date";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        for (int widgetId : widgetIds) updateWidget(context, manager, widgetId);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            refreshAll(context);
        }
    }

    static void refreshAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, TodayHabitsWidgetProvider.class));
        for (int widgetId : ids) updateWidget(context, manager, widgetId);
    }

    private static void updateWidget(Context context, AppWidgetManager manager, int widgetId) {
        List<TodayHabitsWidgetStore.HabitRow> habits = TodayHabitsWidgetStore.getTodayHabits(context);
        int complete = 0;
        for (TodayHabitsWidgetStore.HabitRow habit : habits) if (habit.completed) complete++;

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_today_habits);
        views.setTextViewText(R.id.widget_progress, context.getString(
                R.string.widget_progress_format, complete, habits.size()));
        views.setTextViewText(R.id.widget_empty, context.getString(
                TodayHabitsWidgetStore.hasHabits(context)
                        ? R.string.widget_empty_today
                        : R.string.widget_empty_not_loaded));

        Intent serviceIntent = new Intent(context, TodayHabitsWidgetService.class);
        serviceIntent.setData(Uri.parse("todayhabits://widget/" + widgetId));
        views.setRemoteAdapter(R.id.widget_habit_list, serviceIntent);
        views.setEmptyView(R.id.widget_habit_list, R.id.widget_empty);

        Intent toggleIntent = new Intent(context, TodayHabitsWidgetActionReceiver.class);
        toggleIntent.setAction(ACTION_TOGGLE);
        PendingIntent toggleTemplate = PendingIntent.getBroadcast(
                context,
                widgetId,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | mutableFlag());
        views.setPendingIntentTemplate(R.id.widget_habit_list, toggleTemplate);

        Intent openIntent = new Intent(context, NativeHabitsActivity.class);
        PendingIntent openApp = PendingIntent.getActivity(
                context,
                widgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_open_app, openApp);

        manager.updateAppWidget(widgetId, views);
        manager.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_habit_list);
    }

    private static int mutableFlag() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0;
    }
}
