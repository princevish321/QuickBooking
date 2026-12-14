// Deterministic Mock-DOM end-to-end tests for the IRCTC AutoFillScript
// booking flow (train selection -> login modal -> passengers -> payment)
// plus IrctcBrowserStealthConfig.viewportJs strings.
//
// Extracts JS by function-name slicing from AutoFillScript.kt (tolerant,
// clear FAIL messages naming any missing symbol), runs it in node:vm
// against a minimal fake DOM (querySelector(All) with a small selector
// engine, classList, textContent, click/dispatch/scroll recording,
// native-setter recording for HTMLInputElement/HTMLSelectElement
// prototypes), a controllable Date.now and a manual timer registry.
// No real sleeps: `drive()` advances fake time through scheduled
// timeouts (the extracted sleep()/humanDelay()) until promises settle.
//
// Every check is labelled [behavioral] (executed against the mock DOM)
// or [source] (string/order assertions on the extracted source). A
// contract symbol that has not landed yet is a FAIL naming the symbol,
// never a silent skip. Run: node tools/irctc-e2e-flow-node-test.mjs
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const AUTOFILL_PATH = fileURLToPath(new URL(
  '../app/src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt', import.meta.url));
const STEALTH_PATH = fileURLToPath(new URL(
  '../app/src/main/java/com/quickbooking/app/ui/webview/IrctcBrowserStealthConfig.kt', import.meta.url));

const results = [];
function check(tag, name, ok, detail = '') {
  results.push({ tag, name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'} [${tag}] ${name}${detail ? ' — ' + detail : ''}`);
}
function summarize() {
  const failed = results.filter((r) => !r.ok);
  const byTag = {};
  for (const r of results) {
    byTag[r.tag] ||= { total: 0, pass: 0 };
    byTag[r.tag].total++;
    if (r.ok) byTag[r.tag].pass++;
  }
  console.log('\n--- coverage (behavioral = executed on mock DOM; source = source-text assertions) ---');
  for (const [tag, v] of Object.entries(byTag)) console.log(`  ${tag}: ${v.pass}/${v.total}`);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  if (failed.length) {
    console.log('Failing checks:');
    for (const f of failed) console.log(`  [${f.tag}] ${f.name}`);
  }
  return failed.length ? 1 : 0;
}

let autofillSrc = null;
let stealthSrc = null;
try { autofillSrc = readFileSync(AUTOFILL_PATH, 'utf8'); } catch (e) { autofillSrc = null; }
try { stealthSrc = readFileSync(STEALTH_PATH, 'utf8'); } catch (e) { stealthSrc = null; }
check('source', 'sources readable: AutoFillScript.kt + IrctcBrowserStealthConfig.kt',
  autofillSrc != null && stealthSrc != null,
  autofillSrc == null ? `${AUTOFILL_PATH} unreadable` : (stealthSrc == null ? `${STEALTH_PATH} unreadable` : 'both readable'));
if (autofillSrc == null || stealthSrc == null) process.exit(summarize());
// Kotlin raw-string interpolation `${'$'}` appears inside JS string
// literals in AutoFillScript.kt; at runtime it produces a literal `$`.
// Normalize it away before slicing so brace matching and vm execution
// see the JS the WebView actually runs.
const src = autofillSrc.split("${'$'}").join('$');

// ---------- JS extraction (adapted from tools/irctc-clock-node-test.mjs) ----------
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
    let start = m.index;
    if (src.slice(Math.max(0, start - 6), start) === 'async ') start -= 6; // keep async
    out.push({ name: m[1], start, end: close + 1, code: src.slice(start, close + 1) });
  }
  return out;
}
const fns = allFunctions();
const byName = (name) => fns.find((f) => f.name === name) || null;
function regionOf(name) { const f = byName(name); return f ? f.code : null; }

// Data-object slices evaluated in the harness (plain data only).
function sliceVarObject(varName) {
  const m = src.match(new RegExp(`var\\s+${varName}\\s*=\\s*`));
  if (!m) return null;
  const rest = src.slice(m.index);
  if (rest.includes('new Set([')) {
    const a = rest.indexOf('[');
    const b = rest.indexOf('])', a);
    if (a < 0 || b < 0) return null;
    try { return new Function(`return (${rest.slice(a, b + 1)});`)(); } catch { return null; }
  }
  const open = rest.indexOf('{');
  if (open < 0) return null;
  const close = findMatchingBrace(rest, open);
  if (close < 0) return null;
  try { return new Function(`return (${rest.slice(open, close + 1)});`)(); } catch { return null; }
}
const CLASS_NAMES = sliceVarObject('CLASS_NAMES') || {};
const INVALID_TRAINS = sliceVarObject('INVALID_TRAINS') || new Set(['', 'SEARCH', 'AUTO', 'NONE', 'NULL']);
const PAYMENT_CHOICES = sliceVarObject('PAYMENT_CHOICES') || {};

const REQUIRED_FNS = ['selectTrainAndBook', 'findMatchingPreAvlBox', 'qbBookNowEnabled',
  'handleLogin', 'fillPassengers', 'ensurePaymentModeSelected'];
for (const name of REQUIRED_FNS) {
  const f = byName(name);
  check('source', `extract: function ${name} present in AutoFillScript.kt`, !!f,
    f ? `sliced ${f.code.length} chars at offset ${f.start}` : `MISSING symbol: function ${name} not found (searched "function ${name}(")`);
}
{
  const f = byName('detectLoginModal');
  check('source', 'extract: function detectLoginModal present (contract)', !!f,
    f ? `sliced ${f.code.length} chars` : 'MISSING symbol: detectLoginModal not found in AutoFillScript.kt (contract: true when userid+password modal inputs visible)');
}

const EXTRACT_NAMES = [
  // core helpers
  'norm', 'upper', 'escapeRx', 'isVisible', 'sleep', 'humanDelay', 'resolveTextInput',
  'nativeSetInputValue', 'clickEl', 'setNativeSelect', 'isLoaderPresent', 'scrollElCenter',
  // bridge / stage plumbing (extracted real: emits feed the recorder)
  'emit', 'log', 'setStage', 'halt', 'getCurrentHref', 'emitDiag', 'reportMissingSelector',
  // dry-run / fallback / captcha helpers
  'qbIsDryRun', 'qbDryRunHalt', 'qbFallbackConfigured', 'qbIsUnavailableAvl', 'qbBackupOrder',
  'qbTryNextBackupClass', 'qbEmitTrainFallback', 'qbFindCaptchaInput', 'qbFareSurgeGuard',
  // confirm-dialog helpers
  'hasCriticalModalText', 'isConfirmDialogText', 'isConfirmDialogEl', 'dialogHasVisibleButton',
  'findConfirmationDialogs', 'isNegativeConfirmButtonText', 'positiveConfirmWord', 'findAcceptButton',
  'acceptConfirmationDialogs', 'hasVisibleConfirmDialog', 'resetBookNowLock', 'bookingFlowAdvanced',
  // login helpers
  'isLoggedIn', 'loginRegisterTargets', 'findVisibleLoginTrigger', 'findLastVisibleMenuToggle',
  'firstVisibleLoginInput', 'findSignInButton', 'handleLogin', 'detectLoginModal',
  // train-selection helpers
  'findLeafClassTile', 'extractAvailabilityText', 'isLoadedAvailabilityBox', 'findMatchingPreAvlBox',
  'isCorrectClassTabActive', 'getIstNowMs', 'shouldWaitForOpenWindow', 'reportAvailability',
  'qbNotYetToastVisible', 'qbBookNowEnabled', 'qbFindEnabledBookNow', 'qbStopNotYetRetry', 'qbStartNotYetRetry',
  'qbScrollCardIntoView', 'qbDispatchClick', 'qbPreAvlTileSelected',
  'selectTrainAndBook',
  // passenger helpers
  'isRadioSelected', 'adjacentElement', 'findAdjacentRadioLabel', 'radioHostText',
  'resolveRadioParts', 'findRadioByLabel', 'dispatchRadioEvents', 'ensurePaymentModeSelected',
  'setCheckboxByPattern', 'ensureElapsedTimerBox', 'clearTimerAndRetryUi', 'showStopRefreshButton',
  'selectPrimeDropdown', 'fillPassengers',
  // payment-selection helpers
  'normalizePaymentChoice', 'paymentChoiceFromLabel', 'makePaymentCandidate', 'resolvePaymentChoice',
  'parsePaymentDelaySec', 'isPaymentTileUsable', 'paymentFallbackNeedles', 'findPaymentCategoryTile',
  'isPaymentTileActive', 'paymentSubSelectors', 'findPaymentOptionByText', 'selectUpiMethodTile',
  'selectUpiAppTile', 'setPaymentField', 'qbTriggerVerifyAndPay', 'describePaymentFieldSet',
  'handlePaymentSelection',
];
const snippets = [];
const snippetNames = new Set();
for (const name of EXTRACT_NAMES) {
  const f = byName(name);
  if (f && !snippetNames.has(name)) { snippets.push(f.code); snippetNames.add(name); }
}
let exportCode = 'globalThis.__qbEx = {};\n';
for (const name of EXTRACT_NAMES) {
  exportCode += `try { globalThis.__qbEx.${name} = (typeof ${name} === 'function') ? ${name} : null; } catch (e) { globalThis.__qbEx.${name} = null; }\n`;
}

// ---------- Mock DOM ----------
let CURRENT_REC = null;
let CURRENT_DOC = null;

class MockEvent {
  constructor(type, opts) { this.type = String(type); this.bubbles = !!(opts && opts.bubbles); this.cancelable = !!(opts && opts.cancelable); }
}
class MockMouseEvent extends MockEvent {}
class MockPointerEvent extends MockEvent { constructor(t, o) { super(t, o); this.pointerType = o && o.pointerType; } }
class MockKeyboardEvent extends MockEvent { constructor(t, o) { super(t, o); this.key = o && o.key; } }

// Native-setter prototypes: extracted nativeSetInputValue/setNativeSelect
// look up the `value` descriptor on these and call its setter with the
// element as `this`. Recording here proves the native path was taken.
function FakeHTMLInputElement() {}
function FakeHTMLTextAreaElement() {}
function FakeHTMLSelectElement() {}
function nativeValueDesc(recKey) {
  return {
    get() { return this._value == null ? '' : this._value; },
    set(v) {
      if (this._rec) this._rec[recKey].push({ el: this, value: String(v) });
      this._value = String(v);
    },
  };
}
Object.defineProperty(FakeHTMLInputElement.prototype, 'value', nativeValueDesc('nativeInputSets'));
Object.defineProperty(FakeHTMLTextAreaElement.prototype, 'value', nativeValueDesc('nativeInputSets'));
Object.defineProperty(FakeHTMLSelectElement.prototype, 'value', nativeValueDesc('nativeSelectSets'));

function splitTopLevel(s, sep) {
  const out = [];
  let depthB = 0, depthP = 0, quote = null, last = 0;
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    if (quote) { if (c === '\\') i++; else if (c === quote) quote = null; continue; }
    if (c === '"' || c === "'") { quote = c; continue; }
    if (c === '[') depthB++;
    else if (c === ']') depthB--;
    else if (c === '(') depthP++;
    else if (c === ')') depthP--;
    else if (c === sep && depthB === 0 && depthP === 0) { out.push(s.slice(last, i)); last = i + 1; }
  }
  out.push(s.slice(last));
  return out;
}
function parseGroup(groupStr) {
  const parts = [];
  let i = 0, pendingComb = null;
  const n = groupStr.length;
  while (i < n) {
    let sawSpace = false;
    while (i < n && /\s/.test(groupStr[i])) { sawSpace = true; i++; }
    if (i >= n) break;
    if (groupStr[i] === '>') { pendingComb = '>'; i++; continue; }
    if (sawSpace && parts.length && !pendingComb) pendingComb = ' ';
    const start = i;
    let depthB = 0, depthP = 0, quote = null;
    while (i < n) {
      const c = groupStr[i];
      if (quote) { if (c === '\\') i++; else if (c === quote) quote = null; i++; continue; }
      if (c === '"' || c === "'") { quote = c; i++; continue; }
      if (c === '[') depthB++;
      else if (c === ']') depthB--;
      else if (c === '(') depthP++;
      else if (c === ')') depthP--;
      else if ((c === ' ' || c === '>') && depthB === 0 && depthP === 0) break;
      i++;
    }
    parts.push({ compound: groupStr.slice(start, i), comb: parts.length ? (pendingComb || ' ') : null });
    pendingComb = null;
  }
  return parts;
}
function attrValue(el, name) {
  if (name === 'class') return el.className || '';
  if (name === 'id') return el.id || null;
  const v = el.getAttribute ? el.getAttribute(name) : null;
  return v;
}
function matchCompound(el, compound) {
  let i = 0;
  const n = compound.length;
  if (i < n && compound[i] === '*') { i++; }
  else {
    const tm = /^[A-Za-z][\w-]*/.exec(compound.slice(i));
    if (tm) {
      if (String(el.tagName || '').toLowerCase() !== tm[0].toLowerCase()) return false;
      i += tm[0].length;
    }
  }
  while (i < n) {
    const c = compound[i];
    if (c === '.') {
      const m = /^[\w-]+/.exec(compound.slice(i + 1));
      if (!m) return false;
      if (!el.classList || !el.classList.contains(m[0])) return false;
      i += 1 + m[0].length;
    } else if (c === '#') {
      const m = /^[\w-]+/.exec(compound.slice(i + 1));
      if (!m) return false;
      if (el.id !== m[0]) return false;
      i += 1 + m[0].length;
    } else if (c === '[') {
      const end = compound.indexOf(']', i);
      if (end < 0) return false;
      const inner = compound.slice(i + 1, end).trim();
      const m = /^([\w-]+)\s*(?:(\*=|\^=|\$=|~=|\|=|=)\s*(?:"([^"]*)"|'([^']*)'|([^\s\]]+)))?\s*([iI])?$/.exec(inner);
      if (!m) return false;
      const name = m[1], op = m[2] || null;
      let expected = m[3] !== undefined ? m[3] : (m[4] !== undefined ? m[4] : (m[5] !== undefined ? m[5] : ''));
      let actual = attrValue(el, name);
      if (actual == null) actual = '';
      actual = String(actual);
      if (m[6]) { actual = actual.toLowerCase(); expected = expected.toLowerCase(); }
      if (!op) { if (!actual) return false; }
      else if (op === '=') { if (actual !== expected) return false; }
      else if (op === '*=') { if (!actual.includes(expected)) return false; }
      else if (op === '^=') { if (!actual.startsWith(expected)) return false; }
      else if (op === '$=') { if (!actual.endsWith(expected)) return false; }
      else if (op === '~=') { if (!actual.split(/\s+/).includes(expected)) return false; }
      else if (op === '|=') { if (!(actual === expected || actual.startsWith(expected + '-'))) return false; }
      i = end + 1;
    } else if (c === ':') {
      let j = i + 1;
      if (compound[j] === ':') j++; // pseudo-element: unsupported -> no match
      const m = /^[A-Za-z-]+/.exec(compound.slice(j));
      if (!m) return false;
      const pseudo = m[0].toLowerCase();
      j += m[0].length;
      if (compound[j] === '(') {
        const close = compound.indexOf(')', j);
        if (close < 0) return false;
        const inner = compound.slice(j + 1, close);
        if (pseudo === 'not') { if (matchCompound(el, inner.trim())) return false; }
        else return false;
        j = close + 1;
      } else if (pseudo === 'checked') { if (el.checked !== true) return false; }
      else if (pseudo === 'disabled') { if (!el.disabled) return false; }
      else return false; // unsupported pseudo: treat as non-match (documented mock limit)
      i = j;
    } else {
      return false;
    }
  }
  return true;
}
function matchParts(el, parts, idx) {
  if (!el || !matchCompound(el, parts[idx].compound)) return false;
  if (idx === 0) return true;
  const comb = parts[idx].comb;
  if (comb === '>') return matchParts(el.parentElement, parts, idx - 1);
  let a = el.parentElement;
  while (a) {
    if (matchParts(a, parts, idx - 1)) return true;
    a = a.parentElement;
  }
  return false;
}
function matchesSelector(el, sel) {
  sel = String(sel || '');
  for (const g of splitTopLevel(sel, ',')) {
    const parts = parseGroup(g.trim());
    if (parts.length && matchParts(el, parts, parts.length - 1)) return true;
  }
  return false;
}
function collectAll(root, includeSelf) {
  const out = [];
  const walk = (el, isRoot) => {
    if (!isRoot || includeSelf) out.push(el);
    for (const c of el.children || []) walk(c, false);
  };
  walk(root, true);
  return out;
}

class MockEl {
  constructor(tag) {
    this.tagName = String(tag).toUpperCase();
    this._rec = CURRENT_REC;
    this._doc = CURRENT_DOC;
    this._text = '';
    this.children = [];
    this.parentElement = null;
    this.parentNode = null;
    this._attrs = {};
    this._className = '';
    this.style = {};
    this.disabled = false;
    this.checked = false;
    this._value = '';
    this.selectedIndex = -1;
    this._onClick = null;
    this._listeners = {};
    const self = this;
    this.classList = {
      contains: (c) => self._classes().includes(c),
      add: (...cs) => { const s = new Set(self._classes()); for (const c of cs) s.add(c); self._className = [...s].join(' '); },
      remove: (...cs) => { self._className = self._classes().filter((c) => !cs.includes(c)).join(' '); },
      toggle: (c) => { if (self.classList.contains(c)) self.classList.remove(c); else self.classList.add(c); },
    };
  }
  _classes() { return this._className.split(/\s+/).filter(Boolean); }
  get className() { return this._className; }
  set className(v) { this._className = String(v == null ? '' : v); }
  get id() { return this._attrs.id || ''; }
  set id(v) { this._attrs.id = String(v); }
  get textContent() {
    const parts = [];
    if (this._text) parts.push(this._text);
    for (const c of this.children) { const t = c.textContent; if (t) parts.push(t); }
    return parts.join('');
  }
  set textContent(v) { this._text = String(v == null ? '' : v); this.children = []; for (const c of [...this.children]) c.parentElement = null; }
  get innerText() {
    const parts = [];
    if (this._text) parts.push(this._text);
    for (const c of this.children) { const t = c.innerText; if (t) parts.push(t); }
    return parts.join(' ');
  }
  set innerText(v) { this._text = String(v == null ? '' : v); }
  get text() { return this.innerText; }
  set text(v) { this._text = String(v == null ? '' : v); }
  get value() { return this._value == null ? '' : this._value; }
  set value(v) {
    if (this._rec) this._rec.directSets.push({ el: this, value: String(v) });
    this._value = String(v);
  }
  get options() {
    if (this.tagName !== 'SELECT') return undefined;
    return this.children.filter((c) => c.tagName === 'OPTION');
  }
  get nextElementSibling() {
    if (!this.parentElement) return null;
    const idx = this.parentElement.children.indexOf(this);
    return this.parentElement.children[idx + 1] || null;
  }
  get previousElementSibling() {
    if (!this.parentElement) return null;
    const idx = this.parentElement.children.indexOf(this);
    return this.parentElement.children[idx - 1] || null;
  }
  getAttribute(name) {
    name = String(name);
    if (name === 'class') return this._className;
    if (name === 'id') return this._attrs.id !== undefined ? this._attrs.id : null;
    return this._attrs[name] !== undefined ? this._attrs[name] : null;
  }
  setAttribute(name, v) {
    name = String(name);
    if (name === 'class') this._className = String(v);
    else this._attrs[name] = String(v);
  }
  removeAttribute(name) {
    name = String(name);
    if (name === 'class') this._className = '';
    else delete this._attrs[name];
  }
  hasAttribute(name) {
    name = String(name);
    if (name === 'class') return this._className.length > 0;
    if (name === 'disabled') return 'disabled' in this._attrs;
    return name in this._attrs;
  }
  appendChild(child) {
    if (child.parentElement) child.parentElement.removeChild(child);
    child.parentElement = this; child.parentNode = this;
    this.children.push(child);
    return child;
  }
  removeChild(child) {
    const idx = this.children.indexOf(child);
    if (idx >= 0) this.children.splice(idx, 1);
    if (child.parentElement === this) { child.parentElement = null; child.parentNode = null; }
    return child;
  }
  insertBefore(child, ref) {
    const idx = ref ? this.children.indexOf(ref) : -1;
    child.parentElement = this; child.parentNode = this;
    if (idx >= 0) this.children.splice(idx, 0, child); else this.children.push(child);
    return child;
  }
  closest(sel) {
    let el = this;
    while (el) {
      try { if (matchesSelector(el, sel)) return el; } catch (e) { return null; }
      el = el.parentElement;
    }
    return null;
  }
  matches(sel) { try { return matchesSelector(this, sel); } catch (e) { return false; } }
  querySelector(sel) {
    const all = this.querySelectorAll(sel);
    return all.length ? all[0] : null;
  }
  querySelectorAll(sel) {
    return collectAll(this, false).filter((el) => { try { return matchesSelector(el, sel); } catch (e) { return false; } });
  }
  getBoundingClientRect() { return { width: 100, height: 20, x: 0, y: 0, top: 0, left: 0 }; }
  scrollIntoView(opts) {
    if (this._rec) this._rec.scrolls.push({ el: this, opts });
  }
  click() {
    if (this._rec) {
      this._rec.clicks.push(this);
      this._rec.events.push({ type: 'click', el: this, via: 'click()' });
    }
    if (this._onClick) this._onClick(this);
  }
  dispatchEvent(ev) {
    if (this._rec && ev) this._rec.events.push({ type: String(ev.type), el: this });
    // Fire registered listeners (record-only; click() side effects stay in click()).
    const ls = (this._listeners[ev && ev.type] || []).slice();
    for (const cb of ls) { try { cb.call(this, ev); } catch (e) {} }
    return true;
  }
  addEventListener(type, cb) { (this._listeners[String(type)] ||= []).push(cb); }
  removeEventListener(type, cb) {
    const k = String(type);
    if (this._listeners[k]) this._listeners[k] = this._listeners[k].filter((f) => f !== cb);
  }
  focus() {
    if (this._rec) this._rec.focused = this;
    if (this._doc) this._doc.activeElement = this;
  }
  blur() {
    if (this._doc && this._doc.activeElement === this) this._doc.activeElement = null;
  }
}

class MockDocument {
  constructor(rec, href) {
    this._rec = rec;
    CURRENT_DOC = this;
    this.documentElement = new MockEl('html');
    this.head = new MockEl('head');
    this.body = new MockEl('body');
    this.documentElement.appendChild(this.head);
    this.documentElement.appendChild(this.body);
    this.activeElement = null;
    this.readyState = 'complete';
    this.location = {
      href: String(href || 'https://www.irctc.co.in/eticketing/page'),
      reload: () => { rec.reloads++; rec.events.push({ type: 'location.reload', el: null }); },
    };
  }
  querySelector(sel) {
    const all = this.querySelectorAll(sel);
    return all.length ? all[0] : null;
  }
  querySelectorAll(sel) {
    return collectAll(this.documentElement, true).filter((el) => { try { return matchesSelector(el, sel); } catch (e) { return false; } });
  }
  getElementById(id) {
    return collectAll(this.documentElement, true).find((el) => el.id === String(id)) || null;
  }
  getElementsByName(name) {
    return collectAll(this.documentElement, true).filter((el) => el.getAttribute('name') === String(name));
  }
  createElement(tag) { return new MockEl(tag); }
  contains(el) { return collectAll(this.documentElement, true).includes(el); }
  addEventListener() {}
  removeEventListener() {}
}

// Element builder bound to the current env (CURRENT_REC / CURRENT_DOC).
function E(tag, opts = {}) {
  const el = new MockEl(tag);
  if (opts.cls) el.className = opts.cls;
  if (opts.id) el.setAttribute('id', opts.id);
  if (opts.attrs) for (const [k, v] of Object.entries(opts.attrs)) el.setAttribute(k, v);
  if (opts.text != null) el._text = String(opts.text);
  if (opts.value != null) el._value = String(opts.value);
  if (opts.checked) el.checked = true;
  if (opts.disabled) { el.disabled = true; el.setAttribute('disabled', ''); }
  if (opts.hidden) el.style.display = 'none';
  if (opts.onClick) el._onClick = opts.onClick;
  for (const c of opts.children || []) el.appendChild(c);
  return el;
}
function describeEl(el) {
  if (!el) return 'null';
  const id = el.id ? `#${el.id}` : '';
  const cls = el._className ? `.${el._className.split(/\s+/).filter(Boolean).join('.')}` : '';
  const txt = String(el.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 40);
  return `${String(el.tagName).toLowerCase()}${id}${cls}${txt ? ` "${txt}"` : ''}`;
}

// ---------- environment factory ----------
const BASE_NOW = 1765400000000;
function freshS() {
  return {
    gen: 1, running: false, halted: false, haltReason: '', overlaySignaled: false,
    loginOpened: false, lastLoginAttemptMs: 0, loginAttemptCount: 0, loginGiveUp: false,
    bootLogged: false, credsFilled: false, captchaFocused: false, captchaAttentionSent: false,
    captchaLastValue: '', captchaStableSinceMs: 0, signInClicked: false, ipIssueKey: '',
    pleaseWaitSinceMs: 0, stuckSentFor: 0, loginDialogWasAbsent: false, loginDoneLogged: false,
    journeyStarted: false, journeyAttempts: 0, journeyDone: false, searchClicked: false,
    searchClickedAtMs: 0, trainSelected: false, classClickedAtMs: 0, avlBoxClickedAtMs: 0,
    bookClicked: false, bookClickedAtMs: 0, bookNowCooldownUntilMs: 0, bookNowAcceptClicked: false,
    confirmDialogSeen: false, confirmDialogHandledAtMs: 0, bookClickCount: 0,
    avlWaitingScheduled: false, avlTimerDone: false, passengerFilled: false,
    passengerContinueClicked: false, payModeAttempts: 0, payModeRetryAtMs: 0, payModeVerified: false,
    payModeLabel: '', payModeWaitStartMs: 0, stallSinceMs: 0, stallEmitted: false,
    stopRefreshClicked: false, retryAtMs: 0, reviewHandled: false, reviewCaptchaFocused: false,
    reviewCaptchaLastValue: '', reviewCaptchaStableSinceMs: 0, reviewCaptchaSubmittedVal: '',
    infantAddClickedAtMs: 0, reviewContinueClicked: false, paymentMethodClicked: false,
    paymentAttentionSent: false, paymentPageSeenMs: 0, paymentDelayDiag: false,
    paymentCatClicked: false, paymentCatLabel: '', paymentWaitStartMs: 0, paymentNextClicked: false,
    paymentSubChoiceAttentionSent: false, gatewayFilled: false, gatewaySubmitted: false,
    gatewayAttentionSent: false, gatewayIncompleteAttentionSent: false, gatewayUpiAppClicked: false,
    gatewayDiagSent: false, mobikwikLoginClicked: false, amazonEmailFilled: false,
    amazonPasswordFilled: false, amazonPayClicked: false, walletGatewayAttentionSent: false,
    paymentOutcomeKind: '', paytmUpiOptionClicked: false, paytmUpiAppClicked: false,
    paytmUpiIdOptionClicked: false, paytmUpiIdRadioClicked: false,
    phonepeAppClicked: false, phonepeCollectFilled: false, phonepeVerifyClicked: false,
    phonepeProceedClicked: false, lastStage: '', lastAvl: '', diagSent: {}, missingReported: {},
    timerInterval: null, elapsedSec: 0, qbCaptchaSig: '', qbFallbackIdx: 0, qbBackupOrder: null,
    qbFallbackEmittedKey: '', qbTrainMissingSinceMs: 0, sessionExpiredKey: '', qbFareGuardKey: '',
    passengerCaptchaFocused: false, notYetRetryTimer: null, notYetRetryStartedAtMs: 0,
    irctcClockEl: null, irctcClockObserver: null, irctcClockApiLastMs: 0, irctcClockApiSentAtMs: 0,
    lastLoginErrTxt: '', captchaSubmittedVal: '', notYetStartedDiagSent: false, bookNowCapAttentionSent: false,
  };
}

function makeEnv({ href, data } = {}) {
  const rec = {
    clicks: [], events: [], scrolls: [], emits: [],
    nativeInputSets: [], nativeSelectSets: [], directSets: [],
    reloads: 0, focused: null,
  };
  CURRENT_REC = rec;
  const doc = new MockDocument(rec, href);
  const env = {
    rec, doc, now: BASE_NOW, seq: 0, timeouts: [], intervals: [],
    sandbox: null, ex: {}, loadError: null,
  };
  const RealDate = Date;
  function FakeDate(...args) { return args.length ? new RealDate(...args) : new RealDate(env.now); }
  FakeDate.now = () => env.now;
  FakeDate.UTC = RealDate.UTC;
  FakeDate.parse = RealDate.parse;
  FakeDate.prototype = RealDate.prototype;

  class FakeMutationObserver {
    constructor(cb) { this.cb = cb; }
    observe() {}
    disconnect() {}
    takeRecords() { return []; }
  }

  const sandbox = {
    console: { log() {}, warn() {}, error() {}, info() {} },
    Date: FakeDate,
    document: doc,
    navigator: { userAgent: 'node-mock-dom e2e' },
    location: doc.location,
    history: {},
    MutationObserver: FakeMutationObserver,
    Event: MockEvent, MouseEvent: MockMouseEvent, PointerEvent: MockPointerEvent,
    KeyboardEvent: MockKeyboardEvent, CustomEvent: MockEvent,
    HTMLInputElement: FakeHTMLInputElement,
    HTMLTextAreaElement: FakeHTMLTextAreaElement,
    HTMLSelectElement: FakeHTMLSelectElement,
    setTimeout: (cb, delay, ...args) => {
      const id = ++env.seq;
      env.timeouts.push({ id, cb, args, delay: delay || 0, fireAt: env.now + (delay || 0), cleared: false });
      return id;
    },
    clearTimeout: (id) => { const t = env.timeouts.find((x) => x.id === id); if (t) t.cleared = true; },
    setInterval: (cb, delay, ...args) => {
      const id = ++env.seq;
      env.intervals.push({ id, cb, args, delay: delay || 0, cleared: false });
      return id;
    },
    clearInterval: (id) => { const t = env.intervals.find((x) => x.id === id); if (t) t.cleared = true; },
    requestAnimationFrame: () => 0,
    cancelAnimationFrame: () => {},
    performance: { now: () => env.now },
    localStorage: { getItem: () => null, setItem: () => {}, removeItem: () => {} },
    addEventListener: () => {},
    removeEventListener: () => {},
    getComputedStyle: () => ({ display: 'block', visibility: 'visible', opacity: '1' }),
    DATA: Object.assign({
      trainNumber: '', travelClass: '', dateDdMmYyyy: '', clickOption: 2,
      quotaCode: 'GN', loginManually: false, username: '', password: '',
      passengers: [], children: [], mobile: '', paymentModeCode: 1, dryRun: false,
      fareLimit: 0, travelInsurance: false, noFood: false, boardingPoint: '',
      bookingOptionIndex: 0, coachPreferred: false, coachId: '',
      autoUpgradation: false, bookOnlyIfConfirmed: false, autofillCaptchas: false,
      autoRetryOnError: false, autoSubmitCaptcha: false,
      gstin: '', invoiceName: '', invoiceFlat: '', invoiceStreet: '', invoicePin: '',
      invoiceArea: '', invoiceCity: '', backupClasses: [], backupTrainNumber: '',
      pymtAutofill: true, paymentMethodKey: '', pymtChoiceKey: '', paymentMethodLabel: '',
      paymentMethod: '', delaySec: '', upiMode: '', upiApp: '', upiMethod: '', vpa: '',
      serverOffsetMs: 0, refreshSecIndex: 1,
    }, data || {}),
    S: freshS(),
    MY_GEN: 1,
    INVALID_TRAINS: new Set(INVALID_TRAINS),
    CLASS_NAMES,
    PAYMENT_CHOICES,
    // Fallback stubs for helpers not extracted (captcha magnifier path is
    // not exercised; extracted declarations override these if included).
    qbEmitCaptchaImage: () => {},
    focusCaptchaField: () => false,
    qbFindCaptchaImg: () => null,
  };
  sandbox.window = sandbox;
  sandbox.globalThis = sandbox;
  sandbox.self = sandbox;
  sandbox.__qbPaused = false;
  sandbox.__qbFareProceeded = false;
  sandbox.QbBridge = {
    post: (t, msg) => { rec.emits.push({ name: String(t), payload: msg == null ? '' : String(msg) }); },
  };
  env.sandbox = sandbox;

  try {
    vm.createContext(sandbox);
    vm.runInContext(snippets.join('\n') + '\n' + exportCode, sandbox, { filename: 'extracted-autofill-e2e.js', timeout: 10000 });
  } catch (e) {
    env.loadError = e;
  }
  env.ex = sandbox.__qbEx || {};
  return env;
}

async function flushMicro(n = 30) { for (let i = 0; i < n; i++) await Promise.resolve(); }

// Drive a promise returned by extracted async code: repeatedly flush
// microtasks, then advance fake time to the next scheduled timeout and
// fire it (this resolves the extracted sleep()/humanDelay() promises).
async function drive(env, promise) {
  let settled = false, err = null, value;
  Promise.resolve(promise).then(
    (v) => { settled = true; value = v; },
    (e) => { settled = true; err = e; });
  for (let iter = 0; iter < 1000 && !settled; iter++) {
    await flushMicro();
    if (settled) break;
    const pending = env.timeouts.filter((t) => !t.cleared).sort((a, b) => a.fireAt - b.fireAt);
    if (!pending.length) break;
    const t = pending[0];
    t.cleared = true;
    if (t.fireAt > env.now) env.now = t.fireAt;
    try { t.cb(...t.args); } catch (e) { if (!err) err = e; }
    await flushMicro();
  }
  return { settled, value, err };
}

function clicksOf(rec, el) { return rec.clicks.filter((c) => c === el).length; }
function eventsOf(rec, el, type) { return rec.events.filter((e) => e.el === el && e.type === type).length; }
function emitText(rec) { return rec.emits.map((e) => `${e.name}:${e.payload}`).join(' | '); }

// ---------- Stage 1: train list -> class -> date tile -> Book Now ----------
async function stage1() {
  console.log('\n--- Stage 1: train selection (behavioral) ---');
  const env = makeEnv({
    href: 'https://www.irctc.co.in/eticketing/trainlist',
    data: { trainNumber: '12126', travelClass: '2S', dateDdMmYyyy: '16-12-2026', clickOption: 2 },
  });
  check('behavioral', 'S1: extracted JS loads in vm', !env.loadError,
    env.loadError ? `${env.loadError.name}: ${String(env.loadError.message).split('\n')[0]}` : 'ok');
  if (env.loadError) return;
  const { rec, doc, ex, sandbox } = env;

  // --- build card 12126 (target) ---
  const bookBtn = E('button', { cls: 'btnDefault train_Search disable-book', text: 'Book Now', disabled: true });
  const pre16 = E('div', {
    cls: 'pre-avl', text: '16 Dec AVAILABLE-42',
    onClick: () => {
      pre16.classList.add('selected-class');
      bookBtn.disabled = false;
      bookBtn.removeAttribute('disabled');
      bookBtn.classList.remove('disable-book');
    },
  });
  const pre17 = E('div', {
    cls: 'pre-avl', text: '17 Dec AVAILABLE-10',
    onClick: () => { pre17.classList.add('selected-class'); },
  });
  const liSl = E('li', { cls: 'ui-state-active', text: 'SL' });
  const li2s = E('li', {
    text: '2S',
    onClick: () => { liSl.classList.remove('ui-state-active'); li2s.classList.add('ui-state-active'); },
  });
  const heading = E('div', { cls: 'train-heading', text: '12126 MUMBAI CST PUNE SUPERFAST EXPRESS' });
  const card12126 = E('app-train-avl-enq', {
    children: [
      heading,
      E('ul', { attrs: { role: 'tablist' }, children: [liSl, li2s] }),
      E('table', { children: [E('tr', { children: [E('td', { cls: 'link', children: [pre16, pre17] })] })] }),
      E('div', { children: [bookBtn] }),
    ],
  });
  // --- build card 12951 (decoy: Book Now already enabled, must NOT be clicked) ---
  const otherBookBtn = E('button', { cls: 'btnDefault train_Search', text: 'Book Now' });
  const card12951 = E('app-train-avl-enq', {
    children: [
      E('div', { cls: 'train-heading', text: '12951 MUMBAI RAJDHANI EXPRESS' }),
      E('ul', { attrs: { role: 'tablist' }, children: [E('li', { cls: 'ui-state-active', text: '3A' })] }),
      E('td', { cls: 'link', children: [E('div', { cls: 'pre-avl', text: '16 Dec AVAILABLE-05' })] }),
      E('div', { children: [otherBookBtn] }),
    ],
  });
  doc.body.appendChild(card12126);
  doc.body.appendChild(card12951);

  check('behavioral', 'S1: findMatchingPreAvlBox(card 12126) returns the 16 Dec tile',
    typeof ex.findMatchingPreAvlBox === 'function' && ex.findMatchingPreAvlBox(card12126) === pre16,
    typeof ex.findMatchingPreAvlBox !== 'function' ? 'function missing'
      : `got ${describeEl(ex.findMatchingPreAvlBox(card12126))} expected ${describeEl(pre16)}`);
  check('behavioral', 'S1: qbBookNowEnabled(card 12126) is false before tile click',
    typeof ex.qbBookNowEnabled === 'function' && ex.qbBookNowEnabled(card12126) === false,
    typeof ex.qbBookNowEnabled !== 'function' ? 'function missing'
      : `got ${ex.qbBookNowEnabled(card12126)} (button starts disabled + disable-book)`);

  if (typeof ex.selectTrainAndBook !== 'function') {
    check('behavioral', 'S1: selectTrainAndBook executes', false, 'MISSING symbol: selectTrainAndBook');
    return;
  }
  const r = await drive(env, ex.selectTrainAndBook());
  check('behavioral', 'S1: selectTrainAndBook settles without error', r.settled && !r.err,
    r.err ? `${r.err.name}: ${String(r.err.message).split('\n')[0]}` : (r.settled ? `returned ${r.value}` : 'did not settle with manual timers exhausted'));

  const clickOrder = rec.clicks.map(describeEl);
  const iClass = rec.clicks.indexOf(li2s);
  const iTile = rec.clicks.indexOf(pre16);
  const iBook = rec.clicks.indexOf(bookBtn);
  check('behavioral', 'S1: click order class -> date tile -> Book Now',
    iClass >= 0 && iTile > iClass && iBook > iTile,
    `clicks=[${clickOrder.join(' | ')}]`);
  check('behavioral', 'S1: date tile receives pointer/mouse sequence + click via clickEl',
    (eventsOf(rec, pre16, 'pointerdown') >= 1 && eventsOf(rec, pre16, 'pointerup') >= 1 &&
     eventsOf(rec, pre16, 'mousedown') >= 1 && eventsOf(rec, pre16, 'mouseup') >= 1 &&
     clicksOf(rec, pre16) === 1),
    `pointerdown=${eventsOf(rec, pre16, 'pointerdown')} pointerup=${eventsOf(rec, pre16, 'pointerup')} clicks=${clicksOf(rec, pre16)}`);
  check('behavioral', 'S1: 16 Dec tile gains selected-class after click (mock side effect)',
    pre16.classList.contains('selected-class'),
    `tile className="${pre16.className}"`);
  check('behavioral', 'S1: 17 Dec tile NOT clicked (date matching)',
    clicksOf(rec, pre17) === 0 && !rec.clicks.includes(pre17),
    `clicks on 17 Dec tile=${clicksOf(rec, pre17)}`);
  check('behavioral', 'S1: qbBookNowEnabled(card 12126) is true after tile click enables button',
    typeof ex.qbBookNowEnabled === 'function' && ex.qbBookNowEnabled(card12126) === true,
    typeof ex.qbBookNowEnabled !== 'function' ? 'function missing' : `got ${ex.qbBookNowEnabled(card12126)}`);
  check('behavioral', 'S1: Book Now click scoped to 12126 card (other card button untouched)',
    clicksOf(rec, bookBtn) === 1 && clicksOf(rec, otherBookBtn) === 0 &&
    bookBtn.closest('app-train-avl-enq') === card12126 &&
    String(card12126.innerText).includes('12126'),
    `12126 clicks=${clicksOf(rec, bookBtn)} 12951 clicks=${clicksOf(rec, otherBookBtn)} closestIs12126=${bookBtn.closest('app-train-avl-enq') === card12126}`);
  const scrollsOnClicked = rec.scrolls.filter((s) => rec.clicks.includes(s.el));
  check('behavioral', 'S1: scrollIntoView invoked on clicked elements during clickEl',
    scrollsOnClicked.length >= 3,
    `scrolls=${rec.scrolls.map((s) => `${describeEl(s.el)} inline=${s.opts && s.opts.inline}`).join(' | ') || 'none'}`);
  const endScrolls = rec.scrolls.filter((s) => s.opts && s.opts.inline === 'end' &&
    (s.el === card12126 || s.el === bookBtn || s.el === pre16 || s.el === li2s));
  check('behavioral', "S1: scrollIntoView with inline:'end' on card/button (contract)",
    endScrolls.length > 0,
    endScrolls.length ? endScrolls.map((s) => describeEl(s.el)).join(', ')
      : `no inline:'end' scroll recorded; seen inlines=${[...new Set(rec.scrolls.map((s) => s.opts && s.opts.inline))].join(',') || 'none'} (clickEl scrolls inline:'nearest' in current source)`);
  check('behavioral', 'S1: S.bookClicked latched by extracted flow',
    sandbox.S.bookClicked === true, `S.bookClicked=${sandbox.S.bookClicked}`);
}

// ---------- Stage 1b: confirm dialog + 350ms retry contracts ----------
async function stage1b() {
  console.log('\n--- Stage 1b: p-confirmdialog Yes + 350ms not-yet retry (behavioral/source) ---');
  const env = makeEnv({ href: 'https://www.irctc.co.in/eticketing/trainlist', data: {} });
  if (!env.loadError) {
    const { rec, doc, ex } = env;
    const yesBtn = E('button', { cls: 'ui-confirmdialog-acceptbutton', text: 'Yes' });
    const noBtn = E('button', { text: 'No' });
    const dlg = E('p-confirmdialog', {
      text: 'Booking from different station. Do you want to continue?',
      children: [E('div', { children: [noBtn, yesBtn] })],
    });
    doc.body.appendChild(dlg);
    let acted = null, err = null;
    try { acted = ex.acceptConfirmationDialogs ? ex.acceptConfirmationDialogs() : null; }
    catch (e) { err = e; }
    check('behavioral', 'S1b: acceptConfirmationDialogs clicks Yes (not No) on p-confirmdialog',
      !err && acted === true && clicksOf(rec, yesBtn) === 1 && clicksOf(rec, noBtn) === 0,
      err ? `${err.name}: ${String(err.message).split('\n')[0]}`
        : `acted=${acted} yesClicks=${clicksOf(rec, yesBtn)} noClicks=${clicksOf(rec, noBtn)}`);
  } else {
    check('behavioral', 'S1b: acceptConfirmationDialogs clicks Yes (not No) on p-confirmdialog', false,
      `vm load error: ${env.loadError.message.split('\n')[0]}`);
  }
  const retryRegion = regionOf('qbStartNotYetRetry') || '';
  let retryDelay = null;
  {
    const si = retryRegion.lastIndexOf('setInterval(');
    if (si >= 0) {
      const tail = retryRegion.slice(si, si + 4000);
      const num = tail.match(/,\s*(\d+)\s*\)/);
      if (num) retryDelay = +num[1];
      else {
        const ident = tail.match(/,\s*([A-Za-z_$][\w$]*)\s*\)/);
        if (ident) {
          const decl = src.split('\n').find((l) => new RegExp(`^\\s*(var|const|let)\\s+${ident[1]}\\s*=`).test(l));
          const v = decl ? decl.match(/=\s*(\d[\d_]*)/) : null;
          if (v) retryDelay = +v[1].replace(/_/g, '');
        }
      }
    }
  }
  check('source', 'S1b: not-yet-started retry interval is 350ms (qbStartNotYetRetry setInterval delay)',
    retryDelay === 350, retryRegion ? `resolved ${retryDelay} from qbStartNotYetRetry setInterval tail` : 'qbStartNotYetRetry region missing');
  const findDlgRegion = regionOf('findConfirmationDialogs') || '';
  const acceptRegion = regionOf('acceptConfirmationDialogs') || '';
  check('source', "S1b: confirm-dialog path references p-confirmdialog + Yes accept",
    findDlgRegion.includes('p-confirmdialog') && acceptRegion.length > 0 &&
    (regionOf('positiveConfirmWord') || '').includes("'YES'"),
    `findConfirmationDialogs has p-confirmdialog=${findDlgRegion.includes('p-confirmdialog')} acceptRegionLen=${acceptRegion.length}`);
  const stbRegion = regionOf('selectTrainAndBook') || '';
  check('source', 'S1b: selectTrainAndBook wires not-yet retry (qbStartNotYetRetry call in region)',
    stbRegion.includes('qbStartNotYetRetry('),
    stbRegion.includes('qbStartNotYetRetry(') ? 'call present in selectTrainAndBook region' : 'no qbStartNotYetRetry( call inside selectTrainAndBook region');
}

// ---------- Stage 2: login modal ----------
async function stage2() {
  console.log('\n--- Stage 2: login modal (behavioral) ---');
  const env = makeEnv({
    href: 'https://www.irctc.co.in/eticketing/login',
    data: { username: 'testuser', password: 'testpass123', loginManually: false, autofillCaptchas: false },
  });
  check('behavioral', 'S2: extracted JS loads in vm', !env.loadError,
    env.loadError ? `${env.loadError.name}: ${String(env.loadError.message).split('\n')[0]}` : 'ok');
  if (env.loadError) return;
  const { rec, doc, ex } = env;

  const userInp = E('input', { attrs: { formcontrolname: 'userid', type: 'text', placeholder: 'User Name' } });
  const passInp = E('input', { attrs: { formcontrolname: 'password', type: 'password', placeholder: 'Password' } });
  const signBtn = E('button', { text: 'SIGN IN' });
  const modal = E('app-login', { children: [userInp, passInp, signBtn] });
  doc.body.appendChild(modal);

  if (typeof ex.detectLoginModal === 'function') {
    let presentVal = null, absentVal = null, err = null;
    try {
      presentVal = ex.detectLoginModal();
      doc.body.removeChild(modal);
      absentVal = ex.detectLoginModal();
      doc.body.appendChild(modal);
    } catch (e) { err = e; }
    check('behavioral', 'S2: detectLoginModal() === true with userid+password modal visible, false when absent',
      !err && presentVal === true && absentVal === false,
      err ? `${err.name}: ${String(err.message).split('\n')[0]}` : `present=${presentVal} absent=${absentVal}`);
  } else {
    check('behavioral', 'S2: detectLoginModal() === true with userid+password modal visible, false when absent',
      false, 'MISSING symbol: detectLoginModal not extracted (see source check above); handleLogin modal-fill behavior is still exercised below');
  }

  if (typeof ex.handleLogin !== 'function') {
    check('behavioral', 'S2: handleLogin executes', false, 'MISSING symbol: handleLogin');
    return;
  }
  const r = await drive(env, ex.handleLogin());
  check('behavioral', 'S2: handleLogin settles without error and returns true (modal handled)',
    r.settled && !r.err && r.value === true,
    r.err ? `${r.err.name}: ${String(r.err.message).split('\n')[0]}` : `settled=${r.settled} value=${r.value}`);
  const userNative = rec.nativeInputSets.filter((s) => s.el === userInp);
  const passNative = rec.nativeInputSets.filter((s) => s.el === passInp);
  check('behavioral', 'S2: username filled via native setter path (descriptor set recorded)',
    userInp.value === 'testuser' && userNative.length >= 1 && userNative[userNative.length - 1].value === 'testuser',
    `user value=${JSON.stringify(userInp.value)} nativeSets=${userNative.length} directSets=${rec.directSets.filter((s) => s.el === userInp).length}`);
  check('behavioral', 'S2: password filled via native setter path (descriptor set recorded)',
    passInp.value === 'testpass123' && passNative.length >= 1 && passNative[passNative.length - 1].value === 'testpass123',
    `pass value=${JSON.stringify(passInp.value)} nativeSets=${passNative.length} directSets=${rec.directSets.filter((s) => s.el === passInp).length}`);
  check('behavioral', 'S2: input + change events dispatched on userid and password inputs',
    eventsOf(rec, userInp, 'input') >= 1 && eventsOf(rec, userInp, 'change') >= 1 &&
    eventsOf(rec, passInp, 'input') >= 1 && eventsOf(rec, passInp, 'change') >= 1,
    `user input=${eventsOf(rec, userInp, 'input')} change=${eventsOf(rec, userInp, 'change')} pass input=${eventsOf(rec, passInp, 'input')} change=${eventsOf(rec, passInp, 'change')}`);
  check('behavioral', 'S2: SIGN IN submit click recorded', clicksOf(rec, signBtn) === 1,
    `signBtn clicks=${clicksOf(rec, signBtn)}`);
  check('behavioral', 'S2: no location.reload / navigation reset recorded during handleLogin',
    rec.reloads === 0, `reloads=${rec.reloads}`);
  const loginRegion = regionOf('handleLogin') || '';
  check('source', 'S2: handleLogin region contains no location.reload (source-level)',
    !loginRegion.includes('location.reload'),
    loginRegion.includes('location.reload') ? 'found location.reload in handleLogin region' : 'no location.reload in handleLogin region');
}

// ---------- shared passenger/payment mock builders ----------
function buildPaymentRadios() {
  function makeHost(label) {
    const inp = E('input', { attrs: { type: 'radio', name: 'paymentType' } });
    const box = E('div', { cls: 'p-radiobutton-box' });
    const lbl = E('label', { text: label });
    const host = E('p-radiobutton', { attrs: { name: 'paymentType' }, children: [box, inp, lbl] });
    const activate = () => {
      inp.checked = true;
      box.classList.add('ui-state-active');
      host.setAttribute('aria-checked', 'true');
    };
    box._onClick = activate;
    inp._onClick = activate;
    return { host, box, inp, lbl };
  }
  const bhim = makeHost('Pay through BHIM/UPI');
  const card = makeHost('Pay through Credit &amp; Debit Cards'.replace('&amp;', '&'));
  const wrap = E('div', { children: [bhim.host, card.host] });
  return { wrap, bhim, card };
}

async function stage3() {
  console.log('\n--- Stage 3: passenger page fill -> Continue (behavioral) ---');
  const env = makeEnv({
    href: 'https://www.irctc.co.in/eticketing/booking/psgninput',
    data: {
      passengers: [{
        name: 'Asha Rani', age: 30, genderLabel: 'Male', genderCode: 'M',
        berthLabel: 'LOWER', berthCode: 'LB', mealLabel: 'VEG', mealCode: 'V',
        nationality: 'India', concession: 'Senior Citizen',
      }],
      children: [], mobile: '9876543210', paymentModeCode: 1, travelInsurance: false,
      noFood: false, autoUpgradation: false, bookOnlyIfConfirmed: false,
      boardingPoint: '', bookingOptionIndex: 0, fareLimit: 0, autofillCaptchas: false,
    },
  });
  check('behavioral', 'S3: extracted JS loads in vm', !env.loadError,
    env.loadError ? `${env.loadError.name}: ${String(env.loadError.message).split('\n')[0]}` : 'ok');
  if (env.loadError) return;
  const { rec, doc, ex, sandbox } = env;

  const nameInp = E('input', { attrs: { formcontrolname: 'passengerName', type: 'text', placeholder: 'Passenger Name' } });
  const ageInp = E('input', { attrs: { formcontrolname: 'passengerAge', type: 'text', placeholder: 'Age' } });
  const genderSel = E('select', {
    attrs: { formcontrolname: 'passengerGender' },
    children: [
      E('option', { text: 'Male', value: 'M' }),
      E('option', { text: 'Female', value: 'F' }),
    ],
  });
  const berthSel = E('select', {
    attrs: { formcontrolname: 'passengerBerthChoice' },
    children: [
      E('option', { text: 'Lower', value: 'LB' }),
      E('option', { text: 'Upper', value: 'UB' }),
    ],
  });
  const mealSel = E('select', {
    attrs: { formcontrolname: 'passengerFoodChoice' },
    children: [
      E('option', { text: 'Veg', value: 'V' }),
      E('option', { text: 'Non-Veg', value: 'N' }),
    ],
  });
  const natSel = E('select', {
    attrs: { formcontrolname: 'passengerNationality' },
    children: [
      E('option', { text: 'India', value: 'IN' }),
      E('option', { text: 'USA', value: 'US' }),
    ],
  });
  const concSel = E('select', {
    attrs: { formcontrolname: 'concession' },
    children: [
      E('option', { text: 'Senior Citizen', value: 'SC' }),
      E('option', { text: 'None', value: '' }),
    ],
  });
  const row = E('app-passenger', { children: [nameInp, ageInp, genderSel, berthSel, mealSel, natSel, concSel] });
  const mobileInp = E('input', { attrs: { id: 'mobileNumber', formcontrolname: 'mobileNumber', type: 'text' } });

  // Insurance "No" radio (DATA.travelInsurance=false -> No branch).
  const insInp = E('input', { attrs: { type: 'radio', name: 'travelInsurance' } });
  const insNoBox = E('div', { attrs: { role: 'radio' }, children: [insInp, E('label', { text: "No, I don't want" })] });
  insNoBox._onClick = () => { insInp.checked = true; insNoBox.setAttribute('aria-checked', 'true'); };
  const insNoWrap = E('div', { attrs: { id: 'travelInsuranceOptedNo-0' }, children: [insNoBox] });

  const payRadios = buildPaymentRadios();
  const contBtn = E('button', { cls: 'mob-bot-btn search_btn', attrs: { type: 'submit' }, text: 'Continue' });

  const page = E('app-passenger-input', {
    children: [row, mobileInp, insNoWrap, payRadios.wrap, contBtn],
  });
  doc.body.appendChild(page);

  if (typeof ex.fillPassengers !== 'function') {
    check('behavioral', 'S3: fillPassengers executes', false, 'MISSING symbol: fillPassengers');
    return;
  }
  const r = await drive(env, ex.fillPassengers());
  check('behavioral', 'S3: fillPassengers settles without error', r.settled && !r.err,
    r.err ? `${r.err.name}: ${String(r.err.message).split('\n')[0]}` : `settled=${r.settled} value=${r.value}`);

  check('behavioral', 'S3: passenger name filled from DATA.passengers[0]',
    nameInp.value === 'Asha Rani',
    `name=${JSON.stringify(nameInp.value)} nativeSets=${rec.nativeInputSets.filter((s) => s.el === nameInp).length}`);
  check('behavioral', 'S3: passenger age filled',
    ageInp.value === '30', `age=${JSON.stringify(ageInp.value)}`);
  function selValue(sel) {
    const opts = sel.options || [];
    const o = sel.selectedIndex >= 0 ? opts[sel.selectedIndex] : null;
    return o ? String(o.value) : null;
  }
  check('behavioral', 'S3: gender select set (Male/M) via native select path',
    selValue(genderSel) === 'M' && rec.nativeSelectSets.some((s) => s.el === genderSel),
    `gender selected=${selValue(genderSel)} selectedIndex=${genderSel.selectedIndex} nativeSelectSets=${rec.nativeSelectSets.filter((s) => s.el === genderSel).length}`);
  check('behavioral', 'S3: berth select set (Lower/LB)',
    selValue(berthSel) === 'LB', `berth selected=${selValue(berthSel)}`);
  check('behavioral', 'S3: meal select set (Veg/V)',
    selValue(mealSel) === 'V', `meal selected=${selValue(mealSel)}`);
  check('behavioral', 'S3: nationality select set (India/IN)',
    selValue(natSel) === 'IN', `nationality selected=${selValue(natSel)}`);
  check('behavioral', 'S3: concession select set (Senior Citizen)',
    selValue(concSel) === 'SC', `concession selected=${selValue(concSel)}`);
  check('behavioral', 'S3: mobile number filled',
    mobileInp.value === '9876543210', `mobile=${JSON.stringify(mobileInp.value)}`);
  check('behavioral', 'S3: travel-insurance "No" radio selected',
    insInp.checked === true, `insInp.checked=${insInp.checked}`);
  check('behavioral', 'S3: BHIM/UPI payment radio selected on passenger page (active marker)',
    payRadios.bhim.inp.checked === true && payRadios.bhim.box.classList.contains('ui-state-active') &&
    payRadios.card.inp.checked !== true,
    `bhim checked=${payRadios.bhim.inp.checked} boxActive=${payRadios.bhim.box.classList.contains('ui-state-active')} cardChecked=${payRadios.card.inp.checked} payModeVerified=${sandbox.S.payModeVerified}`);
  check('behavioral', 'S3: Continue click recorded after fills',
    clicksOf(rec, contBtn) === 1, `continue clicks=${clicksOf(rec, contBtn)} allClicks=[${rec.clicks.map(describeEl).join(' | ')}]`);
}

// ---------- Stage 4: payment mode + dry-run gate ----------
async function stage4() {
  console.log('\n--- Stage 4: payment mode selection + dry-run gate (behavioral/source) ---');

  // 4a: ensurePaymentModeSelected alone, dryRun=true.
  {
    const env = makeEnv({
      href: 'https://www.irctc.co.in/eticketing/booking/psgninput',
      data: { paymentModeCode: 1, dryRun: true, passengers: [], children: [] },
    });
    if (env.loadError) {
      check('behavioral', 'S4a: ensurePaymentModeSelected selects BHIM/UPI radio', false,
        `vm load error: ${String(env.loadError.message).split('\n')[0]}`);
    } else {
      const { rec, doc, ex, sandbox } = env;
      const payRadios = buildPaymentRadios();
      const payBookBtn = E('button', { cls: 'mob-bot-btn search_btn', attrs: { type: 'submit' }, text: 'Pay & Book' });
      doc.body.appendChild(E('div', { children: [payRadios.wrap, payBookBtn] }));
      if (typeof ex.ensurePaymentModeSelected !== 'function') {
        check('behavioral', 'S4a: ensurePaymentModeSelected selects BHIM/UPI radio', false, 'MISSING symbol: ensurePaymentModeSelected');
      } else {
        const r = await drive(env, ex.ensurePaymentModeSelected());
        check('behavioral', 'S4a: ensurePaymentModeSelected selects BHIM/UPI radio (active marker)',
          r.settled && !r.err && r.value === true && payRadios.bhim.inp.checked === true &&
          payRadios.bhim.box.classList.contains('ui-state-active') && sandbox.S.payModeVerified === true,
          r.err ? `${r.err.name}: ${String(r.err.message).split('\n')[0]}`
            : `returned=${r.value} bhimChecked=${payRadios.bhim.inp.checked} verified=${sandbox.S.payModeVerified}`);
        check('behavioral', 'S4a: dryRun=true records NO Pay & Book / gateway trigger click',
          clicksOf(rec, payBookBtn) === 0 && !rec.clicks.some((c) => String(c.innerText || '').toUpperCase().includes('PAY & BOOK')),
          `payBook clicks=${clicksOf(rec, payBookBtn)} allClicks=[${rec.clicks.map(describeEl).join(' | ')}]`);
        const allEmit = emitText(rec) + ' | haltReason=' + (sandbox.S.haltReason || '');
        check('behavioral', 'S4a: ensure alone emits no dry-run halt (gate downstream in handlePaymentSelection, see S4b)',
          !allEmit.includes('DRY-RUN COMPLETE'),
          `emits=${emitText(rec).slice(0, 300)} haltReason=${sandbox.S.haltReason || '(none)'}`);
      }
    }
    const region = regionOf('handlePaymentSelection') || '';
    check('source', 'S4a: handlePaymentSelection region contains dry-run gate (DRY-RUN COMPLETE)',
      region.includes('DRY-RUN COMPLETE'),
      region ? `len=${region.length} hasGate=${region.includes('DRY-RUN COMPLETE')}`
        : 'handlePaymentSelection region missing');
  }

  // 4b/4c: handlePaymentSelection Pay & Book gate, dryRun on/off.
  function buildPaymentPage(env, dryRun) {
    const { doc } = env;
    env.sandbox.DATA.dryRun = dryRun;
    const tile = E('div', {
      cls: 'bank-type', text: 'BHIM/ UPI/ USSD',
      onClick: () => { tile.classList.add('bank-type-active'); },
    });
    const payBtn = E('button', { cls: 'mob-bot-btn search_btn', attrs: { type: 'submit' }, text: 'Pay & Book' });
    const root = E('app-payment-options', {
      children: [E('div', { attrs: { id: 'pay-type' }, children: [tile] }), payBtn],
    });
    doc.body.appendChild(root);
    return { tile, payBtn };
  }
  const payData = {
    pymtAutofill: true, paymentMethodKey: 'BHIM_UPI', pymtChoiceKey: '',
    paymentMethodLabel: 'BHIM/ UPI/ USSD', paymentMethod: 'BHIM_UPI',
    fareLimit: 0, delaySec: '', upiMode: '', upiApp: '', upiMethod: '', vpa: '',
    passengers: [], children: [],
  };
  {
    const env = makeEnv({ href: 'https://www.irctc.co.in/eticketing/bkgpaymentoptions', data: Object.assign({}, payData, { dryRun: true }) });
    if (env.loadError || typeof env.ex.handlePaymentSelection !== 'function') {
      check('behavioral', 'S4b: handlePaymentSelection with dryRun=true blocks Pay & Book click (existing qbIsDryRun gate)',
        false, env.loadError ? `vm load error: ${String(env.loadError.message).split('\n')[0]}` : 'MISSING symbol: handlePaymentSelection');
    } else {
      const { tile, payBtn } = buildPaymentPage(env, true);
      const r = await drive(env, env.ex.handlePaymentSelection());
      const emits = emitText(env.rec);
      check('behavioral', 'S4b: handlePaymentSelection with dryRun=true selects BHIM tile but does NOT click Pay & Book',
        r.settled && !r.err && clicksOf(env.rec, tile) === 1 && clicksOf(env.rec, payBtn) === 0 &&
        (emits.includes('dry_run') || emits.includes('Dry-run') || String(env.sandbox.S.haltReason || '').includes('Dry-run')),
        r.err ? `${r.err.name}: ${String(r.err.message).split('\n')[0]}`
          : `tileClicks=${clicksOf(env.rec, tile)} payBookClicks=${clicksOf(env.rec, payBtn)} haltReason=${env.sandbox.S.haltReason || '(none)'} emitsHasDryRun=${emits.includes('dry_run')}`);
      check('behavioral', 'S4b: dryRun stage text contains "DRY-RUN COMPLETE" (handlePaymentSelection gate)',
        emits.includes('DRY-RUN COMPLETE'),
        emits.includes('DRY-RUN COMPLETE') ? 'found in stage emits' : `not found; emits=${emits.slice(0, 300)}`);
    }
  }
  {
    const env = makeEnv({ href: 'https://www.irctc.co.in/eticketing/bkgpaymentoptions', data: Object.assign({}, payData, { dryRun: false }) });
    if (env.loadError || typeof env.ex.handlePaymentSelection !== 'function') {
      check('behavioral', 'S4c: handlePaymentSelection with dryRun=false DOES click Pay & Book (gate flip)',
        false, env.loadError ? `vm load error: ${String(env.loadError.message).split('\n')[0]}` : 'MISSING symbol: handlePaymentSelection');
    } else {
      const { payBtn } = buildPaymentPage(env, false);
      const r = await drive(env, env.ex.handlePaymentSelection());
      check('behavioral', 'S4c: handlePaymentSelection with dryRun=false DOES click Pay & Book (gate flip)',
        r.settled && !r.err && clicksOf(env.rec, payBtn) === 1,
        r.err ? `${r.err.name}: ${String(r.err.message).split('\n')[0]}`
          : `payBookClicks=${clicksOf(env.rec, payBtn)} settled=${r.settled}`);
    }
  }
  {
    const region = regionOf('handlePaymentSelection') || '';
    const gateIdx = region.indexOf('if (qbIsDryRun())');
    const clickIdx = region.indexOf('clickEl(payBtns[k])');
    check('source', 'S4: handlePaymentSelection dry-run gate precedes Pay & Book click in source order',
      gateIdx >= 0 && clickIdx > gateIdx,
      `qbIsDryRun gate index=${gateIdx} clickEl(payBtns[k]) index=${clickIdx} (indices within handlePaymentSelection region)`);
  }
}

// ---------- Stage 5: viewportJs strings ----------
function unescapeKotlin(s) {
  return s.replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_m, esc) => {
    if (esc.startsWith('u')) return String.fromCharCode(parseInt(esc.slice(1), 16));
    switch (esc) {
      case 'n': return '\n'; case 't': return '\t'; case 'r': return '\r';
      case '"': return '"'; case "'": return "'"; case '\\': return '\\';
      case '$': return '$'; case 'b': return '\b';
      default: return esc;
    }
  });
}
function extractLiterals(text) {
  const lits = [];
  let masked = '';
  let i = 0;
  while (i < text.length) {
    if (text.startsWith('"""', i)) {
      const end = text.indexOf('"""', i + 3);
      if (end < 0) break;
      lits.push({ value: text.slice(i + 3, end), index: i });
      masked += ' '.repeat(end + 3 - i);
      i = end + 3;
    } else { masked += text[i]; i++; }
  }
  const re = /"((?:\\.|[^"\\])*)"/g;
  let m;
  while ((m = re.exec(masked))) lits.push({ value: unescapeKotlin(m[1]), index: m.index });
  lits.sort((a, b) => a.index - b.index);
  return lits;
}

function stage5() {
  console.log('\n--- Stage 5: IrctcBrowserStealthConfig.viewportJs (source + behavioral reconstruction) ---');
  const funIdx = stealthSrc.indexOf('fun viewportJs');
  check('source', 'S5: fun viewportJs found in IrctcBrowserStealthConfig.kt', funIdx >= 0,
    funIdx >= 0 ? `offset ${funIdx}` : 'MISSING symbol: fun viewportJs not found');
  if (funIdx < 0) return;
  let sliceEnd = stealthSrc.length;
  {
    // Next object member at member indent (4 spaces); local `val`s inside
    // viewportJs are indented deeper and must not end the slice.
    const rest = stealthSrc.slice(funIdx + 20);
    const nxt = rest.search(/\n {4}(?:fun|val|var|const val|private fun|override fun)\s/);
    if (nxt > 0) sliceEnd = funIdx + 20 + nxt + 1;
  }
  const slice = stealthSrc.slice(funIdx, sliceEnd);
  const lits = extractLiterals(slice).map((l) => l.value);
  const gridContent = lits.find((v) => v.includes('width=980')) || null;
  const expandedContent = lits.find((v) => v.includes('width=device-width')) || null;
  check('source', 'S5: grid content string extracted', !!gridContent,
    gridContent || `literals=${JSON.stringify(lits.map((v) => v.slice(0, 60)))}`);
  check('source', 'S5: grid contains width=980 + maximum-scale=4.0 + user-scalable=yes',
    !!gridContent && gridContent.includes('width=980') && gridContent.includes('maximum-scale=4.0') && gridContent.includes('user-scalable=yes'),
    gridContent || 'grid content missing');
  check('source', 'S5: expanded content string extracted', !!expandedContent,
    expandedContent || 'no literal containing width=device-width');
  check('source', 'S5: expanded contains width=device-width + minimum-scale=0.5 + maximum-scale=4.0 + user-scalable=yes',
    !!expandedContent && expandedContent.includes('width=device-width') && expandedContent.includes('minimum-scale=0.5') &&
    expandedContent.includes('maximum-scale=4.0') && expandedContent.includes('user-scalable=yes'),
    expandedContent || 'expanded content missing');
  const joined = lits.join('');
  check('source', 'S5: touch-action pinch-zoom neutralization present in viewportJs literals',
    joined.includes('touch-action') && joined.includes('pinch-zoom'),
    joined.includes('touch-action') ? `snippet=${joined.slice(Math.max(0, joined.indexOf('touch-action') - 20), joined.indexOf('touch-action') + 60)}`
      : 'no touch-action literal in viewportJs slice');

  // Behavioral: reconstruct the JS template (literals after `val js =`,
  // with the Kotlin `content` variable spliced in) and execute it
  // against a minimal document mock for both modes.
  const jsIdx = slice.indexOf('val js =');
  let template = null;
  if (jsIdx >= 0) template = extractLiterals(slice.slice(jsIdx)).map((l) => l.value).join('');
  function makeVpEl(tag, registry) {
    const el = {
      tagName: String(tag).toUpperCase(), attrs: {}, children: [], textContent: '',
      setAttribute(k, v) { this.attrs[String(k)] = String(v); },
      getAttribute(k) { return this.attrs[String(k)] !== undefined ? this.attrs[String(k)] : null; },
      appendChild(c) { this.children.push(c); return c; },
    };
    registry.push(el);
    return el;
  }
  function runViewport(content) {
    const registry = [];
    const head = makeVpEl('head', registry);
    const docEl = makeVpEl('html', registry);
    const doc = {
      head, documentElement: docEl,
      querySelector(sel) {
        if (String(sel).includes('meta')) return registry.find((e) => e.tagName === 'META' && e.getAttribute('content') != null) || null;
        return null;
      },
      getElementById(id) { return registry.find((e) => e.getAttribute('id') === String(id)) || null; },
      createElement(tag) { return makeVpEl(tag, registry); },
    };
    const marker = "__qbVpContent='";
    const at = template ? template.indexOf(marker) : -1;
    if (at < 0) throw new Error('reconstruction marker __qbVpContent= not found in val js literals');
    const js = template.slice(0, at + marker.length) + content + template.slice(at + marker.length);
    const sandbox = {
      console: { log() {}, warn() {}, error() {} },
      document: doc,
      MutationObserver: class { observe() {} disconnect() {} },
    };
    sandbox.window = sandbox;
    sandbox.globalThis = sandbox;
    vm.createContext(sandbox);
    vm.runInContext(js, sandbox, { filename: 'viewportJs.js', timeout: 5000 });
    const meta = registry.find((e) => e.tagName === 'META');
    const style = registry.find((e) => e.tagName === 'STYLE');
    return { metaContent: meta ? meta.getAttribute('content') : null, styleText: style ? style.textContent : null, sandbox };
  }
  if (!template || !gridContent || !expandedContent) {
    check('behavioral', 'S5: reconstructed viewport JS stamps meta content + touch-action style (both modes)', false,
      `cannot reconstruct: template=${!!template} grid=${!!gridContent} expanded=${!!expandedContent}`);
    return;
  }
  try {
    const g = runViewport(gridContent);
    const x = runViewport(expandedContent);
    check('behavioral', 'S5: reconstructed viewport JS stamps meta content + touch-action style (both modes)',
      g.metaContent === gridContent && x.metaContent === expandedContent &&
      String(g.styleText || '').includes('pinch-zoom') && String(x.styleText || '').includes('pinch-zoom') &&
      String(g.styleText || '').includes('touch-action'),
      `grid meta=${JSON.stringify(g.metaContent)} expanded meta=${JSON.stringify(x.metaContent)} grid style=${JSON.stringify(g.styleText)}`);
  } catch (e) {
    check('behavioral', 'S5: reconstructed viewport JS stamps meta content + touch-action style (both modes)', false,
      `${e.name}: ${String(e.message).split('\n')[0]}`);
  }
}

// ---------- run ----------
try { await stage1(); } catch (e) { check('behavioral', 'S1: stage harness completed', false, `${e.name}: ${String(e.message).split('\n')[0]}`); }
try { await stage1b(); } catch (e) { check('behavioral', 'S1b: stage harness completed', false, `${e.name}: ${String(e.message).split('\n')[0]}`); }
try { await stage2(); } catch (e) { check('behavioral', 'S2: stage harness completed', false, `${e.name}: ${String(e.message).split('\n')[0]}`); }
try { await stage3(); } catch (e) { check('behavioral', 'S3: stage harness completed', false, `${e.name}: ${String(e.message).split('\n')[0]}`); }
try { await stage4(); } catch (e) { check('behavioral', 'S4: stage harness completed', false, `${e.name}: ${String(e.message).split('\n')[0]}`); }
try { stage5(); } catch (e) { check('behavioral', 'S5: stage harness completed', false, `${e.name}: ${String(e.message).split('\n')[0]}`); }

process.exit(summarize());
