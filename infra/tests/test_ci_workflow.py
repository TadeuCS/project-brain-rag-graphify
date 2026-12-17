"""Coerência do workflow de CI e dos badges estáticos do README (sem rede)."""

import re
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW_PATH = ROOT / ".github" / "workflows" / "ci.yml"
WORKFLOW = yaml.safe_load(WORKFLOW_PATH.read_text(encoding="utf-8"))
JOBS = WORKFLOW["jobs"]
README = (ROOT / "README.md").read_text(encoding="utf-8")


def _steps():
    return [step for job in JOBS.values() for step in job["steps"]]


def test_workflow_exists_with_lint_test_and_coverage_jobs():
    """Há um job por módulo, mais a infra."""
    assert {"contracts-worker", "rag-graph-engine", "portal", "infra"} <= set(JOBS)


def test_every_action_is_pinned_by_full_sha():
    """Nenhuma action usa tag móvel."""
    uses = [s["uses"] for s in _steps() if "uses" in s]
    assert uses
    for ref in uses:
        assert re.fullmatch(r"[\w.-]+/[\w.-]+@[0-9a-f]{40}", ref), ref


def test_permissions_are_read_only_and_credentials_are_not_persisted():
    """Permissão mínima e checkout sem credencial persistida."""
    assert WORKFLOW["permissions"] == {"contents": "read"}
    for job in JOBS.values():
        assert "permissions" not in job or job["permissions"] == {"contents": "read"}
    for step in _steps():
        if step.get("uses", "").startswith("actions/checkout@"):
            assert step["with"]["persist-credentials"] is False


def test_concurrency_cancels_superseded_runs():
    """Execuções antigas da mesma ref são canceladas."""
    assert WORKFLOW["concurrency"]["cancel-in-progress"] is True


def test_workflow_has_no_secrets_and_no_publishing_job():
    """Sem segredos e sem deploy."""
    text = WORKFLOW_PATH.read_text(encoding="utf-8")
    assert "secrets." not in text
    assert not any("deploy" in name for name in JOBS)


def test_portal_job_runs_lint_build_and_coverage():
    """O portal roda lint, build e testes com cobertura."""
    runs = " ".join(s.get("run", "") for s in JOBS["portal"]["steps"])
    assert "npm run lint" in runs and "npm run build" in runs and "npm run test:coverage" in runs


def test_coverage_threshold_is_90_in_every_module():
    """A meta de 90% é imposta por JaCoCo, pytest-cov e vitest."""
    pom = (ROOT / "contracts-worker" / "pom.xml").read_text(encoding="utf-8")
    assert "<goal>check</goal>" in pom and pom.count("<minimum>0.90</minimum>") == 2
    assert "fail_under = 90" in (ROOT / "rag_graph_engine" / "pyproject.toml").read_text(encoding="utf-8")
    vite = (ROOT / "portal" / "vite.config.ts").read_text(encoding="utf-8")
    assert "thresholds: { lines: 90, statements: 90, functions: 90, branches: 90 }" in vite


def test_every_coverage_job_writes_the_step_summary_and_uploads_an_artifact():
    """Resumo no Step Summary e relatório como artifact mesmo com falha."""
    for name in ("contracts-worker", "rag-graph-engine", "portal"):
        steps = JOBS[name]["steps"]
        assert any("ci_summary.py" in s.get("run", "") and "GITHUB_STEP_SUMMARY" in s["run"] for s in steps), name
        uploads = [s for s in steps if s.get("uses", "").startswith("actions/upload-artifact@")]
        assert uploads and all(s.get("if") == "always()" for s in uploads), name


def test_tool_versions_match_the_ones_used_locally():
    """Java 21, Python 3.12 e Node igual ao do Dockerfile do portal."""
    text = WORKFLOW_PATH.read_text(encoding="utf-8")
    dockerfile = (ROOT / "portal" / "Dockerfile").read_text(encoding="utf-8")
    node = re.search(r"FROM node:([\d.]+)-", dockerfile).group(1)
    assert f'node-version: "{node}"' in text
    assert 'java-version: "21"' in text and 'python-version: "3.12"' in text


def test_readme_badges_are_static_and_coverage_is_at_least_90():
    """Badges são shields.io estáticos, verdes e coerentes com a meta."""
    badges = re.findall(r"https://img\.shields\.io/badge/([^)]+)", README)
    assert badges and not re.search(r"img\.shields\.io/(github|codecov)", README)
    for badge in badges:
        match = re.search(r"coverage-([\d.]+)%25-(\w+)", badge)
        if match:
            assert float(match.group(1)) >= 90 and match.group(2) == "brightgreen", badge


def test_readme_documents_the_manual_badge_measurement():
    """O README explica que os badges são manuais, com data e SHA."""
    assert re.search(r"atualizados manualmente a partir da última medição local em \d{4}-\d{2}-\d{2} \(commit `[0-9a-f]{7,}`\)", README)
