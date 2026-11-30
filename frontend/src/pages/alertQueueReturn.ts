const key = "fraudgraph.alert-queue-return";

export type AlertQueueReturn = { alertId: string; queueKey: string; search: string; scrollY?: number };

export function readAlertQueueReturn(value: unknown): AlertQueueReturn | undefined {
  if (!value || typeof value !== "object") return;
  const state = value as Partial<AlertQueueReturn>;
  if (typeof state.alertId === "string" && typeof state.queueKey === "string" &&
      typeof state.search === "string" && (state.search === "" || state.search.startsWith("?"))) {
    const scrollY = typeof state.scrollY === "number" && Number.isFinite(state.scrollY) && state.scrollY >= 0
      ? state.scrollY : undefined;
    return { alertId: state.alertId, queueKey: state.queueKey, search: state.search, scrollY };
  }
}

export function rememberAlertQueueReturn(state: AlertQueueReturn) {
  try { sessionStorage.setItem(key, JSON.stringify(state)); } catch { /* Storage may be unavailable. */ }
}

export function savedAlertQueueReturn() {
  try {
    const value = sessionStorage.getItem(key);
    return value ? readAlertQueueReturn(JSON.parse(value)) : undefined;
  } catch { return undefined; }
}
