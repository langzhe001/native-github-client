#!/usr/bin/env python3
"""Whole-repo config parse gate + navigation route registry check.

Parses every XML / YAML / JSON / TOML file in the tree with a real parser:
  XML   xml.etree.ElementTree
  YAML  yaml.compose_all (compose-only: custom tags like !!js do not fail)
  JSON  json.load
  TOML  tomllib (Python >= 3.11)

Files under a fixture/testdata path whose name marks them as intentionally
invalid (invalid|bad|negative|broken) are classified EXPECTED-INVALID:
a parse failure there is reported, not counted as a gate failure; if such
a fixture unexpectedly parses, that is a warning (stale fixture).

--registry-check additionally cross-checks the route registry embedded in
TestMain.kt against the navigation surface in the sources: every
push(title) { handlerView(...) } site in MainActivity.kt + ui/*.kt, the
five tabView() tabs, and showLogin/showShell. It fails on registry drift
(route in source but not registry, or vice versa) and on any handler with
no `fun` definition in the main source tree. This is a static guard only:
the JVM tests never pump the UI.

Usage: python3 tools/parse_gate.py [ROOT] [--registry-check] [--dump-registry]
Exit code 0 = gate green, 1 = failures found.
"""
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

SKIP_DIRS = {".git", "build", ".gradle", ".idea", "__pycache__"}
FIXTURE_HINT = re.compile(r"(invalid|bad|negative|broken)", re.I)
FIXTURE_DIR = re.compile(r"(fixture|testdata|test-data|__fixtures__)", re.I)


def is_intentional_fixture(path: Path) -> bool:
    return bool(FIXTURE_DIR.search(str(path.parent))) and bool(
        FIXTURE_HINT.search(path.name))


def parse_xml(p: Path):
    ET.parse(p)


def parse_yaml(p: Path):
    import yaml  # PyYAML; compose-only so unknown/custom tags are fine
    docs = list(yaml.compose_all(p.read_text(encoding="utf-8")))
    if not docs:
        raise ValueError("empty YAML document stream")


def parse_json(p: Path):
    json.loads(p.read_text(encoding="utf-8"))


def parse_toml(p: Path):
    import tomllib
    tomllib.loads(p.read_text(encoding="utf-8"))


PARSERS = {
    ".xml": ("XML", parse_xml),
    ".yml": ("YAML", parse_yaml),
    ".yaml": ("YAML", parse_yaml),
    ".json": ("JSON", parse_json),
    ".toml": ("TOML", parse_toml),
}


def run_parse_gate(root: Path) -> int:
    counts = {}   # fmt -> [passed, total]
    failures, fixtures, warnings = [], [], []
    for p in sorted(root.rglob("*")):
        if not p.is_file() or any(part in SKIP_DIRS for part in p.parts):
            continue
        entry = PARSERS.get(p.suffix.lower())
        if entry is None:
            continue
        fmt, parser = entry
        rel = p.relative_to(root)
        counts.setdefault(fmt, [0, 0])
        counts[fmt][1] += 1
        try:
            parser(p)
        except Exception as e:  # noqa: BLE001 - report any parse failure
            if is_intentional_fixture(rel):
                fixtures.append((rel, fmt, str(e).splitlines()[0]))
                counts[fmt][0] += 1  # classified, not a failure
            else:
                failures.append((rel, fmt, str(e).splitlines()[0]))
        else:
            counts[fmt][0] += 1
            if is_intentional_fixture(rel):
                warnings.append((rel, fmt, "intentional-invalid fixture parses OK (stale?)"))
    total_pass = sum(v[0] for v in counts.values())
    total = sum(v[1] for v in counts.values())
    for fmt in ("XML", "YAML", "JSON", "TOML"):
        passed, tot = counts.get(fmt, [0, 0])
        print(f"PARSE {fmt}: {passed}/{tot}")
    print(f"PARSE TOTAL: {total_pass}/{total}")
    for rel, fmt, err in fixtures:
        print(f"EXPECTED-INVALID {fmt} {rel}: {err}")
    for rel, fmt, err in warnings:
        print(f"WARN {fmt} {rel}: {err}")
    for rel, fmt, err in failures:
        print(f"FAIL {fmt} {rel}: {err}")
    return 1 if failures else 0


# ---- route registry extraction -------------------------------------------

def _balanced(s: str, i: int, open_c: str, close_c: str) -> int:
    """Index just past the matching close_c for the open_c at s[i]."""
    depth, j, n = 0, i, len(s)
    while j < n:
        c = s[j]
        if s.startswith('"""', j):
            end = s.find('"""', j + 3)
            j = n if end < 0 else end + 3
            continue
        if c == '"':
            j += 1
            while j < n and s[j] != '"':
                j += 2 if s[j] == "\\" else 1
            j += 1
            continue
        if c == open_c:
            depth += 1
        elif c == close_c:
            depth -= 1
            if depth == 0:
                return j + 1
        j += 1
    return n


def extract_routes(root: Path):
    """(route, handler) pairs from push()/tabView/showLogin/showShell."""
    base = root / "app/src/main/java/com/prism/githubclient"
    files = [base / "MainActivity.kt"] + sorted((base / "ui").glob("*.kt"))
    routes = set()
    for f in files:
        s = f.read_text(encoding="utf-8", errors="replace")
        for m in re.finditer(r"\bpush\(", s):
            if s[max(0, m.start() - 4):m.start()].endswith("fun "):
                continue  # the push() declaration itself
            arg_end = _balanced(s, m.end() - 1, "(", ")")
            arg = s[m.end():arg_end - 1].strip()
            rest = s[arg_end:arg_end + 40]
            brace = re.match(r"\s*\{", rest)
            if not brace:
                continue  # not navigation (e.g. editor undo-stack push)
            block_start = arg_end + brace.end() - 1
            block = s[block_start:_balanced(s, block_start, "{", "}")]
            if arg.startswith('"') and arg.endswith('"') and len(arg) >= 2:
                title = arg[1:-1]
            else:
                title = "<dynamic:" + re.sub(r"\s+", " ", arg) + ">"
            # widget helpers that appear inside holder-pattern builders
            handlers = set(re.findall(r"\b([A-Za-z_]\w*(?:View|Screen))\s*\(", block)) \
                - {"addView", "textView", "ImageView"}
            for h in handlers:
                routes.add((f"push:{title}", h))
    main = (base / "MainActivity.kt").read_text(encoding="utf-8", errors="replace")
    tab = re.search(r"fun tabView\(t: Int\): View = when \(t\) \{(.*?)\n    \}",
                    main, re.S)
    titles = re.search(r"fun tabTitle\(t: Int\) = when \(t\) \{([^}]*)\}", main)
    tab_titles = re.findall(r'"([^"]*)"', titles.group(1)) if titles else []
    if tab:
        for idx, h in enumerate(re.findall(r"->\s*([A-Za-z_]\w*)\s*\(", tab.group(1))):
            label = tab_titles[idx] if idx < len(tab_titles) else str(idx)
            routes.add((f"tab:{label}", h))
    routes.add(("entry:login", "showLogin"))
    routes.add(("entry:shell", "showShell"))
    return routes


def handler_definitions(root: Path):
    base = root / "app/src/main/java/com/prism/githubclient"
    defs = set()
    for f in base.rglob("*.kt"):
        defs |= set(re.findall(r"\bfun\s+(?:MainActivity\.)?([A-Za-z_]\w*)\s*\(",
                               f.read_text(encoding="utf-8", errors="replace")))
    return defs


def registry_from_testmain(root: Path):
    t = root / "app/src/test/java/com/prism/githubclient/TestMain.kt"
    s = t.read_text(encoding="utf-8", errors="replace")
    block = re.search(r"val routes = listOf\((.*?)\n        \)", s, re.S)
    if not block:
        return None
    pairs = re.findall(r'"((?:[^"\\]|\\.)*)"\s+to\s+"([A-Za-z_]\w*)"', block.group(1))
    # unescape Kotlin string escapes used in the registry (\$ \" \\)
    return {(a.replace("\\$", "$").replace('\\"', '"').replace("\\\\", "\\"), b)
            for a, b in pairs}


def run_registry_check(root: Path) -> int:
    source = extract_routes(root)
    registry = registry_from_testmain(root)
    if registry is None:
        print("REGISTRY FAIL: no `val routes = listOf(...)` block in TestMain.kt")
        return 1
    defs = handler_definitions(root)
    rc = 0
    for route, handler in sorted(source - registry):
        print(f"REGISTRY MISSING (in source, not in TestMain): {route} -> {handler}")
        rc = 1
    for route, handler in sorted(registry - source):
        print(f"REGISTRY STALE (in TestMain, not in source): {route} -> {handler}")
        rc = 1
    for route, handler in sorted(registry):
        if handler not in defs:
            print(f"REGISTRY NO HANDLER DEF: {route} -> {handler}")
            rc = 1
    print(f"REGISTRY routes={len(registry)} source={len(source)} "
          f"handlers={len({h for _, h in registry})}")
    return rc


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    root = Path(args[0]).resolve() if args else Path(__file__).resolve().parent.parent
    if "--dump-registry" in argv:
        for route, handler in sorted(extract_routes(root)):
            print(f"{route}\t{handler}")
        return 0
    rc = run_parse_gate(root)
    if "--registry-check" in argv:
        rc |= run_registry_check(root)
    print("PARSE-GATE", "FAIL" if rc else "PASS")
    return rc


if __name__ == "__main__":
    sys.exit(main(sys.argv))
