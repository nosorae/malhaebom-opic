"""캐릭터 모델(avatar.vrm)이 없으면 릴리스 빌드가 멈추는지 본다(#397). 실행: python3 -m unittest scripts/test_release_avatar.py"""
import os
import re
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PBXPROJ = ROOT / "apps/opic/iosApp/iosApp.xcodeproj/project.pbxproj"
GRADLE = ROOT / "apps/opic/androidApp/build.gradle.kts"


def kotlin_phase_script():
    text = PBXPROJ.read_text()
    m = re.search(r'name = "Compile Kotlin Framework";.*?shellScript = "((?:[^"\\]|\\.)*)";', text, re.S)
    return m.group(1).encode().decode("unicode_escape")


def run_ios_phase(configuration, with_model):
    with tempfile.TemporaryDirectory() as src:
        (Path(src) / "iosApp").mkdir()
        if with_model:
            (Path(src) / "iosApp/avatar.vrm").write_bytes(b"x")
        # Gradle 호출 앞에서 끝나게 Xcode IDE 건너뛰기 변수를 켠다. 모델 검사는 그보다 먼저 돈다
        env = dict(os.environ, CONFIGURATION=configuration, SRCROOT=src, OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED="YES")
        return subprocess.run(["sh", "-c", kotlin_phase_script()], env=env, capture_output=True, text=True)


class IosReleaseAvatarTest(unittest.TestCase):
    def test_release_without_model_fails_and_names_fetch_script(self):
        result = run_ios_phase("Release", with_model=False)
        self.assertNotEqual(0, result.returncode)
        self.assertIn("scripts/avatar/fetch_model.sh", result.stdout + result.stderr)

    def test_release_with_model_passes(self):
        self.assertEqual(0, run_ios_phase("Release", with_model=True).returncode)

    def test_debug_without_model_passes(self):
        self.assertEqual(0, run_ios_phase("Debug", with_model=False).returncode)


class AndroidReleaseAvatarTest(unittest.TestCase):
    def test_release_packaging_checks_model(self):
        text = GRADLE.read_text()
        for task in ("packageRelease", "packageReleaseBundle"):
            self.assertIn(f'"{task}"', text)
        self.assertIn("scripts/avatar/fetch_model.sh", text)


if __name__ == "__main__":
    unittest.main()
