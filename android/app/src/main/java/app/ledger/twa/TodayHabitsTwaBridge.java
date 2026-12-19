package app.ledger.twa;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.browser.customtabs.CustomTabsCallback;
import androidx.browser.customtabs.CustomTabsService;
import androidx.browser.customtabs.CustomTabsSession;

import com.google.androidbrowserhelper.trusted.QualityEnforcer;
import com.google.androidbrowserhelper.trusted.TwaLauncher;

import org.json.JSONException;
import org.json.JSONObject;

import java.lang.reflect.Field;

/** Syncs the current Ledger page's habits into the Android widget's local store. */
final class TodayHabitsTwaBridge {
    private static final String TAG = "TodayHabitsBridge";
    private static final Uri APP_ORIGIN = Uri.parse("https://ledger-v7.vercel.app");
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final long[] RETRY_DELAYS_MS = {500, 1000, 2000, 4000};

    private static volatile CustomTabsSession session;
    private static volatile boolean relationshipValidated;
    private static volatile boolean channelRequested;
    private static volatile boolean channelReady;
    private static int channelRequestAttempt;

    private static final Runnable RETRY_CHANNEL = TodayHabitsTwaBridge::requestChannel;

    private static final CustomTabsCallback CALLBACK = new QualityEnforcer() {
        @Override
        public void onNavigationEvent(int navigationEvent, @Nullable Bundle extras) {
            if (navigationEvent == NAVIGATION_STARTED) {
                relationshipValidated = false;
                channelRequested = false;
                channelReady = false;
                channelRequestAttempt = 0;
                MAIN_HANDLER.removeCallbacks(RETRY_CHANNEL);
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
                    || !sameOrigin(requestedOrigin, APP_ORIGIN)
                    || !result) {
                Log.w(TAG, "Origin validation failed for " + requestedOrigin + ".");
                return;
            }
            relationshipValidated = true;
            Log.i(TAG, "Ledger origin verified; requesting the message channel.");
            requestChannel();
        }

        @Override
        public void onMessageChannelReady(@Nullable Bundle extras) {
            channelReady = true;
            MAIN_HANDLER.removeCallbacks(RETRY_CHANNEL);
            Log.i(TAG, "Ledger message channel is ready.");
        }

        @Override
        public void onPostMessage(@NonNull String message, @Nullable Bundle extras) {
            receive(message);
        }
    };

    private TodayHabitsTwaBridge() {}

    static CustomTabsCallback getCallback() {
        return CALLBACK;
    }

    static void captureSession(TwaLauncher launcher) {
        try {
            Field sessionField = TwaLauncher.class.getDeclaredField("mSession");
            sessionField.setAccessible(true);
            session = (CustomTabsSession) sessionField.get(launcher);
            relationshipValidated = false;
            channelRequested = false;
            channelReady = false;
            channelRequestAttempt = 0;
        } catch (ReflectiveOperationException error) {
            Log.e(TAG, "Could not access the TWA session for habit sync.", error);
        }
    }

    private static void requestChannel() {
        CustomTabsSession active = session;
        if (!relationshipValidated || active == null || channelReady || channelRequested) return;

        boolean requested = active.requestPostMessageChannel(APP_ORIGIN, APP_ORIGIN, new Bundle());
        Log.i(TAG, "PostMessage channel request accepted=" + requested + ".");
        if (requested) {
            channelRequested = true;
            return;
        }

        if (channelRequestAttempt < RETRY_DELAYS_MS.length) {
            long delay = RETRY_DELAYS_MS[channelRequestAttempt++];
            MAIN_HANDLER.removeCallbacks(RETRY_CHANNEL);
            MAIN_HANDLER.postDelayed(RETRY_CHANNEL, delay);
        } else {
            Log.w(TAG, "PostMessage channel was not accepted after retries.");
        }
    }

    private static void receive(String rawMessage) {
        try {
            JSONObject message = new JSONObject(rawMessage);
            if (!"snapshot".equals(message.optString("type"))) return;
            JSONObject snapshot = message.optJSONObject("snapshot");
            if (snapshot == null) return;

            int synced = TodayHabitsWidgetStore.mergeLedgerSnapshot(
                    Application.getInstance(), snapshot);
            WidgetTheme.rememberAppTheme(Application.getInstance(), snapshot.optString("themeId", ""));
            TodayHabitsWidgetProvider.refreshAll(Application.getInstance());
            Log.i(TAG, "Synced " + synced + " Ledger habits into Android storage.");
        } catch (JSONException error) {
            Log.w(TAG, "Ignoring invalid Ledger habit snapshot.", error);
        }
    }

    private static boolean sameOrigin(Uri left, Uri right) {
        return left != null && right != null
                && left.getScheme() != null && left.getScheme().equals(right.getScheme())
                && left.getHost() != null && left.getHost().equalsIgnoreCase(right.getHost())
                && left.getPort() == right.getPort();
    }
}
