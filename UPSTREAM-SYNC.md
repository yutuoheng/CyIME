# CyIME upstream maintenance

## Branches and cadence

- `main` is an exact fast-forward mirror of Cyletix/CyIME main (no local commits or force pushes).
- `privacy` is the default, reviewed, installable edition. Keep the same package ID and signing key.
- `upstream-update/<tag>-<sha>` contains a proposed merge of a stable Android release.
- GitHub Actions mirrors upstream twice daily at 16:23 and 18:23 UTC
  (08:23 and 10:23 PST / 09:23 and 11:23 PDT). The second window provides
  a fallback for a delayed or missed scheduled event. Both Sunday windows,
  and manual invocations, also check stable Android releases.
  Non-Android tags, drafts and prereleases are ignored. One open update PR at a time.
- Existing candidate branches and previously closed proposals for the same tag/commit
  are never overwritten automatically. A rejected release can be reconsidered manually.

## One-time repository settings

1. Settings > Actions > General: allow GitHub Actions to create and approve pull requests.
   Keep the default token read-only; this workflow requests specific write scopes.
   No auto-approval or auto-merge is implemented.
2. Settings > General > Features: enable Issues if you want a deduplicated conflict Issue.
   Otherwise the workflow fails visibly and reports conflict paths in its run summary.
3. Install CodeRabbit's GitHub App for this repository only. Configuration is in
   .coderabbit.yaml. If review is skipped, request it with `@coderabbitai review`.
4. Protect privacy via Settings > Rules > Rulesets or Settings > Branches:
   require PRs, require the `build` check from Build CyIME Privacy, require the
   branch to be up to date, block force pushes and deletion. Do not require a
   second human approval if you are the sole maintainer. Keep merge commits allowed.
   Do not require linear history: update PRs must use merge commits.
5. In Settings > Environments > apk-signing, restrict deployment to the exact privacy
   branch, require a human reviewer, and retain the existing signing secrets.
   Store signing secrets only in this environment, never as ordinary repository secrets.
6. On the Actions page disable inherited Build and Test APK, CyIME Nightly Build,
   release, labeler, stale and Full Test Suite workflows if still listed/enabled.
   Their files are removed from privacy but remain on the upstream main mirror.
   Avoid manually running the upstream mirror's workflows with signing secrets.

The connector cannot change these administration or app installation settings.
GitHub may also require enabling scheduled workflows in a fork, and may disable
schedules in inactive public repositories. Inspect Actions periodically.
If manual runs succeed but no schedule events appear, confirm that the workflow
is enabled and that both cron windows have elapsed. A repository maintainer can
edit the cron expressions on the default branch to refresh scheduling. Keep the
Sunday expression in SYNC_RELEASE identical to the Sunday cron expression.
Scheduled events are best-effort; if they still do not arrive, inspect GitHub's
scheduler state via the UI/API or contact GitHub Support.

## First run

After merging the maintenance PR, open Actions > Sync CyIME Upstream > Run workflow.
Select privacy and leave dry_run checked. It fetches the official commits and
simulates a merge without pushing branches or creating PRs/issues. Review the
summary. On the next manual run uncheck dry_run, or let the weekly schedule run.

A run uses only its own ephemeral GITHUB_TOKEN. GitHub may require an explicit
approval of pull-request workflows created with that token; select
**Approve workflows to run** in the update PR. This intentionally avoids an
extra long-lived PAT or GitHub App private key. If a push to main is rejected
because the mirror diverged or workflow-file write permissions are insufficient,
the run stops. Review the exact error and use GitHub's Sync fork on main if
appropriate; never force push. No job automatically approves or merges a PR.

## Updating and resolving conflicts

Read the update PR description, which includes the upstream release/comparison
and a list of upstream automation/policy changes deliberately omitted. The
sync script retains .github/workflows, .github/actions, .coderabbit.yaml,
privacy/, its own script, verify-privacy.py, PRIVACY.md and UPSTREAM-SYNC.md exactly as on privacy.
Review omitted changes separately as needed. The privileged sync job never
executes candidate source, Gradle, submodule code or hooks.

If source conflicts remain, no candidate is pushed; inspect the failed sync
run summary or conflict Issue (if enabled). Create a separate branch from the
latest privacy, merge the exact upstream release commit, preserve the protected
paths and resolve only real conflicts. Then open a PR and run privacy CI.
If PR creation failed after the branch push, use that branch for a manual PR
or delete it after review before rerunning. The sync job does not overwrite it.

Review new permissions, exported components, dependency/model download changes,
plugin paths, logging, backup and input compatibility. The fixed full T9 model
URL/hash is intentionally retained; upgrade it in a reviewed change only.
CI checks the actual APK but is not a complete runtime privacy audit.

After successful CI and review, **Create a merge commit**. Do not squash or
rebase upstream update PRs: their upstream parent is used to determine which
release has already been included. For formal APKs run Build CyIME Privacy
manually on privacy and approve apk-signing. No PR or sync job receives signing
secrets. Download the single-file `CyIME-Privacy.apk` artifact (no ZIP wrapper)
and install over the existing app after checking the signing certificate and
version. The signing job summary includes the APK hash and certificate fingerprint. Retain the last known-good APK.

## Limitations

Automation and CodeRabbit configuration need a real run after merge, plus
repository-level setup. CodeRabbit's availability and review depth depend
on installation and plan; its findings are advisory. A local APK test is
still necessary. This automation does not resolve source conflicts itself,
publish signed APKs automatically, or bypass any required approvals.
