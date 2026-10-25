const { initializeApp } = require('firebase-admin/app');
const { getAuth } = require('firebase-admin/auth');
const { papelValido } = require('../utils/papeis');

const auth = getAuth(initializeApp({ projectId: process.env.FIREBASE_PROJECT_ID }));
const ERROS_TOKEN_INVALIDO = new Set([
  'auth/argument-error',
  'auth/id-token-expired',
  'auth/id-token-revoked',
  'auth/invalid-id-token',
  'auth/user-disabled',
  'auth/user-not-found',
]);

async function autenticar(req, res, next) {
  const autorizacao = req.get('authorization') || '';
  const correspondencia = /^Bearer ([^\s]+)$/i.exec(autorizacao);
  const token = correspondencia?.[1];
  if (!token || token.length > 4096) return res.status(401).json({ erro: 'Token ausente' });
  try {
    const dados = await auth.verifyIdToken(token, true);
    if (!papelValido(dados.papel)) {
      return res.status(401).json({ erro: 'Token invalido ou expirado' });
    }
    req.usuario = { id: dados.uid, nome: dados.name, papel: dados.papel };
    next();
  } catch (erro) {
    if (ERROS_TOKEN_INVALIDO.has(erro.code)) {
      return res.status(401).json({ erro: 'Token invalido ou expirado' });
    }
    next(erro);
  }
}

function exigirPapel(...papeis) {
  return (req, res, next) =>
    papeis.includes(req.usuario?.papel) ? next() : res.status(403).json({ erro: 'Sem permissao' });
}

module.exports = { autenticar, exigirPapel };
