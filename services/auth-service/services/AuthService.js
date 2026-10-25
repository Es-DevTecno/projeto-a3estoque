const { AppError, ConflitoError, NaoAutorizadoError, NaoEncontradoError, ProibidoError } = require('../errors/AppError');
const validar = require('../utils/validacao');

const PAPEIS = Object.freeze(['admin', 'operador']);

class AuthService {
  constructor({ firebaseAuth, usuarioRepository, authGateway, cadastroAberto = false }) {
    this.firebaseAuth = firebaseAuth;
    this.repo = usuarioRepository;
    this.gateway = authGateway;
    this.cadastroAberto = cadastroAberto;
  }

  async registrar(dados = {}) {
    const entrada = validar.objeto(dados);
    const nome = validar.texto(entrada.nome, 'nome', { min: 2, max: 80 });
    const email = validar.email(entrada.email);
    const senha = validar.senhaForte(entrada.senha);

    if (!this.cadastroAberto && (await this.repo.total()) > 0) {
      throw new ProibidoError('Cadastro fechado. Peca para um administrador liberar.');
    }

    const conta = await this.firebaseAuth.createUser({ email, password: senha, displayName: nome })
      .catch((e) => {
        if (e.code === 'auth/email-already-exists') throw new ConflitoError('E-mail ja cadastrado');
        if (e.code === 'auth/invalid-email') throw new AppError('E-mail invalido');
        if (e.code === 'auth/invalid-password') throw new AppError('Senha invalida');
        throw e;
      });

    let perfilCriado = false;
    try {
      const usuario = await this.repo.criarPerfil({ id: conta.uid, nome, email }, this.cadastroAberto);
      perfilCriado = true;
      await this.firebaseAuth.setCustomUserClaims(conta.uid, { papel: usuario.papel });
      return usuario;
    } catch (e) {
      if (perfilCriado) {
        try {
          await this.repo.excluirPerfil(conta.uid);
        } catch (erroLimpeza) {
          console.error(`Falha ao remover perfil incompleto do usuario ${conta.uid}:`, erroLimpeza);
        }
      }
      try {
        await this.firebaseAuth.deleteUser(conta.uid);
      } catch (erroLimpeza) {
        console.error(`Falha ao remover conta Firebase incompleta ${conta.uid}:`, erroLimpeza);
      }
      throw e;
    }
  }

  async login(dados = {}) {
    const entrada = validar.objeto(dados);
    const senha = validar.senhaLogin(entrada.senha);
    const email = validar.emailLogin(entrada.email);
    if (!email || !senha) throw new NaoAutorizadoError('E-mail ou senha invalidos');

    const sessao = await this.gateway.entrar(email, senha);
    const usuario = await this.repo.buscarPorId(sessao.uid);
    if (!usuario) throw new NaoAutorizadoError('E-mail ou senha invalidos');
    return { accessToken: sessao.idToken, refreshToken: sessao.refreshToken, usuario };
  }

  async renovar(refreshToken) {
    if (typeof refreshToken !== 'string' || !refreshToken || refreshToken.length > 4096) {
      throw new NaoAutorizadoError('Refresh token ausente');
    }
    const sessao = await this.gateway.renovar(refreshToken);
    const usuario = await this.repo.buscarPorId(sessao.uid);
    if (!usuario) throw new NaoAutorizadoError('Sessao expirada, entre novamente');
    return { accessToken: sessao.idToken, refreshToken: sessao.refreshToken, usuario };
  }

  async sair(uid) {
    await this.firebaseAuth.revokeRefreshTokens(uid);
  }

  async perfil(uid) {
    const usuario = await this.repo.buscarPorId(uid);
    if (!usuario) throw new NaoEncontradoError('Perfil nao encontrado');
    return usuario;
  }

  listarUsuarios() { return this.repo.listar(); }

  async alterarPapel(quemPede, uidAlvo, papel) {
    const uid = validar.uid(uidAlvo);
    if (!PAPEIS.includes(papel)) throw new AppError('papel deve ser admin ou operador');
    if (uid === quemPede) throw new ProibidoError('Voce nao pode mudar o seu proprio papel');
    const usuario = await this.repo.buscarPorId(uid);
    if (!usuario) throw new NaoEncontradoError('Usuario nao encontrado');
    if (usuario.papel === papel) return usuario;

    if (papel === 'admin') {
      // Persist before granting the claim so a failed profile write cannot elevate privileges.
      const atualizado = await this.repo.alterarPapel(uid, papel);
      await this.firebaseAuth.setCustomUserClaims(uid, { papel });
      await this.firebaseAuth.revokeRefreshTokens(uid);
      return atualizado;
    }

    // Remove the privileged claim and revoke existing sessions before updating the profile.
    await this.firebaseAuth.setCustomUserClaims(uid, { papel });
    await this.firebaseAuth.revokeRefreshTokens(uid);
    return this.repo.alterarPapel(uid, papel);
  }
}

module.exports = AuthService;
