#!/usr/bin/env python3
"""Gateway de mentirinha, só para testar o front sem Firebase.

NÃO substitui o gateway Java. Ele imita, em memória, as rotas do gateway real
(auth, produtos e pedidos) com o mesmo formato de erro: {"status": 400, "erro": "mensagem"}.
As regras copiam as do backend (tamanhos, 409 sem estoque, 422 produto inexistente,
cancelamento que devolve o estoque um pouco depois, como o worker faz).

Uso manual (para ensaiar o front sem nuvem): python3 testes/mock_gateway.py [porta]
  contas: admin@a3.com (ADMIN) e cliente@a3.com (CLIENTE), senha Senha1234
"""
import json
import re
import sys
import threading
import time
import uuid
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs

ADMIN_EMAILS = {"admin@a3.com"}
ID_VALIDO = re.compile(r"^[A-Za-z0-9_-]{1,64}$")


def agora_iso():
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def agora_firestore():
    return {"seconds": int(time.time()), "nanos": 0}


class Estado:
    """Dados em memória. Os testes mexem aqui direto (falhas, tokens, produtos)."""

    def __init__(self):
        self.trava = threading.RLock()
        self.reiniciar()

    @staticmethod
    def novo_usuario(uid, nome, email, senha, papel, marketing=False):
        return {"id": uid, "nome": nome, "email": email, "senha": senha, "papel": papel,
                "criadoEm": agora_firestore(), "versaoTermos": "1.0", "termosAceitosEm": agora_iso(),
                "aceitaMarketing": marketing, "marketingAtualizadoEm": None}

    def reiniciar(self):
        with self.trava:
            self.usuarios = {
                "admin@a3.com": self.novo_usuario("u-admin", "Admin", "admin@a3.com", "Senha1234", "ADMIN"),
                "cliente@a3.com": self.novo_usuario("u-cliente", "Cliente", "cliente@a3.com", "Senha1234", "CLIENTE"),
            }
            self.produtos = [
                {"id": "p1", "nome": "Notebook", "descricao": None, "preco": 3500.0, "quantidade": 35, "estoqueMinimo": 10},
                {"id": "p2", "nome": "Mouse", "descricao": None, "preco": 80.0, "quantidade": 80, "estoqueMinimo": 20},
                {"id": "p3", "nome": "Teclado", "descricao": None, "preco": 150.0, "quantidade": 15, "estoqueMinimo": 20},
                {"id": "p4", "nome": "Monitor", "descricao": None, "preco": 900.0, "quantidade": 55, "estoqueMinimo": 60},
                # saldo igual ao mínimo: o backend considera estoque baixo (<=)
                {"id": "p5", "nome": "Cabo HDMI", "descricao": None, "preco": 25.0, "quantidade": 10, "estoqueMinimo": 10},
            ]
            self.pedidos = []
            self.movimentacoes = []
            self.tokens = {}           # idToken -> e-mail
            self.refresh = {}          # refreshToken -> e-mail
            self.requisicoes = []      # (método, caminho com query), sem contar o OPTIONS
            self.falha = False         # True: GET/POST de produtos respondem 503
            self.falha_pedidos = False  # True: POST /pedidos responde 503
            self.atraso_estorno = 1.0  # segundos até o "worker" devolver o estoque
            self.atraso_resposta = 0.0  # segundos de espera antes de responder qualquer rota

    def produto(self, produto_id):
        return next((p for p in self.produtos if p["id"] == produto_id and p.get("ativo", True)), None)

    def registrar(self, produto_id, tipo, quantidade, saldo, pedido_id=None, usuario_id=None):
        self.movimentacoes.append({"produtoId": produto_id, "tipo": tipo, "quantidade": quantidade,
                                   "saldoDepois": saldo, "pedidoId": pedido_id, "usuarioId": usuario_id,
                                   "data": agora_firestore()})


estado = Estado()


def publico(p):
    return {k: p[k] for k in ("id", "nome", "descricao", "preco", "quantidade", "estoqueMinimo")}


def eh_numero(x):
    return isinstance(x, (int, float)) and not isinstance(x, bool)


class Gateway(BaseHTTPRequestHandler):
    server_version = "MockGateway"

    def log_message(self, *args):
        pass

    # ---------------------------------------------------------------- utilidades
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
            corpo = json.loads(self.rfile.read(tamanho) or b"{}")
        except ValueError:
            return None
        return corpo if isinstance(corpo, dict) else None

    def _usuario(self):
        cabecalho = self.headers.get("Authorization", "")
        if not cabecalho.startswith("Bearer "):
            return None
        email = estado.tokens.get(cabecalho[7:])
        return estado.usuarios.get(email) if email else None

    def _exigir_usuario(self):
        usuario = self._usuario()
        if not usuario:
            self._erro(401, "não autenticado")
        return usuario

    def _exigir_admin(self):
        usuario = self._exigir_usuario()
        if usuario and usuario["papel"] != "ADMIN":
            self._erro(403, "acesso restrito a administradores")
            return None
        return usuario

    @staticmethod
    def _sessao(email):
        conta = estado.usuarios[email]
        token = "tok-" + uuid.uuid4().hex
        estado.tokens[token] = email
        refresh = next((r for r, e in estado.refresh.items() if e == email), None)
        if not refresh:
            refresh = "ref-" + uuid.uuid4().hex
            estado.refresh[refresh] = email
        return {"idToken": token, "refreshToken": refresh, "expiraEmSegundos": 3600, "usuarioId": conta["id"]}

    # ---------------------------------------------------------------- despacho
    def do_OPTIONS(self):
        self._enviar(204)

    def do_GET(self):
        self._rotear("GET")

    def do_POST(self):
        self._rotear("POST")

    def do_PUT(self):
        self._rotear("PUT")

    def do_PATCH(self):
        self._rotear("PATCH")

    def do_DELETE(self):
        self._rotear("DELETE")

    def _rotear(self, metodo):
        estado.requisicoes.append((metodo, self.path))
        caminho, _, consulta = self.path.partition("?")
        params = parse_qs(consulta)
        corpo = self._json() if metodo in ("POST", "PUT", "PATCH") else {}
        if corpo is None:
            return self._erro(400, "JSON inválido")
        if estado.atraso_resposta:
            time.sleep(estado.atraso_resposta)
        for m, padrao, funcao in ROTAS:
            achou = re.fullmatch(padrao, caminho)
            if m == metodo and achou:
                with estado.trava:
                    return funcao(self, corpo, params, *achou.groups())
        return self._erro(404, "rota não encontrada")

    # ---------------------------------------------------------------- auth
    def r_cadastro(self, corpo, _params):
        nome = str(corpo.get("nome") or "").strip()
        email = str(corpo.get("email") or "").strip().lower()
        senha = str(corpo.get("senha") or "")
        if not 2 <= len(nome) <= 100:
            return self._erro(400, "o nome precisa ter entre 2 e 100 caracteres")
        if "@" not in email or len(email) > 254:
            return self._erro(400, "e-mail inválido")
        if not 8 <= len(senha) <= 128:
            return self._erro(400, "a senha precisa ter entre 8 e 128 caracteres")
        if not (re.search("[A-Za-z]", senha) and re.search("[0-9]", senha)):
            return self._erro(400, "a senha precisa ter letras e números")
        if corpo.get("aceiteTermos") is not True:
            return self._erro(400, "é preciso aceitar os termos de uso e a política de privacidade")
        if email in estado.usuarios:
            return self._erro(409, "este e-mail já está cadastrado")
        papel = "ADMIN" if email in ADMIN_EMAILS else "CLIENTE"
        conta = estado.novo_usuario("u-" + uuid.uuid4().hex[:8], nome, email, senha, papel,
                                    marketing=corpo.get("aceiteMarketing") is True)
        estado.usuarios[email] = conta
        return self._enviar(201, {"id": conta["id"], "nome": nome, "email": email, "papel": papel})

    def r_login(self, corpo, _params):
        email = str(corpo.get("email") or "").lower()
        conta = estado.usuarios.get(email)
        if not conta or conta["senha"] != corpo.get("senha"):
            return self._erro(401, "e-mail ou senha errados")
        return self._enviar(200, self._sessao(email))

    def r_refresh(self, corpo, _params):
        refresh = corpo.get("refreshToken")
        if not isinstance(refresh, str) or not refresh:
            return self._erro(400, "refreshToken é obrigatório")
        email = estado.refresh.get(refresh)
        if not email or email not in estado.usuarios:
            return self._erro(401, "sessão expirada")
        return self._enviar(200, self._sessao(email))

    def r_logout(self, _corpo, _params):
        usuario = self._exigir_usuario()
        if not usuario:
            return None
        for r in [r for r, e in estado.refresh.items() if e == usuario["email"]]:
            del estado.refresh[r]
        return self._enviar(204)

    @staticmethod
    def _perfil(u):
        return {k: u[k] for k in ("id", "nome", "email", "papel")}

    def r_me(self, _corpo, _params):
        usuario = self._exigir_usuario()
        return self._enviar(200, self._perfil(usuario)) if usuario else None

    def r_me_atualizar(self, corpo, _params):
        usuario = self._exigir_usuario()
        if not usuario:
            return None
        nome = str(corpo.get("nome") or "").strip()
        if not 2 <= len(nome) <= 100:
            return self._erro(400, "o nome precisa ter entre 2 e 100 caracteres")
        usuario["nome"] = nome
        return self._enviar(200, self._perfil(usuario))

    def _dados(self, u):
        return {"controlador": "Projeto A3 Estoque (trabalho acadêmico UniRitter)",
                "finalidade": "login, controle de acesso e processamento de pedidos",
                **self._perfil(u), "criadoEm": u["criadoEm"], "versaoTermos": u["versaoTermos"],
                "termosAceitosEm": u["termosAceitosEm"], "aceitaMarketing": u["aceitaMarketing"],
                "marketingAtualizadoEm": u["marketingAtualizadoEm"], "pedidos": "consulte GET /pedidos"}

    def r_me_dados(self, _corpo, _params):
        usuario = self._exigir_usuario()
        return self._enviar(200, self._dados(usuario)) if usuario else None

    def r_consentimento(self, corpo, _params):
        usuario = self._exigir_usuario()
        if not usuario:
            return None
        if not isinstance(corpo.get("aceiteMarketing"), bool):
            return self._erro(400, "aceiteMarketing precisa ser true ou false")
        usuario["aceitaMarketing"] = corpo["aceiteMarketing"]
        usuario["marketingAtualizadoEm"] = agora_iso()
        return self._enviar(200, self._dados(usuario))

    def r_me_excluir(self, _corpo, _params):
        usuario = self._exigir_usuario()
        if not usuario:
            return None
        email = usuario["email"]
        del estado.usuarios[email]
        for t in [t for t, e in estado.tokens.items() if e == email]:
            del estado.tokens[t]
        for r in [r for r, e in estado.refresh.items() if e == email]:
            del estado.refresh[r]
        for p in estado.pedidos:
            if p["usuarioId"] == usuario["id"]:
                p["usuarioId"] = "anonimo"
        return self._enviar(204)

    # ---------------------------------------------------------------- produtos
    def r_produtos(self, _corpo, _params):
        if estado.falha:
            return self._erro(503, "serviço de estoque indisponível")
        return self._enviar(200, [publico(p) for p in estado.produtos if p.get("ativo", True)])

    def r_produto(self, _corpo, _params, produto_id):
        if not ID_VALIDO.match(produto_id):
            return self._erro(400, "id inválido")
        produto = estado.produto(produto_id)
        return self._enviar(200, publico(produto)) if produto else self._erro(404, "produto não encontrado")

    def _ler_produto(self, corpo, com_quantidade):
        """Valida o corpo de POST/PUT /produtos. Devolve (dados, None) ou (None, mensagem)."""
        nome = str(corpo.get("nome") or "").strip()
        preco = corpo.get("preco")
        descricao = corpo.get("descricao")
        if not nome or len(nome) > 120:
            return None, "o nome é obrigatório (até 120 caracteres)"
        if descricao is not None and (not isinstance(descricao, str) or len(descricao) > 500):
            return None, "a descrição pode ter até 500 caracteres"
        if not eh_numero(preco) or preco < 0:
            return None, "o preço não pode ser negativo"
        minimo = corpo.get("estoqueMinimo") or 0
        inicial = corpo.get("quantidadeInicial") or 0
        if not isinstance(minimo, int) or minimo < 0:
            return None, "o estoque mínimo não pode ser negativo"
        if com_quantidade and (not isinstance(inicial, int) or inicial < 0):
            return None, "a quantidade inicial não pode ser negativa"
        return {"nome": nome, "descricao": descricao, "preco": float(preco), "estoqueMinimo": minimo,
                "quantidadeInicial": inicial}, None

    def r_produto_criar(self, corpo, _params):
        usuario = self._exigir_admin()
        if not usuario:
            return None
        if estado.falha:
            return self._erro(503, "serviço de estoque indisponível")
        dados, erro = self._ler_produto(corpo, com_quantidade=True)
        if erro:
            return self._erro(400, erro)
        produto = {"id": "p" + uuid.uuid4().hex[:6], "nome": dados["nome"], "descricao": dados["descricao"],
                   "preco": dados["preco"], "quantidade": dados["quantidadeInicial"],
                   "estoqueMinimo": dados["estoqueMinimo"]}
        estado.produtos.append(produto)
        if produto["quantidade"]:
            estado.registrar(produto["id"], "ENTRADA", produto["quantidade"], produto["quantidade"], usuario_id=usuario["id"])
        return self._enviar(201, publico(produto))

    def r_produto_editar(self, corpo, _params, produto_id):
        if not self._exigir_admin():
            return None
        produto = estado.produto(produto_id)
        if not produto:
            return self._erro(404, "produto não encontrado")
        dados, erro = self._ler_produto(corpo, com_quantidade=False)
        if erro:
            return self._erro(400, erro)
        produto.update(nome=dados["nome"], descricao=dados["descricao"], preco=dados["preco"],
                       estoqueMinimo=dados["estoqueMinimo"])   # o saldo não muda por aqui
        return self._enviar(200, publico(produto))

    def r_produto_remover(self, _corpo, _params, produto_id):
        if not self._exigir_admin():
            return None
        produto = estado.produto(produto_id)
        if not produto:
            return self._erro(404, "produto não encontrado")
        produto["ativo"] = False       # some do catálogo; o histórico fica
        return self._enviar(204)

    def r_entrada(self, corpo, _params, produto_id):
        usuario = self._exigir_admin()
        if not usuario:
            return None
        produto = estado.produto(produto_id)
        if not produto:
            return self._erro(404, "produto não encontrado")
        quantidade = corpo.get("quantidade")
        if not isinstance(quantidade, int) or isinstance(quantidade, bool) or not 1 <= quantidade <= 1000000:
            return self._erro(400, "a quantidade precisa ser de 1 a 1000000")
        produto["quantidade"] += quantidade
        estado.registrar(produto_id, "ENTRADA", quantidade, produto["quantidade"], usuario_id=usuario["id"])
        return self._enviar(200, publico(produto))

    def r_movimentacoes(self, _corpo, _params, produto_id):
        if not self._exigir_admin():
            return None
        lista = [m for m in estado.movimentacoes if m["produtoId"] == produto_id]
        return self._enviar(200, list(reversed(lista)))

    # ---------------------------------------------------------------- pedidos
    def r_pedido_criar(self, corpo, _params):
        usuario = self._exigir_usuario()
        if not usuario:
            return None
        if estado.falha_pedidos:
            return self._erro(503, "o estoque não respondeu, tente de novo")
        itens = corpo.get("itens")
        if not isinstance(itens, list) or not 1 <= len(itens) <= 20:
            return self._erro(400, "o pedido precisa ter de 1 a 20 itens")
        pedidos_por_produto = {}
        for item in itens:
            produto_id = item.get("produtoId") if isinstance(item, dict) else None
            quantidade = item.get("quantidade") if isinstance(item, dict) else None
            if not isinstance(produto_id, str) or not ID_VALIDO.match(produto_id):
                return self._erro(400, "id inválido")
            if not isinstance(quantidade, int) or isinstance(quantidade, bool) or not 1 <= quantidade <= 100:
                return self._erro(400, "a quantidade precisa ser de 1 a 100")
            pedidos_por_produto[produto_id] = pedidos_por_produto.get(produto_id, 0) + quantidade
        for produto_id, quantidade in pedidos_por_produto.items():
            produto = estado.produto(produto_id)
            if not produto:
                return self._erro(422, f"produto não existe: {produto_id}")
            if produto["quantidade"] < quantidade:
                return self._erro(409, f"{produto['nome']}: só restam {produto['quantidade']} unidade(s)")
        pedido_id = "ped" + uuid.uuid4().hex[:12]
        itens_pedido, total = [], 0.0
        for produto_id, quantidade in pedidos_por_produto.items():
            produto = estado.produto(produto_id)
            produto["quantidade"] -= quantidade
            estado.registrar(produto_id, "SAIDA", quantidade, produto["quantidade"], pedido_id, usuario["id"])
            itens_pedido.append({"produtoId": produto_id, "nome": produto["nome"], "quantidade": quantidade,
                                 "precoUnitario": produto["preco"]})
            total += produto["preco"] * quantidade
        pedido = {"id": pedido_id, "usuarioId": usuario["id"], "status": "CONFIRMADO", "motivo": None,
                  "itens": itens_pedido, "total": total, "criadoEm": agora_iso()}
        estado.pedidos.append(pedido)
        return self._enviar(201, self._pedido_publico(pedido))

    @staticmethod
    def _pedido_publico(p):
        return {k: p[k] for k in ("id", "status", "motivo", "itens", "total", "criadoEm")}

    def r_pedidos(self, _corpo, params):
        usuario = self._exigir_usuario()
        if not usuario:
            return None
        todos = usuario["papel"] == "ADMIN" and params.get("todos") == ["true"]
        lista = [p for p in estado.pedidos if todos or p["usuarioId"] == usuario["id"]]
        return self._enviar(200, [self._pedido_publico(p) for p in reversed(lista)][:100])

    def _pedido_do_usuario(self, usuario, pedido_id):
        return next((p for p in estado.pedidos if p["id"] == pedido_id and p["usuarioId"] == usuario["id"]), None)

    def r_pedido(self, _corpo, _params, pedido_id):
        usuario = self._exigir_usuario()
        if not usuario:
            return None
        pedido = self._pedido_do_usuario(usuario, pedido_id)
        return self._enviar(200, self._pedido_publico(pedido)) if pedido else self._erro(404, "pedido não encontrado")

    def r_cancelar(self, _corpo, _params, pedido_id):
        usuario = self._exigir_usuario()
        if not usuario:
            return None
        pedido = self._pedido_do_usuario(usuario, pedido_id)
        if not pedido:
            return self._erro(404, "pedido não encontrado")
        if pedido["status"] != "CONFIRMADO":
            return self._erro(422, "só dá para cancelar pedidos confirmados")
        pedido["status"] = "CANCELADO"

        def devolver():     # o "worker": devolve o estoque pouco depois, de forma assíncrona
            time.sleep(estado.atraso_estorno)
            with estado.trava:
                for item in pedido["itens"]:
                    produto = estado.produto(item["produtoId"])
                    if produto:
                        produto["quantidade"] += item["quantidade"]
                        estado.registrar(produto["id"], "ESTORNO", item["quantidade"], produto["quantidade"], pedido["id"])
        threading.Thread(target=devolver, daemon=True).start()
        return self._enviar(200, self._pedido_publico(pedido))


ID = r"([A-Za-z0-9_.-]+)"
ROTAS = [
    ("POST", r"/auth/cadastro", Gateway.r_cadastro),
    ("POST", r"/auth/login", Gateway.r_login),
    ("POST", r"/auth/refresh", Gateway.r_refresh),
    ("POST", r"/auth/logout", Gateway.r_logout),
    ("GET", r"/auth/me", Gateway.r_me),
    ("PATCH", r"/auth/me", Gateway.r_me_atualizar),
    ("GET", r"/auth/me/dados", Gateway.r_me_dados),
    ("PUT", r"/auth/me/consentimentos", Gateway.r_consentimento),
    ("DELETE", r"/auth/me", Gateway.r_me_excluir),
    ("GET", r"/produtos", Gateway.r_produtos),
    ("POST", r"/produtos", Gateway.r_produto_criar),
    ("GET", rf"/produtos/{ID}", Gateway.r_produto),
    ("PUT", rf"/produtos/{ID}", Gateway.r_produto_editar),
    ("DELETE", rf"/produtos/{ID}", Gateway.r_produto_remover),
    ("POST", rf"/produtos/{ID}/entradas", Gateway.r_entrada),
    ("GET", rf"/produtos/{ID}/movimentacoes", Gateway.r_movimentacoes),
    ("POST", r"/pedidos", Gateway.r_pedido_criar),
    ("GET", r"/pedidos", Gateway.r_pedidos),
    ("GET", rf"/pedidos/{ID}", Gateway.r_pedido),
    ("POST", rf"/pedidos/{ID}/cancelar", Gateway.r_cancelar),
]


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
