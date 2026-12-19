package app.ledger.twa;

import android.content.Intent;
import android.view.View;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.ActivityCallback;
import androidx.activity.result.ActivityResult;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

@CapacitorPlugin(name = "LedgerData")
public class LedgerDataPlugin extends Plugin {
    private final Runnable changed = () -> LedgerRepository.IO.execute(() -> {
        try { notifyListeners("changed", new JSObject(LedgerRepository.state(getContext()).toString())); }
        catch (Exception error) { android.util.Log.e("LedgerData", "Could not refresh saved data", error); }
    });

    @Override public void load() { LedgerRepository.listeners.add(changed); }
    @Override protected void handleOnDestroy() { LedgerRepository.listeners.remove(changed); }
    @Override protected void handleOnResume() { changed.run(); }
    @Override protected void handleOnNewIntent(Intent intent) {
        if (intent.getData() != null && "habits".equals(intent.getData().getQueryParameter("view"))) {
            notifyListeners("openHabits", new JSObject(), true);
        }
    }

    @PluginMethod public void getState(PluginCall call) {
        LedgerRepository.IO.execute(() -> resolveState(call));
    }

    @PluginMethod public void apply(PluginCall call) {
        LedgerRepository.IO.execute(() -> {
            try {
                LedgerRepository.apply(getContext(), call.getString("operationId"), call.getArray("changes"));
                TodayHabitsWidgetProvider.refreshAll(getContext());
                resolveState(call);
            } catch (Exception error) { call.reject("Could not save Ledger changes", error); }
        });
    }

    @PluginMethod public void setTheme(PluginCall call) {
        String id = call.getString("themeId", "warm-ivory");
        WidgetTheme.syncAppTheme(getContext(), id);
        TodayHabitsWidgetProvider.refreshAll(getContext());
        getActivity().runOnUiThread(() -> {
            WidgetTheme.Palette palette = null;
            for (WidgetTheme.Palette candidate : WidgetTheme.all(getContext())) {
                if (candidate.id.equals(id)) palette = candidate;
            }
            if (palette != null) {
                getActivity().getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(palette.color("canvas")));
                getActivity().getWindow().setStatusBarColor(palette.color("canvas"));
                getActivity().getWindow().setNavigationBarColor(palette.color("canvas"));
                getActivity().getWindow().getDecorView().setSystemUiVisibility(palette.isLight()
                        ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
            }
            call.resolve();
        });
    }

    @PluginMethod public void importFromPreviousApp(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            try {
                getActivity().startActivity(new Intent(getContext(), LegacyLedgerActivity.class));
                call.resolve();
            } catch (Exception error) { call.reject("Could not open previous Ledger data", error); }
        });
    }

    @PluginMethod public void restoreBackup(PluginCall call) {
        LedgerRepository.IO.execute(() -> {
            try {
                org.json.JSONObject backup = new org.json.JSONObject(call.getString("json", "{}"));
                if (backup.optJSONArray("habits") == null) throw new IllegalArgumentException("Backup is missing habits");
                LedgerRepository.importBrowser(getContext(), backup);
                TodayHabitsWidgetProvider.refreshAll(getContext());
                resolveState(call);
            } catch (Exception error) { call.reject("Could not restore the Ledger backup", error); }
        });
    }

    @PluginMethod public void exportBackup(PluginCall call) {
        Intent document = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        document.addCategory(Intent.CATEGORY_OPENABLE);
        document.setType("application/json");
        document.putExtra(Intent.EXTRA_TITLE, "ledger-backup-" + TodayHabitsWidgetStore.today() + ".json");
        startActivityForResult(call, document, "backupSaved");
    }

    @ActivityCallback private void backupSaved(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != android.app.Activity.RESULT_OK || result.getData() == null) {
            call.resolve();
            return;
        }
        LedgerRepository.IO.execute(() -> {
            try (OutputStream output = getContext().getContentResolver().openOutputStream(result.getData().getData())) {
                if (output == null) throw new java.io.IOException("No backup destination");
                output.write(call.getString("json", "{}").getBytes(StandardCharsets.UTF_8));
                call.resolve();
            } catch (Exception error) { call.reject("Could not save the backup", error); }
        });
    }

    private void resolveState(PluginCall call) {
        try { call.resolve(new JSObject(LedgerRepository.state(getContext()).toString())); }
        catch (Exception error) { call.reject("Could not load saved Ledger data", error); }
    }
}
