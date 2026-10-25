const { AppError } = require('../errors/AppError');

const LIMITE = 1_000_000;

function objeto(valor, campo = 'corpo') {
  if (!valor || typeof valor !== 'object' || Array.isArray(valor)) {
    throw new AppError(`${campo} invalido`);
  }
  return valor;
}

function inteiro(valor, campo, { min = 0, max = LIMITE } = {}) {
  const n = typeof valor === 'string' && valor.trim() !== '' ? Number(valor) : valor;
  if (!Number.isInteger(n) || n < min || n > max) {
    throw new AppError(`${campo} deve ser um numero inteiro entre ${min} e ${max}`);
  }
  return n;
}

function texto(valor, campo, { min = 1, max = 120 } = {}) {
  if (typeof valor !== 'string') throw new AppError(`${campo} e obrigatorio`);
  const v = valor.trim();
  if (v.length < min || v.length > max) throw new AppError(`${campo} deve ter entre ${min} e ${max} caracteres`);
  return v;
}

function sku(valor) {
  const v = texto(valor, 'sku', { max: 50 }).toUpperCase();
  if (!/^[A-Z0-9._-]+$/.test(v)) throw new AppError('sku so pode ter letras, numeros, ponto, hifen e _');
  return v;
}

module.exports = { objeto, inteiro, texto, sku, LIMITE };
