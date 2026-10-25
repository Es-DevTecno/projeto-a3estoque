const PAPEIS = Object.freeze(['admin', 'operador']);

function papelValido(papel) {
  return PAPEIS.includes(papel);
}

module.exports = { papelValido };
