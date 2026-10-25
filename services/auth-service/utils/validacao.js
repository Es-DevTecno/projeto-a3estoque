const { AppError } = require('../errors/AppError');

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

function objeto(valor, campo = 'corpo') {
  if (!valor || typeof valor !== 'object' || Array.isArray(valor)) {
    throw new AppError(`${campo} invalido`);
  }
  return valor;
}

function texto(valor, campo, { min = 1, max = 200 } = {}) {
  if (typeof valor !== 'string') throw new AppError(`${campo} e obrigatorio`);
  const v = valor.trim();
  if (v.length < min || v.length > max) throw new AppError(`${campo} deve ter entre ${min} e ${max} caracteres`);
  return v;
}

function email(valor) {
  const v = texto(valor, 'email', { min: 6, max: 254 }).toLowerCase();
  if (!EMAIL.test(v)) throw new AppError('E-mail invalido');
  return v;
}

function emailLogin(valor) {
  try {
    return email(valor);
  } catch (erro) {
    if (erro instanceof AppError) return null;
    throw erro;
  }
}

function senhaForte(valor) {
  if (typeof valor !== 'string' || valor.length < 8 || valor.length > 128) {
    throw new AppError('A senha precisa ter entre 8 e 128 caracteres');
  }
  if (!/[A-Za-z]/.test(valor) || !/[0-9]/.test(valor)) {
    throw new AppError('A senha precisa ter letras e numeros');
  }
  return valor;
}

function senhaLogin(valor) {
  if (typeof valor !== 'string' || !valor || valor.length > 128) return null;
  return valor;
}

function uid(valor) {
  if (typeof valor !== 'string' || !/^[A-Za-z0-9]{1,128}$/.test(valor)) throw new AppError('id invalido');
  return valor;
}

module.exports = { objeto, texto, email, emailLogin, senhaForte, senhaLogin, uid };
