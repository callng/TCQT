"""Build the standalone Linux bot with PyInstaller and the dependencies in requirements.txt."""

import argparse
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--private", action="store_true", help="将模块验证密钥预填到压缩包内的 config.ini")
    args = parser.parse_args()
    if sys.platform != "linux":
        raise SystemExit("请在 Linux 上构建，可使用 WSL。")

    source = Path(__file__).resolve().parent
    output = source.parent / "build" / "outputs"
    output.mkdir(parents=True, exist_ok=True)
    name = f"tcqt-gate-linux-{platform.machine()}"
    config = (source / "config.example.ini").read_text(encoding="utf-8")
    if args.private:
        key = os.getenv("TCQT_GROUP_KEY", "").strip()
        if not key and (source / "group.key").exists():
            key = (source / "group.key").read_text(encoding="ascii").strip()
        if not re.fullmatch("[0-9a-fA-F]{64}", key):
            raise SystemExit("私有包需要 TCQT_GROUP_KEY 或 group.key")
        config = config.replace("group_key =", f"group_key = {key}")

    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run([
            sys.executable, "-m", "PyInstaller", "--onefile", "--name", "tcqt-gate",
            "--log-level", "WARN", str(source / "bot.py"),
        ], cwd=tmp, check=True)
        binary = Path(tmp) / "dist" / "tcqt-gate"
        subprocess.run([binary, "--help"], check=True, stdout=subprocess.DEVNULL)
        shutil.copy2(binary, output / name)
        settings = Path(tmp) / "config.ini"
        settings.write_text(config, encoding="utf-8")
        settings.chmod(0o600)
        archive = output / (name + ("-private" if args.private else "") + ".tar.gz")
        with tarfile.open(Path(tmp) / archive.name, "w:gz") as package:
            for path in (binary, settings):
                entry = package.gettarinfo(str(path), f"tcqt-gate/{path.name}")
                entry.uid = entry.gid = 0
                entry.uname = entry.gname = ""
                with path.open("rb") as file:
                    package.addfile(entry, file)
        if args.private:
            (Path(tmp) / archive.name).chmod(0o600)
        shutil.copy2(Path(tmp) / archive.name, archive)
        print(archive)


if __name__ == "__main__":
    main()
