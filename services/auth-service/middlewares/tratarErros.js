const { AppError } = require('../errors/AppError');

module.exports = function tratarErros(err, req, res, next) {
  if (err instanceof AppError) return res.status(err.status).json({ erro: err.message });
  if (err.type === 'entity.too.large') return res.status(413).json({ erro: 'Requisicao grande demais' });
  if (err.type === 'entity.parse.failed') return res.status(400).json({ erro: 'JSON invalido' });
  console.error(`[${req.headers['x-request-id'] || '-'}]`, err);
  res.status(500).json({ erro: 'Erro interno' });
};
