package app.ledger.twa;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

/** Theme picker opened directly from the home-screen widget. */
public class WidgetThemeActivity extends Activity {
    private ScrollView scroll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        render(0);
    }

    private void render(int scrollY) {
        WidgetTheme.Palette current = WidgetTheme.get(this);
        setTheme(current.activityStyle(this));
        getWindow().setStatusBarColor(current.color("canvas"));
        getWindow().setNavigationBarColor(current.color("canvas"));
        int flags = current.isLight()
                ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0;
        getWindow().getDecorView().setSystemUiVisibility(flags);

        scroll = new ScrollView(this);
        scroll.setBackgroundColor(current.color("canvas"));
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(24), dp(22), dp(32));
        scroll.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(getString(R.string.widget_theme_title), 24, current.color("text"), true);
        header.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button done = new Button(this);
        done.setText(R.string.widget_theme_done);
        done.setAllCaps(false);
        done.setTextSize(14);
        done.setTextColor(current.color("on-gold"));
        done.setBackground(background(current.color("gold"), current.color("gold"), 8));
        done.setPadding(dp(16), 0, dp(16), 0);
        done.setOnClickListener(view -> finish());
        header.addView(done, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)));
        content.addView(header);
        TextView subtitle = text(getString(R.string.widget_theme_subtitle), 14, current.color("muted"), false);
        LinearLayout.LayoutParams subtitleParams = fill();
        subtitleParams.topMargin = dp(12);
        subtitleParams.bottomMargin = dp(24);
        content.addView(subtitle, subtitleParams);

        addChoice(content, WidgetTheme.MATCH_LEDGER, getString(R.string.widget_theme_match),
                getString(R.string.widget_theme_match_description), null, current);
        for (WidgetTheme.Palette palette : WidgetTheme.all(this)) {
            addChoice(content, palette.id, palette.name, categoryLabel(palette), palette, current);
        }
        scroll.post(() -> scroll.scrollTo(0, scrollY));
    }

    private void addChoice(LinearLayout parent, String id, String name, String description,
            WidgetTheme.Palette swatch, WidgetTheme.Palette current) {
        boolean selected = id.equals(WidgetTheme.selection(this));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setMinimumHeight(dp(76));
        row.setBackground(background(current.color("s1"),
                current.color(selected ? "gold" : "line"), 12));
        row.setSelected(selected);
        row.setFocusable(true);
        TypedValue feedback = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, feedback, true);
        row.setForeground(getDrawable(feedback.resourceId));
        row.setContentDescription(getString(selected
                ? R.string.widget_theme_selected : R.string.widget_theme_select, name));

        RadioButton radio = new RadioButton(this);
        radio.setChecked(selected);
        radio.setButtonTintList(ColorStateList.valueOf(current.color(selected ? "gold" : "muted")));
        radio.setClickable(false);
        radio.setFocusable(false);
        radio.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(radio, new LinearLayout.LayoutParams(dp(40), dp(48)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        labels.addView(text(name, 15, current.color("text"), true));
        TextView helper = text(description, 12, current.color("muted"), false);
        LinearLayout.LayoutParams helperParams = fill();
        helperParams.topMargin = dp(4);
        labels.addView(helper, helperParams);
        row.addView(labels, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (swatch != null) {
            LinearLayout colors = new LinearLayout(this);
            colors.setGravity(Gravity.CENTER_VERTICAL);
            for (String token : new String[]{"canvas", "gold", "s1"}) {
                View chip = new View(this);
                chip.setBackground(background(swatch.color(token), current.color("line"), 20));
                chip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(16), dp(16));
                params.setMarginStart(dp(4));
                colors.addView(chip, params);
            }
            LinearLayout.LayoutParams colorParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            colorParams.setMarginStart(dp(8));
            row.addView(colors, colorParams);
        }

        row.setOnClickListener(view -> {
            int position = scroll.getScrollY();
            WidgetTheme.select(this, id);
            TodayHabitsWidgetProvider.refreshAll(this);
            render(position);
        });
        LinearLayout.LayoutParams params = fill();
        params.bottomMargin = dp(12);
        parent.addView(row, params);
    }

    private String categoryLabel(WidgetTheme.Palette palette) {
        if (palette.isLight()) return getString(R.string.widget_theme_light);
        if ("oled".equals(palette.category)) return getString(R.string.widget_theme_oled);
        if ("colorful".equals(palette.category)) return getString(R.string.widget_theme_colorful);
        return getString(R.string.widget_theme_dark);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private GradientDrawable background(int color, int border, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), border);
        return drawable;
    }

    private LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
