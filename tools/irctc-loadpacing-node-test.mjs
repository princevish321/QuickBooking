// Deterministic source-level tests for IRCTC load pacing in
// BookingWebViewManager.kt + AutoFillScript.kt. No timers are run and no
// behaviour is executed: every assertion extracts a value from the landed
// sources (named consts, call arguments, timestamp gates) with the search
// strategy named in its PASS/FAIL detail, so a failure says exactly what
// was searched and what was (or was not) found.
//
// Contracts asserted:
//   1. Bare-root entry gone from the manager: no loadUrl("https://www.
//      irctc.co.in/nget/") literal remains, and ENTRY_URL is actually used
//      (manager, BookingWebViewScreen, or elsewhere in ui/webview).
//   2. NO silent cookie wipe (master audit P0): AutoRecoverPolicy never
//      allows silent recovery, the manager has no removeAllCookies(null)
//      and no trySilentRecover(), and logging-only SSL /
//      render-process-gone hooks exist. (Replaces the former >=5000ms
//      silent-recovery pacing contract, which paced a destructive wipe.)
//   3. Login inter-attempt pacing >= 2000ms in AutoFillScript (timestamp
//      gate on lastLoginAttempt*, a LOGIN_* delay const, or a qualified
//      sleep/setTimeout in handleLogin).
//   4. Clock/burst anchors intact: qbFindHeaderClockText +
//      qbStartNotYetRetry present, retry interval still 350ms (extraction
//      pattern reused from tools/irctc-clock-node-test.mjs).
//
// Run: node tools/irctc-loadpacing-node-test.mjs   (exit 1 on any FAIL)
import { readFileSync, readdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, basename } from 'node:path';

const managerPath = fileURLToPath(new URL(
  '../app/src/main/java/com/quickbooking/app/ui/webview/BookingWebViewManager.kt', import.meta.url));
const autofillPath = fileURLToPath(new URL(
  '../app/src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt', import.meta.url));
const stealthPath = fileURLToPath(new URL(
  '../app/src/main/java/com/quickbooking/app/ui/webview/IrctcBrowserStealthConfig.kt', import.meta.url));
const bvsPath = fileURLToPath(new URL(
  '../app/src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt', import.meta.url));
const webviewDir = dirname(managerPath);

const results = [];
function check(name, ok, detail = '') {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? ' — ' + detail : ''}`);
}
function info(msg) { console.log(`INFO ${msg}`); }

function readOrNull(p) {
  try { return readFileSync(p, 'utf8'); } catch { return null; }
}
const managerSrc = readOrNull(managerPath);
const autofillSrc = readOrNull(autofillPath);
const stealthSrc = readOrNull(stealthPath);
const bvsSrc = readOrNull(bvsPath);

check('sources readable: BookingWebViewManager.kt', managerSrc != null, managerPath);
check('sources readable: AutoFillScript.kt', autofillSrc != null, autofillPath);

// ---------- numeric helpers ----------
function parseNumToken(tok) {
  if (tok == null) return null;
  const t = String(tok).trim().replace(/_/g, '').replace(/L$/, '');
  return /^\d+$/.test(t) ? parseInt(t, 10) : null;
}
// Kotlin: (const )?val|var NAME (: Long|Int)? = 123_456L?
function kotlinNumericConsts(src) {
  const map = new Map();
  const re = /(?:const\s+)?(?:val|var)\s+([A-Za-z_][\w]*)\s*(?::\s*(?:Long|Int))?\s*=\s*(\d[\d_]*)\s*L?\b/g;
  let m;
  while ((m = re.exec(src))) if (!map.has(m[1])) map.set(m[1], parseNumToken(m[2]));
  return map;
}
// JS (inside AutoFillScript): var|const|let NAME = 123;
function jsNumericConsts(src) {
  const map = new Map();
  const re = /(?:var|const|let)\s+([A-Za-z_$][\w$]*)\s*=\s*(\d[\d_]*)\s*;/g;
  let m;
  while ((m = re.exec(src))) if (!map.has(m[1])) map.set(m[1], parseNumToken(m[2]));
  return map;
}
function resolveToken(tok, maps) {
  const n = parseNumToken(tok);
  if (n != null) return n;
  const last = String(tok).trim().split('.').pop();
  for (const map of maps) if (map != null && map.has(last)) return map.get(last);
  // 5 * 1000 / 5_000 expressions, TimeUnit.SECONDS.toMillis(5)
  const mul = String(tok).match(/(\d[\d_]*)\s*\*\s*1_?000\b/);
  if (mul) return parseNumToken(mul[1]) * 1000;
  const tom = String(tok).match(/toMillis\(\s*(\d[\d_]*)\s*\)/);
  if (tom) return parseNumToken(tom[1]) * 1000;
  return null;
}
function lineOf(src, idx) { return src.slice(0, idx).split('\n').length; }

// ---------- Kotlin-aware paren matching (strings/comments/raw strings) ----------
function findMatchingParenKotlin(s, openIdx) {
  let depth = 0, i = openIdx, mode = 'code';
  while (i < s.length) {
    const c = s[i], n = s[i + 1] || '';
    if (mode === 'code') {
      if (c === '/' && n === '/') { mode = 'line'; i += 2; continue; }
      if (c === '/' && n === '*') { mode = 'block'; i += 2; continue; }
      if (c === '"' && s.slice(i, i + 3) === '"""') { mode = 'raw'; i += 3; continue; }
      if (c === "'") { mode = 'sq'; i++; continue; }
      if (c === '"') { mode = 'dq'; i++; continue; }
      if (c === '(') depth++;
      else if (c === ')') { depth--; if (depth === 0) return i; }
      i++; continue;
    }
    if (mode === 'line') { if (c === '\n') mode = 'code'; i++; continue; }
    if (mode === 'block') { if (c === '*' && n === '/') { mode = 'code'; i += 2; } else i++; continue; }
    if (mode === 'raw') { if (s.slice(i, i + 3) === '"""') { mode = 'code'; i += 3; } else i++; continue; }
    if (mode === 'sq' || mode === 'dq') {
      const q = mode === 'sq' ? "'" : '"';
      if (c === '\\') i += 2;
      else if (c === q) { mode = 'code'; i++; }
      else if (c === '\n' && mode === 'sq') { mode = 'code'; i++; }
      else i++;
      continue;
    }
  }
  return -1;
}
function splitTopLevelCommas(s) {
  const parts = [];
  let depth = 0, last = 0, mode = 'code', i = 0;
  while (i < s.length) {
    const c = s[i], n = s[i + 1] || '';
    if (mode === 'code') {
      if (c === '/' && n === '/') { mode = 'line'; i += 2; continue; }
      if (c === '/' && n === '*') { mode = 'block'; i += 2; continue; }
      if (c === '"' && s.slice(i, i + 3) === '"""') { mode = 'raw'; i += 3; continue; }
      if (c === "'") { mode = 'sq'; i++; continue; }
      if (c === '"') { mode = 'dq'; i++; continue; }
      if (c === '(' || c === '[' || c === '{') depth++;
      else if (c === ')' || c === ']' || c === '}') depth--;
      else if (c === ',' && depth === 0) { parts.push(s.slice(last, i)); last = i + 1; }
      i++; continue;
    }
    if (mode === 'line') { if (c === '\n') mode = 'code'; i++; continue; }
    if (mode === 'block') { if (c === '*' && n === '/') { mode = 'code'; i += 2; } else i++; continue; }
    if (mode === 'raw') { if (s.slice(i, i + 3) === '"""') { mode = 'code'; i += 3; } else i++; continue; }
    // sq/dq
    const q = mode === 'sq' ? "'" : '"';
    if (c === '\\') i += 2;
    else if (c === q) { mode = 'code'; i++; }
    else i++;
  }
  parts.push(s.slice(last));
  return parts;
}
// Region of a Kotlin top-level-ish fun: from its definition to the next
// fun definition at similar indent, capped at 4000 chars.
function kotlinFunRegion(src, startIdx) {
  const tail = src.slice(startIdx);
  const m = tail.slice(5).match(/\n[ \t]*(?:private\s+|protected\s+|internal\s+|public\s+|override\s+|suspend\s+|inline\s+|fun\s)/);
  let end = startIdx + Math.min(4000, tail.length);
  if (m) end = Math.min(end, startIdx + 5 + m.index + 1);
  return { start: startIdx, end, code: src.slice(startIdx, end) };
}
function kotlinFunRegionsMatching(src, re) {
  const out = [];
  let m;
  const r = new RegExp(re.source, re.flags.includes('g') ? re.flags : re.flags + 'g');
  while ((m = r.exec(src))) out.push({ name: m[1] || m[0], ...kotlinFunRegion(src, m.index) });
  return out;
}

// ---------- JS brace matching (reused from irctc-clock-node-test.mjs) ----------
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
function jsFunctionRegion(src, fnName) {
  const m = src.match(new RegExp(`function\\s+${fnName}\\s*\\(`));
  if (!m) return null;
  const open = src.indexOf('{', m.index);
  if (open < 0) return null;
  const close = findMatchingBrace(src, open);
  if (close < 0) return null;
  return { name: fnName, start: m.index, end: close + 1, code: src.slice(m.index, close + 1) };
}

// ---------- 1. Bare-root entry gone + ENTRY_URL used ----------
const BARE_ROOT_RE = /["']https:\/\/www\.irctc\.co\.in\/nget\/["']/;
function bareRootLoads(src) {
  const hits = [];
  if (src == null) return hits;
  const re = /loadUrl\s*\(/g;
  let m;
  while ((m = re.exec(src))) {
    const open = src.indexOf('(', m.index);
    const close = findMatchingParenKotlin(src, open);
    const inner = close >= 0 ? src.slice(open, close + 1) : src.slice(open, open + 300);
    if (BARE_ROOT_RE.test(inner)) hits.push(lineOf(src, m.index));
  }
  return hits;
}
if (managerSrc != null) {
  const hits = bareRootLoads(managerSrc);
  check('bare-root: no loadUrl("https://www.irctc.co.in/nget/") literal in BookingWebViewManager.kt',
    hits.length === 0,
    hits.length
      ? `bare loadUrl at manager line(s) ${hits.join(', ')} (searched loadUrl(...) args for exact bare-root string literal)`
      : 'no bare-root loadUrl literal found in manager loadUrl(...) args');

  // ENTRY_URL usage: manager, BVS, any other ui/webview file, or a use
  // beyond the const declaration inside the stealth config itself.
  const where = [];
  if (/ENTRY_URL/.test(managerSrc)) where.push('BookingWebViewManager.kt');
  if (bvsSrc != null && /ENTRY_URL/.test(bvsSrc)) where.push('BookingWebViewScreen.kt');
  let dirFiles = [];
  try {
    dirFiles = readdirSync(webviewDir).filter((f) => f.endsWith('.kt'));
    for (const f of dirFiles) {
      if (f === 'IrctcBrowserStealthConfig.kt' || f === 'BookingWebViewManager.kt' || f === 'BookingWebViewScreen.kt') continue;
      const s = readOrNull(`${webviewDir}/${f}`);
      if (s != null && /ENTRY_URL/.test(s)) where.push(f);
    }
  } catch { /* dir scan is best-effort; manager/BVS checks above stand */ }
  const stealthUses = stealthSrc == null ? 0 : (stealthSrc.match(/ENTRY_URL/g) || []).length;
  if (stealthSrc != null && stealthUses > 1) where.push(`IrctcBrowserStealthConfig.kt (${stealthUses} refs incl. declaration)`);
  check('bare-root: ENTRY_URL const is used (manager or BVS/ui-webview)',
    where.length > 0,
    where.length
      ? `ENTRY_URL referenced in: ${[...new Set(where)].join(', ')}`
      : 'ENTRY_URL not referenced in BookingWebViewManager.kt, BookingWebViewScreen.kt, any ui/webview .kt file, or beyond its declaration in IrctcBrowserStealthConfig.kt (searched literal ENTRY_URL)');

  check('bare-root: ENTRY_URL definition intact in IrctcBrowserStealthConfig.kt',
    stealthSrc != null && /const\s+val\s+ENTRY_URL\s*=\s*"https:\/\/www\.irctc\.co\.in\/nget\/train-search"/.test(stealthSrc),
    stealthSrc == null ? 'IrctcBrowserStealthConfig.kt missing/unreadable'
      : 'searched: const val ENTRY_URL = "https://www.irctc.co.in/nget/train-search"');

  // Informational only (not spec'd checks): remaining bare-root loads in
  // BVS / the IRCTC_PORTAL_URL alias, for the main agent's visibility.
  if (bvsSrc != null) {
    const bvsHits = bareRootLoads(bvsSrc);
    if (bvsHits.length) info(`BookingWebViewScreen.kt still has bare-root loadUrl at line(s) ${bvsHits.join(', ')} (manager-scoped check above does not cover BVS; includes any manual "portal root" button)`);
  }
  const engineSrc = readOrNull(`${webviewDir}/AutoFillEngine.kt`);
  if (engineSrc != null) {
    const em = engineSrc.match(/IRCTC_PORTAL_URL\s*=\s*"([^"]*)"/);
    if (em) info(`AutoFillEngine.IRCTC_PORTAL_URL = "${em[1]}"`);
  }
} else {
  check('bare-root: no loadUrl("https://www.irctc.co.in/nget/") literal in BookingWebViewManager.kt', false, 'manager source unavailable (see readable check)');
  check('bare-root: ENTRY_URL const is used (manager or BVS/ui-webview)', false, 'manager source unavailable (see readable check)');
  check('bare-root: ENTRY_URL definition intact in IrctcBrowserStealthConfig.kt', false, stealthSrc == null ? 'IrctcBrowserStealthConfig.kt missing/unreadable' : 'manager source unavailable (see readable check)');
}

// ---------- 2. No silent cookie wipe (master audit P0) ----------
if (managerSrc != null) {
  const policySrc = readOrNull(new URL(
    '../app/src/main/java/com/quickbooking/app/ui/webview/AutoRecoverPolicy.kt', import.meta.url));
  check('no-silent-wipe: AutoRecoverPolicy.shouldSilentRecover always false',
    policySrc != null && /shouldSilentRecover\([^)]*\)[^=]*=\s*false/.test(policySrc),
    policySrc == null
      ? 'AutoRecoverPolicy.kt unreadable (searched shouldSilentRecover(...) = false)'
      : 'searched AutoRecoverPolicy.kt for shouldSilentRecover(...) = false; ' +
        'silent recovery must never wipe cookies or auto-reload after login');
  check('no-silent-wipe: manager has no removeAllCookies(null) and no trySilentRecover()',
    !managerSrc.includes('removeAllCookies(null)') && !/fun\s+trySilentRecover\s*\(/.test(managerSrc),
    'searched BookingWebViewManager.kt for removeAllCookies(null) / fun trySilentRecover(');
  check('no-silent-wipe: manager logs SSL errors and renderer-gone (logging-only hooks)',
    managerSrc.includes('onReceivedSslError') && managerSrc.includes('onRenderProcessGone'),
    'searched BookingWebViewManager.kt for onReceivedSslError + onRenderProcessGone overrides');
} else {
  check('no-silent-wipe: AutoRecoverPolicy.shouldSilentRecover always false', false, 'manager source unavailable');
  check('no-silent-wipe: manager has no removeAllCookies(null) and no trySilentRecover()', false, 'manager source unavailable');
  check('no-silent-wipe: manager logs SSL errors and renderer-gone (logging-only hooks)', false, 'manager source unavailable');
}

// ---------- 3. Login inter-attempt pacing >= 2000ms ----------
if (autofillSrc != null) {
  const jsConsts = jsNumericConsts(autofillSrc);
  const ktConsts = kotlinNumericConsts(autofillSrc);
  const maps = [jsConsts, ktConsts];
  const handleLogin = jsFunctionRegion(autofillSrc, 'handleLogin');
  const gateCandidates = [];
  const namedCandidates = [];
  const sleepCandidates = [];
  const sleepAll = [];

  if (handleLogin) {
    const code = handleLogin.code;
    let m;
    // A. Timestamp gate on lastLoginAttempt* (either operand order).
    const gateRe1 = /lastLogin\w*\s*(?:>=|>|<=|<)\s*(\d[\d_]*|[A-Za-z_$][\w$]*)/g;
    while ((m = gateRe1.exec(code))) gateCandidates.push({ tok: m[1], via: `A gate "${m[0].replace(/\s+/g, ' ')}" in handleLogin` });
    const gateRe2 = /(\d[\d_]*|[A-Za-z_$][\w$]*)\s*(?:>=|>|<=|<)[^;\n]{0,60}lastLogin\w*/g;
    while ((m = gateRe2.exec(code))) gateCandidates.push({ tok: m[1], via: `A gate (reversed) "${m[0].replace(/\s+/g, ' ')}" in handleLogin` });
    // C. sleep/setTimeout values in handleLogin (diagnostics for all;
    //    qualifying = near attempt/lastLogin context, or no gate found).
    const sleepRe = /\bsleep\s*\(\s*(\d[\d_]*|[A-Za-z_$][\w$]*)\s*\)/g;
    while ((m = sleepRe.exec(code))) {
      const around = code.slice(Math.max(0, m.index - 200), m.index + 200);
      sleepAll.push({ tok: m[1], nearAttempt: /attempt|lastLogin/i.test(around), via: `sleep(${m[1]}) in handleLogin` });
    }
    const stRe = /\bsetTimeout\s*\([^,]+,\s*(\d[\d_]*|[A-Za-z_$][\w$]*)\s*\)/g;
    while ((m = stRe.exec(code))) {
      const around = code.slice(Math.max(0, m.index - 200), m.index + 200);
      sleepAll.push({ tok: m[1], nearAttempt: /attempt|lastLogin/i.test(around), via: `setTimeout(..., ${m[1]}) in handleLogin` });
    }
  }
  // B. LOGIN_* delay-ish named consts anywhere in AutoFillScript.
  {
    let m;
    const namedRe = /(?:var|const|let)\s+([A-Za-z_$][\w$]*(?:LOGIN|Login)[\w$]*(?:DELAY|INTERVAL|GAP|PACE|PACING|MIN|RETRY)[\w$]*)\s*=\s*(\d[\d_]*)/g;
    while ((m = namedRe.exec(autofillSrc))) namedCandidates.push({ tok: m[2], via: `B named const ${m[1]}=${m[2]}` });
    const namedRe2 = /(?:const\s+)?val\s+([A-Za-z0-9_]*(?:LOGIN)[A-Za-z0-9_]*(?:DELAY|INTERVAL|GAP|PACE|RETRY)[A-Za-z0-9_]*)\s*(?::\s*(?:Long|Int))?\s*=\s*(\d[\d_]*)/gi;
    while ((m = namedRe2.exec(autofillSrc))) namedCandidates.push({ tok: m[2], via: `B Kotlin const ${m[1]}=${m[2]}` });
  }
  for (const s of sleepAll) if (s.nearAttempt) sleepCandidates.push(s);

  const resolve = (c) => ({ ...c, value: resolveToken(c.tok, maps) });
  const gateR = gateCandidates.map(resolve);
  const namedR = namedCandidates.map(resolve);
  const sleepR = (sleepCandidates.length ? sleepCandidates : []).map(resolve);
  const primary = (gateR[0] || namedR[0] || sleepR[0] || null);
  const fmt = (arr) => arr.length ? arr.map((c) => `${c.via} -> ${c.value}ms`).join(' | ') : 'none';
  let detail;
  if (primary == null) {
    detail = `no inter-attempt pacing extractable; searched: A timestamp gate on lastLogin* in handleLogin (${handleLogin ? 'region found' : 'handleLogin region NOT found'}), B LOGIN_* delay consts in AutoFillScript, C sleep/setTimeout near attempt context in handleLogin; ` +
      `gate candidates: ${fmt(gateR)}; named: ${fmt(namedR)}; sleeps in handleLogin: ${sleepAll.map((s) => `${s.via} -> ${resolveToken(s.tok, maps)}ms${s.nearAttempt ? ' (near attempt)' : ''}`).join(' | ') || 'none'}`;
  } else {
    const pool = primary === gateR[0] ? gateR : (primary === namedR[0] ? namedR : sleepR);
    detail = `primary ${primary.via} = ${primary.value}ms; gate: ${fmt(gateR)}; named: ${fmt(namedR)}; qualifying sleeps: ${fmt(sleepR)}; all sleeps in handleLogin: ${sleepAll.map((s) => `${s.via} -> ${resolveToken(s.tok, maps)}ms`).join(' | ') || 'none'}`;
  }
  check('login inter-attempt pacing >= 2000ms', primary != null && primary.value != null && primary.value >= 2000, detail);
} else {
  check('login inter-attempt pacing >= 2000ms', false, 'AutoFillScript source unavailable (see readable check)');
}

// ---------- 4. Clock/burst anchors intact ----------
if (autofillSrc != null) {
  check('anchors: qbFindHeaderClockText present in AutoFillScript.kt',
    autofillSrc.includes('qbFindHeaderClockText'),
    autofillSrc.includes('qbFindHeaderClockText') ? 'anchor found' : 'searched literal qbFindHeaderClockText in AutoFillScript.kt');
  check('anchors: qbStartNotYetRetry present in AutoFillScript.kt',
    autofillSrc.includes('qbStartNotYetRetry'),
    autofillSrc.includes('qbStartNotYetRetry') ? 'anchor found' : 'searched literal qbStartNotYetRetry in AutoFillScript.kt');

  // Retry interval resolution (pattern reused from irctc-clock-node-test.mjs):
  // last setInterval( in qbStartNotYetRetry, then ", <literal>)" or a named
  // const resolved from its declaration line.
  const retryFn = jsFunctionRegion(autofillSrc, 'qbStartNotYetRetry');
  let retryValue = null, retryVia = null;
  if (!retryFn) {
    retryVia = 'qbStartNotYetRetry function region not found (searched: function qbStartNotYetRetry)';
  } else {
    const code = retryFn.code;
    const si = code.lastIndexOf('setInterval(');
    if (si < 0) {
      retryVia = `no setInterval( in qbStartNotYetRetry (len=${code.length})`;
    } else {
      const tail = code.slice(si, si + 4000);
      const num = tail.match(/,\s*(\d+)\s*\)/);
      const ident = num ? null : tail.match(/,\s*([A-Za-z_$][\w$]*)\s*\)/);
      if (num) { retryValue = +num[1]; retryVia = `literal ${num[1]}`; }
      else if (ident) {
        const decl = autofillSrc.split('\n').find((l) => new RegExp(`^\\s*(var|const|let)\\s+${ident[1]}\\s*=`).test(l));
        const v = decl ? decl.match(/=\s*(\d[\d_]*)/) : null;
        if (v) { retryValue = +v[1].replace(/_/g, ''); retryVia = `${ident[1]}=${v[1]}`; }
        else retryVia = `unresolved const ${ident[1]}`;
      } else {
        retryVia = `unparsed setInterval tail (len=${code.length})`;
      }
    }
  }
  check('anchors: not-yet-started retry interval == 350ms', retryValue === 350,
    `resolved ${retryValue} via ${retryVia}`);
} else {
  check('anchors: qbFindHeaderClockText present in AutoFillScript.kt', false, 'AutoFillScript source unavailable (see readable check)');
  check('anchors: qbStartNotYetRetry present in AutoFillScript.kt', false, 'AutoFillScript source unavailable (see readable check)');
  check('anchors: not-yet-started retry interval == 350ms', false, 'AutoFillScript source unavailable (see readable check)');
}

const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
process.exit(failed.length ? 1 : 0);
