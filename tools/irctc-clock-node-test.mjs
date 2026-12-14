// Deterministic mock-DOM tests for the IRCTC header-clock JS inside
// AutoFillScript.kt. Extracts the clock/retry JS by anchor-based search
// (tolerant to renames), runs it in node:vm against mock DOM/clock/fetch,
// and asserts the fixed contracts:
//   - header bracket text "10-Dec-2026 [18:28:42]" tick-edge emits
//     'irctcClock' with text|now whose implied offset is +8000ms (±150)
//   - fetch/XHR timeStamp hook emits 'irctcClockApi' with epoch ms|now
//   - "Booking not yet started" fast retry ticks every 350ms and clicks
//     the availability box while the toast is visible
// No real sleeps (manual Date.now); run: node tools/irctc-clock-node-test.mjs
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const KT_PATH = fileURLToPath(new URL(
  '../app/src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt', import.meta.url));
const src = readFileSync(KT_PATH, 'utf8');

const results = [];
function check(name, ok, detail = '') {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? ' — ' + detail : ''}`);
}

// ---------- time helpers (IST = UTC+5:30, no DST) ----------
const IST_OFFSET_MS = (5 * 60 + 30) * 60_000;
const epochIST = (y, mo, d, h, mi, s) => Date.UTC(y, mo - 1, d, h, mi, s) - IST_OFFSET_MS;
const S41 = epochIST(2026, 12, 10, 18, 28, 41);
const S42 = epochIST(2026, 12, 10, 18, 28, 42);
const S43 = S42 + 1000;
const OFFSET_MS = 8000;
// Device clock at a server tick second + 40ms (device is 8s behind IRCTC).
const deviceAt = (serverSecEpoch) => serverSecEpoch - OFFSET_MS + 40;
const DEVICE_42 = deviceAt(S42);

const MONTHS = { jan: 1, feb: 2, mar: 3, apr: 4, may: 5, jun: 6,
  jul: 7, aug: 8, sep: 9, sept: 9, oct: 10, nov: 11, dec: 12 };

function parseEmittedClock(text, payloadNow) {
  const t = String(text).trim();
  let m = t.match(/(\d{1,2})[- ]([A-Za-z]{3,9})[- ](\d{4})\s*\[\s*(\d{1,2}):(\d{2}):(\d{2})/)
    || t.match(/(\d{1,2})[- ]([A-Za-z]{3,9})[- ](\d{4})[,\s]+(\d{1,2}):(\d{2}):(\d{2})/);
  if (m) {
    const mo = MONTHS[m[2].toLowerCase().slice(0, 3)] || MONTHS[m[2].toLowerCase()];
    if (mo) return epochIST(+m[3], mo, +m[1], +m[4], +m[5], +m[6]);
  }
  m = t.match(/(\d{4})-(\d{1,2})-(\d{1,2})[ T](\d{1,2}):(\d{2}):(\d{2})/);
  if (m) return epochIST(+m[1], +m[2], +m[3], +m[4], +m[5], +m[6]);
  m = t.match(/(\d{1,2})[-/](\d{1,2})[-/](\d{4})[,\s]+(\d{1,2}):(\d{2}):(\d{2})/);
  if (m) return epochIST(+m[3], +m[2], +m[1], +m[4], +m[5], +m[6]);
  m = t.match(/(\d{1,2}):(\d{2}):(\d{2})/);
  if (m) { // time-only: anchor to IST date of payloadNow
    const ist = new Date(payloadNow + IST_OFFSET_MS);
    return epochIST(ist.getUTCFullYear(), ist.getUTCMonth() + 1, ist.getUTCDate(),
      +m[1], +m[2], +m[3]);
  }
  return null;
}

// ---------- extraction utilities ----------
function findMatchingBrace(s, openIdx) {
  const regexPrevChars = '(,=:[!&|?;{}+-*%<>^~';
  const regexPrevWords = new Set(['return', 'typeof', 'case', 'delete', 'void',
    'in', 'of', 'new', 'instanceof', 'else', 'do', 'yield', 'await']);
  let depth = 0, i = openIdx, mode = 'code', lastSig = '', lastWord = '', inClass = false;
  while (i < s.length) {
    const c = s[i], n = s[i + 1] || '';
    if (mode === 'code') {
      if (c === '/' && n === '/') { mode = 'line'; i += 2; continue; }
      if (c === '/' && n === '*') { mode = 'block'; i += 2; continue; }
      if (c === "'") { mode = 'sq'; i++; continue; }
      if (c === '"') { mode = 'dq'; i++; continue; }
      if (c === '`') { mode = 'tpl'; i++; continue; }
      if (c === '/') {
        const canRegex = lastSig === '' || regexPrevChars.includes(lastSig) || regexPrevWords.has(lastWord);
        if (canRegex) { mode = 'regex'; inClass = false; i++; continue; }
      }
      if (c === '{') depth++;
      else if (c === '}') { depth--; if (depth === 0) return i; }
      if (/\s/.test(c)) { i++; continue; }
      if (/[A-Za-z0-9_$]/.test(c)) {
        let j = i;
        while (j < s.length && /[A-Za-z0-9_$]/.test(s[j])) j++;
        lastWord = s.slice(i, j); lastSig = s[j - 1]; i = j; continue;
      }
      lastSig = c; lastWord = ''; i++; continue;
    }
    if (mode === 'line') { if (c === '\n') mode = 'code'; i++; continue; }
    if (mode === 'block') { if (c === '*' && n === '/') { mode = 'code'; i += 2; } else i++; continue; }
    if (mode === 'sq' || mode === 'dq') {
      const q = mode === 'sq' ? "'" : '"';
      if (c === '\\') i += 2;
      else if (c === q) { mode = 'code'; lastSig = 'x'; lastWord = ''; i++; }
      else i++;
      continue;
    }
    if (mode === 'tpl') {
      if (c === '\\') i += 2;
      else if (c === '`') { mode = 'code'; lastSig = 'x'; lastWord = ''; i++; }
      else i++;
      continue;
    }
    // regex mode
    if (c === '\\') { i += 2; continue; }
    if (c === '[') inClass = true;
    else if (c === ']') inClass = false;
    else if (c === '/' && !inClass) {
      i++;
      while (i < s.length && /[a-z]/.test(s[i])) i++;
      mode = 'code'; lastSig = 'x'; lastWord = ''; continue;
    } else if (c === '\n') { mode = 'code'; continue; }
    i++;
  }
  return -1;
}

function allFunctions() {
  const out = [];
  const re = /function\s+([A-Za-z_$][\w$]*)\s*\(/g;
  let m;
  while ((m = re.exec(src))) {
    const open = src.indexOf('{', m.index);
    if (open < 0) continue;
    const close = findMatchingBrace(src, open);
    if (close < 0) continue;
    out.push({ name: m[1], start: m.index, end: close + 1, code: src.slice(m.index, close + 1) });
  }
  return out;
}

function enclosingFunction(idx) {
  const cands = [];
  const re = /function\s*([A-Za-z_$][\w$]*)?\s*\(/g;
  let m;
  while ((m = re.exec(src)) && m.index <= idx) {
    const open = src.indexOf('{', m.index);
    if (open < 0) continue;
    const close = findMatchingBrace(src, open);
    if (close < idx || close < 0) continue;
    let end = close + 1;
    let k = end;
    while (k < src.length && /\s/.test(src[k])) k++;
    if (src[k] === '(' && src[k + 1] === ')') end = k + 2; // IIFE call
    cands.push({ name: m[1] || null, start: m.index, end, code: src.slice(m.index, end), anon: !m[1] });
  }
  cands.sort((a, b) => (a.end - a.start) - (b.end - b.start));
  return cands[0] || null;
}

const fns = allFunctions();
const byName = (name) => fns.find((f) => f.name === name) || null;
const findFn = byName('qbFindHeaderClockText')
  || fns.find((f) => /header/i.test(f.code) && f.code.includes('querySelectorAll')
    && (f.code.includes('QB_') || /[Ff]ind/.test(f.name))) || null;
const detectFn = byName('detectIrctcHeaderClock')
  || fns.find((f) => (f.code.includes("'irctcClock'") || f.code.includes('"irctcClock"'))
    && (f.code.includes('irctcClockScanAtMs') || f.code.includes('qbFindHeaderClock')))
  || fns.find((f) => f.code.includes("'irctcClock'") || f.code.includes('"irctcClock"')) || null;
const hookIdx = src.indexOf('__qbClockHooked');
const hookFn = (hookIdx >= 0 ? byName('qbInstallClockApiHook') : null)
  || (hookIdx >= 0 ? enclosingFunction(hookIdx) : null);
const moIdx = src.indexOf('MutationObserver');
const observerFn = byName('qbAttachClockObserver')
  || (moIdx >= 0 ? enclosingFunction(moIdx) : null);

// Contiguous clock block: from the header-clock comment / first QB_*_RE var
// through the end of detectIrctcHeaderClock (includes all qbClock* helpers
// plus the top-level hook-install call).
let clockBlock = null;
{
  let start = src.indexOf('// --- IRCTC page header clock');
  if (start < 0) {
    const m = src.match(/^\s*(var|const|let)\s+QB_\w*RE\s*=/m);
    start = m ? m.index : -1;
  }
  if (start >= 0 && detectFn) {
    clockBlock = { start, end: detectFn.end, code: src.slice(start, detectFn.end) };
  }
}
const retryStartFn = byName('qbStartNotYetRetry')
  || fns.find((f) => f.code.includes('notYetRetryTimer') && f.code.includes('setInterval')) || null;
const retryToastFn = byName('qbNotYetToastVisible')
  || fns.find((f) => f.code.includes('NOT YET STARTED')) || null;
const retryBookNowFn = byName('qbBookNowEnabled') || null;
const retryStopFn = byName('qbStopNotYetRetry') || null;

// Referenced QB_* regex / numeric const declarations (single complete lines).
// QB_* only: generic uppercase words appear inside string literals (diag
// codes etc.) and must not be treated as declarations.
function gatherDeclLines(codeTexts, excludeRange) {
  const wanted = new Set();
  for (const t of codeTexts) {
    for (const m of t.matchAll(/\b(QB_[A-Z0-9_]+)\b/g)) wanted.add(m[1]);
  }
  const out = [];
  const missing = [];
  let offset = 0;
  for (const line of src.split('\n')) {
    const lineStart = offset;
    offset += line.length + 1;
    if (excludeRange && lineStart >= excludeRange.start && lineStart < excludeRange.end) continue;
    const m = line.match(/^\s*(var|const|let)\s+(QB_[A-Z0-9_]+)\s*=\s*(.*)$/);
    if (!m || !wanted.has(m[2])) continue;
    const rhs = m[3].trim();
    const isRegex = rhs.startsWith('/') && /\/[a-z]*;?$/.test(rhs);
    const isNumber = /^-?[\d_]+;?$/.test(rhs);
    if ((isRegex || isNumber) && !out.some((l) => l.includes(m[2] + ' =') || l.includes(m[2] + '='))) {
      out.push(line.trim());
      wanted.delete(m[2]);
    }
  }
  for (const n of wanted) missing.push(n);
  return { lines: out, missing };
}

const picked = [findFn, detectFn, hookFn, observerFn, retryStartFn, retryToastFn, retryBookNowFn, retryStopFn]
  .filter(Boolean);
const { lines: declLines, missing: missingDecls } = gatherDeclLines(
  picked.map((f) => f.code), clockBlock);

// ---------- source assertions ----------
{
  const reLines = src.split('\n').filter((l) => /^\s*(var|const|let)\s+QB_\w*RE\s*=/.test(l));
  check('source: QB_*_RE vars present', reLines.length > 0,
    reLines.map((l) => l.trim().split('=')[0].trim()).join(', ') || 'none found');
  check('source: a QB regex has bracket form', reLines.some((l) => l.includes('\\[')),
    'no QB_*_RE line contains \\[');
  const moNear = moIdx >= 0 && src.slice(Math.max(0, moIdx - 1500), moIdx + 1500).includes('irctcClock');
  check('source: MutationObserver wired to irctcClock', moNear,
    moIdx < 0 ? 'MutationObserver anchor missing' : 'no irctcClock within ±1500 chars of MutationObserver');
  check('source: fetch/XHR clock hook present (__qbClockHooked + irctcClockApi)',
    src.includes('__qbClockHooked') && src.includes('irctcClockApi'),
    `__qbClockHooked=${src.includes('__qbClockHooked')} irctcClockApi=${src.includes('irctcClockApi')}`);
  check('source: clock finder function found', !!findFn,
    findFn ? findFn.name : 'no qbFindHeaderClockText-like function');
  check('source: clock detect/emit function found', !!detectFn,
    detectFn ? detectFn.name : "no function emitting 'irctcClock'");
  check('source: retry start function found', !!retryStartFn,
    retryStartFn ? retryStartFn.name : 'no notYetRetry setInterval function');
}

// Resolve retry interval from source (numeric literal or named const).
function resolveRetryDelaySource() {
  if (!retryStartFn) return null;
  const code = retryStartFn.code;
  const si = code.lastIndexOf('setInterval(');
  if (si < 0) return { value: null, via: `no setInterval( in extracted fn (len=${code.length})` };
  const tail = code.slice(si, si + 4000);
  const num = tail.match(/,\s*(\d+)\s*\)/);
  if (num) return { value: +num[1], via: 'literal ' + num[1] };
  const ident = tail.match(/,\s*([A-Za-z_$][\w$]*)\s*\)/);
  if (ident) {
    const decl = src.split('\n').find((l) => new RegExp(`^\\s*(var|const|let)\\s+${ident[1]}\\s*=`).test(l));
    if (decl) {
      const v = decl.match(/=\s*(\d[\d_]*)/);
      if (v) return { value: +v[1].replace(/_/g, ''), via: `${ident[1]}=${v[1]}` };
    }
    return { value: null, via: 'unresolved const ' + ident[1] };
  }
  return { value: null, via: `unparsed setInterval tail (len=${code.length})` };
}
{
  const r = resolveRetryDelaySource();
  check('source: not-yet-started retry interval == 350ms', !!r && r.value === 350,
    r ? `resolved ${r.value} via ${r.via}` : 'could not resolve setInterval delay in retry function');
}

// ---------- mock environment ----------
let mockNow = deviceAt(S41);
let toastVisible = false;
let boxClicks = 0;
const emits = [];
const intervals = [];
const clearedIntervals = [];
const timeouts = [];
let timerSeq = 0;
const observers = [];

const headerNode = {
  innerText: '', textContent: '', children: [], className: '', isConnected: true,
  querySelector: () => null, querySelectorAll: () => [],
  getAttribute: () => null, hasAttribute: () => false,
};
function setHeaderText(t) { headerNode.innerText = t; headerNode.textContent = t; }
const bodyNode = { children: [], className: '' };
Object.defineProperty(bodyNode, 'innerText', {
  get: () => headerNode.textContent + (toastVisible ? ' Booking not yet started' : ''),
});
Object.defineProperty(bodyNode, 'textContent', {
  get: () => headerNode.textContent + (toastVisible ? ' Booking not yet started' : ''),
});

const documentMock = {
  body: bodyNode,
  documentElement: { innerText: '', textContent: '' },
  querySelectorAll(sel) {
    sel = String(sel);
    if (sel.includes('app-train-avl-enq')) return [];
    return [headerNode];
  },
  querySelector(sel) { return String(sel).includes('header') ? headerNode : null; },
  contains: () => true,
  addEventListener: () => {},
  removeEventListener: () => {},
};

class FakeMutationObserver {
  constructor(cb) { this.cb = cb; observers.push(this); }
  observe() {}
  disconnect() {}
  takeRecords() { return []; }
}
function fireObservers() {
  for (const o of [...observers]) {
    try {
      o.cb([
        { type: 'characterData', target: headerNode, addedNodes: [], removedNodes: [] },
        { type: 'childList', target: headerNode, addedNodes: [], removedNodes: [] },
      ], o);
    } catch (e) { /* recorded in phase assertions */ }
  }
}

class MockXHR {
  constructor() { this._listeners = {}; this.readyState = 0; this.status = 0; this.responseType = ''; }
  open(method, url) { this._method = method; this._url = url; this.responseURL = url; this.readyState = 1; }
  setRequestHeader() {}
  addEventListener(ev, cb) { (this._listeners[ev] ||= []).push(cb); }
  removeEventListener(ev, cb) {
    if (this._listeners[ev]) this._listeners[ev] = this._listeners[ev].filter((f) => f !== cb);
  }
  dispatch(ev) {
    const evt = { type: ev, target: this, currentTarget: this };
    (this._listeners[ev] || []).slice().forEach((cb) => cb.call(this, evt));
    if (typeof this['on' + ev] === 'function') this['on' + ev].call(this, evt);
  }
  send() { this._sent = true; }
  getResponseHeader() { return null; }
  getAllResponseHeaders() { return ''; }
}

let fetchResponder = () => ({ timeStamp: Math.floor(S42 / 1000) });
function makeResponse(payload) {
  const body = JSON.stringify(payload);
  return {
    ok: true, status: 200,
    headers: { get: () => null, has: () => false },
    json: async () => JSON.parse(body),
    text: async () => body,
    clone() { return makeResponse(payload); },
  };
}
const fetchCalls = [];
async function mockFetch(input) {
  fetchCalls.push(input);
  return makeResponse(fetchResponder());
}

function FakeDate(...args) { return args.length ? new Date(...args) : new Date(mockNow); }
FakeDate.now = () => mockNow;
FakeDate.UTC = Date.UTC;
FakeDate.parse = Date.parse;
FakeDate.prototype = Date.prototype;

const box = { className: '', innerText: 'AVAILABLE', textContent: 'AVAILABLE' };
const card = {
  isConnected: true, className: '', innerText: '12345 Express', textContent: '12345 Express',
  querySelector: () => null,
  querySelectorAll: () => [],
  getAttribute: () => null, hasAttribute: () => false,
};

const state = {
  gen: 1, halted: false, bookClicked: false, running: false,
  notYetRetryTimer: null, notYetRetryStartedAtMs: 0,
  irctcClockScanAtMs: 0, irctcClockLastText: '', irctcClockSentAtMs: 0, hdrDiagSent: false,
};

const sandbox = {
  console,
  Date: FakeDate,
  document: documentMock,
  navigator: { userAgent: 'node-mock-dom' },
  location: { href: 'https://www.irctc.co.in/eticketing/page' },
  MutationObserver: FakeMutationObserver,
  XMLHttpRequest: MockXHR,
  fetch: mockFetch,
  setInterval: (cb, delay, ...a) => {
    const id = ++timerSeq;
    intervals.push({ id, cb, delay, args: a, cleared: false });
    return id;
  },
  clearInterval: (id) => {
    clearedIntervals.push(id);
    const r = intervals.find((x) => x.id === id);
    if (r) r.cleared = true;
  },
  setTimeout: (cb, delay, ...a) => {
    const id = ++timerSeq;
    timeouts.push({ id, cb, delay, args: a });
    return id;
  },
  clearTimeout: () => {},
  requestAnimationFrame: () => 0,
  cancelAnimationFrame: () => {},
  performance: { now: () => mockNow },
  localStorage: { getItem: () => null, setItem: () => {}, removeItem: () => {} },
  addEventListener: () => {},
  removeEventListener: () => {},
  Event: class { constructor(type) { this.type = type; } },
  CustomEvent: class { constructor(type, o) { this.type = type; this.detail = o && o.detail; } },
  S: state,
  DATA: { trainNumber: '12345', fromCode: 'NDLS', toCode: 'MMCT', quotaCode: 'TQ', travelClass: '3A' },
  MY_GEN: 1,
  emit: (name, payload) => { emits.push({ name, payload: String(payload) }); },
  log: () => {},
  emitDiag: () => {},
  upper: (s) => String(s == null ? '' : s).toUpperCase(),
  isVisible: () => true,
  clickEl: (el) => { if (el) boxClicks++; },
  qbDispatchClick: (el) => { if (el) boxClicks++; },
  qbFindEnabledBookNow: () => null,
  hasVisibleConfirmDialog: () => false,
  acceptConfirmationDialogs: () => {},
  findMatchingPreAvlBox: () => box,
  bookingFlowAdvanced: () => false,
  isLoaderPresent: () => false,
  qbBookNowEnabled: () => false, // fallback stub; extracted declaration overrides if present
  qbNotYetToastVisible: () => toastVisible, // fallback stub; extracted declaration overrides if present
  getCurrentHref: () => 'https://www.irctc.co.in/eticketing/page',
};
sandbox.window = sandbox;
sandbox.globalThis = sandbox;
sandbox.self = sandbox;
sandbox.__qbPaused = false;

// ---------- assemble + load extracted JS ----------
const snippets = [];
const includedRanges = [];
function include(fn, wrapAnon) {
  if (!fn) return false;
  if (includedRanges.some((r) => fn.start >= r.start && fn.end <= r.end)) return false;
  includedRanges.push({ start: fn.start, end: fn.end });
  snippets.push(wrapAnon && fn.anon ? `(${fn.code});` : fn.code);
  return true;
}
for (const l of declLines) snippets.push(l);
if (clockBlock) {
  snippets.push(clockBlock.code);
  includedRanges.push({ start: clockBlock.start, end: clockBlock.end });
}
include(findFn, false);
include(detectFn, false);
include(observerFn, true);
include(hookFn, true);
include(retryToastFn, false);
include(retryBookNowFn, false);
include(retryStopFn, false);
include(retryStartFn, false);

const namedExports = [...new Set(picked.filter((f) => f.name).map((f) => f.name))];
let exportCode = 'globalThis.__qbTestExports = {};\n';
for (const n of namedExports) {
  exportCode += `try { globalThis.__qbTestExports.${n} = (typeof ${n} === 'function') ? ${n} : null; } catch (e) {}\n`;
}

let loadError = null;
try {
  const script = snippets.join('\n') + '\n' + exportCode;
  vm.createContext(sandbox);
  vm.runInContext(script, sandbox, { filename: 'extracted-autofill-clock.js' });
} catch (e) {
  loadError = e;
}
check('extracted JS loads in vm sandbox', !loadError,
  loadError ? `${loadError.name}: ${loadError.message.split('\n')[0]} (missingRefs=${missingDecls.join(',') || 'none'})` : 'ok');
const ex = sandbox.__qbTestExports || {};
const detectImpl = (detectFn && ex[detectFn.name]) || null;
const findImpl = (findFn && ex[findFn.name]) || null;

async function callMaybe(fn) {
  if (typeof fn !== 'function') return;
  const r = fn();
  if (r && typeof r.then === 'function') await r;
}

// Invoke the hook installer (named declaration; guarded by __qbClockHooked,
// and the clock block already calls it once at load). The observer installer
// (qbAttachClockObserver(el)) needs an element and is exercised via detect.
const installerErrors = [];
for (const [label, fnObj] of [['hook', hookFn]]) {
  if (fnObj && fnObj.name && ex[fnObj.name] && /install|hook/i.test(fnObj.name)) {
    try { await callMaybe(ex[fnObj.name]); }
    catch (e) { installerErrors.push(`${label}(${fnObj.name}): ${e.message.split('\n')[0]}`); }
  }
}
if (installerErrors.length) {
  check('clock hook/observer installers run', false, installerErrors.join('; '));
} else if (hookFn || observerFn) {
  check('clock hook/observer installers run', true,
    `hook=${hookFn ? (hookFn.name || 'anon-IIFE') : 'missing'} observer=${observerFn ? (observerFn.name || 'anon-IIFE') : 'missing'}`);
}

const flush = async () => {
  for (let i = 0; i < 5; i++) await Promise.resolve();
  await new Promise((r) => setTimeout(r, 0));
};

// ---------- header clock behavioral ----------
try {
  if (!detectImpl && !findImpl) throw new Error('no clock detect/find function loaded');
  const primeNow = DEVICE_42 - 2100; // >=2s before tick so any scan throttle has expired
  setHeaderText('10-Dec-2026 [18:28:41]');
  mockNow = primeNow;
  fireObservers();
  await callMaybe(detectImpl);
  if (findImpl) { try { findImpl(); } catch (e) {} }

  setHeaderText('10-Dec-2026 [18:28:42]');
  mockNow = DEVICE_42;
  fireObservers();
  await callMaybe(detectImpl);
  if (findImpl) { try { findImpl(); } catch (e) {} }

  const clockEmits = emits.filter((e) => e.name === 'irctcClock');
  const tickEmit = [...clockEmits].reverse().find((e) => {
    const p = e.payload;
    const now = +p.slice(p.lastIndexOf('|') + 1);
    return now === DEVICE_42;
  }) || clockEmits[clockEmits.length - 1] || null;
  check('header: irctcClock emitted on tick to 18:28:42', !!tickEmit,
    tickEmit ? tickEmit.payload : `emits=${JSON.stringify(clockEmits)}`);
  if (tickEmit) {
    const bar = tickEmit.payload.lastIndexOf('|');
    const text = tickEmit.payload.slice(0, bar);
    const payloadNow = +tickEmit.payload.slice(bar + 1);
    check('header: emitted text contains 18:28:42', text.includes('18:28:42'), text);
    check('header: payload now == mock deviceNow at tick', payloadNow === DEVICE_42,
      `payloadNow=${payloadNow} expected=${DEVICE_42}`);
    const parsed = parseEmittedClock(text, payloadNow);
    const offset = parsed == null ? null : parsed - payloadNow;
    check('header: implied offset ≈ +8000ms (|offset-8000|<=150)',
      offset != null && Math.abs(offset - OFFSET_MS) <= 150,
      `parsed=${parsed} offset=${offset} (expected ≈7960 given +40ms mock)`);
  }
} catch (e) {
  check('header: behavioral phase', false, `${e.name}: ${e.message.split('\n')[0]}`);
}

// ---------- fetch hook behavioral ----------
try {
  if (!src.includes('__qbClockHooked')) throw new Error('anchor __qbClockHooked missing in AutoFillScript.kt (JS hook not landed yet?)');
  mockNow = DEVICE_42;
  const before = emits.length;
  fetchResponder = () => ({ timeStamp: Math.floor(S42 / 1000) }); // epoch SECONDS
  await sandbox.fetch('https://www.irctc.co.in/eticketing/api/train/avail', { method: 'GET' });
  await flush();
  const apiEmits = emits.slice(before).filter((e) => e.name === 'irctcClockApi');
  check('fetch: irctcClockApi emitted', apiEmits.length > 0,
    apiEmits.length ? apiEmits[0].payload : `fetchCalls=${fetchCalls.map(String).join(',')}`);
  if (apiEmits.length) {
    const [msPart, nowPart] = apiEmits[apiEmits.length - 1].payload.split('|');
    const ms = +msPart;
    check('fetch: timeStamp seconds normalized to epoch ms',
      Number.isFinite(ms) && ms > 1e11 && Math.abs(ms - S42) <= 1000 && +nowPart === DEVICE_42,
      `payload=${apiEmits[apiEmits.length - 1].payload} expectedMs≈${S42} now=${DEVICE_42}`);
  }
} catch (e) {
  check('fetch: behavioral phase', false, `${e.name}: ${e.message.split('\n')[0]}`);
}

// ---------- XHR hook behavioral (only if installer hooks XHR) ----------
try {
  const hookCode = hookFn ? hookFn.code : '';
  if (hookCode.includes('XMLHttpRequest') || src.includes("'irctcClockApi'") && hookCode.length === 0) {
    mockNow = DEVICE_42;
    const before = emits.length;
    const xhr = new sandbox.XMLHttpRequest();
    xhr.open('GET', 'https://www.irctc.co.in/eticketing/api/train/avail');
    xhr.send();
    xhr.responseText = JSON.stringify({ timeStamp: Math.floor(S43 / 1000) });
    xhr.response = xhr.responseText;
    xhr.readyState = 4;
    xhr.status = 200;
    xhr.dispatch('readystatechange');
    xhr.dispatch('load');
    await flush();
    const apiEmits = emits.slice(before).filter((e) => e.name === 'irctcClockApi');
    const ok = apiEmits.some((e) => {
      const ms = +e.payload.split('|')[0];
      return Number.isFinite(ms) && Math.abs(ms - S43) <= 1000;
    });
    check('xhr: irctcClockApi emitted with normalized ms', ok,
      apiEmits.length ? apiEmits.map((e) => e.payload).join(' ; ') : 'no irctcClockApi emit');
  } else {
    console.log('SKIP xhr: hook installer does not mention XMLHttpRequest');
  }
} catch (e) {
  check('xhr: behavioral phase', false, `${e.name}: ${e.message.split('\n')[0]}`);
}

// ---------- not-yet-started retry behavioral ----------
try {
  const startImpl = retryStartFn && ex[retryStartFn.name];
  if (!startImpl) {
    console.log('SKIP retry behavioral: start function not extractable; source assertion above stands alone');
  } else {
    toastVisible = true;
    mockNow = DEVICE_42;
    state.notYetRetryTimer = null;
    const intervalsBefore = intervals.length;
    const clicksBefore = boxClicks;
    const started = startImpl(card);
    const mine = intervals.slice(intervalsBefore);
    const retryTimer = mine.find((t) => state.notYetRetryTimer == null || t.id === state.notYetRetryTimer) || mine[0] || null;
    check('retry: interval registered by start fn', !!retryTimer,
      `registered=${mine.map((t) => t.delay).join(',')} started=${started}`);
    if (retryTimer) {
      check('retry: runtime interval delay == 350ms', retryTimer.delay === 350,
        `delay=${retryTimer.delay}`);
      const step = typeof retryTimer.delay === 'number' ? retryTimer.delay : 350;
      for (let i = 0; i < 3; i++) {
        mockNow += step;
        retryTimer.cb();
      }
      check('retry: clicks availability box once per tick while toast visible',
        boxClicks - clicksBefore === 3, `clicks=${boxClicks - clicksBefore} expected=3`);
      toastVisible = false;
      mockNow += step;
      retryTimer.cb();
      check('retry: stops clicking when toast disappears',
        boxClicks - clicksBefore === 3, `clicks=${boxClicks - clicksBefore} expected=3`);
    }
  }
} catch (e) {
  check('retry: behavioral phase', false, `${e.name}: ${e.message.split('\n')[0]}`);
}

const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
if (loadError) {
  console.log('Extraction/load diagnostics:');
  console.log('  snippets included:', picked.map((f) => f.name || 'anon').join(', '));
  console.log('  decl lines included:', declLines.length, 'missing decls:', missingDecls.join(',') || 'none');
}
process.exit(failed.length ? 1 : 0);
