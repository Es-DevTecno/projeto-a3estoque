#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

VERDE='\033[0;32m'; AMARELO='\033[1;33m'; VERMELHO='\033[0;31m'; NORMAL='\033[0m'
ok()    { echo -e "${VERDE}[OK]${NORMAL} $*"; }
aviso() { echo -e "${AMARELO}[!]${NORMAL} $*"; }
erro()  { echo -e "${VERMELHO}[ERRO]${NORMAL} $*"; FALHOU=1; }
FALHOU=0
SENHAS_NOVAS=0

ler_env() { grep -E "^$1=" .env 2>/dev/null | tail -1 | cut -d= -f2- || true; }
gravar_env() {
  if grep -qE "^$1=" .env; then sed -i "s|^$1=.*|$1=$2|" .env; else echo "$1=$2" >> .env; fi
}
senha_aleatoria() { openssl rand -hex 24 2>/dev/null || head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n'; }

echo "== 1. Arquivo .env"
if [ ! -f .env ]; then cp .env.example .env; ok ".env criado a partir do .env.example"; fi

PROJETO=$(ler_env FIREBASE_PROJECT_ID)
if [ -z "$PROJETO" ] || [ "$PROJETO" = "seu-projeto-id" ]; then
  read -rp "   ID do projeto Firebase (ex.: a3-estoque): " PROJETO
  gravar_env FIREBASE_PROJECT_ID "$PROJETO"
fi
CHAVE=$(ler_env FIREBASE_API_KEY)
if [ -z "$CHAVE" ] || [ "$CHAVE" = "sua-chave-de-api-da-web" ]; then
  read -rp "   Chave de API da Web (apiKey, comeca com AIza): " CHAVE
  gravar_env FIREBASE_API_KEY "$CHAVE"
fi
if [[ "$CHAVE" == AIza* ]]; then ok "FIREBASE_API_KEY parece certa"; else erro "FIREBASE_API_KEY deveria comecar com AIza. Confira no .env"; fi
ok "FIREBASE_PROJECT_ID=$PROJETO"

for VAR in POSTGRES_ADMIN_SENHA ESTOQUE_DB_SENHA; do
  ATUAL=$(ler_env $VAR)
  if [ -z "$ATUAL" ] || [ "$ATUAL" = "gerada-pelo-configurar" ]; then
    gravar_env $VAR "$(senha_aleatoria)"; SENHAS_NOVAS=1; ok "$VAR gerada (senha aleatoria forte)"
  fi
done
if [ -z "$(ler_env CADASTRO_ABERTO)" ]; then gravar_env CADASTRO_ABERTO false; fi
if [ -z "$(ler_env PORTA)" ]; then gravar_env PORTA 8080; fi
chmod 600 .env
ok ".env protegido (so voce le: chmod 600)"

echo "== 2. Chave do Firebase (firebase/service-account.json)"
SA=firebase/service-account.json
if [ -d "$SA" ]; then
  erro "$SA e uma pasta. Confira seu conteudo e remova-a manualmente antes de instalar o arquivo de credenciais."
  exit 1
fi
if [ ! -f "$SA" ]; then
  BAIXADO=$(ls -t "$HOME"/Downloads/"$PROJETO"-firebase-adminsdk-*.json 2>/dev/null | head -1 || true)
  if [ -n "$BAIXADO" ]; then
    read -rp "   Achei $(basename "$BAIXADO") em Downloads. Usar este? [S/n] " R
    if [ "${R:-S}" != "n" ] && [ "${R:-S}" != "N" ]; then mv "$BAIXADO" "$SA"; ok "Chave movida para $SA"; fi
  fi
fi
if [ ! -f "$SA" ]; then
  erro "Falta $SA. Firebase > engrenagem > Configuracoes do projeto > Contas de servico > Gerar nova chave privada. Depois rode ./configurar.sh de novo."
else
  if python3 - "$SA" "$PROJETO" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
assert d.get("type") == "service_account" and d.get("private_key"), "nao e chave de conta de servico"
assert d.get("project_id") == sys.argv[2], f"chave e do projeto {d.get('project_id')}, .env diz {sys.argv[2]}"
PY
  then ok "Chave valida e do projeto $PROJETO"; else erro "Problema na chave $SA (veja a mensagem acima)"; fi
  if [ "$(id -u)" = "1000" ]; then chmod 600 "$SA"; else chmod 644 "$SA"; fi
fi

echo "== 3. Git (nada secreto pode ir pro GitHub)"
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  for F in .env "$SA"; do
    if git ls-files --error-unmatch "$F" >/dev/null 2>&1; then
      git rm --cached -q "$F"; aviso "$F estava no git: removido do controle (o arquivo continua no seu PC). TROQUE essa chave no Firebase."
    fi
  done
  ok ".env e service-account.json fora do git"
fi

echo "== 4. Docker"
if docker info >/dev/null 2>&1; then
  ok "Docker rodando"
  if [ "$SENHAS_NOVAS" = 1 ] && docker volume ls -q | grep -q "_pgdata$"; then
    aviso "As senhas do banco sao novas, mas existe um banco antigo. Fazer 'docker compose down -v' apaga PERMANENTEMENTE o banco; exporte um backup antes ou confirme que pode perder os dados."
  fi
else
  erro "Docker nao respondeu. Ligue com: sudo systemctl start docker  (se der permissao negada: sudo usermod -aG docker $USER e reinicie a sessao)"
fi

echo
if [ "$FALHOU" = 0 ]; then
  ok "Tudo certo! Agora rode:  docker compose up -d --build   e abra http://localhost:$(ler_env PORTA)"
else
  erro "Corrija os itens em vermelho e rode ./configurar.sh de novo."
  exit 1
fi
