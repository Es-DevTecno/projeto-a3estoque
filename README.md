# A3 Estoque com Pedidos (Microsserviços com Spring Boot + Firebase)

Trabalho A3 (UniRitter). Sistema de estoque e pedidos com 5 microsserviços Java.

| Serviço | Porta | Banco (projeto Firebase) | Função |
|---|---|---|---|
| gateway | 8080 | nenhum | Porta de entrada única. Confere o login (JWT), limita requisições, divide a carga entre as cópias |
| auth-service | 8081 | a3-auth | Cadastro, login, refresh, logout, dados do usuário (LGPD) |
| estoque-service | 8082 | a3-estoque | Produtos, entradas de mercadoria, reserva com transação (concorrência) |
| pedido-service | 8083 | a3-pedidos | Pedidos do cliente, cancelamento |
| notificacao-worker | 8084 | lê os 3 | Mensageria: processa a coleção `eventos` de cada banco |

Tecnologias: Java 21, Spring Boot 4.1.2, Spring Cloud Gateway, Firebase Admin SDK 9.9.0 (Authentication + Firestore), Maven, Docker.

## Começo rápido (Docker)

1. Crie os 3 projetos no Firebase (`a3-auth`, `a3-estoque`, `a3-pedidos`), ligue **E-mail/senha** no `a3-auth`, crie o Firestore nos 3 (veja o Passo 1) e baixe a chave de serviço de cada um (Configurações do projeto > Contas de serviço > Gerar nova chave privada). Pode deixar na pasta Downloads.
2. Na raiz do projeto: `java Configurar.java` (precisa só do JDK 21, o mesmo do IntelliJ; não compila nada). Ele acha as chaves, descobre o id real de cada projeto, gera o `TOKEN_INTERNO`, cria o `.env` e pergunta só a chave Web do Firebase e o seu e-mail de ADMIN. No fim, sobe tudo com `docker compose up --build`.
3. Abra http://localhost:5500, crie a conta com o e-mail de ADMIN e entre.
4. Em **Estoque**, clique em **Cadastrar produtos de exemplo** (ou **+ Novo produto**). Eles são gravados no Firestore pela API. Pelo terminal: `EMAIL=seu-email SENHA=sua-senha bash testes/popular-produtos.sh`.

### No Linux (Fedora)

No Linux não existe Docker Desktop; usa-se o Docker Engine. Uma vez só:

```bash
sudo dnf install -y java-21-openjdk-devel dnf-plugins-core
sudo dnf config-manager addrepo --from-repofile=https://download.docker.com/linux/fedora/docker-ce.repo
sudo dnf install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
sudo usermod -aG docker $USER      # depois saia da sessão e entre de novo
```

Depois é igual: `java Configurar.java`. O `docker-compose.yml` usa `:z` no volume das chaves (o SELinux do Fedora exige) e o `Configurar.java` deixa as chaves legíveis para o container (no Linux ele roda com outro usuário). Em Fedora mais antigo (até a 40), troque `dnf config-manager addrepo --from-repofile=URL` por `dnf config-manager --add-repo URL`.

## Requisitos do trabalho e onde estão

| Requisito | Onde |
|---|---|
| API REST | Controllers de cada serviço (`/auth`, `/produtos`, `/pedidos`) |
| Serviço de login separado | `auth-service` (Firebase Authentication) |
| Banco segregado na nuvem | Um projeto Firebase por serviço: a3-auth, a3-estoque, a3-pedidos |
| Concorrência | `ReservaService` (estoque) com `runTransaction`; worker pega evento com transação |
| Escala horizontal | Serviços sem estado; gateway com `lb://` e 2 cópias; `docker-compose.yml` |
| Mensageria via banco | Coleção `eventos` (padrão Outbox) + `notificacao-worker` |
| Microsserviços | 5 projetos separados, cada um com seu banco e seu deploy |
| Front | `frontend/` (loja + painel), servido pelo nginx no `docker-compose.yml` (porta 5500) |

## Passo 1: criar os projetos no Firebase

1. Acesse https://console.firebase.google.com e crie 3 projetos: `a3-auth`, `a3-estoque`, `a3-pedidos` (o Firebase pode adicionar um final no id, ex.: `a3-auth-1a2b3`; anote o id real).
2. Em cada projeto: **Firestore Database > Criar banco de dados > modo de produção > local `southamerica-east1`**.
3. Só no `a3-auth`: **Authentication > Começar > E-mail/senha > Ativar**.
4. Em cada projeto: **Configurações do projeto (engrenagem) > Contas de serviço > Gerar nova chave privada**. Salve os 3 arquivos numa pasta FORA do projeto, ex.: `~/chaves-a3/a3-auth-key.json`, `a3-estoque-key.json`, `a3-pedidos-key.json`. **Nunca envie esses arquivos para o GitHub nem cole o conteúdo em chat.**
5. A chave de API da Web (o `FIREBASE_API_KEY`): no Google Cloud, abra https://console.cloud.google.com/apis/credentials, escolha o projeto `a3-auth` no topo, clique em **Exibir chave** na linha **Browser key (auto created by Firebase)** e copie (começa com `AIza`). Se o Firebase tiver mostrado a chave em **Configurações do projeto > Geral**, é a mesma.
6. Em cada projeto, **Firestore > Regras**: cole o conteúdo de `firestore.rules` e publique (bloqueia acesso direto de apps; só nossos serviços acessam).

## Passo 2: variáveis de ambiente

Gere um token interno (qualquer texto aleatório com 32 caracteres ou mais):
```bash
openssl rand -hex 32
```

| Variável | gateway | auth | estoque | pedido | worker |
|---|---|---|---|---|---|
| `TOKEN_INTERNO` | ✔ | ✔ | ✔ | ✔ | ✔ (o mesmo valor em todos) |
| `AUTH_PROJECT_ID` | id do a3-auth | | | | id do a3-auth |
| `FIREBASE_PROJECT_ID` | | id do a3-auth | id do a3-estoque | id do a3-pedidos | |
| `FIREBASE_CREDENCIAIS` | | caminho da chave a3-auth | caminho da chave a3-estoque | caminho da chave a3-pedidos | |
| `FIREBASE_API_KEY` | | chave web do a3-auth | | | |
| `ADMIN_EMAILS` | | seu e-mail | | | |
| `AUTH_CREDENCIAIS`, `ESTOQUE_CREDENCIAIS`, `PEDIDOS_CREDENCIAIS` | | | | | os 3 caminhos |
| `ESTOQUE_PROJECT_ID`, `PEDIDOS_PROJECT_ID` | | | | | ids reais (se tiverem final) |

No IntelliJ: abra cada pasta como projeto Maven (ou abra a pasta raiz e adicione os 5 `pom.xml` em **Maven > + Add Maven Projects**). Em **Run > Edit Configurations > (classe Application) > Environment variables**, cole no formato `NOME=valor;NOME2=valor2`.

## Passo 3: rodar

Ordem: auth, estoque, pedido, worker, gateway. Clique no ▶ de cada `...Application.java` (ou `./mvnw spring-boot:run` no terminal dentro da pasta).

Teste rápido (tudo passa pelo gateway na 8080):
```bash
# cadastro
curl -X POST localhost:8080/auth/cadastro -H "Content-Type: application/json" \
  -d '{"nome":"Guilherme","email":"seu-email@exemplo.com","senha":"Senha1234","aceiteTermos":true}'
# login (copie o idToken da resposta)
curl -X POST localhost:8080/auth/login -H "Content-Type: application/json" \
  -d '{"email":"seu-email@exemplo.com","senha":"Senha1234"}'
# criar produto (precisa ser ADMIN)
curl -X POST localhost:8080/produtos -H "Authorization: Bearer COLE_O_ID_TOKEN" -H "Content-Type: application/json" \
  -d '{"nome":"Notebook","preco":3500,"quantidadeInicial":5,"estoqueMinimo":1}'
```

Swagger (documentação das rotas): rode o serviço com `SWAGGER=true` e abra `http://localhost:8082/swagger-ui.html` (porta do serviço). Lembre que, chamando direto, é preciso o header `X-Internal-Token`.

## Rodar com Docker (escala horizontal)

```bash
mkdir chaves   # coloque aqui os 3 JSON com os nomes a3-auth-key.json, a3-estoque-key.json, a3-pedidos-key.json
cp .env.exemplo .env   # e preencha
docker compose up --build
```
Sobem 2 estoques, 2 pedidos e 2 workers. Nos logs dá para ver o gateway alternando entre as cópias e cada worker pegando eventos diferentes.

## Testes

**Testes unitários (JUnit 5 + Mockito):** 59 testes, não precisam de Firebase nem de internet. Em cada pasta de serviço:
```bash
./mvnw test
```
| Serviço | Testes |
|---|---|
| auth-service | 13 (`AuthServiceTest`, `TentativasLoginServiceTest`) |
| estoque-service | 18 (`ProdutoServiceTest`, `ReservaServiceTest`) |
| pedido-service | 10 (`PedidoServiceTest`) |
| notificacao-worker | 8 (`TratadorEventosTest`) |
| gateway | 10 (`AutenticacaoFilterTest`, `LimiteRequisicoesTest`) |

O GitHub Actions (`.github/workflows/ci.yml`) roda esses testes nos 5 serviços a cada push e pull request.

**Dashboard (`frontend/dashboard.html`):** painel de estoque que lê `GET /produtos` do gateway (porta 8080, troque `API_URL` no topo do script se precisar) e atualiza sozinho a cada 15 s. Cadastrar produto pede login de ADMIN; o token fica só na memória da página. Com `dashboard.html?demo=1` ele usa dados fictícios e não chama a API (plano B para a apresentação).
A API e o produto são todos em Java; o Python aparece só como ferramenta de teste (o navegador automático Playwright e o gateway de mentirinha), nunca para rodar o sistema. O teste roda em um Chrome de verdade, sem Firebase, usando um gateway de mentirinha (`testes/mock_gateway.py`):
```bash
pip install playwright && python3 -m playwright install chromium   # uma vez
python3 testes/teste-dashboard.py                                    # 47 verificações
python3 testes/mock_gateway.py                                       # (opcional) sobe o gateway de mentirinha na 8080 para ensaiar o dashboard
```
**Front (`frontend/index.html`):** a loja de verdade, em HTML + JavaScript puro (sem build). Telas: Entrar, Criar conta, vitrine de produtos, carrinho, Meus pedidos (cancelar devolve o estoque), Meus dados (LGPD: corrigir nome, consentimento, baixar JSON, excluir conta) e a área do ADMIN (cadastrar, editar, dar entrada, histórico e remover produto, ver todos os pedidos). Fala só com o gateway (`http://<host>:8080`; para trocar, defina `window.A3_API_URL` antes do script). O `idToken` fica só na memória; o refresh token fica no `sessionStorage` e é renovado sozinho (uma única renovação mesmo com várias chamadas ao mesmo tempo). Os botões escondidos por perfil são só conveniência: quem barra é o gateway.
```bash
# Opção 1: Docker (sobe tudo junto, front em http://localhost:5500)
docker compose up --build

# Opção 2: só o front, em qualquer servidor estático (o gateway já libera a porta 5500 no CORS)
cd frontend && jwebserver -p 5500    # jwebserver já vem no JDK 18+; abra http://localhost:5500
```
Teste do front, no mesmo esquema (Chrome de verdade + gateway de mentirinha, sem Firebase):
```bash
python3 testes/teste-front-mock.py                                   # 98 verificações
```
Cobre vitrine e busca, produtos de exemplo (inclusive falha no meio do cadastro), carrinho (limite pelo estoque, F5 mantém), login obrigatório para finalizar, erros 409/422/503, compra e cancelamento com estorno, proteção de telas por perfil, cadastro, LGPD, CRUD do ADMIN, renovação de token, sessão expirada, XSS, falha da API, celular (390 px) e gateway desligado.
O `Configurar.java` também tem teste, em Java (`java testes/TesteConfigurar.java`, 15 verificações, com chaves falsas). O CI roda os três.

**Teste de ponta a ponta:** `testes/teste-completo.sh` testa tudo pelo gateway (34 verificações): cadastro e login, ataques (token falso, header forjado, rota interna, `../`), concorrência (2 clientes na última unidade e 20 pedidos para 5 unidades: exatamente 5 confirmados), IDOR, cancelamento com devolução pelo worker e LGPD.

Para rodar sem a nuvem, use o Firebase Emulator (`testes/subir-emulador.sh`), suba os serviços com `FIRESTORE_EMULATOR_HOST=127.0.0.1:8089` e `FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099`, e rode `LIMPAR_EMULADOR=sim bash testes/teste-completo.sh`. Precisa de `curl` e `jq`.

## Organização do código

Os 5 serviços seguem o mesmo jeito de organizar (cada um só tem as pastas que usa):

```
com.br.a3.<servico>
├── config       FirebaseConfig (conexão com o Firebase)
├── filter       FiltroGateway (serviços) / AutenticacaoFilter (gateway)
├── controller   rotas REST
├── service      regras de negócio
├── repository   acesso ao Firestore
├── model        documentos do banco
├── dto          o que entra e sai da API
├── exception    exceções + GlobalExceptionHandler
└── client       chamadas HTTP para outro serviço ou para o Firebase
```

## Como trabalhar no repositório (branches e commits)

- A `main` só recebe código que funciona. Ninguém faz commit direto nela.
- Uma branch por funcionalidade ou correção: `feature/login`, `feature/reserva-estoque`, `fix/cancelamento-pedido`, `docs/apresentacao`.
- Terminou? Abra um **Pull Request** para a `main`, espere o CI ficar verde e peça para um colega revisar.
- Cada PR fecha uma issue (`Fecha #12` na descrição) e a issue fica dentro do milestone dela.
- Mensagens de commit em português, no formato `tipo: o que mudou`:
  - `feat: cadastro de produto com estoque mínimo`
  - `fix: pedido cancelado não devolvia o estoque`
  - `test: testes do PedidoService`
  - `docs: passo a passo do Firebase`
  - `refactor: move FiltroGateway para o pacote filter`
  - `chore: atualiza dependências`
- Nunca suba chaves do Firebase, `.env` ou a pasta `target/` (o `.gitignore` já bloqueia).

## Rotas

| Método e rota | Quem pode |
|---|---|
| `POST /auth/cadastro`, `/auth/login`, `/auth/refresh` | todos |
| `POST /auth/logout` | logado |
| `GET/PATCH/DELETE /auth/me`, `GET /auth/me/dados`, `PUT /auth/me/consentimentos` | logado (os próprios dados) |
| `GET /produtos`, `GET /produtos/{id}` | todos |
| `POST /produtos`, `PUT/DELETE /produtos/{id}`, `POST /produtos/{id}/entradas`, `GET /produtos/{id}/movimentacoes` | ADMIN |
| `POST /pedidos`, `GET /pedidos`, `GET /pedidos/{id}`, `POST /pedidos/{id}/cancelar` | logado (só os próprios pedidos; ADMIN vê todos com `?todos=true`) |

Documentos: `docs/O-QUE-FAZER.md` (checklist do que falta fazer), `docs/EXPLICACAO-SIMPLES.md` (o sistema explicado com uma lanchonete), `docs/EXPLICACAO.pdf` (explicação completa), `docs/LGPD.md`, `docs/SEGURANCA.md`.
