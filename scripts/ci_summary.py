#!/usr/bin/env python3
"""Imprime uma tabela markdown de testes e cobertura de um pacote e falha se algo estiver abaixo da meta.

Uso (a saida vai para $GITHUB_STEP_SUMMARY):
  ci_summary.py jacoco <pacote> <jacoco.csv> <dir surefire-reports>
  ci_summary.py pytest <pacote> <coverage.xml> <junit.xml>
  ci_summary.py vitest <pacote> <resultado.json> <coverage-summary.json>
"""

import csv
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

MIN_LINE_COVERAGE = 90.0


def _pct(covered, missed):
    total = covered + missed
    return 100.0 * covered / total if total else 100.0


def _fmt(value):
    return f"{value:.1f}%"


def jacoco_row(name, csv_path, surefire_dir):
    rows = list(csv.DictReader(Path(csv_path).read_text().splitlines()))
    total = lambda col: sum(int(r[col]) for r in rows)  # noqa: E731
    tests = failed = skipped = 0
    for report in sorted(Path(surefire_dir).glob("TEST-*.xml")):
        suite = ET.parse(report).getroot()
        tests += int(suite.get("tests", 0))
        failed += int(suite.get("failures", 0)) + int(suite.get("errors", 0))
        skipped += int(suite.get("skipped", 0))
    return (
        name, tests, tests - failed - skipped, failed,
        _fmt(_pct(total("LINE_COVERED"), total("LINE_MISSED"))),
        _fmt(_pct(total("INSTRUCTION_COVERED"), total("INSTRUCTION_MISSED"))),
    )


def pytest_row(name, coverage_xml, junit_xml):
    cov = ET.parse(coverage_xml).getroot()
    suite = ET.parse(junit_xml).getroot()
    suite = suite if suite.tag == "testsuite" else suite[0]
    tests = int(suite.get("tests", 0))
    failed = int(suite.get("failures", 0)) + int(suite.get("errors", 0))
    skipped = int(suite.get("skipped", 0))
    rate = _fmt(float(cov.get("line-rate", 0)) * 100)
    return (name, tests, tests - failed - skipped, failed, rate, rate)


def vitest_row(name, results_json, coverage_json):
    res = json.loads(Path(results_json).read_text())
    total = json.loads(Path(coverage_json).read_text())["total"]
    return (
        name, res["numTotalTests"], res["numPassedTests"], res["numFailedTests"],
        _fmt(total["lines"]["pct"]), _fmt(total["statements"]["pct"]),
    )


def markdown(rows):
    head = "| Pacote | Testes | Passaram | Falharam | Cobertura (linhas) | Cobertura (instruções) |"
    lines = [head, "|---|---:|---:|---:|---:|---:|"]
    lines += ["| " + " | ".join(str(c) for c in row) + " |" for row in rows]
    return "\n".join(lines) + "\n"


BUILDERS = {"jacoco": jacoco_row, "pytest": pytest_row, "vitest": vitest_row}


def main(argv):
    kind, name, first, second = argv
    row = BUILDERS[kind](name, first, second)
    print(markdown([row]), end="")
    line_pct = float(row[4].rstrip("%"))
    ok = row[3] == 0 and row[1] > 0 and line_pct >= MIN_LINE_COVERAGE
    if not ok:
        print(f"::error::{name}: testes falhando, ausentes ou cobertura de linhas < {MIN_LINE_COVERAGE:.0f}%", file=sys.stderr)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
