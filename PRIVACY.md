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

Stage 1 has not been built or device-tested at the time of this change.
