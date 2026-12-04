// Configuración común de las pruebas de rendimiento (T-61). Todo se puede cambiar con -e VARIABLE=valor.
export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8070';
export const WS_URL = __ENV.WS_URL || BASE_URL.replace(/^http/, 'ws') + '/signaling';
export const CORREO = __ENV.VC_CORREO || '';
export const CONTRASENA = __ENV.VC_CONTRASENA || '';
// CLIENTE: cuenta de Cliente Administrador (productos, entrevistas). ADMIN: Administrador de plataforma (panel global).
export const ROL = (__ENV.VC_ROL || 'CLIENTE').toUpperCase();

// Umbrales de aceptación (si no se cumplen, k6 termina con código de salida 99).
export const UMBRALES = {
  http_req_failed: ['rate<0.01'], // menos de 1 % de errores
  http_req_duration: ['p(95)<800', 'p(99)<1500'], // p95 < 800 ms, p99 < 1,5 s
  checks: ['rate>0.99'],
};

// Perfiles de carga: smoke (verifica que funciona), load (carga esperada), stress (busca el límite).
export const PERFILES = {
  smoke: { executor: 'constant-vus', vus: 1, duration: '30s' },
  load: {
    executor: 'ramping-vus',
    startVUs: 0,
    stages: [
      { duration: '30s', target: 20 },
      { duration: '2m', target: 20 },
      { duration: '30s', target: 0 },
    ],
  },
  stress: {
    executor: 'ramping-vus',
    startVUs: 0,
    stages: [
      { duration: '1m', target: 50 },
      { duration: '2m', target: 100 },
      { duration: '1m', target: 150 },
      { duration: '1m', target: 0 },
    ],
  },
};
export const PERFIL = PERFILES[__ENV.PERFIL || 'smoke'] || PERFILES.smoke;
