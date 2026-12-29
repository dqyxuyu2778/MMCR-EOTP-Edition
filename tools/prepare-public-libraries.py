#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Materialize the compile-only inputs named by a public lock file. Requires Python 3.10+."""
import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import sys
import tempfile
import time
import urllib.parse
import urllib.request
import zipfile


class HttpsOnly(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if urllib.parse.urlsplit(newurl).scheme != "https":
            raise ValueError("Refusing a non-HTTPS redirect")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def digest(path):
    h = hashlib.sha256()
    with path.open("rb") as data:
        for block in iter(lambda: data.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def unique(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate lock key {key!r}")
        result[key] = value
    return result


def read_lock(path):
    lock = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)
    if not lock or len({k.casefold() for k in lock}) != len(lock):
        raise ValueError("Empty lock or duplicate output names")
    for name, entry in lock.items():
        if not re.fullmatch(r"[A-Za-z0-9][a-zA-Z0-9_+ .'-]*\.jar", name):
            raise ValueError(f"Invalid output name {name!r}")
        if not re.fullmatch(r"[a-f0-9]{64}", entry["sha256"]):
            raise ValueError(f"Invalid SHA-256 for {name}")
        if entry.get("kind") not in ("api", "test", "nested"):
            raise ValueError(f"Invalid input kind for {name}")
        if "from" in entry:
            if ("url" in entry or "url" not in lock[entry["from"]]
                    or not re.fullmatch(r"META-INF/jarjar/[^/\\]+\.jar", entry["member"])):
                raise ValueError(f"Invalid nested input for {name}")
        else:
            url = urllib.parse.urlsplit(entry["url"])
            if url.scheme != "https" or not url.hostname or url.username or url.password:
                raise ValueError(f"Expected a public HTTPS URL for {name}")
    return lock


def download(url, destination):
    agent = urllib.request.build_opener(HttpsOnly())
    request = urllib.request.Request(url, headers={"User-Agent": "EOTP-Source-Build/1.0"})
    for attempt in range(3):
        try:
            with agent.open(request, timeout=90) as response, destination.open("wb") as f:
                shutil.copyfileobj(response, f)
            return
        except OSError:
            if attempt == 2:
                raise
            time.sleep(2 ** attempt)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--lock", type=Path, default=Path("gradle/public-libraries.json"))
    parser.add_argument("--output", type=Path, required=True, help="New or previously verified output folder")
    parser.add_argument("--local", type=Path, action="append", default=[], help="Also reuse matching files from this flat directory")
    parser.add_argument("--offline", action="store_true", help="Only use local files and the locked nested JARs")
    parser.add_argument("--check", action="store_true", help="Verify existing output, no downloads or writes")
    args = parser.parse_args()
    lock = read_lock(args.lock)
    directory = args.output.resolve()
    local = {}
    if not args.check:
        directory.mkdir(parents=True, exist_ok=True)
        for folder in args.local:
            if not folder.is_dir():
                raise ValueError(f"Source folder does not exist: {folder}")
            for path in folder.glob("*.jar"):
                if path.is_file() and not path.is_symlink():
                    local[digest(path)] = path

    def prepare(name):
        item = lock[name]
        target = directory / name
        if target.is_symlink():
            raise ValueError("Symlink at output path")
        if target.exists():
            if not target.is_file() or digest(target) != item["sha256"]:
                raise ValueError("Wrong existing file, refusing to overwrite")
            return
        if args.check:
            raise FileNotFoundError("Missing from output folder")
        with tempfile.TemporaryDirectory(prefix=".api-", dir=directory) as stage:
            tmp = Path(stage) / "input.jar"
            if "from" in item:
                with zipfile.ZipFile(directory / item["from"]) as z, z.open(item["member"]) as src, tmp.open("xb") as dst:
                    shutil.copyfileobj(src, dst)
            elif item["sha256"] in local:
                shutil.copyfile(local[item["sha256"]], tmp)
            elif args.offline:
                raise FileNotFoundError("No exact local match")
            else:
                download(item["url"], tmp)
            if digest(tmp) != item["sha256"] or not zipfile.is_zipfile(tmp):
                raise ValueError("Invalid archive or SHA-256 mismatch")
            # Same filesystem, no overwrites even if another build created this file meanwhile.
            try:
                os.link(tmp, target)
            except FileExistsError:
                raise
            except OSError:
                with tmp.open("rb") as src, target.open("xb") as dst:
                    shutil.copyfileobj(src, dst)

    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
        for nested in (False, True):
            failures = 0
            pending = {pool.submit(prepare, k): k for k, v in lock.items() if ("from" in v) == nested}
            for job in concurrent.futures.as_completed(pending):
                try:
                    job.result()
                except Exception as error:
                    name = pending[job]
                    print(f"{name}: {error}. See {lock[name].get('page') or lock[name].get('url') or lock[name]['from']}", file=sys.stderr)
                    failures += 1
            if failures:
                return 1
    print(f"Verified {len(lock)} build inputs in {directory}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
