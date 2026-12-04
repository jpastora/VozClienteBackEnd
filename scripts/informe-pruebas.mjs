// Genera target/informe-pruebas-back.html y .pdf con el resultado de JUnit (surefire) y la cobertura de JaCoCo.
// Uso (desde la carpeta del back, después de "mvn test"):  node scripts/informe-pruebas.mjs
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { pathToFileURL } from 'node:url';
import { resolve } from 'node:path';

const dirXml = 'target/surefire-reports';
if (!existsSync(dirXml)) { console.error('No existe ' + dirXml + '. Ejecuta antes: mvn test'); process.exit(1); }
const unesc = (s) => s.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&amp;/g, '&');
const html = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

const casos = [];
for (const f of readdirSync(dirXml).filter((n) => /^TEST-.*\.xml$/.test(n))) {
  const xml = readFileSync(`${dirXml}/${f}`, 'utf8');
  for (const m of xml.matchAll(/<testcase\b([^>]*?)(\/>|>([\s\S]*?)<\/testcase>)/g)) {
    const attr = (n) => unesc((m[1].match(new RegExp('\\b' + n + '="([^"]*)"')) || [])[1] ?? '');
    const cuerpo = m[3] ?? '';
    const estado = /<failure|<error/.test(cuerpo) ? 'FALLÓ' : /<skipped/.test(cuerpo) ? 'OMITIDA' : 'OK';
    casos.push({ clase: attr('classname').split('.').pop(), nombre: attr('name'), tiempo: Number(attr('time') || 0), estado });
  }
}
const total = casos.length, ok = casos.filter((c) => c.estado === 'OK').length;
const fallos = casos.filter((c) => c.estado === 'FALLÓ').length, omit = total - ok - fallos;

// Cobertura global a partir de jacoco.csv (GROUP,PACKAGE,CLASS,INSTR_MISSED,INSTR_COVERED,BRANCH_MISSED,BRANCH_COVERED,LINE_MISSED,LINE_COVERED,...)
let cov = '';
const csv = 'target/site/jacoco/jacoco.csv';
if (existsSync(csv)) {
  const filas = readFileSync(csv, 'utf8').trim().split(/\r?\n/).slice(1).map((l) => l.split(','));
  const suma = (i) => filas.reduce((a, c) => a + Number(c[i] || 0), 0);
  const pct = (m, c) => (m + c ? ((c / (m + c)) * 100).toFixed(1) : '0.0') + '%';
  const [im, ic, bm, bc, lm, lc] = [3, 4, 5, 6, 7, 8].map(suma);
  cov = `<h2>Cobertura de código (JaCoCo)</h2><table><tr><th>Instrucciones</th><th>Ramas</th><th>Líneas</th></tr>
<tr><td>${pct(im, ic)} (${ic}/${im + ic})</td><td>${pct(bm, bc)} (${bc}/${bm + bc})</td><td>${pct(lm, lc)} (${lc}/${lm + lc})</td></tr></table>
<p>Detalle por paquete y clase: <code>target/site/jacoco/index.html</code></p>`;
}
const veredicto = fallos === 0 && total > 0 ? 'APROBADO' : 'CON FALLOS';
const filasHtml = casos.map((c) => `<tr class="${c.estado === 'OK' ? 'ok' : 'mal'}"><td>${html(c.clase)}</td><td>${html(c.nombre)}</td><td>${c.estado}</td><td>${c.tiempo.toFixed(3)} s</td></tr>`).join('\n');
const doc = `<!doctype html><html lang="es"><meta charset="utf-8"><title>Informe de pruebas unitarias – Back-end</title>
<style>body{font:14px/1.4 Arial,sans-serif;margin:32px;color:#1a1a1a}.sub{color:#555}table{border-collapse:collapse;width:100%;margin:12px 0}th,td{border:1px solid #ccc;padding:6px 8px;text-align:left}th{background:#eee}
.ok td:nth-child(3){color:#0a7a2f;font-weight:700}.mal td{background:#fde8e8}.mal td:nth-child(3){color:#b00020;font-weight:700}
.v{display:inline-block;padding:6px 14px;border-radius:6px;color:#fff;font-weight:700;background:${veredicto === 'APROBADO' ? '#0a7a2f' : '#b00020'}}</style>
<h1>VozCliente – Informe de pruebas unitarias (Back-end)</h1>
<p class="sub">Spring Boot · JUnit 5 + JaCoCo · Generado: ${new Date().toLocaleString('es-CR')}</p><p><span class="v">${veredicto}</span></p>
<table><tr><th>Total</th><th>Exitosas</th><th>Fallidas</th><th>Omitidas</th></tr><tr><td>${total}</td><td>${ok}</td><td>${fallos}</td><td>${omit}</td></tr></table>
${cov}<h2>Detalle de las pruebas</h2><table><tr><th>Clase</th><th>Prueba</th><th>Resultado</th><th>Tiempo</th></tr>${filasHtml}</table></html>`;
writeFileSync('target/informe-pruebas-back.html', doc);
console.log('HTML: target/informe-pruebas-back.html');

const candidatos = [process.env.CHROME_BIN, '/usr/bin/google-chrome', '/usr/bin/chromium', '/usr/bin/chromium-browser',
  '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe', 'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe', 'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe'].filter(Boolean);
const chrome = candidatos.find((p) => existsSync(p));
if (!chrome) { console.warn('No encontré Chrome/Edge. Abre el HTML y usa Imprimir > Guardar como PDF, o define CHROME_BIN.'); process.exit(0); }
const pdf = resolve('target/informe-pruebas-back.pdf');
execFileSync(chrome, ['--headless', '--no-sandbox', '--disable-gpu', '--no-pdf-header-footer', `--print-to-pdf=${pdf}`, pathToFileURL(resolve('target/informe-pruebas-back.html')).href], { stdio: 'ignore' });
console.log('PDF : target/informe-pruebas-back.pdf');
