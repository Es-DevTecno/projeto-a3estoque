// Endereço do gateway (porta 8080).
// Por padrão usa o mesmo nome de máquina da página (localhost, 127.0.0.1 ou o IP do computador).
// Para apresentar de outra porta ou computador, troque `apiUrl` aqui e inclua o endereço
// do front em CORS_ORIGENS (variável do gateway).
// `window.A3_API_URL` existe só para os testes automáticos.
export const config = {
  apiUrl: window.A3_API_URL || `http://${location.hostname || 'localhost'}:8080`,
};
