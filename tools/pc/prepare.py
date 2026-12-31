"""Fetch locked ARM64 headers and libraries for the optional PC build on Windows."""
import hashlib
import io
import json
import subprocess
import tarfile
from pathlib import Path


def fetch(path, url, expected):
    if not path.exists():
        subprocess.run(["curl.exe", "-fsSL", "--proto", "=https", "--retry", "2",
                        "--max-time", "240", url, "-o", str(path)], check=True)
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise ValueError(f"SHA-256 mismatch for {path}. Check the cache before retrying.")


def payload(deb):
    with deb.open("rb") as stream:
        if stream.read(8) != b"!<arch>\n":
            raise ValueError(deb)
        while header := stream.read(60):
            size = int(header[48:58])
            if header.startswith(b"data.tar."):
                return io.BytesIO(stream.read(size))
            stream.seek(size + size % 2, 1)
    raise ValueError(deb)


def unpack(deb):
    dest = Path("native").resolve()
    prefix = "data/data/com.termux/files/usr/"
    with tarfile.open(fileobj=payload(deb), mode="r:*") as archive:
        for member in archive:
            name = member.name.removeprefix("./")
            if not member.isfile() or not name.startswith(prefix):
                continue
            name = name[len(prefix):]
            if not name.startswith(("include/", "lib/")) or name.endswith((".a", ".la")):
                continue
            path = dest / name
            if ":" in name or "\\" in name or not path.resolve().is_relative_to(dest):
                raise ValueError(name)
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(archive.extractfile(member).read())


if __name__ == "__main__":
    tools = Path(__file__).resolve().parent
    if Path.cwd().resolve() != (tools.parents[1] / ".local/sanz-pc").resolve():
        raise SystemExit("Run tools/pc/build.ps1 from the repository.")
    lock = json.loads((tools / "packages.json").read_text(encoding="utf-8"))
    for key, package in lock.items():
        deb = Path(key + ".deb")
        fetch(deb, package["source"], package["sha256"])
        unpack(deb)
    zig = "zig-x86_64-windows-0.14.1"
    fetch(Path("cc.zip"), f"https://ziglang.org/download/0.14.1/{zig}.zip",
          "554f5378228923ffd558eac35e21af020c73789d87afeabf4bfd16f2e6feed2c")
    if not Path(zig, "zig.exe").is_file() or not Path(zig, "lib/include/stddef.h").is_file():
        subprocess.run(["tar.exe", "-xf", "cc.zip", zig + "/zig.exe", zig + "/lib"], check=True)
