// Estado da aplicação: quem está logado e o carrinho.
// O carrinho fica no sessionStorage (não tem nada sensível) para sobreviver ao F5.
const CHAVE = 'a3_carrinho';

function itemValido(i) {
  return i && typeof i.produtoId === 'string' && /^[A-Za-z0-9_-]{1,64}$/.test(i.produtoId)
    && Number.isInteger(i.quantidade) && i.quantidade >= 1 && i.quantidade <= 100
    && typeof i.nome === 'string' && typeof i.preco === 'number';
}

function lerCarrinho() {
  try {
    const lista = JSON.parse(sessionStorage.getItem(CHAVE) || '[]');
    return Array.isArray(lista) ? lista.filter(itemValido).slice(0, 20) : [];
  } catch {
    return [];
  }
}

export const estado = {
  usuario: null,        // { id, nome, email, papel } ou null
  voltarPara: null,     // para onde ir depois do login
  carrinho: lerCarrinho(),

  salvar() {
    try { sessionStorage.setItem(CHAVE, JSON.stringify(this.carrinho)); } catch { /* sem storage: vale só até o F5 */ }
  },

  // Regras do pedido no gateway: até 20 produtos diferentes, 1 a 100 unidades de cada.
  adicionar(produto, quantidade) {
    const maximo = Math.min(100, produto.quantidade);
    if (maximo < 1) return { ok: false, motivo: `${produto.nome} está esgotado.` };
    const atual = this.carrinho.find((i) => i.produtoId === produto.id);
    if (!atual && this.carrinho.length >= 20) {
      return { ok: false, motivo: 'O carrinho aceita até 20 produtos diferentes.' };
    }
    const desejado = (atual ? atual.quantidade : 0) + quantidade;
    const novo = Math.min(maximo, desejado);
    if (atual) {
      atual.quantidade = novo;
      atual.preco = produto.preco;
    } else {
      this.carrinho.push({ produtoId: produto.id, nome: produto.nome, preco: produto.preco, quantidade: novo });
    }
    this.salvar();
    return { ok: true, quantidade: novo, limitado: novo < desejado };
  },

  alterar(produtoId, quantidade) {
    const item = this.carrinho.find((i) => i.produtoId === produtoId);
    if (item) {
      item.quantidade = Math.max(1, Math.min(100, quantidade));
      this.salvar();
    }
  },

  remover(produtoId) {
    this.carrinho = this.carrinho.filter((i) => i.produtoId !== produtoId);
    this.salvar();
  },

  limpar() {
    this.carrinho = [];
    this.salvar();
  },

  unidades() { return this.carrinho.reduce((soma, i) => soma + i.quantidade, 0); },
  total() { return this.carrinho.reduce((soma, i) => soma + i.preco * i.quantidade, 0); },
};
