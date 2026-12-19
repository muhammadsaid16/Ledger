package app.ledger.twa;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/** Native habit manager. Its local data is shared directly with the home-screen widget. */
public class NativeHabitsActivity extends Activity {
    private static final String[] DAY_SHORT = {"M", "T", "W", "T", "F", "S", "S"};
    private static final String[] DAY_NAMES = {
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
    };

    private LinearLayout habitList;
    private TextView emptyState;
    private TextView syncStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(getColor(R.color.native_canvas));
        getWindow().setNavigationBarColor(getColor(R.color.native_canvas));
        setContentView(R.layout.activity_native_habits);

        habitList = findViewById(R.id.native_habit_list);
        emptyState = findViewById(R.id.native_empty);
        syncStatus = findViewById(R.id.native_sync_status);

        findViewById(R.id.native_add_button).setOnClickListener(view -> showHabitDialog(null));
        findViewById(R.id.native_open_ledger).setOnClickListener(view -> openFullLedger());
        findViewById(R.id.native_widget_theme).setOnClickListener(view ->
                startActivity(new Intent(this, WidgetThemeActivity.class)));
        renderHabits();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (habitList != null) renderHabits();
    }

    private void renderHabits() {
        if (habitList == null) return;
        habitList.removeAllViews();
        List<TodayHabitsWidgetStore.HabitRow> habits =
                TodayHabitsWidgetStore.getAllHabits(this);
        long lastSyncAt = TodayHabitsWidgetStore.getLastSyncAt(this);
        syncStatus.setText(lastSyncAt == 0
                ? getString(R.string.native_sync_not_yet)
                : getString(R.string.native_sync_at, DateFormat.getTimeFormat(this)
                        .format(new Date(lastSyncAt))));
        emptyState.setVisibility(habits.isEmpty() ? View.VISIBLE : View.GONE);

        for (TodayHabitsWidgetStore.HabitRow habit : habits) {
            View row = getLayoutInflater().inflate(R.layout.native_habit_row, habitList, false);
            TextView title = row.findViewById(R.id.native_habit_title);
            TextView description = row.findViewById(R.id.native_habit_description);
            TextView target = row.findViewById(R.id.native_habit_target);
            TextView schedule = row.findViewById(R.id.native_habit_schedule);
            LinearLayout days = row.findViewById(R.id.native_habit_days);
            ImageButton edit = row.findViewById(R.id.native_habit_edit);
            ImageButton archive = row.findViewById(R.id.native_habit_delete);

            title.setText(habit.title);
            if (habit.description.isEmpty()) {
                description.setVisibility(View.GONE);
            } else {
                description.setText(habit.description);
                description.setVisibility(View.VISIBLE);
            }
            if (habit.targetValue > 0) {
                String badge = habit.targetValue + (habit.unit.isEmpty() ? "" : " " + habit.unit);
                target.setText(badge);
                target.setVisibility(View.VISIBLE);
            } else {
                target.setVisibility(View.GONE);
            }
            schedule.setText(scheduleSummary(habit.scheduleDays));
            addScheduleToggles(days, habit);

            edit.setContentDescription(getString(R.string.native_edit_description, habit.title));
            edit.setOnClickListener(view -> showHabitDialog(habit));
            archive.setContentDescription(getString(R.string.native_archive_description, habit.title));
            archive.setOnClickListener(view -> confirmArchive(habit));
            habitList.addView(row);
        }
        refreshWidget();
    }

    private void addScheduleToggles(LinearLayout container,
            TodayHabitsWidgetStore.HabitRow habit) {
        container.removeAllViews();
        for (int index = 0; index < DAY_SHORT.length; index++) {
            int day = index + 1;
            ToggleButton toggle = new ToggleButton(this);
            toggle.setTextOn(DAY_SHORT[index]);
            toggle.setTextOff(DAY_SHORT[index]);
            toggle.setText(DAY_SHORT[index]);
            toggle.setTextSize(11);
            toggle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            toggle.setTextColor(getColor(habit.scheduleDays.contains(day)
                    ? R.color.native_on_accent : R.color.native_muted));
            toggle.setPadding(0, 0, 0, 0);
            toggle.setMinWidth(0);
            toggle.setMinimumWidth(0);
            toggle.setMinHeight(0);
            toggle.setMinimumHeight(0);
            toggle.setBackgroundResource(habit.scheduleDays.contains(day)
                    ? R.drawable.native_day_selected : R.drawable.native_day_unselected);
            toggle.setChecked(habit.scheduleDays.contains(day));
            toggle.setContentDescription(getString(R.string.native_schedule_day_description,
                    DAY_NAMES[index]));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(44));
            if (index < DAY_SHORT.length - 1) params.setMarginEnd(dp(4));
            container.addView(toggle, params);

            bindScheduleToggle(toggle, habit, day);
        }
    }

    private void bindScheduleToggle(ToggleButton toggle,
            TodayHabitsWidgetStore.HabitRow habit, int day) {
        toggle.setOnCheckedChangeListener((button, checked) ->
                handleScheduleToggle(toggle, habit, day, checked));
    }

    private void handleScheduleToggle(ToggleButton toggle,
            TodayHabitsWidgetStore.HabitRow habit, int day, boolean checked) {
        if (!checked && habit.scheduleDays.size() <= 1) {
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(true);
            applyDayStyle(toggle, true);
            bindScheduleToggle(toggle, habit, day);
            Toast.makeText(this, R.string.native_schedule_one_day, Toast.LENGTH_SHORT).show();
            return;
        }
        changeScheduleDay(habit, day, checked, toggle);
    }

    private void changeScheduleDay(TodayHabitsWidgetStore.HabitRow habit, int day,
            boolean selected, ToggleButton button) {
        boolean saved = TodayHabitsWidgetStore.setScheduleDay(this, habit.id, day, selected);
        if (!saved) return;
        button.setBackgroundResource(selected
                ? R.drawable.native_day_selected : R.drawable.native_day_unselected);
        button.setTextColor(getColor(selected ? R.color.native_on_accent : R.color.native_muted));
        refreshWidget();
        renderHabits();
    }

    private void showHabitDialog(TodayHabitsWidgetStore.HabitRow existing) {
        boolean editing = existing != null;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);

        addFieldLabel(form, getString(R.string.native_habit_title_label));
        EditText title = createTextField(getString(R.string.native_habit_title_hint),
                existing == null ? "" : existing.title,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form.addView(title, fieldLayoutParams());

        addFieldLabel(form, getString(R.string.native_habit_description_label));
        EditText description = createTextField(getString(R.string.native_habit_description_hint),
                existing == null ? "" : existing.description,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form.addView(description, fieldLayoutParams());

        LinearLayout numericCard = new LinearLayout(this);
        numericCard.setOrientation(LinearLayout.VERTICAL);
        numericCard.setPadding(dp(12), dp(8), dp(12), dp(10));
        numericCard.setBackgroundResource(R.drawable.native_numeric_card_background);
        LinearLayout.LayoutParams numericParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        numericParams.topMargin = dp(16);
        form.addView(numericCard, numericParams);

        CheckBox numericGoal = new CheckBox(this);
        numericGoal.setText(R.string.native_numeric_goal);
        numericGoal.setTextColor(getColor(R.color.native_ink));
        numericGoal.setTextSize(13);
        numericGoal.setChecked(existing != null && existing.targetValue > 0);
        numericCard.addView(numericGoal, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));

        LinearLayout targetFields = new LinearLayout(this);
        targetFields.setOrientation(LinearLayout.HORIZONTAL);
        targetFields.setVisibility(numericGoal.isChecked() ? View.VISIBLE : View.GONE);
        numericCard.addView(targetFields, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout targetColumn = new LinearLayout(this);
        targetColumn.setOrientation(LinearLayout.VERTICAL);
        LinearLayout unitColumn = new LinearLayout(this);
        unitColumn.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        half.setMarginEnd(dp(8));
        targetFields.addView(targetColumn, half);
        LinearLayout.LayoutParams otherHalf = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        targetFields.addView(unitColumn, otherHalf);
        addFieldLabel(targetColumn, getString(R.string.native_daily_target_label));
        EditText targetValue = createTextField("10",
                existing != null && existing.targetValue > 0
                        ? String.valueOf(existing.targetValue) : "10",
                InputType.TYPE_CLASS_NUMBER);
        targetColumn.addView(targetValue, fieldLayoutParams());
        addFieldLabel(unitColumn, getString(R.string.native_unit_label));
        EditText unit = createTextField("pages",
                existing != null && !existing.unit.isEmpty() ? existing.unit : "pages",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        unitColumn.addView(unit, fieldLayoutParams());
        numericGoal.setOnCheckedChangeListener((button, checked) ->
                targetFields.setVisibility(checked ? View.VISIBLE : View.GONE));

        addFieldLabel(form, getString(R.string.native_target_days_label));
        HorizontalScrollView dayScroll = new HorizontalScrollView(this);
        dayScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout daySelector = new LinearLayout(this);
        daySelector.setOrientation(LinearLayout.HORIZONTAL);
        dayScroll.addView(daySelector, new HorizontalScrollView.LayoutParams(
                HorizontalScrollView.LayoutParams.WRAP_CONTENT,
                HorizontalScrollView.LayoutParams.MATCH_PARENT));
        form.addView(dayScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        List<Integer> selectedDays = existing == null
                ? new ArrayList<>(Arrays.asList(1, 2, 3, 4, 5, 6, 7))
                : new ArrayList<>(existing.scheduleDays);
        if (selectedDays.isEmpty()) selectedDays.addAll(Arrays.asList(1, 2, 3, 4, 5, 6, 7));
        addFormDayToggles(daySelector, selectedDays);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setPadding(dp(20), dp(4), dp(20), dp(4));
        scroll.addView(form);
        String dialogTitle = editing
                ? getString(R.string.native_edit_habit_title)
                : getString(R.string.native_create_habit_title);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(dialogTitle)
                .setView(scroll)
                .setNegativeButton(R.string.native_cancel, null)
                .setPositiveButton(editing
                        ? R.string.native_update_habit : R.string.native_save_habit, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            dialog.getWindow().setLayout(
                    Math.min(getResources().getDisplayMetrics().widthPixels - dp(40), dp(440)),
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                String cleanedTitle = title.getText().toString().trim();
                if (cleanedTitle.isEmpty()) {
                    title.setError(getString(R.string.native_add_error));
                    title.requestFocus();
                    return;
                }
                int goal = numericGoal.isChecked() ? parseTarget(targetValue.getText().toString()) : 0;
                if (numericGoal.isChecked() && goal < 1) {
                    targetValue.setError(getString(R.string.native_target_error));
                    targetValue.requestFocus();
                    return;
                }
                boolean saved;
                if (editing) {
                    saved = TodayHabitsWidgetStore.updateHabit(this, existing.id, cleanedTitle,
                            description.getText().toString(), goal, unit.getText().toString(), selectedDays);
                } else {
                    saved = TodayHabitsWidgetStore.addHabit(this, cleanedTitle,
                            description.getText().toString(), goal, unit.getText().toString(), selectedDays);
                }
                if (!saved) {
                    Toast.makeText(this, R.string.native_habit_save_error, Toast.LENGTH_SHORT).show();
                    return;
                }
                hideKeyboard(title);
                dialog.dismiss();
                renderHabits();
                refreshWidget();
            });
        });
        dialog.show();
    }

    private void addFormDayToggles(LinearLayout container, List<Integer> selectedDays) {
        for (int index = 0; index < DAY_SHORT.length; index++) {
            int day = index + 1;
            ToggleButton toggle = new ToggleButton(this);
            toggle.setTextOn(DAY_SHORT[index]);
            toggle.setTextOff(DAY_SHORT[index]);
            toggle.setText(DAY_SHORT[index]);
            toggle.setTextSize(11);
            toggle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            toggle.setPadding(0, 0, 0, 0);
            toggle.setMinWidth(0);
            toggle.setMinimumWidth(0);
            toggle.setMinHeight(0);
            toggle.setMinimumHeight(0);
            toggle.setChecked(selectedDays.contains(day));
            applyDayStyle(toggle, toggle.isChecked());
            toggle.setContentDescription(getString(R.string.native_schedule_day_description,
                    DAY_NAMES[index]));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(44));
            if (index < DAY_SHORT.length - 1) params.setMarginEnd(dp(3));
            container.addView(toggle, params);
            bindFormDayToggle(toggle, selectedDays, day);
        }
    }

    private void bindFormDayToggle(ToggleButton toggle, List<Integer> selectedDays, int day) {
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (!checked && selectedDays.size() <= 1) {
                button.setOnCheckedChangeListener(null);
                button.setChecked(true);
                applyDayStyle((ToggleButton) button, true);
                bindFormDayToggle(toggle, selectedDays, day);
                Toast.makeText(this, R.string.native_schedule_one_day, Toast.LENGTH_SHORT).show();
                return;
            }
            if (checked && !selectedDays.contains(day)) selectedDays.add(day);
            if (!checked) selectedDays.remove(Integer.valueOf(day));
            applyDayStyle((ToggleButton) button, checked);
        });
    }

    private void applyDayStyle(ToggleButton button, boolean selected) {
        button.setBackgroundResource(selected
                ? R.drawable.native_day_selected : R.drawable.native_day_unselected);
        button.setTextColor(getColor(selected ? R.color.native_on_accent : R.color.native_muted));
    }

    private void confirmArchive(TodayHabitsWidgetStore.HabitRow habit) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.native_archive_title)
                .setMessage(getString(R.string.native_archive_message, habit.title))
                .setNegativeButton(R.string.native_cancel, null)
                .setPositiveButton(R.string.native_archive_action, (dialog, which) -> {
                    TodayHabitsWidgetStore.archiveHabit(this, habit.id);
                    renderHabits();
                    refreshWidget();
                })
                .show();
    }

    private String scheduleSummary(List<Integer> days) {
        if (days.size() == 7) return getString(R.string.native_every_day);
        if (days.size() == 5 && !days.contains(6) && !days.contains(7)) {
            return getString(R.string.native_weekdays);
        }
        return getResources().getQuantityString(R.plurals.native_days_per_week,
                days.size(), days.size());
    }

    private TextView addFieldLabel(LinearLayout parent, String text) {
        TextView label = new TextView(this);
        label.setText(text.toUpperCase(java.util.Locale.getDefault()));
        label.setTextColor(getColor(R.color.native_muted));
        label.setTextSize(10);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(14);
        parent.addView(label, params);
        return label;
    }

    private EditText createTextField(String hint, String value, int inputType) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(value);
        input.setHint(hint);
        input.setInputType(inputType);
        input.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        input.setTextColor(getColor(R.color.native_ink));
        input.setHintTextColor(getColor(R.color.native_secondary));
        input.setTextSize(14);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setBackgroundResource(R.drawable.native_input_background);
        return input;
    }

    private LinearLayout.LayoutParams fieldLayoutParams() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
    }

    private int parseTarget(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private void hideKeyboard(View view) {
        InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(view.getWindowToken(), 0);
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

    private void refreshWidget() {
        TodayHabitsWidgetProvider.refreshAll(getApplicationContext());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
