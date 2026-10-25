const fs = require('fs');

class DiagnosticoFirebase {
  constructor({ firebaseAuth, firestore, authGateway, env = process.env }) {
    this.firebaseAuth = firebaseAuth;
    this.firestore = firestore;
    this.authGateway = authGateway;
    this.env = env;
    this.problema = 'verificando configuracao do Firebase';
  }

  get ok() { return this.problema === null; }

  async executar() {
    try {
      this.#conferirArquivoCredencial();
      await this.#conferirAuthentication();
      await this.#conferirFirestore();
      await this.#conferirChaveWeb();
      this.problema = null;
      console.log('[firebase] configuracao OK');
    } catch (e) {
      this.problema = e.message;
      console.error(`[firebase] ${e.message}`);
    }
    return this.ok;
  }

  #conferirArquivoCredencial() {
    const caminho = this.env.GOOGLE_APPLICATION_CREDENTIALS;
    if (this.env.FIREBASE_AUTH_EMULATOR_HOST) return;
    if (!caminho || !fs.existsSync(caminho)) {
      throw new Error('Arquivo firebase/service-account.json nao encontrado. Gere em: Firebase > Configuracoes do projeto > Contas de servico > Gerar nova chave privada.');
    }
    if (fs.statSync(caminho).isDirectory()) {
      throw new Error('firebase/service-account.json virou uma PASTA (o Docker cria quando o arquivo nao existe). Apague a pasta e coloque o arquivo .json no lugar.');
    }
    let json;
    try { json = JSON.parse(fs.readFileSync(caminho, 'utf8')); }
    catch { throw new Error('firebase/service-account.json nao e um JSON valido. Baixe a chave de novo.'); }
    if (json.type !== 'service_account' || !json.private_key) {
      throw new Error('firebase/service-account.json nao e uma chave de conta de servico. Use "Gerar nova chave privada" na aba Contas de servico.');
    }
    if (json.project_id !== this.env.FIREBASE_PROJECT_ID) {
      throw new Error(`A chave e do projeto "${json.project_id}", mas o .env diz FIREBASE_PROJECT_ID=${this.env.FIREBASE_PROJECT_ID}. Deixe os dois iguais.`);
    }
  }

  async #conferirAuthentication() {
    try { await this.firebaseAuth.listUsers(1); }
    catch (e) {
      throw new Error(`Firebase Authentication recusou a chave (${e.code || e.message}). Confira se o Authentication foi ativado e se a chave e deste projeto.`);
    }
  }

  async #conferirFirestore() {
    try { await this.firestore.collection('sistema').doc('contadores').get(); }
    catch (e) {
      if (e.code === 5) throw new Error('O banco Firestore "(default)" nao existe. Crie em: Firebase > Firestore Database > Criar banco de dados.');
      if (e.code === 7) throw new Error('Sem permissao no Firestore. Gere a chave de novo na aba Contas de servico (ela precisa ser do mesmo projeto).');
      throw new Error(`Falha ao acessar o Firestore: ${e.message}`);
    }
  }

  async #conferirChaveWeb() {
    try { await this.authGateway.entrar('diagnostico@exemplo.invalid', 'senha-falsa-123'); }
    catch (e) {
      if (e.status === 401) return;
      throw new Error(`FIREBASE_API_KEY recusada: ${e.message}. Copie de novo o "apiKey" (comeca com AIza) para o .env.`);
    }
  }

  exigirOk() {
    return (req, res, next) => this.ok ? next()
      : res.status(503).json({ erro: 'Login indisponivel: configuracao do Firebase incompleta. Rode "docker compose logs auth-service" para ver o motivo.' });
  }
}

module.exports = DiagnosticoFirebase;
