#!/bin/bash
# Cadastra os produtos de exemplo no banco, pela API (como o ADMIN). Pode rodar de novo: pula quem já existe.
# Precisa de: curl e jq, e do gateway no ar. Quem for ADMIN é quem está em ADMIN_EMAILS.
#
#   EMAIL=seu-email@exemplo.com SENHA='SuaSenha123' bash testes/popular-produtos.sh
#   (GATEWAY=http://localhost:8080 é o padrão)
set -u
G=${GATEWAY:-http://localhost:8080}
JSON='Content-Type: application/json'

if [ -z "${EMAIL:-}" ] || [ -z "${SENHA:-}" ]; then
  echo "Informe EMAIL e SENHA do ADMIN. Exemplo:"
  echo "  EMAIL=seu-email@exemplo.com SENHA='SuaSenha123' bash testes/popular-produtos.sh"
  exit 1
fi
command -v jq > /dev/null || { echo "Instale o jq (https://jqlang.github.io/jq/) e tente de novo."; exit 1; }

RESP=$(curl -s -X POST "$G/auth/login" -H "$JSON" -d "$(jq -n --arg e "$EMAIL" --arg s "$SENHA" '{email:$e,senha:$s}')")
TOKEN=$(echo "$RESP" | jq -r '.idToken // empty')
if [ -z "$TOKEN" ]; then
  echo "Login recusado: $(echo "$RESP" | jq -r '.erro // "não consegui falar com o gateway em '"$G"'"')"
  exit 1
fi
if [ "$(curl -s "$G/auth/me" -H "Authorization: Bearer $TOKEN" | jq -r .papel)" != "ADMIN" ]; then
  echo "Essa conta não é ADMIN. Confira se o e-mail está em ADMIN_EMAILS antes de criar a conta."
  exit 1
fi

# mesmos produtos do botão "Cadastrar produtos de exemplo" do front (frontend/js/exemplos.js)
EXEMPLOS='[
  {"nome":"Notebook 15\"","descricao":"Intel Core i5, 16 GB de RAM, SSD de 512 GB.","preco":3499.9,"quantidadeInicial":12,"estoqueMinimo":5},
  {"nome":"Mouse sem fio","descricao":"Conexão USB, bateria de até 12 meses.","preco":89.9,"quantidadeInicial":40,"estoqueMinimo":10},
  {"nome":"Teclado mecânico","descricao":"Layout ABNT2, switch azul, retroiluminado.","preco":249.9,"quantidadeInicial":8,"estoqueMinimo":10},
  {"nome":"Monitor 24\" Full HD","descricao":"Painel IPS, 75 Hz, entradas HDMI e VGA.","preco":899,"quantidadeInicial":15,"estoqueMinimo":5},
  {"nome":"Headset USB","descricao":"Microfone com cancelamento de ruído.","preco":199.9,"quantidadeInicial":25,"estoqueMinimo":5},
  {"nome":"Cabo HDMI 2 m","descricao":"HDMI 2.0, suporta 4K.","preco":29.9,"quantidadeInicial":5,"estoqueMinimo":5}
]'

EXISTENTES=$(curl -s "$G/produtos" | jq -r '.[].nome' | tr '[:upper:]' '[:lower:]')
CRIADOS=0; PULADOS=0; FALHAS=0
while IFS= read -r produto; do
  nome=$(echo "$produto" | jq -r .nome)
  if echo "$EXISTENTES" | grep -Fxq "$(echo "$nome" | tr '[:upper:]' '[:lower:]')"; then
    echo "  pulado   $nome (já existe)"; PULADOS=$((PULADOS+1)); continue
  fi
  codigo=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$G/produtos" -H "Authorization: Bearer $TOKEN" -H "$JSON" -d "$produto")
  if [ "$codigo" == "201" ]; then echo "  criado   $nome"; CRIADOS=$((CRIADOS+1))
  else echo "  FALHOU   $nome (HTTP $codigo)"; FALHAS=$((FALHAS+1)); fi
done < <(echo "$EXEMPLOS" | jq -c '.[]')

echo "Pronto: $CRIADOS criados, $PULADOS já existiam, $FALHAS falhas."
[ "$FALHAS" -eq 0 ]
