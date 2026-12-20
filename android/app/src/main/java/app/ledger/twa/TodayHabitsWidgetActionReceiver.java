package app.ledger.twa;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class TodayHabitsWidgetActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!TodayHabitsWidgetProvider.ACTION_TOGGLE.equals(intent.getAction())) return;
        final PendingResult pending = goAsync();
        LedgerRepository.IO.execute(() -> {
            boolean soundOwnsFinish = false;
            try {
                String habitId = intent.getStringExtra(TodayHabitsWidgetProvider.EXTRA_HABIT_ID);
                String date = intent.getStringExtra(TodayHabitsWidgetProvider.EXTRA_DATE);
                String operation = intent.getStringExtra(TodayHabitsWidgetProvider.EXTRA_OPERATION);
                TodayHabitsWidgetStore.Change change;
                if (TodayHabitsWidgetProvider.OP_INCREASE.equals(operation)) {
                    change = TodayHabitsWidgetStore.stepValue(context, habitId, date, 1);
                } else if (TodayHabitsWidgetProvider.OP_DECREASE.equals(operation)) {
                    change = TodayHabitsWidgetStore.stepValue(context, habitId, date, -1);
                } else if (operation == null || TodayHabitsWidgetProvider.OP_TOGGLE.equals(operation)) {
                    if (intent.hasExtra(TodayHabitsWidgetProvider.EXTRA_COMPLETED)) {
                        change = TodayHabitsWidgetStore.setCompleted(context, habitId, date,
                                intent.getBooleanExtra(TodayHabitsWidgetProvider.EXTRA_COMPLETED, false));
                    } else {
                        // Pending intents from widgets placed before the upgrade.
                        change = TodayHabitsWidgetStore.toggle(context, habitId, date);
                    }
                } else {
                    return;
                }
                TodayHabitsWidgetProvider.refreshNow(context);
                if (change != TodayHabitsWidgetStore.Change.NONE) {
                    // Keep the broadcast alive for this short sound, including a
                    // cold start with no activity or webview running.
                    soundOwnsFinish = true;
                    WidgetSound.play(context, change == TodayHabitsWidgetStore.Change.COMPLETED, pending::finish);
                }
            } finally {
                if (!soundOwnsFinish) pending.finish();
            }
        });
    }
}
