const assert = require('node:assert/strict');
const { test } = require('node:test');

const UsuarioRepository = require('../repositories/UsuarioRepository');

function criarFirestoreFake() {
  const documentos = new Map();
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
    }),
    runTransaction: async (operacao) => {
      const escritas = [];
      const transacao = {
        get: async (referencia) => {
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
