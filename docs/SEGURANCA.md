# Segurança do Projeto A3 Estoque

## 1. Como as ferramentas foram usadas

| Ferramenta | O que faz | Como rodar |
|---|---|---|
| SpotBugs + FindSecBugs | Lê o código compilado procurando bugs e falhas de segurança (OWASP) | `./mvnw -P seguranca compile spotbugs:check` (em cada serviço) |
| OSV (osv.dev, Google) | Confere cada biblioteca (226 no total) numa base de CVEs | `./mvnw dependency:list` e consulta na API do OSV |
| `testes/teste-completo.sh` | Teste de ponta a ponta que tenta atacar o sistema pelo gateway | `bash testes/teste-completo.sh` |

## 2. Bibliotecas com falha conhecida (OSV, 05/11/2026)

| Biblioteca | Falha | Gravidade | O que foi feito |
|---|---|---|---|
| `guava 33.5.0` (veio do firebase-admin) | GHSA-xxph-c9ww-hj94: memória sem limite ao desserializar | Alta | Forçado `33.8.0-jre` no pom |
| `opentelemetry-api 1.62.0` (veio do Spring) | GHSA-ccrj-gw8r-854m: CPU alta ao ler header `tracestate` | Média | Forçado `1.67.0` (propriedade `opentelemetry.version`) |
| `netty-transport-native-epoll 4.2.19` | GHSA-w573-9ffj-6ff9 | Média | Falso positivo: a falha foi corrigida na 4.2.15, nós usamos a 4.2.19 |

Depois da correção: nenhuma falha conhecida nas dependências.

## 3. Achados do FindSecBugs

| Achado | Onde | Avaliação | O que foi feito |
|---|---|---|---|
| DM_CONVERT_CASE | `AuthService` (`toLowerCase()` sem Locale) | Real: em PC com idioma turco, "ADMIN@A3.COM" vira "admın@a3.com" e o e-mail não bate | Trocado por `toLowerCase(Locale.ROOT)` |
| IMPROPER_UNICODE | `AuthService.ehAdmin` (`equalsIgnoreCase`) | Real (mesmo problema de Unicode) | Agora compara os dois em minúsculo com `Locale.ROOT` |
| PATH_TRAVERSAL_IN | `FirebaseConfig` (abre o arquivo da chave) | Falso positivo: o caminho vem de variável de ambiente que só quem administra o servidor define | Mantido |
| CRLF_INJECTION_LOGS | logs com ids | Baixo risco: os ids são gerados pelo Firestore/Firebase, e os de fora passam pelo `validarId` (só letras, números, `_` e `-`) | Mantido |
| SERVLET_HEADER | `FiltroGateway` lê `X-Internal-Token` | É exatamente a checagem de segurança; a comparação é em tempo constante (`MessageDigest.isEqual`) | Mantido |
| (revisão manual) | `GlobalExceptionHandler` devolvia `e.getMessage()` de `IllegalArgumentException` | Real: a mensagem pode vir de uma biblioteca e mostrar detalhes internos | Agora responde sempre "Dados inválidos" |
| SPRING_ENDPOINT | todos os controllers | Só um aviso de "isto é uma rota pública". Todas passam pelo gateway | Mantido |
| EI_EXPOSE_REP | getters de listas nos POJOs | Estilo, sem risco aqui | Mantido |

## 4. OWASP Top 10 (2021) e o que o sistema faz

| Risco | Proteção no projeto |
|---|---|
| A01 Quebra de controle de acesso | Papel vem do token assinado (claim `papel`), não do cliente. Gateway apaga `X-User-*` vindos de fora. Pedido de outro usuário responde 404 (IDOR). `/interno` bloqueado. Serviços recusam chamada sem `X-Internal-Token` |
| A02 Falhas de criptografia | Senha só no Firebase Auth (hash scrypt). JWT assinado pelo Google (RS256). Chave privada fora do Git |
| A03 Injeção | Firestore não usa SQL. Ids validados com regex. DTOs com Bean Validation (`@NotBlank`, `@Size`, `@Email`, `@Min`) |
| A04 Design inseguro | Preço sempre vem do banco, nunca do cliente. Estoque com transação (não vende o que não tem). Reserva idempotente |
| A05 Configuração errada | Sem stacktrace nos erros. Swagger desligado por padrão. Actuator só mostra `/health`. Headers de segurança (`SecureHeaders`, `nosniff`, `DENY`). CORS só para o front. Docker sem root |
| A06 Componentes vulneráveis | OSV + versões corrigidas (seção 2) |
| A07 Falha de autenticação | Senha mínima de 8 com letras e números. 5 erros = 15 min bloqueado. Limite de 20 logins/min por IP. Mensagem igual para e-mail errado e senha errada. Logout revoga refresh tokens |
| A08 Integridade | Eventos gravados na mesma transação do dado (outbox), sem evento perdido |
| A09 Falhas de log | Log de cada evento com instância e resultado, sem dados pessoais |
| A10 SSRF | Os serviços só chamam URLs fixas da configuração, nunca uma URL vinda do usuário |

## 5. Riscos que continuam (e por quê)

1. **Promoção a ADMIN por e-mail sem verificação.** Quem se cadastrar primeiro com um e-mail da lista `ADMIN_EMAILS` vira admin. Para o trabalho: cadastre o admin antes de publicar e depois deixe `ADMIN_EMAILS` vazio. Em produção: exigir e-mail verificado.
2. **Token de 1 hora continua valendo depois do logout ou da exclusão.** O gateway confere a assinatura, mas não pergunta ao Firebase se o token foi revogado (`verifyIdToken(token, true)` faria uma chamada a cada requisição). O refresh token é revogado, então a sessão acaba em no máximo 1 hora.
3. **Um único `TOKEN_INTERNO` para tudo.** Se vazar, dá para chamar os serviços direto. Em produção: rede privada entre os serviços (Cloud Run interno ou rede do Docker) ou mTLS.
4. **Limite de requisições em memória.** Com 2 cópias do gateway, cada uma conta separado. Em produção: Redis ou o limite do próprio Cloud Armor.
5. **Pedido pode ficar PENDENTE** se o pedido-service cair entre salvar o pedido e chamar o estoque. Falta um job que procure pedidos PENDENTE antigos e mande liberar.
6. **Tokens chegam ao navegador.** O front deve guardar em memória (não em `localStorage`) e usar HTTPS.
7. **Valores com `double`.** Funciona para o trabalho (arredondamos em 2 casas), mas o certo para dinheiro é `BigDecimal` ou guardar em centavos (`long`).
8. **Listagens sem paginação** (limite fixo de 200 produtos, 100 pedidos e 100 movimentações).
