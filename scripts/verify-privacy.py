#!/usr/bin/env python3
"""Fail closed on privacy-critical APK properties; no third-party dependencies."""
import gzip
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


def verify_lean_resources(archive, excluded_names):
    """Inspect actual ZIP entries; no trust in APK filename or build flags."""
    errors = []
    names = set(archive.namelist())
    libs = {name for name in names if name.startswith("lib/") and name.endswith(".so")}
    abis = {name.split("/")[1] for name in libs}
    if abis != {"arm64-v8a"}:
        errors.append("Unexpected native ABIs: " + ", ".join(sorted(abis)))
    if "lib/arm64-v8a/libonnxruntime.so" not in names:
        errors.append("Required Rime-linked ONNX runtime missing")
    forbidden_libraries = {"libcytranslate.so", "libCyAzooKey.so", "libopencv_java4.so"}
    forbidden_roots = ("assets/rime_japanese/", "assets/rime_letters/",
                       "assets/azookey/", "assets/plugin-market/", "assets/ppocr-v5/")
    for name in sorted(names):
        filename = name.rsplit("/", 1)[-1]
        if name in libs and (filename in forbidden_libraries or filename.startswith("libsherpa-onnx")):
            errors.append("Excluded native library present: " + name)
        if name.startswith(forbidden_roots) and not name.endswith("/"):
            errors.append("Excluded asset present: " + name)
        if name.startswith("assets/") and (filename in excluded_names or
                filename in {"silero_vad.onnx", "windows-clipboard.xipk"}):
            errors.append("Excluded asset present: " + name)

    manifest_name = "assets/rime-bundled-manifest.tsv"
    required = {
        "assets/rime_chinese/t9_pinyin.schema.yaml",
        "assets/rime_chinese/cyime_english.schema.yaml",
        "assets/rime_ice/rime_ice.schema.yaml",
        manifest_name,
    }
    for name in sorted(required - names):
        errors.append("Required typing asset missing: " + name)

    # AAPT strips the .gz suffix and expands these text assets when packaging.
    # Match NgramFusionEngine.openTextAsset: plain text first, gzip fallback.
    word_table = "assets/association/dict-words-v1"
    if word_table not in names and word_table + ".gz" not in names:
        errors.append("Required typing asset missing: " + word_table + " (or .gz)")
    else:
        try:
            if word_table in names:
                with archive.open(word_table) as table:
                    header = table.readline(256)
            else:
                with archive.open(word_table + ".gz") as compressed, gzip.GzipFile(fileobj=compressed) as table:
                    header = table.readline(256)
            if not header.startswith(b"# cyime-dict-word-continuations-v1"):
                errors.append("Invalid word continuation table header")
        except (OSError, EOFError) as exc:
            errors.append("Cannot read word continuation table: " + str(exc))

    if manifest_name in names:
        for line in archive.read(manifest_name).decode("utf-8").splitlines():
            if not line:
                continue
            fields = line.split("\t")
            if len(fields) != 4:
                errors.append("Malformed Rime asset manifest row")
                continue
            _, size, source, _ = fields
            name = "assets/" + source
            if name not in names:
                errors.append("Rime manifest references missing APK asset: " + name)
            elif not size.isdigit() or archive.getinfo(name).file_size != int(size):
                errors.append("Rime manifest size mismatch: " + name)
    return errors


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
            excluded_names = {
                line.strip() for line in
                (ROOT / "privacy" / "excluded-rime-assets.txt").read_text(encoding="utf-8").splitlines()
                if line.strip() and not line.lstrip().startswith("#")
            }
            errors.extend(verify_lean_resources(archive, excluded_names))
            print("APK largest compressed entries (MiB):")
            for entry in sorted(archive.infolist(), key=lambda it: it.compress_size, reverse=True)[:15]:
                print(f"  {entry.compress_size / 1024**2:7.2f}  {entry.filename}")
    except (KeyError, OSError, zipfile.BadZipFile) as exc:
        errors.append("Cannot verify full T9 model: " + str(exc))

    if errors:
        for error in errors:
            print("ERROR: " + error, file=sys.stderr)
        return 1
    print("Privacy APK permissions, backup policy, ARM64, lean resources and full T9 checksum passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
