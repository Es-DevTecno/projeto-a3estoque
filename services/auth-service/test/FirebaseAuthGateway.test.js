const assert = require('node:assert/strict');
const { test } = require('node:test');

const FirebaseAuthGateway = require('../services/FirebaseAuthGateway');

test('rejeita resposta de sucesso que não contém JSON válido', async () => {
  const fetchOriginal = globalThis.fetch;
  globalThis.fetch = async () => new Response('not-json', { status: 200 });

  try {
    const gateway = new FirebaseAuthGateway('api-key');
    await assert.rejects(gateway.entrar('user@example.com', 'senha1234'), { status: 502 });
  } finally {
    globalThis.fetch = fetchOriginal;
  }
});

test('rejeita resposta JSON sem tokens necessários', async () => {
  const fetchOriginal = globalThis.fetch;
  globalThis.fetch = async () => new Response('{}', {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });

  try {
    const gateway = new FirebaseAuthGateway('api-key');
    await assert.rejects(gateway.entrar('user@example.com', 'senha1234'), { status: 502 });
  } finally {
    globalThis.fetch = fetchOriginal;
  }
});

test('não expõe mensagem bruta do Firebase para o cliente', async () => {
  const fetchOriginal = globalThis.fetch;
  globalThis.fetch = async () => new Response(JSON.stringify({
    error: { message: 'INTERNAL_ERROR private-upstream-detail' },
  }), { status: 500, headers: { 'Content-Type': 'application/json' } });

  try {
    const gateway = new FirebaseAuthGateway('api-key');
    await assert.rejects(
      gateway.entrar('user@example.com', 'senha1234'),
      (error) => error.status === 502 && !error.message.includes('private-upstream-detail')
    );
  } finally {
    globalThis.fetch = fetchOriginal;
  }
});
