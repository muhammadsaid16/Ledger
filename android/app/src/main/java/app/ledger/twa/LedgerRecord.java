package app.ledger.twa;

import androidx.annotation.NonNull;
import androidx.room.Entity;

/** JSON preserves optional fields and historical records across app versions. */
@Entity(tableName = "ledger_records", primaryKeys = {"kind", "key"})
public class LedgerRecord {
    @NonNull public String kind;
    @NonNull public String key;
    @NonNull public String json;

    public LedgerRecord(@NonNull String kind, @NonNull String key, @NonNull String json) {
        this.kind = kind;
        this.key = key;
        this.json = json;
    }
}
