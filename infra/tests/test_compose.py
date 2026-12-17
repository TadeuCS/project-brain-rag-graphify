"""Coerência do docker-compose.yml raiz (sem subir containers)."""

import re
from pathlib import Path

import pytest
import yaml

COMPOSE = yaml.safe_load((Path(__file__).resolve().parents[2] / "docker-compose.yml").read_text(encoding="utf-8"))
SERVICES = COMPOSE["services"]
RUNTIME = ["postgres", "redis", "localstack", "wiremock", "contracts-worker", "rag-graph-engine", "portal"]


def test_runtime_stack_is_declared():
    """Todos os serviços da stack existem, mais o init one-shot do LocalStack."""
    assert set(RUNTIME) | {"localstack-init"} <= set(SERVICES)


@pytest.mark.parametrize("name", RUNTIME)
def test_runtime_services_have_healthcheck_and_memory_limit(name):
    """Serviço de longa duração tem healthcheck e mem_limit."""
    assert "healthcheck" in SERVICES[name]
    assert re.fullmatch(r"\d+[mg]", str(SERVICES[name]["mem_limit"]))


@pytest.mark.parametrize("name", [n for n, s in SERVICES.items() if "image" in s])
def test_third_party_images_pin_a_version(name):
    """Imagens de terceiros têm tag fixa (nada de latest ou tag ausente)."""
    image = SERVICES[name]["image"]
    assert ":" in image and not image.endswith(":latest")


@pytest.mark.parametrize("name,service", list(SERVICES.items()))
def test_ports_only_bind_to_loopback(name, service):
    """Portas publicadas só em 127.0.0.1."""
    for port in service.get("ports", []):
        assert str(port).startswith("127.0.0.1:"), f"{name}: {port}"


def test_worker_waits_for_its_dependencies_to_be_healthy():
    """O worker só sobe com postgres, redis e wiremock saudáveis e o init do LocalStack concluído."""
    deps = SERVICES["contracts-worker"]["depends_on"]
    for name in ("postgres", "redis", "wiremock"):
        assert deps[name]["condition"] == "service_healthy"
    assert deps["localstack-init"]["condition"] == "service_completed_successfully"


def test_services_talk_through_compose_hostnames():
    """Nenhum serviço aponta para localhost para falar com outro container."""
    env = SERVICES["contracts-worker"]["environment"]
    assert env["POSTGRES_URL"].startswith("jdbc:postgresql://postgres:5432/")
    assert env["REDIS_HOST"] == "redis"
    assert env["AWS_ENDPOINT"] == "http://localstack:4566"
    assert env["CONTRACT_PROVIDER_URL"] == "http://wiremock:8080"
    assert "localhost" not in env["CONTRACTS_SQS_QUEUE_URL"]


def test_webhook_secret_is_never_hardcoded():
    """O segredo HMAC vem do ambiente do host, sem valor fixo no compose."""
    value = str(SERVICES["contracts-worker"]["environment"]["CONTRACTS_WEBHOOK_HMAC_SECRET"])
    assert value.startswith("${CONTRACTS_WEBHOOK_HMAC_SECRET")


def test_portal_depends_on_both_backends():
    """O portal faz proxy para o engine e para o worker."""
    deps = SERVICES["portal"]["depends_on"]
    assert {"rag-graph-engine", "contracts-worker"} <= set(deps)


def _healthcheck_command(name):
    test = SERVICES[name]["healthcheck"]["test"]
    return test[1:] if test[0] in ("CMD", "CMD-SHELL") else test


@pytest.mark.parametrize("name", RUNTIME)
def test_dev_tcp_healthcheck_requires_explicit_bash(name):
    """/dev/tcp é recurso do bash: CMD-SHELL usa sh (dash em imagens Debian/Ubuntu) e nunca passa."""
    test = SERVICES[name]["healthcheck"]["test"]
    if "/dev/tcp" in " ".join(test):
        assert test[0] == "CMD" and test[1] == "bash"


def test_worker_healthcheck_uses_a_binary_present_in_the_image():
    """A imagem temurin jammy traz curl e bash; o healthcheck usa um deles sem depender do sh."""
    test = SERVICES["contracts-worker"]["healthcheck"]["test"]
    assert test[0] == "CMD" and test[1] in ("curl", "bash")


NGINX = (Path(__file__).resolve().parents[2] / "portal" / "nginx.conf").read_text(encoding="utf-8")


def test_portal_proxy_exposes_only_the_contracts_listing():
    """O proxy do worker expõe só GET /contracts, nunca o webhook de assinatura."""
    assert re.search(r"location\s+=\s+/contracts-api/contracts\b", NGINX)
    assert not re.search(r"location\s+/contracts-api/\s*\{", NGINX)
    assert "limit_except GET" in NGINX


def test_portal_proxy_exposes_only_engine_routes_used_by_the_portal():
    """O proxy do engine expõe só /search, /graph e /graph/subgraph."""
    assert not re.search(r"location\s+/api/\s*\{", NGINX)
    for route in ("search", "graph"):
        assert re.search(rf"location\s+=\s+/api/{route}\b", NGINX)
