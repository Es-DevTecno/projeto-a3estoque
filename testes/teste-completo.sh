#!/bin/bash
# Teste de ponta a ponta: tudo passa pelo gateway (porta 8080), como o front vai fazer.
# Precisa de: curl e jq. Os serviços e o emulador do Firebase precisam estar rodando.
G=${GATEWAY:-http://localhost:8080}
OK=0; FALHA=0
JSON='Content-Type: application/json'

# Contas do teste: nenhum e-mail de conta nem senha fica escrito no código.
# ADMIN_EMAIL: um e-mail só de teste que esteja em ADMIN_EMAILS nos serviços (a conta nasce ADMIN).
# SENHA_TESTE: opcional. Sem ela, a senha é sorteada a cada execução. Se a conta ADMIN já existir, passe a senha dela.
: "${ADMIN_EMAIL:?Defina ADMIN_EMAIL com um e-mail que esteja em ADMIN_EMAILS}"
ID=$(date +%s)
ANA_EMAIL="ana-$ID@teste.invalid"
BIA_EMAIL="bia-$ID@teste.invalid"
SENHA=${SENHA_TESTE:-"Aa1-$(head -c 12 /dev/urandom | od -An -tx1 | tr -d ' \n')"}

confere() { # confere <descricao> <esperado> <obtido>
  if [ "$2" == "$3" ]; then echo "  OK    $1"; OK=$((OK+1)); else echo "  FALHA $1 (esperado $2, veio $3)"; FALHA=$((FALHA+1)); fi
}
status() { curl -s -o /dev/null -w "%{http_code}" "$@"; }

# limpa os dados do emulador (só funciona no emulador!)
if [ "$LIMPAR_EMULADOR" == "sim" ]; then
  for p in a3-auth a3-estoque a3-pedidos; do curl -s -X DELETE "http://localhost:8089/emulator/v1/projects/$p/databases/(default)/documents" > /dev/null; done
  curl -s -X DELETE http://localhost:9099/emulator/v1/projects/a3-auth/accounts > /dev/null
fi

echo "== 1. Cadastro e login =="
confere "cadastro sem aceitar termos é recusado" 400 $(status -X POST $G/auth/cadastro -H "$JSON" -d '{"nome":"X","email":"nao-criado@teste.invalid","senha":"'"$SENHA"'","aceiteTermos":false}')
confere "senha fraca é recusada" 400 $(status -X POST $G/auth/cadastro -H "$JSON" -d '{"nome":"X","email":"nao-criado@teste.invalid","senha":"123","aceiteTermos":true}')
confere "cadastro do admin" 201 $(status -X POST $G/auth/cadastro -H "$JSON" -d '{"nome":"Admin","email":"'"$ADMIN_EMAIL"'","senha":"'"$SENHA"'","aceiteTermos":true}')
confere "cadastro da Ana" 201 $(status -X POST $G/auth/cadastro -H "$JSON" -d '{"nome":"Ana","email":"'"$ANA_EMAIL"'","senha":"'"$SENHA"'","aceiteTermos":true,"aceiteMarketing":true}')
confere "cadastro da Bia" 201 $(status -X POST $G/auth/cadastro -H "$JSON" -d '{"nome":"Bia","email":"'"$BIA_EMAIL"'","senha":"'"$SENHA"'","aceiteTermos":true}')
confere "e-mail repetido é recusado" 409 $(status -X POST $G/auth/cadastro -H "$JSON" -d '{"nome":"Ana","email":"'"$ANA_EMAIL"'","senha":"'"$SENHA"'","aceiteTermos":true}')
confere "senha errada dá 401" 401 $(status -X POST $G/auth/login -H "$JSON" -d '{"email":"'"$ANA_EMAIL"'","senha":"errada123"}')

login() { curl -s -X POST $G/auth/login -H "$JSON" -d "{\"email\":\"$1\",\"senha\":\"$SENHA\"}" | jq -r .idToken; }
ADMIN=$(login "$ADMIN_EMAIL"); ANA=$(login "$ANA_EMAIL"); BIA=$(login "$BIA_EMAIL")
confere "login devolve token" true $([ ${#ANA} -gt 100 ] && echo true || echo false)
confere "GET /auth/me com token" "$ANA_EMAIL" "$(curl -s $G/auth/me -H "Authorization: Bearer $ANA" | jq -r .email)"

echo "== 2. Segurança =="
confere "sem token não acessa pedidos" 401 $(status $G/pedidos)
confere "token falso é recusado" 401 $(status $G/pedidos -H "Authorization: Bearer abc.def.ghi")
confere "rota /interno bloqueada no gateway" 404 $(status -X POST $G/interno/reservas -H "$JSON" -d '{}')
confere "cliente não cria produto" 403 $(status -X POST $G/produtos -H "Authorization: Bearer $ANA" -H "$JSON" -d '{"nome":"Hack","preco":1}')
confere "header X-User-Role: ADMIN falso não funciona" 403 $(status -X POST $G/produtos -H "Authorization: Bearer $ANA" -H "X-User-Role: ADMIN" -H "$JSON" -d '{"nome":"Hack","preco":1}')
confere "chamar serviço direto, sem gateway, é bloqueado" 403 $(status ${ESTOQUE_DIRETO:-http://localhost:8082}/produtos)
confere "id com ../ é recusado" 404 $(status "$G/pedidos/..%2F..%2Fx" -H "Authorization: Bearer $ANA")

echo "== 3. Produtos (admin) =="
P=$(curl -s -X POST $G/produtos -H "Authorization: Bearer $ADMIN" -H "$JSON" -d '{"nome":"Notebook","preco":3500.00,"quantidadeInicial":1,"estoqueMinimo":0}' | jq -r .id)
confere "admin cria produto com 1 unidade" true $([ ${#P} -gt 5 ] && echo true || echo false)
confere "catálogo é público" 200 $(status $G/produtos)

echo "== 4. CONCORRÊNCIA: Ana e Bia compram a última unidade ao mesmo tempo =="
curl -s -o /workspace/tools/logs/t_r1 -w "%{http_code}" -X POST $G/pedidos -H "Authorization: Bearer $ANA" -H "$JSON" -d "{\"itens\":[{\"produtoId\":\"$P\",\"quantidade\":1}]}" > /workspace/tools/logs/t_s1 &
curl -s -o /workspace/tools/logs/t_r2 -w "%{http_code}" -X POST $G/pedidos -H "Authorization: Bearer $BIA" -H "$JSON" -d "{\"itens\":[{\"produtoId\":\"$P\",\"quantidade\":1}]}" > /workspace/tools/logs/t_s2 &
wait
echo "  Ana recebeu $(cat /workspace/tools/logs/t_s1): $(jq -c '{status, erro}' /workspace/tools/logs/t_r1)"
echo "  Bia recebeu $(cat /workspace/tools/logs/t_s2): $(jq -c '{status, erro}' /workspace/tools/logs/t_r2)"
confere "um pedido 201 e outro 409" "201 409" "$(echo $(cat /workspace/tools/logs/t_s1) $(cat /workspace/tools/logs/t_s2) | tr ' ' '\n' | sort | tr '\n' ' ' | xargs)"
confere "estoque terminou em 0 (nunca negativo)" 0 $(curl -s $G/produtos/$P | jq .quantidade)

echo "== 5. CONCORRÊNCIA pesada: 20 pedidos ao mesmo tempo para 5 unidades =="
P2=$(curl -s -X POST $G/produtos -H "Authorization: Bearer $ADMIN" -H "$JSON" -d '{"nome":"Mouse","preco":99.90,"quantidadeInicial":5,"estoqueMinimo":1}' | jq -r .id)
rm -f /workspace/tools/logs/t_c_*
for i in $(seq 1 20); do
  T=$ANA; [ $((i % 2)) -eq 0 ] && T=$BIA
  curl -s -o /dev/null -w "%{http_code}\n" -X POST $G/pedidos -H "Authorization: Bearer $T" -H "$JSON" -d "{\"itens\":[{\"produtoId\":\"$P2\",\"quantidade\":1}]}" > /workspace/tools/logs/t_c_$i &
done
wait
SUCESSO=$(cat /workspace/tools/logs/t_c_* | grep -c 201); RECUSADO=$(cat /workspace/tools/logs/t_c_* | grep -c 409)
echo "  201 (confirmados): $SUCESSO | 409 (sem estoque): $RECUSADO"
echo "  esperando o worker terminar compensações (se algum pedido deu timeout)..."; sleep 8
FINAL=$(curl -s $G/produtos/$P2 | jq .quantidade)
confere "exatamente 5 confirmados e estoque zerado (nem a mais, nem a menos)" "5 0" "$SUCESSO $FINAL"
confere "estoque nunca fica negativo" true $([ $FINAL -ge 0 ] && echo true || echo false)

echo "== 6. Pedidos e IDOR =="
DONO=$ANA; OUTRO=$BIA
LISTA=$(curl -s $G/pedidos -H "Authorization: Bearer $DONO" | jq -r '.[] | select(.status=="CONFIRMADO" and .itens[0].nome=="Mouse") | .id' | head -1)
if [ -z "$LISTA" ]; then  # se a Ana não conseguiu nenhum Mouse, usa a Bia
  DONO=$BIA; OUTRO=$ANA
  LISTA=$(curl -s $G/pedidos -H "Authorization: Bearer $DONO" | jq -r '.[] | select(.status=="CONFIRMADO" and .itens[0].nome=="Mouse") | .id' | head -1)
fi
confere "outro cliente não vê o pedido (404)" 404 $(status $G/pedidos/$LISTA -H "Authorization: Bearer $OUTRO")
confere "dono vê o próprio pedido" 200 $(status $G/pedidos/$LISTA -H "Authorization: Bearer $DONO")
confere "preço vem do servidor" 99.9 $(curl -s $G/pedidos/$LISTA -H "Authorization: Bearer $DONO" | jq '.itens[0].precoUnitario')

echo "== 7. MENSAGERIA: cancelar pedido devolve o estoque (pelo worker) =="
confere "cancelamento" CANCELADO $(curl -s -X POST $G/pedidos/$LISTA/cancelar -H "Authorization: Bearer $DONO" | jq -r .status)
echo "  esperando o worker processar o evento PEDIDO_CANCELADO..."
for i in $(seq 1 15); do Q=$(curl -s $G/produtos/$P2 | jq .quantidade); [ "$Q" == "$((FINAL+1))" ] && break; sleep 1; done
confere "estoque voltou 1 unidade" $((FINAL+1)) $Q
confere "cancelar de novo é recusado" 422 $(status -X POST $G/pedidos/$LISTA/cancelar -H "Authorization: Bearer $DONO")

echo "== 8. LGPD =="
confere "meus dados (acesso/portabilidade)" "2026-11" "$(curl -s $G/auth/me/dados -H "Authorization: Bearer $ANA" | jq -r .versaoTermos)"
confere "revogar marketing" false $(curl -s -X PUT $G/auth/me/consentimentos -H "Authorization: Bearer $ANA" -H "$JSON" -d '{"aceiteMarketing":false}' | jq .aceitaMarketing)
confere "corrigir nome" "Ana Souza" "$(curl -s -X PATCH $G/auth/me -H "Authorization: Bearer $ANA" -H "$JSON" -d '{"nome":"Ana Souza"}' | jq -r .nome)"
confere "excluir conta da Bia" 204 $(status -X DELETE $G/auth/me -H "Authorization: Bearer $BIA")
confere "Bia não consegue mais logar" 401 $(status -X POST $G/auth/login -H "$JSON" -d '{"email":"'"$BIA_EMAIL"'","senha":"'"$SENHA"'"}')
echo "  esperando o worker anonimizar os pedidos da Bia..."
sleep 6
ANON=$(curl -s "$G/pedidos?todos=true" -H "Authorization: Bearer $ADMIN" | jq '[.[]] | length')
confere "admin ainda vê todos os pedidos (guardados por obrigação legal)" true $([ "$ANON" -ge 20 ] && echo true || echo false)

echo ""
echo "RESULTADO: $OK OK, $FALHA FALHA"
[ $FALHA -eq 0 ]
