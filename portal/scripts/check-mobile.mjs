// Verifica overflow horizontal nas 3 telas em 390px e gera os screenshots mobile.
// Uso: com `npm run mock` e `npm run dev` de pe: BASE_URL=http://127.0.0.1:5173 npm run check:mobile
// Chromium: CHROMIUM_PATH (opcional; senao usa o do Playwright).
import { chromium } from 'playwright-core';

const base = process.env.BASE_URL ?? 'http://127.0.0.1:5173';
const WIDTH = 390;
const tabs = [['Grafo', 'grafo', 'dark'], ['Busca', 'busca', 'light'], ['Contratos', 'contratos', 'light']];

const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || undefined });
let failed = false;
for (const [tab, slug, theme] of tabs) {
  const page = await browser.newPage({ viewport: { width: WIDTH, height: 844 }, colorScheme: theme });
  await page.addInitScript((t) => localStorage.setItem('theme', t), theme);
  await page.goto(base);
  await page.getByRole('tab', { name: new RegExp(tab, 'i') }).click();
  if (tab === 'Busca') {
    await page.getByRole('searchbox').fill('multa');
    await page.getByRole('button', { name: /buscar/i }).click();
  }
  await page.waitForTimeout(500);
  const scrollWidth = await page.evaluate(() => document.documentElement.scrollWidth);
  console.log(`${tab}: scrollWidth=${scrollWidth}`);
  if (scrollWidth > WIDTH) failed = true;
  if (process.env.SHOTS_DIR) await page.screenshot({ path: `${process.env.SHOTS_DIR}/mobile-${slug}-${theme === 'dark' ? 'escuro' : 'claro'}.png` });
  await page.close();
}
await browser.close();
process.exit(failed ? 1 : 0);
