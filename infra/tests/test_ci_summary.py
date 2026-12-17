"""Resumo de testes e cobertura publicado no GitHub Step Summary (scripts/ci_summary.py)."""

import importlib.util
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("ci_summary", ROOT / "scripts" / "ci_summary.py")
ci_summary = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ci_summary)

JACOCO_CSV = (
    "GROUP,PACKAGE,CLASS,INSTRUCTION_MISSED,INSTRUCTION_COVERED,BRANCH_MISSED,BRANCH_COVERED,"
    "LINE_MISSED,LINE_COVERED,COMPLEXITY_MISSED,COMPLEXITY_COVERED,METHOD_MISSED,METHOD_COVERED\n"
    "app,p,A,10,90,1,3,2,18,0,1,0,1\n"
    "app,p,B,0,100,0,0,0,10,0,1,0,1\n"
)
SUREFIRE = '<testsuite name="s" tests="5" failures="1" errors="1" skipped="1"/>'
JUNIT = '<testsuites><testsuite name="pytest" tests="4" failures="1" errors="0" skipped="0"/></testsuites>'
COBERTURA = '<coverage line-rate="0.9" lines-covered="9" lines-valid="10"/>'


def test_jacoco_summary_reports_line_and_instruction_percentages(tmp_path):
    """Soma as classes do CSV do JaCoCo e calcula linhas e instruções."""
    (tmp_path / "jacoco.csv").write_text(JACOCO_CSV)
    (tmp_path / "TEST-a.xml").write_text(SUREFIRE)
    row = ci_summary.jacoco_row("contracts-worker", tmp_path / "jacoco.csv", tmp_path)
    assert row == ("contracts-worker", 5, 2, 2, "93.3%", "95.0%")


def test_pytest_summary_reads_cobertura_xml_and_junit(tmp_path):
    """Lê cobertura do coverage.xml e contagens do junit do pytest."""
    (tmp_path / "coverage.xml").write_text(COBERTURA)
    (tmp_path / "junit.xml").write_text(JUNIT)
    row = ci_summary.pytest_row("rag_graph_engine", tmp_path / "coverage.xml", tmp_path / "junit.xml")
    assert row == ("rag_graph_engine", 4, 3, 1, "90.0%", "90.0%")


def test_vitest_summary_reads_json_report_and_coverage_summary(tmp_path):
    """Lê contagens do relatório JSON do vitest e cobertura do coverage-summary."""
    (tmp_path / "r.json").write_text(json.dumps({"numTotalTests": 70, "numPassedTests": 69, "numFailedTests": 1}))
    (tmp_path / "c.json").write_text(
        json.dumps({"total": {"lines": {"pct": 98.78}, "statements": {"pct": 98.47}}})
    )
    row = ci_summary.vitest_row("portal", tmp_path / "r.json", tmp_path / "c.json")
    assert row == ("portal", 70, 69, 1, "98.8%", "98.5%")


def test_markdown_table_lists_every_package():
    """A tabela markdown tem cabeçalho e uma linha por pacote."""
    md = ci_summary.markdown([("a", 2, 2, 0, "100.0%", "99.0%")])
    assert md.splitlines()[0].startswith("| Pacote |")
    assert "| a | 2 | 2 | 0 | 100.0% | 99.0% |" in md


def test_cli_fails_when_a_test_failed_or_coverage_is_below_threshold(tmp_path, capsys):
    """Sai com código 1 se algum teste falhou ou a cobertura de linhas < 90%."""
    (tmp_path / "jacoco.csv").write_text(JACOCO_CSV)
    (tmp_path / "TEST-a.xml").write_text(SUREFIRE)
    argv = ["jacoco", "w", str(tmp_path / "jacoco.csv"), str(tmp_path)]
    assert ci_summary.main(argv) == 1
    assert "| w |" in capsys.readouterr().out


def test_cli_passes_when_all_green(tmp_path, capsys):
    """Sai com 0 quando tudo passou e a cobertura >= 90%."""
    (tmp_path / "coverage.xml").write_text(COBERTURA)
    (tmp_path / "junit.xml").write_text(JUNIT.replace('failures="1"', 'failures="0"'))
    argv = ["pytest", "e", str(tmp_path / "coverage.xml"), str(tmp_path / "junit.xml")]
    assert ci_summary.main(argv) == 0
    capsys.readouterr()
