package app.ledger.twa;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface LedgerDao {
    @Query("SELECT * FROM ledger_records WHERE kind = :kind ORDER BY rowid")
    List<LedgerRecord> all(String kind);
    @Query("SELECT * FROM ledger_records WHERE kind = :kind AND `key` = :key LIMIT 1")
    LedgerRecord find(String kind, String key);
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void put(LedgerRecord record);
    @Query("DELETE FROM ledger_records WHERE kind = :kind AND `key` = :key")
    void delete(String kind, String key);
}
