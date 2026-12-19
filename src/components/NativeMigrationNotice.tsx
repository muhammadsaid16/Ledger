import { useEffect, useState } from 'react';
import { importPreviousLedger, isNativeLedger, nativeSyncStatus, retryNativeWrites } from '../nativeStore';

export function LegacyMigrationNotice() {
  const [failed, setFailed] = useState(false);
  const active = !isNativeLedger && new URLSearchParams(location.search).get('androidMigration') === '1';
  useEffect(() => {
    if (!active) return;
    const fail = () => setFailed(true);
    const timer = window.setTimeout(fail, 20000);
    window.addEventListener('ledger:migration-error', fail);
    return () => { clearTimeout(timer); window.removeEventListener('ledger:migration-error', fail); };
  }, [active]);
  if (!active) return null;
  return <aside role="status" className="fixed bottom-4 left-4 right-4 z-[100] mx-auto max-w-lg rounded-xl border border-ob-line bg-ob-s1 p-4 shadow-lg text-ob-text">
    <p className="font-semibold">{failed ? 'Transfer has not finished' : 'Moving your Ledger data'}</p>
    <p className="mt-1 text-sm text-ob-muted">{failed
      ? 'Your records are still here. You can export a JSON backup in Account and restore it in the Android app.'
      : 'Keep this screen open while your habits and history are copied to the Android app.'}</p>
    <a className="mt-3 inline-flex min-h-12 items-center text-sm font-semibold text-ob-gold" href="intent://native#Intent;scheme=ledger;package=app.ledger.twa;end">Return to Android</a>
  </aside>;
}

export function NativeMigrationNotice() {
  const [status, setStatus] = useState(nativeSyncStatus);
  const [dismissed, setDismissed] = useState(localStorage.getItem('ledger_migration_notice_dismissed') === 'true');
  const [opening, setOpening] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    const update = () => { setStatus(nativeSyncStatus()); setOpening(false); };
    window.addEventListener('ledger:native-status', update);
    return () => window.removeEventListener('ledger:native-status', update);
  }, []);
  if (!isNativeLedger || (!status.failure && (status.migrated || dismissed))) return null;
  return <aside role="status" className="fixed bottom-4 left-4 right-4 z-[100] mx-auto max-w-lg rounded-xl border border-ob-line bg-ob-s1 p-4 shadow-lg text-ob-text">
    <p className="font-semibold">{status.failure ? 'Widget update pending' : 'Bring your existing Ledger data'}</p>
    <p className="mt-1 text-sm text-ob-muted">{status.failure || 'Import your habits and history from the previous app once. After that, Ledger and the widget use the same offline records.'}</p>
    {error && <p role="alert" className="mt-2 text-sm text-ob-danger">{error}</p>}
    <div className="mt-3 flex flex-wrap gap-3">
      <button disabled={opening} className="min-h-12 rounded-lg bg-ob-gold px-4 text-sm font-semibold text-ob-on-gold disabled:opacity-50" onClick={async () => {
        setOpening(true); setError(null);
        try { if (status.failure) await retryNativeWrites(); else await importPreviousLedger(); }
        catch { setError('Could not open the transfer. You can also restore a JSON backup in Account.'); }
        finally { setOpening(false); }
      }}>{opening ? 'Opening…' : status.failure ? 'Retry' : 'Import previous Ledger'}</button>
      {!status.failure && <button className="min-h-12 px-3 text-sm text-ob-muted" onClick={() => {
        localStorage.setItem('ledger_migration_notice_dismissed', 'true'); setDismissed(true);
      }}>Start fresh</button>}
    </div>
  </aside>;
}
