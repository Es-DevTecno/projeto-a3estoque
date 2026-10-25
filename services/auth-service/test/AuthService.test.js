const assert = require('node:assert/strict');
const { test } = require('node:test');

const AuthService = require('../services/AuthService');

test('login não provisiona nem autoriza conta Firebase sem perfil do sistema', async () => {
  let perfisCriados = 0;
  const service = new AuthService({
    firebaseAuth: {
      createUser: async () => ({ uid: 'firebase-user' }),
      setCustomUserClaims: async () => {},
      deleteUser: async () => {},
    },
    usuarioRepository: {
      buscarPorId: async () => null,
      criarPerfil: async () => { perfisCriados++; },
    },
    authGateway: {
      entrar: async () => ({ uid: 'firebase-user', idToken: 'token', refreshToken: 'refresh' }),
    },
  });

  await assert.rejects(
    service.login({ email: 'user@example.com', senha: 'senha1234' }),
    { status: 401 }
  );
  assert.equal(perfisCriados, 0);
});

test('remove a conta Firebase se o perfil não puder ser criado', async () => {
  let contaRemovida = false;
  let perfilRemovido = false;
  const service = new AuthService({
    firebaseAuth: {
      createUser: async () => ({ uid: 'novo-usuario' }),
      deleteUser: async () => { contaRemovida = true; },
    },
    usuarioRepository: {
      total: async () => 0,
      criarPerfil: async () => { throw new Error('Falha no Firestore'); },
      excluirPerfil: async () => { perfilRemovido = true; },
    },
    authGateway: {},
  });

  await assert.rejects(
    service.registrar({ nome: 'Novo Usuario', email: 'novo@example.com', senha: 'senha1234' }),
    /Falha no Firestore/
  );
  assert.equal(contaRemovida, true);
  assert.equal(perfilRemovido, false);
});

test('bloqueia cadastro fechado antes de criar conta no Firebase', async () => {
  let contaCriada = false;
  const service = new AuthService({
    firebaseAuth: {
      createUser: async () => { contaCriada = true; },
    },
    usuarioRepository: {
      total: async () => 1,
    },
    authGateway: {},
    cadastroAberto: false,
  });

  await assert.rejects(
    service.registrar({ nome: 'Novo Usuario', email: 'novo@example.com', senha: 'senha1234' }),
    { status: 403 }
  );
  assert.equal(contaCriada, false);
});

test('mantém o cadastro fechado por padrão quando há usuários cadastrados', async () => {
  let contaCriada = false;
  const service = new AuthService({
    firebaseAuth: {
      createUser: async () => { contaCriada = true; },
    },
    usuarioRepository: {
      total: async () => 1,
    },
    authGateway: {},
  });

  await assert.rejects(
    service.registrar({ nome: 'Novo Usuario', email: 'novo@example.com', senha: 'senha1234' }),
    { status: 403 }
  );
  assert.equal(contaCriada, false);
});

test('rejeita autenticação direta no Firebase quando a conta não tem perfil', async () => {
  const service = new AuthService({
    firebaseAuth: {},
    usuarioRepository: { buscarPorId: async () => null },
    authGateway: {
      entrar: async () => ({ uid: 'fora-do-sistema', idToken: 'token', refreshToken: 'refresh' }),
    },
  });

  await assert.rejects(
    service.login({ email: 'direto@example.com', senha: 'senha1234' }),
    { status: 401 }
  );
});

test('não renova sessão de conta Firebase sem perfil do sistema', async () => {
  const service = new AuthService({
    firebaseAuth: {},
    usuarioRepository: { buscarPorId: async () => null },
    authGateway: {
      renovar: async () => ({ uid: 'fora-do-sistema', idToken: 'token', refreshToken: 'refresh' }),
    },
  });

  await assert.rejects(service.renovar('refresh-token'), { status: 401 });
});

test('rejeita payload nulo antes de acessar campos', async () => {
  const service = new AuthService({
    firebaseAuth: {},
    usuarioRepository: {},
    authGateway: {},
  });

  await assert.rejects(service.login(null), { status: 400 });
  await assert.rejects(service.registrar(null), { status: 400 });
});

test('persiste a promoção antes de conceder a claim de administrador', async () => {
  const operacoes = [];
  const service = new AuthService({
    firebaseAuth: {
      setCustomUserClaims: async () => { operacoes.push('claim'); },
      revokeRefreshTokens: async () => { operacoes.push('revogar'); },
    },
    usuarioRepository: {
      buscarPorId: async () => ({ id: 'alvo', papel: 'operador' }),
      alterarPapel: async () => { operacoes.push('perfil'); return { id: 'alvo', papel: 'admin' }; },
    },
    authGateway: {},
  });

  await service.alterarPapel('solicitante', 'alvo', 'admin');

  assert.deepEqual(operacoes, ['perfil', 'claim', 'revogar']);
});

test('não concede claim de administrador se a atualização do perfil falhar', async () => {
  let claimAtualizada = false;
  const service = new AuthService({
    firebaseAuth: {
      setCustomUserClaims: async () => { claimAtualizada = true; },
      revokeRefreshTokens: async () => {},
    },
    usuarioRepository: {
      buscarPorId: async () => ({ id: 'alvo', papel: 'operador' }),
      alterarPapel: async () => { throw new Error('Falha no Firestore'); },
    },
    authGateway: {},
  });

  await assert.rejects(service.alterarPapel('solicitante', 'alvo', 'admin'), /Falha no Firestore/);
  assert.equal(claimAtualizada, false);
});

test('remove claim e revoga sessões antes de persistir o rebaixamento', async () => {
  const operacoes = [];
  const service = new AuthService({
    firebaseAuth: {
      setCustomUserClaims: async () => { operacoes.push('claim'); },
      revokeRefreshTokens: async () => { operacoes.push('revogar'); },
    },
    usuarioRepository: {
      buscarPorId: async () => ({ id: 'alvo', papel: 'admin' }),
      alterarPapel: async () => { operacoes.push('perfil'); return { id: 'alvo', papel: 'operador' }; },
    },
    authGateway: {},
  });

  await service.alterarPapel('solicitante', 'alvo', 'operador');

  assert.deepEqual(operacoes, ['claim', 'revogar', 'perfil']);
});
