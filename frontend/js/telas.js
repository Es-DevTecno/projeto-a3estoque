// Todas as telas. Cada uma recebe o `ctx` do app.js e devolve um elemento (pode ser assíncrona).
// Regra de segurança do front: esconder um menu é só conforto. Quem garante o acesso é o gateway
// e o serviço (401 sem token, 403 para quem não é ADMIN).
import { h, moeda, formatarData, esperar, idCurto, inteiro } from './util.js';
import { avisar, confirmar, formulario, informar, emblema } from './componentes.js';
import { produtosExemplo } from './exemplos.js';

const cabecalho = (titulo, subtitulo, ...acoes) =>
  h('div', { class: 'titulo-tela' },
    h('div', {}, h('h1', {}, titulo), subtitulo && h('p', { class: 'sub' }, subtitulo)),
    acoes.length ? h('div', { class: 'barra' }, acoes) : null);

const mostrarErro = (elemento, texto) => {
  elemento.textContent = texto;
  elemento.hidden = false;
};

function campo(id, rotulo, atributos = {}, ajuda) {
  const entrada = h('input', { id, name: id, ...atributos });
  return {
    entrada,
    caixa: h('div', { class: 'campo' }, h('label', { for: id }, rotulo), entrada, ajuda && h('small', {}, ajuda)),
  };
}

// ====================================================================
// Entrar e criar conta
// ====================================================================
export function entrar(ctx) {
  const { api, estado } = ctx;
  const erro = h('p', { class: 'erro-form', role: 'alert', hidden: true });
  const email = campo('email', 'E-mail', { type: 'email', autocomplete: 'username', required: true });
  const senha = campo('senha', 'Senha', { type: 'password', autocomplete: 'current-password', required: true });
  const botao = h('button', { type: 'submit', class: 'btn' }, 'Entrar');

  const form = h('form', { class: 'caixa estreita', novalidate: true },
    h('h1', {}, 'Entrar'),
    email.caixa,
    senha.caixa,
    erro,
    botao,
    h('p', { class: 'rodape-form' }, 'Ainda não tem conta? ', h('a', { href: '#/cadastro' }, 'Criar conta')));

  form.addEventListener('submit', async (ev) => {
    ev.preventDefault();
    erro.hidden = true;
    if (!email.entrada.value.trim() || !senha.entrada.value) {
      mostrarErro(erro, 'Digite seu e-mail e sua senha.');
      return;
    }
    botao.disabled = true;
    try {
      estado.usuario = await api.entrar(email.entrada.value.trim(), senha.entrada.value);
      senha.entrada.value = '';
      ctx.sessaoMudou();
      avisar(`Bem-vindo, ${estado.usuario.nome}!`);
      const destino = estado.voltarPara || '#/';
      estado.voltarPara = null;
      ctx.irPara(destino);
    } catch (e) {
      mostrarErro(erro, e.message);
    } finally {
      botao.disabled = false;
    }
  });
  return form;
}

export function cadastro(ctx) {
  const { api, estado } = ctx;
  const erro = h('p', { class: 'erro-form', role: 'alert', hidden: true });
  const nome = campo('nome', 'Nome', { type: 'text', autocomplete: 'name', maxlength: 100, required: true });
  const email = campo('email', 'E-mail', { type: 'email', autocomplete: 'username', maxlength: 254, required: true });
  const senha = campo('senha', 'Senha',
    { type: 'password', autocomplete: 'new-password', maxlength: 128, required: true },
    'De 8 a 128 caracteres, com letras e números.');
  const termos = h('input', { id: 'termos', type: 'checkbox' });
  const marketing = h('input', { id: 'marketing', type: 'checkbox' });
  const botao = h('button', { type: 'submit', class: 'btn' }, 'Criar conta');

  const form = h('form', { class: 'caixa estreita', novalidate: true },
    h('h1', {}, 'Criar conta'),
    nome.caixa,
    email.caixa,
    senha.caixa,
    h('div', { class: 'campo marcar' }, termos,
      h('label', { for: 'termos' }, 'Li e aceito os termos de uso e a política de privacidade (LGPD).')),
    h('div', { class: 'campo marcar' }, marketing,
      h('label', { for: 'marketing' }, 'Quero receber novidades por e-mail (opcional).')),
    erro,
    botao,
    h('p', { class: 'rodape-form' }, 'Já tem conta? ', h('a', { href: '#/entrar' }, 'Entrar')));

  form.addEventListener('submit', async (ev) => {
    ev.preventDefault();
    erro.hidden = true;
    const dados = {
      nome: nome.entrada.value.trim(),
      email: email.entrada.value.trim(),
      senha: senha.entrada.value,
      aceiteTermos: termos.checked,
      aceiteMarketing: marketing.checked,
    };
    // O gateway valida de novo; aqui é só para responder rápido.
    if (dados.nome.length < 2 || dados.nome.length > 100) return mostrarErro(erro, 'O nome precisa ter de 2 a 100 caracteres.');
    if (!/^\S+@\S+\.\S+$/.test(dados.email)) return mostrarErro(erro, 'Esse e-mail não parece válido. Confira se digitou certo.');
    if (dados.senha.length < 8 || dados.senha.length > 128) return mostrarErro(erro, 'A senha precisa ter de 8 a 128 caracteres.');
    if (!/[A-Za-z]/.test(dados.senha) || !/[0-9]/.test(dados.senha)) return mostrarErro(erro, 'A senha precisa ter letras e números.');
    if (!dados.aceiteTermos) return mostrarErro(erro, 'É preciso aceitar os termos de uso e a política de privacidade.');

    botao.disabled = true;
    try {
      await api.cadastrar(dados);
      estado.usuario = await api.entrar(dados.email, dados.senha);   // o cadastro não devolve token
      ctx.sessaoMudou();
      avisar(estado.usuario.papel === 'ADMIN'
        ? `Conta criada. Você entrou como ADMIN, ${estado.usuario.nome}.`
        : `Conta criada. Bem-vindo, ${estado.usuario.nome}!`);
      const destino = estado.voltarPara || '#/';
      estado.voltarPara = null;
      ctx.irPara(destino);
    } catch (e) {
      mostrarErro(erro, e.message);
    } finally {
      botao.disabled = false;
    }
    return undefined;
  });
  return form;
}

// ====================================================================
// Vitrine e carrinho
// ====================================================================
const textoEstoque = (p) => (p.quantidade <= 0 ? 'Esgotado' : `${p.quantidade} em estoque`);

function cartaoProduto(p, ctx) {
  const { estado } = ctx;
  const esgotado = p.quantidade <= 0;
  const poucas = !esgotado && p.quantidade <= p.estoqueMinimo;
  const quantidade = h('input', {
    type: 'number', min: 1, max: Math.max(1, Math.min(100, p.quantidade)), step: 1, value: 1,
    'aria-label': `Quantidade de ${p.nome}`, disabled: esgotado,
  });
  const botao = h('button', { type: 'button', class: 'btn', disabled: esgotado }, 'Adicionar ao carrinho');
  botao.addEventListener('click', () => {
    const n = inteiro(quantidade.value, 1, 100);
    if (n === null) return avisar('Escolha entre 1 e 100 unidades.', 'erro');
    const r = estado.adicionar(p, n);
    if (!r.ok) return avisar(r.motivo, 'erro');
    ctx.sessaoMudou();
    return r.limitado
      ? avisar(`Só há ${p.quantidade} em estoque: o carrinho ficou com ${r.quantidade}.`, 'info')
      : avisar(`${p.nome} adicionado ao carrinho.`);
  });
  return h('article', { class: `produto${esgotado ? ' esgotado' : ''}` },
    h('h3', {}, p.nome),
    p.descricao && h('p', { class: 'descricao' }, p.descricao),
    h('p', { class: 'preco' }, moeda(p.preco)),
    h('p', { class: `estoque${poucas ? ' pouco' : ''}` }, textoEstoque(p), poucas && h('span', { class: 'emblema pendente' }, 'Poucas unidades')),
    h('div', { class: 'comprar' }, quantidade, botao));
}

export async function vitrine(ctx) {
  const produtos = await ctx.api.produtos();
  const lista = h('div', { class: 'grade' });
  const vazio = h('p', { class: 'vazio', hidden: true });
  const busca = h('input', { type: 'search', id: 'busca', placeholder: 'Pesquisar produto…', 'aria-label': 'Pesquisar produto' });

  const desenhar = () => {
    const termo = busca.value.toLowerCase().trim();
    const visiveis = produtos.filter((p) => !termo || String(p.nome).toLowerCase().includes(termo));
    lista.replaceChildren(...visiveis.map((p) => cartaoProduto(p, ctx)));
    vazio.hidden = visiveis.length > 0;
    vazio.textContent = produtos.length ? 'Nenhum produto corresponde à pesquisa.' : 'Nenhum produto cadastrado ainda.';
  };
  busca.addEventListener('input', desenhar);
  desenhar();

  return h('section', {},
    cabecalho('Produtos', 'Escolha os produtos e finalize no carrinho.',
      h('button', { type: 'button', class: 'btn sec', onclick: () => ctx.recarregar() }, '↻ Atualizar')),
    h('div', { class: 'filtros' }, busca),
    lista,
    vazio,
    !produtos.length && ctx.estado.usuario?.papel === 'ADMIN'
      ? h('p', { class: 'vazio' }, h('a', { class: 'btn', href: '#/admin/estoque' }, 'Cadastrar produtos'))
      : null);
}

export function carrinho(ctx) {
  const { api, estado } = ctx;
  if (!estado.carrinho.length) {
    return h('section', {},
      cabecalho('Carrinho'),
      h('p', { class: 'vazio' }, 'Seu carrinho está vazio.'),
      h('a', { class: 'btn', href: '#/' }, 'Ver produtos'));
  }

  const erro = h('p', { class: 'erro-form', role: 'alert', hidden: true });
  const linhas = estado.carrinho.map((item) => {
    const quantidade = h('input', {
      type: 'number', min: 1, max: 100, step: 1, value: item.quantidade, 'aria-label': `Quantidade de ${item.nome}`,
    });
    quantidade.addEventListener('change', () => {
      const n = inteiro(quantidade.value, 1, 100);
      if (n === null) { avisar('Escolha entre 1 e 100 unidades.', 'erro'); quantidade.value = item.quantidade; return; }
      estado.alterar(item.produtoId, n);
      ctx.sessaoMudou();
      ctx.recarregar();
    });
    return h('tr', {},
      h('td', {}, item.nome),
      h('td', { class: 'num' }, moeda(item.preco)),
      h('td', { class: 'num' }, quantidade),
      h('td', { class: 'num' }, moeda(item.preco * item.quantidade)),
      h('td', {}, h('button', {
        type: 'button', class: 'btn sec pequeno', 'aria-label': `Remover ${item.nome}`,
        onclick: () => { estado.remover(item.produtoId); ctx.sessaoMudou(); ctx.recarregar(); },
      }, 'Remover')));
  });

  const finalizar = h('button', { type: 'button', class: 'btn' }, 'Finalizar pedido');
  finalizar.addEventListener('click', async () => {
    erro.hidden = true;
    if (!estado.usuario) {
      estado.voltarPara = '#/carrinho';
      avisar('Entre na sua conta para finalizar o pedido.', 'info');
      ctx.irPara('#/entrar');
      return;
    }
    finalizar.disabled = true;
    try {
      const pedido = await api.criarPedido(estado.carrinho.map(({ produtoId, quantidade }) => ({ produtoId, quantidade })));
      if (pedido.status === 'CONFIRMADO') {
        estado.limpar();
        avisar(`Pedido confirmado! Total ${moeda(pedido.total)}.`);
      } else {
        estado.limpar();
        avisar(`Pedido ${String(pedido.status).toLowerCase()}${pedido.motivo ? `: ${pedido.motivo}` : ''}`, 'erro');
      }
      ctx.sessaoMudou();
      ctx.irPara('#/pedidos');
    } catch (e) {
      if (e.status === 401) return;          // a sessão acabou: o app já levou para a tela de entrar
      mostrarErro(erro, e.status === 409 ? `Sem estoque suficiente: ${e.message}` : e.message);
      finalizar.disabled = false;
    }
  });

  return h('section', {},
    cabecalho('Carrinho', `${estado.unidades()} unidade(s) em ${estado.carrinho.length} produto(s).`),
    h('div', { class: 'tabela-rolagem' },
      h('table', {},
        h('caption', { class: 'sr-only' }, 'Itens do carrinho'),
        h('thead', {}, h('tr', {}, ['Produto', 'Preço', 'Quantidade', 'Subtotal', ''].map((t, i) => h('th', { class: i > 0 && i < 4 ? 'num' : '' }, t)))),
        h('tbody', {}, linhas))),
    h('p', { class: 'total' }, 'Total: ', h('strong', { id: 'total-carrinho' }, moeda(estado.total()))),
    h('p', { class: 'dica' }, 'O preço final e o estoque são conferidos pelo servidor na hora de finalizar.'),
    erro,
    h('div', { class: 'barra' },
      h('button', {
        type: 'button', class: 'btn sec',
        onclick: () => { estado.limpar(); ctx.sessaoMudou(); ctx.recarregar(); },
      }, 'Esvaziar carrinho'),
      finalizar));
}

// ====================================================================
// Pedidos (do cliente e, para ADMIN, de todos)
// ====================================================================
function cartaoPedido(p, { ctx, podeCancelar }) {
  const { api } = ctx;
  let botaoCancelar = null;
  if (podeCancelar && p.status === 'CONFIRMADO') {
    botaoCancelar = h('button', { type: 'button', class: 'btn perigo-sec' }, 'Cancelar pedido');
    botaoCancelar.addEventListener('click', async () => {
      const ok = await confirmar({
        titulo: 'Cancelar este pedido?',
        texto: 'Os produtos voltam para o estoque.',
        botao: 'Cancelar pedido',
        perigo: true,
      });
      if (!ok) return;
      botaoCancelar.disabled = true;
      try {
        await api.cancelarPedido(p.id);
        avisar('Pedido cancelado. O estoque volta em 1 a 3 segundos…', 'info');
        await esperar(2000);                       // o worker devolve o estoque pela mensageria, sem pressa
        const primeiro = (p.itens || [])[0];
        if (primeiro) {
          try {
            const produto = await api.produto(primeiro.produtoId);
            avisar(`Estoque devolvido: ${produto.nome} agora tem ${produto.quantidade} unidade(s).`);
          } catch { /* o produto pode ter saído do catálogo */ }
        }
        ctx.recarregar();
      } catch (e) {
        if (e.status !== 401) avisar(e.message, 'erro');
        botaoCancelar.disabled = false;
      }
    });
  }
  return h('article', { class: 'pedido' },
    h('header', {},
      h('h3', {}, 'Pedido ', h('code', {}, idCurto(p.id))),
      emblema(p.status),
      h('span', { class: 'data' }, formatarData(p.criadoEm))),
    h('ul', { class: 'itens' }, (p.itens || []).map((i) =>
      h('li', {}, h('span', {}, `${i.quantidade} × ${i.nome}`), h('span', {}, moeda(i.precoUnitario * i.quantidade))))),
    p.motivo && h('p', { class: 'motivo' }, p.motivo),
    h('footer', {}, h('strong', {}, 'Total ', moeda(p.total)), botaoCancelar));
}

async function listaPedidos(ctx, { todos }) {
  const pedidos = (await ctx.api.pedidos({ todos }))
    .slice()
    .sort((a, b) => String(b.criadoEm || '').localeCompare(String(a.criadoEm || '')));
  return h('section', {},
    cabecalho(todos ? 'Todos os pedidos' : 'Meus pedidos', todos ? 'Visão do administrador.' : 'Acompanhe e cancele seus pedidos.',
      h('button', { type: 'button', class: 'btn sec', onclick: () => ctx.recarregar() }, '↻ Atualizar')),
    pedidos.length
      ? h('div', { class: 'lista-pedidos' }, pedidos.map((p) => cartaoPedido(p, { ctx, podeCancelar: !todos })))
      : h('p', { class: 'vazio' }, todos ? 'Nenhum pedido ainda.' : 'Você ainda não fez pedidos.'));
}
export const pedidos = (ctx) => listaPedidos(ctx, { todos: false });
export const adminPedidos = (ctx) => listaPedidos(ctx, { todos: true });

// ====================================================================
// Meus dados (LGPD)
// ====================================================================
export async function meusDados(ctx) {
  const { api, estado } = ctx;
  const d = await api.meusDados();

  const linhas = [
    ['Controlador dos dados', d.controlador],
    ['Finalidade', d.finalidade],
    ['Nome', d.nome],
    ['E-mail', d.email],
    ['Perfil', d.papel],
    ['Conta criada em', formatarData(d.criadoEm)],
    ['Versão dos termos', d.versaoTermos],
    ['Termos aceitos em', formatarData(d.termosAceitosEm)],
    ['Marketing', d.aceitaMarketing ? 'Autorizado' : 'Não autorizado'],
  ];

  // corrigir o nome
  const nome = campo('novo-nome', 'Nome', { type: 'text', maxlength: 100, value: d.nome || '' });
  const erroNome = h('p', { class: 'erro-form', role: 'alert', hidden: true });
  const formNome = h('form', { class: 'caixa', novalidate: true },
    h('h2', {}, 'Corrigir meus dados'), nome.caixa, erroNome, h('button', { type: 'submit', class: 'btn' }, 'Salvar nome'));
  formNome.addEventListener('submit', async (ev) => {
    ev.preventDefault();
    erroNome.hidden = true;
    const novo = nome.entrada.value.trim();
    if (novo.length < 2 || novo.length > 100) return mostrarErro(erroNome, 'O nome precisa ter de 2 a 100 caracteres.');
    try {
      estado.usuario = await api.atualizarNome(novo);
      ctx.sessaoMudou();
      avisar('Nome atualizado.');
      ctx.recarregar();
    } catch (e) {
      if (e.status !== 401) mostrarErro(erroNome, e.message);
    }
    return undefined;
  });

  // consentimento de marketing
  const marketing = h('input', { id: 'consentimento', type: 'checkbox', checked: !!d.aceitaMarketing });
  const formMarketing = h('form', { class: 'caixa', novalidate: true },
    h('h2', {}, 'Consentimento'),
    h('div', { class: 'campo marcar' }, marketing, h('label', { for: 'consentimento' }, 'Quero receber novidades por e-mail.')),
    h('button', { type: 'submit', class: 'btn' }, 'Salvar consentimento'));
  formMarketing.addEventListener('submit', async (ev) => {
    ev.preventDefault();
    try {
      await api.consentimento(marketing.checked);
      avisar(marketing.checked ? 'Marketing autorizado.' : 'Marketing revogado.');
      ctx.recarregar();
    } catch (e) {
      if (e.status !== 401) avisar(e.message, 'erro');
    }
  });

  // exportar e excluir
  const baixar = h('button', { type: 'button', class: 'btn sec' }, 'Baixar meus dados (JSON)');
  baixar.addEventListener('click', async () => {
    try {
      const atuais = await api.meusDados();
      const arquivo = new Blob([JSON.stringify(atuais, null, 2)], { type: 'application/json' });
      const endereco = URL.createObjectURL(arquivo);
      const link = h('a', { href: endereco, download: 'meus-dados-a3.json' });
      document.body.append(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(endereco), 1000);
    } catch (e) {
      if (e.status !== 401) avisar(e.message, 'erro');
    }
  });

  const excluir = h('button', { type: 'button', class: 'btn perigo' }, 'Excluir minha conta');
  excluir.addEventListener('click', async () => {
    const ok = await confirmar({
      titulo: 'Excluir a conta?',
      texto: 'A conta é apagada de vez e não dá para desfazer. Seus pedidos continuam no sistema, mas anonimizados.',
      botao: 'Excluir minha conta',
      perigo: true,
    });
    if (!ok) return;
    try {
      await api.excluirConta();
      estado.usuario = null;
      estado.limpar();
      ctx.sessaoMudou();
      ctx.irPara('#/entrar');
      avisar('Conta excluída. Seus pedidos foram anonimizados.', 'info');
    } catch (e) {
      if (e.status !== 401) avisar(e.message, 'erro');
    }
  });

  return h('section', {},
    cabecalho('Meus dados', 'Tudo o que o sistema guarda sobre você (LGPD).'),
    h('dl', { class: 'dados' }, linhas.flatMap(([rotulo, valor]) => [h('dt', {}, rotulo), h('dd', {}, valor ?? '—')])),
    h('div', { class: 'duas-colunas' }, formNome, formMarketing),
    h('div', { class: 'caixa' },
      h('h2', {}, 'Seus direitos'),
      h('p', { class: 'dica' }, 'Você pode levar uma cópia dos seus dados ou apagar a conta quando quiser.'),
      h('div', { class: 'barra' }, baixar, excluir)));
}

// ====================================================================
// Admin: estoque
// ====================================================================
function lerProduto(v, { comQuantidade }) {
  const nome = v.nome.trim();
  if (!nome || nome.length > 120) throw new Error('Dê um nome ao produto (até 120 caracteres).');
  if (v.descricao.length > 500) throw new Error('A descrição pode ter até 500 caracteres.');
  const preco = Number(v.preco);
  if (v.preco.trim() === '' || !Number.isFinite(preco) || preco < 0 || preco > 1000000) {
    throw new Error('O preço precisa estar entre 0 e 1.000.000.');
  }
  const minimo = inteiro(v.estoqueMinimo, 0, 1000000);
  if (minimo === null) throw new Error('O estoque mínimo precisa ser um número inteiro, zero ou maior.');
  const corpo = { nome, descricao: v.descricao.trim() || undefined, preco, estoqueMinimo: minimo };
  if (comQuantidade) {
    const inicial = inteiro(v.quantidadeInicial, 0, 1000000);
    if (inicial === null) throw new Error('A quantidade inicial precisa ser um número inteiro, zero ou maior.');
    corpo.quantidadeInicial = inicial;
  }
  return corpo;
}

function camposProduto(p, { comQuantidade }) {
  const lista = [
    { id: 'nome', rotulo: 'Nome', attrs: { maxlength: 120, required: true, value: p?.nome ?? '' } },
    { id: 'descricao', rotulo: 'Descrição (opcional)', attrs: { maxlength: 500, value: p?.descricao ?? '' } },
    { id: 'preco', rotulo: 'Preço (R$)', tipo: 'number', attrs: { min: 0, max: 1000000, step: '0.01', required: true, value: p?.preco ?? '' } },
  ];
  if (comQuantidade) {
    lista.push({ id: 'quantidadeInicial', rotulo: 'Quantidade inicial', tipo: 'number', attrs: { min: 0, max: 1000000, step: 1, value: 0 } });
  }
  lista.push({ id: 'estoqueMinimo', rotulo: 'Estoque mínimo', tipo: 'number', attrs: { min: 0, max: 1000000, step: 1, value: p?.estoqueMinimo ?? 0 } });
  return lista;
}

export async function adminEstoque(ctx) {
  const { api } = ctx;
  const produtos = await api.produtos();

  const novo = async () => {
    const salvou = await formulario({
      titulo: 'Novo produto',
      campos: camposProduto(null, { comQuantidade: true }),
      botao: 'Cadastrar',
      enviar: async (v) => { await api.criarProduto(lerProduto(v, { comQuantidade: true })); },
    });
    if (salvou) { avisar('Produto cadastrado.'); ctx.recarregar(); }
  };

  // Grava os produtos de exemplo, um por um, pela API (só ADMIN). Pula nome que já existe, então não duplica.
  const exemplos = async (botaoExemplos) => {
    const jaTem = new Set(produtos.map((p) => String(p.nome).toLowerCase()));
    const novos = produtosExemplo.filter((p) => !jaTem.has(p.nome.toLowerCase()));
    if (!novos.length) { avisar('Os produtos de exemplo já estão cadastrados.', 'info'); return; }
    const ok = await confirmar({
      titulo: 'Cadastrar produtos de exemplo?',
      texto: `Vamos cadastrar ${novos.length} ${novos.length === 1 ? 'produto' : 'produtos'} para você começar: ${novos.map((p) => p.nome).join(', ')}. Depois você pode editar ou remover qualquer um.`,
      botao: 'Cadastrar',
    });
    if (!ok) return;
    botaoExemplos.disabled = true;
    let feitos = 0;
    try {
      for (const p of novos) {
        botaoExemplos.textContent = `Cadastrando ${feitos + 1} de ${novos.length}…`;
        await api.criarProduto(p);
        feitos += 1;
      }
      avisar(`${feitos} produtos de exemplo cadastrados.`);
    } catch (e) {
      if (e.status !== 401) {
        const parcial = feitos ? `Cadastrei ${feitos} de ${novos.length}. ` : '';
        const resto = feitos ? ' Cadastre o restante em “+ Novo produto”.' : ' Tente de novo.';
        avisar(`${parcial}Não consegui cadastrar "${novos[feitos].nome}": ${e.message}${resto}`, 'erro');
      }
    }
    ctx.recarregar();
  };

  const editar = async (p) => {
    const salvou = await formulario({
      titulo: `Editar ${p.nome}`,
      dica: 'O saldo só muda por entrada de mercadoria ou por compra.',
      campos: camposProduto(p, { comQuantidade: false }),
      enviar: async (v) => { await api.editarProduto(p.id, lerProduto(v, { comQuantidade: false })); },
    });
    if (salvou) { avisar('Produto atualizado.'); ctx.recarregar(); }
  };

  const entrada = async (p) => {
    const salvou = await formulario({
      titulo: `Entrada de mercadoria: ${p.nome}`,
      campos: [{ id: 'quantidade', rotulo: 'Quantidade recebida', tipo: 'number', attrs: { min: 1, max: 1000000, step: 1, value: 1, required: true } }],
      botao: 'Registrar entrada',
      enviar: async (v) => {
        const n = inteiro(v.quantidade, 1, 1000000);
        if (n === null) throw new Error('Escolha uma quantidade entre 1 e 1.000.000.');
        await api.entrada(p.id, n);
      },
    });
    if (salvou) { avisar('Entrada registrada.'); ctx.recarregar(); }
  };

  const historico = async (p) => {
    try {
      const lista = await api.movimentacoes(p.id);
      informar({
        titulo: `Histórico de ${p.nome}`,
        conteudo: lista.length
          ? h('div', { class: 'tabela-rolagem' }, h('table', {},
            h('thead', {}, h('tr', {}, ['Quando', 'Tipo', 'Qtd', 'Saldo', 'Pedido'].map((t) => h('th', {}, t)))),
            h('tbody', {}, lista.map((m) => h('tr', {},
              h('td', {}, formatarData(m.data)),
              h('td', {}, m.tipo),
              h('td', { class: 'num' }, m.quantidade),
              h('td', { class: 'num' }, m.saldoDepois),
              h('td', {}, m.pedidoId ? idCurto(m.pedidoId) : '—'))))))
          : h('p', { class: 'vazio' }, 'Nenhuma movimentação.'),
      });
    } catch (e) {
      if (e.status !== 401) avisar(e.message, 'erro');
    }
  };

  const remover = async (p) => {
    const ok = await confirmar({
      titulo: `Remover ${p.nome}?`,
      texto: 'O produto some do catálogo, mas o histórico de movimentações fica guardado.',
      botao: 'Remover produto',
      perigo: true,
    });
    if (!ok) return;
    try {
      await api.removerProduto(p.id);
      avisar('Produto removido do catálogo.');
      ctx.recarregar();
    } catch (e) {
      if (e.status !== 401) avisar(e.message, 'erro');
    }
  };

  const botao = (texto, rotulo, acao, classe = 'btn sec pequeno') =>
    h('button', { type: 'button', class: classe, 'aria-label': rotulo, onclick: acao }, texto);

  const linhas = produtos.map((p) => {
    const baixo = p.quantidade <= p.estoqueMinimo;
    return h('tr', {},
      h('td', {}, p.nome),
      h('td', { class: 'num' }, moeda(p.preco)),
      h('td', { class: 'num' }, p.quantidade),
      h('td', { class: 'num' }, p.estoqueMinimo),
      h('td', { class: baixo ? 'alerta' : 'normal' }, baixo ? 'Estoque baixo' : 'Normal'),
      h('td', { class: 'acoes-linha' },
        botao('Entrada', `Entrada de ${p.nome}`, () => entrada(p)),
        botao('Editar', `Editar ${p.nome}`, () => editar(p)),
        botao('Histórico', `Histórico de ${p.nome}`, () => historico(p)),
        botao('Remover', `Remover ${p.nome}`, () => remover(p), 'btn perigo-sec pequeno')));
  });

  return h('section', {},
    cabecalho('Estoque', 'Cadastre produtos e registre a entrada de mercadoria.',
      h('button', { type: 'button', class: 'btn', onclick: novo }, '+ Novo produto'),
      h('a', { class: 'btn sec', href: 'dashboard.html' }, 'Painel de indicadores')),
    produtos.length
      ? h('div', { class: 'tabela-rolagem' }, h('table', {},
        h('caption', { class: 'sr-only' }, 'Produtos cadastrados'),
        h('thead', {}, h('tr', {}, ['Produto', 'Preço', 'Quantidade', 'Mínimo', 'Situação', 'Ações'].map((t, i) => h('th', { class: i > 0 && i < 4 ? 'num' : '' }, t)))),
        h('tbody', {}, linhas)))
      : vazioEstoque(exemplos));
}

function vazioEstoque(exemplos) {
  const botao = h('button', { type: 'button', class: 'btn sec', id: 'exemplos', onclick: () => exemplos(botao) }, 'Cadastrar produtos de exemplo');
  return h('div', { class: 'caixa vazio-admin' },
    h('p', { class: 'vazio' }, 'Nenhum produto cadastrado ainda.'),
    h('p', { class: 'dica' }, 'Cadastre um de cada vez em “+ Novo produto” ou comece com alguns de exemplo, ótimo para testar e apresentar.'),
    botao);
}
