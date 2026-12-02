// Única porta de saída do front para o gateway (porta 8080).
// Segurança:
//  - o idToken (JWT) fica só na MEMÓRIA da página: um script injetado não acha no localStorage;
//  - o refreshToken fica no sessionStorage (some ao fechar a aba) para a sessão sobreviver ao F5;
//  - se o servidor responder 401, renova sozinho em /auth/refresh e repete a chamada uma vez.
import { config } from './config.js';

export class ErroApi extends Error {
  constructor(status, mensagem) {
    super(mensagem);
    this.name = 'ErroApi';
    this.status = status;
  }
}

const CHAVE_REFRESH = 'a3_refresh';

function lerRefresh() {
  try { return sessionStorage.getItem(CHAVE_REFRESH); } catch { return null; }
}
function guardarRefresh(token) {
  try {
    if (token) sessionStorage.setItem(CHAVE_REFRESH, token);
    else sessionStorage.removeItem(CHAVE_REFRESH);
  } catch { /* navegador sem sessionStorage: a sessão só dura até o F5 */ }
}

function mensagemPadrao(status) {
  if (status === 429) return 'Você fez muitas ações em pouco tempo. Espere um minuto e tente de novo.';
  if (status === 413) return 'Os dados enviados são grandes demais. Tente enviar menos informação.';
  if (status >= 502) return 'Serviço temporariamente indisponível. Tente de novo em instantes.';
  return `Erro ${status}`;
}

export class ApiClient {
  constructor(base = config.apiUrl) {
    this.base = base.replace(/\/+$/, '');
    this.idToken = null;
    this.aoExpirar = () => {};   // a tela diz o que fazer quando a sessão acaba de vez
    this._renovando = null;
  }

  // ---------- núcleo ----------
  async _enviar(metodo, caminho, { corpo, auth = false } = {}) {
    const cabecalhos = {};
    if (corpo !== undefined) cabecalhos['Content-Type'] = 'application/json';
    if (auth && this.idToken) cabecalhos.Authorization = `Bearer ${this.idToken}`;

    let resposta;
    try {
      resposta = await fetch(this.base + caminho, {
        method: metodo,
        headers: cabecalhos,
        body: corpo !== undefined ? JSON.stringify(corpo) : undefined,
        signal: AbortSignal.timeout(10000),
      });
    } catch (e) {
      throw new ErroApi(0, e.name === 'TimeoutError'
        ? 'O servidor demorou demais para responder. Tente de novo.'
        : `Não consegui falar com o servidor (${this.base}). Confira se o sistema está ligado.`);
    }
    if (resposta.status === 204) return null;
    const dados = await resposta.json().catch(() => ({}));
    if (!resposta.ok) throw new ErroApi(resposta.status, dados.erro || mensagemPadrao(resposta.status));
    return dados;
  }

  async _pedir(metodo, caminho, opcoes = {}) {
    try {
      return await this._enviar(metodo, caminho, opcoes);
    } catch (e) {
      if (e.status !== 401 || !opcoes.auth) throw e;
      if (!lerRefresh()) {            // não há como renovar: a sessão acabou
        this._encerrar();
        this.aoExpirar();
        throw new ErroApi(401, 'Sessão expirada. Entre novamente.');
      }
      await this._renovar();          // lança se não conseguir
      return this._enviar(metodo, caminho, opcoes);
    }
  }

  // Várias chamadas ao mesmo tempo com token vencido fazem UMA só renovação.
  _renovar() {
    if (!this._renovando) {
      this._renovando = this._enviar('POST', '/auth/refresh', { corpo: { refreshToken: lerRefresh() } })
        .then((sessao) => this._guardar(sessao))
        .catch((e) => {
          if (e.status === 400 || e.status === 401) {   // refresh recusado: acabou de vez
            this._encerrar();
            this.aoExpirar();
            throw new ErroApi(401, 'Sessão expirada. Entre novamente.');
          }
          throw e;                                       // rede caiu: mantém a sessão
        })
        .finally(() => { this._renovando = null; });
    }
    return this._renovando;
  }

  _guardar(sessao) {
    this.idToken = sessao.idToken;
    guardarRefresh(sessao.refreshToken);
  }

  _encerrar() {
    this.idToken = null;
    guardarRefresh(null);
  }

  // ---------- sessão ----------
  async cadastrar({ nome, email, senha, aceiteTermos, aceiteMarketing }) {
    return this._pedir('POST', '/auth/cadastro', { corpo: { nome, email, senha, aceiteTermos, aceiteMarketing } });
  }

  async entrar(email, senha) {
    const sessao = await this._pedir('POST', '/auth/login', { corpo: { email, senha } });
    this._guardar(sessao);
    return this.me();
  }

  // Volta ao que a aba tinha antes do F5: devolve o usuário, ou null se não havia sessão.
  async restaurarSessao() {
    if (!lerRefresh()) return null;
    try {
      await this._renovar();
      return await this.me();
    } catch {
      return null;
    }
  }

  // Atenção: /auth/logout desloga a conta em TODOS os aparelhos (revoga os refresh tokens).
  async sair() {
    try { if (this.idToken) await this._enviar('POST', '/auth/logout', { auth: true }); } catch { /* sai mesmo assim */ }
    this._encerrar();
  }

  // ---------- conta e LGPD ----------
  me() { return this._pedir('GET', '/auth/me', { auth: true }); }
  atualizarNome(nome) { return this._pedir('PATCH', '/auth/me', { auth: true, corpo: { nome } }); }
  meusDados() { return this._pedir('GET', '/auth/me/dados', { auth: true }); }
  consentimento(aceiteMarketing) {
    return this._pedir('PUT', '/auth/me/consentimentos', { auth: true, corpo: { aceiteMarketing } });
  }
  async excluirConta() {
    await this._pedir('DELETE', '/auth/me', { auth: true });
    this._encerrar();
  }

  // ---------- produtos ----------
  produtos() { return this._pedir('GET', '/produtos'); }
  produto(id) { return this._pedir('GET', `/produtos/${encodeURIComponent(id)}`); }
  criarProduto(dados) { return this._pedir('POST', '/produtos', { auth: true, corpo: dados }); }
  editarProduto(id, dados) {
    return this._pedir('PUT', `/produtos/${encodeURIComponent(id)}`, { auth: true, corpo: dados });
  }
  removerProduto(id) { return this._pedir('DELETE', `/produtos/${encodeURIComponent(id)}`, { auth: true }); }
  entrada(id, quantidade) {
    return this._pedir('POST', `/produtos/${encodeURIComponent(id)}/entradas`, { auth: true, corpo: { quantidade } });
  }
  movimentacoes(id) {
    return this._pedir('GET', `/produtos/${encodeURIComponent(id)}/movimentacoes`, { auth: true });
  }

  // ---------- pedidos ----------
  criarPedido(itens) { return this._pedir('POST', '/pedidos', { auth: true, corpo: { itens } }); }
  pedidos({ todos = false } = {}) {
    return this._pedir('GET', todos ? '/pedidos?todos=true' : '/pedidos', { auth: true });
  }
  pedido(id) { return this._pedir('GET', `/pedidos/${encodeURIComponent(id)}`, { auth: true }); }
  cancelarPedido(id) { return this._pedir('POST', `/pedidos/${encodeURIComponent(id)}/cancelar`, { auth: true }); }
}
