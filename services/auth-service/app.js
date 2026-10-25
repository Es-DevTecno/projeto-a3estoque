const express = require('express');
const logger = require('morgan');

const AuthService = require('./services/AuthService');
const AuthController = require('./controllers/AuthController');
const indexRouter = require('./routes/index');
const authRouter = require('./routes/auth');
const { criarAutenticador } = require('./middlewares/autenticar');
const tratarErros = require('./middlewares/tratarErros');

const liberado = (req, res, next) => next();

function criarApp({ firebaseAuth, usuarioRepository, authGateway, exigirFirebaseOk = liberado,
  cadastroAberto = false, checarRevogado = true, log = true }) {
  const service = new AuthService({ firebaseAuth, usuarioRepository, authGateway, cadastroAberto });
  const controller = new AuthController(service);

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

  app.use('/', indexRouter);
  app.use('/', authRouter(controller, criarAutenticador(firebaseAuth, { checarRevogado }), exigirFirebaseOk));

  app.use((req, res) => res.status(404).json({ erro: 'Rota nao encontrada' }));
  app.use(tratarErros);
  return app;
}

module.exports = criarApp;
