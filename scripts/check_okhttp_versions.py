#!/usr/bin/env python3
"""Fails when the SDK's runtime classpath resolves OkHttp artifacts to more
than one version (SFY-28793).

Reads the output of
    ./gradlew :segmentifyandroidsdk:dependencies --configuration releaseRuntimeClasspath
from the file given as the only argument.
"""
import re
import sys

# "com.squareup.okhttp3:okhttp:3.14.9", "...:3.8.1 -> 3.14.9" or a BOM-managed "...:okhttp -> 4.12.0"
LINE = re.compile(r"(com\.squareup\.okhttp3:[\w.-]+)(?::([\w.-]+))?(?: -> ([\w.-]+))?")


def resolved_versions(report):
    versions = {}
    for match in LINE.finditer(report):
        artifact, declared, resolved = match.groups()
        version = resolved or declared
        if version and not artifact.endswith("okhttp-bom"):
            versions.setdefault(artifact, set()).add(version)
    return versions


def main():
    with open(sys.argv[1], encoding="utf-8") as report:
        versions = resolved_versions(report.read())
    if not versions:
        print("No OkHttp artifact in the report")
        return 1
    for artifact, found in sorted(versions.items()):
        print(f"{artifact}: {', '.join(sorted(found))}")
    distinct = {version for found in versions.values() for version in found}
    if len(distinct) > 1:
        print(f"OkHttp artifacts resolve to {len(distinct)} versions: {', '.join(sorted(distinct))}")
        return 1
    print(f"One OkHttp version: {distinct.pop()}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
