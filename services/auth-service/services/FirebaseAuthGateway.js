const { AppError, NaoAutorizadoError } = require('../errors/AppError');

class FirebaseAuthGateway {
  constructor(apiKey, emuladorHost = process.env.FIREBASE_AUTH_EMULATOR_HOST) {
    if (!apiKey) throw new Error('Defina FIREBASE_API_KEY no arquivo .env');
    this.apiKey = apiKey;
    const prefixo = emuladorHost ? `http://${emuladorHost}/` : 'https://';
    this.urlLogin = `${prefixo}identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${apiKey}`;
    this.urlToken = `${prefixo}securetoken.googleapis.com/v1/token?key=${apiKey}`;
  }

  async entrar(email, senha) {
    const dados = await this.#post(this.urlLogin, { email, password: senha, returnSecureToken: true });
    if (typeof dados.localId !== 'string' || !dados.localId
      || typeof dados.idToken !== 'string' || !dados.idToken
      || typeof dados.refreshToken !== 'string' || !dados.refreshToken) {
      throw new AppError('Resposta invalida do Firebase Authentication', 502);
    }
    return { uid: dados.localId, idToken: dados.idToken, refreshToken: dados.refreshToken };
  }

  async renovar(refreshToken) {
    const dados = await this.#post(this.urlToken, { grant_type: 'refresh_token', refresh_token: refreshToken });
    if (typeof dados.user_id !== 'string' || !dados.user_id
      || typeof dados.id_token !== 'string' || !dados.id_token
      || typeof dados.refresh_token !== 'string' || !dados.refresh_token) {
      throw new AppError('Resposta invalida do Firebase Authentication', 502);
    }
    return { uid: dados.user_id, idToken: dados.id_token, refreshToken: dados.refresh_token };
  }

  async #post(url, corpo) {
    const resp = await fetch(url, {
      method: 'POST',
      signal: AbortSignal.timeout(10000),
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(corpo),
    });
    let dados;
    try {
      dados = await resp.json();
    } catch {
      if (resp.ok) throw new AppError('Resposta invalida do Firebase Authentication', 502);
      dados = {};
    }
    if (!dados || typeof dados !== 'object' || Array.isArray(dados)) {
      throw new AppError('Resposta invalida do Firebase Authentication', 502);
    }
    if (!resp.ok) throw FirebaseAuthGateway.traduzirErro(dados.error?.message || '');
    return dados;
  }

  static traduzirErro(codigo) {
    if (/INVALID_LOGIN_CREDENTIALS|INVALID_PASSWORD|EMAIL_NOT_FOUND|INVALID_EMAIL/.test(codigo)) {
      return new NaoAutorizadoError('E-mail ou senha invalidos');
    }
    if (/TOKEN_EXPIRED|INVALID_REFRESH_TOKEN|USER_NOT_FOUND|USER_DISABLED/.test(codigo)) {
      return new NaoAutorizadoError('Sessao expirada, entre novamente');
    }
    if (/TOO_MANY_ATTEMPTS/.test(codigo)) return new AppError('Muitas tentativas. Aguarde um pouco.', 429);
    if (/PASSWORD_LOGIN_DISABLED|OPERATION_NOT_ALLOWED/.test(codigo)) {
      return new AppError('Ative o metodo E-mail/senha em Firebase > Authentication > Metodo de login.', 503);
    }
    if (/CONFIGURATION_NOT_FOUND/.test(codigo)) {
      return new AppError('Firebase Authentication nao foi ativado neste projeto.', 503);
    }
    if (/API key not valid|API_KEY_INVALID/i.test(codigo)) {
      return new AppError('FIREBASE_API_KEY invalida no arquivo .env.', 503);
    }
    const codigoSeguro = typeof codigo === 'string' && /^[A-Z0-9_]+$/.test(codigo)
      ? codigo
      : 'DESCONHECIDO';
    console.error('[firebase-auth] Erro inesperado:', codigoSeguro);
    return new AppError('Falha ao comunicar com Firebase Authentication. Tente novamente.', 502);
  }
}

module.exports = FirebaseAuthGateway;
