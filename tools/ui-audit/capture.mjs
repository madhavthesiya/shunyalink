// UI audit capture (plan U0 now, U9 after the revamp): for every route, screenshots at 360 px and
// 1280 px in light and dark, axe in both themes, a horizontal-scroll check at 360 px, and Lighthouse
// (mobile, median of 3) on the public pages. Writes to docs/ui/<label>/.
//
//   bash tools/ui-audit/stack.sh up
//   cd tools/ui-audit && npm ci && npx playwright install chromium && node capture.mjs [label]
import { chromium } from 'playwright';
import AxeBuilder from '@axe-core/playwright';
import lighthouse from 'lighthouse';
import { launch } from 'chrome-launcher';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const stack = JSON.parse(fs.readFileSync(path.join(here, '.stack.json'), 'utf8'));
const label = process.argv[2] || 'baseline';
const out = path.join(here, '..', '..', 'docs', 'ui', label);
fs.mkdirSync(path.join(out, 'screens'), { recursive: true });

const routes = [
  { name: 'home', path: '/' },
  { name: 'login', path: '/login' },
  { name: 'register', path: '/register' },
  { name: 'forgot-password', path: '/forgot-password' },
  { name: 'reset-password', path: '/reset-password?token=example' },
  { name: 'dashboard', path: '/dashboard', auth: true },
  { name: 'insights', path: `/dashboard/insights/${stack.link}`, auth: true },
  { name: 'bio-profile', path: `/${stack.username}` },
  { name: 'cp-portfolio', path: `/cp/${stack.username}` },
  { name: 'password-page', path: `/p/${stack.passwordLink}` },
  { name: 'blocked-page', path: `/blocked/${stack.blockedLink}` },
  { name: 'not-found', path: '/this-page-does-not-exist-xyz' },
  // pages added by the revamp (not in the U0 baseline)
  { name: 'bio-editor', path: '/dashboard/bio', auth: true },
  { name: 'account', path: '/dashboard/account', auth: true },
];
const viewports = { mobile: { width: 360, height: 800 }, desktop: { width: 1280, height: 800 } };
const themes = ['light', 'dark'];

const login = await fetch(`${stack.api}/api/v1/auth/login`, {
  method: 'POST', headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ email: stack.email, password: stack.password }),
}).then(r => r.json());

const browser = await chromium.launch();
const results = { label, date: new Date().toISOString(), routes: {} };

for (const route of routes) {
  const r = (results.routes[route.name] = { path: route.path, axe: {}, horizontalScroll360: null });
  for (const [vpName, viewport] of Object.entries(viewports)) {
    for (const theme of themes) {
      const context = await browser.newContext({ viewport, deviceScaleFactor: 1, reducedMotion: 'reduce' });
      await context.addInitScript(([t, auth]) => {
        localStorage.setItem('theme', t);
        if (auth) {
          localStorage.setItem('authToken', auth.token);
          localStorage.setItem('userEmail', auth.email);
          localStorage.setItem('userName', auth.name);
        }
      }, [theme, route.auth ? login : null]);
      const page = await context.newPage();
      await page.goto(stack.web + route.path, { waitUntil: 'networkidle', timeout: 30000 }).catch(() => {});
      await page.waitForTimeout(1500); // late client fetches and entrance animations
      await page.screenshot({
        path: path.join(out, 'screens', `${route.name}-${vpName}-${theme}.jpg`),
        fullPage: true, type: 'jpeg', quality: 50,
      });
      if (vpName === 'mobile' && theme === 'dark') {
        r.horizontalScroll360 = await page.evaluate(
          () => document.documentElement.scrollWidth > document.documentElement.clientWidth);
      }
      if (vpName === 'desktop') {
        const axe = await new AxeBuilder({ page }).analyze();
        const byImpact = {};
        for (const v of axe.violations) byImpact[v.impact] = (byImpact[v.impact] || 0) + v.nodes.length;
        r.axe[theme] = {
          byImpact,
          rules: axe.violations.map(v => ({ id: v.id, impact: v.impact, nodes: v.nodes.length, help: v.help })),
        };
      }
      await context.close();
    }
  }
  console.log(`captured ${route.name}`);
}
await browser.close();

// Lighthouse on the public pages: the default mobile profile, median of 3 runs per page
const chrome = await launch({ chromePath: chromium.executablePath(), chromeFlags: ['--headless=new'] });
results.lighthouse = {};
for (const name of ['home', 'bio-profile', 'password-page', 'login']) {
  const runs = [];
  for (let i = 0; i < 3; i++) {
    const { lhr } = await lighthouse(stack.web + routes.find(x => x.name === name).path, {
      port: chrome.port, output: 'json', logLevel: 'error',
      onlyCategories: ['performance', 'accessibility', 'best-practices', 'seo'],
    });
    runs.push({
      performance: Math.round(lhr.categories.performance.score * 100),
      accessibility: Math.round(lhr.categories.accessibility.score * 100),
      bestPractices: Math.round(lhr.categories['best-practices'].score * 100),
      seo: Math.round(lhr.categories.seo.score * 100),
      lcpMs: Math.round(lhr.audits['largest-contentful-paint'].numericValue),
      tbtMs: Math.round(lhr.audits['total-blocking-time'].numericValue),
      cls: Number(lhr.audits['cumulative-layout-shift'].numericValue.toFixed(3)),
    });
  }
  const median = k => runs.map(x => x[k]).sort((a, b) => a - b)[1];
  results.lighthouse[name] = {
    median: Object.fromEntries(Object.keys(runs[0]).map(k => [k, median(k)])),
    runs,
  };
  console.log(`lighthouse ${name}: ${JSON.stringify(results.lighthouse[name].median)}`);
}
// Client JavaScript, measured as in U0: every file in .next/static/chunks, uncompressed
const chunks = path.join(here, '..', '..', 'frontend', '.next', 'static', 'chunks');
const js = fs.readdirSync(chunks, { recursive: true }).filter(f => f.endsWith('.js'))
  .map(f => fs.statSync(path.join(chunks, f)).size);
results.clientJs = { files: js.length, kb: Math.round(js.reduce((a, b) => a + b, 0) / 1024) };
console.log(`client JS: ${results.clientJs.files} files, ${results.clientJs.kb} KB`);
fs.writeFileSync(path.join(out, 'results.json'), JSON.stringify(results, null, 2));
console.log(`Results in ${out}`);
// On Windows, chrome-launcher can fail to delete its temporary profile (EPERM) after Chrome exits.
// The results are already written, so that cleanup error must not fail the run.
try { await chrome.kill(); } catch (e) { console.warn(`chrome cleanup: ${e.code || e.message}`); }
