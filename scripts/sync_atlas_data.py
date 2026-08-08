#!/usr/bin/env python3
"""Vendors emu-atlas's packaged world knowledge into :core's resources.

emu-atlas (https://github.com/danielcopper/emu-atlas, MIT) is a Python library with no Windows or
macOS path knowledge, so we do not depend on it. What we take is the part that is not about paths at
all: the firmware identity table (md5/sha1/size for 388 BIOS files, generated from libretro-database's
System.dat) and the rule cards for cores whose save behaviour deviates from RetroArch's standard rule.
Both are OS-independent, and both are data we would otherwise have to compile by hand.

The output is checked in. Release builds read only checked-in files, so packaging stays reproducible and
offline, and an upstream change is reviewed in a PR before it can ship.

Usage:
    python3 scripts/sync_atlas_data.py [--ref <tag-or-commit>] [--dest core/src/main/resources/atlas]

Exits non-zero on a schema version this repo has not been taught to read — a silent degrade here would
mean shipping BIOS verification that quietly stops verifying.
"""

from __future__ import annotations

import argparse
import datetime as dt
import io
import json
import ssl
import sys
import tarfile
import urllib.request
from pathlib import Path

REPO = "danielcopper/emu-atlas"

# A commit, not a tag, and deliberately so. emu-atlas's only release (v0.1.0, 2026-07-21) predates the
# firmware rework: it ships the older bios_registry.json, which atlas's own ROADMAP records as wrong in
# both directions — it missed mandatory files RetroDECK's cores declare and carried 181 paths for cores
# it does not ship. The corrected table (firmware_hashes.json) exists only on main. A commit sha is as
# immutable as a tag, so pinning one costs nothing here; move to a tag once upstream cuts one that
# contains the data.
DEFAULT_REF = "e83b78b165278b7e10828362de494e03dd69d776"
DEFAULT_DEST = Path("core/src/main/resources/atlas")

# Schema versions AtlasData.kt knows how to read. Bumping one of these is a code change, not a data
# refresh: see AtlasData.FIRMWARE_SCHEMA / ODDITIES_SCHEMA, which assert the same numbers at runtime.
EXPECTED_FIRMWARE_VERSION = "5.0.0"
EXPECTED_ODDITIES_SCHEMA = 1

FILES = {
    "firmware_hashes.json": "atlas/data/firmware_hashes.json",
    "core_oddities.json": "atlas/data/core_oddities.json",
}

# Vendored verbatim alongside the data: MIT requires the notice travel with the copy, and this repo is
# GPL-3.0, which MIT is compatible with inbound only as long as that notice is preserved.
LICENSE_FILE = ("LICENSE-emu-atlas.txt", "LICENSE")


def _ssl_context() -> ssl.SSLContext | None:
    """certifi's bundle where one is installed — python.org builds on macOS ship no system trust store."""
    try:
        import certifi
    except ImportError:
        return None
    return ssl.create_default_context(cafile=certifi.where())


def fetch(url: str) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "rommcart-atlas-sync"})
    with urllib.request.urlopen(req, timeout=60, context=_ssl_context()) as resp:
        return resp.read()


def resolve_commit(ref: str) -> str:
    """The commit behind a ref, so PROVENANCE records an immutable identity even for a movable name."""
    return json.loads(fetch(f"https://api.github.com/repos/{REPO}/commits/{ref}"))["sha"]


def extract(ref: str) -> dict[str, bytes]:
    blob = fetch(f"https://api.github.com/repos/{REPO}/tarball/{ref}")
    out: dict[str, bytes] = {}
    wanted = {source: name for name, source in FILES.items()}
    wanted[LICENSE_FILE[1]] = LICENSE_FILE[0]
    with tarfile.open(fileobj=io.BytesIO(blob), mode="r:gz") as tar:
        for member in tar.getmembers():
            # Strip the "<owner>-<repo>-<sha>/" prefix GitHub adds.
            relative = member.name.split("/", 1)[-1]
            name = wanted.get(relative)
            if name is None or not member.isfile():
                continue
            handle = tar.extractfile(member)
            if handle is not None:
                out[name] = handle.read()
    missing = set(wanted.values()) - set(out)
    if missing:
        sys.exit(f"emu-atlas {ref} does not contain: {', '.join(sorted(missing))}")
    return out


def validate(payloads: dict[str, bytes]) -> dict[str, str | int]:
    """Fail closed on a schema this repo cannot read, and report what the data actually declares."""
    firmware = json.loads(payloads["firmware_hashes.json"])
    oddities = json.loads(payloads["core_oddities.json"])

    firmware_version = firmware.get("_meta", {}).get("version")
    if firmware_version != EXPECTED_FIRMWARE_VERSION:
        sys.exit(
            f"firmware_hashes.json declares version {firmware_version!r}, this repo reads "
            f"{EXPECTED_FIRMWARE_VERSION!r}. Update AtlasData.kt and its tests, then re-run."
        )
    oddities_schema = oddities.get("schema")
    if oddities_schema != EXPECTED_ODDITIES_SCHEMA:
        sys.exit(
            f"core_oddities.json declares schema {oddities_schema!r}, this repo reads "
            f"{EXPECTED_ODDITIES_SCHEMA!r}. Update AtlasData.kt and its tests, then re-run."
        )
    if not firmware.get("files"):
        sys.exit("firmware_hashes.json contains no files — refusing to vendor an empty table.")

    return {
        "firmware_version": firmware_version,
        "firmware_files": len(firmware["files"]),
        "firmware_generated_from": firmware.get("_meta", {}).get("generated_from", ""),
        "oddities_schema": oddities_schema,
        "oddities_cores": len(oddities.get("cores", {})),
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ref", default=DEFAULT_REF, help=f"emu-atlas tag or commit (default {DEFAULT_REF[:7]})")
    parser.add_argument("--dest", type=Path, default=DEFAULT_DEST, help="output directory")
    args = parser.parse_args()

    payloads = extract(args.ref)
    license_text = payloads.pop(LICENSE_FILE[0])
    stats = validate(payloads)
    commit = resolve_commit(args.ref)

    args.dest.mkdir(parents=True, exist_ok=True)
    for name, raw in payloads.items():
        # Re-serialize rather than copy bytes, so a formatting-only upstream change is not a diff here.
        (args.dest / name).write_text(
            json.dumps(json.loads(raw), indent=1, sort_keys=True, ensure_ascii=False) + "\n",
            encoding="utf-8",
        )

    (args.dest / LICENSE_FILE[0]).write_bytes(license_text)

    (args.dest / "PROVENANCE.json").write_text(
        json.dumps(
            {
                "source": f"https://github.com/{REPO}",
                "license": "MIT",
                "ref": args.ref,
                "commit": commit,
                "synced_at": dt.date.today().isoformat(),
                "synced_by": "scripts/sync_atlas_data.py",
                **stats,
            },
            indent=1,
            sort_keys=True,
        )
        + "\n",
        encoding="utf-8",
    )

    print(f"Vendored emu-atlas {args.ref} ({commit[:7]}) into {args.dest}")
    for key, value in stats.items():
        print(f"  {key}: {value}")


if __name__ == "__main__":
    main()
