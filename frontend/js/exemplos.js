// Produtos de exemplo para começar (ou apresentar) sem digitar tudo à mão.
// São cadastrados pela API de verdade (POST /produtos, só ADMIN), então o gateway valida igual a qualquer outro cadastro.
// Dois deles já nascem com saldo igual ou abaixo do mínimo, para aparecer "Poucas unidades" e o alerta do painel.
export const produtosExemplo = [
  { nome: 'Notebook 15"', descricao: 'Intel Core i5, 16 GB de RAM, SSD de 512 GB.', preco: 3499.9, quantidadeInicial: 12, estoqueMinimo: 5 },
  { nome: 'Mouse sem fio', descricao: 'Conexão USB, bateria de até 12 meses.', preco: 89.9, quantidadeInicial: 40, estoqueMinimo: 10 },
  { nome: 'Teclado mecânico', descricao: 'Layout ABNT2, switch azul, retroiluminado.', preco: 249.9, quantidadeInicial: 8, estoqueMinimo: 10 },
  { nome: 'Monitor 24" Full HD', descricao: 'Painel IPS, 75 Hz, entradas HDMI e VGA.', preco: 899, quantidadeInicial: 15, estoqueMinimo: 5 },
  { nome: 'Headset USB', descricao: 'Microfone com cancelamento de ruído.', preco: 199.9, quantidadeInicial: 25, estoqueMinimo: 5 },
  { nome: 'Cabo HDMI 2 m', descricao: 'HDMI 2.0, suporta 4K.', preco: 29.9, quantidadeInicial: 5, estoqueMinimo: 5 },
];
