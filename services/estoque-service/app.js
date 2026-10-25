const os = require('os');
const express = require('express');
const logger = require('morgan');

const ProdutoRepository = require('./repositories/ProdutoRepository');
const OutboxRepository = require('./repositories/OutboxRepository');
const EstoqueService = require('./services/EstoqueService');
const ProdutoController = require('./controllers/ProdutoController');
const indexRouter = require('./routes/index');
const estoqueRouter = require('./routes/estoque');
const tratarErros = require('./middlewares/tratarErros');

function criarApp({ db, log = true }) {
  const service = new EstoqueService(db, new ProdutoRepository(db), new OutboxRepository());
  const controller = new ProdutoController(service);

  const app = express();
  app.disable('x-powered-by');

  app.use((req, res, next) => {
    res.set({
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
      'X-Frame-Options': 'DENY',
      'Referrer-Policy': 'no-referrer',
      'Permissions-Policy': 'camera=(), microphone=(), geolocation=()',
    });
    next();
  });
  if (log) app.use(logger('short'));
  app.use(express.json({ limit: '10kb' }));
  app.use((req, res, next) => { res.set('X-Instancia', os.hostname()); next(); });

  app.use('/', indexRouter);
  app.use('/', estoqueRouter(controller));

  app.use((req, res) => res.status(404).json({ erro: 'Rota nao encontrada' }));
  app.use(tratarErros);
  return app;
}

module.exports = criarApp;
