#!/usr/bin/env python3
"""Make a private Minecraft folder (the layout of the official launcher) that `horizon-launcher prepare` can read.

Usage: python3 -I minecraft_dir.py <minecraft version> <target folder>

Each file comes from the first place that has it with the correct SHA-1:
  1. the target folder, 2. the Gradle caches and the official launcher's folder (read only), 3. Mojang's servers.
The script checks every SHA-1. It never changes the source folders. It writes one summary line per kind of file.
"""
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import urllib.request

HOME = Path.home()
OFFICIAL = HOME / "Library/Application Support/minecraft"
CACHES = HOME / ".gradle/caches"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
ASSET_STORES = [OFFICIAL / "assets", CACHES / "fabric-loom/assets", CACHES / "neoformruntime/assets"]


def sha1(path):
    with open(path, "rb") as file:
        return hashlib.file_digest(file, "sha1").hexdigest()


def fetch(url):
    if not url.startswith("https://"):
        sys.exit(f"refused URL: {url}")
    with urllib.request.urlopen(url, timeout=60) as reply:
        return reply.read()


def place(target, wanted, sources, url):
    """Put one file at `target`. Return where it came from."""
    if target.is_file() and sha1(target) == wanted:
        return "kept"
    target.parent.mkdir(parents=True, exist_ok=True)
    for source in sources:
        if source.is_file() and sha1(source) == wanted:
            # `cp -c` makes an APFS clone: it uses no more disk space.
            subprocess.run(["cp", "-c", str(source), str(target)], check=True)
            return "disk"
    data = fetch(url)
    if hashlib.sha1(data).hexdigest() != wanted:
        sys.exit(f"wrong SHA-1 from {url}")
    part = target.with_name(target.name + ".part")
    part.write_bytes(data)
    part.replace(target)
    return "mojang"


def place_all(kind, jobs):
    counts = {}
    with concurrent.futures.ThreadPoolExecutor(8) as pool:
        for origin in pool.map(lambda job: place(*job), jobs):
            counts[origin] = counts.get(origin, 0) + 1
    print(f"{kind}: {len(jobs)} files, {counts}")


def main():
    version, root = sys.argv[1], Path(sys.argv[2])
    folder = root / "versions" / version
    # Mojang can write the version file again with the same jars. Horizon accepts only some of these files.
    local = CACHES / f"neoformruntime/artifacts/minecraft_{version}_version_manifest.json"
    manifest = folder / f"{version}.json"
    if not manifest.is_file():  # a complete folder needs no network
        entry = next(v for v in json.loads(fetch(MANIFEST))["versions"] if v["id"] == version)
        place_all("version file", [(manifest, entry["sha1"], [local], entry["url"])])
    data = json.loads(manifest.read_bytes())
    jars = CACHES / "neoformruntime/artifacts"
    client, server = data["downloads"]["client"], data["downloads"]["server"]
    place_all("game jars", [
        (folder / f"{version}.jar", client["sha1"], [jars / f"minecraft_{version}_client.jar"], client["url"]),
        (folder / "server.jar", server["sha1"], [jars / f"minecraft_{version}_server.jar"], server["url"]),
    ])
    libraries = [lib["downloads"]["artifact"] for lib in data["libraries"] if "artifact" in lib.get("downloads", {})]
    place_all("libraries", [
        (root / "libraries" / lib["path"], lib["sha1"], [OFFICIAL / "libraries" / lib["path"]], lib["url"])
        for lib in libraries
    ])
    index = data["assetIndex"]
    index_path = root / "assets/indexes" / f"{index['id']}.json"
    place_all("asset index", [
        (index_path, index["sha1"], [s / "indexes" / f"{index['id']}.json" for s in ASSET_STORES], index["url"]),
    ])
    objects = json.loads(index_path.read_bytes())["objects"]
    hashes = sorted({entry["hash"] for entry in objects.values()})
    place_all("assets", [
        (root / "assets/objects" / h[:2] / h, h, [s / "objects" / h[:2] / h for s in ASSET_STORES],
         f"https://resources.download.minecraft.net/{h[:2]}/{h}")
        for h in hashes
    ])
    print(f"sounds: {sum(name.endswith('.ogg') for name in objects)} .ogg names in the asset index")


if __name__ == "__main__":
    main()
