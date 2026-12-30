// OCR en español sin binarios nativos (Tesseract compilado a WebAssembly).
// Acepta la misma forma de uso que la orden «tesseract»: ocr.mjs imagen stdout -l spa ... tsv
import { createWorker } from 'tesseract.js';
import { fileURLToPath } from 'node:url';

const args = process.argv.slice(2);
if (args[0] === '--version') {
  console.log('tesseract.js (WebAssembly)');
  process.exit(0);
}
const lang = args[args.indexOf('-l') + 1];
if (!args[0] || lang !== 'spa') {
  console.error('Uso: ocr.mjs imagen stdout -l spa tsv');
  process.exit(2);
}
// Los datos de idioma vienen del paquete npm: no se descarga nada al ejecutar.
const langPath = fileURLToPath(new URL('./node_modules/@tesseract.js-data/spa/4.0.0_best_int', import.meta.url));
const worker = await createWorker(lang, 1, { langPath, gzip: true, cacheMethod: 'none' });
const { data } = await worker.recognize(args[0], {}, { text: false, tsv: true });
await worker.terminate();
process.stdout.write(data.tsv);
