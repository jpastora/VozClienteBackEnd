// Prueba de carga de la API REST: inicia sesión y consulta los endpoints de lectura más usados.
// Ejemplo: k6 run -e VC_CORREO=... -e VC_CONTRASENA=... -e PERFIL=load api.js
import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { BASE_URL, CORREO, CONTRASENA, ROL, UMBRALES, PERFIL } from './config.js';
import { resumenHtml } from './resumen.js';

export const options = {
  scenarios: { api: { ...PERFIL, exec: 'default' } },
  // k6 borra las cookies entre iteraciones; sin esto la sesión (cookie JWT) se pierde tras la primera vuelta.
  noCookiesReset: true,
  thresholds: UMBRALES,
};

const JSON_HDR = { headers: { 'Content-Type': 'application/json' } };
// Endpoints de solo lectura según el perfil (las rutas existen en el back-end).
const RUTAS = ROL === 'ADMIN'
  ? ['/api/auth/yo', '/api/panel-global', '/api/paquetes/activos']
  : ['/api/auth/yo', '/api/productos/activos', '/api/entrevistas/listado', '/api/paquetes/activos'];

export function setup() {
  if (!CORREO || !CONTRASENA) throw new Error('Define -e VC_CORREO=... -e VC_CONTRASENA=...');
  const r = http.post(`${BASE_URL}/api/auth/ingresar`, JSON.stringify({ correo: CORREO, contrasena: CONTRASENA }), JSON_HDR);
  if (r.status !== 200) throw new Error(`Ingreso falló (${r.status}): ${r.body}`);
}

// Cada usuario virtual abre su propia sesión (cookie JWT) la primera vez que corre.
let conSesion = false;
export default function () {
  if (!conSesion) {
    const r = http.post(`${BASE_URL}/api/auth/ingresar`, JSON.stringify({ correo: CORREO, contrasena: CONTRASENA }), { ...JSON_HDR, tags: { name: 'POST /api/auth/ingresar' } });
    check(r, { 'ingreso 200': (x) => x.status === 200 });
    conSesion = r.status === 200;
    if (!conSesion) { sleep(1); return; }
  }
  group('lecturas', () => {
    for (const ruta of RUTAS) {
      const r = http.get(`${BASE_URL}${ruta}`, { tags: { name: `GET ${ruta}` } });
      check(r, { [`${ruta} 200`]: (x) => x.status === 200 });
    }
  });
  sleep(1);
}

export function handleSummary(data) {
  return resumenHtml('api-' + (__ENV.PERFIL || 'smoke'), data);
}
