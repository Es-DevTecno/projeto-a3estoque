# Chave do Firebase (`service-account.json`)

Firebase Console > engrenagem > Configurações do projeto > **Contas de serviço** >
**Gerar nova chave privada**. Deixe o arquivo em Downloads e rode `./configurar.sh`
na raiz do projeto: ele encontra, confere e move a chave para cá.

Esse arquivo é uma SENHA: está no `.gitignore` e nunca vai para o GitHub.
Se ele vazar, apague a chave no Firebase (mesma aba) e gere outra.

`firestore.rules`: cole em Firestore > Regras > Publicar (bloqueia acesso direto pelo navegador).
