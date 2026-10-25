# A3 Estoque – Microsserviços

Sistema de controle de estoque com login separado, bancos segregados,
concorrência segura, escala horizontal e mensageria via banco de dados.

## Passo 0: criar o Firebase (só uma vez)
O login usa **Firebase Authentication** e os perfis dos usuários ficam no **Firestore**.
1. Entre em https://console.firebase.google.com e clique em **Criar projeto** (pode desligar o Analytics).
2. Menu **Criação > Authentication > Vamos começar > E-mail/senha > Ativar > Salvar**.
3. Menu **Criação > Firestore Database > Criar banco de dados**, escolha `southamerica-east1 (São Paulo)` e **modo de produção**.
4. Engrenagem **> Configurações do projeto > Geral**: copie o **ID do projeto** e a **Chave de API da Web**.
   (Se a chave não aparecer, clique no ícone `</>` para registrar um app da Web e ela surge.)
5. Mesma tela, aba **Contas de serviço > Gerar nova chave privada**. Deixe o arquivo baixado na pasta Downloads
   (o `configurar.sh` acha e move sozinho para `firebase/service-account.json`, que NÃO vai para o GitHub).
6. (Recomendado) **Firestore > Regras**: cole o conteúdo de `firebase/firestore.rules` e clique em **Publicar**.

## Como rodar
Pré-requisito: Docker + Docker Compose e o Passo 0 feito.

```bash
./configurar.sh                                           # confere tudo e cria o .env com senhas fortes
docker compose up -d --build                              # 1 réplica de cada
docker compose up -d --build --scale estoque-service=3    # 3 réplicas do estoque
docker compose ps                                         # todos devem ficar "healthy"
docker compose logs auth-service                          # mostra se o Firebase está OK
```
Abra http://localhost:8080 , crie uma conta (a primeira vira **admin**) e entre.
Senha: mínimo 8 caracteres, com letras e números.

## Publicar em um VPS Linux com HTTPS
O Compose local continua disponível como acima. Para produção, use um VPS Linux com Docker Compose v2,
um domínio apontado para o IP público do VPS e as portas TCP 80/443 (e UDP 443, opcional para HTTP/3)
liberadas no firewall. O Caddy obtém e renova automaticamente o certificado HTTPS.

1. Crie o projeto Firebase e configure Authentication e Firestore conforme o Passo 0. Como a chave
   privada atual está nesta pasta sincronizada pelo OneDrive, revogue-a no Firebase e gere uma chave
   nova no Console do Firebase. Transfira-a diretamente para o VPS por um canal seguro, sem salvá-la
   nesta pasta sincronizada; não a envie ao GitHub.
2. Instale Docker Engine e o plugin Docker Compose no VPS. Envie o código do projeto sem `.env` e
   sem `firebase/service-account.json`. No VPS, copie `.env.example` para `.env`, coloque a nova
   chave em `firebase/service-account.json` e rode `bash configurar.sh`; o script solicita os dados
   do Firebase e gera as senhas do PostgreSQL. Proteja os arquivos com
   `chmod 600 .env firebase/service-account.json`.
3. Edite `.env` (por exemplo, `nano .env`) e troque `DOMAIN` pelo domínio real. Mantenha
   `CADASTRO_ABERTO=false`: quando ainda não há usuários, o primeiro cadastro cria o administrador;
   depois, novos cadastros ficam bloqueados. Só use `true` se quiser abrir o cadastro para outras
   contas. No Firebase Authentication, adicione o domínio em **Authorized domains**. Se restringir a
   chave web no Google Cloud, permita o referer `https://SEU_DOMINIO/*`.
4. Confirme que a rede `172.29.240.0/24` não conflita com uma rede existente no VPS. Se conflitar,
   altere o mesmo CIDR em `docker-compose.prod.yml` e `gateway/nginx.conf`.
5. Aponte os registros DNS A (e AAAA se o VPS tiver IPv6 funcional) do domínio para o VPS. Libere
   as portas 80 e 443 no firewall do provedor e no firewall do sistema.
6. Na pasta do projeto no VPS, inicie a produção:

   ```bash
   docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build
   docker compose -f docker-compose.yml -f docker-compose.prod.yml ps
   ```

   O gateway continua acessível apenas localmente na porta 8080; o tráfego público passa pelo Caddy.
   Verifique `https://SEU_DOMINIO/` e `docker compose -f docker-compose.yml -f docker-compose.prod.yml logs caddy`.
7. Crie a primeira conta pelo site HTTPS e confirme que ela é administradora. Com
   `CADASTRO_ABERTO=false`, os cadastros seguintes já ficam bloqueados.

Não publique os arquivos `.env` ou `firebase/service-account.json`. Este ambiente de desenvolvimento
não tem Docker instalado e o diretório ainda não é um repositório Git; portanto, os containers e a URL
pública só poderão ser verificados depois de configurar o VPS e o DNS.

## Publicar no Render
O Blueprint `render.yaml` configura o frontend/gateway público, as duas APIs como serviços privados,
o worker de notificações e um PostgreSQL gerenciado. O HTTPS é fornecido pelo Render; não use o Caddy
nem o `docker-compose.prod.yml` neste caminho. Os recursos ficam em Ohio, região disponível do Render
mais próxima do Brasil entre as opções listadas. O Blueprint usa planos pagos pequenos e PostgreSQL
`basic-256mb`; confira os preços e limites atuais no painel antes de confirmar. Os planos gratuitos
não são apropriados para produção contínua.

1. Crie um repositório **privado** no GitHub para o conteúdo desta pasta `prototipo/` e envie o código.
   O `render.yaml` deve ficar na raiz do repositório. Não envie `.env` nem
   `firebase/service-account.json`; confirme que o `.gitignore` está aplicado antes do primeiro push.
2. Crie uma conta no Render, selecione **New > Blueprint** e conecte o repositório. Revise os recursos
   e os custos mostrados pelo Render antes de confirmar. Ao sincronizar o Blueprint, informe
   `FIREBASE_PROJECT_ID` e `FIREBASE_API_KEY` para `a3-auth-service` e `FIREBASE_PROJECT_ID` para
   `a3-estoque-service`.
3. No serviço `a3-auth-service`, abra **Environment > Secret Files** e adicione um arquivo chamado
   `firebase-service-account.json` com o conteúdo de uma chave nova de conta de serviço do Firebase.
   A chave que está na pasta sincronizada pelo OneDrive deve ser revogada antes da publicação. Gere
   outra no Console do Firebase e não a coloque no GitHub. A variável
   `GOOGLE_APPLICATION_CREDENTIALS` já aponta para o caminho do arquivo no Render.
4. Aguarde os serviços ficarem disponíveis e crie a primeira conta pelo endereço HTTPS público do
   serviço `a3-estoque`. Ela será a administradora inicial; o Blueprint mantém
   `CADASTRO_ABERTO=false`, então os cadastros seguintes ficam bloqueados.
5. No Firebase Authentication, adicione o domínio exato `a3-estoque.onrender.com` em
   **Authorized domains**. Se usar um domínio próprio, adicione-o também ao Firebase e configure-o no
   painel Render, seguindo as instruções DNS para ativar o certificado HTTPS.

O Render exige um repositório Git conectado, e esta cópia ainda não é um repositório. A implantação
também depende de criar a conta, aprovar os recursos/custos e inserir a chave Firebase diretamente no
painel do Render.

## Problemas comuns
| Sintoma | Solução |
|---|---|
| "Login indisponível: configuração do Firebase incompleta" | `docker compose logs auth-service` mostra o motivo exato; corrija e rode `docker compose up -d --build` |
| "Não foi possível conectar ao servidor" | confira se o gateway está saudável e se o domínio/DNS e o HTTPS do provedor estão configurados |
| Erro `bind source path does not exist` | falta `firebase/service-account.json`: rode `./configurar.sh` |
| Banco recusa a senha / `estoque_app` não existe | confira primeiro as credenciais; `docker compose down -v` apaga permanentemente os dados do PostgreSQL. Faça e valide um backup antes; só recrie o volume se puder perder todos os dados |
| "Muitas tentativas" | proteção contra força bruta: espere 1 minuto |

## Testar a API no Postman
Importe `postman/A3-Estoque.postman_collection.json` (Postman > Import) e rode em ordem.
Defina uma senha própria na variável de coleção `senhaTeste` antes de registrar ou fazer login; não
grave senhas reais na coleção exportada. O Login salva o token sozinho; a pasta Segurança mostra o
401 sem token.

## Testes automatizados do backend
Os testes unitários do serviço de autenticação usam o runner nativo do Node.js:

```bash
cd services/auth-service
npm test
```

Os testes de autorização do serviço de estoque podem ser executados da mesma forma:

```bash
cd services/estoque-service
npm test
```

## Arquitetura
```
Navegador ──► gateway (nginx :8080)
                 ├── /            → frontend (HTML/JS)
                 ├── /api/auth    → auth-service     ──► Firebase Auth (senhas) + Firestore (perfis)
                 └── /api/estoque → estoque-service xN ─► estoque_db
                                                          ▲  (tabela outbox)
                                    notificacao-worker ───┘
```

## Estrutura de pastas
```
docker-compose.yml          sobe tudo
gateway/nginx.conf          API Gateway + balanceamento + rate limit
configurar.sh               confere .env, senhas e chave do Firebase antes de subir
gateway/                    Dockerfile + nginx.conf (gateway) e snippets de segurança/CORS/proxy
infra/postgres/01-criar-banco.sh  cria estoque_db e o usuário estoque_app (sem superpoderes)
firebase/                   service-account.json (ignorado pelo git) + firestore.rules
frontend/                   Quasar (Vue 3) via CDN: index.html, css/app.css, js/ApiClient.js, js/app.js
services/
  auth-service/             login/cadastro via Firebase Auth, perfis no Firestore
  estoque-service/          produtos, movimentações, lock otimista, outbox
  notificacao-worker/src/   lê a outbox e gera alertas de estoque baixo
testes/carga-k6.js          teste de concorrência
postman/                    coleção pronta para o Postman
```
Os dois serviços de API seguem a estrutura do **express-generator** (`--no-view`, só API):
```
bin/www        sobe o servidor HTTP (porta, erros, SIGTERM) e monta as dependências
app.js         cria o app Express: morgan (log), express.json, rotas, 404 e erros
routes/        index.js (/health) + rotas do serviço
```
Por dentro, as camadas: `routes → controllers → services → repositories → banco`,
com `models/` (entidades), `middlewares/`, `errors/`, `config/` e `utils/validacao.js`.

## Como cada requisito é atendido
| Requisito | Onde |
|---|---|
| API REST | rotas em `services/*/routes` (GET/POST, JSON, status HTTP corretos) |
| Login separado | `auth-service` + Firebase Authentication; o estoque só confere o token do Firebase (`middlewares/autenticar.js`) |
| Banco segregado na nuvem | usuários no **Firestore** (nuvem, NoSQL) e estoque no **PostgreSQL** (`DATABASE_URL` pode ir pro Neon/Supabase) |
| Concorrência | lock otimista (coluna `versao`) + retry em `EstoqueService.movimentar` |
| Escala horizontal | serviços sem estado + `--scale` + nginx balanceando; header `X-Instancia` |
| Mensageria via BD | Outbox Pattern + `FOR UPDATE SKIP LOCKED` no `OutboxWorker` |
| Microsserviços | 3 serviços independentes, cada um com seu Dockerfile |

## Orientação a Objetos
- **Classes por camada:** `UsuarioRepository` (Firestore), `FirebaseAuthGateway`, `AuthService`, `AuthController`, `ProdutoRepository`, `EstoqueService`...
- **Encapsulamento:** campos/métodos privados (`#app` no singleton `Firebase`, `#post`, `#validarQuantidade`).
- **Regra no objeto:** `Produto.darSaida()` impede estoque negativo.
- **Herança:** `AppError` → `NaoEncontradoError`, `ConflitoError`...
- **Classe abstrata + polimorfismo:** `EventoHandler` → `EstoqueBaixoHandler`, `EstoqueMovimentadoHandler`.
- **Singleton:** `Database.get()` e `Firebase.app()`.
- **Injeção de dependência:** cada `bin/www` cria as dependências e `app.js` monta Repository → Service → Controller.

## Front-end (Quasar + Vue 3)
Sem etapa de build: o Quasar vem por CDN e o nginx serve os arquivos.
- `index.html`: templates das telas (login dividido, painel, produtos, movimentações, alertas, dialogs).
- `js/app.js`: estado e ações do Vue (composition API) + tema da marca.
- `js/ApiClient.js`: classe que conversa com a API e renova o token sozinha.
- `css/app.css`: tema corporativo (azul-marinho + laranja), cards, tabelas, responsivo.

## Endpoints
| Método | Rota (via gateway) | Auth |
|---|---|---|
| POST | /api/auth/registrar | — |
| POST | /api/auth/login | — |
| POST | /api/auth/renovar | — |
| POST | /api/auth/sair | token (invalida as sessões no Firebase) |
| GET | /api/auth/me | token |
| GET | /api/auth/usuarios | token admin |
| PATCH | /api/auth/usuarios/:id/papel | token admin (`{papel: admin|operador}`) |
| GET | /api/estoque/produtos | token |
| POST | /api/estoque/produtos | token admin |
| GET | /api/estoque/movimentacoes | token |
| GET | /api/estoque/notificacoes | token |
| POST | /api/estoque/produtos/:id/movimentacoes | token (`{tipo: ENTRADA|SAIDA, quantidade}`) |

## Demonstração de concorrência
Com um produto de 100 unidades, 300 saídas simultâneas em 2 réplicas resultaram
em exatamente 100 aceitas, saldo final 0 e nunca negativo. Para repetir:
`k6 run -e TOKEN=<accessToken> -e PRODUTO=1 testes/carga-k6.js`

## Como o Firebase entra no login
1. **Cadastro** (`POST /api/auth/registrar`): o auth-service cria a conta no Firebase Authentication
   (ele guarda a senha), grava o perfil em `usuarios/{uid}` no Firestore numa **transação**
   (o primeiro vira admin, mesmo com cadastros simultâneos) e coloca o papel dentro do token (*custom claim*).
   Se o Firestore falhar, a conta é apagada (compensação).
2. **Login** (`POST /api/auth/login`): o Firebase confere a senha e devolve o token (vale 1 hora) + refresh token.
3. **Estoque**: só confere a assinatura do token com as chaves públicas do Google. Não precisa de senha nem de credencial.
4. **Usuários** (tela só para admin): lista os perfis do Firestore e permite trocar operador/admin.

## Segurança (o que foi blindado)
| Camada | Proteção |
|---|---|
| Segredos | `.env` e `service-account.json` fora do git (`.gitignore`) e com `chmod 600`; senhas do banco aleatórias geradas pelo `configurar.sh`; nada secreto dentro das imagens (`.dockerignore`) |
| Rede | gateway publicado só em `127.0.0.1`; Postgres e worker numa rede `internal` (sem porta e sem internet); nenhum serviço exposto além do nginx |
| Containers | rodam **sem root** (`USER node`, `nginx-unprivileged`), disco somente leitura, `cap_drop: ALL`, `no-new-privileges`, limites de memória/CPU/processos, healthcheck e logs com rotação |
| Banco | usuário `estoque_app` sem superpoderes, dono só do `estoque_db`; senhas com `scram-sha-256`; consultas sempre parametrizadas (`$1`), sem SQL injection |
| Gateway (nginx) | esconde versão; CSP, X-Frame-Options, nosniff, Referrer-Policy; CORS só para localhost; corpo máx. 64 KB; timeouts contra clientes lentos; **10 tentativas/min** em login e cadastro, 50 req/s no resto (429) |
| APIs (Express 5) | validação de tipo/tamanho/formato em toda entrada; `express.json` limitado a 10 KB; respostas sem cache; cabeçalhos defensivos; sem `X-Powered-By`; erros sem stack trace; 404 em JSON; dependências com `npm audit` = 0 vulnerabilidades |
| Login | senha forte (8+, letras e números); mensagem única para e-mail/senha errados; ambos os serviços verificam tokens revogados e exigem papel atribuído pelo sistema; falhas inesperadas do Firebase não são mascaradas como 401; sair invalida o refresh token; trocar papel derruba as sessões; admin não muda o próprio papel; `CADASTRO_ABERTO=false` permite somente o primeiro administrador e bloqueia os cadastros seguintes; contas Firebase sem perfil do sistema não recebem acesso nem renovam sessão |
| Front | Vue e Quasar com versão fixa + **SRI** (`integrity`): se o CDN for adulterado, o navegador bloqueia |
| Firestore | regras negam todo acesso direto (`firebase/firestore.rules`); só o Admin SDK do auth-service acessa |

Para produção, configure no Google Cloud as restrições da chave web (APIs: Identity Toolkit e Token Service)
e avalie trocar `localStorage` por cookie `HttpOnly`.
O teste de carga (k6) pode esbarrar no limite de 50 req/s por IP; para o teste, aumente `rate` no `gateway/nginx.conf`.
