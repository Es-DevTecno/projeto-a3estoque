const Usuario = require('../models/Usuario');
const { ConflitoError, ProibidoError } = require('../errors/AppError');

class UsuarioRepository {
  constructor(firestore) {
    this.db = firestore;
    this.colecao = firestore.collection('usuarios');
    this.contador = firestore.collection('sistema').doc('contadores');
  }

  async criarPerfil({ id, nome, email }, cadastroAberto = false) {
    return this.db.runTransaction(async (t) => {
      const snap = await t.get(this.contador);
      const usuarios = await t.get(this.colecao.limit(1));
      const temUsuarios = !usuarios.empty;
      const total = Math.max(snap.exists ? snap.data().usuarios || 0 : 0, temUsuarios ? 1 : 0);
      const referencia = this.colecao.doc(id);
      const perfilExistente = await t.get(referencia);
      if (perfilExistente.exists) throw new ConflitoError('Usuario ja cadastrado');
      if (!cadastroAberto && temUsuarios) {
        throw new ProibidoError('Cadastro fechado. Peca para um administrador liberar.');
      }

      const usuario = new Usuario({ id, nome, email, papel: temUsuarios ? 'operador' : 'admin' });
      t.set(this.contador, { usuarios: total + 1 }, { merge: true });
      t.set(referencia, usuario.paraFirestore());
      return usuario;
    });
  }

  async excluirPerfil(id) {
    return this.db.runTransaction(async (t) => {
      const referencia = this.colecao.doc(id);
      const perfil = await t.get(referencia);
      const contador = await t.get(this.contador);
      if (!perfil.exists) return;

      const total = contador.exists ? contador.data().usuarios || 0 : 0;
      t.delete(referencia);
      t.set(this.contador, { usuarios: Math.max(0, total - 1) }, { merge: true });
    });
  }

  async total() {
    const resultado = await this.colecao.count().get();
    return resultado.data().count;
  }

  async buscarPorId(id) {
    const doc = await this.colecao.doc(id).get();
    return doc.exists ? Usuario.deFirestore(doc) : null;
  }

  async listar() {
    const snap = await this.colecao.orderBy('criadoEm').get();
    return snap.docs.map(Usuario.deFirestore);
  }

  async alterarPapel(id, papel) {
    await this.colecao.doc(id).update({ papel });
    return this.buscarPorId(id);
  }
}

module.exports = UsuarioRepository;
