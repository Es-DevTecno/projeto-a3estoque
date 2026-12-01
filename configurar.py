#!/usr/bin/env python3
"""Deixa o projeto pronto para rodar com Docker, em um comando:

    python configurar.py          (no Windows, se não funcionar: py configurar.py)

O que ele faz, depois que você baixou as 3 chaves do Firebase:
  1. procura as chaves (.json) em ./chaves, ~/chaves-a3 e ~/Downloads e descobre qual é de qual projeto
     lendo o "project_id" de dentro do arquivo (assim o id real do projeto nunca fica errado no .env);
  2. coloca cada uma em ./chaves com o nome certo (a3-auth-key.json, a3-estoque-key.json, a3-pedidos-key.json);
  3. gera o TOKEN_INTERNO e cria o arquivo .env (pergunta só a chave Web do Firebase e o seu e-mail de ADMIN);
  4. confere o Docker e, se você quiser, sobe tudo: docker compose up --build.

Só usa a biblioteca padrão do Python 3. Nada daqui vai para o GitHub (.env e chaves/ estão no .gitignore)
e nenhuma chave nem segredo é impresso na tela.
"""
import argparse
import json
import re
import secrets
import shutil
import subprocess
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent
PASTA_CHAVES = RAIZ / "chaves"
ARQUIVO_ENV = RAIZ / ".env"
MODELO_ENV = RAIZ / ".env.exemplo"

# palavra que aparece no id do projeto -> (nome do arquivo em ./chaves, variável do .env)
PROJETOS = {
    "auth": ("a3-auth-key.json", "AUTH_PROJECT_ID"),
    "estoque": ("a3-estoque-key.json", "ESTOQUE_PROJECT_ID"),
    "pedido": ("a3-pedidos-key.json", "PEDIDOS_PROJECT_ID"),
}
LIMITE_TAMANHO_CHAVE = 20_000  # uma chave de serviço tem uns 2 KB; ignora JSON grande


def ler_chave(caminho):
    """Devolve o JSON se for mesmo uma chave de serviço do Firebase; senão, None."""
    try:
        if caminho.stat().st_size > LIMITE_TAMANHO_CHAVE:
            return None
        dados = json.loads(caminho.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    if isinstance(dados, dict) and dados.get("type") == "service_account" and dados.get("project_id") and dados.get("private_key"):
        return dados
    return None


def qual_projeto(project_id):
    achados = [nome for nome in PROJETOS if nome in project_id.lower()]
    return achados[0] if len(achados) == 1 else None


def pastas_de_busca(extras):
    casa = Path.home()
    pastas = [PASTA_CHAVES, casa / "chaves-a3", casa / "Downloads", casa / "Transferências", casa / "Descargas"]
    return [Path(p).expanduser() for p in extras] + pastas


def achar_chaves(extras):
    """-> ({nome: (caminho, project_id)}, [avisos])"""
    escolhidas, avisos = {}, []
    candidatos = []
    for pasta in pastas_de_busca(extras):
        if pasta.is_dir():
            candidatos += [c for c in pasta.glob("*.json") if c.is_file()]
    for caminho in sorted(set(candidatos), key=lambda c: c.stat().st_mtime, reverse=True):  # mais nova primeiro
        dados = ler_chave(caminho)
        if not dados:
            continue
        nome = qual_projeto(dados["project_id"])
        if nome is None:
            avisos.append(f'A chave "{caminho.name}" é do projeto "{dados["project_id"]}", que não tem auth, estoque ou pedido no nome. Ignorei.')
        elif nome in escolhidas:
            if escolhidas[nome][1] != dados["project_id"]:
                avisos.append(f'Achei mais de uma chave para "{nome}" ({escolhidas[nome][1]} e {dados["project_id"]}). Usei a mais nova.')
        else:
            escolhidas[nome] = (caminho, dados["project_id"])
    return escolhidas, avisos


def instalar_chaves(escolhidas):
    PASTA_CHAVES.mkdir(exist_ok=True)
    for nome, (origem, _) in escolhidas.items():
        destino = PASTA_CHAVES / PROJETOS[nome][0]
        if origem.resolve() == destino.resolve():
            continue
        shutil.move(str(origem), str(destino))     # move (não copia): não sobra chave solta em Downloads
        try:
            destino.chmod(0o600)
        except OSError:
            pass


def ler_env(caminho):
    valores = {}
    if caminho.exists():
        for linha in caminho.read_text(encoding="utf-8").splitlines():
            if "=" in linha and not linha.lstrip().startswith("#"):
                chave, _, valor = linha.partition("=")
                valores[chave.strip()] = valor.strip()
    return valores


def escrever_env(valores):
    """Usa o .env.exemplo como molde (mantém os comentários) e troca só os valores."""
    molde = MODELO_ENV.read_text(encoding="utf-8").splitlines()
    pendentes = dict(valores)
    saida = []
    for linha in molde:
        if "=" in linha and not linha.lstrip().startswith("#"):
            chave = linha.partition("=")[0].strip()
            if chave in pendentes:
                saida.append(f"{chave}={pendentes.pop(chave)}")
                continue
        saida.append(linha)
    saida += [f"{k}={v}" for k, v in pendentes.items()]
    ARQUIVO_ENV.write_text("\n".join(saida) + "\n", encoding="utf-8")
    try:
        ARQUIVO_ENV.chmod(0o600)
    except OSError:
        pass


def perguntar(texto, padrao="", obrigatorio=True):
    sufixo = f" [{padrao}]" if padrao else ""
    while True:
        if not sys.stdin.isatty():
            raise SystemExit(f"Falta informar: {texto}. Rode no terminal ou use as opções (veja --help).")
        resposta = input(f"{texto}{sufixo}: ").strip() or padrao
        if resposta or not obrigatorio:
            return resposta


def docker_pronto():
    if not shutil.which("docker"):
        return "O Docker não está instalado. Instale o Docker Desktop (https://www.docker.com/products/docker-desktop) e abra ele."
    try:
        if subprocess.run(["docker", "compose", "version"], capture_output=True, timeout=30).returncode != 0:
            return 'O comando "docker compose" não funciona. Atualize o Docker Desktop.'
        if subprocess.run(["docker", "info"], capture_output=True, timeout=60).returncode != 0:
            return "O Docker está instalado mas desligado. Abra o Docker Desktop, espere ele ficar verde e rode de novo."
    except (OSError, subprocess.TimeoutExpired):
        return "Não consegui falar com o Docker. Abra o Docker Desktop e rode de novo."
    return None


def main():
    ap = argparse.ArgumentParser(description="Prepara chaves e .env e sobe o projeto com Docker.")
    ap.add_argument("--chaves-de", action="append", default=[], metavar="PASTA", help="pasta extra onde procurar as chaves .json")
    ap.add_argument("--api-key", help="chave de API da Web do projeto a3-auth (Configurações do projeto > Geral)")
    ap.add_argument("--email", help="e-mail que vira ADMIN ao criar a conta (vários: separe por vírgula)")
    ap.add_argument("--subir", action="store_true", help="sobe com docker compose up --build sem perguntar")
    ap.add_argument("--sem-subir", action="store_true", help="só configura, não pergunta se quer subir")
    args = ap.parse_args()

    print("== 1. Chaves do Firebase ==")
    escolhidas, avisos = achar_chaves(args.chaves_de)
    for aviso in avisos:
        print(f"  aviso: {aviso}")
    faltando = [n for n in PROJETOS if n not in escolhidas]
    if faltando:
        for n in faltando:
            print(f"  FALTA a chave do projeto de {n} (o id do projeto precisa ter \"{n}\" no nome).")
        print("\nBaixe em cada projeto: Configurações do projeto > Contas de serviço > Gerar nova chave privada.")
        print("Pode deixar na pasta Downloads. Depois rode este comando de novo.")
        raise SystemExit(1)
    for nome, (caminho, pid) in escolhidas.items():
        print(f"  ok  {nome:8} -> projeto {pid}")
    instalar_chaves(escolhidas)
    print(f"  chaves guardadas em {PASTA_CHAVES.name}/ (essa pasta não vai para o GitHub)")

    print("\n== 2. Arquivo .env ==")
    atual = ler_env(ARQUIVO_ENV)
    api_key = args.api_key or perguntar(
        "Chave de API da Web (Firebase > a3-auth > Configurações do projeto > Geral > Chave de API da Web)",
        atual.get("FIREBASE_API_KEY", ""))
    if not re.fullmatch(r"AIza[0-9A-Za-z_\-]{35}", api_key):
        print('  aviso: essa chave não parece uma chave Web do Firebase (costuma começar com "AIza" e ter 39 caracteres).')
    email = args.email or perguntar("Seu e-mail, que vira ADMIN ao criar a conta", atual.get("ADMIN_EMAILS", "").replace("seu-email@exemplo.com", ""))
    if "@" not in email:
        raise SystemExit("Esse e-mail não parece certo.")
    token = atual.get("TOKEN_INTERNO", "")
    if len(token) < 32 or token.startswith("troque-isto"):
        token = secrets.token_hex(32)
    valores = {
        "TOKEN_INTERNO": token,
        "FIREBASE_API_KEY": api_key,
        "ADMIN_EMAILS": email,
        **{var: escolhidas[n][1] for n, (_, var) in PROJETOS.items()},
    }
    escrever_env(valores)
    print("  .env criado (TOKEN_INTERNO gerado, ids dos projetos lidos das chaves).")

    print("\n== 3. Docker ==")
    problema = docker_pronto()
    if problema:
        print(f"  {problema}")
        print("\nQuando o Docker estiver aberto, suba com:  docker compose up --build")
        raise SystemExit(1)
    print("  ok  Docker funcionando.")

    print("\nTudo pronto. Depois que subir:")
    print("  1. Abra http://localhost:5500 > Criar conta, com o e-mail de ADMIN que você informou.")
    print("  2. Menu Estoque > Cadastrar produtos de exemplo (ou + Novo produto).")
    subir = args.subir or (not args.sem_subir and perguntar("\nSubir agora com Docker? (s/n)", "s").lower().startswith("s"))
    if subir:
        print("\nSubindo (a primeira vez demora alguns minutos; Ctrl+C para parar)...\n")
        sys.exit(subprocess.call(["docker", "compose", "up", "--build"], cwd=RAIZ))
    print("\nPara subir quando quiser:  docker compose up --build")


if __name__ == "__main__":
    main()
