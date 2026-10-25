import http from 'k6/http';
import { check } from 'k6';

export const options = { vus: 50, iterations: 500 };

export default function () {
  const res = http.post(
    `http://localhost:8080/api/estoque/produtos/${__ENV.PRODUTO}/movimentacoes`,
    JSON.stringify({ tipo: 'SAIDA', quantidade: 1 }),
    { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${__ENV.TOKEN}` } }
  );
  check(res, { 'ok ou sem estoque': (r) => r.status === 200 || r.status === 422 });
}
