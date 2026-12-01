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

## Upstream maintenance

Keep main tracking upstream; propose changes to privacy in a separate branch/PR.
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

These changes have not yet been built or device-tested. Keep the last known-good APK until the CI and phone tests pass.
