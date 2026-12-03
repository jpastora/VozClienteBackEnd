// Prueba de conexiones al WebSocket de señalización de las salas (/signaling?token=...).
// El servidor rechaza (cierre 1008) a quien no trae el token de una sala existente, y cada sala admite
// máximo 2 participantes. Por eso hay que pasar tokens de salas reales:
//   -e VC_SALA_TOKEN=tokenSala1,tokenSala2,...   (con N usuarios virtuales usa al menos N/2 salas)
// Ejemplo: k6 run -e VC_SALA_TOKEN=abc123 -e PERFIL=smoke signaling-ws.js
import ws from 'k6/ws';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';
import { WS_URL, PERFIL } from './config.js';
import { resumenHtml } from './resumen.js';

const TOKENS = (__ENV.VC_SALA_TOKEN || '').split(',').map((t) => t.trim()).filter(Boolean);
const rechazadas = new Counter('ws_conexiones_rechazadas'); // cerradas por el servidor (sala inexistente o llena)
const errores = new Counter('ws_errores');

export const options = {
  scenarios: { signaling: { ...PERFIL, exec: 'default' } },
  thresholds: {
    ws_connecting: ['p(95)<1000'], // apretón de manos WebSocket en menos de 1 s (p95)
    ws_conexiones_rechazadas: ['count<1'],
    ws_errores: ['count<1'],
    checks: ['rate>0.99'],
  },
};

export function setup() {
  if (!TOKENS.length) throw new Error('Define -e VC_SALA_TOKEN=<token de una sala existente> (varios separados por coma).');
}

export default function () {
  const token = TOKENS[(__VU - 1) % TOKENS.length];
  const res = ws.connect(`${WS_URL}?token=${encodeURIComponent(token)}`, {}, (socket) => {
    socket.on('open', () => {
      socket.setTimeout(() => socket.close(), 5000); // conexión mantenida 5 s
      socket.setInterval(() => socket.ping(), 2000);
    });
    socket.on('close', (codigo) => { if (codigo === 1008) rechazadas.add(1); });
    socket.on('error', () => errores.add(1));
  });
  check(res, { 'WebSocket abierto (101)': (r) => r && r.status === 101 });
  sleep(1);
}

export function handleSummary(data) {
  return resumenHtml('signaling-' + (__ENV.PERFIL || 'smoke'), data);
}
