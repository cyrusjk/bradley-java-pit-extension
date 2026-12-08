#!/usr/bin/env python3
"""Capture or check a fixture's PIT mutant baseline as sorted text.

  corpus.py capture <fixture>   compile, run PIT, write <fixture>/expected.txt
  corpus.py check   <fixture>   compile, run PIT, diff against <fixture>/expected.txt

Why the command line and not a build plugin: the baseline must not depend on which build tool ran
PIT. The fixture is disposable; the baseline is not.

Refuses to write a baseline that would look valid but is not: an empty status, or NO_COVERAGE in a
fixture that does not declare uncovered code, fails the capture.
"""
import os
import pathlib
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
RUNTIME = ROOT / "build" / "pitest-runtime"
# Prefer JAVA_HOME, but fall back to PATH (subprocess resolves a bare "javac"/"java") so the gate
# does not fail just because Gradle did not export JAVA_HOME into this child process.
_JAVA_HOME = os.environ.get("JAVA_HOME")
JAVAC = pathlib.Path(_JAVA_HOME, "bin", "javac") if _JAVA_HOME else pathlib.Path("javac")
JAVA = pathlib.Path(_JAVA_HOME, "bin", "java") if _JAVA_HOME else pathlib.Path("java")
JUNIT = "org.junit.jupiter:junit-jupiter"


def run(cmd, **kw):
    r = subprocess.run(cmd, capture_output=True, text=True, **kw)
    if r.returncode != 0:
        print(r.stdout[-4000:])
        print(r.stderr[-4000:], file=sys.stderr)
        raise SystemExit(f"corpus: command failed ({r.returncode}): {' '.join(map(str, cmd[:3]))} ...")
    return r


def runtime_jars():
    """One source of jars for compilation and for PIT: build/pitest-runtime, resolved by Gradle."""
    jars = sorted(str(p) for p in RUNTIME.glob("*.jar"))
    if not jars:
        raise SystemExit("corpus: build/pitest-runtime is empty — run ./gradlew preparePitestRuntime")
    return jars


def compile_fixture(fixture, work):
    main_src = sorted((fixture / "src/main/java").rglob("*.java"))
    test_src = sorted((fixture / "src/test/java").rglob("*.java"))
    if not main_src or not test_src:
        raise SystemExit(f"corpus: {fixture.name} needs sources and tests")
    cp = runtime_jars()
    classes, tests = work / "classes", work / "test-classes"
    classes.mkdir(); tests.mkdir()
    # Fixtures are inputs, not shipped code: they target the language level a modern user is on.
    run([str(JAVAC), "--release", "17", "-d", str(classes), "-cp", os.pathsep.join(cp)]
        + [str(p) for p in main_src])
    run([str(JAVAC), "--release", "17", "-d", str(tests),
         "-cp", os.pathsep.join([str(classes)] + cp)] + [str(p) for p in test_src])
    return classes, tests, cp


def package_of(fixture):
    """The fixture's own package, used as the mutation filter. A bare `*` makes PIT refuse: the
    filter would match PIT's own jars and it fails loudly rather than mutating itself. A fixture
    whose main sources span several packages (e.g. fake foreign owners beside the code under test)
    pins the target with `package=<name>` in pitest.conf; otherwise the first package declaration
    wins."""
    conf = fixture / "pitest.conf"
    if conf.exists():
        for line in conf.read_text().splitlines():
            line = line.strip()
            if line.startswith("package="):
                return line[len("package="):].strip()
    for f in sorted((fixture / "src/main/java").rglob("*.java")):
        for line in f.read_text().splitlines():
            if line.startswith("package "):
                return line[len("package "):].rstrip(";").strip()
    raise SystemExit(f"corpus: {fixture.name}: no package declaration in main sources")


def mutators(fixture):
    """A fixture may pin the operator set in pitest.conf: mutators=<id>[,<id>]."""
    conf = fixture / "pitest.conf"
    if not conf.exists():
        return None
    for line in conf.read_text().splitlines():
        line = line.strip()
        if line.startswith("mutators=") and not line.startswith("#"):
            return line[len("mutators="):].strip()
    return None


def run_pit(fixture, classes, tests, cp, work):
    jars = runtime_jars()
    report = work / "report"
    cmd = [str(JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{package_of(fixture)}.*",
           "--targetTests", f"{package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "XML", "--timestampedReports", "false"]
    chosen = mutators(fixture)
    if chosen:
        cmd += ["--mutators", chosen]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    run(cmd)
    xml = report / "mutations.xml"
    if not xml.exists():
        raise SystemExit("corpus: PIT produced no mutations.xml")
    return xml


def allows_no_coverage(fixture):
    """A fixture declares it has genuinely uncovered code with 'allow_no_coverage=true' in pitest.conf."""
    conf = fixture / "pitest.conf"
    if not conf.exists():
        return False
    for line in conf.read_text().splitlines():
        if line.strip() == "allow_no_coverage=true":
            return True
    return False


def baseline(xml, allow_no_coverage=False):
    rows = []
    for m in ET.parse(xml).getroot().iter("mutation"):
        status = m.get("status") or ""
        if not status:
            raise SystemExit("corpus: mutation with no status — status is an attribute, not an element")
        if status == "NO_COVERAGE" and not allow_no_coverage:
            raise SystemExit(
                "corpus: a mutant is NO_COVERAGE but the fixture does not declare uncovered code — "
                "add 'allow_no_coverage=true' to pitest.conf, or add a test that reaches it")
        cls = (m.findtext("mutatedClass") or "").split("/")[-1]
        rows.append("\t".join([
            status, f"{cls}.{m.findtext('mutatedMethod')}",
            m.findtext("lineNumber") or "-", m.findtext("mutator") or "-",
            " ".join((m.findtext("description") or "").split()),
        ]))
    if not rows:
        raise SystemExit("corpus: PIT produced no <mutation> rows — an empty input set (check the targetClasses filter)")
    rows.sort()
    return rows


def main(argv):
    if len(argv) < 3 or argv[1] not in ("capture", "check"):
        print(__doc__)
        return 2
    mode = argv[1]
    worst = 0
    for name in argv[2:]:
        worst = max(worst, one(mode, name))
    return worst


def one(mode, name):
    fixture = ROOT / "corpus" / name
    expected = fixture / "expected.txt"
    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = compile_fixture(fixture, work)
        rows = baseline(run_pit(fixture, classes, tests, cp, work), allows_no_coverage(fixture))

    text = "\n".join(rows) + "\n"
    counts = {}
    for r in rows:
        counts[r.split("\t")[0]] = counts.get(r.split("\t")[0], 0) + 1
    summary = " ".join(f"{k}={v}" for k, v in sorted(counts.items()))

    if mode == "capture":
        expected.write_text(text)
        print(f"corpus: {name}: captured {len(rows)} mutant(s) {summary}")
        return 0

    if not expected.exists():
        print(f"corpus: {name}: no expected.txt — run capture first")
        return 2
    old = expected.read_text().splitlines()
    new = rows
    if old == new:
        print(f"corpus: {name}: matches ({len(new)} mutants) {summary}")
        return 0
    import difflib
    print(f"corpus: {name}: DRIFT ({len(old)} expected, {len(new)} captured) {summary}")
    for line in difflib.unified_diff(old, new, "expected", "captured", lineterm="", n=1):
        print(line)
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
