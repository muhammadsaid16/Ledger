package app.ledger.twa;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class TodayHabitsWidgetActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!TodayHabitsWidgetProvider.ACTION_TOGGLE.equals(intent.getAction())) return;
        boolean changed = TodayHabitsWidgetStore.toggle(
                context,
                intent.getStringExtra(TodayHabitsWidgetProvider.EXTRA_HABIT_ID),
                intent.getStringExtra(TodayHabitsWidgetProvider.EXTRA_DATE));
        TodayHabitsWidgetProvider.refreshAll(context);
        if (changed) TodayHabitsTwaBridge.sendPendingActions(context);
    }
}
