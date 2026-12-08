#!/usr/bin/env python3
"""Verify all four release JARs have matching versions and companion metadata."""

import json
import sys
import tomllib
import zipfile
from pathlib import Path


def one(path):
    matches = list(Path(path).glob("*.jar"))
    matches = [p for p in matches if not p.name.endswith(("-sources.jar", "-dev.jar"))]
    if len(matches) != 1:
        raise ValueError(f"{path}: expected exactly one distributable JAR, got {matches}")
    return matches[0]


def check(version):
    forge = one("companion/forge/build/libs")
    fabric = one("companion/fabric/build/libs")
    with zipfile.ZipFile(forge) as jar:
        meta = tomllib.loads(jar.read("META-INF/mods.toml").decode())
        manifest = jar.read("META-INF/MANIFEST.MF").decode()
        assert meta["mods"][0]["modId"] == "adaptivemobai_companion"
        assert meta["mods"][0]["displayTest"] == "IGNORE_ALL_VERSION"
        assert f"Implementation-Version: {version}" in manifest
        assert not any(name.startswith("com/minecraft/gancity/") for name in jar.namelist())
    with zipfile.ZipFile(fabric) as jar:
        meta = json.loads(jar.read("fabric.mod.json"))
        assert meta["id"] == "adaptivemobai_companion"
        assert meta["version"] == version
        assert meta["environment"] == "client"
        assert "adaptivemobai" not in meta["depends"]
        assert not any(name.startswith("com/minecraft/gancity/") for name in jar.namelist())
    with zipfile.ZipFile(one("fabric/build/libs")) as jar:
        assert json.loads(jar.read("fabric.mod.json"))["version"] == version
    forge_main = list(Path("build/libs").glob(f"Adaptive-Mob-Ai-{version}*.jar"))
    if not forge_main:
        raise ValueError("Missing versioned Forge main JAR")
    for path in forge_main:
        with zipfile.ZipFile(path) as jar:
            assert f"Implementation-Version: {version}" in jar.read("META-INF/MANIFEST.MF").decode()
    print(f"Verified all four artifacts use version {version}")


if __name__ == "__main__":
    check(sys.argv[1])
