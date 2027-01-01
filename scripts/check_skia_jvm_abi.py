"""Compare public Skia signatures and JVM descriptors against an official skiko-awt jar."""
import argparse
import subprocess
import zipfile
from collections import Counter


def classes(path):
    with zipfile.ZipFile(path) as jar:
        return {name[:-6].replace("/", ".") for name in jar.namelist()
                if name.startswith("org/jetbrains/skia/") and name.endswith(".class")
                and ("$" not in name or name.endswith("$Companion.class"))}


def signatures(path, batch):
    lines = subprocess.run(["javap", "-public", "-s", "-classpath", path, *batch],
                           check=True, text=True, capture_output=True, encoding="utf-8").stdout.splitlines()
    result = Counter()
    owner = None
    for line in lines:
        if line.endswith("{"):
            owner = line
        if owner and line.strip():
            result[owner, line.strip()] += 1
        if line == "}":
            owner = None
    return result


def compare(reference, candidate):
    names = sorted(classes(reference))
    if not names:
        raise SystemExit("Reference contains no Skia classes")
    missing = set(names) - classes(candidate)
    if missing:
        raise SystemExit(f"Missing classes in {candidate}: {sorted(missing)}")
    changes = 0
    for start in range(0, len(names), 35):
        batch = names[start:start + 35]
        expected = signatures(reference, batch)
        actual = signatures(candidate, batch)
        if not expected:
            raise SystemExit("No javap output for " + batch[0])
        for label, delta in [("-", expected - actual), ("+", actual - expected)]:
            for (owner, line), count in delta.items():
                print(label, owner, line)
                changes += count
    print(f"{candidate}: {len(names)} Skia classes and companions, {changes} differences")
    return changes


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference")
    parser.add_argument("candidates", nargs="+")
    args = parser.parse_args()
    raise SystemExit(bool(sum(compare(args.reference, jar) for jar in args.candidates)))
