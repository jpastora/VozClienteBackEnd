# Pruebas de rendimiento con k6 (T-61)

Scripts:

| Archivo | Qué prueba |
|---|---|
| `api.js` | API REST: ingreso + lecturas más usadas (`/api/auth/yo`, productos, entrevistas, paquetes, panel global). |
| `signaling-ws.js` | Conexiones simultáneas al WebSocket de señalización de salas (`/signaling`). |
| `config.js` | URL base, umbrales y perfiles de carga (`smoke`, `load`, `stress`). |

Umbrales (en `config.js`): errores < 1 %, p95 < 800 ms, p99 < 1,5 s. Si no se cumplen, k6 termina con código 99.

## Ejecutarlas (con Docker, sin instalar k6)

Con el sistema levantado (`docker compose up -d`) y desde esta carpeta (`performance/k6`).

PowerShell (Windows):

```powershell
docker run --rm -i -v "${PWD}:/scripts" -w /scripts --add-host=host.docker.internal:host-gateway `
  -e BASE_URL=http://host.docker.internal:8070 -e VC_CORREO=cliente@correo.com -e VC_CONTRASENA='TuClave1' -e PERFIL=load `
  grafana/k6 run api.js
```

Bash (Linux/Mac/Git Bash): mismo comando con `\` en lugar de `` ` `` y `$(pwd)` en lugar de `${PWD}`.

WebSocket: `... grafana/k6 run signaling-ws.js` (no necesita usuario).

Perfil de Administrador de plataforma: `-e VC_ROL=ADMIN` con una cuenta ADMINISTRADOR.

Con k6 instalado: `k6 run -e VC_CORREO=... -e VC_CONTRASENA=... -e PERFIL=load api.js`.

Perfiles: `PERFIL=smoke` (1 usuario, 30 s; para validar), `load` (20 usuarios, ~3 min), `stress` (hasta 150 usuarios, ~5 min).

## Resultados

Cada ejecución crea `resultados/<nombre>.html` (resumen legible, imprimible a PDF) y `resultados/<nombre>.json` (datos completos).
Esa carpeta no se sube a git.

Recomendación: correr `smoke` primero; si pasa, `load`; `stress` solo en un entorno de pruebas (puede dejar lenta la máquina).
Usa una cuenta de pruebas: el ingreso fallido repetido activa el bloqueo de 15 minutos.
