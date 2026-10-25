class ApiClient {
  constructor(baseUrl = ApiClient.urlPadrao()) {
    this.baseUrl = baseUrl;
    this.accessToken = localStorage.getItem('accessToken');
    this.refreshToken = localStorage.getItem('refreshToken');
    this.ultimaInstancia = null;
    this.promessaRenovacao = null;
  }

  get logado() { return !!this.accessToken; }

  salvarSessao({ accessToken, refreshToken, usuario }) {
    this.accessToken = accessToken;
    this.refreshToken = refreshToken;
    localStorage.setItem('accessToken', accessToken);
    localStorage.setItem('refreshToken', refreshToken);
    if (usuario) localStorage.setItem('usuario', JSON.stringify(usuario));
  }

  static urlPadrao() {
    const foraDoGateway = location.protocol === 'file:' || ['5500', '5501'].includes(location.port);
    return foraDoGateway ? 'http://localhost:8080/api' : '/api';
  }

  sair() {
    if (this.accessToken) {
      fetch(this.baseUrl + '/auth/sair', { method: 'POST', headers: { Authorization: `Bearer ${this.accessToken}` } }).catch(() => {});
    }
    this.accessToken = null;
    this.refreshToken = null;
    this.promessaRenovacao = null;
    ['accessToken', 'refreshToken', 'usuario'].forEach((chave) => localStorage.removeItem(chave));
  }

  get usuario() { return JSON.parse(localStorage.getItem('usuario') || 'null'); }

  async requisitar(caminho, { metodo = 'GET', corpo, auth = true } = {}, jaRenovou = false) {
    const headers = { 'Content-Type': 'application/json' };
    if (auth && this.accessToken) headers.Authorization = `Bearer ${this.accessToken}`;

    let resp;
    try {
      resp = await fetch(this.baseUrl + caminho, {
        method: metodo, headers, body: corpo ? JSON.stringify(corpo) : undefined,
        signal: AbortSignal.timeout(15000),
      });
    } catch (erro) {
      if (erro.name === 'TimeoutError') {
        throw new Error('O servidor demorou para responder. Tente atualizar novamente.');
      }
      throw new Error('Nao foi possivel conectar ao servidor. Verifique sua conexao e tente novamente.');
    }
    this.ultimaInstancia = resp.headers.get('X-Instancia') || this.ultimaInstancia;

    if (resp.status === 401 && auth && !jaRenovou && this.refreshToken) {
      await this.renovar();
      return this.requisitar(caminho, { metodo, corpo, auth }, true);
    }
    const dados = await resp.json().catch(() => ({}));
    if (!resp.ok) {
      if (resp.status === 429) throw new Error('Muitas tentativas. Espere um minuto e tente de novo.');
      if (resp.status === 502 || resp.status === 504) throw new Error('Servico temporariamente indisponivel. Tente novamente em instantes.');
      throw new Error(dados.erro || `Erro ${resp.status}`);
    }
    return dados;
  }

  async renovar() {
    if (!this.promessaRenovacao) {
      this.promessaRenovacao = this.#renovar();
    }
    return this.promessaRenovacao;
  }

  async #renovar() {
    try {
      const dados = await this.requisitar('/auth/renovar', { metodo: 'POST', corpo: { refreshToken: this.refreshToken }, auth: false }, true);
      this.salvarSessao(dados);
    } catch (e) {
      this.sair();
      throw e;
    } finally {
      this.promessaRenovacao = null;
    }
  }

  login(email, senha)      { return this.requisitar('/auth/login', { metodo: 'POST', corpo: { email, senha }, auth: false }); }
  registrar(dados)         { return this.requisitar('/auth/registrar', { metodo: 'POST', corpo: dados, auth: false }); }
  meuPerfil()              { return this.requisitar('/auth/me'); }
  listarUsuarios()         { return this.requisitar('/auth/usuarios'); }
  alterarPapel(id, papel)  { return this.requisitar(`/auth/usuarios/${id}/papel`, { metodo: 'PATCH', corpo: { papel } }); }
  listarProdutos()         { return this.requisitar('/estoque/produtos'); }
  criarProduto(dados)      { return this.requisitar('/estoque/produtos', { metodo: 'POST', corpo: dados }); }
  listarMovimentacoes()    { return this.requisitar('/estoque/movimentacoes'); }
  listarNotificacoes()     { return this.requisitar('/estoque/notificacoes'); }
  movimentar(id, tipo, qtd){ return this.requisitar(`/estoque/produtos/${id}/movimentacoes`, { metodo: 'POST', corpo: { tipo, quantidade: qtd } }); }
}
