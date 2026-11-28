# Phase 1A Governance Verification

Verified 2026-11-28 using authenticated GitHub CLI as `remo-dif`. The repository is public and the API returned admin permission. GitHub enforced the settings without a plan or permission blocker. The classic branch protection endpoint returned 404. Effective rules were present through the repository ruleset.

[Protect main](https://github.com/remo-dif/fraudgraph-investigator/rules/18806113), ID `18806113`, is Active and explicitly targets `refs/heads/main`. The ruleset forbids deletion and non-fast-forward pushes, requires a PR with zero approving reviews and requires strict up-to-date checks. No bypass actors exist. The existing PR rule also requires resolving conversations. The API showed these four rules effective under the same ruleset ID, so no additional settings change was needed.

Both workflows target PRs into main. The check-run API returned these exact contexts from GitHub Actions integration `15368` on PR #27 HEAD `8dadf22db75380f59a904f78e72ec5d67fcf7193`.

| Required context | Result |
| --- | --- |
| Frontend test and build | Success |
| Backend test | Success |
| Neo4j Community integration | Success |
| Docker Compose build and smoke test | Success |
| Trivy filesystem scan | Success |

[CI run](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46147470384) and [Security run](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46147470395). Trivy uses `--exit-code 0`, so success confirms execution rather than absence of findings. GitHub reported PR #27 OPEN and CLEAN at verification.

F1 is resolved by effective ruleset enforcement. P1A-05 is resolved by mandatory execution evidence, effective enforcement and successful current-head results. F2 is resolved in the MVP status table. Earlier reports remain historical. No merge blocker remains on the verified SHA. Publishing these documentation changes creates a new head that needs fresh checks. Real customer data stays blocked and Phase 1B remains planned.

Verification used `gh auth status`, `gh pr view 27`, and `gh api` GETs for repository permissions, ruleset list, ruleset details, effective main rules, classic branch protection and commit check runs. Workflow triggers and the diff from the prior reviewed SHA were inspected locally. No commit, push, merge or deploy was performed.
