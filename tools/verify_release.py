"""Check an APK before archiving it. The expected fingerprint comes from a trusted source."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "dev.hydrogen.tieba"
SENSITIVE_FILES = re.compile(r"(?:^|/)(?:\.env(?:\.[^/]+)?|[^/]+\.(?:jks|keystore|p12|pfx|pem|sqlite|har|log))$", re.I)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha256(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--version", required=True)
    parser.add_argument("--code", type=int, required=True)
    parser.add_argument("--certificate", required=True, help="Trusted signer SHA-256, with optional colon separators.")
    parser.add_argument("--previous", type=Path, help="APK to compare for same-signature upgrades.")
    parser.add_argument("--lint", type=Path, default=ROOT / "app/build/reports/lint-results-release.xml")
    arguments = parser.parse_args()
    expected = arguments.certificate.replace(":", "").lower()
    require(re.fullmatch(r"[a-f0-9]{64}", expected), "Expected a SHA-256 certificate fingerprint.")
    config = json.loads((ROOT / ".tools/environment.json").read_text(encoding="utf-8"))
    tools = Path(config["android_sdk"]) / "build-tools" / config["build_tools"]
    environment = dict(os.environ, JAVA_HOME=config["java_home"])

    def run(tool, apk, *args):
        def invoke(directory, filename):
            return subprocess.check_output(
                [str(tools / tool), *args, filename], cwd=directory, env=environment,
            ).decode("utf-8", errors="replace")

        # Windows build-tools such as aapt use a narrow filename argument.
        if apk.name.isascii():
            return invoke(apk.parent, apk.name)
        with tempfile.TemporaryDirectory() as directory:
            shutil.copyfile(apk, Path(directory) / "candidate.apk")
            return invoke(directory, "candidate.apk")

    def certificate(apk):
        verification = run("apksigner.bat", apk, "verify", "--verbose", "--print-certs")
        require("Verified using v2 scheme (APK Signature Scheme v2): true" in verification, "APK v2 signature is required.")
        fingerprints = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([a-f0-9]+)", verification)
        require(len(fingerprints) == 1 and fingerprints[0] == expected, "APK signer differs from the trusted certificate.")

    def identity(apk):
        badging = run("aapt.exe", apk, "dump", "badging")
        match = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
        require(match, "Unable to read APK package identity.")
        require("application-debuggable" not in badging, "Release APK is debuggable.")
        return match[1], int(match[2]), match[3]

    apk = arguments.apk.resolve()
    require(identity(apk) == (PACKAGE, arguments.code, arguments.version), "Unexpected package name or version.")
    certificate(apk)
    if arguments.previous:
        previous_package, previous_code, _ = identity(arguments.previous.resolve())
        require(previous_package == PACKAGE and arguments.code > previous_code, "Upgrade version code must increase.")
        certificate(arguments.previous.resolve())
    run("zipalign.exe", apk, "-c", "-P", "16", "4")
    asset_root = ROOT / "app/src/main/assets"
    with zipfile.ZipFile(apk) as archive:
        require(archive.testzip() is None, "APK archive integrity check failed.")
        require(not any(SENSITIVE_FILES.search(name) for name in archive.namelist()), "APK contains a forbidden file type.")
        for directory in ("font_licenses", "third_party_licenses"):
            notices = [path for path in (asset_root / directory).rglob("*") if path.is_file()]
            require(notices, "Source notice directory is empty.")
            for notice in notices:
                name = f"assets/{notice.relative_to(asset_root).as_posix()}"
                require(name in archive.namelist() and archive.read(name) == notice.read_bytes(), f"Missing or changed notice: {name}")
    lint = ET.parse(arguments.lint).getroot()
    severity = [issue.attrib["severity"] for issue in lint.findall("issue")]
    require(not set(severity) & {"Error", "Fatal"}, "Release Lint has errors.")
    print(json.dumps({"version": arguments.version, "code": arguments.code, "size": apk.stat().st_size,
                      "sha256": sha256(apk), "signer": expected, "lint_warnings": severity.count("Warning")}, indent=2))


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.CalledProcessError, ET.ParseError, zipfile.BadZipFile) as error:
        sys.exit(str(error))
