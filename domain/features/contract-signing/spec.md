# Feature Spec: Contract Signing & Async Idempotent Orchestration

- **Feature ID**: `contract-signing`
- **Versão**: `1.2.0`
- **Owner**: Core Contracts & Platform Engineering
- **Serviços Java**: `ContractSigningService`, `IdempotencyService`, `PendingContractsReconcilerJob`
- **Tabelas Postgres**: `contract_records`, `contract_idempotency_keys`
- **Filas SQS**: `contract-signing-events`, `contract-signing-events-dlq`
- **Provedores Externos**: `D4Sign`, `DocuSign`

## 1. Objetivo
Orquestrar o envio assíncrono de contratos para assinatura eletrônica (D4Sign / DocuSign Sandbox) a partir de eventos na fila **SQS**, garantindo **zero duplicidade** por meio de `Idempotency-Key` distribuída (Redis + Postgres), persistência do PDF original no **S3**, notificação via **Evolution API (WhatsApp)** e reconciliação periódica via **CronJob** (`@Scheduled`).

## 2. Fluxo Transacional
1. Produtor publica evento `ContractEvent` na fila SQS `contract-signing-events` contendo `idempotencyKey`, `contractId`, `contractNumber`, `customerTier`, `provider`, `recipientPhone` e `documentPayload`.
2. `ContractSigningService` consome o evento e solicita lock/validação ao `IdempotencyService`:
   - Primeiro tenta `SETNX` com TTL no **Redis** (`idempotency:contract:<key>`).
   - Confirma persistência na tabela `contract_idempotency_keys` (chave primária única no **Postgres**).
   - Se a chave já existir, o evento é descartado com segurança sem reenviar ao provedor nem duplicar notificações.
3. Armazena o PDF no bucket **S3** (`contracts-documents-bucket`) com chave determinística `contracts/<contractNumber>.pdf`.
4. Invoca o `ContractProviderPort` (`D4Sign` ou `DocuSign` via **WireMock** em ambiente local/sandbox).
5. Atualiza `contract_records` para `SENT` com `external_envelope_id`.
6. Publica notificação via `EvolutionApiNotificationAdapter` para o WhatsApp do signatário.

## 3. Reconciliação de Contratos Pendentes (CronJob)
- `PendingContractsReconcilerJob` executa periodicamente (`@Scheduled`) consultando contratos em `SENT` ou `PENDING`.
- Contratos com `expires_at` vencido são marcados como `EXPIRED`.
- Contratos ativos são consultados no provedor externo; se já estiverem `SIGNED`, o status é atualizado no Postgres e o cliente é notificado via Evolution API.
