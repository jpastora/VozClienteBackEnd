// Escribe el resultado de k6 en resultados/<nombre>.html y .json (sin dependencias externas).
const f = (v, d = 1) => (typeof v === 'number' ? v.toFixed(d) : '-');

export function resumenHtml(nombre, data) {
  const m = data.metrics;
  const dur = m.http_req_duration ? m.http_req_duration.values : null;
  const fallos = m.http_req_failed ? m.http_req_failed.values.rate * 100 : 0;
  const filasUmbral = Object.entries(m)
    .flatMap(([metrica, d]) => Object.entries(d.thresholds || {}).map(([expr, r]) => ({ metrica, expr, ok: r.ok })))
    .map((t) => `<tr class="${t.ok ? 'ok' : 'mal'}"><td>${t.metrica}</td><td>${t.expr}</td><td>${t.ok ? 'CUMPLE' : 'NO CUMPLE'}</td></tr>`)
    .join('');
  const aprobado = !filasUmbral.includes('NO CUMPLE');
  const html = `<!doctype html><html lang="es"><meta charset="utf-8"><title>k6 – ${nombre}</title>
<style>body{font:14px Arial,sans-serif;margin:32px}table{border-collapse:collapse;margin:12px 0}th,td{border:1px solid #ccc;padding:6px 10px;text-align:left}th{background:#eee}
.ok td:last-child{color:#0a7a2f;font-weight:700}.mal td:last-child{color:#b00020;font-weight:700}.v{padding:6px 14px;border-radius:6px;color:#fff;font-weight:700;background:${aprobado ? '#0a7a2f' : '#b00020'}}</style>
<h1>VozCliente – Prueba de rendimiento: ${nombre}</h1><p><span class="v">${aprobado ? 'UMBRALES CUMPLIDOS' : 'UMBRALES NO CUMPLIDOS'}</span></p>
<table><tr><th>Solicitudes</th><th>Por segundo</th><th>Errores</th><th>Iteraciones</th><th>Usuarios virtuales (máx.)</th></tr>
<tr><td>${m.http_reqs ? m.http_reqs.values.count : '-'}</td><td>${m.http_reqs ? f(m.http_reqs.values.rate) : '-'}</td><td>${f(fallos, 2)} %</td>
<td>${m.iterations ? m.iterations.values.count : '-'}</td><td>${m.vus_max ? m.vus_max.values.max : '-'}</td></tr></table>
${dur ? `<table><tr><th>Latencia (ms)</th><th>Promedio</th><th>Mediana</th><th>p90</th><th>p95</th><th>p99</th><th>Máx.</th></tr>
<tr><td></td><td>${f(dur.avg)}</td><td>${f(dur.med)}</td><td>${f(dur['p(90)'])}</td><td>${f(dur['p(95)'])}</td><td>${f(dur['p(99)'])}</td><td>${f(dur.max)}</td></tr></table>` : ''}
<h2>Umbrales</h2><table><tr><th>Métrica</th><th>Condición</th><th>Resultado</th></tr>${filasUmbral}</table></html>`;
  return {
    stdout: '\nResumen guardado en performance/k6/resultados/' + nombre + '.html\n',
    [`resultados/${nombre}.html`]: html,
    [`resultados/${nombre}.json`]: JSON.stringify(data, null, 2),
  };
}
