export interface WidgetHabitAction {
  actionId: string;
  habitId: string;
  date: string;
  completed: boolean;
  createdAt: number;
}

export interface WidgetHabitSnapshot {
  date: string;
  habits: Array<{
    id: string;
    title: string;
    scheduleDays: number[];
    targetValue?: number;
    unit?: string;
  }>;
  entries: Array<{ habitId: string; completed: boolean }>;
}

type NativeMessage =
  | { type: 'actions'; actions: WidgetHabitAction[] }
  | { type: 'snapshot'; snapshot: WidgetHabitSnapshot }
  | { type: 'ack'; actionIds: string[] };

const ACTIONS_EVENT = 'routinix:widget-actions';
let port: MessagePort | null = null;
let appReady = false;
let latestSnapshot: WidgetHabitSnapshot | null = null;
let queuedActions: WidgetHabitAction[] = [];
const actionsInFlight = new Set<string>();

function post(message: Record<string, unknown>) {
  port?.postMessage(JSON.stringify(message));
}

function sendLatestSnapshot() {
  if (latestSnapshot) post({ type: 'snapshot', snapshot: latestSnapshot });
}

function receive(data: unknown) {
  let message: NativeMessage;
  try {
    message = typeof data === 'string' ? JSON.parse(data) : (data as NativeMessage);
  } catch {
    return;
  }

  if (!message || typeof message !== 'object') return;

  if (message.type === 'actions' && Array.isArray(message.actions)) {
    const seen = new Set<string>();
    queuedActions = [...queuedActions, ...message.actions].filter((action) => {
      if (!action || typeof action.actionId !== 'string'
          || actionsInFlight.has(action.actionId) || seen.has(action.actionId)) return false;
      seen.add(action.actionId);
      return true;
    });
    dispatchQueuedActions();
  }
}

function dispatchQueuedActions() {
  if (!appReady || queuedActions.length === 0) return;
  const actions = queuedActions.filter((action) => !actionsInFlight.has(action.actionId));
  queuedActions = [];
  actions.forEach((action) => actionsInFlight.add(action.actionId));
  if (actions.length === 0) return;
  window.dispatchEvent(new CustomEvent(ACTIONS_EVENT, { detail: actions }));
}

window.addEventListener('message', (event: MessageEvent) => {
  // TWA PostMessage maps the Android app to this origin through Digital Asset Links.
  if (event.origin !== window.location.origin) return;
  const receivedPort = event.ports?.[0];
  if (!receivedPort) return;

  port = receivedPort;
  port.onmessage = (portEvent) => receive(portEvent.data);
  port.start?.();
  if (appReady) post({ type: 'app_ready' });
  sendLatestSnapshot();
});

export function setWidgetAppReady() {
  appReady = true;
  post({ type: 'app_ready' });
  sendLatestSnapshot();
  dispatchQueuedActions();
}

export function subscribeToWidgetActions(
  listener: (actions: WidgetHabitAction[]) => void,
): () => void {
  const handler = (event: Event) => {
    listener((event as CustomEvent<WidgetHabitAction[]>).detail);
  };
  window.addEventListener(ACTIONS_EVENT, handler);
  return () => window.removeEventListener(ACTIONS_EVENT, handler);
}

export function acknowledgeWidgetActions(actionIds: string[]) {
  actionIds.forEach((actionId) => actionsInFlight.delete(actionId));
  post({ type: 'ack', actionIds });
}

export function releaseWidgetActions(actionIds: string[]) {
  actionIds.forEach((actionId) => actionsInFlight.delete(actionId));
}

export function publishWidgetSnapshot(snapshot: WidgetHabitSnapshot) {
  latestSnapshot = snapshot;
  post({ type: 'snapshot', snapshot });
}
