const { Pool } = require('pg');

class Database {
  static #instancia = null;

  constructor(connectionString) {
    if (!connectionString) throw new Error('Defina DATABASE_URL para conectar ao banco');
    this.pool = new Pool({
      connectionString,
      max: 10,
      connectionTimeoutMillis: 5000,
      idleTimeoutMillis: 30000,
      query_timeout: 20000,
      options: '-c statement_timeout=15000 -c idle_in_transaction_session_timeout=30000',
    });
    this.pool.on('error', (erro) => {
      console.error('[database] falha em uma conexao ociosa:', erro.message);
    });
  }

  static get() {
    if (!Database.#instancia) {
      Database.#instancia = new Database(process.env.DATABASE_URL);
    }
    return Database.#instancia;
  }

  query(sql, params) {
    return this.pool.query(sql, params);
  }

  async transacao(fn) {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      const resultado = await fn(client);
      await client.query('COMMIT');
      return resultado;
    } catch (err) {
      try {
        await client.query('ROLLBACK');
      } catch (erroRollback) {
        console.error('[database] falha ao reverter transacao:', erroRollback.message);
      }
      throw err;
    } finally {
      client.release();
    }
  }

  async aguardarConexao(tentativas = 10) {
    for (let i = 1; i <= tentativas; i++) {
      try { await this.query('SELECT 1'); return; }
      catch (e) { console.log(`Banco indisponivel (${i}/${tentativas})...`); await new Promise(r => setTimeout(r, 2000)); }
    }
    throw new Error('Nao foi possivel conectar ao banco');
  }
}

module.exports = Database;
