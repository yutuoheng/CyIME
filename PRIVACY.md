# CyIME Privacy Edition

This fork targets a locally operated Chinese/English Android keyboard, built
with `assembleOffline -PbundleModels=false -PdevTools=false`. The full T9
language model is downloaded and checksum-verified by the existing workflow.
Keep the package ID, signing identity, and input compatibility unchanged.

## Required

- Chinese T9 input, full phrase model, Rime dictionaries, correction and association.
- Chinese/English switching and mixed input; English input and local learning.
- Local text/image clipboard, pinning and history; local SMS verification code suggestions.
- Themes, symbols, emoji, haptics, explicit local backup/import/export.

## Forbidden

- Internet access, advertising (including fake launch-ad UI), analytics and telemetry.
- Remote AI, model/plugin/update downloads, cross-device clipboard or SMS-code relay.
- System cloud backup and automatic device-transfer backup.
- Microphone, camera, contacts, location, SMS history/send and APK installation permissions.
- Voice, handwriting, OCR, translation and caption entry points in the eventual edition.

## Stage 1: Android boundary hardening

The offline manifest overlay removes forbidden permissions and the call-caption
accessibility-service registration, disables Auto Backup, and uses explicit
cloud/device-transfer exclusion rules. SMS reception, media permissions and
dictionary preparation remain available. Network-state permissions are retained
pending an audit of connectivity-dependent initialization; INTERNET remains removed.

The Android permission boundary is not a full privacy audit. Feature code,
menus, local diagnostics and third-party dependencies may still be present.
Do not infer absence of code or functional testing from the manifest.
OEM backup behavior requires device validation. Local exports are intentional
and are not affected by these automatic-backup restrictions.

## Stage 2: Minimal runtime and UI

`PrivacyEdition` uses the existing offline build type as the feature policy.
Automatic model downloading and updating, app update checks/install, device
hosting/discovery, SMS relay, speech and saved sync preferences are disabled
at runtime for offline builds. The fake launch-ad easter egg is disabled (it
is an optional local joke, not evidence of a real advertising SDK).

The main settings page and toolbar omit unused speech/handwriting/OCR/caption
and market entry points; clipboard and SMS settings retain local features
while hiding their sync controls. The core Rime engine and model assets are
unchanged. Some secondary pages, installed plugins, code, native libraries
and diagnostic logs remain; this is deliberately not a full feature deletion
or an assertion that all unreachable code was removed by R8. The upstream
source is kept where feasible to minimize future merge conflicts.

## Stage 3: Build verification

The PR/manual build verifies the actual APK manifest and T9 hash with
`scripts/verify-privacy.py`. The initial permission allowlist is derived from
the reviewed source manifest, not from a successfully inspected APK; review
any transitive permissions reported by the first run rather than blindly
allowing them. Automatic cloud/transfer exclusion rules are checked at source
level, and the manifest is checked for a rules reference. OEM behavior still
needs testing. Only a manual run of the protected privacy branch can proceed
to the existing signing environment. No signing secrets are needed for PR CI.

The signed deliverable is a single `CyIME-Privacy.apk` artifact, downloaded
without an extra ZIP wrapper. The signing job summary records its checksum,
public signing-certificate fingerprint and permissions. The unsigned artifact
remains an intermediate between isolated build and sign jobs.

The offline edition recognizes this fork's existing pinned public signing
certificate separately from upstream official certificates. Unknown or extra
signers still trigger the integrity warning. The signing job rejects a different
certificate rather than publishing an APK that cannot upgrade the existing app.
A deliberate future signer change requires reviewing both pins and the upgrade
path; do not rotate the key merely to suppress a warning.

## Stage 4: Lean ARM64 Chinese/English build

The workflow now enables three opt-in Gradle properties:

- `privacyArm64Only=true`: native build and APK split target arm64-v8a only; no universal APK.
  The upstream ONNX dependency download may still fetch the multi-ABI AAR.
- `privacyMinimalLanguages=true`: skip Japanese dictionary/converter and
  Cangjie/stroke table preparation; exclude independent Japanese, other letter-language,
  Cangjie, quick and stroke assets from APK and bundled manifest. Keep shared pinyin
  dictionaries, OpenCC, correction dependencies, English and full T9 model. Only
  T9, 26-key pinyin (fallback), direct English and English-word mode are selectable.
  Wubi schemes are normally market/import resources, not shipped independent dictionaries.
  Hide double pinyin, 14-key and Zhuyin profiles without deleting shared source assets.
  Disable the device recommendation wizard to avoid unintended model changes.
  Existing user-imported files are not erased; other profiles become unavailable.
- `privacyLeanRuntime=true`: skip offline translation and built-in clipboard-sync
  preparation, omit market/sync assets, Sherpa JNI and VAD, keep the speech AAR
  compilation API and the Rime-linked ONNX runtime. Prevent speech-manager initialization.
  Deny third-party plugin installation and execution at both installer and lifecycle
  boundaries while retaining the framework's empty-state API. Existing plugin data
  is not deleted. Preserve built-in emoji, local clipboard and local backup.
  Force sensitive clipboard history capture off (system-marked or password-field data);
  old stored entries are not proactively erased. Disable persistent FileLogger startup
  and its flusher; error/warning logcat and native diagnostic logs may remain.

The APK verifier also checks the native ABI, excluded libraries/assets, required
typing assets and Rime manifest references. It prints the largest compressed
entries for future measured size comparisons. Synthetic verifier tests run before
the APK build. Device tests remain mandatory, especially first-run deployment,
T9/English switching, prediction, clipboard images, local backup and SMS codes.
These optimizations preserve source/API compatibility where practical; they do not
constitute a full dependency or privacy audit.

## Upstream maintenance

See [UPSTREAM-SYNC.md](UPSTREAM-SYNC.md) for setup, manual dry runs, conflict
recovery and review requirements. The sync automation only fast-forwards main
and opens candidate PRs from privacy; it never updates privacy itself.
Only stable Android releases are proposed weekly (or on manual request).
Use merge commits, not squash or rebase, for update PRs. Keep the official
upstream history in main and preserve fork automation/policy in privacy.

Do not merge unreviewed upstream CI, dependency or permission changes.
Preserve privacy-only overlays and separate commits. Review new permissions,
dependencies, exported components, data flow, backups and update scripts.
Do not expose signing secrets to unreviewed build code. Never skip the model
checksum. If uncertain or tests fail, keep the last known-good version.

## Verification before merge

- Build an unsigned offline APK and inspect the final merged manifest.
- Verify required input, clipboard and SMS functionality on the phone.
- Confirm forbidden permissions are absent and cloud/transfer rules are effective.
- Verify no call-caption accessibility service is registered.
- Confirm the full T9 model checksum and package identity are unchanged.
- Review new dependencies and code before signing.
- Test fresh install, keyboard activation, upgrade, themes and local export/import.

The initial lean build was compiled and accepted by its owner. Every subsequent update still requires CI and phone validation; retain the last known-good APK.
