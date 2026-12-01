import gzip
import importlib.util
import io
import pathlib
import unittest
import zipfile

spec = importlib.util.spec_from_file_location(
    "verify_privacy", pathlib.Path(__file__).resolve().parents[2] / "scripts" / "verify-privacy.py")
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)


class LeanResourcesTest(unittest.TestCase):
    def inspect(self, extras=None, omit=()):
        entries = {
            "lib/arm64-v8a/libonnxruntime.so": b"x",
            "assets/rime_chinese/t9_pinyin.schema.yaml": b"x",
            "assets/rime_chinese/cyime_english.schema.yaml": b"x",
            "assets/rime_ice/rime_ice.schema.yaml": b"x",
            "assets/association/dict-words-v1": b"# cyime-dict-word-continuations-v1\n",
            "assets/rime-bundled-manifest.tsv":
                b"dummy\t1\trime_chinese/t9_pinyin.schema.yaml\tt9_pinyin.schema.yaml\n",
        }
        if extras:
            entries.update(extras)
        stream = io.BytesIO()
        with zipfile.ZipFile(stream, "w") as z:
            for name, value in entries.items():
                if name not in omit:
                    z.writestr(name, value)
        with zipfile.ZipFile(stream) as z:
            return verify.verify_lean_resources(z, {"stroke.schema.yaml"})

    def test_lean_fixture(self):
        self.assertEqual(self.inspect(), [])

    def test_accepts_gzip_word_table(self):
        errors = self.inspect({
            "assets/association/dict-words-v1.gz":
                gzip.compress(b"# cyime-dict-word-continuations-v1\n"),
        }, omit=("assets/association/dict-words-v1",))
        self.assertEqual(errors, [])

    def test_rejects_missing_word_table(self):
        errors = self.inspect(omit=("assets/association/dict-words-v1",))
        self.assertTrue(any("Required typing asset missing" in error and
                            "dict-words-v1" in error for error in errors))

    def test_rejects_invalid_word_table(self):
        errors = self.inspect({"assets/association/dict-words-v1": b"invalid"})
        self.assertIn("Invalid word continuation table header", errors)

    def test_rejects_speech_and_other_abis(self):
        errors = self.inspect({
            "lib/arm64-v8a/libsherpa-onnx-jni.so": b"x",
            "lib/x86_64/libextra.so": b"x",
        })
        self.assertTrue(any("ABIs" in error for error in errors))
        self.assertTrue(any("libsherpa" in error for error in errors))

    def test_rejects_translation_language_and_sync_assets(self):
        errors = self.inspect({
            "lib/arm64-v8a/libcytranslate.so": b"x",
            "assets/rime_japanese/japanese.schema.yaml": b"x",
            "assets/rime_chinese/stroke.schema.yaml": b"x",
            "assets/builtin-plugins/windows-clipboard.xipk": b"x",
        })
        self.assertEqual(len(errors), 4)

    def test_rejects_missing_manifest_asset(self):
        errors = self.inspect(omit=("assets/rime_chinese/t9_pinyin.schema.yaml",))
        self.assertTrue(any("Required typing asset" in error for error in errors))
        self.assertTrue(any("Rime manifest references missing" in error for error in errors))


if __name__ == "__main__":
    unittest.main()
