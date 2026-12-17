# contracts-worker

Worker Java 21 / Spring Boot 3 que processa de forma assíncrona e idempotente a assinatura de contratos:
SQS -> PDF no S3 -> envelope no provedor (D4Sign/DocuSign) -> webhook/reconciliação -> aviso por WhatsApp (Evolution API).

## Fluxo

```mermaid
sequenceDiagram
    participant Q as SQS
    participant C as SqsContractEventConsumer
    participant P as ContractProcessor
    participant R as Redis
    participant DB as Postgres
    participant S3
    participant SP as Provedor (D4Sign/DocuSign)
    participant W as SignatureWebhookController
    participant J as ContractReconciler
    participant E as Evolution API

    Q->>C: ContractEvent (long polling)
    C->>P: process(event)
    P->>R: SETNX idempotency key (TTL)
    P->>DB: INSERT chave única (constraint)
    alt chave duplicada
        P-->>C: resultado anterior (sem reprocessar)
    else nova
        P->>R: lock contracts:lock:{contract_number}
        P->>S3: PUT contracts/{n}.pdf
        P->>SP: criar envelope (retry com backoff em 5xx)
        P->>DB: status SENT + external_envelope_id
    end
    C->>Q: delete (somente após sucesso)
    Note over C,Q: falha: mensagem volta; na N-ésima entrega vai para a DLQ e o contrato vira FAILED
    SP->>W: POST /webhooks/signature (HMAC)
    W->>DB: SENT -> SIGNED (idempotente)
    W->>E: WhatsApp "contrato assinado"
    J->>SP: consulta SENT/PENDING (cron)
    J->>DB: corrige status ou expira vencidos
```

## Máquina de estados

`PENDING -> SENT | EXPIRED | FAILED`, `SENT -> SIGNED | EXPIRED | FAILED`. `SIGNED`, `EXPIRED` e `FAILED` são terminais.
Transições inválidas lançam `InvalidStatusTransitionException` no domínio; webhooks/reconciliador as ignoram sem erro.

## Componentes

| Classe | Responsabilidade |
|---|---|
| `SqsContractEventConsumer` | long polling, delete só após sucesso, DLQ ao atingir `max-receive-count` ou se o JSON for inválido |
| `IdempotencyService` | `SETNX` no Redis (TTL `contracts.idempotency.ttl-hours`) + constraint única no Postgres; duplicata devolve o resultado anterior |
| `RedisContractLock` | lock por `contract_number` (compare-and-delete via Lua) |
| `ContractProcessor` | PDF (gerador simples, sem dependência) -> S3 -> provedor -> `SENT` |
| `HttpSignatureProviderClient` | HTTP para `contracts.provider.base-url`; 5xx/IO são retentáveis, 4xx não |
| `SignatureWebhookController` | `POST /webhooks/signature`; HMAC-SHA256 em tempo constante sobre os bytes brutos do corpo (`X-Signature`); 401, 400, 404 ou 503 (lock) |
| `ContractsController` | `GET /contracts?page=&size=` paginado (size 1–100), ordenado por `updatedAt` desc e `contractNumber` asc; DTO `ContractSummary` sem campos internos; contrato em [`openapi.yaml`](openapi.yaml) |
| `ContractReconciler` | `@Scheduled(contracts.reconciler.cron)`; o provedor tem a palavra final, depois expira vencidos |
| `EvolutionApiClient` | WhatsApp; falha de notificação nunca desfaz o status |

## Configuração

Variáveis relevantes (veja `application.yml`): `CONTRACTS_SQS_QUEUE_URL`, `CONTRACTS_SQS_DLQ_URL`,
`CONTRACTS_SQS_MAX_RECEIVE_COUNT` (padrão 3), `CONTRACTS_WEBHOOK_HMAC_SECRET` (obrigatória; vazia rejeita todo webhook),
`CONTRACT_PROVIDER_URL`, `EVOLUTION_*`. O segredo HMAC nunca é versionado.

Timeouts HTTP: `contracts.provider.connect-timeout-ms` / `read-timeout-ms` e `contracts.evolution-api.*` (padrão 5s e 10s).
O S3 usa `contracts.aws.api-call-timeout-ms` (total, padrão 10s) e `api-call-attempt-timeout-ms` (por tentativa, padrão 5s).
Na inicialização, `RedisContractLock` valida que `max-attempts x (connect + read) + backoff` do provedor mais o
`api-call-timeout-ms` do S3 seja menor que `contracts.lock.ttl-seconds` (padrão: 3 x 15s + 0,6s + 10s = 55,6s < 60s); caso contrário a aplicação não sobe, pois o lock
expiraria no meio da chamada e outro worker poderia processar o mesmo contrato.

Deduplicação no provedor: `createEnvelope` envia o header `Idempotency-Key` com o `contractNumber` (estável entre
reentregas). Se o envelope for criado e o `save` falhar, o reprocessamento reenvia a mesma chave e o provedor devolve o
mesmo envelope; se o contrato já tiver `external_envelope_id`, nenhum envelope novo é criado. O telefone nulo é omitido
do corpo.

Atenção: o dedup no provedor só vale se ele honrar `Idempotency-Key`. D4Sign e DocuSign reais podem não honrar; nesse
caso a proteção contra envelope duplicado fica só no `external_envelope_id` salvo e no lock, e uma janela residual
(envelope criado, `save` perdido, outro worker) exige conferência no provedor. No WireMock o stub devolve
`envelopeId = env-<Idempotency-Key>`, determinístico, o que demonstra o dedup.

Os stubs do provedor ficam em `infra/wiremock/mappings/` (o stub de criação exige o header `Idempotency-Key`). O corpo do webhook esperado é
`{"envelopeId":"...","status":"SIGNED"}`.

## Testes

```bash
mvn verify   # ~129 testes sem containers (H2 em memória só nos testes); relatório JaCoCo em target/site/jacoco
```

Cobertura de instruções: ~97%. Cenários de falha cobertos: provedor 5xx (retry com backoff e depois erro), S3
indisponível, HMAC inválido (401), evento duplicado (inclusive com a chave perdida no Redis, contra um banco real),
chave órfã no Redis, lock ocupado e DLQ. `ApplicationContextTest` sobe o contexto real (pacote, `AppConfig` e
`application.yml`) com Redis e repositórios mockados.

## Limitações conhecidas

- Sem testes de integração com Redis/Postgres/SQS reais (decisão por memória); a constraint única é exercitada em H2
  (`IdempotencyPersistenceTest`), não em Postgres.
- `ContractEvent.pdfContent` trafega em base64 no SQS (limite de 256 KB): o `ContractEvent` rejeita PDFs acima de
  `MAX_PDF_BYTES` (~189 KB) com erro claro (no consumidor a mensagem vai para a DLQ como malformada); para PDFs grandes,
  enviar só a referência S3.
- Eventos com contrato ocupado (`ContractLockedException`/`ContractInProgressException`) nunca marcam FAILED; na última
  entrega (`max-receive-count`) o app os envia para a DLQ sem alterar o contrato. A fila e a DLQ com `redrivePolicy` são
  criadas por `infra/localstack/init-aws.sh` (chamado por `scripts/bootstrap-dev.sh` e pelo serviço one-shot `localstack-init` do `docker-compose.yml`; `VisibilityTimeout` padrão de 60s, igual ao TTL do lock).
- `handleExhausted` só leva PENDING a FAILED; contratos SENT ficam para o reconciliador. Se o provedor devolver 4xx na
  consulta de status, o reconciliador ainda expira contratos vencidos; 5xx/indisponível mantém o fail-safe (não expira).
- Falha ao enviar para a DLQ é logada (sem corpo da mensagem) e não aborta o lote; a mensagem permanece na fila.
- Se o worker cair entre a reserva da chave e o registro no Postgres, a chave órfã do Redis é reassumida na próxima entrega.
- Lock ocupado (`ContractLockedException`) não libera a chave de idempotência; se ela ficou `PROCESSING`, só é reassumida
  após 2x o TTL do lock, e entregas nesse intervalo contam para o `max-receive-count`.
