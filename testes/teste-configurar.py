#!/usr/bin/env python3
"""Testa o configurar.py numa pasta de mentirinha, com chaves falsas (nada de Firebase, nada de Docker).
    python3 testes/teste-configurar.py
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
total, falhas = 0, []


def verificar(descricao, condicao, detalhe=""):
    global total
    total += 1
    print(("  ok   " if condicao else "  FALHA ") + descricao + ("" if condicao else f"  {detalhe}"))
    if not condicao:
        falhas.append(descricao)


def chave_falsa(pasta, project_id, arquivo):
    (pasta / arquivo).write_text(json.dumps({
        "type": "service_account", "project_id": project_id, "private_key_id": "x",
        "private_key": "-----BEGIN PRIVATE KEY-----\nSEGREDO-FALSO\n-----END PRIVATE KEY-----\n"}), encoding="utf-8")


def rodar(proj, casa, *args):
    ambiente = dict(os.environ, HOME=str(casa), USERPROFILE=str(casa))
    return subprocess.run([sys.executable, "-I", str(proj / "configurar.py"), *args], cwd=proj, env=ambiente,
                          capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=60)


def ler_env(proj):
    return dict(l.split("=", 1) for l in (proj / ".env").read_text(encoding="utf-8").splitlines() if "=" in l and not l.startswith("#"))


def main():
    API = "AIzaSyA1234567890abcdefghijklmnopqrstuv"
    base = Path(tempfile.mkdtemp(prefix="a3-configurar-"))
    try:
        proj, casa = base / "proj", base / "casa"
        (casa / "Downloads").mkdir(parents=True)
        proj.mkdir()
        for nome in ("configurar.py", ".env.exemplo"):
            shutil.copy(RAIZ / nome, proj / nome)
        dl = casa / "Downloads"

        print("1. Falta chave")
        chave_falsa(dl, "a3-auth-1a2b3", "a3-auth-1a2b3-firebase-adminsdk-aaaaa-1.json")
        r = rodar(proj, casa, "--api-key", API, "--email", "eu@exemplo.com", "--sem-subir")
        verificar("sem as 3 chaves ele para e diz qual falta", r.returncode == 1 and "estoque" in r.stdout and "pedido" in r.stdout, r.stdout)
        verificar("e não cria o .env", not (proj / ".env").exists())

        print("2. Tudo certo")
        chave_falsa(dl, "a3-estoque-9z", "a3-estoque-9z-firebase-adminsdk-bbbbb-2.json")
        chave_falsa(dl, "a3-pedidos-7q", "a3-pedidos-7q-firebase-adminsdk-ccccc-3.json")
        chave_falsa(dl, "outro-projeto", "outro-projeto-firebase-adminsdk-ddddd-4.json")
        (dl / "package.json").write_text('{"x": 1}', encoding="utf-8")
        r = rodar(proj, casa, "--api-key", API, "--email", "eu@exemplo.com", "--sem-subir")
        saida = r.stdout + r.stderr
        # termina em erro 1 só se o Docker não estiver aberto; nos dois casos o .env já foi criado
        verificar("cria o .env", (proj / ".env").exists(), saida)
        env = ler_env(proj)
        verificar("os ids reais dos projetos vêm de dentro das chaves",
                  (env["AUTH_PROJECT_ID"], env["ESTOQUE_PROJECT_ID"], env["PEDIDOS_PROJECT_ID"]) == ("a3-auth-1a2b3", "a3-estoque-9z", "a3-pedidos-7q"), str(env))
        verificar("TOKEN_INTERNO tem 64 caracteres hexadecimais", re.fullmatch(r"[0-9a-f]{64}", env["TOKEN_INTERNO"]) is not None)
        verificar("ADMIN_EMAILS e a chave Web ficam no .env", env["ADMIN_EMAILS"] == "eu@exemplo.com" and env["FIREBASE_API_KEY"] == API)
        verificar("o CORS do exemplo é mantido", "5500" in env["CORS_ORIGENS"])
        verificar("as 3 chaves vão para chaves/ com o nome certo",
                  sorted(p.name for p in (proj / "chaves").iterdir()) == ["a3-auth-key.json", "a3-estoque-key.json", "a3-pedidos-key.json"])
        verificar("as chaves saem da pasta Downloads (não sobra cópia solta)", not list(dl.glob("a3-*-firebase-adminsdk-*")))
        verificar("chave de outro projeto e JSON qualquer ficam quietos no lugar", (dl / "outro-projeto-firebase-adminsdk-ddddd-4.json").exists() and (dl / "package.json").exists())
        verificar("avisa da chave que não é de nenhum dos 3", "outro-projeto" in saida)
        verificar("não imprime segredo nenhum", "SEGREDO-FALSO" not in saida and env["TOKEN_INTERNO"] not in saida)

        print("3. Rodar de novo")
        r = rodar(proj, casa, "--api-key", API, "--email", "eu@exemplo.com", "--sem-subir")
        verificar("mantém o mesmo TOKEN_INTERNO", ler_env(proj)["TOKEN_INTERNO"] == env["TOKEN_INTERNO"])
        verificar("acha as chaves que já estão em chaves/", r.returncode in (0, 1) and "FALTA" not in r.stdout, r.stdout)

        print("4. Sem terminal e sem opções")
        (proj / ".env").unlink()
        r = rodar(proj, casa, "--sem-subir")
        verificar("pede para informar em vez de travar", r.returncode != 0 and "Falta informar" in (r.stdout + r.stderr))
    finally:
        shutil.rmtree(base, ignore_errors=True)

    print()
    if falhas:
        print(f"{len(falhas)} de {total} verificações falharam:")
        for f in falhas:
            print(f"  - {f}")
        sys.exit(1)
    print(f"Tudo certo: {total} verificações do configurar.py passaram.")


if __name__ == "__main__":
    main()
