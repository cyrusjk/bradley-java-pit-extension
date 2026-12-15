#!/usr/bin/env python3
"""Prove the closure hash (and so the reuse fingerprint) is cross-JDK stable under --release (P6.4).

Compiles one fixture with the two most-different JDK majors >= 17 (--release 17 needs them)
discovered under ~/.jdks or from JAVA_HOME_<major>_X64 (CI's setup-java exports one per installed
JDK), then asserts the class files are byte-identical. Byte-identity is the strongest proof
available: the closure hash is a pure function of the bytes, so identical bytes imply identical mutant
keys and fingerprints.

  check_crossjdk.py <fixture>
"""
import os
import pathlib
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "scripts"))
import corpus

JDKS_DIR = pathlib.Path(os.environ.get("BRADLEY_JDKS_DIR") or pathlib.Path.home() / ".jdks")


def major_version(jdk_home):
    out = subprocess.run([str(jdk_home / "bin" / "java"), "-version"],
                         capture_output=True, text=True)
    for line in (out.stderr or "").splitlines():
        if "version" in line:
            return int(line.split('"')[1].split(".")[0])
    raise SystemExit(f"check_crossjdk: cannot read the major version of {jdk_home}")


def discover_jdks():
    """One JDK home per major >= 17, keyed by major."""
    homes = []
    if JDKS_DIR.is_dir():
        homes += [d for d in sorted(JDKS_DIR.iterdir())
                  if d.is_dir() and (d / "bin" / "javac").exists()]
    homes += [pathlib.Path(v) for k, v in sorted(os.environ.items())
              if k.startswith("JAVA_HOME_") and k.endswith("_X64")
              and (pathlib.Path(v) / "bin" / "javac").exists()]
    by_major = {}
    for d in homes:
        major = major_version(d)
        if major >= 17:
            by_major.setdefault(major, d)
    majors = sorted(by_major)
    if len(majors) < 2:
        raise SystemExit(f"check_crossjdk: need two JDK majors >= 17 under {JDKS_DIR} "
                         f"or JAVA_HOME_*_X64; found {majors}")
    return by_major[majors[0]], by_major[majors[-1]]


def compile_with(jdk_home, fixture, out_dir, cp):
    srcs = sorted((fixture / "src/main/java").rglob("*.java")) \
        + sorted((fixture / "src/test/java").rglob("*.java"))
    subprocess.run([str(jdk_home / "bin" / "javac"), "--release", "17", "-d", str(out_dir),
                    "-cp", os.pathsep.join(cp)] + [str(s) for s in srcs], check=True)


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = ROOT / "corpus" / argv[1]
    jdk_lo, jdk_hi = discover_jdks()
    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        lo, hi = work / "lo", work / "hi"
        lo.mkdir()
        hi.mkdir()
        cp = corpus.runtime_jars()
        compile_with(jdk_lo, fixture, lo, cp)
        compile_with(jdk_hi, fixture, hi, cp)
        diff = subprocess.run(["diff", "-rq", str(lo), str(hi)], capture_output=True, text=True)
        if diff.returncode != 0:
            print(f"check_crossjdk: FAILED — {argv[1]} compiled to different bytes under "
                  f"JDK {major_version(jdk_lo)} vs {major_version(jdk_hi)}", file=sys.stderr)
            print(diff.stdout[-4000:], file=sys.stderr)
            return 1
    print(f"check_crossjdk: ok — {argv[1]} byte-identical under JDK "
          f"{major_version(jdk_lo)} and {major_version(jdk_hi)} (--release 17)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
