"""Verify the Xposed APK and the flashable Zygisk ZIP produced by the same build."""
import argparse
import hashlib
import io
import lzma
import re
import tarfile
from pathlib import Path
from zipfile import ZIP_STORED, ZipFile


BOOTSTRAP = {"module.prop", "customize.sh", "META-INF/com/google/android/update-binary",
             "META-INF/com/google/android/updater-script"}
RUNTIME = {"main.apk", "payload.sha256", "injector.sha256", "zygisk/arm64-v8a.so", "payload.sh",
           "post-fs-data.sh", "uninstall.sh", "hotinstall.sh", "share-logs.sh", "open-link.sh",
           "logshare.dex", "logshare.dex.sha256", "webroot/index.html"}
XPOSED = {"assets/xposed_init", "META-INF/xposed/java_init.list", "META-INF/xposed/module.prop",
          "META-INF/xposed/scope.list"}
APP = {"AndroidManifest.xml", "classes.dex", "resources.arsc", "lib/arm64-v8a/libtcqtmem.so",
       "lib/arm64-v8a/libtcqtrecall.so", "lib/arm64-v8a/libdexkit.so"}


def verify_apk(package: ZipFile, *, xposed: bool):
    assert package.testzip() is None, "APK CRC mismatch"
    names = set(package.namelist())
    assert len(names) == len(package.namelist()), "Duplicate APK entry"
    assert APP <= names, f"Missing app entries: {APP - names}"
    assert not names & (BOOTSTRAP | RUNTIME), "Module installer files in APK"
    assert not any(n.startswith(("webroot/", "zygisk/", "payload/")) or
                   n.endswith(("/libtcqtzygisk.so", ".xz")) for n in names)
    loaders = b"".join(package.read(n) for n in names if re.fullmatch(r"classes(?:\d+)?\.dex", n))
    prefix = b"Lcom/owo233/tcqt/loader/"
    if xposed:
        assert XPOSED <= names, f"Missing Xposed metadata: {XPOSED - names}"
        assert prefix + b"legacy/LegacyHookEntry;" in loaders
        assert prefix + b"modern/ModernHookEntry;" in loaders
        assert prefix + b"zygisk/" not in loaders, "Zygisk classes in Xposed APK"
    else:
        assert not XPOSED & names, "Xposed metadata in Zygisk payload"
        assert prefix + b"zygisk/ZygiskEntry;" in loaders
        assert prefix + b"zygisk/LogShare;" not in loaders, "Duplicate standalone LogShare"
        assert prefix + b"legacy/" not in loaders and prefix + b"modern/" not in loaders


def verify(apk: Path, module: Path):
    with ZipFile(apk) as package:
        verify_apk(package, xposed=True)
    with ZipFile(module) as outer:
        assert outer.testzip() is None, "Module ZIP CRC mismatch"
        assert sorted(outer.namelist()) == sorted(BOOTSTRAP | {"module.tar.xz"})
        assert b"@VERSION" not in outer.read("module.prop")
        assert outer.getinfo("module.tar.xz").compress_type == ZIP_STORED
        data = outer.read("module.tar.xz")
        # XZ stream header, CRC32 check, then one LZMA2 filter with dictionary property 28 (64 MiB).
        assert data[:8] == b"\xfd7zXZ\x00\x00\x01" and data[13:17] == b"\x00\x21\x01\x1c", \
            "Expected XZ with CRC32 and a 64 MiB LZMA2 dictionary"
        with tarfile.open(fileobj=io.BytesIO(lzma.decompress(data)), mode="r:") as archive:
            names = set(archive.getnames())
            assert len(archive.getnames()) == len(names), "Duplicate tar entry"
            assert RUNTIME <= names, f"Missing module files: {RUNTIME - names}"
            helper = archive.extractfile("logshare.dex").read()
            injector = archive.extractfile("zygisk/arm64-v8a.so").read()
            payload = archive.extractfile("main.apk").read()
            for content, digest in ((payload, "payload.sha256"), (injector, "injector.sha256"),
                                    (helper, "logshare.dex.sha256")):
                assert hashlib.sha256(content).hexdigest() == archive.extractfile(digest).read().decode().strip(), digest
            assert helper.startswith(b"dex\n") and b"Lcom/owo233/tcqt/loader/zygisk/LogShare;" in helper
            assert len(re.findall(rb"TCQT_INJECTOR_ID_V1=[0-9a-f]{64}", injector)) == 1
            with ZipFile(io.BytesIO(payload)) as package:
                verify_apk(package, xposed=False)
    for path in (apk, module):
        print(f"PASS {path.name} ({path.stat().st_size:,} bytes) sha256={hashlib.sha256(path.read_bytes()).hexdigest()}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("module", type=Path)
    args = parser.parse_args()
    verify(args.apk, args.module)
