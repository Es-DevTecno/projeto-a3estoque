---
title: "Projeto A3 explicado com uma lanchonete"
subtitle: "Do jeito mais simples possível"
date: "26/11/2026"
---

# A lanchonete

Imagine uma lanchonete. Ela vende lanches. O estoque é pequeno. Às vezes sobra só **um** X-Salada e **duas** pessoas querem ele ao mesmo tempo. Briga? Não. A gente vai ver como o sistema resolve isso sem ninguém sair no tapa.

Nosso sistema é essa lanchonete, só que de computador. Ela tem 5 funcionários. Cada funcionário é um **microsserviço**: um programinha separado, que faz uma coisa só e faz bem.

| Na lanchonete | No sistema | Porta |
|---|---|---|
| Portaria (o segurança da entrada) | **gateway** | 8080 |
| RH que faz o crachá | **auth-service** | 8081 |
| Depósito | **estoque-service** | 8082 |
| Caixa | **pedido-service** | 8083 |
| Office-boy | **notificacao-worker** | 8084 |

"Porta" é tipo o número da sala. Cada funcionário atende numa sala diferente.

# 1. A portaria (gateway)

Todo mundo entra pela **portaria**. Não tem porta dos fundos.

O porteiro faz 4 coisas:

1. **Olha o crachá.** Sem crachá, só pode ver o cardápio, se cadastrar e fazer login. Para comprar, precisa de crachá.
2. **Barra os espertinhos.** Tem gente que chega com um papel escrito "EU SOU O GERENTE". O porteiro rasga o papel. Quem diz se você é gerente é o crachá, não você.
3. **Controla a fila.** Se a mesma pessoa tentar entrar 300 vezes num minuto, ele manda esperar. (Isso é o "limite de requisições". Serve contra robô.)
4. **Não deixa ninguém entrar na cozinha.** A cozinha (rotas `/interno`) é só para funcionários. Cliente que tenta ir lá ouve "isso não existe" (erro 404).

Quando o crachá está ok, o porteiro leva você até o funcionário certo e fala no ouvido dele: "esse aqui é o cliente 123, ele é CLIENTE (ou ADMIN)". O funcionário confia no porteiro, e só no porteiro.

E como o funcionário sabe que quem está falando é o porteiro de verdade? Os funcionários têm uma **senha secreta entre eles** (o `TOKEN_INTERNO`). Quem chega sem a senha e tenta falar direto com o caixa, pulando a portaria, leva um "não pode" (erro 403).

# 2. O crachá (token JWT)

O **crachá** é o **token JWT**. JWT é só um texto comprido, tipo `eyJhbGciOi...`, que diz quem você é e se você é admin.

O truque: o crachá tem uma **assinatura do Google**. Se alguém tentar falsificar ou mudar uma letra, a assinatura não bate e o porteiro percebe na hora. Por isso ninguém consegue fazer um crachá falso de gerente em casa.

O crachá **vence em 1 hora** (que nem pulseira de festa). Para não ter que fazer login de novo, você recebe também um **refresh token**: um "vale-crachá-novo". Você troca ele por um crachá novo em `/auth/refresh`.

# 3. O RH (auth-service)

O RH faz duas coisas: **cadastro** e **login**.

- **Cadastro:** você dá nome, e-mail e senha, e marca "aceito os termos". Sem aceitar os termos, o RH não cadastra (é a LGPD, a lei de proteção de dados).
- **Login:** você dá e-mail e senha e recebe o crachá.

Quem guarda as senhas **não é a gente**: é o **Firebase**, um serviço do Google. Ele guarda a senha embaralhada (com "hash"), então nem o dono da lanchonete consegue ler. Ótimo, porque se a gente não guarda, a gente não vaza.

Quem vira **gerente (ADMIN)**? Quem se cadastra com um e-mail que está na lista `ADMIN_EMAILS`. O resto vira **CLIENTE**.

Errou a senha 5 vezes seguidas? O RH fecha a porta para esse e-mail por 15 minutos. É contra quem fica chutando senha.

# 4. O depósito (estoque-service)

O depósito guarda os lanches e sabe quantos tem de cada.

- O **gerente** cadastra produto, muda preço, dá entrada de mercadoria ("chegaram 10 X-Salada").
- **Qualquer um** pode olhar o cardápio (`GET /produtos`).
- Todo movimento vai para um **caderninho** (as `movimentacoes`): entrou 10, saiu 1, voltou 1. Assim dá para saber o que aconteceu.

## A briga pelo último X-Salada (concorrência)

Sobrou **1** X-Salada. A Ana e a Bia clicam em "comprar" **no mesmo segundo**.

Sem cuidado, acontece isso:

1. A Ana olha: "tem 1". 
2. A Bia olha: "tem 1".
3. A Ana compra e escreve "agora tem 0".
4. A Bia compra e escreve "agora tem 0".

Resultado: vendemos 2 lanches e só tínhamos 1. Alguém vai ficar com fome e bravo.

A solução é a **transação** (`runTransaction` do Firebase). Funciona assim: na hora de escrever, o depósito confere "alguém mexeu nesse número desde que eu olhei?". Se mexeu, ele **desfaz tudo e começa de novo**. Na segunda vez, a Bia olha e vê "tem 0". Ela recebe um educado "acabou" (erro 409). A Ana leva o lanche.

No nosso teste, 20 pessoas tentam comprar 5 lanches ao mesmo tempo. Resultado: **exatamente 5 vendidos**. Nem 6, nem 4. E o estoque nunca fica negativo.

# 5. O caixa (pedido-service)

O caixa cuida dos **pedidos**.

1. Você diz: "quero 2 X-Salada". Repare: você **não diz o preço**. O preço quem fala é o depósito. (Senão o espertinho mandava "X-Salada a R$ 0,01".)
2. O caixa anota o pedido como **PENDENTE**.
3. O caixa liga para o depósito: "separa 2 X-Salada para o pedido 55".
4. Se o depósito separou: pedido **CONFIRMADO**.
5. Se não tinha: pedido **REJEITADO**.
6. Se o depósito não atendeu o telefone (caiu, demorou): pedido **FALHOU**, e você recebe "tente de novo".

O caixa **não entra no depósito**. Cada funcionário tem o seu próprio armário (banco de dados separado). Quando precisa de algo do outro, pede pela janelinha (pela API). É isso que o trabalho chama de "banco segregado".

Outra regra: você **só vê os seus pedidos**. Se tentar ver o pedido de outra pessoa, o caixa responde "esse pedido não existe" (erro 404). Ele nem confirma que existe. Isso evita o "IDOR", que é o nome chique para "fuçar o pedido dos outros mudando o número na URL".

Você pode **cancelar** um pedido confirmado. Mas aí, quem devolve o lanche para o depósito? O office-boy. Já já.

# 6. O mural de recados (outbox / eventos)

Na parede tem um **mural de recados**. Cada vez que algo importante acontece, o funcionário cola um bilhete:

- "Pedido 55 cancelado, devolver os lanches."
- "X-Salada está acabando, só tem 1."
- "A Bia apagou a conta dela."

O detalhe esperto: o bilhete é colado **junto** com a mudança, no mesmo movimento. Ou acontecem os dois, ou nenhum. Nunca fica um pedido cancelado sem bilhete, nem bilhete de um cancelamento que não aconteceu. Esse padrão tem nome: **Outbox** (caixa de saída).

No sistema, o mural é a coleção `eventos` em cada banco. Isso é a **mensageria via banco** que o trabalho pede: os funcionários conversam deixando recado, não precisam ficar esperando um ao outro.

# 7. O office-boy (notificacao-worker)

O office-boy passa no mural **a cada 2 segundos** e faz o que os bilhetes pedem:

- "Pedido cancelado" -> vai no depósito e pede para devolver os lanches.
- "Pedido falhou" -> vai no depósito e desfaz a separação, se ela chegou a acontecer.
- "Conta apagada" -> vai no caixa e pede para trocar o nome da pessoa por "ANONIMIZADO" nos pedidos antigos (LGPD: a lanchonete precisa guardar a venda, mas não precisa saber de quem foi).
- "Estoque baixo" -> avisa o gerente.
- "Pedido confirmado" -> avisa o cliente.

(Os avisos por enquanto vão para o log, que é o "diário" do programa. Em um sistema de verdade virariam e-mail ou notificação no celular.)

## E se tiver dois office-boys?

Pode ter vários (isso é **escala horizontal**: em vez de um funcionário mais forte, mais funcionários iguais). Mas aí os dois podem pegar o mesmo bilhete. Solução: antes de fazer, o office-boy **vira o bilhete e escreve "PEGUEI"**, usando a mesma transação do depósito. Se os dois tentarem ao mesmo tempo, só um consegue.

E se o office-boy pegar o bilhete e desmaiar no caminho? Depois de 30 segundos, o bilhete volta para o mural e outro pega. Por isso toda tarefa foi feita para dar certo **mesmo se for feita duas vezes** (devolver o mesmo pedido de novo não devolve em dobro).

Deu erro? Ele tenta de novo depois de 2, 4, 8, 16 segundos. Depois de 5 erros, o bilhete fica marcado como ERRO para alguém olhar.

# 8. Mais cópias de todo mundo (Docker)

O **Docker** é tipo uma marmita: cada funcionário vai numa caixinha com tudo que precisa para trabalhar. Com o `docker compose up`, sobe a lanchonete inteira de uma vez: 1 porteiro, 1 RH, 2 depósitos, 2 caixas e 2 office-boys.

O porteiro **reveza** os clientes entre os 2 caixas (um pra cá, um pra lá). Se precisar de mais office-boys: `docker compose up --scale worker=4`. Isso só funciona porque nenhum funcionário guarda nada "na cabeça": tudo fica no banco. Qualquer cópia pode atender qualquer cliente.

# 9. A LGPD (a lei dos dados pessoais)

A lanchonete trata seus dados com respeito:

- Guarda **só o necessário** (nome, e-mail, papel). O caixa nem sabe seu nome, só seu número.
- Anota **quando você aceitou os termos**.
- Você pode **ver e baixar** seus dados (`GET /auth/me/dados`), **corrigir o nome**, **parar de receber marketing** e **apagar a conta**.
- Ao apagar a conta, seus pedidos ficam (a loja precisa da nota fiscal), mas sem o seu nome.

# 10. Os testes (o cliente oculto)

**Teste de ponta a ponta:** um script (`teste-completo.sh`) que faz papel de cliente oculto. Ele se cadastra, faz login, tenta falsificar crachá, tenta entrar na cozinha, faz 20 pessoas brigarem por 5 lanches, cancela pedido, apaga conta... e confere 34 coisas. Resultado: 34 de 34.

**Testes unitários:** testam cada funcionário **sozinho**, numa sala de treinamento. No lugar do depósito de verdade, colocamos um **ator** (o "mock" do Mockito) que fala o que a gente mandar: "finge que só tem 1 lanche". Aí conferimos se o funcionário reage certo. São 59 testes, rodam em segundos e não precisam de internet nem de Firebase.

**CI (GitHub Actions):** toda vez que alguém manda código para o GitHub, um robô roda os 59 testes. Se algum quebrar, aparece um X vermelho antes do código entrar na versão oficial.

# Resumo em uma frase

O cliente passa pela **portaria** com o **crachá**, faz o pedido no **caixa**, o caixa pede para o **depósito** separar o lanche **sem deixar dois levarem o último**, tudo que importa vira **bilhete no mural**, e o **office-boy** resolve os bilhetes, mesmo que existam vários office-boys e algum desmaie no caminho.
