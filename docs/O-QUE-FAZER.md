---
title: "Projeto A3: o que falta fazer"
subtitle: "Checklist do Guilherme, passo a passo"
date: "26/11/2026"
---

# Como usar este arquivo

O backend está pronto e testado no emulador (o "Firebase de mentirinha" que roda no computador). O que falta é ligar tudo no **Firebase de verdade**, rodar no seu computador, ligar o front e preparar a apresentação. Vá marcando cada item.

Regra de ouro: **as chaves do Firebase (arquivos `.json`) e o arquivo `.env` nunca vão para o GitHub, nunca vão para o chat, nunca vão para print.** O `.gitignore` já bloqueia, mas confira antes de cada commit com `git status`.

# 1. Criar os 3 projetos no Firebase

- [ ] Entrar em https://console.firebase.google.com com sua conta Google.
- [ ] Criar o projeto **a3-auth** (pode desligar o Google Analytics).
- [ ] Criar o projeto **a3-estoque**.
- [ ] Criar o projeto **a3-pedidos**.
- [ ] Anotar o **id real** de cada projeto (Configurações do projeto > Geral > "Código do projeto"). Às vezes o Firebase coloca um final, tipo `a3-auth-1a2b3`. Se colocar, é esse id completo que vai nas variáveis.

Por que 3 projetos? Porque o trabalho pede banco separado por serviço. Cada projeto tem o seu banco `(default)`, que é grátis.

# 2. Ligar o login por e-mail e senha (só no a3-auth)

- [ ] No projeto a3-auth: **Authentication > Começar > Método de login > E-mail/senha > Ativar > Salvar**.
- [ ] Não precisa ativar "Link por e-mail".

# 3. Criar o banco Firestore (nos 3 projetos)

Em cada um dos 3 projetos:

- [ ] **Firestore Database > Criar banco de dados**.
- [ ] Modo: **produção**.
- [ ] Local: **southamerica-east1 (São Paulo)**. Atenção: depois não dá para trocar.
- [ ] Aba **Regras**: apagar o que estiver lá, colar o conteúdo do arquivo `firestore.rules` do projeto e clicar em **Publicar**. Essas regras bloqueiam qualquer acesso direto de app ou navegador; só os nossos serviços (com a chave de serviço) conseguem ler e gravar.

# 4. Gerar as chaves de serviço (nos 3 projetos)

- [ ] Em cada projeto: **Configurações do projeto (engrenagem) > Contas de serviço > Gerar nova chave privada > Gerar chave**. Baixa um arquivo `.json`.
- [ ] Criar uma pasta **fora** do projeto, por exemplo `~/chaves-a3/`.
- [ ] Renomear e mover os arquivos para lá:
  - `~/chaves-a3/a3-auth-key.json`
  - `~/chaves-a3/a3-estoque-key.json`
  - `~/chaves-a3/a3-pedidos-key.json`
- [ ] **Nunca** colocar esses arquivos dentro da pasta do projeto (a não ser na pasta `chaves/`, que é ignorada pelo Git e só é usada pelo Docker).

Se uma chave vazar (foi para o GitHub, chat, print): volte em Contas de serviço, **apague a chave** e gere outra.

# 5. Pegar a chave Web (API key)

- [ ] No projeto a3-auth: **Configurações do projeto > Geral > Chave de API da Web**. Copie. É o valor de `FIREBASE_API_KEY`.
- [ ] Essa chave fica só no auth-service. O front nunca recebe ela.

# 6. Variáveis de ambiente (nomes exatos que o código lê)

Gerar o token interno (um segredo que só o gateway, os serviços e o worker conhecem; **mínimo de 32 caracteres**, o mesmo valor em todos):

```bash
openssl rand -hex 32
```

| Serviço | Variável | Valor |
|---|---|---|
| todos os 5 | `TOKEN_INTERNO` | o valor gerado acima (igual em todos) |
| auth-service | `FIREBASE_PROJECT_ID` | id real do a3-auth |
| auth-service | `FIREBASE_CREDENCIAIS` | caminho de `a3-auth-key.json` |
| auth-service | `FIREBASE_API_KEY` | chave Web do a3-auth |
| auth-service | `ADMIN_EMAILS` | seu e-mail (vários separados por vírgula). Quem se cadastra com ele vira ADMIN |
| estoque-service | `FIREBASE_PROJECT_ID` | id real do a3-estoque |
| estoque-service | `FIREBASE_CREDENCIAIS` | caminho de `a3-estoque-key.json` |
| pedido-service | `FIREBASE_PROJECT_ID` | id real do a3-pedidos |
| pedido-service | `FIREBASE_CREDENCIAIS` | caminho de `a3-pedidos-key.json` |
| pedido-service | `ESTOQUE_URL` | `http://localhost:8082` (já é o padrão) |
| notificacao-worker | `AUTH_PROJECT_ID`, `ESTOQUE_PROJECT_ID`, `PEDIDOS_PROJECT_ID` | os 3 ids reais |
| notificacao-worker | `AUTH_CREDENCIAIS`, `ESTOQUE_CREDENCIAIS`, `PEDIDOS_CREDENCIAIS` | os 3 caminhos das chaves |
| notificacao-worker | `ESTOQUE_URL`, `PEDIDO_URL` | `http://localhost:8082` e `http://localhost:8083` (já são o padrão) |
| gateway | `AUTH_PROJECT_ID` | id real do a3-auth (para conferir o token) |
| gateway | `CORS_ORIGENS` | endereço do front, ex.: `http://localhost:5500` |

Opcionais: `PORT` (troca a porta), `SWAGGER=true` (liga o Swagger no serviço), `INTERVALO_MS` (de quanto em quanto tempo o worker olha os eventos, padrão 2000).

No gateway, as variáveis `AUTH_URL_1`, `ESTOQUE_URL_1`, `ESTOQUE_URL_2`, `PEDIDO_URL_1`, `PEDIDO_URL_2` dizem onde estão as cópias de cada serviço. Rodando tudo no IntelliJ, sem Docker, não precisa mexer (o padrão aponta para localhost).

# 7. Abrir no IntelliJ e criar as Run Configurations

- [ ] **File > Open** e escolher a pasta raiz `a3-estoque`.
- [ ] Na aba **Maven** (lado direito): clicar no **+** e adicionar os 5 `pom.xml` (gateway, auth-service, estoque-service, pedido-service, notificacao-worker). Esperar baixar as dependências.
- [ ] **File > Project Structure > SDK: 21**.
- [ ] Para cada serviço, abrir a classe `...Application.java`, clicar no **play verde** uma vez (vai falhar por falta de variável, normal) e depois ir em **Run > Edit Configurations**.
- [ ] Em **Environment variables**, colar no formato `NOME=valor;NOME2=valor2`. Exemplo do auth-service:

```
TOKEN_INTERNO=cole-aqui-o-token;FIREBASE_PROJECT_ID=a3-auth;FIREBASE_CREDENCIAIS=/home/SEU_USUARIO/chaves-a3/a3-auth-key.json;FIREBASE_API_KEY=cole-aqui;ADMIN_EMAILS=SEU_EMAIL
```

- [ ] Dica: criar uma **Compound** (Run > Edit Configurations > + > Compound) com os 5, para subir tudo com um clique.

# 8. Ordem para rodar

1. auth-service (8081)
2. estoque-service (8082)
3. pedido-service (8083)
4. notificacao-worker (8084)
5. gateway (8080)

- [ ] Conferir se cada um subiu: `http://localhost:8081/actuator/health` (e 8082, 8083, 8084, 8080) tem que mostrar `{"status":"UP"}`.

# 9. Testar

**Testes unitários** (não precisam de Firebase), dentro de cada pasta de serviço:

```bash
./mvnw test
```

**Com curl** (tudo pelo gateway, porta 8080):

```bash
# troque SEU_NOME, SEU_EMAIL e SUA_SENHA (senha com letras e números, mínimo 8)
# 1. cadastro (use o e-mail que está em ADMIN_EMAILS para virar admin)
curl -X POST localhost:8080/auth/cadastro -H "Content-Type: application/json" \
  -d '{"nome":"SEU_NOME","email":"SEU_EMAIL","senha":"SUA_SENHA","aceiteTermos":true}'

# 2. login: copie o "idToken" da resposta
curl -X POST localhost:8080/auth/login -H "Content-Type: application/json" \
  -d '{"email":"SEU_EMAIL","senha":"SUA_SENHA"}'

# 3. criar produto (admin)
curl -X POST localhost:8080/produtos -H "Authorization: Bearer COLE_O_ID_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"nome":"Notebook","preco":3500,"quantidadeInicial":5,"estoqueMinimo":1}'

# 4. comprar
curl -X POST localhost:8080/pedidos -H "Authorization: Bearer COLE_O_ID_TOKEN" \
  -H "Content-Type: application/json" -d '{"itens":[{"produtoId":"ID_DO_PRODUTO","quantidade":1}]}'
```

- [ ] Abrir o Console do Firebase e ver os documentos aparecendo (`usuarios`, `produtos`, `movimentacoes`, `pedidos`, `eventos`).

**Com Swagger:** rodar o serviço com `SWAGGER=true` e abrir `http://localhost:8082/swagger-ui.html` (troque a porta). Chamando o serviço direto, sem passar pelo gateway, é preciso mandar o header `X-Internal-Token` com o token interno.

**Teste completo** (34 verificações): `ADMIN_EMAIL=E_MAIL_DE_TESTE bash testes/teste-completo.sh` com tudo rodando. Atenção: só use `LIMPAR_EMULADOR=sim` no emulador; na nuvem ele não apaga nada, mas os dados de teste ficam lá (apague pelo Console depois). O `ADMIN_EMAIL` do teste precisa estar em `ADMIN_EMAILS`; use um e-mail só de teste. A senha é sorteada a cada execução (ou passe `SENHA_TESTE`).

# 10. Rodar com Docker (escala horizontal)

- [ ] Instalar o Docker.
- [ ] Na raiz do projeto: `mkdir chaves` e copiar as 3 chaves para lá com os nomes `a3-auth-key.json`, `a3-estoque-key.json`, `a3-pedidos-key.json`.
- [ ] `cp .env.exemplo .env` e preencher (token interno, API key, ids reais dos 3 projetos, ADMIN_EMAILS, CORS_ORIGENS).
- [ ] Subir: `docker compose up --build`. Sobem 1 gateway, 1 auth, 2 estoques, 2 pedidos e 2 workers.
- [ ] Mais cópias do worker: `docker compose up --build --scale worker=4`.
- [ ] Mostrar a escala: `docker compose logs -f worker` (cada cópia tem um nome `worker-xxxx` e pega eventos diferentes) e `docker compose logs -f estoque-1 estoque-2` (o gateway alterna entre as duas cópias).

Observação: estoque e pedido têm as cópias com nome fixo (`estoque-1`, `estoque-2`), porque o gateway precisa saber o endereço de cada uma. O `--scale` funciona direto só no worker.

# 11. Ligar o front que já existe

O front antigo (`frontend/js/ApiClient.js` no repositório, branch `main`) foi feito para o gateway em Node. O gateway Java tem outros caminhos e outros nomes de campo. O que muda:

| No front antigo | No gateway Java |
|---|---|
| base `http://localhost:8080/api` ou `/api` | base `http://localhost:8080` (sem `/api`) |
| `POST /auth/registrar` | `POST /auth/cadastro`, e precisa mandar `aceiteTermos: true` (LGPD). Senha: 8+ caracteres com letras e números |
| `POST /auth/login` devolve `accessToken`, `refreshToken`, `usuario` | devolve `idToken`, `refreshToken`, `expiraEmSegundos`, `usuarioId`. Use `idToken` como "accessToken" e chame `GET /auth/me` para pegar nome e papel |
| `POST /auth/renovar` | `POST /auth/refresh` (mesmo corpo `{refreshToken}`; devolve o mesmo formato do login) |
| `POST /auth/sair` | `POST /auth/logout` (com token; responde 204 sem corpo) |
| papel `'admin'` (minúsculo) | papel `"ADMIN"` ou `"CLIENTE"` (maiúsculo) |
| `GET /auth/usuarios`, `PATCH /auth/usuarios/{id}/papel` | **não existem**. Quem é admin é definido por `ADMIN_EMAILS` |
| `GET/POST /estoque/produtos` | `GET/POST /produtos`. No POST: `quantidade` virou `quantidadeInicial`, `preco` é obrigatório, `sku` não existe |
| `POST /estoque/produtos/{id}/movimentacoes` com `tipo` ENTRADA/SAIDA | entrada: `POST /produtos/{id}/entradas` com `{quantidade}`. Saída só acontece comprando (`POST /pedidos`) |
| `GET /estoque/movimentacoes` (todas) | `GET /produtos/{id}/movimentacoes` (por produto, só admin) |
| `GET /estoque/notificacoes` | **não existe**. As notificações do worker vão para o log |
| header `X-Instancia` na resposta | não existe |
| (não tinha) | pedidos: `POST /pedidos`, `GET /pedidos`, `GET /pedidos/{id}`, `POST /pedidos/{id}/cancelar` |
| (não tinha) | LGPD: `GET /auth/me/dados`, `PATCH /auth/me`, `PUT /auth/me/consentimentos`, `DELETE /auth/me` |

- [ ] Colocar o endereço onde o front roda em `CORS_ORIGENS` no gateway (ex.: Live Server do VS Code: `http://localhost:5500,http://127.0.0.1:5500`). Sem isso o navegador bloqueia.
- [ ] Erros sempre vêm como `{"status": 409, "erro": "mensagem"}`, então o `dados.erro` do ApiClient continua funcionando.
- [ ] Token expirado dá **401**: o front chama `/auth/refresh` e repete, como já fazia.

## Lista completa das rotas do gateway (porta 8080)

"Token" = header `Authorization: Bearer <idToken>`. Todo erro: `{"status": número, "erro": "mensagem"}`.
Erros que qualquer rota pode dar: 400 (JSON inválido ou campo inválido, a mensagem diz qual), 404 (rota não existe ou caminho com `/interno` ou `..`), 413 (corpo maior que 64 KB), 429 (passou de 300 requisições por minuto por IP; no login e cadastro o limite é 20 por minuto), 500 (erro interno, sem detalhes).

| Método e rota | Token | Envia (JSON) | Recebe (JSON) | Erros |
|---|---|---|---|---|
| `POST /auth/cadastro` | não | `nome` (2 a 100), `email`, `senha` (8 a 128, letras e números), `aceiteTermos` (true), `aceiteMarketing` (opcional) | 201: `id`, `nome`, `email`, `papel` | 400, 409 e-mail já usado, 429, 503 |
| `POST /auth/login` | não | `email`, `senha` | 200: `idToken`, `refreshToken`, `expiraEmSegundos`, `usuarioId` | 400, 401 e-mail ou senha errados, 429 (5 senhas erradas bloqueiam o e-mail por 15 min) |
| `POST /auth/refresh` | não | `refreshToken` | 200: igual ao login | 400, 401 sessão expirada |
| `POST /auth/logout` | sim | nada | 204 sem corpo (desloga em todos os aparelhos) | 401, 503 |
| `GET /auth/me` | sim | nada | 200: `id`, `nome`, `email`, `papel` | 401, 404 |
| `PATCH /auth/me` | sim | `nome` (2 a 100) | 200: `id`, `nome`, `email`, `papel` | 400, 401, 404, 503 |
| `GET /auth/me/dados` | sim | nada | 200: `controlador`, `finalidade`, `id`, `nome`, `email`, `papel`, `criadoEm`, `versaoTermos`, `termosAceitosEm`, `aceitaMarketing`, `marketingAtualizadoEm`, `pedidos` | 401, 404 |
| `PUT /auth/me/consentimentos` | sim | `aceiteMarketing` (true/false) | 200: mesmo formato de `/auth/me/dados` | 400, 401, 404 |
| `DELETE /auth/me` | sim | nada | 204 sem corpo (apaga a conta; os pedidos são anonimizados pelo worker) | 401, 503 |
| `GET /produtos` | não | nada | 200: lista de `id`, `nome`, `descricao`, `preco`, `quantidade`, `estoqueMinimo` (só ativos, até 200) | 429 |
| `GET /produtos/{id}` | não | nada | 200: um produto (mesmos campos) | 400 id inválido, 404 |
| `POST /produtos` | sim, ADMIN | `nome` (até 120), `descricao` (opcional, até 500), `preco` (0 ou mais), `quantidadeInicial` (opcional), `estoqueMinimo` (opcional) | 201: produto | 400, 401, 403 não é admin |
| `PUT /produtos/{id}` | sim, ADMIN | mesmos campos do POST (`quantidadeInicial` é ignorado; o saldo só muda por entrada ou compra) | 200: produto | 400, 401, 403, 404 |
| `DELETE /produtos/{id}` | sim, ADMIN | nada | 204 (some do catálogo, o histórico fica) | 401, 403, 404 |
| `POST /produtos/{id}/entradas` | sim, ADMIN | `quantidade` (1 a 1.000.000) | 200: produto com o saldo novo | 400, 401, 403, 404 |
| `GET /produtos/{id}/movimentacoes` | sim, ADMIN | nada | 200: lista de `produtoId`, `tipo` (ENTRADA, SAIDA, ESTORNO), `quantidade`, `saldoDepois`, `pedidoId`, `usuarioId`, `data` (`{seconds, nanos}`) | 400, 401, 403 |
| `POST /pedidos` | sim | `itens`: lista (1 a 20) de `{produtoId, quantidade (1 a 100)}` | 201: `id`, `status` (CONFIRMADO), `motivo`, `itens` (`produtoId`, `nome`, `quantidade`, `precoUnitario`), `total`, `criadoEm` | 400, 401, 409 sem estoque, 422 produto não existe, 503 estoque não respondeu (tente de novo) |
| `GET /pedidos` | sim | nada (ADMIN pode usar `?todos=true`) | 200: lista de pedidos (até 100) | 401 |
| `GET /pedidos/{id}` | sim | nada | 200: pedido | 401, 404 (também quando é pedido de outra pessoa) |
| `POST /pedidos/{id}/cancelar` | sim | nada | 200: pedido com `status` CANCELADO (o estoque volta em 1 a 3 segundos, pelo worker) | 401, 404, 422 pedido não está confirmado |

Status de pedido: `PENDENTE`, `CONFIRMADO`, `REJEITADO`, `FALHOU`, `CANCELADO`.

# 12. O que falar na apresentação (por tópico do quadro)

## Autenticação JWT/Firebase

- O login é feito pelo **auth-service**, que usa o Firebase Authentication. A senha nunca fica no nosso banco: quem guarda (com hash) é o Firebase.
- O login devolve um **token JWT** (o `idToken`). O front manda ele em toda requisição: `Authorization: Bearer ...`.
- O **gateway** confere a assinatura do token com as chaves públicas do Google (não precisa de senha nem de chave privada). Se o token é falso ou venceu: 401.
- O papel (ADMIN ou CLIENTE) vai **dentro do token** (custom claim). Ninguém consegue virar admin mandando um header, porque o gateway apaga `X-User-Role` que vem de fora.
- Os serviços só aceitam requisição com o `X-Internal-Token`, que só o gateway e o worker têm. Chamar o serviço direto dá 403.
- **Dificuldades que vale contar:** o Firebase Admin SDK não faz login com senha (é só do lado do servidor), então tivemos que chamar a API REST do Firebase (Identity Toolkit) para o login. O token expira em 1 hora, por isso existe o `/auth/refresh`. E para testar sem gastar nada e sem internet usamos o Firebase Emulator.

## Organizar code base

- 5 projetos Maven separados (um por microsserviço), todos com o mesmo jeito de organizar: `controller` (rotas), `service` (regras), `repository` (banco), `model` (documentos), `dto` (o que entra e sai da API), `exception` (erros e o `GlobalExceptionHandler`), `config`, `filter` e `client`.
- O controller não fala com o banco; o service não sabe de HTTP. Cada camada tem uma função.
- Cada serviço tem o seu banco (projeto Firebase separado) e ninguém lê o banco do outro: quando precisa, chama a API do outro serviço.
- Nomes em português, comentários curtos, sem segredo no código (tudo vem de variável de ambiente).

## Milestone

- O trabalho foi dividido em 6 milestones no GitHub (lista abaixo), cada um com issues. Mostrar a aba **Issues > Milestones** com a barra de progresso.
- Cada funcionalidade foi feita numa branch e entrou por Pull Request.

## Boas práticas

- **Testes:** 59 testes unitários (JUnit 5 + Mockito, sem Firebase) e um teste de ponta a ponta com 34 verificações (concorrência, ataques, LGPD).
- **CI:** o GitHub Actions roda os testes dos 5 serviços em todo push e pull request.
- **Git:** branch por funcionalidade, Pull Request, commits em português no formato `tipo: descrição`.
- **Segurança:** nenhum segredo no Git, token interno, limite de requisições, proteção contra IDOR, preço sempre vem do banco, erros sem stack trace (ver `docs/SEGURANCA.md`).
- **LGPD:** consentimento registrado, exportar dados, corrigir, revogar marketing, excluir conta e anonimizar pedidos (ver `docs/LGPD.md`).

# 13. Plano de milestones e issues

Legenda: **[x] feito**, **[ ] falta**.

## M1: Login e autenticação

- [x] Cadastro com Firebase Authentication e perfil no Firestore
- [x] Login e refresh token pela API do Firebase (Identity Toolkit)
- [x] Papel ADMIN/CLIENTE dentro do token (custom claim)
- [x] Bloqueio de força bruta (5 senhas erradas = 15 min)
- [x] Criar o projeto a3-auth no Firebase de verdade e ativar E-mail/Senha

## M2: Estoque e concorrência

- [x] Cadastro, edição e desativação de produtos (só ADMIN)
- [x] Entrada de mercadoria com histórico de movimentações
- [x] Reserva de estoque com transação (runTransaction)
- [x] Teste de concorrência: última unidade e 20 pedidos para 5 unidades
- [x] Criar o projeto a3-estoque e o Firestore em southamerica-east1

## M3: Pedidos, mensageria e worker

- [x] Criar, listar e buscar pedidos com proteção contra IDOR
- [x] Cancelamento de pedido com devolução do estoque
- [x] Outbox: eventos gravados na mesma transação
- [x] notificacao-worker com várias cópias e novas tentativas
- [x] Criar o projeto a3-pedidos e o Firestore em southamerica-east1

## M4: Gateway, Docker e escala

- [x] Gateway com validação do JWT e rotas públicas
- [x] Limite de requisições e bloqueio de /interno
- [x] Dockerfiles e docker-compose com 2 cópias
- [ ] Rodar o docker compose com o Firebase de verdade e mostrar o --scale

## M5: Testes, segurança e LGPD

- [x] Teste de ponta a ponta (testes/teste-completo.sh)
- [x] Testes unitários com JUnit 5 e Mockito nos 5 serviços
- [x] CI com GitHub Actions
- [x] Direitos LGPD: exportar, corrigir, consentimento, excluir e anonimizar
- [x] Revisão de segurança (docs/SEGURANCA.md)

## M6: Front e apresentação

- [x] Adaptar o ApiClient.js do front para o gateway Java
- [x] Telas de pedidos no front (comprar, meus pedidos, cancelar)
- [x] Configurar CORS_ORIGENS com o endereço do front
- [x] Revisar e juntar o Pull Request "Backend Java (Spring Boot)" na main
- [ ] Ensaiar a apresentação com o roteiro
