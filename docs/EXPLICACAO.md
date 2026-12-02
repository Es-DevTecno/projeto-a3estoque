---
title: "Projeto A3: Estoque com Pedidos"
subtitle: "Explicação completa do backend, arquivo por arquivo"
date: "26/11/2026"
---

# 1. A ideia em uma página

O sistema é uma loja simples. O **administrador** cadastra produtos e dá entrada de mercadoria. O **cliente** se cadastra, faz login e compra. O problema central, que é o que o professor quer ver, é a **concorrência**: o que acontece quando duas pessoas compram a última unidade no mesmo segundo? O sistema não pode vender duas.

O backend é dividido em **5 microsserviços**. Cada um é um projeto Spring Boot separado, com seu próprio `pom.xml`, sua própria porta e (quando tem banco) seu próprio projeto Firebase.

```
                       Front (HTML + JS)
                             |
                             v
                   +-------------------+
                   |  GATEWAY  :8080   |  confere o login (JWT), limita requisições,
                   +-------------------+  divide a carga entre as cópias
                    |        |        |
                    v        v        v
             +--------+ +---------+ +--------+
             |  AUTH  | | ESTOQUE | | PEDIDO |--- chama o estoque para reservar
             |  8081  | | 8082 x2 | | 8083x2 |
             +--------+ +---------+ +--------+
                 |           |          |
             a3-auth    a3-estoque   a3-pedidos      (3 projetos Firebase = 3 bancos)
                 \           |          /
                  \  coleção "eventos" /
                   v         v        v
                 +----------------------+
                 | NOTIFICACAO-WORKER   |  lê os eventos e executa as ações
                 |     8084 x2          |  (devolver estoque, anonimizar, notificar)
                 +----------------------+
```

## O caminho de uma compra, do clique até o banco

1. O front manda `POST /pedidos` para o **gateway** com o header `Authorization: Bearer <idToken>`.
2. O gateway confere a assinatura do token com as chaves públicas do Google. Se for válido, ele tira o `Authorization` e coloca `X-User-Id` (quem é) e `X-User-Role` (ADMIN ou CLIENTE). Também coloca o `X-Internal-Token`, o "crachá" que prova que a requisição passou pelo gateway.
3. O gateway escolhe uma das duas cópias do **pedido-service** (rodízio).
4. O pedido-service salva o pedido como `PENDENTE` e chama o **estoque-service** (`POST /interno/reservas`).
5. O estoque-service abre uma **transação** no Firestore: lê o produto, confere se tem quantidade, baixa o estoque, grava o histórico, grava a reserva e grava um **evento**. Tudo num único commit. Se outra compra mexeu no mesmo produto no meio do caminho, o Firestore desfaz e repete.
6. O pedido-service recebe a resposta: se reservou, muda para `CONFIRMADO` e grava o evento `PEDIDO_CONFIRMADO`. Se faltou estoque (409), muda para `REJEITADO`.
7. Em até 2 segundos o **worker** encontra o evento novo, "pega" ele com uma transação (para outra cópia não pegar o mesmo) e faz a ação (aqui, simula o envio de uma notificação no log).

# 2. Conceitos que aparecem em todo lugar

**API REST.** O cliente fala com o sistema por HTTP: `GET` lê, `POST` cria, `PUT/PATCH` altera, `DELETE` apaga. As respostas são JSON e o código de status diz o que aconteceu: 200 ok, 201 criado, 204 ok sem corpo, 400 dado inválido, 401 sem login, 403 sem permissão, 404 não existe, 409 conflito (sem estoque, e-mail repetido), 422 regra de negócio (cancelar pedido já cancelado), 429 muitas requisições, 503 serviço fora.

**Camadas (controller, service, repository).**

- `controller`: recebe a requisição HTTP, valida o JSON e chama o service. Não tem regra de negócio.
- `service`: a regra de negócio (pode comprar? tem estoque? é admin?).
- `repository`: a única camada que fala com o Firestore.
- `model`: as classes que viram documentos no banco (POJOs: atributos privados, construtor vazio, getters e setters; o Firestore precisa disso para converter).
- `dto` (Data Transfer Object): o formato do JSON que entra (`...Request`) e que sai (`...Response`). Separar do model evita que o cliente mande campos que não devia (ex.: mandar `"papel": "ADMIN"` no cadastro).
- `exception`: exceções próprias e o `GlobalExceptionHandler`, que transforma cada exceção num JSON com o status certo.
- `config`: configurações (conexão com o Firebase, filtro de segurança).
- `client`: código que chama outro serviço por HTTP.

**JWT (JSON Web Token).** É o "ingresso" que o Firebase entrega no login. Tem três partes: cabeçalho, dados (uid, e-mail, `papel`, validade de 1 hora) e assinatura. Qualquer um consegue ler os dados, mas ninguém consegue alterar sem a chave privada do Google, porque a assinatura deixa de bater. Por isso o gateway confia no `papel` que está dentro do token.

**Custom claim.** Um dado extra que o servidor coloca dentro do token. Aqui é o `papel` (ADMIN ou CLIENTE), definido no cadastro com `setCustomUserClaims`.

**Transação (`runTransaction`).** Um bloco de leituras e escritas que acontece "tudo ou nada". O Firestore anota as versões dos documentos que você leu; na hora de salvar, se alguém mudou um deles, ele descarta e roda o bloco de novo com os dados novos. Regra do Firestore: dentro da transação, **todas as leituras vêm antes das escritas**.

**Outbox (mensageria via banco).** Em vez de um RabbitMQ ou Kafka, o próprio banco é a fila. Quando algo importante acontece, o serviço grava um documento na coleção `eventos` **na mesma transação** da mudança. Assim, ou acontecem os dois, ou nenhum: não existe "baixou o estoque mas o evento se perdeu". O worker lê essa coleção e faz as ações.

**Idempotência.** Fazer a mesma operação 2 vezes tem o mesmo efeito que fazer 1. Importa porque, em sistemas distribuídos, uma mensagem pode ser entregue duas vezes (o worker caiu depois de agir e antes de marcar como feito). Exemplos: reservar o mesmo `pedidoId` de novo devolve a reserva antiga sem baixar de novo; liberar uma reserva já liberada não devolve estoque duas vezes.

**Escala horizontal.** Em vez de um servidor maior, várias cópias do mesmo serviço. Só funciona se o serviço for **stateless** (sem estado na memória): tudo que importa fica no banco. Qualquer cópia atende qualquer requisição.

**Compensação.** Em microsserviços não existe transação entre dois bancos diferentes. Se a segunda parte falha, a gente "desfaz" a primeira com uma ação contrária. Ex.: o pedido falhou depois de o estoque ser baixado → evento `PEDIDO_FALHOU` → o worker manda o estoque devolver.

# 3. Arquivos da raiz

| Arquivo | O que é |
|---|---|
| `README.md` | Como criar os projetos Firebase, as variáveis de ambiente e como rodar |
| `.gitignore` | Lista do que o Git ignora. O mais importante: `chaves/`, `*-key.json` e `.env`, para a chave do Firebase nunca ir para o GitHub |
| `.env.exemplo` | Modelo das variáveis para o Docker. Copie para `.env` e preencha |
| `docker-compose.yml` | Sobe tudo com Docker: 1 gateway, 1 auth, 2 estoques, 2 pedidos, 2 workers. `x-comum` é um bloco reaproveitado (âncora do YAML) para não repetir configuração |
| `firebase.json` | Configuração do Firebase Emulator (portas 9099 do Auth e 8089 do Firestore) para testar sem a nuvem |
| `firestore.rules` | Regras do Firestore: `allow read, write: if false`. Bloqueia qualquer app ou navegador de acessar o banco direto. Os serviços usam o Admin SDK, que não passa pelas regras |
| `testes/teste-completo.sh` | O teste de ponta a ponta (seção 9) |
| `testes/subir-emulador.sh` | Sobe o emulador do Firebase |
| `docs/` | Este documento, LGPD e Segurança |

Cada serviço tem também:

| Arquivo | O que é |
|---|---|
| `pom.xml` | Lista de bibliotecas (dependências) e versão do Java. O Maven baixa tudo sozinho |
| `mvnw`, `mvnw.cmd`, `.mvn/` | Maven Wrapper: roda o Maven sem precisar instalar (`./mvnw` no Linux/Mac, `mvnw.cmd` no Windows) |
| `Dockerfile` | Receita da imagem Docker em 2 etapas: a primeira compila com o JDK, a segunda só leva o `.jar` com o JRE (imagem menor). Roda com um usuário comum (`app`), não root |
| `src/main/resources/application.properties` | Configurações. `${NOME:padrao}` lê a variável de ambiente `NOME` e, se não existir, usa `padrao`. Quando não tem padrão (`${TOKEN_INTERNO}`), o serviço **não sobe** sem ela, de propósito |
| `...Application.java` | A classe com `main`. `@SpringBootApplication` liga a configuração automática do Spring |

## Dependências que se repetem nos `pom.xml`

- `spring-boot-starter-webmvc`: servidor web (Tomcat) e controllers REST.
- `spring-boot-starter-validation`: anotações de validação (`@NotBlank`, `@Email`, `@Min`, `@Size`).
- `spring-boot-starter-actuator`: rota `/actuator/health` (usada pelo Docker/Cloud Run para saber se o serviço está vivo).
- `spring-boot-starter-restclient`: `RestClient`, para um serviço chamar outro.
- `firebase-admin`: SDK do Firebase para servidor (Auth e Firestore).
- `springdoc-openapi-starter-webmvc-ui`: Swagger, a página que documenta as rotas (desligada por padrão; liga com `SWAGGER=true`).
- `guava 33.8.0-jre` e a propriedade `opentelemetry.version`: versões forçadas para corrigir falhas de segurança (ver `SEGURANCA.md`).
- Perfil `seguranca`: plugin SpotBugs com FindSecBugs. Rode `./mvnw -P seguranca compile spotbugs:check`.

# 4. gateway (porta 8080)

Feito com **Spring Cloud Gateway** (versão WebFlux, reativa: em vez de uma thread por requisição, usa poucas threads e `Mono`, que representa "um resultado que vai chegar depois").

### `application.yml`

- `discovery.client.simple.instances`: lista as cópias de cada serviço (é um "service discovery" fixo). O `estoque-service` tem duas URLs, o `pedido-service` também.
- `routes`: cada rota diz "se o caminho for `/produtos/**`, mande para `lb://estoque-service`". O `lb://` significa "use o balanceador de carga", que escolhe uma das cópias em rodízio.
- `default-filters`: `SecureHeaders` adiciona cabeçalhos de segurança em toda resposta (HSTS, `X-Frame-Options`, `X-Content-Type-Options`...). `RemoveResponseHeader=Server` esconde qual servidor está rodando.
- `globalcors`: libera o navegador do front (`http://localhost:5500`, que pode ser trocado pela variável `CORS_ORIGENS`) a chamar a API. Outros sites são bloqueados pelo navegador.

### `GatewayApplication.java`
Só o `main`.

### `config/FirebaseConfig.java`
Cria o `FirebaseAuth` só com o id do projeto `a3-auth`. Para **verificar** um token não precisa da chave privada: o SDK baixa as chaves públicas do Google. Por isso o gateway não recebe nenhum arquivo de credencial. O `AccessToken("so-verificacao")` é um valor de mentira só para o SDK não reclamar que falta credencial.

### `filter/AutenticacaoFilter.java` (o arquivo mais importante do gateway)
Implementa `GlobalFilter` (roda em toda requisição) e `Ordered` com `HIGHEST_PRECEDENCE` (roda primeiro). Passo a passo do método `filter`:

1. Se o caminho começa com `/interno` ou tem `..`: responde 404. As rotas `/interno` são só para serviço falar com serviço.
2. Se o corpo tem mais de 64 KB: 413.
3. Pega o IP e pede ao `LimiteRequisicoes`: no máximo 300 por minuto por IP, e 20 por minuto em login/cadastro (dificulta força bruta).
4. Remove `X-User-Id` e `X-User-Role` que vierem do cliente e coloca o `X-Internal-Token` verdadeiro. Sem essa limpeza, um aluno mandaria `X-User-Role: ADMIN` e viraria admin.
5. Se for `OPTIONS` (pré-checagem do CORS) ou rota pública (`rotaPublica`), passa direto.
6. Senão, exige `Authorization: Bearer ...`. Chama `firebaseAuth.verifyIdToken(token)`. Como esse método bloqueia a thread (pode baixar chaves do Google), ele roda em `Schedulers.boundedElastic()`, um grupo de threads próprio para tarefas bloqueantes. Isso é obrigatório no WebFlux.
7. Token válido: coloca `X-User-Id` (uid) e `X-User-Role` (lido da claim `papel`) e segue. Token inválido ou vencido: 401.

`rotaPublica`: `POST /auth/cadastro`, `/auth/login`, `/auth/refresh`, `GET /produtos` e `GET /produtos/{id}`. O `{id}` é conferido com regex `[A-Za-z0-9_-]{1,64}`, então `GET /produtos/x/movimentacoes` **não** é pública.

`erro(...)`: monta a resposta JSON de erro na mão (no WebFlux a resposta é escrita com `DataBuffer`).

### `filter/LimiteRequisicoes.java`
Um `Map` de "chave → quantas requisições neste minuto". Quando o minuto vira, zera tudo. `synchronized` garante que duas threads não estraguem a conta. Limitação: cada cópia do gateway conta separado.

# 5. auth-service (porta 8081, banco a3-auth)

Responsável por quem é o usuário. A senha nunca é guardada por nós: fica no **Firebase Authentication**, com hash.

### `config/FirebaseConfig.java`
Cria o `FirebaseApp`, o `FirebaseAuth` (para criar/apagar usuários) e o `Firestore` (para os perfis). Três jeitos de conectar, nesta ordem: emulador (testes), arquivo de chave (`FIREBASE_CREDENCIAIS`) ou as credenciais padrão do Google (quando roda no Cloud Run).

### `filter/FiltroGateway.java`
Igual nos 3 serviços com banco (fica no pacote `filter`, igual ao gateway). Um filtro do Spring (`OncePerRequestFilter`) que recusa com 403 qualquer requisição sem o `X-Internal-Token` certo (menos `/actuator/health` e Swagger). Compara com `MessageDigest.isEqual`, que leva sempre o mesmo tempo, para ninguém descobrir o token medindo o tempo da resposta. Também coloca cabeçalhos de segurança e `Cache-Control: no-store` (dados pessoais não ficam em cache).

### `controller/AuthController.java` (`/auth`)
- `POST /cadastro` → 201 com o usuário (sem senha).
- `POST /login` → `idToken` (vale 1 hora), `refreshToken` e `expiraEm`.
- `POST /refresh` → troca o refresh token por um idToken novo.
- `POST /logout` → 204. Revoga os refresh tokens (sai de todos os aparelhos).

`@Valid` antes do `@RequestBody` manda o Spring validar o DTO antes de entrar no método.

### `controller/UsuarioController.java` (`/auth/me`, LGPD)
- `GET` meus dados básicos; `PATCH` corrigir nome; `GET /dados` exportar tudo (portabilidade); `PUT /consentimentos` aceitar ou recusar marketing; `DELETE` excluir a conta.
- O id do usuário vem **sempre** do header `X-User-Id` colocado pelo gateway, nunca da URL. Assim não existe "ver os dados do usuário 123".

### `client/FirebaseLoginClient.java`
O Admin SDK **não faz login com senha** (ele é para o servidor). Então chamamos a API REST do Firebase (Identity Toolkit): `accounts:signInWithPassword` para login e `securetoken /v1/token` para refresh. A API key fica só no servidor; o front nunca a vê. Qualquer erro de senha ou e-mail vira a mesma mensagem ("E-mail ou senha inválidos"), para ninguém descobrir quais e-mails estão cadastrados.

### `service/AuthService.java`
- `cadastrar`: (1) cria o usuário no Firebase Auth; (2) define a claim `papel` (ADMIN se o e-mail estiver em `ADMIN_EMAILS`); (3) numa transação, cria o perfil em `usuarios` com o consentimento LGPD e grava o evento `USUARIO_CADASTRADO`. Se o passo 3 falhar, apaga o usuário do passo 1 (compensação) para não ficar cadastro pela metade.
- `login`: confere se o e-mail está bloqueado, tenta o login e registra sucesso ou falha.
- `renovar` e `logout`.
- `ehAdmin`: compara o e-mail com a lista, em minúsculo com `Locale.ROOT` (correção apontada pelo FindSecBugs).
- `VERSAO_TERMOS = "2026-11"`: a versão dos termos que o usuário aceitou.

### `service/TentativasLoginService.java`
Força bruta: guarda as falhas por e-mail num `ConcurrentHashMap`. 5 senhas erradas seguidas → 15 minutos bloqueado (429). Um login certo zera o contador.

### `service/UsuarioService.java`
Os direitos do titular (LGPD art. 18). O destaque é `excluir`: revoga sessões, apaga o login, e numa transação apaga o perfil e grava `USUARIO_EXCLUIDO`. O worker lê esse evento e manda o pedido-service anonimizar os pedidos.

### `service/Transacao.java`
O `runTransaction` devolve um `ApiFuture`; o `.get()` embrulha qualquer erro numa `ExecutionException`. Esta classe desembrulha e relança a exceção original, para o `GlobalExceptionHandler` responder o status certo (ex.: 409) em vez de 500.

### `repository/UsuarioRepository.java` e `EventoRepository.java`
Acesso às coleções `usuarios` e `eventos`. `EventoRepository.salvar(transacao, evento)` recebe a transação, porque o evento tem que ser gravado junto com a mudança.

### `model/Usuario.java` e `Evento.java`
POJOs. `Evento` tem: `tipo`, `status` (começa `PENDENTE`), `pedidoId`, `usuarioId`, `produtoId`, `mensagem`, `tentativas`, `criadoEm`.

### `dto/`
- `CadastroRequest`: nome (2 a 100), e-mail válido, senha (8 a 128, com letra e número), `aceiteTermos` (`@AssertTrue`: tem que ser true) e `aceiteMarketing` (opcional).
- `LoginRequest`, `RefreshRequest`, `AtualizarUsuarioRequest`, `ConsentimentoRequest`: entradas.
- `TokenResponse`, `UsuarioResponse`: saídas. `UsuarioResponse` não tem senha nem nada interno.

### `exception/`
Uma classe por tipo de erro, todas `extends RuntimeException` (não obriga `try/catch`). O `GlobalExceptionHandler` (`@RestControllerAdvice`) mapeia: `NaoEncontrado`→404, `CredenciaisInvalidas`→401, `EmailJaCadastrado`→409, `MuitasTentativas`→429, `ServicoIndisponivel`→503, `AcessoNegado`→403, validação→400, JSON quebrado→400, e qualquer outra coisa→500 com mensagem genérica (o detalhe vai só para o log).

# 6. estoque-service (porta 8082, banco a3-estoque)

### Coleções no Firestore
- `produtos`: nome, descrição, preço, quantidade, estoqueMinimo, ativo, datas.
- `movimentacoes`: histórico (ENTRADA, SAIDA, ESTORNO) com quantidade, saldo depois, pedido e usuário. Serve de auditoria.
- `reservas/{pedidoId}`: o id do documento é o id do pedido. É isso que torna a reserva idempotente.
- `eventos`: outbox.

### `controller/ProdutoController.java` (`/produtos`)
`GET` lista e `GET /{id}` busca (públicos). `POST`, `PUT /{id}`, `DELETE /{id}` (desativa, não apaga, para não perder histórico), `POST /{id}/entradas` (entrada de mercadoria) e `GET /{id}/movimentacoes`: só ADMIN, conferido pelo método `exigirAdmin`, que lê o `X-User-Role` (que só o gateway consegue colocar).

### `controller/ReservaController.java` (`/interno/reservas`)
Só para o pedido-service e o worker. `POST` reserva, `POST /{pedidoId}/liberar` devolve.

### `service/ProdutoService.java`
CRUD comum. `entrada` usa transação (soma na quantidade e grava a movimentação juntas). `validarId` aceita só letras, números, `_` e `-` (até 64).

### `service/ReservaService.java` (o coração da concorrência)
`reservar`:

1. Junta itens repetidos (2 linhas do mesmo produto viram uma com a soma).
2. Abre `runTransaction` com até 25 tentativas (o padrão é 5; com muita gente na mesma unidade, 5 não bastavam e testamos isso).
3. **Leituras:** a reserva com esse `pedidoId` já existe? Se sim e está `RESERVADA`, devolve ela (idempotente). Se está `CANCELADA` ou `LIBERADA`, recusa (o pedido já foi cancelado antes da reserva chegar). Depois lê todos os produtos.
4. **Validação:** se qualquer produto não tiver quantidade, lança `EstoqueInsuficienteException` (409) e **nada** é salvo.
5. **Escritas:** para cada produto, `quantidade - pedido`, grava a movimentação `SAIDA`, e se ficou no mínimo ou abaixo grava o evento `ESTOQUE_BAIXO`. Calcula o total com o **preço do banco**. Cria a reserva e o evento `ESTOQUE_RESERVADO`.

Exemplo da última unidade: Ana e Bia leem `quantidade = 1`. As duas tentam salvar `0`. O Firestore trata as duas como se rodassem uma depois da outra: uma delas é adiada ou abortada pela disputa pelo mesmo produto (com travas, no modo pessimista, que é o padrão do Firestore Standard; ou descartada na hora de salvar, no modo otimista) e a biblioteca roda a transação dela de novo. Na segunda vez a Bia lê `0` e recebe 409.

`liberar`: se a reserva não existe ainda, cria uma marca `CANCELADA` (se a reserva chegar atrasada, ela vê a marca e não baixa). Se está `RESERVADA`, devolve cada item, grava `ESTORNO`, muda para `LIBERADA` e grava `ESTOQUE_LIBERADO`. Se já foi liberada, não faz nada.

### `repository/`
`ProdutoRepository` (com `converter`, que transforma o documento em `Produto` e coloca o id), `MovimentacaoRepository`, `ReservaRepository`, `EventoRepository`.

### `model/`
`Produto`, `Movimentacao`, `Reserva`, `ItemReserva` (produto, nome, quantidade e preço unitário no momento da compra), `Evento`.

### `dto/`
`ProdutoRequest` (nome obrigatório, preço ≥ 0, quantidade ≥ 0), `ProdutoResponse`, `EntradaRequest` (quantidade ≥ 1), `ReservaRequest` (pedidoId, usuarioId e lista de `ItemRequest` com quantidade ≥ 1).

# 7. pedido-service (porta 8083, banco a3-pedidos)

### Estados de um pedido
```
PENDENTE --reservou--> CONFIRMADO --cliente cancelou--> CANCELADO
    |--sem estoque--> REJEITADO
    |--estoque fora do ar / demorou--> FALHOU (e o worker devolve o que tiver sido reservado)
```

### `controller/PedidoController.java` (`/pedidos`)
`POST` cria (201 ou 409), `GET` lista os meus (ADMIN com `?todos=true` vê todos), `GET /{id}` e `POST /{id}/cancelar`.

### `controller/InternoController.java`
`POST /interno/usuarios/{id}/anonimizar`: chamado pelo worker quando alguém exclui a conta.

### `client/EstoqueClient.java`
Chama o estoque por HTTP com `RestClient`, mandando o `X-Internal-Token`. Tem tempo máximo de conexão (3 s) e de resposta (30 s), para o pedido não ficar travado para sempre se o estoque cair. 409 vira `EstoqueInsuficienteException`; 400/404 viram `PedidoInvalidoException`; qualquer outro problema (rede, tempo esgotado) vira `RuntimeException`. **O pedido-service nunca acessa o banco do estoque**: essa é a regra de banco segregado.

### `service/PedidoService.java`
- `criar`: salva `PENDENTE`, chama o estoque e muda o status. Os itens e o total que ficam no pedido são os que o estoque devolveu (preço do servidor; o cliente só manda id e quantidade).
- `buscar`: se o pedido é de outro usuário, responde 404 como se não existisse. Isso evita **IDOR** (trocar o id na URL e ver o pedido dos outros) e não revela que o id existe.
- `cancelar`: em transação, só cancela se estiver `CONFIRMADO`, e grava `PEDIDO_CANCELADO`. Quem devolve o estoque é o worker (assíncrono).
- `mudarStatus`: salva o pedido e o evento juntos.
- `anonimizar`: troca o `usuarioId` por `ANONIMIZADO`.

### `repository/PedidoRepository.java`
`listar` filtra por usuário (limite 100). `anonimizarPorUsuario` usa um `WriteBatch` (várias escritas num envio).

### `model/`, `dto/`, `exception/`
`Pedido`, `ItemPedido`, `Evento`. `PedidoRequest` (1 a 20 itens), `ItemPedidoRequest`, `PedidoResponse`, `ReservaResponse` (o que o estoque devolve). Exceções e handler como nos outros (`PedidoInvalido` → 422 quando é regra de negócio, como cancelar duas vezes).

# 8. notificacao-worker (porta 8084)

Não recebe requisição de cliente. É um processo que roda sozinho de tempos em tempos (`@Scheduled`, ativado por `@EnableScheduling` na Application).

### `config/FirebaseConfig.java`
Cria **três** conexões Firestore (`firestoreAuth`, `firestoreEstoque`, `firestorePedidos`), uma para cada banco, cada uma com sua chave. `@Qualifier` diz ao Spring qual injetar em cada lugar.

### `service/ProcessadorEventos.java`
A cada 2 segundos, para cada banco:

1. `liberarTravados`: eventos `PROCESSANDO` com `travadoAte` vencido voltam para `PENDENTE` (a cópia que pegou morreu).
2. Busca até 20 eventos `PENDENTE`. Pula os que ainda estão esperando a próxima tentativa.
3. `pegarEvento`: transação que muda `PENDENTE` → `PROCESSANDO` e anota o nome desta cópia e `travadoAte = agora + 30 s`. Se duas cópias tentarem o mesmo evento, só uma ganha: é a mesma ideia da última unidade do estoque, agora aplicada à fila.
4. `processar`: chama o `TratadorEventos`. Deu certo: `PROCESSADO`, com resultado e data. Deu erro: soma uma tentativa e espera 2, 4, 8, 16 s (**backoff exponencial**, para não martelar um serviço que caiu). Na 5ª falha vai para `ERRO` e para de tentar (vira uma "fila de mortos" que o admin olha).

`nomeInstancia` (ex.: `worker-3fa9c1d2`) aparece no evento e no log. Na apresentação dá para mostrar que eventos diferentes foram pegos por cópias diferentes.

### `service/TratadorEventos.java`
O que fazer com cada tipo:

| Evento | Ação |
|---|---|
| `PEDIDO_CANCELADO`, `PEDIDO_FALHOU` | Chama `liberar` no estoque (devolve) e notifica |
| `USUARIO_EXCLUIDO` | Chama a anonimização no pedido-service |
| `PEDIDO_CONFIRMADO`, `PEDIDO_REJEITADO`, `USUARIO_CADASTRADO` | Notifica o cliente |
| `ESTOQUE_BAIXO` | Alerta o admin |
| outros | Nada |

A notificação é simulada no log, só com o id do usuário (LGPD: o worker nem tem o e-mail).

### `client/ServicosClient.java`
Chama o estoque (`/interno/reservas/{id}/liberar`) e o pedido (`/interno/usuarios/{id}/anonimizar`) com o `X-Internal-Token`.

# 9. Os testes

`testes/teste-completo.sh` usa `curl` (faz as requisições) e `jq` (lê o JSON). A função `confere "nome" esperado obtido` imprime OK ou FALHA. Tudo passa pelo gateway, como um cliente de verdade.

| Parte | O que prova |
|---|---|
| 1. Cadastro e login | Cadastro, admin pela lista, senha fraca (400), e-mail repetido (409), sem aceitar termos (400), senha errada (401) |
| 2. Ataques | Sem token (401), token falso (401), `/interno` pelo gateway (404), chamar o serviço direto sem o gateway (403), `X-User-Role: ADMIN` forjado (403), `../` (404) |
| 3. Admin | Só admin cria produto; cliente recebe 403 |
| 4. Concorrência na última unidade | Ana e Bia compram ao mesmo tempo: uma 201, outra 409, estoque 0 |
| 5. 20 pedidos para 5 unidades | Exatamente 5 confirmados e estoque final 0 (nem a mais, nem a menos), e estoque nunca negativo |
| 6. IDOR e preço | Outro cliente não vê o pedido (404); o preço é o do banco |
| 7. Mensageria | Cancelar → worker devolve 1 unidade; cancelar de novo → 422 |
| 8. LGPD | Exportar dados, revogar marketing, excluir conta, login some, pedidos anonimizados |

Resultado no emulador (26/11/2026, com tudo reiniciado do zero e rodado 3 vezes seguidas): **34 de 34** nas 3.

**Um detalhe da parte 5 que vale explicar na apresentação.** Com 20 compras no mesmo produto ao mesmo tempo, as transações ficam brigando pelo mesmo documento e repetindo. No emulador (que é lento) algumas passaram de 30 s e o pedido-service desistiu: esses pedidos ficaram `FALHOU` e receberam 503 ("tente de novo"). Mesmo assim nunca sobrou nem faltou unidade (nas nossas rodadas sempre deram exatamente 5 confirmados), porque o evento `PEDIDO_FALHOU` faz o worker devolver qualquer reserva que tenha chegado a acontecer, e a marca `CANCELADA` impede que uma reserva atrasada baixe o estoque depois. No Firestore de verdade isso é bem mais rápido, mas o limite existe: um mesmo documento aguenta por volta de 1 escrita por segundo de forma contínua. Em produção, produtos muito disputados usariam técnicas como dividir o estoque em várias "fatias" (sharded counters).

## 9.1 Testes unitários (JUnit 5 + Mockito)

O `teste-completo.sh` precisa de tudo rodando (emulador + 8 programas). Os **testes unitários** são o contrário: testam uma classe sozinha, em segundos, sem Firebase e sem internet. Tudo que a classe usa de fora (repositório, Firestore, `FirebaseAuth`, `EstoqueClient`) vira um **mock**: um objeto falso do Mockito onde a gente diz "quando chamarem tal método, devolva isso" e depois confere "esse método foi chamado?".

Rodar: dentro da pasta do serviço, `./mvnw test` (ou o botão ▶ verde ao lado da classe de teste no IntelliJ). Ficam em `src/test/java`, no mesmo pacote da classe testada.

| Serviço | Classe de teste | Testes | O que confere |
|---|---|---|---|
| auth-service | `AuthServiceTest` | 10 | `ehAdmin` (lista do `ADMIN_EMAILS`, maiúscula/espaço), cadastro de admin coloca `papel=ADMIN` no token, cadastro normal vira CLIENTE, e-mail repetido, desfaz o login se o perfil não salvar, login normaliza o e-mail, 5 senhas erradas bloqueiam |
| auth-service | `TentativasLoginServiceTest` | 3 | contador de força bruta |
| estoque-service | `ProdutoServiceTest` | 8 | validação de id (`../`), produto inexistente/desativado dá 404, criar produto com valores padrão |
| estoque-service | `ReservaServiceTest` | 10 | reserva baixa o saldo com o preço do banco, sem estoque não grava nada, itens repetidos somados, alerta de estoque baixo, reserva repetida não baixa de novo, pedido já cancelado, liberar sem reserva deixa a marca `CANCELADA` |
| pedido-service | `PedidoServiceTest` | 10 | CONFIRMADO / REJEITADO / FALHOU conforme a resposta do estoque, IDOR (outro cliente recebe 404, admin vê), `todos=true` só para admin, só cancela pedido confirmado e do próprio dono |
| notificacao-worker | `TratadorEventosTest` | 8 | cada tipo de evento chama a ação certa; erro sobe para o processador tentar de novo |
| gateway | `AutenticacaoFilterTest` | 8 | `/interno` bloqueado, rotas públicas, header `X-User-Role` forjado apagado, sem token e token falso dão 401, token válido repassa `X-User-Id`/`X-User-Role` e remove o JWT |
| gateway | `LimiteRequisicoesTest` | 2 | limite por minuto e por IP |

Total: **59 testes**, todos passando. Como a transação do Firestore é falsa no teste unitário, ele confere as **regras** da reserva; a **concorrência de verdade** (duas pessoas ao mesmo tempo) continua sendo provada pelo `teste-completo.sh`.

## 9.2 Integração contínua (GitHub Actions)

O arquivo `.github/workflows/ci.yml` faz o GitHub rodar `mvn -B test` nos 5 serviços (Java 21) a cada push e a cada pull request. Se algum teste quebrar, o PR aparece com um X vermelho antes de alguém juntar o código na `main`. Os testes unitários não precisam de Firebase, por isso rodam no GitHub sem nenhuma chave.

# 10. Como apresentar (roteiro sugerido de 10 minutos)

1. Desenho da arquitetura (seção 1) e os 7 requisitos (tabela do README).
2. Mostrar os 3 projetos no Console do Firebase: bancos separados.
3. Swagger ou Postman: cadastro, login, copiar o token, criar produto como admin, tentar como cliente (403).
4. Concorrência: rodar a parte 4 do teste e abrir o documento do produto no Console (quantidade 0) e as `movimentacoes`.
5. Mensageria: cancelar um pedido e mostrar o evento passando de `PENDENTE` → `PROCESSANDO` → `PROCESSADO` e o estoque voltando.
6. Escala: `docker compose up` com 2 cópias; mostrar nos logs as duas cópias do estoque atendendo e os dois workers pegando eventos diferentes (`processadoPor`).
7. Segurança e LGPD: os ataques da parte 2 e o `DELETE /auth/me` anonimizando os pedidos.

# 11. Perguntas que o professor pode fazer

**Por que um projeto Firebase por serviço?** Banco segregado: cada serviço é dono dos seus dados e ninguém lê o banco do outro. Databases nomeados no mesmo projeto exigem plano pago; três projetos com o banco `(default)` são grátis.

**Por que não RabbitMQ?** O requisito pede mensageria via banco. O padrão Outbox garante que o evento nunca se perde, porque é gravado na mesma transação do dado.

**E se o worker cair no meio?** O evento fica `PROCESSANDO` com `travadoAte`. Depois de 30 s outra cópia devolve para `PENDENTE` e processa. Como as ações são idempotentes, processar de novo não estraga nada.

**E se duas cópias do worker pegarem o mesmo evento?** A transação de `pegarEvento` só deixa uma mudar de `PENDENTE` para `PROCESSANDO`.

**Por que o front não chama o Firebase direto?** Para o login passar pelo nosso serviço (regras, bloqueio de tentativas, LGPD) e para a API key e as regras do banco ficarem fechadas.

**O cliente consegue mudar o preço?** Não. Ele manda só o id e a quantidade; o preço é lido do banco dentro da transação.

**Como o serviço sabe que a requisição veio do gateway?** Pelo `X-Internal-Token`, um segredo que só o gateway, os serviços e o worker conhecem. Em produção o ideal é também colocar os serviços numa rede privada.
