// Peças reutilizáveis: avisos, janelas de confirmação e de formulário, selos de status.
import { h } from './util.js';

// ---------- aviso (toast) ----------
let temporizador;
export function avisar(texto, tipo = 'ok') {
  const area = document.getElementById('avisos');
  if (!area) return;
  const aviso = h('p', { class: `aviso ${tipo}`, role: tipo === 'erro' ? 'alert' : 'status' }, texto);
  area.replaceChildren(aviso);
  clearTimeout(temporizador);
  temporizador = setTimeout(() => aviso.remove(), tipo === 'erro' ? 9000 : 5000);
}

// ---------- janelas ----------
function abrirDialogo(conteudo, idTitulo) {
  const dialogo = h('dialog', { 'aria-labelledby': idTitulo }, conteudo);
  dialogo.addEventListener('close', () => dialogo.remove());
  document.body.append(dialogo);
  dialogo.showModal();
  return dialogo;
}

export function confirmar({ titulo, texto, botao = 'Confirmar', perigo = false }) {
  return new Promise((resolver) => {
    let resposta = false;
    const dialogo = abrirDialogo(
      h('div', {},
        h('h3', { id: 'dlg-titulo' }, titulo),
        h('p', {}, texto),
        h('div', { class: 'acoes' },
          h('button', { type: 'button', class: 'btn sec', onclick: () => dialogo.close() }, 'Voltar'),
          h('button', { type: 'button', class: `btn ${perigo ? 'perigo' : ''}`, onclick: () => { resposta = true; dialogo.close(); } }, botao))),
      'dlg-titulo',
    );
    dialogo.addEventListener('close', () => resolver(resposta));
  });
}

export function informar({ titulo, conteudo }) {
  const dialogo = abrirDialogo(
    h('div', {},
      h('h3', { id: 'dlg-titulo' }, titulo),
      conteudo,
      h('div', { class: 'acoes' }, h('button', { type: 'button', class: 'btn sec', onclick: () => dialogo.close() }, 'Fechar'))),
    'dlg-titulo',
  );
}

// Formulário em janela. `enviar(valores)` pode lançar Error: a mensagem aparece na própria janela
// e a janela continua aberta. Devolve true se salvou.
export function formulario({ titulo, dica, campos, botao = 'Salvar', enviar }) {
  return new Promise((resolver) => {
    let salvou = false;
    const erro = h('p', { class: 'erro-form', role: 'alert', hidden: true });
    const entradas = {};
    const linhas = campos.map((c) => {
      const entrada = h('input', { id: `f-${c.id}`, name: c.id, type: c.tipo || 'text', ...c.attrs });
      entradas[c.id] = entrada;
      return h('div', { class: 'campo' },
        h('label', { for: `f-${c.id}` }, c.rotulo),
        entrada,
        c.ajuda && h('small', {}, c.ajuda));
    });
    const botaoEnviar = h('button', { type: 'submit', class: 'btn' }, botao);
    const form = h('form', { novalidate: true },
      h('h3', { id: 'dlg-titulo' }, titulo),
      dica && h('p', { class: 'dica' }, dica),
      linhas,
      erro,
      h('div', { class: 'acoes' },
        h('button', { type: 'button', class: 'btn sec', onclick: () => dialogo.close() }, 'Cancelar'),
        botaoEnviar));
    const dialogo = abrirDialogo(form, 'dlg-titulo');
    form.addEventListener('submit', async (ev) => {
      ev.preventDefault();
      erro.hidden = true;
      const valores = {};
      for (const c of campos) {
        const entrada = entradas[c.id];
        valores[c.id] = entrada.type === 'checkbox' ? entrada.checked : entrada.value;
      }
      botaoEnviar.disabled = true;
      try {
        await enviar(valores);
        salvou = true;
        dialogo.close();
      } catch (e) {
        erro.textContent = e.message;
        erro.hidden = false;
      } finally {
        botaoEnviar.disabled = false;
      }
    });
    dialogo.addEventListener('close', () => resolver(salvou));
    entradas[campos[0].id].focus();
  });
}

// ---------- selo de status do pedido ----------
const ROTULOS = {
  PENDENTE: 'Pendente',
  CONFIRMADO: 'Confirmado',
  REJEITADO: 'Rejeitado',
  FALHOU: 'Falhou',
  CANCELADO: 'Cancelado',
};
export function emblema(status) {
  return h('span', { class: `emblema ${String(status).toLowerCase()}` }, ROTULOS[status] || status);
}
