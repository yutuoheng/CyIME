#!/usr/bin/env bash
# Run from a trusted privacy checkout only. This script never executes upstream code.
set -euo pipefail

readonly REPO="yutuoheng/CyIME"
readonly UPSTREAM="Cyletix/CyIME"
readonly UPSTREAM_URL="https://github.com/$UPSTREAM.git"
readonly DRY_RUN="${DRY_RUN:-true}"
readonly SYNC_RELEASE="${SYNC_RELEASE:-true}"
readonly -a PROTECTED=(.github/workflows .github/actions .coderabbit.yaml privacy scripts/verify-privacy.py scripts/sync-upstream.sh PRIVACY.md UPSTREAM-SYNC.md)

: "${GH_TOKEN:?GH_TOKEN required}"
: "${GITHUB_STEP_SUMMARY:?GITHUB_STEP_SUMMARY required}"
[[ "${GITHUB_REPOSITORY:-}" == "$REPO" && "${GITHUB_REF:-}" == "refs/heads/privacy" ]] || {
  echo "::error::Sync must run on the reviewed privacy branch of $REPO"
  exit 1
}
[[ "$DRY_RUN" == true || "$DRY_RUN" == false ]]
[[ "$SYNC_RELEASE" == true || "$SYNC_RELEASE" == false ]]

# No submodule recursion or hooks on the write-enabled runner.
git config core.hooksPath /dev/null
git config submodule.recurse false
git config user.name 'github-actions[bot]'
git config user.email '41898282+github-actions[bot]@users.noreply.github.com'
git fetch --no-tags origin \
  +refs/heads/main:refs/remotes/origin/main \
  +refs/heads/privacy:refs/remotes/origin/privacy
base=$(git rev-parse refs/remotes/origin/privacy)
mirror=$(git rev-parse refs/remotes/origin/main)
[[ "$(git rev-parse HEAD)" == "$base" ]] || {
  echo "::error::privacy moved during checkout; rerun from its latest revision."
  exit 1
}

git fetch --no-tags "$UPSTREAM_URL" refs/heads/main
upstream=$(git rev-parse FETCH_HEAD)
{
  printf '# CyIME upstream sync\n\n'
  printf 'Dry run: %s\n\n' "$DRY_RUN"
  printf 'Mirror: %s\n\nUpstream main: %s\n\nPrivacy: %s\n\n' "$mirror" "$upstream" "$base"
} >> "$GITHUB_STEP_SUMMARY"

if ! git merge-base --is-ancestor "$mirror" "$upstream"; then
  echo "::error::main diverged from upstream; refusing a merge or force push."
  exit 1
fi
if [[ "$mirror" != "$upstream" ]]; then
  if [[ "$DRY_RUN" == true ]]; then
    printf 'Would fast-forward main to %s.\n' "$upstream" >> "$GITHUB_STEP_SUMMARY"
  else
    # Exact upstream commit, no tags, no force, no changes to privacy.
    git push origin "$upstream:refs/heads/main"
    printf 'Fast-forwarded main to %s.\n' "$upstream" >> "$GITHUB_STEP_SUMMARY"
  fi
else
  echo 'main already matches upstream.' >> "$GITHUB_STEP_SUMMARY"
fi

if [[ "$SYNC_RELEASE" != true ]]; then
  echo 'Daily mirror only; release proposals run weekly or manually.' >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi

# Ignore model archives, nightly, Windows builds, drafts and prereleases.
# Sort semantic version components numerically, not by GitHub publish order.
tag=$(gh api --paginate --slurp "repos/$UPSTREAM/releases?per_page=100" |
  jq -r '[.[][] | select(.draft == false and .prerelease == false and
    (.tag_name | test("^v?[0-9]+\\.[0-9]+\\.[0-9]+$")))] |
    sort_by(.tag_name | ltrimstr("v") | split(".") | map(tonumber)) |
    last | .tag_name // empty')
[[ "$tag" =~ ^v?[0-9]+\.[0-9]+\.[0-9]+$ ]] || {
  echo 'No stable Android release found.' >> "$GITHUB_STEP_SUMMARY"
  exit 0
}

git fetch --no-tags "$UPSTREAM_URL" "refs/tags/$tag"
target=$(git rev-parse 'FETCH_HEAD^{commit}')
printf '\nStable Android release: %s (%s)\n\n' "$tag" "$target" >> "$GITHUB_STEP_SUMMARY"
git merge-base --is-ancestor "$target" "$upstream" || {
  echo "::error::Release tag is not on upstream main history; inspect before proceeding."
  exit 1
}
if git merge-base --is-ancestor "$target" "$base"; then
  echo 'This release is already included in privacy.' >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi

# Leave an existing proposal alone; do not overwrite or supersede manual fixes.
open_pr=$(gh pr list --repo "$REPO" --state open --base privacy --limit 100 \
  --json headRefName,url --jq '[.[] | select(.headRefName | startswith("upstream-update/"))][0].url // empty')
if [[ -n "$open_pr" ]]; then
  printf 'An upstream update is already under review: %s\n' "$open_pr" >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi

branch="upstream-update/$tag-${target:0:12}"
prior_pr=$(gh pr list --repo "$REPO" --state all --base privacy --head "$branch" \
  --limit 20 --json url,state --jq '.[0].url // empty')
if [[ -n "$prior_pr" ]]; then
  printf 'A proposal already exists for this exact release: %s\n' "$prior_pr" >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi
if git ls-remote --exit-code --heads origin "refs/heads/$branch" >/dev/null; then
  printf 'Candidate branch already exists: %s. Review it and create a PR manually; refusing to overwrite it.\n' "$branch" >> "$GITHUB_STEP_SUMMARY"
  echo "::error::Candidate branch exists without a matching PR."
  exit 1
else
  rc=$?
  if [[ "$rc" != 2 ]]; then exit "$rc"; fi
fi

scratch=$(mktemp -d)
worktree="$scratch/candidate"
cleanup() {
  git worktree remove --force "$worktree" >/dev/null 2>&1 || true
  rm -rf "$scratch"
}
trap cleanup EXIT
git worktree add --detach "$worktree" "$base"
common=$(git merge-base "$base" "$target")

# Never execute a file from the candidate checkout. Preserve all automation and
# privacy policy files, including deleted upstream workflows and new workflow names.
# The omitted upstream changes remain visible via the linked upstream comparison.
git diff --name-status "$common" "$target" -- "${PROTECTED[@]}" > "$scratch/protected-changes.txt"
if ! git -C "$worktree" merge --no-ff --no-commit "$target"; then
  git -C "$worktree" rev-parse --verify MERGE_HEAD >/dev/null || {
    echo "::error::Merge failed before producing a merge state."
    exit 1
  }
fi
for path in "${PROTECTED[@]}"; do
  if [[ -n "$(git -C "$worktree" ls-files -- "$path")" ||
        -n "$(git ls-tree "$base" -- "$path")" ]]; then
    git -C "$worktree" restore --source="$base" --staged --worktree -- "$path"
  fi
done
if ! git -C "$worktree" diff --cached --quiet "$base" -- "${PROTECTED[@]}"; then
  echo "::error::Candidate changed protected automation/policy files."
  exit 1
fi

git -C "$worktree" diff --name-only --diff-filter=U > "$scratch/conflicts.txt"
if [[ -s "$scratch/conflicts.txt" ]]; then
  {
    printf '\n## Merge conflicts — no candidate pushed\n\n'
    printf 'Upstream: https://github.com/%s/compare/%s...%s\n\n' "$UPSTREAM" "$common" "$target"
    printf '%s\n' '~~~text'
    cat "$scratch/conflicts.txt"
    printf '%s\n' '~~~'
  } >> "$GITHUB_STEP_SUMMARY"
  if [[ "$DRY_RUN" != true ]] && [[ "$(gh api "repos/$REPO" --jq '.has_issues')" == true ]]; then
    title="Upstream sync conflict: $tag (${target:0:12})"
    existing=$(gh issue list --repo "$REPO" --state open --limit 100 --json title,url |
      jq -r --arg title "$title" '[.[] | select(.title == $title)][0].url // empty')
    if [[ -z "$existing" ]]; then
      {
        printf 'Automatic merge stopped. No candidate or privacy changes were pushed.\n\n'
        printf 'Privacy base: %s\nUpstream release: %s (%s)\n\n' "$base" "$tag" "$target"
        printf 'Run: https://github.com/%s/actions/runs/%s\n\n' "$REPO" "${GITHUB_RUN_ID:-unknown}"
        printf '%s\n' 'Conflicting paths:' '~~~text'
        cat "$scratch/conflicts.txt"
        printf '%s\n' '~~~' 'Resolve manually in a separate branch and run privacy CI. Do not force-push or auto-merge.'
      } > "$scratch/issue.md"
      gh issue create --repo "$REPO" --title "$title" --body-file "$scratch/issue.md"
    fi
  fi
  echo "::error::Unresolved source merge conflicts; see workflow summary."
  exit 1
fi

# Git retains the upstream commit as the second parent, which is required for
# the next update to merge only new changes. Do not squash/rebase the update PR.
git -C "$worktree" commit -m "Merge upstream Android $tag (${target:0:12}) into privacy"
candidate=$(git -C "$worktree" rev-parse HEAD)
git merge-base --is-ancestor "$target" "$candidate"
git diff --quiet "$base" "$candidate" -- "${PROTECTED[@]}"

{
  printf '## Upstream Android release %s\n\n' "$tag"
  printf 'Release: https://github.com/%s/releases/tag/%s\n\n' "$UPSTREAM" "$tag"
  printf 'Upstream comparison: https://github.com/%s/compare/%s...%s\n\n' "$UPSTREAM" "$common" "$target"
  printf 'Privacy base: %s\nUpstream commit: %s\nCandidate: %s\n\n' "$base" "$target" "$candidate"
  printf '### Upstream changes intentionally NOT imported\n\n'
  if [[ -s "$scratch/protected-changes.txt" ]]; then
    printf '%s\n' 'Review these changes in the upstream comparison; automation/policy files remain exactly as on privacy.' '~~~text'
    cat "$scratch/protected-changes.txt"
    printf '%s\n\n' '~~~'
  else
    printf 'None in protected automation/policy paths.\n\n'
  fi
  cat <<'CHECKLIST'
### Review before merging

- [ ] Check CodeRabbit review and investigate all privacy or input regressions.
- [ ] Approve workflows to run if GitHub requires approval for the bot-created PR.
- [ ] Privacy APK CI passes (permissions, full T9 checksum, native libraries, language assets).
- [ ] Review changes to Gradle/native dependencies, manifest, plugins, logging, data storage and model URLs/checksums.
- [ ] Confirm T9, English, mixed input, prediction, clipboard and SMS code functionality.
- [ ] Review protected upstream workflow changes separately; never copy signing secrets to build jobs.

Use **Create a merge commit**, not squash or rebase, to preserve upstream ancestry. No automatic merge or signing.
CHECKLIST
} > "$scratch/pr.md"

if [[ "$DRY_RUN" == true ]]; then
  printf '\n## Would create PR from %s\n\n' "$branch" >> "$GITHUB_STEP_SUMMARY"
  cat "$scratch/pr.md" >> "$GITHUB_STEP_SUMMARY"
  git diff --stat "$base" "$candidate" >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi

# Check privacy did not change while preparing the proposal. Push a new branch
# without force. A concurrent update can still change the base; strict branch
# protection and the actual PR merge build are the final safeguards.
remote_base=$(git ls-remote --heads origin refs/heads/privacy | cut -f1)
[[ "$remote_base" == "$base" ]] || {
  echo "::error::privacy changed; rerun before pushing a candidate."
  exit 1
}
git push origin "$candidate:refs/heads/$branch"
url=$(gh pr create --repo "$REPO" --base privacy --head "$branch" \
  --title "Sync upstream Android $tag" --body-file "$scratch/pr.md") || {
  printf 'Branch %s pushed; PR creation failed. Enable Actions PR creation or create the PR manually.\n' "$branch" >> "$GITHUB_STEP_SUMMARY"
  exit 1
}
printf '\nCreated update PR: %s\n' "$url" >> "$GITHUB_STEP_SUMMARY"
