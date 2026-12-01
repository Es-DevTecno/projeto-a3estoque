#!/usr/bin/env python3
"""Gateway de mentirinha, só para testar o dashboard sem Firebase.

NÃO substitui o gateway Java. Ele imita apenas as rotas que o dashboard usa:
  POST /auth/login   GET /auth/me   GET /produtos   POST /produtos
com o mesmo formato de erro do gateway real: {"status": 400, "erro": "mensagem"}.

Uso manual (para ensaiar o dashboard): python3 testes/mock_gateway.py [porta]
  contas: admin@a3.com e cliente@a3.com, senha Senha1234
"""
import json
import sys
import threading
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

USUARIOS = {
    "admin@a3.com": {"senha": "Senha1234", "id": "u-admin", "nome": "Admin", "papel": "ADMIN"},
    "cliente@a3.com": {"senha": "Senha1234", "id": "u-cliente", "nome": "Cliente", "papel": "CLIENTE"},
}


class Estado:
    """Dados em memória. Os testes mexem aqui direto (falha, tokens, produtos)."""

    def __init__(self):
        self.trava = threading.Lock()
        self.reiniciar()

    def reiniciar(self):
        self.produtos = [
            {"id": "p1", "nome": "Notebook", "descricao": None, "preco": 3500.0, "quantidade": 35, "estoqueMinimo": 10},
            {"id": "p2", "nome": "Mouse", "descricao": None, "preco": 80.0, "quantidade": 80, "estoqueMinimo": 20},
            {"id": "p3", "nome": "Teclado", "descricao": None, "preco": 150.0, "quantidade": 15, "estoqueMinimo": 20},
            {"id": "p4", "nome": "Monitor", "descricao": None, "preco": 900.0, "quantidade": 55, "estoqueMinimo": 60},
            # saldo igual ao mínimo: o backend considera estoque baixo (<=)
            {"id": "p5", "nome": "Cabo HDMI", "descricao": None, "preco": 25.0, "quantidade": 10, "estoqueMinimo": 10},
        ]
        self.falha = False        # True: todas as rotas de produto respondem 503
        self.tokens = {}          # idToken -> usuário
        self.requisicoes = []     # (método, caminho), sem contar o OPTIONS


estado = Estado()


class Gateway(BaseHTTPRequestHandler):
    server_version = "MockGateway"

    def log_message(self, *args):
        pass

    # ---- utilidades ----
    def _cors(self):
        origem = self.headers.get("Origin")
        if origem:
            self.send_header("Access-Control-Allow-Origin", origem)
            self.send_header("Vary", "Origin")
            self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type")
            self.send_header("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS")
            self.send_header("Access-Control-Max-Age", "3600")

    def _enviar(self, status, corpo=None):
        dados = b"" if corpo is None else json.dumps(corpo).encode("utf-8")
        self.send_response(status)
        self._cors()
        if corpo is not None:
            self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(dados)))
        self.end_headers()
        self.wfile.write(dados)

    def _erro(self, status, mensagem):
        self._enviar(status, {"status": status, "erro": mensagem})

    def _json(self):
        tamanho = int(self.headers.get("Content-Length") or 0)
        try:
            return json.loads(self.rfile.read(tamanho) or b"{}")
        except ValueError:
            return None

    def _usuario(self):
        cabecalho = self.headers.get("Authorization", "")
        if not cabecalho.startswith("Bearer "):
            return None
        return estado.tokens.get(cabecalho[7:])

    # ---- rotas ----
    def do_OPTIONS(self):
        self._enviar(204)

    def do_GET(self):
        estado.requisicoes.append(("GET", self.path))
        if self.path == "/produtos":
            if estado.falha:
                return self._erro(503, "serviço de estoque indisponível")
            with estado.trava:
                return self._enviar(200, list(estado.produtos))
        if self.path == "/auth/me":
            usuario = self._usuario()
            if not usuario:
                return self._erro(401, "não autenticado")
            return self._enviar(200, {k: usuario[k] for k in ("id", "nome", "email", "papel")})
        self._erro(404, "rota não encontrada")

    def do_POST(self):
        estado.requisicoes.append(("POST", self.path))
        corpo = self._json()
        if corpo is None:
            return self._erro(400, "JSON inválido")

        if self.path == "/auth/login":
            email = str(corpo.get("email", "")).lower()
            conta = USUARIOS.get(email)
            if not conta or conta["senha"] != corpo.get("senha"):
                return self._erro(401, "e-mail ou senha errados")
            token = "tok-" + uuid.uuid4().hex
            estado.tokens[token] = {**conta, "email": email}
            return self._enviar(200, {"idToken": token, "refreshToken": "ref-" + uuid.uuid4().hex,
                                      "expiraEmSegundos": 3600, "usuarioId": conta["id"]})

        if self.path == "/produtos":
            usuario = self._usuario()
            if not usuario:
                return self._erro(401, "não autenticado")
            if usuario["papel"] != "ADMIN":
                return self._erro(403, "acesso restrito a administradores")
            if estado.falha:
                return self._erro(503, "serviço de estoque indisponível")
            nome = str(corpo.get("nome") or "").strip()
            preco = corpo.get("preco")
            if not nome or len(nome) > 120:
                return self._erro(400, "o nome é obrigatório (até 120 caracteres)")
            if not isinstance(preco, (int, float)) or preco < 0:
                return self._erro(400, "o preço não pode ser negativo")
            produto = {"id": "p" + uuid.uuid4().hex[:6], "nome": nome, "descricao": None, "preco": float(preco),
                       "quantidade": int(corpo.get("quantidadeInicial") or 0),
                       "estoqueMinimo": int(corpo.get("estoqueMinimo") or 0)}
            with estado.trava:
                estado.produtos.append(produto)
            return self._enviar(201, produto)

        self._erro(404, "rota não encontrada")


def iniciar(porta=0, host="127.0.0.1"):
    """Sobe o mock em outra thread e devolve (servidor, porta)."""
    servidor = ThreadingHTTPServer((host, porta), Gateway)
    threading.Thread(target=servidor.serve_forever, daemon=True).start()
    return servidor, servidor.server_address[1]


if __name__ == "__main__":
    porta_escolhida = int(sys.argv[1]) if len(sys.argv) > 1 else 8080
    servidor_manual = ThreadingHTTPServer(("127.0.0.1", porta_escolhida), Gateway)
    print(f"Gateway de MENTIRINHA em http://localhost:{porta_escolhida} (Ctrl+C para parar)")
    try:
        servidor_manual.serve_forever()
    except KeyboardInterrupt:
        pass
