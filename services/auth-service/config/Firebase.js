const { initializeApp, applicationDefault } = require('firebase-admin/app');
const { getAuth } = require('firebase-admin/auth');
const { getFirestore } = require('firebase-admin/firestore');

class Firebase {
  static #app = null;

  static app() {
    if (!Firebase.#app) {
      const projectId = process.env.FIREBASE_PROJECT_ID;
      if (!projectId) throw new Error('Defina FIREBASE_PROJECT_ID no arquivo .env');
      const opcoes = { projectId };
      if (!process.env.FIREBASE_AUTH_EMULATOR_HOST) opcoes.credential = applicationDefault();
      Firebase.#app = initializeApp(opcoes);
    }
    return Firebase.#app;
  }

  static auth() { return getAuth(Firebase.app()); }
  static firestore() { return getFirestore(Firebase.app()); }
}

module.exports = Firebase;
