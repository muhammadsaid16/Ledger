package app.ledger.twa;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.browser.customtabs.CustomTabsCallback;
import androidx.browser.customtabs.CustomTabsService;
import androidx.browser.customtabs.CustomTabsSession;
import com.google.androidbrowserhelper.trusted.QualityEnforcer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.lang.reflect.Field;

/** TWA PostMessage bridge for syncing home-screen widget taps with IndexedDB. */
final class TodayHabitsTwaBridge {
    private static final String TAG = "TodayHabitsBridge";
    private static final Uri APP_ORIGIN = Uri.parse("https://ledger-v7.vercel.app");

    private static CustomTabsSession session;
    private static boolean channelReady;
    private static boolean appReady;

    private static final CustomTabsCallback CALLBACK = new QualityEnforcer() {
        @Override
        public void onNavigationEvent(int navigationEvent, @Nullable Bundle extras) {
            if (navigationEvent == NAVIGATION_STARTED) {
                channelReady = false;
                appReady = false;
            } else if (navigationEvent == NAVIGATION_FINISHED) {
                CustomTabsSession active = session;
                if (active != null) {
                    active.validateRelationship(
                            CustomTabsService.RELATION_USE_AS_ORIGIN, APP_ORIGIN, new Bundle());
                }
            }
        }

        @Override
        public void onRelationshipValidationResult(
                int relation, @NonNull Uri requestedOrigin, boolean result, @Nullable Bundle extras) {
            if (relation != CustomTabsService.RELATION_USE_AS_ORIGIN
                    || !APP_ORIGIN.equals(requestedOrigin)
                    || !result) {
                Log.w(TAG, "TWA PostMessage origin validation failed.");
                return;
            }
            CustomTabsSession active = session;
            if (active != null) {
                active.requestPostMessageChannel(APP_ORIGIN, APP_ORIGIN, new Bundle());
            }
        }

        @Override
        public void onMessageChannelReady(@Nullable Bundle extras) {
            channelReady = true;
            post("connected");
            sendPendingIfReady();
        }

        @Override
        public void onPostMessage(@NonNull String message, @Nullable Bundle extras) {
            handleWebMessage(message);
        }
    };

    private TodayHabitsTwaBridge() {}

    static CustomTabsCallback getCallback() {
        return CALLBACK;
    }

    static void captureSession(com.google.androidbrowserhelper.trusted.TwaLauncher launcher) {
        try {
            Field sessionField = com.google.androidbrowserhelper.trusted.TwaLauncher.class
                    .getDeclaredField("mSession");
            sessionField.setAccessible(true);
            session = (CustomTabsSession) sessionField.get(launcher);
            channelReady = false;
            appReady = false;
        } catch (ReflectiveOperationException error) {
            Log.e(TAG, "Could not retain the TWA Custom Tabs session for widget sync.", error);
        }
    }

    static void sendPendingActions(Context context) {
        if (!channelReady || !appReady) return;
        JSONArray actions = TodayHabitsWidgetStore.getPendingActions(context);
        if (actions.length() == 0) return;
        JSONObject message = new JSONObject();
        try {
            message.put("type", "actions");
            message.put("actions", actions);
            post(message.toString());
        } catch (JSONException ignored) {
        }
    }

    private static void sendPendingIfReady() {
        if (!channelReady || !appReady) return;
        // The web app asks for actions after its IndexedDB state and sync baseline are ready.
        Context context = Application.getInstance();
        sendPendingActions(context);
    }

    private static void handleWebMessage(String rawMessage) {
        try {
            JSONObject message = new JSONObject(rawMessage);
            String type = message.optString("type");
            if ("app_ready".equals(type)) {
                appReady = true;
                sendPendingIfReady();
            } else if ("ack".equals(type)) {
                TodayHabitsWidgetStore.acknowledgeActions(
                        Application.getInstance(), message.optJSONArray("actionIds"));
                TodayHabitsWidgetProvider.refreshAll(Application.getInstance());
            } else if ("snapshot".equals(type)) {
                JSONObject snapshot = message.optJSONObject("snapshot");
                if (snapshot != null) {
                    TodayHabitsWidgetStore.saveSnapshot(Application.getInstance(), snapshot);
                    TodayHabitsWidgetProvider.refreshAll(Application.getInstance());
                }
            }
        } catch (JSONException error) {
            Log.w(TAG, "Ignoring malformed message from the web app.", error);
        }
    }

    private static void post(String message) {
        CustomTabsSession active = session;
        if (active == null || !channelReady) return;
        active.postMessage(message, null);
    }
}
