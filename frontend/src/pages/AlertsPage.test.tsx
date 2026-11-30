import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router";
import { afterEach, expect, it, vi } from "vitest";
import { api } from "../api/client";
import { CreateCaseAction } from "../components/CreateCaseAction";
import { AlertsPage } from "./AlertsPage";

const alert = {
  id: "alert-1", title: "Synthetic alert", entityId: "acct-1", entityLabel: "Synthetic account",
  status: "OPEN", severity: "HIGH", riskScore: 82, createdAt: "2026-01-01T00:00:00Z",
};

function show(element: React.ReactNode) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={client}><MemoryRouter initialEntries={["/alerts"]}>
    {element}
  </MemoryRouter></QueryClientProvider>);
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("keeps loaded alerts when refresh fails and recovers on retry", async () => {
  vi.spyOn(api, "alerts").mockResolvedValueOnce([alert]).mockRejectedValueOnce(new Error("Offline"))
    .mockResolvedValueOnce([{ ...alert, title: "Updated synthetic alert" }]);
  const user = userEvent.setup();
  show(<AlertsPage />);
  await screen.findByRole("link", { name: alert.title });
  await user.click(screen.getByRole("button", { name: "Refresh" }));
  await screen.findByText("Unable to refresh alerts. Showing previously loaded results.");
  expect(screen.getByRole("link", { name: alert.title })).toBeVisible();
  await user.click(screen.getByRole("button", { name: "Retry" }));
  expect(await screen.findByRole("link", { name: "Updated synthetic alert" })).toBeVisible();
});

it("offers retry on the initial error and distinguishes an empty success", async () => {
  vi.spyOn(api, "alerts").mockRejectedValueOnce(new Error("Offline")).mockResolvedValueOnce([]);
  const user = userEvent.setup();
  show(<AlertsPage />);
  await screen.findByText("Unable to load alerts.");
  await user.click(screen.getByRole("button", { name: "Retry" }));
  expect(await screen.findByText("No alerts available.")).toBeVisible();
  expect(screen.queryByRole("table")).not.toBeInTheDocument();
});

it("allows only one active case creation, announces failure, and retries explicitly", async () => {
  let reject!: (error: Error) => void;
  const create = vi.spyOn(api, "createCase").mockReturnValueOnce(new Promise((_, fail) => { reject = fail; }))
    .mockResolvedValueOnce({});
  const user = userEvent.setup();
  show(<CreateCaseAction title="Case review" alertId={alert.id} />);
  const button = screen.getByRole("button", { name: "Create case" });
  await user.dblClick(button);
  expect(create).toHaveBeenCalledTimes(1);
  expect(button).toHaveAttribute("aria-disabled", "true");
  expect(screen.getByRole("status")).toHaveTextContent("Creating case...");
  reject(new Error("Offline"));
  await screen.findByText("Unable to create case. Try again.");
  await user.click(button);
  await waitFor(() => expect(screen.getByRole("status")).toHaveTextContent("Case created."));
  expect(create).toHaveBeenCalledTimes(2);
});

it("blocks a second case action for the same alert while the first is pending", async () => {
  let resolve!: (value: unknown) => void;
  const create = vi.spyOn(api, "createCase").mockReturnValueOnce(new Promise(done => { resolve = done; }));
  const user = userEvent.setup();
  show(<>
    <CreateCaseAction title="Queue case" alertId={alert.id} compact />
    <CreateCaseAction title="Investigation case" alertId={alert.id} />
  </>);

  await user.click(screen.getByRole("button", { name: "Create case for alert-1" }));
  const second = screen.getByRole("button", { name: "Create case" });
  await waitFor(() => expect(second).toHaveAttribute("aria-disabled", "true"));
  await user.click(second);
  expect(create).toHaveBeenCalledTimes(1);
  resolve({});
  await screen.findByText("Case created.");
});
