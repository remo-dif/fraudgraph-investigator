import { useEffect, useRef } from "react";
import { RefreshCw } from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { Link, useLocation, useNavigationType } from "react-router";
import { api } from "../api/client";
import { CreateCaseAction } from "../components/CreateCaseAction";
import { PageHeader } from "../components/PageHeader";
import { RiskBadge } from "../components/RiskBadge";
import { readAlertQueueReturn, rememberAlertQueueReturn, savedAlertQueueReturn } from "./alertQueueReturn";

export function AlertsPage() {
  const location = useLocation();
  const navigation = useNavigationType();
  const queue = useRef<HTMLDivElement>(null);
  const restored = useRef<string>();
  const { data, isPending, isFetching, isError, refetch } = useQuery({ queryKey: ["alerts"], queryFn: api.alerts });

  useEffect(() => {
    if (!data || restored.current === location.key) return;
    const explicit = readAlertQueueReturn(location.state);
    const saved = savedAlertQueueReturn();
    const target = navigation === "POP" && saved?.queueKey === location.key ? saved : explicit;
    if (!target) return;
    const frame = requestAnimationFrame(() => {
      restored.current = location.key;
      const link = Array.from(queue.current?.querySelectorAll<HTMLAnchorElement>("[data-alert-link]") ?? [])
        .find(item => item.dataset.alertLink === target.alertId);
      if (link && saved?.alertId === target.alertId && saved.queueKey === target.queueKey && saved.scrollY !== undefined) {
        window.scrollTo(0, saved.scrollY);
      }
      const focusTarget = link ?? queue.current;
      focusTarget?.focus({ preventScroll: true });
      focusTarget?.scrollIntoView({ block: link ? "nearest" : "start" });
    });
    return () => cancelAnimationFrame(frame);
  }, [data, location.key, location.state, navigation]);

  return (
    <div ref={queue} tabIndex={-1} aria-label="Alert queue" role="region" className="alert-queue">
      <PageHeader
        title="Alert queue"
        eyebrow="Newest first"
        actions={
          <button className="secondary-button" type="button" onClick={() => { void refetch(); }}
            disabled={isFetching} title="Refresh alerts">
            <RefreshCw size={16} aria-hidden /> {isError ? "Retry" : "Refresh"}
          </button>
        }
      />
      <p role="status" className="queue-feedback">
        {isPending ? "Loading alerts..."
          : isError ? data ? "Unable to refresh alerts. Showing previously loaded results." : "Unable to load alerts."
          : isFetching ? "Refreshing alerts..."
          : data?.length === 0 ? "No alerts available."
          : ""}
      </p>
      {!!data?.length && <section className="table-panel">
        <table role="table" aria-label="Alerts, newest first">
          <thead role="rowgroup">
            <tr role="row">
              <th role="columnheader" scope="col">Alert</th>
              <th role="columnheader" scope="col">Entity</th>
              <th role="columnheader" scope="col">Status</th>
              <th role="columnheader" scope="col">Severity</th>
              <th role="columnheader" scope="col">Risk</th>
              <th role="columnheader" scope="col">Created</th>
              <th role="columnheader" scope="col">Case</th>
            </tr>
          </thead>
          <tbody role="rowgroup">
            {data.map((alert) => {
              const returnState = { alertId: alert.id, queueKey: location.key, search: location.search };
              return (
              <tr key={alert.id} role="row">
                <td role="cell" className="queue-identity">
                  <Link to={`/investigations/${encodeURIComponent(alert.id)}`} state={returnState}
                    data-alert-link={alert.id} onClick={event => {
                      if (!event.metaKey && !event.ctrlKey && !event.altKey && !event.shiftKey) {
                        rememberAlertQueueReturn({ ...returnState, scrollY: window.scrollY });
                      }
                    }}>
                    {alert.title}
                  </Link>
                  <small>{alert.id}</small>
                </td>
                <td role="cell"><span className="queue-cell-label" aria-hidden>Entity</span>{alert.entityLabel}</td>
                <td role="cell"><span className="queue-cell-label" aria-hidden>Status</span>{alert.status}</td>
                <td role="cell"><span className="queue-cell-label" aria-hidden>Severity</span><RiskBadge severity={alert.severity} /></td>
                <td role="cell"><span className="queue-cell-label" aria-hidden>Risk</span><RiskBadge score={alert.riskScore} /></td>
                <td role="cell"><span className="queue-cell-label" aria-hidden>Created</span>{new Date(alert.createdAt).toLocaleString()}</td>
                <td role="cell">
                  <CreateCaseAction alertId={alert.id} title={`Investigation for ${alert.id}`} compact />
                </td>
              </tr>
              );
            })}
          </tbody>
        </table>
      </section>}
    </div>
  );
}
