package app.ledger.twa;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {LedgerRecord.class}, version = 1, exportSchema = true)
public abstract class LedgerDatabase extends RoomDatabase {
    public abstract LedgerDao records();
    private static LedgerDatabase instance;

    static synchronized LedgerDatabase get(Context context) {
        if (instance == null) instance = Room.databaseBuilder(context.getApplicationContext(),
                LedgerDatabase.class, "ledger.db").build();
        return instance;
    }
}
