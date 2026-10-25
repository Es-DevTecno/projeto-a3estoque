const assert = require('node:assert/strict');
const { test } = require('node:test');

const { papelValido } = require('../utils/papeis');

test('aceita somente papéis atribuídos pelo sistema', () => {
  assert.equal(papelValido('admin'), true);
  assert.equal(papelValido('operador'), true);
  assert.equal(papelValido(undefined), false);
  assert.equal(papelValido(''), false);
  assert.equal(papelValido('superadmin'), false);
});
