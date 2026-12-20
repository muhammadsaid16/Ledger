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
            try {
                String habitId = intent.getStringExtra(TodayHabitsWidgetProvider.EXTRA_HABIT_ID);
                String date = intent.getStringExtra(TodayHabitsWidgetProvider.EXTRA_DATE);
                String operation = intent.getStringExtra(TodayHabitsWidgetProvider.EXTRA_OPERATION);
                if (TodayHabitsWidgetProvider.OP_INCREASE.equals(operation)) {
                    TodayHabitsWidgetStore.stepValue(context, habitId, date, 1);
                } else if (TodayHabitsWidgetProvider.OP_DECREASE.equals(operation)) {
                    TodayHabitsWidgetStore.stepValue(context, habitId, date, -1);
                } else if (operation == null || TodayHabitsWidgetProvider.OP_TOGGLE.equals(operation)) {
                    if (intent.hasExtra(TodayHabitsWidgetProvider.EXTRA_COMPLETED)) {
                        TodayHabitsWidgetStore.setCompleted(context, habitId, date,
                                intent.getBooleanExtra(TodayHabitsWidgetProvider.EXTRA_COMPLETED, false));
                    } else {
                        // Pending intents from widgets placed before the upgrade.
                        TodayHabitsWidgetStore.toggle(context, habitId, date);
                    }
                } else {
                    return;
                }
                TodayHabitsWidgetProvider.refreshNow(context);
            } finally { pending.finish(); }
        });
    }
}
