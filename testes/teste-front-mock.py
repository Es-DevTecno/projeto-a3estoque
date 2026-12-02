#!/usr/bin/env python3
"""Teste do front (frontend/index.html) em um navegador de verdade (Playwright), sem Firebase.

Sobe sozinho um gateway de mentirinha (testes/mock_gateway.py) e um servidor para o frontend/,
e percorre o que o roteiro da apresentação mostra: vitrine, carrinho, compra, cancelamento com
devolução de estoque, cadastro, Meus dados (LGPD), área do ADMIN, sessão (refresh, F5, expiração),
proteção contra XSS, falhas da API e layout de celular.

Rodar:  python3 testes/teste-front-mock.py
Instalar uma vez: pip install playwright && python3 -m playwright install chromium
Opcional: PRINTS_DIR=/caminho python3 testes/teste-front-mock.py  (salva imagens das telas)

Este teste NÃO usa o Firebase nem o gateway Java: para isso existe testes/teste-completo.sh.
"""
import functools
import json
import os
import sys
import threading
import urllib.request
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

PASTA_TESTES = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, PASTA_TESTES)
import mock_gateway as mock  # noqa: E402

from playwright.sync_api import sync_playwright  # noqa: E402

PASTA_FRONT = os.path.join(PASTA_TESTES, "..", "frontend")
PRINTS = os.environ.get("PRINTS_DIR")
estado = mock.estado
total = 0
falhas = []


def verificar(descricao, condicao, detalhe=""):
    global total
    total += 1
    if condicao:
        print(f"  ok   {descricao}")
    else:
        print(f"  FALHOU {descricao} {detalhe}")
        falhas.append(descricao)


class Silencioso(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


def abrir_navegador(p):
    tentativas = ({}, {"channel": "chrome"}, {"executable_path": "/usr/bin/google-chrome"})
    ultimo_erro = None
    for opcoes in tentativas:
        try:
            return p.chromium.launch(headless=True, args=["--no-sandbox"], **opcoes)
        except Exception as erro:  # noqa: BLE001
            ultimo_erro = erro
    raise RuntimeError(f"Não consegui abrir um navegador: {ultimo_erro}")


# ---------------------------------------------------------------- ajudas
class Teste:
    def __init__(self, navegador, url, api):
        self.navegador, self.url, self.api = navegador, url, api
        self.erros_js = []

    def pagina(self, largura=1100, altura=800):
        contexto = self.navegador.new_context(accept_downloads=True, viewport={"width": largura, "height": altura})
        contexto.add_init_script(f"window.A3_API_URL = '{self.api}';")
        page = contexto.new_page()
        page.set_default_timeout(6000)
        page.on("pageerror", lambda e: self.erros_js.append(str(e)))
        return page

    @staticmethod
    def _rota(destino):
        return destino[1:] if destino.startswith("#/") else "/"

    def _esperar_rota(self, page, destino, espera):
        # o app marca no <body> a rota que terminou de desenhar (data-rota)
        page.wait_for_function("r => document.body.dataset.rota === r", arg=self._rota(espera or destino))

    def abrir(self, page, destino="#/", espera=None):
        page.goto(self.url + destino)
        self._esperar_rota(page, destino, espera)

    def ir(self, page, destino, espera=None):
        page.evaluate("d => { location.hash = d; }", destino)
        self._esperar_rota(page, destino, espera)

    def entrar(self, page, email, senha="Senha1234"):
        self.abrir(page, "#/entrar")
        page.fill("#email", email)
        page.fill("#senha", senha)
        page.click("form button[type=submit]")

    def entrar_ok(self, page, email, senha="Senha1234"):
        self.entrar(page, email, senha)
        page.wait_for_selector("#usuario-logado")

    def sair(self, page):
        page.click("#menu .link-botao")
        page.wait_for_function("location.hash === '#/entrar'")

    @staticmethod
    def aviso(page, texto):
        try:
            page.wait_for_function("t => document.getElementById('avisos').textContent.includes(t)", arg=texto, timeout=6000)
            return True
        except Exception:  # noqa: BLE001
            return False

    @staticmethod
    def texto(page, seletor):
        return page.inner_text(seletor)

    @staticmethod
    def cartao(page, nome):
        return page.locator(".produto", has=page.locator("h3", has_text=nome)).first

    def adicionar(self, page, nome, quantidade):
        cartao = self.cartao(page, nome)
        cartao.locator(".comprar input").fill(str(quantidade))
        cartao.locator(".comprar button").click()


def chamar_api(api, metodo, caminho, corpo=None, token=None):
    pedido = urllib.request.Request(api + caminho, method=metodo, data=json.dumps(corpo).encode() if corpo else None)
    if corpo:
        pedido.add_header("Content-Type", "application/json")
    if token:
        pedido.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(pedido, timeout=5) as r:
            texto = r.read().decode()
            return r.status, json.loads(texto) if texto else None
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode() or "{}")


def foto(page, nome):
    if PRINTS:
        os.makedirs(PRINTS, exist_ok=True)
        page.screenshot(path=os.path.join(PRINTS, f"{nome}.png"), full_page=True)


# ---------------------------------------------------------------- cenários
def vitrine_e_carrinho(t):
    print("1. Vitrine (visitante)")
    page = t.pagina()
    t.abrir(page)
    page.wait_for_selector(".produto")
    verificar("lista os 5 produtos", page.locator(".produto").count() == 5)
    verificar("menu de visitante: Entrar e Criar conta", "Entrar" in t.texto(page, "#menu") and "Criar conta" in t.texto(page, "#menu"))
    verificar("menu não mostra Meus pedidos nem admin", "Meus pedidos" not in t.texto(page, "#menu") and "Estoque" not in t.texto(page, "#menu"))
    verificar("preço em reais", "3.500,00" in t.texto(page, ".produto:has(h3:text-is('Notebook'))"))
    verificar("saldo igual ao mínimo mostra 'Poucas unidades'", "Poucas unidades" in t.texto(page, ".produto:has(h3:text-is('Cabo HDMI'))"))
    verificar("sem alerta de pouca unidade quando sobra bastante", "Poucas unidades" not in t.texto(page, ".produto:has(h3:text-is('Mouse'))"))
    foto(page, "01-vitrine")
    page.fill("#busca", "mou")
    verificar("busca 'mou' deixa 1 produto", page.locator(".produto").count() == 1)
    page.fill("#busca", "zzz")
    verificar("busca sem resultado mostra mensagem", page.is_visible(".vazio"))
    page.fill("#busca", "")

    estado.produtos.append({"id": "p6", "nome": "Fone", "descricao": "Sem estoque", "preco": 99.0, "quantidade": 0, "estoqueMinimo": 0})
    page.click("text=Atualizar")
    page.wait_for_selector(".produto.esgotado")
    verificar("produto sem saldo aparece como Esgotado", "Esgotado" in t.texto(page, ".produto.esgotado"))
    verificar("botão de comprar fica desligado", page.locator(".produto.esgotado .comprar button").is_disabled())
    estado.produtos.pop()

    print("2. Carrinho (sem login)")
    page.click("text=Atualizar")
    page.wait_for_function("document.querySelectorAll('.produto').length === 5")
    t.adicionar(page, "Mouse", 3)
    verificar("aviso de produto adicionado", t.aviso(page, "Mouse adicionado"))
    t.adicionar(page, "Notebook", 2)
    verificar("contador do carrinho soma 5 unidades", t.texto(page, "#contador-carrinho") == "5")
    t.adicionar(page, "Cabo HDMI", 50)
    verificar("pedir mais que o estoque limita ao saldo", t.aviso(page, "Só há 10 em estoque"))
    t.ir(page, "#/carrinho")
    verificar("carrinho tem 3 linhas", page.locator("tbody tr").count() == 3)
    verificar("total 7.490,00", "7.490,00" in t.texto(page, "#total-carrinho"), t.texto(page, "#total-carrinho"))
    page.locator("tbody tr", has_text="Mouse").locator("input").fill("1")
    page.locator("tbody tr", has_text="Mouse").locator("input").dispatch_event("change")
    page.wait_for_function("document.getElementById('total-carrinho').textContent.includes('7.330,00')")
    verificar("mudar a quantidade recalcula o total (7.330,00)", True)
    page.click("button[aria-label='Remover Cabo HDMI']")
    page.wait_for_function("document.querySelectorAll('tbody tr').length === 2")
    verificar("remover tira a linha e o total vira 7.080,00", "7.080,00" in t.texto(page, "#total-carrinho"))
    foto(page, "02-carrinho")
    page.reload()
    page.wait_for_selector("tbody tr")
    verificar("F5 mantém o carrinho (2 linhas)", page.locator("tbody tr").count() == 2)

    print("3. Finalizar exige login e volta para o carrinho")
    page.click("text=Finalizar pedido")
    page.wait_for_function("location.hash === '#/entrar'")
    verificar("sem login manda para Entrar", True)
    page.fill("#email", "cliente@a3.com")
    page.fill("#senha", "errada123")
    page.click("form button[type=submit]")
    page.wait_for_selector(".erro-form:not([hidden])")
    verificar("senha errada mostra a mensagem do gateway", "e-mail ou senha" in t.texto(page, ".erro-form"))
    page.fill("#senha", "Senha1234")
    page.click("form button[type=submit]")
    page.wait_for_function("location.hash === '#/carrinho'")
    verificar("depois do login volta para o carrinho", page.locator("tbody tr").count() == 2)
    verificar("menu mostra o cliente", "Cliente" in t.texto(page, "#usuario-logado") and "ADMIN" not in t.texto(page, "#usuario-logado"))

    print("4. Erros ao finalizar")
    notebook = next(p for p in estado.produtos if p["id"] == "p1")
    notebook["quantidade"] = 1
    page.click("text=Finalizar pedido")
    page.wait_for_selector(".erro-form:not([hidden])")
    verificar("409 sem estoque: mostra o produto e mantém o carrinho",
              "Notebook" in t.texto(page, ".erro-form") and page.locator("tbody tr").count() == 2, t.texto(page, ".erro-form"))
    notebook["quantidade"] = 35
    mouse = next(p for p in estado.produtos if p["id"] == "p2")
    mouse["ativo"] = False
    page.click("text=Finalizar pedido")
    page.wait_for_function("document.querySelector('.erro-form:not([hidden])')?.textContent.includes('não existe')")
    verificar("422 produto inexistente: mostra a mensagem", True)
    mouse["ativo"] = True
    estado.falha_pedidos = True
    page.click("text=Finalizar pedido")
    page.wait_for_function("document.querySelector('.erro-form:not([hidden])')?.textContent.includes('tente de novo')")
    verificar("503 estoque fora do ar: pede para tentar de novo", True)
    estado.falha_pedidos = False

    print("5. Compra")
    page.click("text=Finalizar pedido")
    page.wait_for_function("location.hash === '#/pedidos'")
    page.wait_for_selector(".pedido")
    verificar("pedido confirmado aparece em Meus pedidos", "Confirmado" in t.texto(page, ".pedido .emblema"))
    verificar("itens e total do pedido", "1 × Mouse" in t.texto(page, ".pedido") and "2 × Notebook" in t.texto(page, ".pedido") and "7.080,00" in t.texto(page, ".pedido footer"))
    verificar("carrinho esvaziou (sem contador)", page.locator("#contador-carrinho").count() == 0)
    verificar("estoque baixou no servidor (Mouse 79, Notebook 33)", mouse["quantidade"] == 79 and notebook["quantidade"] == 33)
    foto(page, "03-pedidos")

    print("6. Cancelar pedido devolve o estoque")
    page.click(".pedido >> text=Cancelar pedido")
    page.click("dialog >> text=Voltar")
    verificar("'Voltar' na janela não cancela", "Confirmado" in t.texto(page, ".pedido .emblema") and estado.pedidos[0]["status"] == "CONFIRMADO")
    page.click(".pedido >> text=Cancelar pedido")
    page.click("dialog button.perigo")
    verificar("aviso de cancelamento", t.aviso(page, "Pedido cancelado"))
    verificar("aviso mostra o estoque devolvido (Mouse 80)", t.aviso(page, "Estoque devolvido: Mouse agora tem 80"))
    page.wait_for_selector(".pedido .emblema.cancelado")
    verificar("pedido fica Cancelado e sem botão de cancelar", page.locator(".pedido button", has_text="Cancelar").count() == 0)
    verificar("servidor registrou o estorno e o estoque voltou",
              any(m["tipo"] == "ESTORNO" for m in estado.movimentacoes) and notebook["quantidade"] == 35 and mouse["quantidade"] == 80)

    print("7. Proteção das telas")
    t.ir(page, "#/admin/estoque")
    verificar("CLIENTE na área admin vê 'Acesso restrito'", "Acesso restrito" in t.texto(page, "#conteudo"))
    verificar("menu do CLIENTE não tem links de admin", "Todos os pedidos" not in t.texto(page, "#menu"))
    token = next(iter(estado.tokens))
    codigo, _ = chamar_api(t.api, "POST", "/produtos", {"nome": "X", "preco": 1}, token)
    verificar("e o gateway também responde 403 ao CLIENTE", codigo == 403)
    t.sair(page)
    page.evaluate("location.hash = '#/pedidos'")
    page.wait_for_function("document.body.dataset.rota === '/entrar' && location.hash === '#/entrar'")
    verificar("rota privada sem login vai para Entrar", True)
    t.ir(page, "#/nada")
    verificar("rota inexistente mostra 'Página não encontrada'", "Página não encontrada" in t.texto(page, "#conteudo"))
    page.context.close()


def cadastro_e_meus_dados(t):
    print("8. Cadastro")
    page = t.pagina()
    t.abrir(page, "#/cadastro")
    page.click("form button[type=submit]")
    verificar("formulário vazio é barrado", page.is_visible(".erro-form:not([hidden])"))
    page.fill("#nome", "Maria")
    page.fill("#email", "maria@a3.com")
    page.fill("#senha", "somenteletras")
    page.check("#termos")
    page.click("form button[type=submit]")
    verificar("senha sem número é barrada", "letras e números" in t.texto(page, ".erro-form"))
    page.fill("#senha", "Segura123")
    page.uncheck("#termos")
    page.click("form button[type=submit]")
    verificar("sem aceitar os termos é barrado", "termos" in t.texto(page, ".erro-form"))
    verificar("nada disso chegou na API", ("POST", "/auth/cadastro") not in estado.requisicoes)
    page.check("#termos")
    page.click("form button[type=submit]")
    page.wait_for_selector("#usuario-logado")
    verificar("cadastro válido já entra logado", "Maria" in t.texto(page, "#usuario-logado") and page.evaluate("location.hash") == "#/")
    verificar("conta nova é CLIENTE", "ADMIN" not in t.texto(page, "#usuario-logado"))
    estado.requisicoes.clear()
    t.sair(page)
    verificar("Sair chama o logout do gateway", ("POST", "/auth/logout") in estado.requisicoes)
    verificar("Sair limpa o refresh token da aba", page.evaluate("sessionStorage.getItem('a3_refresh')") is None)
    t.ir(page, "#/cadastro")
    page.fill("#nome", "Maria Outra")
    page.fill("#email", "maria@a3.com")
    page.fill("#senha", "Segura123")
    page.check("#termos")
    page.click("form button[type=submit]")
    page.wait_for_function("document.querySelector('.erro-form:not([hidden])')?.textContent.includes('já está cadastrado')")
    verificar("e-mail repetido mostra o 409", True)

    print("9. Meus dados (LGPD)")
    t.entrar_ok(page, "maria@a3.com", "Segura123")
    t.ir(page, "#/meus-dados")
    page.wait_for_selector("dl.dados")
    dados = t.texto(page, "dl.dados")
    verificar("mostra controlador, finalidade e e-mail", "Controlador" in dados and "Finalidade" in dados and "maria@a3.com" in dados)
    verificar("datas nos dois formatos do gateway (ISO e Firestore)", "—" not in t.texto(page, "dl.dados dd:nth-of-type(6)") and "—" not in t.texto(page, "dl.dados dd:nth-of-type(8)"))
    verificar("marketing começa não autorizado", "Não autorizado" in dados)
    foto(page, "04-meus-dados")
    page.fill("#novo-nome", "Maria Silva")
    page.click("text=Salvar nome")
    page.wait_for_function("document.getElementById('usuario-logado').textContent.includes('Maria Silva')")
    verificar("corrigir o nome atualiza a conta e o menu", estado.usuarios["maria@a3.com"]["nome"] == "Maria Silva")
    page.check("#consentimento")
    page.click("text=Salvar consentimento")
    page.wait_for_function("document.querySelector('dl.dados').textContent.includes('Autorizado')")
    verificar("consentimento de marketing salvo", estado.usuarios["maria@a3.com"]["aceitaMarketing"] is True)
    with page.expect_download() as baixado:
        page.click("text=Baixar meus dados")
    conteudo = json.loads(open(baixado.value.path(), encoding="utf-8").read())
    verificar("exportar baixa o JSON com os dados", conteudo.get("email") == "maria@a3.com" and baixado.value.suggested_filename == "meus-dados-a3.json")
    page.click("text=Excluir minha conta")
    page.click("dialog button.perigo")
    page.wait_for_function("location.hash === '#/entrar'")
    verificar("excluir a conta apaga no servidor e volta para Entrar", "maria@a3.com" not in estado.usuarios)
    t.entrar(page, "maria@a3.com", "Segura123")
    page.wait_for_selector(".erro-form:not([hidden])")
    verificar("não dá mais para entrar com a conta excluída", "e-mail ou senha" in t.texto(page, ".erro-form"))
    page.context.close()


def esperar_linha(page, produto, trecho):
    """Espera a linha da tabela do produto passar a conter o trecho (ex.: novo saldo ou preço)."""
    page.wait_for_function(
        "([nome, trecho]) => [...document.querySelectorAll('tbody tr')]"
        ".some(tr => tr.textContent.includes(nome) && tr.textContent.includes(trecho))",
        arg=[produto, trecho])


def area_admin(t):
    print("10. Área do ADMIN")
    # um pedido de cliente feito direto na API, para o ADMIN ver em "Todos os pedidos"
    _, sessao = chamar_api(t.api, "POST", "/auth/login", {"email": "cliente@a3.com", "senha": "Senha1234"})
    chamar_api(t.api, "POST", "/pedidos", {"itens": [{"produtoId": "p2", "quantidade": 2}]}, sessao["idToken"])

    page = t.pagina()
    t.entrar_ok(page, "admin@a3.com")
    verificar("ADMIN vê o selo e os links de admin", "ADMIN" in t.texto(page, "#usuario-logado") and "Todos os pedidos" in t.texto(page, "#menu"))
    t.ir(page, "#/admin/estoque")
    page.wait_for_selector("tbody tr")
    verificar("lista os produtos do estoque", page.locator("tbody tr").count() == 5)
    verificar("saldo igual ao mínimo aparece como Estoque baixo", "Estoque baixo" in t.texto(page, "tbody tr:has-text('Cabo HDMI')"))
    foto(page, "05-admin-estoque")

    page.click("text=+ Novo produto")
    page.fill("#f-nome", "Headset")
    page.fill("#f-preco", "-5")
    page.click("dialog button[type=submit]")
    verificar("preço negativo é barrado dentro da janela", page.is_visible("dialog .erro-form:not([hidden])"))
    page.fill("#f-preco", "199.90")
    page.fill("#f-quantidadeInicial", "12")
    page.fill("#f-estoqueMinimo", "5")
    page.click("dialog button[type=submit]")
    page.wait_for_function("document.querySelectorAll('tbody tr').length === 6")
    headset = next(p for p in estado.produtos if p["nome"] == "Headset")
    verificar("cadastrar produto cria a linha e grava no servidor", headset["quantidade"] == 12 and headset["preco"] == 199.9)

    page.click("button[aria-label='Entrada de Headset']")
    page.fill("#f-quantidade", "0")
    page.click("dialog button[type=submit]")
    verificar("entrada de 0 unidade é barrada", page.is_visible("dialog .erro-form:not([hidden])"))
    page.fill("#f-quantidade", "8")
    page.click("dialog button[type=submit]")
    esperar_linha(page, "Headset", "20")
    verificar("entrada de mercadoria soma ao saldo (20)", headset["quantidade"] == 20)

    page.click("button[aria-label='Editar Headset']")
    page.fill("#f-preco", "249.9")
    page.click("dialog button[type=submit]")
    esperar_linha(page, "Headset", "249,90")
    verificar("editar muda o preço mas não o saldo", headset["preco"] == 249.9 and headset["quantidade"] == 20)

    page.click("button[aria-label='Histórico de Headset']")
    page.wait_for_selector("dialog table")
    verificar("histórico lista as 2 entradas", page.locator("dialog tbody tr").count() == 2 and "ENTRADA" in t.texto(page, "dialog tbody"))
    page.click("dialog >> text=Fechar")

    page.click("button[aria-label='Remover Headset']")
    page.click("dialog button.perigo")
    page.wait_for_function("document.querySelectorAll('tbody tr').length === 5")
    verificar("remover tira do catálogo (o histórico fica no servidor)", headset.get("ativo") is False and any(m["produtoId"] == headset["id"] for m in estado.movimentacoes))

    t.ir(page, "#/admin/pedidos")
    page.wait_for_selector(".pedido")
    verificar("Todos os pedidos mostra o pedido do cliente", page.locator(".pedido").count() >= 1)
    verificar("ADMIN não vê botão de cancelar pedido dos outros", page.locator(".pedido button", has_text="Cancelar").count() == 0)
    page.context.close()


def produtos_de_exemplo(t):
    print("10b. Banco vazio: o ADMIN cadastra os produtos de exemplo pela tela")
    exemplos = [
        ("Notebook 15\"", 3499.9, 12, 5), ("Mouse sem fio", 89.9, 40, 10), ("Teclado mecânico", 249.9, 8, 10),
        ("Monitor 24\" Full HD", 899, 15, 5), ("Headset USB", 199.9, 25, 5), ("Cabo HDMI 2 m", 29.9, 5, 5),
    ]
    guardados = estado.produtos
    estado.produtos = []
    try:
        cliente = t.pagina()
        t.entrar_ok(cliente, "cliente@a3.com")
        verificar("cliente sem produtos só vê o aviso, sem atalho de cadastro",
                  "Nenhum produto cadastrado" in t.texto(cliente, "#conteudo") and cliente.locator("text=Cadastrar produtos").count() == 0)
        cliente.context.close()

        page = t.pagina()
        t.entrar_ok(page, "admin@a3.com")
        t.ir(page, "#/")
        page.wait_for_selector("a:has-text('Cadastrar produtos')")
        verificar("ADMIN com a loja vazia ganha o atalho para cadastrar produtos", True)

        t.ir(page, "#/admin/estoque")
        page.wait_for_selector("#exemplos")
        foto(page, "07-admin-estoque-vazio")

        # falha no meio: a 4ª chamada do POST /produtos dá erro 500
        chamadas = {"n": 0}

        def falhar_a_quarta(route):
            if route.request.method == "POST":
                chamadas["n"] += 1
                if chamadas["n"] == 4:
                    route.fulfill(status=500, content_type="application/json",
                                  headers={"access-control-allow-origin": "*"}, body='{"status":500,"erro":"Erro interno"}')
                    return
            route.continue_()

        page.route(f"{t.api}/produtos", falhar_a_quarta)
        page.click("#exemplos")
        page.click("dialog button:text-is('Cadastrar')")
        page.wait_for_selector("#avisos .aviso.erro")
        aviso = t.texto(page, "#avisos")
        verificar("erro no meio avisa quantos foram e qual falhou", "Cadastrei 3 de 6" in aviso and "Monitor" in aviso, aviso)
        page.wait_for_function("document.querySelectorAll('tbody tr').length === 3")
        verificar("os 3 primeiros ficaram gravados no servidor", [p["nome"] for p in estado.produtos] == [e[0] for e in exemplos[:3]])
        page.unroute(f"{t.api}/produtos")

        # tudo certo: banco vazio de novo e cadastro completo
        estado.produtos = []
        t.ir(page, "#/")
        t.ir(page, "#/admin/estoque")
        page.click("#exemplos")
        page.click("dialog button:text-is('Cadastrar')")
        page.wait_for_function("document.querySelectorAll('tbody tr').length === 6")
        gravados = {p["nome"]: p for p in estado.produtos}
        verificar("os 6 produtos de exemplo foram gravados com preço, saldo e mínimo",
                  all(n in gravados and gravados[n]["preco"] == pr and gravados[n]["quantidade"] == q and gravados[n]["estoqueMinimo"] == m
                      for n, pr, q, m in exemplos))
        verificar("a tela mostra 2 em estoque baixo (teclado e cabo)", page.locator("tbody td.alerta").count() == 2)
        t.ir(page, "#/")
        page.wait_for_selector(".produto")
        verificar("a vitrine lista os 6 e avisa 'Poucas unidades' em 2",
                  page.locator(".produto").count() == 6 and page.locator(".produto", has_text="Poucas unidades").count() == 2)
        foto(page, "08-vitrine-com-exemplos")
        page.context.close()
    finally:
        estado.produtos = guardados


def sessao_e_seguranca(t):
    print("11. Sessão e armazenamento")
    page = t.pagina()
    t.entrar_ok(page, "cliente@a3.com")
    guardado = page.evaluate("JSON.stringify({l: {...localStorage}, s: {...sessionStorage}})")
    verificar("nada no localStorage", json.loads(guardado)["l"] == {})
    verificar("o idToken não está em nenhum storage", not any(tok in guardado for tok in estado.tokens))
    verificar("só o refresh token (e o carrinho) ficam no sessionStorage", set(json.loads(guardado)["s"]) <= {"a3_refresh", "a3_carrinho"} and "a3_refresh" in guardado)

    t.ir(page, "#/pedidos")
    page.reload()
    page.wait_for_selector("#usuario-logado")
    verificar("F5 mantém a sessão (renova pelo refresh)", "Cliente" in t.texto(page, "#usuario-logado") and ("POST", "/auth/refresh") in estado.requisicoes)

    estado.requisicoes.clear()
    estado.tokens.clear()                       # o idToken "venceu"
    page.click("text=Atualizar")
    page.wait_for_selector(".pedido, .vazio")
    verificar("idToken vencido: renova sozinho e repete a chamada", estado.requisicoes.count(("POST", "/auth/refresh")) == 1 and "Cliente" in t.texto(page, "#usuario-logado"))

    print("12. Várias chamadas com token vencido fazem uma renovação só")
    estado.requisicoes.clear()
    estado.atraso_resposta = 0.3
    n = page.evaluate("""async () => {
        const { ApiClient } = await import('./js/ApiClient.js');
        const api = new ApiClient();
        const r = await Promise.all([api.me(), api.meusDados(), api.pedidos()]);
        return r.length;
    }""")
    estado.atraso_resposta = 0
    verificar("3 chamadas deram certo", n == 3)
    verificar("e só 1 POST /auth/refresh foi feito", estado.requisicoes.count(("POST", "/auth/refresh")) == 1, str(estado.requisicoes))

    print("13. Sessão que acabou de vez")
    estado.tokens.clear()
    estado.refresh.clear()
    page.click("text=Atualizar")
    page.wait_for_function("location.hash === '#/entrar'")
    verificar("refresh recusado leva para Entrar com aviso", t.aviso(page, "sessão expirou") and "Entrar" in t.texto(page, "#menu"))
    verificar("sessionStorage sem refresh depois de expirar", page.evaluate("sessionStorage.getItem('a3_refresh')") is None)
    page.fill("#email", "cliente@a3.com")
    page.fill("#senha", "Senha1234")
    page.click("form button[type=submit]")
    page.wait_for_function("location.hash === '#/pedidos'")
    verificar("ao entrar de novo volta para onde estava (#/pedidos)", True)
    page.context.close()


def xss_e_falhas(t):
    print("14. XSS: nomes com HTML viram texto")
    ataque = '<img src=x onerror="window.__xss=1">'
    estado.produtos.append({"id": "pxss", "nome": ataque, "descricao": "<b>negrito</b>", "preco": 10.0, "quantidade": 5, "estoqueMinimo": 1})
    page = t.pagina()
    t.entrar_ok(page, "cliente@a3.com")
    page.wait_for_selector(".produto")
    t.adicionar(page, "onerror", 1)
    t.ir(page, "#/carrinho")
    verificar("nome aparece como texto no carrinho", "<img src=x" in t.texto(page, "tbody"))
    page.click("text=Finalizar pedido")
    page.wait_for_selector(".pedido")
    verificar("e no pedido", "<img src=x" in t.texto(page, ".pedido"))
    t.ir(page, "#/")
    page.wait_for_selector(".produto")
    verificar("e na vitrine (descrição com <b> também)", "<b>negrito</b>" in t.texto(page, "#conteudo"))
    verificar("nenhuma tag <img> ou <b> foi criada e o script não rodou",
              page.locator("#conteudo img, #conteudo b").count() == 0 and page.evaluate("window.__xss") is None)
    estado.produtos.pop()

    print("15. Falhas da API")
    estado.falha = True
    page.click("text=Atualizar")
    page.wait_for_selector("text=Não deu para carregar")
    verificar("API com erro mostra a tela de falha com a mensagem", "indispon" in t.texto(page, "#conteudo"))
    estado.falha = False
    page.click("text=Tentar de novo")
    page.wait_for_selector(".produto")
    verificar("'Tentar de novo' recupera quando a API volta", page.locator(".produto").count() == 5)
    page.context.close()


def celular(t):
    print("16. Layout de celular (390 px)")
    page = t.pagina(largura=390, altura=800)
    t.entrar_ok(page, "admin@a3.com")
    for destino, seletor in (("#/", ".produto"), ("#/admin/estoque", "tbody tr"), ("#/admin/pedidos", ".pedido, .vazio"), ("#/meus-dados", "dl.dados")):
        t.ir(page, destino)
        page.wait_for_selector(seletor)
        largura = page.evaluate("document.documentElement.scrollWidth")
        verificar(f"{destino} cabe na tela sem rolar para o lado", largura <= 390, f"(largura {largura})")
    foto(page, "06-celular-meus-dados")
    page.context.close()


def gateway_fora(t, gateway):
    print("17. Gateway desligado")
    page = t.pagina()
    t.abrir(page)
    page.wait_for_selector(".produto")
    gateway.shutdown()
    gateway.server_close()
    page.click("text=Atualizar")
    page.wait_for_selector("text=Não deu para carregar")
    verificar("avisa que não conseguiu falar com o servidor, com o endereço", "falar com o servidor" in t.texto(page, "#conteudo") and "127.0.0.1" in t.texto(page, "#conteudo"))
    verificar("e a página continua utilizável (menu ativo)", page.locator("#menu a").count() >= 2)
    page.context.close()


def main():
    gateway, porta_api = mock.iniciar()
    front = ThreadingHTTPServer(("127.0.0.1", 0), functools.partial(Silencioso, directory=PASTA_FRONT))
    threading.Thread(target=front.serve_forever, daemon=True).start()
    api = f"http://127.0.0.1:{porta_api}"
    url = f"http://127.0.0.1:{front.server_address[1]}/index.html"

    with sync_playwright() as p:
        navegador = abrir_navegador(p)
        t = Teste(navegador, url, api)
        vitrine_e_carrinho(t)
        cadastro_e_meus_dados(t)
        area_admin(t)
        produtos_de_exemplo(t)
        sessao_e_seguranca(t)
        xss_e_falhas(t)
        celular(t)
        gateway_fora(t, gateway)
        verificar("nenhum erro de JavaScript em nenhuma tela", not t.erros_js, str(t.erros_js))
        navegador.close()

    front.shutdown()
    print()
    if falhas:
        print(f"{len(falhas)} de {total} verificações falharam:")
        for f in falhas:
            print(f"  - {f}")
        sys.exit(1)
    print(f"Tudo certo: {total} verificações do front passaram.")


if __name__ == "__main__":
    main()
