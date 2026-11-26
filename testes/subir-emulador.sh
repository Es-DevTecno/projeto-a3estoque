#!/bin/bash
# Sobe o Firebase Emulator (Auth na 9099 e Firestore na 8089), para testar sem a nuvem.
# Precisa: Node.js e "npm install -g firebase-tools" (e Java 21+).
cd "$(dirname "$0")/.."
firebase emulators:start --only auth,firestore --project a3-auth
