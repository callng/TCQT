"""Build a flashable module ZIP with a solid XZ-compressed runtime."""
import hashlib
import io
import lzma
import sys
import tarfile
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


def package(module: Path, payload: Path, output: Path):
    files = {path.relative_to(module).as_posix(): path
             for path in sorted(module.rglob("*")) if path.is_file()}
    files["main.apk"] = payload
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(output, "w") as outer:
        # Module managers read these before they hand control to customize.sh.
        for name in ("module.prop", "customize.sh", "META-INF/com/google/android/update-binary",
                     "META-INF/com/google/android/updater-script"):
            data = files.pop(name).read_bytes().replace(b"\r\n", b"\n")
            outer.writestr(ZipInfo(name), data, compress_type=ZIP_DEFLATED, compresslevel=9)

        filters = [{"id": lzma.FILTER_LZMA2, "preset": 9 | lzma.PRESET_EXTREME,
                    "dict_size": 64 * 1024 * 1024}]
        # CRC32 is supported by the XZ Embedded decoder used in BusyBox.
        with outer.open(ZipInfo("module.tar.xz"), "w") as entry, \
                lzma.LZMAFile(entry, "w", format=lzma.FORMAT_XZ, check=lzma.CHECK_CRC32,
                              filters=filters) as compressed, \
                tarfile.open(fileobj=compressed, mode="w|", format=tarfile.USTAR_FORMAT) as archive:
            for name, path in files.items():
                info = tarfile.TarInfo(name)
                info.size = path.stat().st_size
                with path.open("rb") as source:
                    archive.addfile(info, source)
            for name, path in (("payload.sha256", payload), ("injector.sha256", files["zygisk/arm64-v8a.so"])):
                digest = hashlib.sha256(path.read_bytes()).hexdigest().encode("ascii")
                info = tarfile.TarInfo(name)
                info.size = len(digest)
                archive.addfile(info, io.BytesIO(digest))


if __name__ == "__main__":
    package(*(Path(arg) for arg in sys.argv[1:]))
