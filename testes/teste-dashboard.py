#!/usr/bin/env python3
"""Teste do dashboard em um navegador de verdade (Playwright), sem Firebase.

Sobe sozinho um gateway de mentirinha (testes/mock_gateway.py) e um servidor para o
frontend/, abre o dashboard.html e confere busca, filtros, indicadores, cadastro com
login de ADMIN, falha da API, sessão expirada, proteção contra XSS e o modo demo.

Rodar:  python3 testes/teste-dashboard.py
Instalar uma vez: pip install playwright && python3 -m playwright install chromium
(se o Chrome já estiver instalado, o teste usa ele)
"""
import functools
import os
import sys
import threading
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

PASTA_TESTES = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, PASTA_TESTES)
import mock_gateway as mock  # noqa: E402

from playwright.sync_api import sync_playwright  # noqa: E402

PASTA_FRONT = os.path.join(PASTA_TESTES, "..", "frontend")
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


def linhas(page):
    return page.locator("#corpo tr").count()


def indicadores(page):
    return (page.inner_text("#indProdutos"), page.inner_text("#indUnidades"), page.inner_text("#indBaixo"))


def entrar_como(page, email, senha):
    page.fill("#email", email)
    page.fill("#senha", senha)
    page.click("#btnEntrar")


def preencher_produto(page, nome, preco, quantidade="0", minimo="0"):
    page.fill("#nome", nome)
    page.fill("#preco", preco)
    page.fill("#quantidade", quantidade)
    page.fill("#minimo", minimo)


def main():
    gateway, porta_api = mock.iniciar()
    front = ThreadingHTTPServer(("127.0.0.1", 0), functools.partial(Silencioso, directory=PASTA_FRONT))
    threading.Thread(target=front.serve_forever, daemon=True).start()
    api = f"http://127.0.0.1:{porta_api}"
    url = f"http://127.0.0.1:{front.server_address[1]}/dashboard.html"
    estado = mock.estado

    with sync_playwright() as p:
        navegador = abrir_navegador(p)
        contexto = navegador.new_context()
        contexto.add_init_script(f"window.A3_API_URL = '{api}';")
        page = contexto.new_page()
        page.set_default_timeout(5000)
        erros_js = []
        page.on("pageerror", lambda e: erros_js.append(str(e)))

        print("1. Carregamento com dados da API")
        page.goto(url)
        page.wait_for_selector("#corpo tr")
        verificar("lista os 5 produtos do gateway", linhas(page) == 5)
        verificar("indicadores 5 / 195 / 3", indicadores(page) == ("5", "195", "3"), str(indicadores(page)))
        verificar("selo AO VIVO", page.inner_text("#selo") == "AO VIVO")
        verificar("saldo igual ao mínimo conta como estoque baixo (<=)",
                  "Estoque baixo" in page.locator("#corpo tr", has_text="Cabo HDMI").inner_text())
        verificar("preço formatado em reais", "3.500,00" in page.locator("#corpo tr", has_text="Notebook").inner_text())

        print("2. Busca e filtros")
        page.fill("#pesquisa", "note")
        verificar("busca por 'note' deixa 1 linha", linhas(page) == 1)
        verificar("indicadores não mudam com a busca", indicadores(page) == ("5", "195", "3"))
        page.fill("#pesquisa", "zzz")
        verificar("busca sem resultado mostra mensagem", page.is_visible("#vazio"))
        page.fill("#pesquisa", "")
        page.select_option("#filtroStatus", "baixo")
        verificar("filtro 'baixo' mostra 3", linhas(page) == 3)
        page.select_option("#filtroStatus", "normal")
        verificar("filtro 'normal' mostra 2", linhas(page) == 2)
        page.select_option("#filtroStatus", "todos")

        print("3. Atualizar traz o que mudou no servidor")
        estado.produtos.append({"id": "px", "nome": "Webcam", "descricao": None, "preco": 200.0,
                                "quantidade": 3, "estoqueMinimo": 1})
        page.click("#btnAtualizar")
        page.wait_for_function("document.querySelectorAll('#corpo tr').length === 6")
        verificar("botão Atualizar mostra o produto novo", linhas(page) == 6)

        print("4. Cadastro exige ADMIN")
        page.click("#btnCadastrar")
        verificar("abre pedindo login", page.is_visible("#formLogin") and not page.is_visible("#formProduto"))
        entrar_como(page, "", "")
        verificar("login vazio é barrado no navegador", page.is_visible("#erroLogin"))
        n_login = sum(1 for r in estado.requisicoes if r == ("POST", "/auth/login"))
        verificar("login vazio nem chega na API", n_login == 0)
        entrar_como(page, "admin@a3.com", "errada")
        page.wait_for_function("document.getElementById('erroLogin').textContent.includes('ou senha')")
        verificar("senha errada mostra a mensagem do gateway", "e-mail ou senha" in page.inner_text("#erroLogin"))
        entrar_como(page, "cliente@a3.com", "Senha1234")
        page.wait_for_function("document.getElementById('erroLogin').textContent.includes('administrador')")
        verificar("CLIENTE é recusado (não é ADMIN)", "não é administrador" in page.inner_text("#erroLogin"))
        verificar("CLIENTE não fica logado", not page.is_visible("#sessao"))
        entrar_como(page, "admin@a3.com", "Senha1234")
        page.wait_for_selector("#formProduto", state="visible")
        verificar("ADMIN vê o formulário de produto", page.is_visible("#formProduto"))
        verificar("topo mostra quem está logado", "Admin (ADMIN)" in page.inner_text("#sessao"))
        verificar("senha foi limpa do campo", page.input_value("#senha") == "")

        print("5. Validação do formulário")
        n_post = lambda: sum(1 for r in estado.requisicoes if r == ("POST", "/produtos"))  # noqa: E731
        preencher_produto(page, "Sem preço", "")
        page.click("#btnSalvar")
        verificar("preço vazio é barrado", page.is_visible("#erroProduto"))
        preencher_produto(page, "Qtd negativa", "10", quantidade="-1")
        page.click("#btnSalvar")
        verificar("quantidade negativa é barrada", page.is_visible("#erroProduto"))
        preencher_produto(page, "Qtd decimal", "10", quantidade="1.5")
        page.click("#btnSalvar")
        verificar("quantidade decimal é barrada", page.is_visible("#erroProduto"))
        verificar("nada disso chegou na API", n_post() == 0)

        print("6. Cadastro com sucesso")
        preencher_produto(page, "Headset", "199.90", quantidade="12", minimo="5")
        page.click("#btnSalvar")
        page.wait_for_function("document.querySelectorAll('#corpo tr').length === 7")
        verificar("janela fecha e tabela ganha a linha", linhas(page) == 7 and not page.is_visible("#dlg"))
        verificar("aviso de sucesso", "Produto cadastrado" in page.inner_text("#status"))
        # 195 do início + 3 (Webcam) + 12 (Headset) = 210 unidades; estoque baixo continua em 3
        verificar("indicadores atualizados (7 / 210 / 3)", indicadores(page) == ("7", "210", "3"), str(indicadores(page)))
        verificar("API recebeu o produto", any(x["nome"] == "Headset" and x["quantidade"] == 12 for x in estado.produtos))

        print("7. XSS: nome com HTML vira texto")
        page.click("#btnCadastrar")
        verificar("já logado, vai direto ao formulário", page.is_visible("#formProduto"))
        preencher_produto(page, '<img src=x onerror="window.__xss=1">', "1")
        page.click("#btnSalvar")
        page.wait_for_function("document.querySelectorAll('#corpo tr').length === 8")
        verificar("nenhuma tag <img> foi criada na tabela", page.locator("#corpo img").count() == 0)
        verificar("script não executou", page.evaluate("window.__xss") is None)
        verificar("texto aparece literal", page.locator("#corpo tr", has_text="<img src=x").count() == 1)

        print("8. Sessão expirada")
        estado.tokens.clear()
        page.click("#btnCadastrar")
        preencher_produto(page, "Depois de expirar", "5")
        page.click("#btnSalvar")
        page.wait_for_selector("#formLogin", state="visible")
        verificar("volta para o login com aviso", "Sessão expirada" in page.inner_text("#erroLogin"))
        verificar("sessão some do topo", not page.is_visible("#sessao"))
        page.click("#formLogin [data-fechar]")

        print("9. API fora do ar")
        estado.falha = True
        page.click("#btnAtualizar")
        page.wait_for_selector("#aviso", state="visible")
        verificar("mostra aviso de indisponível", "indispon" in page.inner_text("#aviso"))
        verificar("mantém os últimos dados na tela", linhas(page) == 8)
        verificar("selo SEM CONEXÃO", page.inner_text("#selo") == "SEM CONEXÃO")
        estado.falha = False
        page.click("#btnAtualizar")
        page.wait_for_selector("#aviso", state="hidden")
        verificar("volta ao normal quando a API volta", page.inner_text("#selo") == "AO VIVO")

        print("10. Gateway desligado")
        gateway.shutdown()
        gateway.server_close()
        page.click("#btnAtualizar")
        page.wait_for_selector("#aviso", state="visible")
        verificar("avisa que não conectou", "conectar" in page.inner_text("#aviso"))
        verificar("página continua utilizável", linhas(page) == 8)
        page.close()

        print("11. Modo demo (plano B)")
        estado.requisicoes.clear()
        demo = contexto.new_page()
        demo.set_default_timeout(5000)
        demo.on("pageerror", lambda e: erros_js.append(str(e)))
        demo.goto(url + "?demo=1")
        demo.wait_for_selector("#corpo tr")
        verificar("4 produtos fictícios", linhas(demo) == 4)
        verificar("indicadores 4 / 185 / 2", indicadores(demo) == ("4", "185", "2"), str(indicadores(demo)))
        verificar("selo MODO DEMO", demo.inner_text("#selo") == "MODO DEMO")
        demo.click("#btnCadastrar")
        verificar("cadastro da demo não pede login", demo.is_visible("#formProduto"))
        preencher_produto(demo, "Item de teste", "10", quantidade="1", minimo="5")
        demo.click("#btnSalvar")
        demo.wait_for_function("document.querySelectorAll('#corpo tr').length === 5")
        verificar("produto entra só na tela", linhas(demo) == 5)
        verificar("demo não faz nenhuma chamada à API", len(estado.requisicoes) == 0, str(estado.requisicoes))

        verificar("nenhum erro de JavaScript na página", not erros_js, str(erros_js))
        navegador.close()

    front.shutdown()
    print()
    if falhas:
        print(f"{len(falhas)} de {total} verificações falharam:")
        for f in falhas:
            print(f"  - {f}")
        sys.exit(1)
    print(f"Tudo certo: {total} verificações do dashboard passaram.")


if __name__ == "__main__":
    main()
