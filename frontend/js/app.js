// Ponto de entrada: menu, rotas (pelo # da URL) e proteção das telas.
import { ApiClient } from './ApiClient.js';
import { estado } from './estado.js';
import { h } from './util.js';
import { avisar } from './componentes.js';
import * as telas from './telas.js';

const api = new ApiClient();
const raiz = document.getElementById('conteudo');
const menu = document.getElementById('menu');

const rotas = {
  '/': { tela: telas.vitrine, titulo: 'Produtos' },
  '/entrar': { tela: telas.entrar, titulo: 'Entrar', soVisitante: true },
  '/cadastro': { tela: telas.cadastro, titulo: 'Criar conta', soVisitante: true },
  '/carrinho': { tela: telas.carrinho, titulo: 'Carrinho' },
  '/pedidos': { tela: telas.pedidos, titulo: 'Meus pedidos', login: true },
  '/meus-dados': { tela: telas.meusDados, titulo: 'Meus dados', login: true },
  '/admin/estoque': { tela: telas.adminEstoque, titulo: 'Estoque', admin: true },
  '/admin/pedidos': { tela: telas.adminPedidos, titulo: 'Todos os pedidos', admin: true },
};

const caminhoAtual = () => (location.hash.replace(/^#/, '').split('?')[0] || '/');

function irPara(destino) {
  if (location.hash === destino || (destino === '#/' && !location.hash)) navegar();
  else location.hash = destino;
}

// ---------- menu ----------
function atualizarMenu() {
  const caminho = caminhoAtual();
  const link = (destino, texto, ...extra) =>
    h('a', { href: destino, 'aria-current': caminho === destino.slice(1) ? 'page' : false }, texto, extra);

  const unidades = estado.unidades();
  const itens = [
    link('#/', 'Loja'),
    link('#/carrinho', 'Carrinho', unidades ? h('span', { class: 'contador', id: 'contador-carrinho' }, String(unidades)) : null),
  ];
  if (estado.usuario) itens.push(link('#/pedidos', 'Meus pedidos'), link('#/meus-dados', 'Meus dados'));
  if (estado.usuario?.papel === 'ADMIN') {
    itens.push(link('#/admin/estoque', 'Estoque'), link('#/admin/pedidos', 'Todos os pedidos'));
  }

  const conta = estado.usuario
    ? [
      h('span', { class: 'usuario', id: 'usuario-logado' },
        estado.usuario.nome, estado.usuario.papel === 'ADMIN' ? h('span', { class: 'emblema admin' }, 'ADMIN') : null),
      h('button', { type: 'button', class: 'link-botao', onclick: sair }, 'Sair'),
    ]
    : [link('#/entrar', 'Entrar'), link('#/cadastro', 'Criar conta')];

  menu.replaceChildren(h('div', { class: 'menu-links' }, itens), h('div', { class: 'menu-conta' }, conta));
}

async function sair() {
  await api.sair();                  // desloga a conta em todos os aparelhos
  estado.usuario = null;
  estado.limpar();
  estado.voltarPara = null;
  irPara('#/entrar');
  atualizarMenu();
  avisar('Você saiu da conta.', 'info');
}

// ---------- telas ----------
const mensagemTela = (titulo, texto, ...extra) =>
  h('section', { class: 'caixa estreita' }, h('h1', {}, titulo), h('p', {}, texto), extra);

function telaErro(e) {
  return h('section', { class: 'caixa estreita' },
    h('h1', {}, 'Não deu para carregar'),
    h('p', { class: 'erro-form', role: 'alert' }, e.message || 'Algo deu errado. Tente de novo.'),
    h('button', { type: 'button', class: 'btn', onclick: () => navegar({ foco: false }) }, 'Tentar de novo'));
}

// Marca no <body> qual rota terminou de desenhar (útil para os testes automáticos esperarem a tela certa).
const pronto = (caminho) => { document.body.dataset.rota = caminho; };

let versao = 0;
async function navegar({ foco = true } = {}) {
  const minha = ++versao;
  const caminho = caminhoAtual();
  const rota = rotas[caminho];
  delete document.body.dataset.rota;
  atualizarMenu();

  if (!rota) {
    raiz.replaceChildren(mensagemTela('Página não encontrada', 'Não encontramos essa página.', h('a', { class: 'btn', href: '#/' }, 'Voltar para a loja')));
    pronto(caminho);
    return;
  }
  if ((rota.login || rota.admin) && !estado.usuario) {
    estado.voltarPara = `#${caminho}`;
    avisar('Entre na sua conta para continuar.', 'info');
    irPara('#/entrar');
    return;
  }
  if (rota.soVisitante && estado.usuario) {
    irPara('#/');
    return;
  }
  if (rota.admin && estado.usuario.papel !== 'ADMIN') {
    raiz.replaceChildren(mensagemTela('Acesso restrito', 'Esta área é só para quem administra a loja.', h('a', { class: 'btn', href: '#/' }, 'Voltar para a loja')));
    pronto(caminho);
    return;
  }

  raiz.setAttribute('aria-busy', 'true');
  raiz.replaceChildren(h('p', { class: 'carregando' }, 'Carregando…'));
  try {
    const conteudo = await rota.tela(ctx);
    if (minha !== versao) return;            // o usuário já foi para outra tela
    raiz.replaceChildren(conteudo);
  } catch (e) {
    if (minha !== versao || e.status === 401) return;   // 401: a sessão acabou e o aviso já foi dado
    raiz.replaceChildren(telaErro(e));
  } finally {
    if (minha === versao) {
      raiz.removeAttribute('aria-busy');
      document.title = `${rota.titulo} | A3 Estoque`;
      if (foco) raiz.focus({ preventScroll: true });
      pronto(caminho);
    }
  }
}

const ctx = {
  api,
  estado,
  irPara,
  recarregar: () => navegar({ foco: false }),
  sessaoMudou: atualizarMenu,
};

// Sessão que acaba de vez (refresh recusado): volta para o login.
api.aoExpirar = () => {
  const caminho = caminhoAtual();
  const rota = rotas[caminho];
  estado.usuario = null;
  atualizarMenu();
  avisar('Sua sessão expirou. Entre novamente.', 'erro');
  if (rota && (rota.login || rota.admin)) {
    estado.voltarPara = `#${caminho}`;
    irPara('#/entrar');
  }
};

async function iniciar() {
  estado.usuario = await api.restaurarSessao();     // F5 não derruba a sessão
  window.addEventListener('hashchange', () => navegar());
  navegar();
}
iniciar();
