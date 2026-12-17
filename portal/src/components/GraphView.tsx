import { useMemo, useState, type CSSProperties } from 'react';
import { api, type ApiClient } from '../api/client';
import { metaText, nodeDescription, nodeFile, type GraphEdge, type GraphNode, type NodeType } from '../api/types';
import { useAsync } from '../hooks/useAsync';
import { NODE_H, NODE_LABELS, NODE_ORDER, NODE_W, layoutGraph } from './graphLayout';
import { StateView } from './StateView';

export function GraphView({ client = api }: { client?: ApiClient }) {
  const { state, reload } = useAsync((s) => client.getGraph(s), [client]);
  const [hidden, setHidden] = useState<Set<NodeType>>(new Set());
  const [selected, setSelected] = useState<GraphNode | null>(null);

  const toggle = (t: NodeType) =>
    setHidden((h) => {
      const next = new Set(h);
      if (!next.delete(t)) next.add(t);
      return next;
    });

  return (
    <section aria-labelledby="graph-title">
      <h2 id="graph-title">Grafo de conhecimento</h2>
      <StateView state={state} onRetry={reload} isEmpty={(g) => g.nodes.length === 0} emptyMessage="Nenhum nó no grafo.">
        {(graph) => (
          <GraphCanvas
            nodes={graph.nodes}
            edges={graph.edges}
            hidden={hidden}
            selected={selected}
            onToggle={toggle}
            onSelect={setSelected}
          />
        )}
      </StateView>
    </section>
  );
}

interface CanvasProps {
  nodes: GraphNode[];
  edges: GraphEdge[];
  hidden: Set<NodeType>;
  selected: GraphNode | null;
  onToggle: (t: NodeType) => void;
  onSelect: (n: GraphNode) => void;
}

function GraphCanvas({ nodes, edges, hidden, selected, onToggle, onSelect }: CanvasProps) {
  const visible = useMemo(() => nodes.filter((n) => !hidden.has(n.node_type)), [nodes, hidden]);
  const { positions, width, height } = useMemo(() => layoutGraph(visible), [visible]);
  const file = selected && nodeFile(selected);
  const description = selected && nodeDescription(selected);

  return (
    <div className="graph-layout">
      <div className="graph-main">
        <fieldset className="filters">
          <legend>Filtrar por tipo</legend>
          {NODE_ORDER.map((t) => (
            <label key={t} className={`chip type-${t}`}>
              <input type="checkbox" checked={!hidden.has(t)} onChange={() => onToggle(t)} /> {NODE_LABELS[t]}
            </label>
          ))}
        </fieldset>
        <div className="graph-scroll">
          <svg
            viewBox={`0 0 ${width} ${height}`}
            style={{ '--graph-w': `${width}px` } as CSSProperties}
            role="group" aria-label="Grafo de features, regras e dependências">
            {edges.map((e) => {
              const a = positions[e.source];
              const b = positions[e.target];
              if (!a || !b) return null;
              const x1 = a.x + NODE_W;
              const y1 = a.y + NODE_H / 2;
              const x2 = b.x;
              const y2 = b.y + NODE_H / 2;
              const mx = (x1 + x2) / 2;
              return <path key={`${e.source}>${e.target}`} className="edge" d={`M${x1},${y1} C${mx},${y1} ${mx},${y2} ${x2},${y2}`} />;
            })}
            {visible.map((n) => {
              const p = positions[n.id]!;
              const pick = () => onSelect(n);
              return (
                <g
                  key={n.id}
                  className={`node type-${n.node_type}${selected?.id === n.id ? ' selected' : ''}`}
                  transform={`translate(${p.x},${p.y})`}
                  role="button"
                  tabIndex={0}
                  aria-label={`${NODE_LABELS[n.node_type]}: ${n.label}`}
                  aria-pressed={selected?.id === n.id}
                  onClick={pick}
                  onKeyDown={(ev) => {
                    if (ev.key === 'Enter' || ev.key === ' ') {
                      ev.preventDefault();
                      pick();
                    }
                  }}
                >
                  <title>{n.label}</title>
                  <rect width={NODE_W} height={NODE_H} rx={8} />
                  <text x={NODE_W / 2} y={NODE_H / 2} textAnchor="middle" dominantBaseline="central">
                    {n.label.length > 20 ? `${n.label.slice(0, 19)}…` : n.label}
                  </text>
                </g>
              );
            })}
          </svg>
        </div>
      </div>
      <aside className="details" aria-label="Detalhes do nó" aria-live="polite">
        {selected ? (
          <dl>
            <dt>Nome</dt>
            <dd>{selected.label}</dd>
            <dt>Tipo</dt>
            <dd>{NODE_LABELS[selected.node_type]}</dd>
            <dt>Arquivo</dt>
            <dd>{file ? <code>{file}</code> : '—'}</dd>
            <dt>Versão da regra</dt>
            <dd>{metaText(selected, 'version') ?? '—'}</dd>
            {description && (
              <>
                <dt>Descrição</dt>
                <dd>{description}</dd>
              </>
            )}
          </dl>
        ) : (
          <p className="muted">Selecione um nó para ver regra, arquivo e versão.</p>
        )}
      </aside>
    </div>
  );
}
