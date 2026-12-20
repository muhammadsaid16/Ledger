package app.ledger.twa;

import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Snapshot adapter for Android 7–11; Android 12+ receives collections directly. */
public class TodayHabitsWidgetService extends RemoteViewsService {
    static final String EXTRA_ROWS = "widget_snapshot_rows";
    static final String EXTRA_VIEW_TYPES = "widget_snapshot_view_types";

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        ArrayList<RemoteViews> rows = intent.getParcelableArrayListExtra(EXTRA_ROWS);
        return new HabitsFactory(rows == null ? Collections.emptyList() : rows,
                intent.getIntExtra(EXTRA_VIEW_TYPES, 1));
    }

    private static final class HabitsFactory implements RemoteViewsFactory {
        private final List<RemoteViews> rows;
        private final int viewTypeCount;

        HabitsFactory(List<RemoteViews> rows, int viewTypeCount) {
            this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
            this.viewTypeCount = Math.max(1, viewTypeCount);
        }

        // The adapter intent carries the exact rows used for the summary. No
        // main-thread database access or later reload can mix saved revisions.
        @Override public void onCreate() {}
        @Override public void onDataSetChanged() {}
        @Override public void onDestroy() {}
        @Override public int getCount() { return rows.size(); }
        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return viewTypeCount; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return false; }

        @Override
        public RemoteViews getViewAt(int position) {
            return position < 0 || position >= rows.size() ? null : rows.get(position);
        }
    }
}
