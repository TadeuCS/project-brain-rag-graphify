"""Knowledge graph builder linking Feature -> BusinessRule -> JavaService -> PostgresTable -> SqsQueue -> ContractProvider."""

from __future__ import annotations

from dataclasses import asdict, dataclass, field
import json
from pathlib import Path
import re
from typing import Any


@dataclass(frozen=True)
class GraphNode:
    id: str
    node_type: str
    label: str
    metadata: dict[str, Any] = field(default_factory=dict)


@dataclass(frozen=True)
class GraphEdge:
    source: str
    target: str
    relation: str


@dataclass
class KnowledgeGraph:
    nodes: dict[str, GraphNode] = field(default_factory=dict)
    edges: list[GraphEdge] = field(default_factory=list)

    def add_node(self, node: GraphNode) -> None:
        self.nodes[node.id] = node

    def add_edge(self, source: str, target: str, relation: str) -> None:
        edge = GraphEdge(source=source, target=target, relation=relation)
        if edge not in self.edges:
            self.edges.append(edge)

    def extract_subgraph(self, root_id: str, max_hops: int = 3) -> KnowledgeGraph:
        """Extract a directed subgraph starting from root_id up to max_hops."""
        sub = KnowledgeGraph()
        if root_id not in self.nodes:
            return sub

        visited = {root_id}
        frontier = {root_id}
        sub.add_node(self.nodes[root_id])

        for _ in range(max_hops):
            next_frontier: set[str] = set()
            for edge in self.edges:
                if edge.source in frontier:
                    if edge.target in self.nodes:
                        sub.add_node(self.nodes[edge.target])
                        sub.add_edge(edge.source, edge.target, edge.relation)
                    if edge.target not in visited:
                        visited.add(edge.target)
                        next_frontier.add(edge.target)
            frontier = next_frontier
            if not frontier:
                break

        return sub

    def to_dict(self) -> dict[str, Any]:
        return {
            "nodes": [asdict(n) for n in self.nodes.values()],
            "edges": [asdict(e) for e in self.edges],
        }

    def to_json(self, indent: int = 2) -> str:
        return json.dumps(self.to_dict(), indent=indent, ensure_ascii=False)

    def to_mermaid(self) -> str:
        lines = ["graph LR"]
        for node in self.nodes.values():
            safe_id = re.sub(r"[^a-zA-Z0-9_]", "_", node.id)
            lines.append(f'    {safe_id}["{node.node_type}: {node.label}"]')
        for edge in self.edges:
            src = re.sub(r"[^a-zA-Z0-9_]", "_", edge.source)
            dst = re.sub(r"[^a-zA-Z0-9_]", "_", edge.target)
            lines.append(f"    {src} -->|{edge.relation}| {dst}")
        return "\n".join(lines)


# rules.yaml rule field -> (node id prefix, relation) for rule-level links
RULE_LINK_FIELDS: dict[str, tuple[str, str]] = {
    "service": ("service", "ENFORCED_BY"),
    "table": ("table", "READS_WRITES"),
    "event": ("queue", "EMITS_EVENT"),
    "provider": ("provider", "USES_PROVIDER"),
}


def _strip_quotes(value: str) -> str:
    value = value.strip()
    if (value.startswith('"') and value.endswith('"')) or (
        value.startswith("'") and value.endswith("'")
    ):
        return value[1:-1]
    return value


def _coerce_scalar(raw: str) -> Any:
    val = _strip_quotes(raw)
    if val.lower() == "true":
        return True
    if val.lower() == "false":
        return False
    if re.fullmatch(r"-?\d+", val):
        return int(val)
    if re.fullmatch(r"-?\d+\.\d+", val):
        return float(val)
    return val


def parse_rules_yaml(yaml_text: str) -> dict[str, Any]:
    """Parse structured feature rules.yaml using PyYAML if available, else stdlib parser."""
    try:
        import yaml  # type: ignore

        loaded = yaml.safe_load(yaml_text)
        if isinstance(loaded, dict):
            return loaded
    except ImportError:
        pass

    data: dict[str, Any] = {}
    current_list_key: str | None = None
    current_rule: dict[str, Any] | None = None

    for raw_line in yaml_text.splitlines():
        if not raw_line.strip() or raw_line.lstrip().startswith("#"):
            continue
        indent = len(raw_line) - len(raw_line.lstrip(" "))
        stripped = raw_line.strip()

        if indent == 0 and ":" in stripped:
            current_rule = None
            key, _, rest = stripped.partition(":")
            key = key.strip()
            rest = rest.strip()
            if rest:
                data[key] = _coerce_scalar(rest)
                current_list_key = None
            else:
                data[key] = []
                current_list_key = key
        elif indent == 2 and stripped.startswith("- ") and current_list_key:
            item_body = stripped[2:].strip()
            if current_list_key == "rules" and ":" in item_body:
                k, _, v = item_body.partition(":")
                current_rule = {k.strip(): _coerce_scalar(v)}
                data[current_list_key].append(current_rule)
            else:
                current_rule = None
                data[current_list_key].append(_coerce_scalar(item_body))
        elif indent >= 4 and current_rule is not None and ":" in stripped:
            k, _, v = stripped.partition(":")
            current_rule[k.strip()] = _coerce_scalar(v)

    return data


def build_knowledge_graph(features_dir: str | Path) -> KnowledgeGraph:
    """Scan domain/features/*/rules.yaml and build the Graphify knowledge graph."""
    root = Path(features_dir)
    graph = KnowledgeGraph()

    if not root.exists():
        return graph

    for rules_file in sorted(root.glob("*/rules.yaml")):
        parsed = parse_rules_yaml(rules_file.read_text(encoding="utf-8"))
        feature_name = str(parsed.get("feature", rules_file.parent.name))
        version = str(parsed.get("version", "1.0.0"))
        spec_path = rules_file.parent / "spec.md"

        feature_id = f"feature:{feature_name}"
        graph.add_node(
            GraphNode(
                id=feature_id,
                node_type="Feature",
                label=feature_name,
                metadata={
                    "version": version,
                    "owner": parsed.get("owner", "unknown"),
                    "rules_path": str(rules_file),
                    "spec_path": str(spec_path) if spec_path.exists() else None,
                },
            )
        )

        rules = parsed.get("rules", [])
        rule_ids: list[str] = []
        rule_links: dict[str, dict[str, str]] = {}
        for rule in rules:
            if not isinstance(rule, dict) or "id" not in rule:
                continue
            rule_node_id = f"rule:{rule['id']}"
            rule_ids.append(rule_node_id)
            rule_links[rule_node_id] = {
                k: str(rule[k]) for k in RULE_LINK_FIELDS if rule.get(k)
            }
            graph.add_node(
                GraphNode(
                    id=rule_node_id,
                    node_type="BusinessRule",
                    label=str(rule.get("name", rule["id"])),
                    metadata={
                        **rule,
                        "feature": feature_name,
                        "version": version,
                        "source_path": str(rules_file),
                    },
                )
            )
            graph.add_edge(feature_id, rule_node_id, "HAS_RULE")

        java_services = [str(s) for s in parsed.get("java_services", [])]
        postgres_tables = [str(t) for t in parsed.get("postgres_tables", [])]
        sqs_queues = [str(q) for q in parsed.get("sqs_queues", [])]
        providers = [str(p) for p in parsed.get("contract_providers", [])]

        service_ids: list[str] = []
        for svc in java_services:
            svc_id = f"service:{svc}"
            service_ids.append(svc_id)
            graph.add_node(GraphNode(id=svc_id, node_type="JavaService", label=svc))
            graph.add_edge(feature_id, svc_id, "IMPLEMENTED_BY")
            for r_id in rule_ids:
                # legacy: rules without an explicit `service` are enforced by all services
                if rule_links.get(r_id, {}).get("service") in (None, svc):
                    graph.add_edge(r_id, svc_id, "ENFORCED_BY")

        table_ids: list[str] = []
        for tbl in postgres_tables:
            tbl_id = f"table:{tbl}"
            table_ids.append(tbl_id)
            graph.add_node(GraphNode(id=tbl_id, node_type="PostgresTable", label=tbl))
            for svc_id in service_ids:
                graph.add_edge(svc_id, tbl_id, "PERSISTS_TO")

        queue_ids: list[str] = []
        for queue in sqs_queues:
            q_id = f"queue:{queue}"
            queue_ids.append(q_id)
            graph.add_node(GraphNode(id=q_id, node_type="SqsQueue", label=queue))
            for tbl_id in table_ids:
                graph.add_edge(tbl_id, q_id, "TRIGGERS_OR_TRACKS")
            for svc_id in service_ids:
                graph.add_edge(svc_id, q_id, "CONSUMES_FROM")

        for provider in providers:
            prov_id = f"provider:{provider}"
            graph.add_node(
                GraphNode(id=prov_id, node_type="ContractProvider", label=provider)
            )
            for q_id in queue_ids:
                graph.add_edge(q_id, prov_id, "DISPATCHES_TO")
            for svc_id in service_ids:
                graph.add_edge(svc_id, prov_id, "INTEGRATES_WITH")

        for r_id, links in rule_links.items():
            for field_name, value in links.items():
                prefix, relation = RULE_LINK_FIELDS[field_name]
                target = f"{prefix}:{value}"
                if field_name != "service" and target in graph.nodes:
                    graph.add_edge(r_id, target, relation)

    return graph
