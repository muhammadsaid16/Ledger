package app.ledger.twa;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.content.res.Configuration;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.List;

public class TodayHabitsWidgetProvider extends AppWidgetProvider {
    static final String ACTION_TOGGLE = "app.ledger.twa.action.TOGGLE_TODAY_HABIT";
    static final String EXTRA_HABIT_ID = "habit_id";
    static final String EXTRA_DATE = "habit_date";
    static final String EXTRA_OPERATION = "habit_operation";
    static final String EXTRA_COMPLETED = "habit_completed";
    static final String OP_TOGGLE = "toggle";
    static final String OP_INCREASE = "increase";
    static final String OP_DECREASE = "decrease";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        final PendingResult pending = goAsync();
        LedgerRepository.IO.execute(() -> {
            try { for (int widgetId : widgetIds) updateWidget(context, manager, widgetId); }
            finally { pending.finish(); }
        });
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
            int widgetId, Bundle newOptions) {
        final PendingResult pending = goAsync();
        LedgerRepository.IO.execute(() -> {
            try { updateWidget(context, manager, widgetId); }
            finally { pending.finish(); }
        });
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            final PendingResult pending = goAsync();
            LedgerRepository.IO.execute(() -> {
                try { refreshNow(context); }
                finally { pending.finish(); }
            });
        }
    }

    static void refreshAll(Context context) {
        LedgerRepository.IO.execute(() -> refreshNow(context.getApplicationContext()));
    }

    // Called directly by an action already on IO so its broadcast stays alive
    // until both the committed data and the launcher presentation are updated.
    static void refreshNow(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, TodayHabitsWidgetProvider.class));
        for (int widgetId : ids) updateWidget(context, manager, widgetId);
    }

    private static void updateWidget(Context context, AppWidgetManager manager, int widgetId) {
        TodayHabitsWidgetStore.Snapshot snapshot = TodayHabitsWidgetStore.snapshot(context);
        List<TodayHabitsWidgetStore.HabitRow> habits = snapshot.habits;
        int complete = 0;
        for (TodayHabitsWidgetStore.HabitRow habit : habits) if (habit.completed) complete++;

        WidgetTheme.Palette theme = WidgetTheme.get(context);
        RemoteViews views = new RemoteViews(context.getPackageName(),
                theme.layout(context, "widget_today_habits"));
        int percentage = habits.isEmpty() ? 0 : Math.round(100f * complete / habits.size());
        String count = context.getString(R.string.widget_progress_format, complete, habits.size());
        views.setTextViewText(R.id.widget_progress, count);
        views.setTextViewText(R.id.widget_compact_progress, count);
        views.setTextViewText(R.id.widget_percentage,
                context.getString(R.string.widget_percentage_format, percentage));
        views.setProgressBar(R.id.widget_progress_bar, 100, percentage, false);
        views.setContentDescription(R.id.widget_day_progress,
                context.getString(R.string.widget_progress_description, complete, habits.size(), percentage));
        views.setTextViewText(R.id.widget_date, snapshot.displayDate);
        Bundle options = manager.getAppWidgetOptions(widgetId);
        boolean landscape = context.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        int height = options.getInt(landscape ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        boolean compact = height > 0 && height < 300;
        views.setViewVisibility(R.id.widget_today_label, compact ? View.GONE : View.VISIBLE);
        views.setViewVisibility(R.id.widget_date,
                height > 0 && height < 240 ? View.GONE : View.VISIBLE);
        views.setViewVisibility(R.id.widget_day_progress, compact ? View.GONE : View.VISIBLE);
        views.setViewVisibility(R.id.widget_compact_progress, compact ? View.VISIBLE : View.GONE);
        views.setTextViewText(R.id.widget_empty, context.getString(
                snapshot.hasHabits
                        ? R.string.widget_empty_today
                        : R.string.widget_empty_not_loaded));

        ArrayList<RemoteViews> rows = new ArrayList<>();
        for (TodayHabitsWidgetStore.HabitRow habit : habits) {
            rows.add(TodayHabitsWidgetRows.render(context, theme, habit, snapshot.date));
        }
        int viewTypeCount = WidgetTheme.all(context).size();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Deliver the count, progress, and every row in one launcher update.
            // There is no separate asynchronous factory cache to invalidate.
            RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder()
                    .setHasStableIds(false).setViewTypeCount(viewTypeCount);
            for (int index = 0; index < rows.size(); index++) items.addItem(index, rows.get(index));
            views.setRemoteAdapter(R.id.widget_habit_list, items.build());
        } else {
            Intent serviceIntent = new Intent(context, TodayHabitsWidgetService.class);
            // Android compares adapter intents without extras. Give each saved
            // revision its own identity, including the date and selected palette.
            serviceIntent.setData(new Uri.Builder().scheme("todayhabits").authority("snapshot")
                    .appendPath(Integer.toString(widgetId)).appendPath(theme.id)
                    .appendPath(snapshot.date).appendPath(Long.toString(snapshot.revision)).build());
            serviceIntent.putParcelableArrayListExtra(TodayHabitsWidgetService.EXTRA_ROWS, rows);
            serviceIntent.putExtra(TodayHabitsWidgetService.EXTRA_VIEW_TYPES, viewTypeCount);
            views.setRemoteAdapter(R.id.widget_habit_list, serviceIntent);
        }
        views.setEmptyView(R.id.widget_habit_list, R.id.widget_empty);

        Intent toggleIntent = new Intent(context, TodayHabitsWidgetActionReceiver.class);
        toggleIntent.setAction(ACTION_TOGGLE);
        toggleIntent.setData(Uri.parse("todayhabits://action/" + widgetId));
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

        Intent themeIntent = new Intent(context, WidgetThemeActivity.class);
        PendingIntent openTheme = PendingIntent.getActivity(context, widgetId, themeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_theme_button, openTheme);

        manager.updateAppWidget(widgetId, views);
    }

    private static int mutableFlag() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0;
    }
}
