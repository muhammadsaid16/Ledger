package app.ledger.twa;

import android.app.Activity;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Native Android habit manager. Its local data is shared directly with the home-screen widget. */
public class NativeHabitsActivity extends Activity {
    private static final int REQUEST_IMPORT_BACKUP = 41;

    private EditText habitInput;
    private LinearLayout habitList;
    private TextView emptyState;
    private TextView progress;
    private TextView syncStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(246, 248, 246));
        getWindow().setNavigationBarColor(Color.rgb(246, 248, 246));
        setContentView(R.layout.activity_native_habits);

        habitInput = findViewById(R.id.native_habit_input);
        habitList = findViewById(R.id.native_habit_list);
        emptyState = findViewById(R.id.native_empty);
        progress = findViewById(R.id.native_progress);
        syncStatus = findViewById(R.id.native_sync_status);

        Button addButton = findViewById(R.id.native_add_button);
        addButton.setOnClickListener(view -> addHabit());
        habitInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addHabit();
                return true;
            }
            return false;
        });

        findViewById(R.id.native_import_button).setOnClickListener(view -> openBackupPicker());
        findViewById(R.id.native_open_ledger).setOnClickListener(view -> openFullLedger());
        renderHabits();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (habitList != null) renderHabits();
    }

    private void addHabit() {
        String title = habitInput.getText().toString();
        if (!TodayHabitsWidgetStore.addHabit(this, title)) {
            habitInput.setError(getString(R.string.native_add_error));
            return;
        }
        habitInput.setText("");
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(habitInput.getWindowToken(), 0);
        renderHabits();
        refreshWidget();
    }

    private void renderHabits() {
        if (habitList == null) return;
        habitList.removeAllViews();
        List<TodayHabitsWidgetStore.HabitRow> habits = TodayHabitsWidgetStore.getAllHabits(this);
        long lastSyncAt = TodayHabitsWidgetStore.getLastSyncAt(this);
        syncStatus.setText(lastSyncAt == 0
                ? getString(R.string.native_sync_not_yet)
                : getString(R.string.native_sync_at, DateFormat.getTimeFormat(this)
                        .format(new java.util.Date(lastSyncAt))));
        int due = 0;
        int complete = 0;
        for (TodayHabitsWidgetStore.HabitRow habit : habits) {
            if (habit.scheduledToday) {
                due++;
                if (habit.completed) complete++;
            }
        }
        progress.setText(getString(R.string.native_progress_format, complete, due));
        emptyState.setVisibility(habits.isEmpty() ? View.VISIBLE : View.GONE);

        for (int i = 0; i < habits.size(); i++) {
            TodayHabitsWidgetStore.HabitRow habit = habits.get(i);
            View row = getLayoutInflater().inflate(R.layout.native_habit_row, habitList, false);
            TextView title = row.findViewById(R.id.native_habit_title);
            TextView schedule = row.findViewById(R.id.native_habit_schedule);
            CheckBox check = row.findViewById(R.id.native_habit_check);
            Button delete = row.findViewById(R.id.native_habit_delete);

            title.setText(habit.title);
            schedule.setText(habit.scheduledToday
                    ? R.string.native_due_today
                    : R.string.native_not_scheduled_today);
            schedule.setTextColor(habit.scheduledToday
                    ? getColor(R.color.widget_accent)
                    : getColor(R.color.native_secondary));
            check.setContentDescription(getString(R.string.native_toggle_description, habit.title));
            check.setChecked(habit.completed);
            check.setEnabled(habit.scheduledToday);
            check.setAlpha(habit.scheduledToday ? 1f : 0.5f);
            check.setOnCheckedChangeListener((button, isChecked) -> {
                TodayHabitsWidgetStore.setCompleted(this, habit.id, isChecked);
                renderHabits();
                refreshWidget();
            });

            delete.setContentDescription(getString(R.string.native_delete_description, habit.title));
            delete.setOnClickListener(view -> {
                TodayHabitsWidgetStore.deleteHabit(this, habit.id);
                renderHabits();
                refreshWidget();
            });
            habitList.addView(row);

            if (i < habits.size() - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(getColor(R.color.widget_border));
                habitList.addView(divider, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
            }
        }
        refreshWidget();
    }

    private void openBackupPicker() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("application/json");
        picker.putExtra(Intent.EXTRA_TITLE, getString(R.string.native_import_picker_title));
        startActivityForResult(picker, REQUEST_IMPORT_BACKUP);
    }

    private void openFullLedger() {
        Intent launchIntent = new Intent(
                Intent.ACTION_VIEW, Uri.parse(getString(R.string.launchUrl)));
        launchIntent.setClass(this, LauncherActivity.class);
        try {
            startActivity(launchIntent);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, R.string.native_open_ledger_error, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_IMPORT_BACKUP || resultCode != RESULT_OK
                || data == null || data.getData() == null) return;

        try {
            JSONObject backup = new JSONObject(readText(data.getData()));
            int imported = TodayHabitsWidgetStore.importBackup(this, backup);
            renderHabits();
            refreshWidget();
            Toast.makeText(this, getResources().getQuantityString(
                    R.plurals.native_import_success, imported, imported), Toast.LENGTH_LONG).show();
        } catch (IOException | JSONException error) {
            Toast.makeText(this, R.string.native_import_error, Toast.LENGTH_LONG).show();
        }
    }

    private String readText(Uri uri) throws IOException {
        try (InputStream input = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IOException("Unable to open the selected file.");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private void refreshWidget() {
        TodayHabitsWidgetProvider.refreshAll(getApplicationContext());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
