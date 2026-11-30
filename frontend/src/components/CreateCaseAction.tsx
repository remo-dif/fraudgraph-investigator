import { useRef } from "react";
import { BriefcaseBusiness } from "lucide-react";
import { useIsMutating, useMutation, useQueryClient } from "@tanstack/react-query";
import { api } from "../api/client";

export function CreateCaseAction({
  alertId,
  title,
  recommendedActions,
  compact = false,
}: {
  alertId: string;
  title: string;
  recommendedActions?: string[];
  compact?: boolean;
}) {
  const client = useQueryClient();
  const inFlight = useRef(false);
  const mutationKey = ["create-case", alertId];
  const pending = useIsMutating({ mutationKey, exact: true }) > 0;
  const caseMutation = useMutation({
    mutationKey,
    mutationFn: () => api.createCase({ title, alertIds: [alertId], recommendedActions }),
    retry: false,
    onSuccess: () => { void client.invalidateQueries({ queryKey: ["dashboard"] }); },
    onSettled: () => { inFlight.current = false; },
  });

  function createCase() {
    if (inFlight.current || client.isMutating({ mutationKey, exact: true }) || caseMutation.isSuccess) return;
    inFlight.current = true;
    caseMutation.mutate();
  }

  const message = pending ? "Creating case..."
    : caseMutation.isSuccess ? "Case created."
    : caseMutation.isError ? "Unable to create case. Try again."
    : "";

  return (
    <div className={compact ? "case-action case-action-compact" : "case-action"}>
      <button
        type="button"
        className={compact ? "row-action" : "primary-button"}
        aria-label={compact ? `Create case for ${alertId}` : undefined}
        title={compact ? "Create case" : undefined}
        aria-disabled={pending || caseMutation.isSuccess}
        onClick={createCase}
      >
        <BriefcaseBusiness size={16} aria-hidden />
        {!compact && "Create case"}
      </button>
      <p role="status" className={caseMutation.isError ? "case-feedback error-state" : "case-feedback"}>
        {message}
      </p>
    </div>
  );
}
