import { ArrowLeft } from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { Link, useLocation, useParams } from "react-router";
import { api } from "../api/client";
import { CreateCaseAction } from "../components/CreateCaseAction";
import { EntityList } from "../components/EntityList";
import { ErrorState } from "../components/ErrorState";
import { GraphCanvas } from "../components/GraphCanvas";
import { LoadingState } from "../components/LoadingState";
import { PageHeader } from "../components/PageHeader";
import { RiskBadge } from "../components/RiskBadge";
import { Timeline } from "../components/Timeline";
import { readAlertQueueReturn } from "./alertQueueReturn";

export function InvestigationDetailPage() {
  const { alertId = "" } = useParams();
  const { state } = useLocation();
  const returnState = readAlertQueueReturn(state);
  const backToAlerts = <Link className="secondary-link" to={{ pathname: "/alerts", search: returnState?.search }}
    state={returnState}><ArrowLeft size={15} aria-hidden /> Alerts</Link>;
  const { data, isLoading, error } = useQuery({ queryKey: ["alert", alertId], queryFn: () => api.alert(alertId), enabled: Boolean(alertId) });

  if (isLoading) return <LoadingState />;
  if (error || !data) return <>
    <PageHeader title="Investigation detail" actions={backToAlerts} />
    <ErrorState message="Unable to load investigation detail." />
  </>;

  return (
    <>
      <div className="investigation-header"><PageHeader
        title={data.title}
        eyebrow="Investigation detail"
        actions={
          <>
            {backToAlerts}
            <CreateCaseAction key={alertId} alertId={alertId}
              title={`Case review: ${data.title}`} recommendedActions={data.recommendedActions} />
          </>
        }
      /></div>
      <section className="detail-grid">
        <article className="summary-panel">
          <div className="section-title">
            <h2>Case summary</h2>
            <RiskBadge score={data.riskScore} />
          </div>
          <p>{data.description}</p>
          <h3>Risk reasons</h3>
          <ul className="reason-list">
            {data.riskReasons.map((reason) => <li key={reason}>{reason}</li>)}
          </ul>
        </article>
        <article className="summary-panel">
          <h2>Recommended next actions</h2>
          <ol className="action-list">
            {data.recommendedActions.map((action) => <li key={action}>{action}</li>)}
          </ol>
        </article>
      </section>
      <section className="content-band">
        <h2>Transaction timeline</h2>
        <Timeline events={data.timeline} />
      </section>
      <section className="detail-grid">
        <article className="summary-panel">
          <h2>Related entities</h2>
          <EntityList entities={data.relatedEntities} />
        </article>
        <article className="summary-panel graph-panel">
          <h2>Graph neighborhood</h2>
          <GraphCanvas graph={data.graph} />
        </article>
      </section>
    </>
  );
}
