# A3 Estoque com Pedidos

Uma loja com controle de estoque e pedidos, feita em microsserviços Java. Se duas pessoas tentam comprar a última unidade ao mesmo tempo, só uma leva.

## Sobre o projeto

Este é o nosso trabalho A3 da UniRitter. A ideia era montar o que uma loja de verdade tem por trás do site: um lugar para cadastrar produtos, receber mercadoria, vender e acompanhar os pedidos, sem que o estoque saia errado quando muita gente compra ao mesmo tempo.

Em vez de um programa gigante, dividimos o sistema em cinco serviços pequenos. Cada um cuida de uma parte e tem o seu próprio banco no Firebase. Eles se falam por uma porta de entrada única (o gateway) e avisam uns aos outros do que aconteceu por meio de uma fila guardada no próprio banco.

## O que dá para fazer

**Para quem compra (cliente)**
- Criar a conta, entrar e sair, aceitando os termos de uso (LGPD).
- Navegar pela vitrine, pesquisar e montar o carrinho.
- Finalizar o pedido e acompanhar em **Meus pedidos**. Se cancelar, os produtos voltam para o estoque.
- Ver, corrigir, baixar ou apagar os próprios dados.

**Para quem administra (ADMIN)**
- Cadastrar, editar e remover produtos, com descrição, preço e estoque mínimo.
- Registrar a entrada de mercadoria e ver o histórico de cada produto.
- Ver o alerta de estoque baixo no painel.
- Acompanhar todos os pedidos da loja.

## Como tudo se encaixa

| Serviço | Porta | Banco (projeto Firebase) | O que faz |
|---|---|---|---|
| gateway | 8080 | nenhum | Porta de entrada única. Confere o login (JWT), limita requisições e divide a carga entre as cópias |
| auth-service | 8081 | a3-auth | Cadastro, login, renovação de sessão, logout e os dados do usuário (LGPD) |
| estoque-service | 8082 | a3-estoque | Produtos, entradas de mercadoria e reserva de estoque com transação (a parte da concorrência) |
| pedido-service | 8083 | a3-pedidos | Pedidos do cliente e cancelamento |
| notificacao-worker | 8084 | lê os 3 | Lê a coleção `eventos` de cada banco e executa o que ficou pendente |

```
        Navegador (front, porta 5500)
                    |
                    v
          gateway (8080): confere o login, limita requisições, divide a carga
            |           |            |
            v           v            v
          auth       estoque       pedido ---- pede ao estoque para reservar
          8081       8082 (x2)     8083 (x2)
            |           |            |
         a3-auth    a3-estoque   a3-pedidos      um projeto Firebase para cada
            \           |            /
             coleção "eventos" em cada banco
                        |
                        v
       notificacao-worker (8084, x2): lê os eventos e age
       (por exemplo, devolve o estoque quando um pedido é cancelado)
```

Tecnologias: Java 21, Spring Boot 4.1.2, Spring Cloud Gateway, Firebase Admin SDK 9.9.0 (Authentication e Firestore), Maven e Docker. O front é HTML e JavaScript puros, servidos pelo nginx.

## Como rodar (o jeito mais rápido)

É o caminho que usamos na apresentação. Você precisa do JDK 21 e do Docker instalados.

1. **Firebase.** Crie os 3 projetos (`a3-auth`, `a3-estoque` e `a3-pedidos`), ligue o login por e-mail e senha no `a3-auth`, crie o Firestore nos três e baixe a chave de serviço de cada um (Configurações do projeto > Contas de serviço > Gerar nova chave privada). O passo a passo completo está no Passo 1, mais abaixo. Pode deixar os arquivos na pasta Downloads.
2. **Configuração.** Na raiz do projeto, rode `java Configurar.java`. Ele só precisa do JDK 21 e não compila nada. Ele encontra as chaves, descobre o id real de cada projeto, gera o `TOKEN_INTERNO`, cria o `.env` e pergunta só duas coisas: a chave Web do Firebase e o seu e-mail de ADMIN. No final, oferece subir tudo com `docker compose up --build`.
3. **Acesso.** Abra http://localhost:5500, crie a conta com o mesmo e-mail de ADMIN que você informou no passo anterior (é ele que define quem administra a loja) e entre.
4. **Produtos.** Em **Estoque**, clique em **Cadastrar produtos de exemplo** ou use **+ Novo produto**. Tudo é gravado no Firestore pela própria API. Se preferir o terminal: `EMAIL=seu-email SENHA=sua-senha bash testes/popular-produtos.sh`.

### No Linux (Fedora)

No Linux não existe o Docker Desktop, então usamos o Docker Engine. É só instalar uma vez:

```bash
sudo dnf install -y java-21-openjdk-devel dnf-plugins-core
sudo dnf config-manager addrepo --from-repofile=https://download.docker.com/linux/fedora/docker-ce.repo
sudo dnf install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
sudo usermod -aG docker $USER      # depois saia da sessão e entre de novo
```

Depois é igual ao resto: `java Configurar.java`. Dois detalhes do Linux já estão resolvidos no projeto: o `docker-compose.yml` marca o volume das chaves com `:z` (o SELinux do Fedora exige) e o `Configurar.java` deixa as chaves legíveis para o container, que no Linux roda com outro usuário. No Fedora 40 ou anterior, troque `dnf config-manager addrepo --from-repofile=URL` por `dnf config-manager --add-repo URL`.

## O que o trabalho pede e onde está cada item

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

1. Entre em https://console.firebase.google.com e crie 3 projetos: `a3-auth`, `a3-estoque` e `a3-pedidos`. O Firebase às vezes acrescenta um final ao id (por exemplo, `a3-auth-1a2b3`); se isso acontecer, anote o id real.
2. Em cada projeto, crie o banco: **Firestore Database > Criar banco de dados > modo de produção > local `southamerica-east1`** (São Paulo). Depois de escolhido, o local não pode ser trocado.
3. Só no `a3-auth`: **Authentication > Começar > E-mail/senha > Ativar**.
4. Em cada projeto, gere a chave de serviço: **Configurações do projeto (engrenagem) > Contas de serviço > Gerar nova chave privada**. Guarde os 3 arquivos numa pasta fora do projeto, por exemplo `~/chaves-a3/a3-auth-key.json`, `a3-estoque-key.json` e `a3-pedidos-key.json`. **Esses arquivos dão acesso total ao banco: nunca os envie para o GitHub nem cole o conteúdo em um chat.**
5. A chave de API da Web (o `FIREBASE_API_KEY`): no Google Cloud, abra https://console.cloud.google.com/apis/credentials, escolha o projeto `a3-auth` no topo, clique em **Exibir chave** na linha **Browser key (auto created by Firebase)** e copie (começa com `AIza`). Se o Firebase tiver mostrado a chave em **Configurações do projeto > Geral**, é a mesma.
6. Em cada projeto, vá em **Firestore > Regras**, cole o conteúdo de `firestore.rules` e publique. Essas regras bloqueiam o acesso direto de qualquer app; só os nossos serviços conseguem ler e gravar.

## Passo 2: variáveis de ambiente

Gere um token interno, que é uma senha só entre os serviços (qualquer texto aleatório com 32 caracteres ou mais):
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

No IntelliJ, abra cada pasta como projeto Maven (ou abra a pasta raiz e adicione os 5 `pom.xml` em **Maven > + Add Maven Projects**). Depois, em **Run > Edit Configurations > (classe Application) > Environment variables**, cole as variáveis no formato `NOME=valor;NOME2=valor2`.

## Passo 3: rodar

Suba os serviços nesta ordem: auth, estoque, pedido, worker e gateway. Clique no ▶ de cada `...Application.java` ou, no terminal, rode `./mvnw spring-boot:run` dentro da pasta do serviço.

Para conferir se está tudo respondendo (toda chamada passa pelo gateway, na porta 8080):
```bash
# cadastro (troque SEU_NOME, SEU_EMAIL e SUA_SENHA; a senha precisa de 8+ caracteres, com letras e números)
curl -X POST localhost:8080/auth/cadastro -H "Content-Type: application/json" \
  -d '{"nome":"SEU_NOME","email":"SEU_EMAIL","senha":"SUA_SENHA","aceiteTermos":true}'
# login (copie o idToken da resposta)
curl -X POST localhost:8080/auth/login -H "Content-Type: application/json" \
  -d '{"email":"SEU_EMAIL","senha":"SUA_SENHA"}'
# criar produto (precisa ser ADMIN)
curl -X POST localhost:8080/produtos -H "Authorization: Bearer COLE_O_ID_TOKEN" -H "Content-Type: application/json" \
  -d '{"nome":"Notebook","preco":3500,"quantidadeInicial":5,"estoqueMinimo":1}'
```

Para ver a documentação das rotas (Swagger), rode o serviço com `SWAGGER=true` e abra `http://localhost:8082/swagger-ui.html` (troque a porta pela do serviço). Se você chamar um serviço direto, sem passar pelo gateway, precisa enviar o header `X-Internal-Token`.

## Rodar com Docker (escala horizontal)

```bash
mkdir chaves   # coloque aqui os 3 JSON com os nomes a3-auth-key.json, a3-estoque-key.json, a3-pedidos-key.json
cp .env.exemplo .env   # e preencha
docker compose up --build
```
Sobem 2 cópias de estoque, 2 de pedido e 2 workers. Nos logs dá para ver o gateway alternando entre as cópias e cada worker pegando eventos diferentes.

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
A API e o sistema são 100% Java. O Python aparece só como ferramenta dos testes do front (o navegador automático Playwright e um gateway de mentirinha), e nunca é necessário para rodar o sistema. Os testes abrem um Chrome de verdade, sem Firebase, falando com esse gateway de mentirinha (`testes/mock_gateway.py`):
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
O `Configurar.java` também tem teste, em Java (`java testes/TesteConfigurar.java`, com chaves falsas). O CI roda os três.

**Teste de ponta a ponta:** `testes/teste-completo.sh` testa tudo pelo gateway (34 verificações): cadastro e login, ataques (token falso, header forjado, rota interna, `../`), concorrência (2 clientes na última unidade e 20 pedidos para 5 unidades: exatamente 5 confirmados), IDOR, cancelamento com devolução pelo worker e LGPD.

Para rodar sem a nuvem, use o Firebase Emulator (`testes/subir-emulador.sh`), suba os serviços com `FIRESTORE_EMULATOR_HOST=127.0.0.1:8089` e `FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099`, e rode `ADMIN_EMAIL=E_MAIL_DE_TESTE LIMPAR_EMULADOR=sim bash testes/teste-completo.sh` (o e-mail precisa estar em `ADMIN_EMAILS`). Precisa de `curl` e `jq`.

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

Para ler mais, tudo está na pasta `docs/`: `O-QUE-FAZER.md` (checklist e roteiro da apresentação), `EXPLICACAO-SIMPLES.md` (o sistema explicado com uma lanchonete), `EXPLICACAO.pdf` (explicação completa), `LGPD.md` e `SEGURANCA.md`.

## Quem fez

Feito pelo Guilherme e pelo Renan. O painel de indicadores de estoque (`frontend/dashboard.html`) é do Renan. O resto, do backend ao front, foi construído em conjunto, com uma branch por funcionalidade e Pull Request para a `main`.
