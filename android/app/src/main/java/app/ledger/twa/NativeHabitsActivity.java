package app.ledger.twa;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Keep old widget shortcuts working after the full native-shell upgrade. */
public class NativeHabitsActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent fullLedger = new Intent(this, LauncherActivity.class);
        fullLedger.setData(android.net.Uri.parse("https://ledger-v7.vercel.app/?view=habits"));
        fullLedger.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(fullLedger);
        finish();
    }
}
