const assert = require('node:assert/strict');
const { test } = require('node:test');

const EstoqueService = require('../services/EstoqueService');

test('rejeita corpo de produto nulo ou não-objeto', async () => {
  const service = new EstoqueService({}, {}, {});

  await assert.rejects(service.criarProduto(null), { status: 400 });
  await assert.rejects(service.criarProduto([]), { status: 400 });
});
