const assert = require('node:assert/strict');
const { test } = require('node:test');

const UsuarioRepository = require('../repositories/UsuarioRepository');

function criarFirestoreFake() {
  const documentos = new Map();
  const listarDocumentos = (colecao) => [...documentos.entries()]
    .filter(([chave]) => chave.startsWith(`${colecao}/`))
    .map(([chave, dados]) => ({
      id: chave.slice(colecao.length + 1),
      data: () => dados,
    }));
  const criarReferencia = (colecao, id) => {
    const referencia = {
      colecao,
      id,
      chave: `${colecao}/${id}`,
      get: async () => {
        const dados = documentos.get(referencia.chave);
        return { exists: dados !== undefined, data: () => dados };
      },
    };
    return referencia;
  };
  const firestore = {
    collection: (nome) => ({
      doc: (id) => criarReferencia(nome, id),
      limit: (limite) => ({ tipo: 'consulta', colecao: nome, limite }),
      count: () => ({
        get: async () => ({ data: () => ({ count: listarDocumentos(nome).length }) }),
      }),
    }),
    runTransaction: async (operacao) => {
      const escritas = [];
      const transacao = {
        get: async (referencia) => {
          if (referencia.tipo === 'consulta') {
            const docs = listarDocumentos(referencia.colecao).slice(0, referencia.limite);
            return { empty: docs.length === 0, size: docs.length, docs };
          }
          const dados = documentos.get(referencia.chave);
          return {
            exists: dados !== undefined,
            data: () => dados,
          };
        },
        set: (referencia, dados, opcoes = {}) => escritas.push({ tipo: 'set', referencia, dados, opcoes }),
        delete: (referencia) => escritas.push({ tipo: 'delete', referencia }),
      };
      const resultado = await operacao(transacao);
      for (const escrita of escritas) {
        if (escrita.tipo === 'delete') {
          documentos.delete(escrita.referencia.chave);
        } else {
          const anterior = documentos.get(escrita.referencia.chave);
          documentos.set(
            escrita.referencia.chave,
            escrita.opcoes.merge ? { ...anterior, ...escrita.dados } : escrita.dados
          );
        }
      }
      return resultado;
    },
  };
  return { firestore, documentos };
}

test('permite o primeiro administrador mesmo com cadastro fechado', async () => {
  const { firestore } = criarFirestoreFake();
  const repository = new UsuarioRepository(firestore);

  const usuario = await repository.criarPerfil({
    id: 'primeiro',
    nome: 'Primeiro Usuario',
    email: 'primeiro@example.com',
  }, false);

  assert.equal(usuario.papel, 'admin');
});

test('bloqueia atomicamente novos perfis quando cadastro está fechado', async () => {
  const { firestore } = criarFirestoreFake();
  const repository = new UsuarioRepository(firestore);
  await repository.criarPerfil({ id: 'admin', nome: 'Admin', email: 'admin@example.com' }, false);

  await assert.rejects(
    repository.criarPerfil({ id: 'novo', nome: 'Novo', email: 'novo@example.com' }, false),
    { status: 403 }
  );
  assert.equal(await repository.total(), 1);
});

test('não eleva um novo usuário a administrador quando o contador está ausente', async () => {
  const { firestore, documentos } = criarFirestoreFake();
  const repository = new UsuarioRepository(firestore);
  await repository.criarPerfil({ id: 'admin', nome: 'Admin', email: 'admin@example.com' }, false);
  documentos.delete('sistema/contadores');

  const usuario = await repository.criarPerfil(
    { id: 'novo', nome: 'Novo Usuario', email: 'novo@example.com' },
    true
  );

  assert.equal(usuario.papel, 'operador');
  assert.equal(await repository.total(), 2);
});

test('não sobrescreve um perfil existente nem incrementa o contador', async () => {
  const { firestore } = criarFirestoreFake();
  const repository = new UsuarioRepository(firestore);
  await repository.criarPerfil({ id: 'admin', nome: 'Admin', email: 'admin@example.com' });

  await assert.rejects(
    repository.criarPerfil({ id: 'admin', nome: 'Outro Nome', email: 'outro@example.com' }),
    { status: 409 }
  );
  assert.equal(await repository.total(), 1);
});

test('remove somente o perfil criado e mantém o contador consistente', async () => {
  const { firestore } = criarFirestoreFake();
  const repository = new UsuarioRepository(firestore);
  await repository.criarPerfil({ id: 'admin', nome: 'Admin', email: 'admin@example.com' });

  await repository.excluirPerfil('admin');

  assert.equal(await repository.total(), 0);
  assert.equal(await repository.buscarPorId('admin'), null);
});
