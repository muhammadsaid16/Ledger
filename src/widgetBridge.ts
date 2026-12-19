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

function postSnapshot() {
  if (!appReady || !port || !latestSnapshot) return;
  port.postMessage(JSON.stringify({ type: 'snapshot', snapshot: latestSnapshot }));
}

function isSnapshotRequest(value: unknown): boolean {
  if (typeof value !== 'string') return false;
  try {
    return JSON.parse(value)?.type === 'request_snapshot';
  } catch {
    return false;
  }
}

window.addEventListener('message', (event: MessageEvent) => {
  if (event.origin !== window.location.origin) return;
  if (!isSnapshotRequest(event.data)) return;
  const channel = event.ports?.[0];
  if (channel) {
    if (port !== channel) port?.close();
    port = channel;
    port.onmessage = (message: MessageEvent) => {
      if (isSnapshotRequest(message.data)) postSnapshot();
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
  latestSnapshot = snapshot;
  postSnapshot();
}
