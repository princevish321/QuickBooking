// Deterministic mock-DOM tests for the IRCTC browser-stealth JS in
// IrctcBrowserStealthConfig.kt (ui.webview).
//
// Extracts the stealthJs() string literal(s) from the Kotlin source
// (triple-quoted or regular quoted; concatenation -> joined literals, with
// the largest single literal as fallback), runs the JS in node:vm against
// mocks (window={}, navigator={webdriver:true, userAgent:'...wv...',
// plugins:[], languages:['en-US'], language:'en-US',
// platform:'Linux armv8l'}, minimal document stub, real Object), and asserts:
//   - navigator.webdriver is no longer === true
//   - window.chrome.runtime is present
//   - navigator.plugins.length > 0 (impl count reported; >=3 expected)
//   - navigator.languages includes an 'en*' entry ('en-IN' when the JS
//     source mentions it)
// viewportJs(true) is checked at string level (width=980 +
// user-scalable=yes) when extractable. No sleeps; exit non-zero on failure.
// Run: node tools/irctc-stealth-node-test.mjs
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const KT_PATH = fileURLToPath(new URL(
  '../app/src/main/java/com/quickbooking/app/ui/webview/IrctcBrowserStealthConfig.kt',
  import.meta.url));

const results = [];
function check(name, ok, detail = '') {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? ' — ' + detail : ''}`);
}
function summary() {
  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  return failed.length ? 1 : 0;
}

let src = null;
try {
  src = readFileSync(KT_PATH, 'utf8');
} catch (e) {
  check('impl file exists (IrctcBrowserStealthConfig.kt)', false,
    `${KT_PATH} not readable (${e.code || e.message}); impl may not have landed yet`);
  process.exit(summary());
}
check('impl file exists (IrctcBrowserStealthConfig.kt)', true, KT_PATH);

// ---------- Kotlin string extraction ----------

function unescapeKotlin(s) {
  return s.replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_m, esc) => {
    if (esc.startsWith('u')) return String.fromCharCode(parseInt(esc.slice(1), 16));
    switch (esc) {
      case 'n': return '\n';
      case 't': return '\t';
      case 'r': return '\r';
      case '"': return '"';
      case "'": return "'";
      case '\\': return '\\';
      case '$': return '$';
      case 'b': return '\b';
      default: return esc;
    }
  });
}

// All Kotlin string literals in `text`, in source order. Triple-quoted
// spans are masked out before the regular-quoted scan so quotes inside
// raw JS are not misread.
function extractLiterals(text) {
  const lits = [];
  let masked = '';
  let i = 0;
  while (i < text.length) {
    if (text.startsWith('"""', i)) {
      const end = text.indexOf('"""', i + 3);
      if (end < 0) break;
      lits.push({ value: text.slice(i + 3, end), triple: true, index: i });
      masked += ' '.repeat(end + 3 - i);
      i = end + 3;
    } else {
      masked += text[i];
      i++;
    }
  }
  const re = /"((?:\\.|[^"\\])*)"/g;
  let m;
  while ((m = re.exec(masked))) {
    lits.push({ value: unescapeKotlin(m[1]), triple: false, index: m.index });
  }
  lits.sort((a, b) => a.index - b.index);
  return lits;
}

// Handle Kotlin trimMargin()/pipe-prefixed raw strings when present.
function stripPipeMargins(value) {
  const lines = value.split('\n');
  const nonEmpty = lines.filter((l) => l.trim().length > 0);
  if (nonEmpty.length > 0 && nonEmpty.every((l) => /^\s*\|/.test(l))) {
    return lines.map((l) => l.replace(/^\s*\|/, '')).join('\n');
  }
  return value;
}

const MARKERS = ['webdriver', 'chrome', 'plugins', 'languages'];
function markerScore(s) {
  const lower = String(s).toLowerCase();
  return MARKERS.filter((mk) => lower.includes(mk)).length;
}

// Slice out `fun <name>(...)`: string/comment-aware scan from the signature.
// Block body -> matching closing brace; expression body (= ...) -> next
// shallow member declaration. JS `var`/`fun` words inside Kotlin string
// literals must not terminate the slice, hence full string tracking.
function functionSlice(srcText, name) {
  const re = new RegExp(`fun\\s+${name}\\s*\\(`);
  const m = re.exec(srcText);
  if (!m) return null;
  const start = m.index;
  let mode = 'code'; // code | triple | dq | line | block
  let phase = 'sig'; // sig | block | expr
  let depth = 0;
  let i = start;
  while (i < srcText.length) {
    const c = srcText[i];
    const n = srcText[i + 1] || '';
    if (mode === 'line') { if (c === '\n') mode = 'code'; i++; continue; }
    if (mode === 'block') { if (c === '*' && n === '/') { mode = 'code'; i += 2; } else i++; continue; }
    if (mode === 'triple') { if (srcText.startsWith('"""', i)) { mode = 'code'; i += 3; } else i++; continue; }
    if (mode === 'dq') {
      if (c === '\\') { i += 2; continue; }
      if (c === '"') mode = 'code';
      i++; continue;
    }
    // code mode
    if (c === '/' && n === '/') { mode = 'line'; i += 2; continue; }
    if (c === '/' && n === '*') { mode = 'block'; i += 2; continue; }
    if (srcText.startsWith('"""', i)) { mode = 'triple'; i += 3; continue; }
    if (c === '"') { mode = 'dq'; i++; continue; }
    if (phase === 'sig') {
      if (c === '{') { phase = 'block'; depth = 1; i++; continue; }
      if (c === '=') { phase = 'expr'; i++; continue; }
      i++; continue;
    }
    if (phase === 'block') {
      if (c === '{') depth++;
      else if (c === '}' && --depth === 0) return srcText.slice(start, i + 1);
      i++; continue;
    }
    // expression body: ends at next shallow member declaration (code mode only)
    if (c === '\n' && /^\n[ \t]{0,12}(?:fun|val|var|const\s+val|class|object)\s/.test(srcText.slice(i, i + 40))) {
      return srcText.slice(start, i);
    }
    i++;
  }
  return srcText.slice(start);
}

// Best JS candidate from a Kotlin function slice: joined literals
// (concatenation) vs largest single literal, whichever scores more
// stealth markers (tie -> joined). Falls back to the best literal in
// the whole file (e.g. a delegated const val) when the slice scores low.
function pickJs(srcText, fnName, { wholeFileFallback = false } = {}) {
  const slice = functionSlice(srcText, fnName);
  if (slice == null) return { js: null, how: `fun ${fnName} not found` };
  const values = extractLiterals(slice).map((l) => stripPipeMargins(l.value));
  if (values.length === 0) return { js: null, how: `no string literal in fun ${fnName}` };
  const joined = values.join('');
  const largest = values.reduce((a, b) => (b.length > a.length ? b : a), '');
  const byJoined = markerScore(joined) >= markerScore(largest);
  let js = byJoined ? joined : largest;
  let how = `${fnName}: ${values.length} literal(s), len=${js.length} via ${byJoined ? 'joined' : 'largest'}`;
  if (wholeFileFallback && markerScore(js) < 2) {
    const all = extractLiterals(srcText).map((l) => stripPipeMargins(l.value));
    const best = all
      .map((v) => ({ v, s: markerScore(v) }))
      .sort((a, b) => (b.s - a.s) || (b.v.length - a.v.length))[0];
    if (best && best.s > markerScore(js)) {
      js = best.v;
      how = `${fnName}: fallback whole-file literal, len=${js.length} score=${best.s}`;
    }
  }
  return { js, how };
}

// ---------- tolerant source-level contract checks ----------
check('source: ENTRY_URL train-search path present',
  src.includes('irctc.co.in/nget/train-search'),
  src.includes('irctc.co.in/nget/train-search') ? 'found' : 'path not found in impl source');
check('source: en-IN accept-language present',
  src.includes('en-IN') && src.includes('q=0.9'),
  src.includes('en-IN') && src.includes('q=0.9')
    ? 'found' : `en-IN=${src.includes('en-IN')} q=0.9=${src.includes('q=0.9')}`);

// ---------- extract stealth JS ----------
const stealth = pickJs(src, 'stealthJs', { wholeFileFallback: true });
check('extract: stealthJs() JS found', !!stealth.js && stealth.js.length > 0,
  stealth.js ? stealth.how : `extraction failed: ${stealth.how}`);
if (!stealth.js) {
  console.log('FAIL cannot run stealth JS without extracted source; aborting remaining checks');
  process.exit(summary());
}
const stealthJs = stealth.js;
for (const mk of MARKERS) {
  check(`source: stealthJs contains '${mk}' (case-insensitive)`,
    stealthJs.toLowerCase().includes(mk),
    stealthJs.toLowerCase().includes(mk) ? 'present' : 'absent in extracted JS');
}

// viewportJs(true): string-level only, when extractable.
{
  const vp = pickJs(src, 'viewportJs');
  // Region-based fallback (master audit): viewportJs now derives its grid
  // initial-scale via String.format, so the first extracted literal is the
  // format string; assert against the whole function region instead.
  const vpStart = src.indexOf('fun viewportJs');
  const vpRegion = vpStart >= 0 ? src.slice(vpStart, vpStart + 3000) : '';
  const vpText = (vp.js && vp.js.includes('width=980')) ? vp.js : vpRegion;
  if (vpText) {
    check('viewportJs(true) contains width=980', vpText.includes('width=980'),
      vpText.includes('width=980') ? vp.how : `region=${JSON.stringify(vpText.slice(0, 120))}`);
    check('viewportJs(true) contains user-scalable=yes', vpText.includes('user-scalable=yes'),
      vpText.includes('user-scalable=yes') ? 'present' : `region=${JSON.stringify(vpText.slice(0, 120))}`);
  } else {
    console.log(`SKIP viewportJs(true) string check — not extractable (${vp.how})`);
  }
}

// ---------- mock environment (per spec) ----------
const navigatorMock = {
  webdriver: true,
  userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240905.003; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/126.0.6478.122 Mobile Safari/537.36',
  plugins: [],
  languages: ['en-US'],
  language: 'en-US',
  platform: 'Linux armv8l',
};
const documentMock = {
  readyState: 'complete',
  documentElement: { style: {} },
  head: { appendChild() {}, style: {} },
  body: { appendChild() {}, style: {} },
  createElement(tag) {
    return {
      tagName: String(tag).toUpperCase(), style: {},
      setAttribute() {}, getAttribute: () => null,
      appendChild() {}, childNodes: [],
    };
  },
  querySelector() { return null; },
  querySelectorAll() { return []; },
  getElementsByTagName() { return []; },
  addEventListener() {}, removeEventListener() {},
};
const windowMock = {};
const sandbox = {
  console,
  window: windowMock,
  navigator: navigatorMock,
  document: documentMock,
  location: { href: 'https://www.irctc.co.in/nget/train-search' },
  screen: {
    width: 412, height: 915, availWidth: 412, availHeight: 915,
    colorDepth: 24, orientation: { type: 'portrait-primary' },
  },
  history: {},
  setTimeout, clearTimeout, setInterval, clearInterval,
};
windowMock.navigator = navigatorMock;
windowMock.document = documentMock;
windowMock.location = sandbox.location;
windowMock.window = windowMock;
windowMock.self = windowMock;
windowMock.globalThis = windowMock;
sandbox.globalThis = sandbox;
sandbox.self = sandbox;

let loadError = null;
try {
  vm.createContext(sandbox);
  vm.runInContext(stealthJs, sandbox, { filename: 'extracted-stealthJs.js', timeout: 5000 });
} catch (e) {
  loadError = e;
}
check('vm: stealthJs evaluates without throwing', !loadError,
  loadError ? `${loadError.name}: ${String(loadError.message).split('\n')[0]}` : 'ok');

// ---------- behavioral assertions ----------
check('vm: navigator.webdriver !== true after stealth JS',
  navigatorMock.webdriver !== true,
  `navigator.webdriver=${String(navigatorMock.webdriver)}`);

const chromeObj = (windowMock.chrome && windowMock.chrome.runtime)
  ? windowMock.chrome
  : (sandbox.chrome && sandbox.chrome.runtime ? sandbox.chrome : null);
check('vm: window.chrome.runtime present',
  !!(windowMock.chrome && windowMock.chrome.runtime),
  windowMock.chrome && windowMock.chrome.runtime
    ? 'window.chrome.runtime present'
    : (chromeObj ? 'present as bare global `chrome`, not on window' : 'absent'));

// Property reads go through getters the JS may have installed; a throwing
// getter must become a FAIL check, never crash the harness before summary.
function safeRead(label, fn) {
  try { return { ok: true, value: fn() }; }
  catch (e) { return { ok: false, error: `${label} threw ${e.name}: ${String(e.message).split('\n')[0]}` }; }
}

const pluginsRead = safeRead('navigator.plugins', () => navigatorMock.plugins);
const pluginLen = pluginsRead.ok && pluginsRead.value && typeof pluginsRead.value.length === 'number'
  ? pluginsRead.value.length : 0;
check('vm: navigator.plugins.length > 0',
  pluginsRead.ok && pluginLen > 0,
  pluginsRead.ok
    ? `length=${pluginLen} (impl expected >=3; lenient floor is >0 per adapted assertion)`
    : pluginsRead.error);

const langsRead = safeRead('navigator.languages', () => navigatorMock.languages);
const langs = langsRead.ok && langsRead.value && typeof langsRead.value.length === 'number'
  ? Array.from(langsRead.value).map(String) : [];
check("vm: navigator.languages includes an 'en' entry",
  langsRead.ok && langs.some((l) => l.toLowerCase().startsWith('en')),
  langsRead.ok ? `languages=${JSON.stringify(langs)}` : langsRead.error);
if (stealthJs.includes('en-IN')) {
  check("vm: navigator.languages includes 'en-IN' (JS source mentions en-IN)",
    langsRead.ok && langs.includes('en-IN'),
    langsRead.ok ? `languages=${JSON.stringify(langs)}` : langsRead.error);
} else {
  console.log("SKIP vm: 'en-IN' in languages — extracted JS does not mention en-IN");
}
if (stealthJs.includes('userAgent') && stealthJs.includes('wv')) {
  const uaRead = safeRead('navigator.userAgent', () => navigatorMock.userAgent);
  check("vm: navigator.userAgent has no '; wv)' after stealth JS",
    uaRead.ok && !String(uaRead.value).includes('; wv)'),
    uaRead.ok ? `userAgent=${String(uaRead.value).slice(0, 120)}` : uaRead.error);
} else {
  console.log('SKIP vm: userAgent/wv cleanup — extracted JS does not mention both');
}
if (/['"]language['"]/.test(stealthJs)) {
  const langRead = safeRead('navigator.language', () => navigatorMock.language);
  check("vm: navigator.language starts with 'en'",
    langRead.ok && String(langRead.value || '').toLowerCase().startsWith('en'),
    langRead.ok ? `language=${String(langRead.value)}` : langRead.error);
} else {
  console.log('SKIP vm: language check — extracted JS does not set language');
}

process.exit(summary());
