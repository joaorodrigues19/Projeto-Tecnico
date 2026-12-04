# Payments API — Loja Digital

API REST de pagamentos de uma loja de produtos digitais (cursos, e-books, assinaturas), integrada ao **Gateway Juntos Se Faz** em ambiente de testes (staging).

Desenvolvida para o desafio técnico de Desenvolvedor Back-end Júnior.

## Objetivo

Permitir que a loja **crie, consulte e acompanhe pagamentos** com segurança e consistência:

- cada pagamento é validado, salvo no banco e enviado ao gateway;
- o status segue regras de transição explícitas (o gateway de staging não valida transições, então essa responsabilidade é da API);
- falhas do gateway (timeout, token inválido, limite de requisições, erro 5xx) são tratadas sem perder o registro do pagamento;
- repetições de requisição não geram cobrança duplicada (idempotência);
- mudanças de status podem chegar por webhook assinado.

## Tecnologias

| Item | Escolha |
|---|---|
| Linguagem | Java 21 |
| Framework | Spring Boot 3.5 (Web, Validation, Data JPA, Actuator) |
| Banco de dados | PostgreSQL 16 |
| Migrações | Flyway |
| Cliente HTTP | Spring `RestClient` com timeouts |
| Documentação | springdoc-openapi (OpenAPI 3 + Swagger UI) |
| Testes | JUnit 5, Mockito, MockMvc, MockRestServiceServer, H2 em memória |
| Execução | Maven Wrapper com PostgreSQL local, ou Docker Compose |

## Arquitetura

Organização por funcionalidade, com responsabilidades separadas em camadas:

```
src/main/java/com/desafio/payments
├── payment
│   ├── domain       Entidades (Payment, PaymentStatusHistory) e regras de status
│   ├── repository   Acesso ao banco (Spring Data JPA) e filtros de listagem
│   ├── service      Regras de negócio: criação, idempotência, cancelamento, estorno, retry
│   └── web          Controller REST e DTOs de entrada/saída
├── gateway          Cliente HTTP do Juntos Se Faz e classificação de erros
├── webhook          Recebimento de notificações com assinatura HMAC e idempotência
├── config           Autenticação por API key, request ID, OpenAPI, propriedades
└── common           Tratamento global de erros (Problem Details) e paginação
```

Decisões principais:

- **Regras de status no domínio.** `Payment.transitionTo()` é o único jeito de mudar o status. Ele valida a transição e grava uma linha em `payment_status_history`.
- **Gateway fora da transação de banco.** O pagamento é salvo como `PENDING`, o gateway é chamado e só então o resultado é gravado. Uma lentidão do gateway não segura conexões do banco, e nenhum pagamento enviado fica sem registro.
- **Erros no padrão RFC 9457 (Problem Details)**, com `Content-Type: application/problem+json`, sem stack trace nem detalhes internos.
- **Concorrência:** coluna `version` (lock otimista) evita que duas requisições simultâneas sobrescrevam o status uma da outra.

## Integração escolhida: Gateway Juntos Se Faz (staging)

- Base URL: `https://www.juntosefaz.com.br/gateway/api/v1`
- Autenticação: `Authorization: Bearer <GATEWAY_TOKEN>`
- Endpoints usados: `POST /payments`, `POST /payments/{id}/cancel`, `POST /payments/{id}/refund`

### Fluxo de pagamento

```
Cliente ──POST /api/v1/payments──▶ API
                                   1. valida os dados (400 se inválido)
                                   2. verifica Idempotency-Key (200 se repetição, 409 se conflito)
                                   3. salva o pagamento como PENDING
                                   4. POST /payments no gateway
                                      ├─ sucesso → grava gatewayPaymentId, pixCode e status → 201
                                      └─ falha   → marca FAILED com o motivo → 502 ou 503 (com paymentId)

Gateway ──POST /webhooks/gateway──▶ API   (assinatura HMAC; aplica a mudança uma única vez)
```

### Status e transições

```
PENDING  ──▶ APPROVED | DECLINED | FAILED | CANCELLED | EXPIRED
FAILED   ──▶ PENDING            (POST /{id}/retry)
APPROVED ──▶ REFUNDED           (POST /{id}/refund)
DECLINED, CANCELLED, REFUNDED, EXPIRED são finais.
```

Uma transição não permitida retorna **409** com o status atual e as transições possíveis.

### Tratamento de erros do gateway

| Situação no gateway | Classificação | Resposta da API | Status do pagamento |
|---|---|---|---|
| 401/403 ou token não configurado | `AUTHENTICATION` | 502 | FAILED |
| 400, 413, 422 | `REJECTED` | 502 | FAILED |
| 429 | `RATE_LIMITED` | 503 + `Retry-After: 60` | FAILED |
| 5xx, timeout, conexão recusada | `UNAVAILABLE` | 503 | FAILED |
| Resposta sem `id` ou JSON inválido | `INVALID_RESPONSE` | 502 | FAILED |

Na criação, o pagamento fica `FAILED` e pode ser reenviado com `POST /api/v1/payments/{id}/retry`. Em cancelamento e estorno, o status **não muda** se o gateway falhar.

### Sandbox

O gateway de staging permite forçar o resultado. Use o campo opcional `simulatedStatus` (`APPROVED`, `DECLINED` ou `FAILED`) na criação. Sem ele, o pagamento fica `PENDING` até chegar um webhook.

## Endpoints

Todas as rotas `/api/**` exigem o cabeçalho `X-API-Key`.

| Método | Rota | Descrição |
|---|---|---|
| POST | `/api/v1/payments` | Cria um pagamento (aceita `Idempotency-Key`) |
| GET | `/api/v1/payments/{id}` | Consulta um pagamento |
| GET | `/api/v1/payments` | Lista com filtros (`status`, `method`, `customerEmail`, `from`, `to`) e paginação (`page`, `size`) |
| GET | `/api/v1/payments/{id}/history` | Histórico de mudanças de status |
| POST | `/api/v1/payments/{id}/cancel` | Cancela um pagamento `PENDING` |
| POST | `/api/v1/payments/{id}/refund` | Estorna um pagamento `APPROVED` |
| POST | `/api/v1/payments/{id}/retry` | Reenvia ao gateway um pagamento `FAILED` |
| POST | `/webhooks/gateway` | Recebe mudanças de status (assinatura HMAC, sem API key) |
| GET | `/actuator/health` | Health check |

A documentação completa (schemas, exemplos, status HTTP) está no Swagger UI.

## Como executar

### Pré-requisitos

- **Opção A:** Docker e Docker Compose
- **Opção B:** Java 21 e um PostgreSQL 16 (instalado na máquina ou via Docker). O Maven não precisa estar instalado: o projeto inclui o Maven Wrapper (`./mvnw` ou `.\mvnw.cmd`).

### 1. Configurar as variáveis de ambiente

```bash
cp .env.example .env
```

Edite o `.env`:

| Variável | Descrição |
|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` | Conexão com o PostgreSQL |
| `GATEWAY_BASE_URL` | URL base do gateway (já preenchida com o staging) |
| `GATEWAY_TOKEN` | Token do painel do Juntos Se Faz (menu **Credenciais API**) |
| `GATEWAY_TIMEOUT_MS` | Timeout das chamadas ao gateway (padrão 5000) |
| `API_KEY` | Chave que os clientes enviam em `X-API-Key` |
| `WEBHOOK_SECRET` | Segredo para validar a assinatura dos webhooks |
| `SERVER_PORT` | Porta da API (padrão 8080) |

Para gerar valores aleatórios para `API_KEY` e `WEBHOOK_SECRET`:

```bash
openssl rand -hex 32
```

O `.env` está no `.gitignore` e nunca deve ser versionado. A aplicação não sobe se `API_KEY` ou `WEBHOOK_SECRET` estiverem vazios.

### 2A. Rodar com Docker Compose

```bash
docker compose up --build
```

Sobe o PostgreSQL e a API. O Flyway cria as tabelas automaticamente na primeira execução. Os logs da API saem em JSON (formato ECS), com `requestId` em cada linha.

### 2B. Rodar localmente com Maven (sem Docker)

Use um PostgreSQL 16 instalado na máquina e crie o banco (o nome deve ser o de `DB_NAME`):

```sql
CREATE DATABASE payments;
```

Ajuste `DB_USER` e `DB_PASSWORD` no `.env` para um usuário com acesso a esse banco. Se preferir, suba só o banco do Compose com `docker compose up -d db`.

Carregue o `.env` e inicie a aplicação. O Flyway cria as tabelas na primeira execução.

Linux/macOS:

```bash
set -a && source .env && set +a
./mvnw spring-boot:run
```

Windows (PowerShell):

```powershell
Get-Content .env | Where-Object { $_ -match '^\w+=' } | ForEach-Object {
  $k, $v = $_ -split '=', 2
  [Environment]::SetEnvironmentVariable($k, $v, 'Process')
}
.\mvnw.cmd spring-boot:run
```

No PowerShell, envie corpos JSON ao `curl.exe` a partir de um arquivo (`--data-binary "@body.json"`), porque as aspas de um JSON passado direto na linha de comando são alteradas.

### 3. Acessar o Swagger UI

**http://localhost:8080/swagger-ui.html**

1. Clique em **Authorize** e informe o valor de `API_KEY`.
2. Abra `POST /api/v1/payments`, clique em **Try it out**, escolha um dos exemplos e execute.
3. Copie o `id` retornado e teste `GET /api/v1/payments/{id}`, `/history`, `/refund` etc.

O JSON da especificação OpenAPI fica em `http://localhost:8080/v3/api-docs`.

### Exemplos com cURL

```bash
API=http://localhost:8080
KEY=<valor de API_KEY>

# Criar um pagamento Pix aprovado (sandbox)
curl -s -X POST $API/api/v1/payments \
  -H "X-API-Key: $KEY" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{
    "amount": 149.90,
    "method": "PIX",
    "description": "Curso online de Java",
    "customer": { "name": "Maria Silva", "email": "maria.silva@example.com" },
    "orderReference": "PEDIDO-1001",
    "simulatedStatus": "APPROVED"
  }'

# Consultar
curl -s $API/api/v1/payments/<id> -H "X-API-Key: $KEY"

# Listar aprovados
curl -s "$API/api/v1/payments?status=APPROVED&page=0&size=20" -H "X-API-Key: $KEY"

# Estornar
curl -s -X POST $API/api/v1/payments/<id>/refund \
  -H "X-API-Key: $KEY" -H "Content-Type: application/json" \
  -d '{"reason": "Cliente desistiu"}'
```

### Simular um webhook

Crie um pagamento sem `simulatedStatus` (fica `PENDING`) e use o `gatewayPaymentId` da resposta:

```bash
SECRET=<valor de WEBHOOK_SECRET>
BODY='{"id":"evt_001","type":"payment.updated","data":{"id":"<gatewayPaymentId>","status":"approved"}}'
SIG=$(printf '%s' "$BODY" | openssl dgst -sha256 -hmac "$SECRET" | sed 's/^.* //')

curl -s -X POST http://localhost:8080/webhooks/gateway \
  -H "Content-Type: application/json" \
  -H "X-Webhook-Signature: sha256=$SIG" \
  -d "$BODY"
```

Enviar o mesmo evento de novo retorna `DUPLICATE`, e o status não é aplicado duas vezes.

## Testes

```bash
.\mvnw.cmd test
```

Os testes usam H2 em memória (modo PostgreSQL) e um gateway simulado, então não precisam de banco, Docker nem token. Eles cobrem:

- **Domínio:** transições válidas e inválidas, histórico, estados finais.
- **Cliente do gateway** (`MockRestServiceServer`): mapeamento de 401, 400, 422, 429, 500 e 503, timeout, JSON inválido, resposta sem `id` e token ausente.
- **API** (`MockMvc` + banco): criação, validação (400), autenticação (401), idempotência (replay e conflito), falha do gateway (502/503 com `FAILED`), retry, consulta, 404, UUID inválido, filtros, paginação, cancelamento, estorno e transições inválidas (409).
- **Webhooks:** assinatura válida e inválida, evento duplicado, transição ignorada, pagamento desconhecido e campos obrigatórios.

## Limitações conhecidas

- **Timeout de leitura do gateway vira `FAILED`.** Quando o gateway não responde a tempo, o pagamento é marcado como `FAILED` e pode ser reenviado com `retry`. Mas "sem resposta" não garante "não criado": se a requisição chegou ao gateway antes do timeout, o pagamento pode existir lá. O ideal seria manter o pagamento `PENDING` ("aguardando confirmação do gateway") e, antes de reenviar, consultar o gateway por `reference` (`GET /payments?reference=<id local>`, o UUID que a API já envia). O ambiente de staging não tem persistência e não filtra registros reais nessa consulta, por isso ela não foi implementada.
- **Cancelamento e estorno simultâneos.** Duas requisições de `cancel` ou `refund` ao mesmo tempo ainda podem chamar o gateway duas vezes antes de uma delas receber 409. A solução seria reservar a operação antes de chamar o gateway, com estados intermediários `REFUNDING`/`CANCELLING` gravados com lock otimista (só quem conseguir gravar chama o gateway), ou aceitar `Idempotency-Key` também nesses endpoints.

## Segurança

- Credenciais apenas em variáveis de ambiente; `.env.example` sem segredos.
- Autenticação por `X-API-Key`, com comparação em tempo constante.
- Webhooks autenticados por HMAC-SHA256 do corpo bruto, também com comparação em tempo constante.
- Validação de todos os dados de entrada (valor, moeda, e-mail, tamanhos, formato da `Idempotency-Key`).
- Respostas de erro sem stack trace ou mensagens internas.
- `X-Request-Id` aceito só com caracteres seguros, para evitar injeção de texto nos logs.
- Container roda com usuário não-root.

## Uso de inteligência artificial

- **Ferramentas:** Claude (Anthropic) e Claude Code integrado ao IntelliJ IDEA.
- **Como foi usado:** para acelerar o desenvolvimento, a IA gerou a versão inicial do projeto (estrutura, regras de pagamento, integração com o gateway, testes automatizados, README e documentação do Swagger) a partir do planejamento feito em conjunto. A partir dela, fui conduzindo os ajustes necessários.
- **Revisão e validação:** revisei o código e as decisões de design; rodei os 52 testes automatizados (todos passaram); subi a API com PostgreSQL local e testei pessoalmente pelo Swagger com o token real do sandbox: criação de pagamento Pix (201 com `gatewayPaymentId`), consulta, histórico e regras de transição de status (409 em transições inválidas).

## Link da API hospedada

API hospedada no Render (plano gratuito), com banco PostgreSQL do próprio Render:

- **API:** https://payments-api-09m1.onrender.com
- **Swagger UI:** https://payments-api-09m1.onrender.com/swagger-ui.html

Observações:
- A instância gratuita hiberna após 15 minutos sem uso, então a primeira requisição pode levar cerca de 1 minuto.
- A chave de acesso (`X-API-Key`) do ambiente hospedado foi enviada no e-mail de entrega.
