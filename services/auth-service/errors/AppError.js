class AppError extends Error {
  constructor(mensagem, status = 400) {
    super(mensagem);
    this.name = 'AppError';
    this.status = status;
  }
}

class NaoEncontradoError extends AppError {
  constructor(mensagem = 'Recurso nao encontrado') { super(mensagem, 404); }
}

class NaoAutorizadoError extends AppError {
  constructor(mensagem = 'Nao autorizado') { super(mensagem, 401); }
}

class ProibidoError extends AppError {
  constructor(mensagem = 'Sem permissao') { super(mensagem, 403); }
}

class ConflitoError extends AppError {
  constructor(mensagem = 'Conflito') { super(mensagem, 409); }
}

module.exports = { AppError, NaoEncontradoError, NaoAutorizadoError, ProibidoError, ConflitoError };
