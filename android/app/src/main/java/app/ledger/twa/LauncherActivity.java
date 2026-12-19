package app.ledger.twa;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

/** The full Ledger UI now runs inside the app and uses its shared Room store. */
public class LauncherActivity extends BridgeActivity {
    @Override public void onCreate(Bundle state) {
        registerPlugin(LedgerDataPlugin.class);
        super.onCreate(state);
    }
}
