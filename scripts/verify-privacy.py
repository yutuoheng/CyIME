#!/usr/bin/env python3
"""Fail closed on privacy-critical APK properties; no third-party dependencies."""
import hashlib
import pathlib
import sys
import xml.etree.ElementTree as ET
import zipfile

ANDROID = "{http://schemas.android.com/apk/res/android}"
ROOT = pathlib.Path(__file__).resolve().parents[1]
T9_PATH = "assets/rime_chinese/t9_ngram.lm"
T9_SHA256 = "8b2bc59bfeb961afb7f4e2338c64a1d19972f9be3bc8bf43afb3c164765b91bc"
PACKAGE = "com.cyletix.cyime"


def main():
    if len(sys.argv) != 3:
        raise SystemExit("usage: verify-privacy.py APK manifest.xml")
    apk, manifest_path = sys.argv[1:]
    manifest = ET.parse(manifest_path).getroot()
    errors = []
    if manifest.get("package") != PACKAGE:
        errors.append("Application ID changed")
    allowed = {
        line.strip() for line in
        (ROOT / "privacy" / "allowed-permissions.txt").read_text(encoding="utf-8").splitlines()
        if line.strip() and not line.lstrip().startswith("#")
    }
    actual = {
        el.get(ANDROID + "name") for el in manifest
        if el.tag.startswith("uses-permission") and el.get(ANDROID + "name")
    }
    forbidden = {
        "android.permission.INTERNET", "android.permission.RECORD_AUDIO",
        "android.permission.MODIFY_AUDIO_SETTINGS", "android.permission.CAMERA",
        "android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS",
        "android.permission.REQUEST_INSTALL_PACKAGES", "android.permission.READ_SMS",
        "android.permission.SEND_SMS", "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION", "android.permission.QUERY_ALL_PACKAGES",
        "com.google.android.gms.permission.AD_ID",
    }
    for permission in sorted(actual & forbidden):
        errors.append("Forbidden permission: " + permission)
    for permission in sorted(actual - allowed):
        errors.append("Unapproved permission (review before allowing): " + permission)
    for permission in sorted({"android.permission.RECEIVE_SMS", "android.permission.VIBRATE"} - actual):
        errors.append("Required permission missing: " + permission)

    app = manifest.find("application")
    if app is None:
        errors.append("Application missing from manifest")
    else:
        for attr in ("allowBackup", "fullBackupContent"):
            if app.get(ANDROID + attr) not in ("false", "0", "0x0", "0x00000000"):
                errors.append("Android automatic backup not explicitly disabled: " + attr)
        if not app.get(ANDROID + "dataExtractionRules", "").startswith("@"):
            errors.append("No Android 12+ extraction-rules resource reference")
        for component in app.findall("service"):
            if component.get(ANDROID + "permission") == "android.permission.BIND_ACCESSIBILITY_SERVICE":
                errors.append("Unexpected accessibility service: " + str(component.get(ANDROID + "name")))
        if not any(el.get(ANDROID + "permission") == "android.permission.BIND_INPUT_METHOD"
                   for el in app.findall("service")):
            errors.append("Input method service missing")
        if not any((el.get(ANDROID + "name") or "").endswith("VerificationCodeSmsReceiver")
                   and el.get(ANDROID + "permission") == "android.permission.BROADCAST_SMS"
                   for el in app.findall("receiver")):
            errors.append("Local verification-code receiver missing or not protected")

    # Check source exclusions and the packaged reference, not OEM transfer behavior.
    rules = ET.parse(ROOT / "app/src/offline/res/xml/privacy_data_extraction_rules.xml").getroot()
    domains = {"root", "file", "database", "sharedpref", "external",
               "device_root", "device_file", "device_database", "device_sharedpref"}
    for section in ("cloud-backup", "device-transfer"):
        node = rules.find(section)
        excluded = set() if node is None else {
            el.get("domain") for el in node.findall("exclude") if el.get("path") == "."
        }
        if not domains.issubset(excluded) or (node is not None and node.findall("include")):
            errors.append("Incomplete automatic backup exclusion: " + section)

    try:
        with zipfile.ZipFile(apk) as archive, archive.open(T9_PATH) as model:
            digest = hashlib.sha256()
            for chunk in iter(lambda: model.read(1024 * 1024), b""):
                digest.update(chunk)
            if digest.hexdigest() != T9_SHA256:
                errors.append("Full T9 model checksum mismatch")
    except (KeyError, OSError, zipfile.BadZipFile) as exc:
        errors.append("Cannot verify full T9 model: " + str(exc))

    if errors:
        for error in errors:
            print("ERROR: " + error, file=sys.stderr)
        return 1
    print("Privacy APK manifest, permission allowlist, backup policy and T9 checksum passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
