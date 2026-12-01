// Ferramentas pequenas de DOM e formatação.

// Monta um elemento. Texto sempre entra como nó de texto (nunca innerHTML),
// então um nome de produto como "<img onerror=...>" aparece escrito e não executa.
export function h(tag, atributos = {}, ...filhos) {
  const el = document.createElement(tag);
  for (const [chave, valor] of Object.entries(atributos || {})) {
    if (valor === false || valor == null) continue;
    if (chave === 'class') el.className = valor;
    else if (chave.startsWith('on') && typeof valor === 'function') el.addEventListener(chave.slice(2), valor);
    else if (valor === true) el.setAttribute(chave, '');
    else el.setAttribute(chave, valor);
  }
  for (const filho of filhos.flat(Infinity)) {
    if (filho == null || filho === false) continue;
    el.append(filho instanceof Node ? filho : document.createTextNode(String(filho)));
  }
  return el;
}

const formatadorMoeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
export const moeda = (valor) => formatadorMoeda.format(Number(valor) || 0);

// O gateway devolve datas de dois jeitos: texto ISO ("2026-12-01T10:00:00Z")
// ou o objeto do Firestore ({ seconds, nanos }). Aceita os dois.
export function formatarData(valor) {
  if (valor == null || valor === '') return '—';
  let data;
  if (typeof valor === 'object') {
    const segundos = valor.seconds ?? valor._seconds;
    data = segundos == null ? new Date(NaN) : new Date(segundos * 1000);
  } else {
    data = new Date(valor);
  }
  if (Number.isNaN(data.getTime())) return '—';
  return data.toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
}

export const esperar = (ms) => new Promise((resolver) => setTimeout(resolver, ms));

// Mostra só o começo do id para caber na tela.
export const idCurto = (id) => String(id || '').slice(0, 8);

// Número inteiro dentro de uma faixa, ou null se o texto não servir.
export function inteiro(texto, minimo, maximo) {
  const bruto = String(texto ?? '').trim();
  const n = Number(bruto);
  return bruto !== '' && Number.isInteger(n) && n >= minimo && n <= maximo ? n : null;
}
