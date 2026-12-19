package app.ledger.twa;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Shared Ledger palettes and the widget's persisted appearance choice. */
final class WidgetTheme {
    static final String MATCH_LEDGER = "match-ledger";
    private static final String PREFS = "widget_appearance";
    private static final String SELECTION = "selection";
    private static final String APP_THEME = "app_theme";
    private static List<Palette> palettes;

    static final class Palette {
        final String id;
        final String name;
        final String category;
        private final JSONObject variables;

        Palette(JSONObject source) throws JSONException {
            id = source.getString("id");
            name = source.getString("name");
            category = source.getString("category");
            variables = source.getJSONObject("variables");
        }

        boolean isLight() {
            return "light".equals(category);
        }

        int color(String token) {
            String value = variables.optString("--ob-" + token, "#000000");
            if (!value.startsWith("rgba(")) return Color.parseColor(value);
            String[] components = value.substring(5, value.length() - 1).split(",");
            return Color.argb(Math.round(Float.parseFloat(components[3].trim()) * 255),
                    Integer.parseInt(components[0].trim()), Integer.parseInt(components[1].trim()),
                    Integer.parseInt(components[2].trim()));
        }

        int layout(Context context, String name) {
            return resource(context, "layout", name);
        }

        int drawable(Context context, String name) {
            return resource(context, "drawable", name);
        }

        int activityStyle(Context context) {
            return resource(context, "style", "native_theme");
        }

        private int resource(Context context, String type, String name) {
            int result = context.getResources().getIdentifier(
                    name + "_" + id.replace('-', '_'), type, context.getPackageName());
            if (result == 0) throw new IllegalStateException("Missing widget theme resource: " + id + "/" + name);
            return result;
        }
    }

    private WidgetTheme() {}

    static synchronized List<Palette> all(Context context) {
        if (palettes != null) return palettes;
        try (InputStream input = context.getAssets().open("themes.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            JSONArray source = new JSONArray(new String(output.toByteArray(), StandardCharsets.UTF_8));
            List<Palette> result = new ArrayList<>();
            for (int index = 0; index < source.length(); index++) {
                result.add(new Palette(source.getJSONObject(index)));
            }
            if (result.isEmpty()) throw new JSONException("No widget themes found.");
            palettes = Collections.unmodifiableList(result);
            return palettes;
        } catch (IOException | JSONException error) {
            throw new IllegalStateException("Unable to read Ledger theme palettes.", error);
        }
    }

    static Palette get(Context context) {
        String selection = selection(context);
        String id = MATCH_LEDGER.equals(selection)
                ? preferences(context).getString(APP_THEME, "warm-ivory") : selection;
        Palette result = find(context, id);
        return result == null ? all(context).get(0) : result;
    }

    static String selection(Context context) {
        return preferences(context).getString(SELECTION, MATCH_LEDGER);
    }

    static void select(Context context, String id) {
        if (!MATCH_LEDGER.equals(id) && find(context, id) == null) {
            throw new IllegalArgumentException("Unknown Ledger theme: " + id);
        }
        preferences(context).edit().putString(SELECTION, id).apply();
        if (!MATCH_LEDGER.equals(id)) LedgerRepository.IO.execute(() -> {
            try {
                JSONObject patch = new JSONObject().put("key", "activeThemeId").put("value", id)
                        .put("updatedAt", System.currentTimeMillis());
                JSONObject change = new JSONObject().put("table", "settings").put("key", "activeThemeId").put("patch", patch);
                LedgerRepository.apply(context, java.util.UUID.randomUUID().toString(), new JSONArray().put(change));
            } catch (JSONException error) { throw new IllegalStateException(error); }
        });
    }

    static void syncAppTheme(Context context, String id) {
        if (find(context, id) == null) return;
        rememberAppTheme(context, id);
        if (!MATCH_LEDGER.equals(selection(context))) preferences(context).edit().putString(SELECTION, id).apply();
    }

    static void rememberAppTheme(Context context, String id) {
        if (find(context, id) == null) return;
        if (id.equals(preferences(context).getString(APP_THEME, ""))) return;
        preferences(context).edit().putString(APP_THEME, id).apply();
    }

    private static Palette find(Context context, String id) {
        for (Palette palette : all(context)) if (palette.id.equals(id)) return palette;
        return null;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
