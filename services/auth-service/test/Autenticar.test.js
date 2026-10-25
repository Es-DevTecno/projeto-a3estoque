const assert = require('node:assert/strict');
const { test } = require('node:test');

const { criarAutenticador } = require('../middlewares/autenticar');

test('exige formato Bearer estrito e rejeita tokens longos', async () => {
  let verificacoes = 0;
  const autenticar = criarAutenticador({
    verifyIdToken: async () => {
      verificacoes++;
      return { uid: 'usuario' };
    },
  });

  for (const authorization of ['Bearer token extra', 'Bearer ', `Bearer ${'x'.repeat(4097)}`]) {
    let status;
    await autenticar(
      { get: () => authorization },
      { status: (valor) => ({ json: () => { status = valor; } }) },
      () => assert.fail('Token malformado não deve autenticar')
    );
    assert.equal(status, 401);
  }
  assert.equal(verificacoes, 0);
});

test('valida token Bearer e solicita checagem de revogação', async () => {
  let argumentoRevogacao;
  const autenticar = criarAutenticador({
    verifyIdToken: async (_token, checarRevogado) => {
      argumentoRevogacao = checarRevogado;
      return { uid: 'usuario', papel: 'admin' };
    },
  });
  const req = { get: () => 'Bearer token-valido' };
  const res = { status: () => ({ json: () => assert.fail('Token válido não deve ser rejeitado') }) };
  let chamouNext = false;

  await autenticar(req, res, () => { chamouNext = true; });

  assert.equal(chamouNext, true);
  assert.equal(argumentoRevogacao, true);
  assert.equal(req.usuario.papel, 'admin');
});

test('nega token Firebase sem papel de usuário atribuído pelo sistema', async () => {
  const autenticar = criarAutenticador({
    verifyIdToken: async () => ({ uid: 'usuario' }),
  });
  let status;

  await autenticar(
    { get: () => 'Bearer token-sem-papel' },
    { status: (valor) => ({ json: () => { status = valor; } }) },
    () => assert.fail('Token sem papel não deve autenticar')
  );

  assert.equal(status, 401);
});

test('retorna 401 para erros conhecidos de token Firebase inválido', async () => {
  const autenticar = criarAutenticador({
    verifyIdToken: async () => {
      const erro = new Error('invalid token');
      erro.code = 'auth/invalid-id-token';
      throw erro;
    },
  });
  let status;

  await autenticar(
    { get: () => 'Bearer token' },
    { status: (valor) => ({ json: () => { status = valor; } }) },
    () => assert.fail('Token inválido não deve ser encaminhado como erro interno')
  );

  assert.equal(status, 401);
});

test('encaminha falhas inesperadas do Firebase para o middleware de erro', async () => {
  const falhaFirebase = new Error('Firebase indisponível');
  const autenticar = criarAutenticador({
    verifyIdToken: async () => { throw falhaFirebase; },
  });
  let erroEncaminhado;

  await autenticar(
    { get: () => 'Bearer token' },
    { status: () => ({ json: () => assert.fail('Falha do Firebase não deve ser mascarada como 401') }) },
    (erro) => { erroEncaminhado = erro; }
  );

  assert.equal(erroEncaminhado, falhaFirebase);
});
