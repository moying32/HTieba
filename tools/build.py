import argparse
import json
import os
import re
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description="Validate the Android build environment.")
    parser.add_argument("command", choices=["smoke", "app", "release", "wrapper", "check"])
    parser.add_argument("--signing", choices=["preview", "managed"], help="Required for a signed release build.")
    parser.add_argument("--offline", action="store_true")
    arguments = parser.parse_args()
    if (arguments.command == "release") != bool(arguments.signing):
        parser.error("Use --signing preview or --signing managed with release only.")
    configuration = json.loads((ROOT / ".tools" / "environment.json").read_text(encoding="utf-8"))
    environment = os.environ.copy()
    environment.update({
        "JAVA_HOME": configuration["java_home"],
        "ANDROID_HOME": configuration["android_sdk"],
        "ANDROID_SDK_ROOT": configuration["android_sdk"],
        "GRADLE_USER_HOME": str(ROOT / ".tools" / "gradle-home"),
        "ANDROID_USER_HOME": str(ROOT / ".tools" / "android-user"),
    })
    project = ROOT / "tools" / "smoke" if arguments.command == "smoke" else ROOT
    variant = "release" if arguments.command == "release" else "debug"
    sdk_path = configuration["android_sdk"].replace("\\", "/").replace(":", "\\:")
    (project / "local.properties").write_text(f"sdk.dir={sdk_path}\n", encoding="utf-8", newline="\n")
    task = "wrapper" if arguments.command == "wrapper" else "assembleRelease" if variant == "release" else "assembleDebug"
    command = [str(Path(configuration["gradle"]["path"]) / "bin" / "gradle.bat"),
               "--no-daemon", "--console=plain", "--stacktrace", task]
    if arguments.offline:
        command.insert(1, "--offline")
    if arguments.signing:
        command += [f"-Phtieba{arguments.signing.title()}Signing=true", "lintRelease"]
    if arguments.command == "check":
        command[-1:] = ["exportDebugTestClasspath", "lintRelease"]
    if arguments.signing == "managed":
        command.remove("--stacktrace")
        command += ["--no-configuration-cache", "--no-build-cache"]
    subprocess.run(command, cwd=project, env=environment, check=True)
    if arguments.command == "check":
        classpath = (ROOT / "app/build/theme-test-classpath.txt").read_text(encoding="utf-8")
        tests = []
        for source in sorted((ROOT / "app/src/test/java").rglob("*Test.kt")):
            text = source.read_text(encoding="utf-8")
            package = re.search(r"^package ([.\w]+)", text, re.M)
            if package:
                tests.extend(f"{package[1]}.{name}" for name in re.findall(r"^class (\w+Test)\b", text, re.M))
        if not tests:
            raise RuntimeError("No JVM test classes found.")
        # A manifest classpath keeps the Windows command line short. File URIs
        # also preserve workspace paths regardless of the Java launcher's locale.
        paths = [Path(path).resolve() for path in classpath.split(os.pathsep) if path]
        urls = " ".join(path.as_uri() + ("/" if path.is_dir() else "") for path in paths)
        class_path = "Class-Path: " + urls
        manifest = "Manifest-Version: 1.0\r\n" + class_path[:70]
        for offset in range(70, len(class_path), 69):
            manifest += "\r\n " + class_path[offset:offset + 69]
        manifest += "\r\n\r\n"
        with tempfile.TemporaryDirectory(prefix="htieba-jvm-", dir=ROOT / "app" / "build") as temp:
            classpath_jar = Path(temp) / "classpath.jar"
            with zipfile.ZipFile(classpath_jar, "w") as jar:
                jar.writestr("META-INF/MANIFEST.MF", manifest)
            subprocess.run([str(Path(configuration["java_home"]) / "bin/java.exe"), "-cp", str(classpath_jar),
                            "org.junit.runner.JUnitCore", *tests], cwd=ROOT, env=environment, check=True)
    if arguments.command in ("wrapper", "check"):
        return
    apk = project / "app" / "build" / "outputs" / "apk" / variant / f"app-{variant}.apk"
    if not apk.is_file():
        raise RuntimeError("The build completed without producing an APK.")
    sdk = Path(configuration["android_sdk"])
    signer = sdk / "build-tools" / configuration["build_tools"] / "apksigner.bat"
    subprocess.run([str(signer), "verify", "--verbose", str(apk)], env=environment, check=True)
    print(f"Verified APK: {apk}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, subprocess.CalledProcessError) as error:
        print(f"Build verification failed: {error}", file=sys.stderr)
        sys.exit(1)
