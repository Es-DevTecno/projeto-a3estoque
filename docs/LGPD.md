# LGPD no Projeto A3 Estoque

Lei 13.709/2018 (Lei Geral de Proteção de Dados). Este documento mostra o que o sistema faz para cumprir a lei e onde isso está no código.

## 1. Quais dados pessoais o sistema guarda

| Dado | Onde fica | Para quê (finalidade) | Base legal |
|---|---|---|---|
| Nome | Firestore `a3-auth`, coleção `usuarios` | Identificar o cliente | Execução de contrato (art. 7º, V) |
| E-mail | Firebase Authentication + `usuarios` | Login e contato sobre pedidos | Execução de contrato (art. 7º, V) |
| Senha | Só no Firebase Authentication, com hash (scrypt) | Login | Execução de contrato (art. 7º, V) |
| Papel (ADMIN/CLIENTE) | Token JWT + `usuarios` | Controle de acesso | Legítimo interesse (art. 7º, IX) |
| Aceite dos termos (versão e data) | `usuarios` | Provar o consentimento | Obrigação de demonstrar (art. 8º, §2º) |
| Aceite de marketing (sim/não) | `usuarios` | Enviar novidades só a quem quer | Consentimento (art. 7º, I) |
| Id do usuário nos pedidos | `a3-pedidos`, coleção `pedidos` | Saber de quem é o pedido | Execução de contrato (art. 7º, V) |

Não coletamos CPF, telefone, endereço, data de nascimento nem dados sensíveis (art. 5º, II). Se o front precisar de endereço de entrega no futuro, ele entra no `a3-auth` e esta tabela precisa ser atualizada.

## 2. Princípios (art. 6º) e como foram aplicados

- **Finalidade e adequação:** cada dado tem um uso definido (tabela acima).
- **Necessidade (minimização):** os bancos `a3-estoque` e `a3-pedidos` guardam só o id do usuário, nunca nome ou e-mail. Os logs também só mostram o id (`TratadorEventos.notificar`).
- **Livre acesso e transparência:** o titular vê tudo em `GET /auth/me/dados`.
- **Qualidade dos dados:** o titular corrige o nome em `PATCH /auth/me`.
- **Segurança e prevenção:** ver seção 5 e o arquivo `SEGURANCA.md`.
- **Responsabilização:** este documento + os testes automatizados mostram o que foi feito.

## 3. Consentimento (art. 8º)

- O cadastro (`POST /auth/cadastro`) exige `"aceiteTermos": true`. Sem isso responde 400 (`CadastroRequest`, anotação `@AssertTrue`).
- O sistema grava qual versão dos termos foi aceita (`versaoTermos = "2026-11"`) e quando (`termosAceitosEm`). Se os termos mudarem, troque a constante `AuthService.VERSAO_TERMOS`.
- Marketing é separado e opcional (`aceiteMarketing`), não vem marcado por padrão.
- O consentimento de marketing pode ser revogado a qualquer momento: `PUT /auth/me/consentimentos` com `{"aceiteMarketing": false}` (art. 8º, §5º).

## 4. Direitos do titular (art. 18) e as rotas

| Direito | Rota | Classe |
|---|---|---|
| I e II: confirmar e acessar os dados | `GET /auth/me/dados` | `UsuarioService.meusDados` |
| III: corrigir dados | `PATCH /auth/me` | `UsuarioService.atualizar` |
| V: portabilidade | `GET /auth/me/dados` (JSON, formato legível por máquina) | `UsuarioService.meusDados` |
| VI: eliminação | `DELETE /auth/me` | `UsuarioService.excluir` |
| IX: revogar consentimento | `PUT /auth/me/consentimentos` | `UsuarioService.alterarConsentimento` |
| Ver pedidos | `GET /pedidos` | `PedidoService.listar` |

### Como funciona a exclusão (direito de eliminação)

1. O usuário chama `DELETE /auth/me`.
2. O auth-service revoga as sessões, apaga o login no Firebase Authentication e apaga o perfil do Firestore.
3. Na mesma transação grava o evento `USUARIO_EXCLUIDO` na coleção `eventos`.
4. O notificacao-worker lê o evento e chama o pedido-service, que troca o `usuarioId` dos pedidos por `ANONIMIZADO`.
5. Os pedidos não são apagados porque a empresa precisa guardá-los por obrigação fiscal (art. 16, I). Depois de anonimizados, eles deixam de ser dado pessoal (art. 12).

Testado no `testes/teste-completo.sh`, parte 8.

## 5. Segurança dos dados (art. 46)

- Senha nunca passa pelo nosso banco, só pelo Firebase Authentication.
- Tráfego: em produção, só HTTPS (Cloud Run ou um proxy com certificado na frente do gateway).
- Cada serviço tem o próprio projeto Firebase e a própria chave. Se a chave do estoque vazar, ninguém lê os usuários.
- Chaves fora do GitHub (`.gitignore` bloqueia `chaves/`, `*-key.json` e `.env`).
- Regras do Firestore (`firestore.rules`) negam acesso direto de qualquer app; só os serviços com Admin SDK acessam.
- Erros não mostram detalhes internos para o cliente (`GlobalExceptionHandler`).
- Limite de tentativas de login (5 erros = 15 minutos bloqueado) e limite de requisições por IP no gateway.

## 6. Retenção (quanto tempo guardamos)

| Dado | Prazo sugerido |
|---|---|
| Perfil e login | Enquanto a conta existir. Apagado no `DELETE /auth/me`. |
| Pedidos (anonimizados após exclusão) | 5 anos (prazo fiscal, CTN art. 173/174) |
| Eventos (`eventos`) | 90 dias depois de PROCESSADO (configurar a política TTL do Firestore no campo `processadoEm`) |
| Logs dos servidores | 6 meses (Marco Civil da Internet, art. 15) |

## 7. Incidentes (art. 48)

Se uma chave vazar ou houver acesso indevido:
1. Revogar a chave no Console do Google Cloud (IAM > Contas de serviço > Chaves) e gerar outra.
2. Trocar o `TOKEN_INTERNO`.
3. Avaliar quais dados foram expostos e avisar a ANPD e os titulares em até 3 dias úteis (Resolução CD/ANPD nº 15/2024).

## 8. Encarregado (DPO) e Política de Privacidade

O front precisa mostrar uma Política de Privacidade com: quem é o controlador, quais dados, para quê, por quanto tempo, com quem compartilha (Google/Firebase como operador, servidores nos EUA ou em `southamerica-east1`) e o contato do encarregado. Por ser trabalho acadêmico, o encarregado pode ser o próprio grupo, com um e-mail de contato.

### Transferência internacional (art. 33)
O Firebase Authentication guarda dados nos servidores do Google (pode ser fora do Brasil). Isso precisa aparecer na Política de Privacidade. O Firestore foi criado em `southamerica-east1` (São Paulo).
