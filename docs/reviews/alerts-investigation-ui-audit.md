# Alerts and Investigation UI Audit

**Baseline:** `19fc31208fcaadd10ad389a121266f8930bb7363` on `origin/main`. Scope: `/alerts` and `/investigations/:alertId`. Audit and proposal only. No application changes.

## Workflow

| View | Analyst decision | Information and action needed |
| --- | --- | --- |
| Queue | Which alert should I open? | Identify the alert and subject, read its signal, severity and state, then open it. Preserve the working position on return. |
| Investigation | Is there enough evidence to open a case? | Identify the alert, distinguish severity/state from risk score, verify dates and currency in the timeline, inspect related entities or graph, and create a case or return. A recommendation is not evidence or an executed action. |

## Findings

P1 = significant task failure; P2 = material usability/accessibility issue; P3 = lower-impact opportunity. No P0 identified in this sample.

| ID | Observation and reproduction | Impact and acceptance criterion |
| --- | --- | --- |
| P1-01 | Open the seeded queue at 320 or 412 px. The document expands to 626 px in both viewports. With a 60-row fixture and a long identifier it reaches 1,424 px at 320. The navigation also visibly overlaps/clips at 320 on both routes, even though the detail document itself fits. | Severity, risk, dates and actions are pushed beyond the initial viewport; navigation labels collide. No page-level horizontal overflow at all four sizes with the same fixtures. At 320, alert, subject, severity and status remain visible without sideways panning; every navigation item is distinguishable and reachable. |
| P1-02 | Focus row 60, press Enter, then use browser Back or the detail's Alerts link. Starting scroll was 4,697 px; browser Back returned to 139 px and the link to 0. Neither restored focus to the row. Browser Forward reopened the detail. | Repeated review loses the analyst's place. Back and the Alerts link restore focus to the exact alert and scroll it into view without header obstruction. Deep link, refresh and Forward still work. If the row disappears, use a predictable focus fallback. |
| P1-03 | At detail, delay the fixture's case POST for 900 ms and click **Create case** twice. The button remained enabled; two intercepted POSTs completed with 503 and no error appeared. | Duplicate attempts and silent failure make the write outcome unclear. An active attempt sends one request; pending, success and failure appear by the control and are announced once. A recoverable failure offers retry without issuing a second request automatically. Do not claim backend idempotency. |
| P1-04 | Load the queue, then make **Refresh alerts** return a fixture 503. Five or more usable cached rows are replaced by a generic error; no Retry remains. | One transient failure erases working context. Keep usable data visible, mark it stale and offer a keyboard-accessible retry. For first-load failure without data, keep a dedicated error and retry, not an empty success view. |
| P2-01 | Return an empty queue, or a detail with zero risk reasons, timeline entries, entities and graph nodes. The queue keeps empty column headers; detail shows empty panels and a blank interactive canvas. | Absence looks like failure or unexplained loading. Provide an explicit empty queue state with Refresh. In a partial detail, distinguish missing evidence from available evidence and avoid mounting an empty graph canvas. |
| P2-02 | axe flags normal-size text at 4.23:1 against a 4.5:1 requirement; the issue appears in both routes. | Fix the contrast in scope and recheck the rendered states, including focus and status indicators. Keep severity and state available as text, not just color. |
| P2-03 | The live queue labels itself “Prioritized review”, but the list is newest-first and the critical alert was fourth. The detail title and risk score are visible, but alert ID, severity and status are not surfaced there. | The order and scale of a signal are easy to misread. State the actual ordering without changing ranking in this batch. Put alert ID, severity, state and risk score in distinct fields before secondary context. Verify currency, signs and timestamp formatting remain unchanged. |
| P3-01 | Neither route labels the records as synthetic. This is a demo, not an authenticated analyst workflow. | Use a modest “Synthetic demo” indicator. Advertise only existing actions; do not imply future access, production permissions or data ingestion from this workspace. |

## Evidence and Accessibility Limits

Chromium 158.0.8127.37 via Playwright Core 1.65.1, axe-core 4.14.1. Docker Compose demo built and ran on localhost; `python scripts/demo-smoke.py http://127.0.0.1:28084` passed (five alerts, seeded timelines and event evidence; case graph 18 nodes and six hyperedges). Live queue and direct detail were exercised at 320×740, 412×915, 768×1024 and 1440×900. Detail reload passed at each width; neither route had document overflow at 768 or 1440 with live data. The detail's document width passed at 320/412, but its shared navigation did not visually pass at 320.

The 60-row queue, partial evidence, empty queue, failed refresh and duplicate case submissions were browser-intercepted fixtures. The long title is a content stress test, not evidence of German UI support. No fixture write reached the backend. Evidence: local ignored `build/ui-audit-evidence.log`, `build/ui-audit-evidence/` screenshots and `build/ui-audit-tools/run.cjs`. Reproduce from the worktree with the isolated stack running, using `node build/ui-audit-tools/run.cjs`.

| Check | Classification |
| --- | --- |
| axe WCAG A/AA contrast | **FAIL** on populated queue and detail, empty queue and partial detail. The refresh error fixture produced no axe findings; it still failed the manual recovery task. |
| axe incomplete: contrast on overlapping nav, SVG graph text and attribution | **NOT VERIFIED**: inspect against actual painted background; automated contrast could not resolve these nodes. |
| axe incomplete: `aria-prohibited-attr` on React Flow controls | **NOT VERIFIED**: confirm the accessibility-tree role/name and actual assistive-technology behavior before changing library markup. |
| axe incomplete: table headers without data cells | **FAIL**, confirmed visually for the empty fixture: the header-only table communicates no useful state. |
| Keyboard, touch, zoom, screen reader | Enter opens the focused row; restoration **FAILS**. Create Case measured about 132×36 px at 320; no complete touch target/spacing audit. Full tab order, other focus behavior, native 200% browser zoom and screen reader behavior **NOT VERIFIED**. |

No frontend unit suites or full backend suites were rerun in this read-only audit. The Compose image build and smoke are separate checks. Mobile results use desktop Chrome viewport emulation, not physical devices.

## Proposed Batch and Alternatives

**Approve first:** P1-01–04 plus the measured contrast fix. Keep the existing routes and API contracts. Use a vertical queue on narrow screens and the existing table semantics on wide screens. Restore the row by stable alert ID, not by row index. Keep write feedback local and query states distinct. Cover the measured cases with browser regression checks plus focused component tests.

**Then evaluate:** P2 empty/partial states and evidence hierarchy, and a demo marker. Keep the timeline and core evidence visible; defer disclosure only for secondary material. Do not redefine risk, severity, case state or ordering without a separate decision.

**Alternative:** a wide-screen list/detail split could speed consecutive triage, but would reduce horizontal room for the timeline and graph and add independent scrolling, deep-link and keyboard complexity. Do not adopt it based on this audit alone. Compare it against the existing separate routes on the same 60 rows: find the last item, identify the evidence and return to the same entry. Compare completion, wrong-row selections, restorable focus and evidence readability. No split prototype or A/B test was run.

**Batch exit:** repeat the same fixtures and four viewports, verify visible and keyboard outcomes before/after, run axe and resolve or explicitly classify incompletes, and add 200% native zoom and a targeted screen-reader pass. Run the repository's frontend test and production build. No commit, push, PR, merge or deployment was authorized for this audit.
