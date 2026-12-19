import { db } from './db';
import { isNativeLedger } from './nativeStore';

export interface WidgetHabitSnapshot {
  date: string;
  themeId?: string;
  habits: Array<{
    id: string;
    title: string;
    description?: string;
    scheduleDays: number[];
    archived?: boolean;
    targetValue?: number;
    unit?: string;
  }>;
  entries: Array<{
    habitId: string;
    date: string;
    completed: boolean;
    currentValue?: number;
    updatedAt?: number;
  }>;
}

let port: MessagePort | null = null;
let appReady = false;
let latestSnapshot: WidgetHabitSnapshot | null = null;
let migrationRequested = false;
let migrating = false;

function postSnapshot() {
  if (migrationRequested) { void sendMigration(); return; }
  if (!appReady || !port || !latestSnapshot) return;
  port.postMessage(JSON.stringify({ type: 'snapshot', snapshot: latestSnapshot }));
}

function requestType(value: unknown): string | undefined {
  if (typeof value !== 'string') return undefined;
  try {
    return JSON.parse(value)?.type;
  } catch {
    return undefined;
  }
}

window.addEventListener('message', (event: MessageEvent) => {
  if (event.origin !== window.location.origin) return;
  const type = requestType(event.data);
  if (type !== 'request_snapshot' && type !== 'request_migration') return;
  if (type === 'request_migration' && new URLSearchParams(location.search).get('androidMigration') === '1') migrationRequested = true;
  const channel = event.ports?.[0];
  if (channel) {
    if (port !== channel) port?.close();
    port = channel;
    port.onmessage = (message: MessageEvent) => {
      if (requestType(message.data) === 'request_snapshot' || requestType(message.data) === 'request_migration') postSnapshot();
    };
    port.start();
  }
  postSnapshot();
});

export function setWidgetAppReady() {
  appReady = true;
  postSnapshot();
}

export function publishWidgetSnapshot(snapshot: WidgetHabitSnapshot) {
  if (isNativeLedger) return;
  latestSnapshot = snapshot;
  postSnapshot();
}

async function sendMigration() {
  if (!appReady || !port || migrating) return;
  migrating = true;
  try {
    const backup: Record<string, unknown> = {};
    await db.transaction('r', db.tables, async () => {
      for (const table of db.tables) backup[table.name] = await table.toArray();
    });
    const browserPreferences: Record<string, string> = {};
    for (let index = 0; index < localStorage.length; index++) {
      const key = localStorage.key(index)!;
      if (!key.startsWith('routinix_') && !key.startsWith('apex_')) continue;
      // The new shell gets its own pairing identity; never run two peers under one ID.
      if (key.includes('device_id') || key.includes('sync_session') || key.includes('habits_v1') || key.includes('entries_v1')) continue;
      browserPreferences[key] = localStorage.getItem(key)!;
    }
    backup.browserPreferences = browserPreferences;
    const raw = JSON.stringify(backup);
    const transferId = crypto.randomUUID();
    const total = Math.max(1, Math.ceil(raw.length / 40000));
    if (total > 400) throw new Error('Backup is too large for automatic transfer. Export a JSON backup instead.');
    for (let index = 0; index < total; index++) {
      port.postMessage(JSON.stringify({ type: 'migration_chunk', transferId, index, total, data: raw.slice(index * 40000, (index + 1) * 40000) }));
      await new Promise(resolve => setTimeout(resolve, 0));
    }
  } catch (error) {
    migrating = false;
    console.error('Ledger data transfer failed:', error);
    window.dispatchEvent(new CustomEvent('ledger:migration-error'));
  }
}
