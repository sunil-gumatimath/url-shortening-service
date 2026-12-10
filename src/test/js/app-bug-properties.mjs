// Regression properties for UI bugs fixed in b743557 (CodeRabbit findings).
// Run: node src/test/js/app-bug-properties.mjs [path-to-app.js]
// Exits non-zero if any property fails. Minimal DOM stub: only the surface app.js touches at load.
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';
import assert from 'node:assert/strict';

const appPath = process.argv[2] ?? fileURLToPath(new URL('../../main/resources/static/app.js', import.meta.url));
const code = readFileSync(appPath, 'utf8');

class El {
  constructor(tag = 'div') {
    this.tagName = tag.toUpperCase();
    this.children = []; this.value = ''; this.textContent = '';
    this.disabled = false; this.href = ''; this.type = ''; this.className = '';
    this.style = {}; this.dataset = {}; this.listeners = {}; this._classes = new Set();
    this.classList = {
      add: (...c) => c.forEach((x) => this._classes.add(x)),
      remove: (...c) => c.forEach((x) => this._classes.delete(x)),
      contains: (c) => this._classes.has(c),
    };
  }
  set innerHTML(v) { this._html = v; if (v === '') this.children = []; }
  get innerHTML() { return this._html ?? ''; }
  addEventListener(name, fn) { this.listeners[name] = fn; }
  appendChild(c) { this.children.push(c); return c; }
  append(...cs) { cs.forEach((c) => this.children.push(c)); }
  setAttribute() {}
}

function deferred() {
  let resolve, reject;
  const promise = new Promise((res, rej) => { resolve = res; reject = rej; });
  return { promise, resolve, reject };
}

const statsRes = (data) => ({ ok: true, status: 200, json: async () => data });
const statsFor = (code, url) => ({
  shortCode: code, url, accessCount: 1,
  createdAt: '2026-12-10T00:00:00Z', updatedAt: '2026-12-10T00:00:00Z',
});

function loadApp({ storage = {}, fetchHandler }) {
  const registry = new Map();
  const document = {
    getElementById: (id) => {
      if (!registry.has(id)) registry.set(id, new El());
      return registry.get(id);
    },
    createElement: (tag) => new El(tag),
  };
  const localStorage = {
    getItem: storage.getItem ?? (() => null),
    setItem: storage.setItem ?? (() => {}),
    removeItem: storage.removeItem ?? (() => {}),
  };
  const ctx = {
    document, localStorage, console, setTimeout, clearTimeout,
    fetch: fetchHandler,
    navigator: { clipboard: { writeText: async () => {} } },
    window: { location: { origin: 'http://127.0.0.1:8080' } },
  };
  vm.createContext(ctx);
  vm.runInContext(code + '\n;globalThis.__api = { lookupCode, addRecentItem };', ctx);
  return { els: (id) => document.getElementById(id), api: ctx.__api };
}

let failures = 0;
async function check(name, fn) {
  try { await fn(); console.log(`PASS ${name}`); }
  catch (e) { failures++; console.log(`FAIL ${name}: ${e.message}`); }
}

// 1. Stale lookup must not overwrite a newer lookup (latestLookupId guard).
await check('stale lookup response is ignored', async () => {
  const dA = deferred(), dB = deferred();
  let calls = 0;
  const { els, api } = loadApp({
    fetchHandler: () => (++calls === 1 ? dA.promise : dB.promise),
  });
  const pA = api.lookupCode('AAAA');
  const pB = api.lookupCode('BBBB');
  dB.resolve(statsRes(statsFor('BBBB', 'https://b.example/')));
  await pB;
  dA.resolve(statsRes(statsFor('AAAA', 'https://a.example/')));
  await pA;
  assert.equal(els('detail-short-link').textContent, '/shorten/BBBB');
  assert.equal(els('update-url-input').value, 'https://b.example/');
});

// 2. Refreshing stats must not clobber an unsaved edit to the same link.
await check('unsaved edit survives stats refresh of same link', async () => {
  const { els, api } = loadApp({
    fetchHandler: async (url) => {
      const code = url.match(/\/shorten\/([^/]+)\/stats/)?.[1];
      return statsRes(statsFor(code, `https://${code.toLowerCase()}.example/`));
    },
  });
  await api.lookupCode('XXXX');
  els('update-url-input').value = 'https://edited.example/';
  await api.lookupCode('XXXX');
  assert.equal(els('update-url-input').value, 'https://edited.example/');
  await api.lookupCode('YYYY');
  assert.equal(els('update-url-input').value, 'https://yyyy.example/');
});

// 3. localStorage failures must not crash save/clear flows.
await check('throwing localStorage.setItem does not propagate', async () => {
  const { api } = loadApp({
    storage: { setItem: () => { throw new Error('QuotaExceeded'); } },
    fetchHandler: async () => statsRes(statsFor('Z', 'https://z.example/')),
  });
  api.addRecentItem({ shortCode: 'ZZZZ', url: 'https://z.example/', createdAt: '2026-12-10T00:00:00Z' });
});

await check('throwing localStorage.removeItem does not propagate', async () => {
  const { els } = loadApp({
    storage: { removeItem: () => { throw new Error('SecurityError'); } },
    fetchHandler: async () => statsRes(statsFor('Z', 'https://z.example/')),
  });
  els('clear-history-btn').listeners.click();
});

// 4. Deleting link A while B is displayed must not clear/hide B's panel (codeToDelete capture).
await check('delete of previous link does not disturb current link', async () => {
  let deleteGate = null;
  const { els, api } = loadApp({
    fetchHandler: (url, opts) => {
      if (opts?.method === 'DELETE') { deleteGate = deferred(); return deleteGate.promise; }
      const code = url.match(/\/shorten\/([^/]+)\/stats/)?.[1];
      return Promise.resolve(statsRes(statsFor(code, `https://${code}.example/`)));
    },
  });
  await api.lookupCode('AAAA');
  els('delete-btn').listeners.click(); // arm confirmation
  const deleteDone = els('delete-btn').listeners.click(); // starts DELETE (pending)
  els('code-input').value = 'BBBB'; // user types the next code, as in real use
  await api.lookupCode('BBBB'); // user switches link mid-delete
  deleteGate.resolve({ ok: true, status: 204, json: async () => ({}) });
  await deleteDone;
  await new Promise((r) => setTimeout(r, 0));
  assert.equal(els('code-input').value, 'BBBB');
  assert.equal(els('detail-short-link').textContent, '/shorten/BBBB');
  assert.equal(els('manage-panel').classList.contains('hidden'), false);
});

// CE-11 fixed: tampered/non-array localStorage is ignored instead of crashing page load;
// malformed entries (missing shortCode/url strings) are filtered out.
await check('tampered localStorage shapes are ignored', async () => {
  const a = loadApp({
    storage: { getItem: () => '123' },
    fetchHandler: async () => statsRes(statsFor('Z', 'https://z.example/')),
  });
  assert.equal(a.els('recent-list').children.length, 0);
  const b = loadApp({
    storage: { getItem: () => '[{"x":1},{"shortCode":"OK99","url":"https://ok.example/"}]' },
    fetchHandler: async () => statsRes(statsFor('Z', 'https://z.example/')),
  });
  assert.equal(b.els('recent-list').children.length, 1);
});

console.log(failures ? `\n${failures} FAILING` : '\nALL PASS');
process.exit(failures ? 1 : 0);
