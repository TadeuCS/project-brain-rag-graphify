// Servidor HTTP do mock (imita o rag_graph_engine em http://127.0.0.1:8000). Rotas em app.mjs.
import { createServer } from 'node:http';
import { handle } from './app.mjs';

const port = Number(process.env.PORT ?? 8000);
const server = createServer((req, res) => {
  const { status, body } = handle(req.url ?? '/');
  res.writeHead(status, { 'Content-Type': 'application/json', 'Access-Control-Allow-Origin': '*' });
  res.end(JSON.stringify(body));
});

server.listen(port, '127.0.0.1', () => console.log(`mock API em http://127.0.0.1:${port}`));
