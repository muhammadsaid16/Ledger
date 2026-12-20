import { Capacitor, registerPlugin, type PluginListenerHandle } from '@capacitor/core';
import Dexie, { type Transaction } from 'dexie';
import { db } from './db';

export const isNativeLedger = Capacitor.isNativePlatform();
const tables = ['habits', 'entries', 'accounts', 'transactions', 'budgets', 'settings', 'tombstones'] as const;
type TableName = typeof tables[number];
type RecordValue = Record<string, any>;
interface NativeState {
  revision: number;
  browserMigrated: boolean;
  browserPreferences: Record<string, string>;
  [key: string]: any;
}
interface Change { table: TableName; key: string; patch?: RecordValue; unset?: string[]; deleted?: boolean }
interface Batch { operationId: string; changes: Change[] }
interface NativePlugin {
  getState(): Promise<NativeState>;
  apply(batch: Batch): Promise<NativeState>;
  setTheme(options: { themeId: string }): Promise<void>;
  importFromPreviousApp(): Promise<void>;
  exportBackup(options: { json: string }): Promise<void>;
  restoreBackup(options: { json: string }): Promise<NativeState>;
  addListener(event: 'changed', listener: (state: NativeState) => void): Promise<PluginListenerHandle>;
  addListener(event: 'openHabits', listener: () => void): Promise<PluginListenerHandle>;
}
const native = registerPlugin<NativePlugin>('LedgerData');
const OUTBOX = 'ledger_native_outbox_v1';
const nativeTransactions = new WeakSet<Transaction>();
const transactions = new WeakMap<Transaction, Change[]>();
let revision = -1;
let migrated = false;
let bootstrapped = false;
let requestedHabits = false;
let work: Promise<void> = Promise.resolve();
let failure: string | null = null;

export function nativeSyncStatus() { return { migrated, failure }; }
export function nativeLaunchView() { return requestedHabits ? 'habits' : 'dashboard'; }
export function importPreviousLedger() { return native.importFromPreviousApp(); }
export function exportNativeBackup(json: string) { return native.exportBackup({ json }); }
export async function restoreNativeBackup(json: string) {
  let restored!: NativeState;
  await enqueue(async () => {
    await flush();
    restored = await native.restoreBackup({ json });
    await mirror(restored);
  });
  return restored;
}
export function setNativeTheme(themeId: string) {
  if (isNativeLedger) void native.setTheme({ themeId }).catch(reportFailure);
}

function reportFailure(error: unknown) {
  console.error('Ledger native storage:', error);
  failure = 'Changes are saved on this screen but are waiting to reach the widget. Tap Retry.';
  window.dispatchEvent(new Event('ledger:native-status'));
}

function enqueue(task: () => Promise<void>): Promise<void> {
  const next = work.then(task);
  work = next.catch(reportFailure);
  return next;
}

function pending(): Batch[] {
  const value = JSON.parse(localStorage.getItem(OUTBOX) || '[]');
  if (!Array.isArray(value)) throw new Error('Invalid saved native write queue');
  return value;
}

async function mirror(state: NativeState) {
  if (state.revision <= revision) {
    window.dispatchEvent(new Event('ledger:native-changed'));
    return;
  }
  const didMigrate = !migrated && state.browserMigrated;
  if (state.browserMigrated && localStorage.getItem('ledger_browser_preferences_imported') !== 'true') {
    for (const [key, value] of Object.entries(state.browserPreferences)) {
      if ((key.startsWith('routinix_') || key.startsWith('apex_')) && typeof value === 'string') {
        localStorage.setItem(key, value);
      }
    }
    localStorage.setItem('ledger_browser_preferences_imported', 'true');
  }
  await db.transaction('rw', tables.map(name => db.table(name)), async () => {
    nativeTransactions.add(Dexie.currentTransaction!);
    for (const name of tables) {
      await db.table(name).clear();
      if (state[name]?.length) await db.table(name).bulkPut(state[name]);
    }
  });
  const theme = state.settings?.find((setting: RecordValue) => setting.key === 'activeThemeId')?.value;
  if (typeof theme === 'string') localStorage.setItem('routinix_active_theme_id', theme);
  const soundEnabled = state.settings?.find((setting: RecordValue) => setting.key === 'soundEnabled')?.value;
  if (typeof soundEnabled === 'boolean') localStorage.setItem('routinix_sound_enabled', String(soundEnabled));
  localStorage.setItem('routinix_habits_v1', JSON.stringify(state.habits));
  localStorage.setItem('routinix_entries_v1', JSON.stringify(state.entries));
  revision = state.revision;
  migrated = state.browserMigrated;
  failure = null;
  window.dispatchEvent(new CustomEvent('ledger:native-changed', { detail: state }));
  window.dispatchEvent(new Event('ledger:native-status'));
  if (didMigrate && bootstrapped) window.location.reload();
}

async function flush() {
  // Keep every operation until Android acknowledges its committed transaction.
  // Android deduplicates operation IDs if the process dies before this acknowledgement.
  while (pending().length) {
    const batch = pending()[0];
    const state = await native.apply(batch);
    localStorage.setItem(OUTBOX, JSON.stringify(pending().filter(item => item.operationId !== batch.operationId)));
    await mirror(state);
  }
  failure = null;
  window.dispatchEvent(new Event('ledger:native-status'));
}

export function retryNativeWrites() { return enqueue(flush); }

/** Persist the user's field changes, without rewriting stale, untouched rows. */
export async function saveNativeDiff(table: 'habits' | 'entries', records: RecordValue[], previous?: RecordValue[]) {
  const identify = (value: RecordValue) => table === 'entries' ? `${value.habitId}/${value.date}` : String(value.id);
  const before = new Map((previous || []).map(value => [identify(value), value]));
  await db.transaction('rw', db.table(table), async () => {
    for (const record of records) {
      const old = before.get(identify(record));
      if (old && JSON.stringify(old) === JSON.stringify(record)) continue;
      const key = table === 'entries' ? [record.habitId, record.date] : record.id;
      const saved = await db.table(table).get(key);
      const stamp = { updatedAt: Date.now(), updatedBy: localStorage.getItem('routinix_device_id') || 'android' };
      if (!saved) { await db.table(table).put({ ...record, ...stamp }); continue; }
      const patch: RecordValue = {};
      for (const name of new Set([...Object.keys(old || saved), ...Object.keys(record)])) {
        if (JSON.stringify((old || saved)[name]) !== JSON.stringify(record[name])) patch[name] = record[name];
      }
      if (Object.keys(patch).length) await db.table(table).update(key, { ...patch, ...stamp });
    }
  });
}

function recordKey(name: TableName, key: unknown): string {
  return name === 'entries' && Array.isArray(key) ? key.join('/') : String(key);
}

function capture(transaction: Transaction, change: Change) {
  if (nativeTransactions.has(transaction)) return;
  let changes = transactions.get(transaction);
  if (!changes) {
    changes = [];
    transactions.set(transaction, changes);
    transaction.on('complete', () => {
      try {
        const batch = { operationId: crypto.randomUUID(), changes: changes! };
        localStorage.setItem(OUTBOX, JSON.stringify([...pending(), batch]));
        void enqueue(flush).catch(() => {});
      } catch (error) { reportFailure(error); }
    });
  }
  changes.push(change);
}

function installHooks() {
  for (const table of tables) {
    db.table(table).hook('creating', (key, record, transaction) => {
      if (nativeTransactions.has(transaction)) return;
      const id = key ?? (table === 'entries' ? [record.habitId, record.date] : record[table === 'settings' ? 'key' : 'id']);
      capture(transaction, { table, key: recordKey(table, id), patch: JSON.parse(JSON.stringify(record)) });
    });
    db.table(table).hook('updating', (modifications, key, record, transaction) => {
      if (nativeTransactions.has(transaction)) return;
      const patch: RecordValue = {};
      const unset: string[] = [];
      const updated = JSON.parse(JSON.stringify(record));
      for (const [path, value] of Object.entries(modifications)) Dexie.setByKeyPath(updated, path, value);
      for (const name of new Set(Object.keys(modifications).map(path => path.split('.')[0]))) {
        if (JSON.stringify(updated[name]) === JSON.stringify(record[name])) continue;
        if (updated[name] === undefined) unset.push(name);
        else patch[name] = updated[name];
      }
      if (Object.keys(patch).length || unset.length) {
        capture(transaction, { table, key: recordKey(table, key), patch, unset });
      }
    });
    db.table(table).hook('deleting', (key, _record, transaction) => {
      capture(transaction, { table, key: recordKey(table, key), deleted: true });
    });
  }
}

export async function initializeNativeStore() {
  if (!isNativeLedger) return;
  await native.addListener('openHabits', () => {
    requestedHabits = true;
    window.dispatchEvent(new Event('ledger:open-habits'));
  });
  await native.addListener('changed', state => {
    // Writes made while the webview was paused are read before the app renders again.
    void enqueue(async () => {
      await flush();
      await mirror(state);
    }).catch(() => {});
  });
  await enqueue(async () => {
    await flush();
    await mirror(await native.getState());
  });
  installHooks();
  bootstrapped = true;
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      void enqueue(async () => {
        await flush();
        await mirror(await native.getState());
      }).catch(() => {});
    }
  });
}
