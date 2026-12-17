# ADR-0001: GET /contracts no worker e docker-compose único

- Status: aceita (integração da Fase 3)

## Contexto

O portal (3c) consumia um `GET /contracts` que não existia: só o mock o servia, com o campo `customer`, que o banco
não tem. O engine (3b) e o worker (3a) tinham cada um seu `docker-compose.yml` parcial, sem Dockerfiles.

## Decisão

1. O `contracts-worker` expõe `GET /contracts` paginado (envelope `{items, page, size, totalElements}`, `size` 1–100,
   ordem `updatedAt` desc e `contractNumber` asc). O DTO público traz `customerTier` e omite id, telefone e chave S3.
   O portal troca `customer` por `customerTier`.
2. Cada serviço mantém seu `openapi.yaml`; o portal guarda snapshots e um teste falha se eles divergirem dos arquivos
   reais, ou se enums, `required` e tipos de fixtures e mock mudarem. O worker e o engine testam suas respostas reais
   contra o próprio `openapi.yaml`.
3. Um `docker-compose.yml` único sobe postgres (pgvector), redis, localstack (com init one-shot), wiremock, worker,
   engine e portal: imagens fixas, `mem_limit`, healthchecks e portas só em `127.0.0.1`.
4. A Evolution API sai do compose (a imagem era `latest` e o aviso de WhatsApp já é tolerante a falha); o worker aponta
   `EVOLUTION_API_URL` para o WireMock e o aviso falha só com log.

## Consequências

- Sem autenticação em `GET /contracts` (stack local); antes de expor fora da máquina é preciso proteger a rota.
- O portal mostra só a primeira página (100); paginação na UI fica no backlog.
- Os Dockerfiles não foram construídos de ponta a ponta nesta integração (só o do engine, com smoke test).
