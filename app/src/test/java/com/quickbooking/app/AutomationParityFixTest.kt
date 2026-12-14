package com.quickbooking.app

import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import org.junit.Assert.assertEquals
import org.junit.Assume
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Parity fixes vs the reference extension (decoded login.js / irctc_new.js):
 * review-CAPTCHA autofill-continue gating, infant prenext[2] add fallback,
 * UPI_VPA -> MULTIPLE_GATEWAY payment-category fallback, session-expired
 * re-login latch, and #additionalMobileNumber mobile selector.
 */
class AutomationParityFixTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun findNodeBinary(): File? {
        val explicit = File("/data/user/0/ai.antigem/files/usr/bin/node")
        if (explicit.exists() && explicit.canExecute()) return explicit
        for (dir in System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)) {
            if (dir.isBlank()) continue
            val candidate = File(dir, "node")
            if (candidate.exists() && candidate.canExecute()) return candidate
        }
        return null
    }

    private fun sampleScript(): String {
        val sample = BookingPayloadBuilder.fromProfile(
            BookingProfile(passengers = listOf(Passenger(name = "Sample", age = 30)))
        )
        return AutoFillScript.build(sample)
    }

    @Test
    fun scriptCarriesParityFixAnchorsAndPreservesGuardrails() {
        val js = sampleScript()

        // New parity behaviours
        assertTrue("prenext infant fallback", js.contains("'.prenext'"))
        assertTrue("prenext[2] infant add", js.contains("prenextEls[2]"))
        assertTrue("session re-login latch", js.contains("loginDialogWasAbsent"))
        assertTrue("review captcha submitted latch", js.contains("reviewCaptchaSubmittedVal"))
        assertTrue(
            "review autofill-continue diag",
            js.contains("Review Journey CAPTCHA filled")
        )
        assertTrue(
            "UPI -> Multiple gateway candidate fallback",
            js.contains("'choice': 'MULTIPLE_GATEWAY'")
        )
        assertTrue("eticket mobile selector", js.contains("#additionalMobileNumber"))

        // Guardrails preserved exactly
        assertTrue("45s stall threshold kept", js.contains(">= 45000"))
        assertTrue("900ms tick kept", js.contains("setInterval(function() { runTick(); }, 900)"))
        assertTrue("Step Retry kept", js.contains("__qbStepRetry"))

        // ES2018-only JS string rules
        assertFalse("no optional chaining", js.contains("?."))
        assertFalse("no nullish coalescing", js.contains("??"))
        assertFalse("no replaceAll", js.contains(".replaceAll("))
        assertFalse("no unescaped Kotlin template", js.contains("\${'$'}"))
    }

    @Test
    fun nodeMockDomCoversParityFixBehaviors() {
        val foundNode = findNodeBinary()
        Assume.assumeTrue("Node.js not available; MockDOM harness skipped (not a pass)", foundNode != null)
        val nodeBin = foundNode!!

        val sample = BookingPayloadBuilder.fromProfile(
            BookingProfile(passengers = listOf(Passenger(name = "Sample", age = 30)))
        )
        val sampleJson = BookingPayloadBuilder.toJson(sample)
        val template = AutoFillScript.build(sample).replace(sampleJson, "__PAYLOAD__")
        assertTrue("template placeholder missing", template.contains("var DATA = __PAYLOAD__;"))

        val templateFile = tempFolder.newFile("parity_fix_template.js")
        templateFile.writeText(template, Charsets.UTF_8)
        val harnessFile = tempFolder.newFile("parity_fix_harness.js")
        harnessFile.writeText(PARITY_FIX_ENV_JS + "\n" + PARITY_FIX_HARNESS_JS, Charsets.UTF_8)

        val proc = ProcessBuilder(nodeBin.absolutePath, harnessFile.absolutePath, templateFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        assertTrue("Node parity-fix harness timed out:\n$output", proc.waitFor(90, TimeUnit.SECONDS))
        assertEquals("Node parity-fix harness failed:\n$output", 0, proc.exitValue())
        assertTrue(
            "Expected ALL_PARITY_FIX_CHECKS_PASS in output:\n$output",
            output.contains("ALL_PARITY_FIX_CHECKS_PASS")
        )
    }

    companion object {
        // Verbatim minimal browser environment used by the IRCTC automation script.
        private val PARITY_FIX_ENV_JS = """
function createStrictMockEnv(overrides) {
  let activeEl = null;
  const events = [];
  const winListeners = {};
  const consoleErrors = [];
  let intervals = [];
  let intervalIdSeq = 1;

  class ClassList {
    constructor(el) { this.el = el; }
    _arr() { return String(this.el.className || '').trim().split(/\s+/).filter(Boolean); }
    contains(c) { return this._arr().indexOf(c) !== -1; }
    add() { const s = new Set(this._arr()); for (let i = 0; i < arguments.length; i++) s.add(arguments[i]); this.el.className = Array.from(s).join(' '); }
    remove() { const drop = new Set(Array.prototype.slice.call(arguments)); this.el.className = this._arr().filter(c => !drop.has(c)).join(' '); }
  }

  class MockElement {
    constructor(tag, attrs, text) {
      attrs = attrs || {}; text = text || '';
      this.tagName = tag.toUpperCase();
      this.attributes = {};
      this.children = [];
      this.parentNode = null;
      this.style = {};
      this.className = attrs.class || '';
      this.id = attrs.id || '';
      this.disabled = !!attrs.disabled;
      this.checked = !!attrs.checked;
      this.type = attrs.type || '';
      this.name = attrs.name || '';
      this.options = attrs.options || null;
      this.selectedIndex = attrs.selectedIndex || 0;
      this._text = text;
      this._listeners = {};
      this._onClick = attrs.onClick || null;
      this._value = attrs.value || '';
      for (const k of Object.keys(attrs)) {
        if (['class','id','disabled','checked','type','name','options','selectedIndex','onClick','value'].indexOf(k) === -1) {
          this.attributes[k.toLowerCase()] = String(attrs[k]);
        }
      }
      this.classList = new ClassList(this);
    }
    get parentElement() { return this.parentNode; }
    get textContent() { return this._text + this.children.map(c => c.textContent).join(' '); }
    set textContent(v) { this._text = String(v); }
    get innerText() { return this.textContent; }
    set innerText(v) { this._text = String(v); }
    getAttribute(k) {
      const lk = k.toLowerCase();
      if (lk === 'class') return this.className;
      if (lk === 'id') return this.id;
      if (lk === 'name') return this.name ? this.name : null;
      if (lk === 'type') return this.type ? this.type : null;
      if (lk === 'disabled') return this.disabled ? '' : null;
      return this.attributes[lk] !== undefined ? this.attributes[lk] : null;
    }
    hasAttribute(k) { return this.getAttribute(k) !== null; }
    setAttribute(k, v) { const lk = k.toLowerCase(); if (lk === 'class') this.className = String(v); else if (lk === 'id') this.id = String(v); else this.attributes[lk] = String(v); }
    appendChild(c) { c.parentNode = this; this.children.push(c); return c; }
    removeChild(c) { const idx = this.children.indexOf(c); if (idx >= 0) this.children.splice(idx, 1); c.parentNode = null; }
    addEventListener(t, fn) { (this._listeners[t] = this._listeners[t] || []).push(fn); }
    dispatchEvent(ev) { const list = this._listeners[ev.type] || []; list.forEach(fn => fn(ev)); return true; }
    click() { if (this._onClick) this._onClick(this); this.dispatchEvent({ type: 'click', target: this }); }
    focus() { activeEl = this; }
    scrollIntoView() {}
    getBoundingClientRect() { return { width: 100, height: 30, top: 10, left: 10 }; }
    closest(sel) { let cur = this; while (cur && cur.tagName) { if (matchesAny(cur, sel)) return cur; cur = cur.parentNode; } return null; }
    querySelectorAll(sel) { const out = []; walk(this, el => { if (el !== this && matchesAny(el, sel)) out.push(el); }); return out; }
    querySelector(sel) { return this.querySelectorAll(sel)[0] || null; }
    getElementsByName(name) { const out = []; walk(this, el => { if (el.name === name) out.push(el); }); return out; }
  }
  class MockInput extends MockElement { constructor(attrs, text) { super('input', attrs, text); } }
  class MockTextArea extends MockElement { constructor(attrs, text) { super('textarea', attrs, text); } }
  class MockSelect extends MockElement { constructor(attrs, text) { super('select', attrs, text); } }
  Object.defineProperty(MockInput.prototype, 'value', { configurable: true, get() { return this._value; }, set(v) { this._value = String(v); } });
  Object.defineProperty(MockTextArea.prototype, 'value', { configurable: true, get() { return this._value; }, set(v) { this._value = String(v); } });
  Object.defineProperty(MockSelect.prototype, 'value', { configurable: true, get() { return this._value; }, set(v) { this._value = String(v); } });

  function walk(node, fn) { for (const c of node.children) { fn(c); walk(c, fn); } }
  function matchesSimple(el, part) {
    let p = part.trim(); if (!p) return false;
    const notParts = []; p = p.replace(/:not\(([^)]+)\)/g, (_, inner) => { notParts.push(inner); return ''; });
    for (const np of notParts) { if (matchesSimple(el, np)) return false; }
    const tagM = p.match(/^([a-zA-Z0-9_-]+)/); if (tagM && el.tagName !== tagM[1].toUpperCase()) return false;
    const idM = p.match(/#([a-zA-Z0-9_-]+)/g); if (idM) { for (const idTok of idM) { if (el.id !== idTok.slice(1)) return false; } }
    const clsM = p.replace(/\[[^\]]*\]/g, '').match(/\.([a-zA-Z0-9_-]+)/g);
    if (clsM) { for (const cTok of clsM) { if (!el.classList.contains(cTok.slice(1))) return false; } }
    const attrRx = /\[([a-zA-Z0-9_-]+)(?:(\*?=)"([^"]*)")?\]/g; let am;
    while ((am = attrRx.exec(p)) !== null) {
      const k = am[1].toLowerCase(); const op = am[2]; const val = am[3]; const actual = el.getAttribute(k);
      if (actual === null) return false;
      if (op === '=' && actual.toLowerCase() !== val.toLowerCase()) return false;
      if (op === '*=' && actual.toLowerCase().indexOf(val.toLowerCase()) === -1) return false;
    }
    return true;
  }
  function matchesSingleSelector(el, sel) {
    const tokens = sel.trim().split(/\s+/);
    if (tokens.length === 1) return matchesSimple(el, tokens[0]);
    if (tokens.indexOf('>') !== -1) { const parts = sel.split('>').map(s => s.trim()); return matchesSimple(el, parts[parts.length - 1]) && el.parentNode && matchesSingleSelector(el.parentNode, parts.slice(0, -1).join('>')); }
    if (!matchesSimple(el, tokens[tokens.length - 1])) return false;
    let cur = el.parentNode; const prefix = tokens.slice(0, -1).join(' ');
    while (cur && cur.tagName) { if (matchesSingleSelector(cur, prefix)) return true; cur = cur.parentNode; }
    return false;
  }
  function matchesAny(el, sel) { return sel.split(',').some(s => matchesSingleSelector(el, s)); }

  const root = new MockElement('html');
  const body = new MockElement('body');
  root.appendChild(body);
  const doc = {
    body, documentElement: root,
    location: { href: (overrides && overrides.href) || 'https://www.irctc.co.in/nget/booking/train-list' },
    get activeElement() { return activeEl || body; },
    createElement(tag) { if (tag === 'input') return new MockInput(); if (tag === 'textarea') return new MockTextArea(); if (tag === 'select') return new MockSelect(); return new MockElement(tag); },
    getElementById(id) { let found = null; walk(root, el => { if (!found && el.id === id) found = el; }); return found; },
    querySelectorAll(sel) { return root.querySelectorAll(sel); },
    querySelector(sel) { return root.querySelector(sel); },
    getElementsByName(name) { return root.getElementsByName(name); }
  };

  const RealDate = Date;
  const fixedNowMs = new RealDate('2026-12-07T06:30:00.000Z').getTime();
  function MockDate(v) { if (!(this instanceof MockDate)) return new RealDate(v === undefined ? fixedNowMs : v).toString(); return new RealDate(v === undefined ? fixedNowMs : v); }
  MockDate.now = () => fixedNowMs; MockDate.UTC = RealDate.UTC; MockDate.parse = RealDate.parse; MockDate.prototype = RealDate.prototype;

  const sandbox = {
    document: doc,
    HTMLInputElement: MockInput, HTMLTextAreaElement: MockTextArea, HTMLSelectElement: MockSelect,
    Event: function(type) { this.type = type; },
    KeyboardEvent: function(type, init) { this.type = type; Object.assign(this, init || {}); },
    MouseEvent: function(type, init) { this.type = type; Object.assign(this, init || {}); },
    QbBridge: { post: (type, payload) => events.push({ via: 'post', type, payload }) },
    getComputedStyle: (el) => ({ display: el.style.display || 'block', visibility: el.style.visibility || 'visible', opacity: el.style.opacity || '1' }),
    setTimeout: (fn) => { fn(); return 1; }, clearTimeout: () => {},
    setInterval: (fn, ms) => { const id = intervalIdSeq++; intervals.push({ id, fn, ms }); return id; },
    clearInterval: (id) => { intervals = intervals.filter(x => x.id !== id); },
    addEventListener: (t, fn) => { (winListeners[t] = winListeners[t] || []).push(fn); },
    dispatchWindowEvent: (t, ev) => { (winListeners[t] || []).forEach(fn => fn(ev)); },
    Date: MockDate, Math, RegExp, Set, Array, Object, String, Number, Boolean, Promise, parseInt, parseFloat, isNaN,
    console: { log: () => {}, warn: () => {}, error: (...args) => { consoleErrors.push(args.join(' ')); } }
  };
  sandbox.window = sandbox; sandbox.location = doc.location;
  return { sandbox, doc, body, events, intervals, winListeners, consoleErrors, MockElement, MockInput, MockTextArea, MockSelect };
}
        """.trimIndent()

        private val PARITY_FIX_HARNESS_JS = """
const fs = require('fs');
const vm = require('vm');
const assert = require('assert');

const template = fs.readFileSync(process.argv[2], 'utf8');

async function flushMicrotasks() {
  for (let i = 0; i < 80; i++) await Promise.resolve();
}

function buildScript(payload) {
  return template.replace('var DATA = __PAYLOAD__;', 'var DATA = ' + JSON.stringify(payload) + ';');
}

function basePayload(overrides) {
  const p = {
    fromCode: 'NDLS', toCode: 'CNB', quotaCode: 'GN', travelClass: '3A', trainNumber: '12302',
    passengers: [{ name: 'Asha Rao', age: 30, genderLabel: 'Female', genderCode: 'F', berthCode: 'LB', berthLabel: 'LOWER', mealCode: 'V', mealLabel: 'Veg', nationality: 'India', optBerth: true, bedRoll: false }],
    children: [],
    paymentModeCode: 0, autofillCaptchas: false, mobile: '9876543210',
    username: 'demo_user', password: 'demo_pass',
    paymentMethodKey: 'UPI_VPA', paymentMethodLabel: 'BHIM/ UPI/ USSD', pymtChoiceKey: 'UPI_VPA', paymentMethod: 'BHIM/ UPI/ USSD',
    pymtAutofill: true, fareLimit: 0, delaySec: 'No delay', autofillOtp: false,
    upiMode: '', upiMethod: '', upiApp: '', vpa: '', qrPayment: false, cardGateway: '', cardSegment: ''
  };
  return Object.assign(p, overrides || {});
}

async function boot(env, payload) {
  const res = vm.runInNewContext(buildScript(payload), env.sandbox);
  await flushMicrotasks();
  return res;
}

async function tick(env, times) {
  const entry = env.intervals.find(x => x.ms === 900) || env.intervals[0];
  assert(entry && typeof entry.fn === 'function', '900ms tick must be registered');
  const n = times || 1;
  for (let i = 0; i < n; i++) { await entry.fn(); await flushMicrotasks(); }
}

function diagEvents(env) {
  return env.events.filter(e => e.type === 'diag').map(e => JSON.parse(e.payload));
}

function makeReviewPage(env) {
  const { body, MockElement, MockInput } = env;
  const rev = new MockElement('app-review-booking');
  const capDiv = new MockElement('div', { class: 'captcha_div' });
  const cap = new MockInput({ id: 'captcha', formcontrolname: 'captcha' });
  capDiv.appendChild(cap);
  rev.appendChild(capDiv);
  const counts = { cont: 0 };
  const cont = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  cont._onClick = () => { counts.cont++; };
  rev.appendChild(cont);
  body.appendChild(rev);
  return { cap, counts };
}

async function testReviewAutofillContinues() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/reviewbooking' });
  const { cap, counts } = makeReviewPage(env);
  await boot(env, basePayload({ autofillCaptchas: true }));
  assert.strictEqual(env.sandbox.__qbState.halted, false, 'autofill review must not halt on empty CAPTCHA');
  assert.strictEqual(counts.cont, 0, 'Continue must wait for CAPTCHA value');
  assert.strictEqual(env.doc.activeElement, cap, 'review CAPTCHA must be focused');
  cap.value = 'AB12';
  await tick(env, 1);
  assert.strictEqual(counts.cont, 0, 'Continue must wait for stable CAPTCHA value');
  env.sandbox.__qbState.reviewCaptchaStableSinceMs = env.sandbox.Date.now() - 1000;
  await tick(env, 1);
  assert.strictEqual(counts.cont, 1, 'autofill review must click Continue once CAPTCHA is stable');
  assert.strictEqual(env.sandbox.__qbState.halted, false, 'autofill review must not halt after submit');
  assert(diagEvents(env).some(d => d.s === 'REVIEW' && d.d.indexOf('CAPTCHA filled') !== -1), 'expected review autofill diag');
  await tick(env, 1);
  assert.strictEqual(counts.cont, 1, 'review Continue must not be re-clicked for same CAPTCHA');
  console.log('PASS: review CAPTCHA autofill continues without halt');
}

async function testReviewManualHalts() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/reviewbooking' });
  const { counts } = makeReviewPage(env);
  await boot(env, basePayload({ autofillCaptchas: false }));
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'manual review CAPTCHA must halt (existing behavior)');
  assert.strictEqual(counts.cont, 0, 'manual review must not auto-click Continue');
  console.log('PASS: manual review CAPTCHA still halts');
}

function makePassengerRoot(env) {
  const { MockElement, MockInput, MockSelect } = env;
  const passRoot = new MockElement('app-passenger-input');
  const row = new MockElement('app-passenger');
  row.appendChild(new MockInput({ formcontrolname: 'passengerName' }));
  row.appendChild(new MockInput({ formcontrolname: 'passengerAge' }));
  row.appendChild(new MockSelect({ formcontrolname: 'passengerGender', options: [{ text: 'Male', value: 'M' }, { text: 'Female', value: 'F' }] }));
  passRoot.appendChild(row);
  return { passRoot, row };
}

async function testInfantPrenextFallbackCreatesRow() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
  const { body, MockElement, MockInput, MockSelect } = env;
  const { passRoot } = makePassengerRoot(env);
  let prenextClicks = 0;
  let infName = null, infAge = null, infGen = null;
  for (let i = 0; i < 3; i++) {
    const pre = new MockElement('div', { class: 'prenext' }, '');
    if (i === 2) {
      pre._onClick = () => {
        prenextClicks++;
        const inf = new MockElement('app-infant');
        infName = new MockInput({ name: 'infant-name' });
        infAge = new MockSelect({ formcontrolname: 'age', options: [{ text: '2', value: '2' }] });
        infGen = new MockSelect({ formcontrolname: 'gender', options: [{ text: 'Male', value: 'M' }] });
        inf.appendChild(infName); inf.appendChild(infAge); inf.appendChild(infGen);
        passRoot.appendChild(inf);
      };
    }
    passRoot.appendChild(pre);
  }
  const counts = { cont: 0 };
  const cont = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  cont._onClick = () => { counts.cont++; };
  passRoot.appendChild(cont);
  body.appendChild(passRoot);

  await boot(env, basePayload({ children: [{ name: 'Aarav', age: 2, genderLabel: 'Male', genderCode: 'M' }] }));
  assert.strictEqual(prenextClicks, 1, 'prenext[2] must be clicked to add the infant row');
  assert.strictEqual(counts.cont, 0, 'Continue must wait for the infant row');
  await tick(env, 1);
  assert(infName && infName.value === 'Aarav', 'infant name must be filled after row creation');
  assert.strictEqual(infAge.value, '2', 'infant age must be filled');
  assert.strictEqual(infGen.value, 'M', 'infant gender must be filled');
  console.log('PASS: infant prenext[2] fallback creates and fills the row');
}

async function testInfantMissingBlocksContinue() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
  const { body, MockElement } = env;
  const { passRoot } = makePassengerRoot(env);
  let prenextClicks = 0;
  for (let i = 0; i < 3; i++) {
    const pre = new MockElement('div', { class: 'prenext' }, '');
    if (i === 2) pre._onClick = () => { prenextClicks++; };
    passRoot.appendChild(pre);
  }
  const counts = { cont: 0 };
  const cont = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  cont._onClick = () => { counts.cont++; };
  passRoot.appendChild(cont);
  body.appendChild(passRoot);

  await boot(env, basePayload({ children: [{ name: 'Aarav', age: 2, genderLabel: 'Male', genderCode: 'M' }] }));
  await tick(env, 2);
  assert.strictEqual(prenextClicks, 1, 'prenext fallback must be rate-limited to one click');
  assert.strictEqual(counts.cont, 0, 'Continue must never click while the infant row is missing');
  console.log('PASS: missing infant row blocks Continue');
}

async function testPaymentCategoryFallback() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const { body, MockElement } = env;
  const root = new MockElement('app-payment-options');
  const counts = { multi: 0, paytm: 0, pay: 0 };
  const multi = new MockElement('div', { class: 'bank-type' }, 'Multiple Payment Service');
  multi._onClick = () => { counts.multi++; multi.classList.add('bank-type-active'); };
  root.appendChild(multi);
  const paytm = new MockElement('span', { class: 'payment-option' }, 'Paytm');
  paytm._onClick = () => { counts.paytm++; };
  root.appendChild(paytm);
  const pay = new MockElement('button', { class: 'mob-bot-btn search_btn' }, 'Pay & Book');
  pay._onClick = () => { counts.pay++; };
  root.appendChild(pay);
  body.appendChild(root);

  await boot(env, basePayload({ upiMethod: 'PhonePe UPI', upiApp: 'PhonePe' }));
  await tick(env, 1);
  assert.strictEqual(counts.multi, 1, 'Multiple Payment Service tile must be selected when BHIM tile is absent');
  assert.strictEqual(counts.paytm, 1, 'Paytm gateway tile must be selected as UPI fallback');
  assert.strictEqual(counts.pay, 1, 'Pay & Book must be clicked exactly once');
  await tick(env, 1);
  assert.strictEqual(counts.pay, 1, 'Pay & Book must not be re-clicked');
  console.log('PASS: UPI_VPA -> MULTIPLE_GATEWAY category fallback');
}

async function testSessionReloginLatch() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
  const { body, MockElement, MockInput } = env;
  const { passRoot } = makePassengerRoot(env);
  passRoot.appendChild(new MockInput({ id: 'mobileNumber', formcontrolname: 'mobileNumber' }));
  const counts = { cont: 0, sign: 0 };
  const cont = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  cont._onClick = () => { counts.cont++; };
  passRoot.appendChild(cont);
  body.appendChild(passRoot);

  const dlg = new MockElement('app-login');
  const user = new MockInput({ formcontrolname: 'userid' });
  const pass = new MockInput({ formcontrolname: 'password' });
  const signBtn = new MockElement('button', { type: 'submit' }, 'SIGN IN');
  signBtn._onClick = () => { counts.sign++; };
  dlg.appendChild(user); dlg.appendChild(pass); dlg.appendChild(signBtn);
  body.appendChild(dlg);

  await boot(env, basePayload({}));
  assert.strictEqual(user.value, 'demo_user', 're-login must refill username');
  assert.strictEqual(pass.value, 'demo_pass', 're-login must refill password');
  assert.strictEqual(counts.sign, 1, 'first SIGN IN must be clicked once');
  assert.strictEqual(counts.cont, 0, 'passenger Continue must not click behind the login dialog');

  // Simulate ticks where the dialog was absent (logged-in period), then it returns.
  env.sandbox.__qbState.loginDialogWasAbsent = true;
  counts.sign = 0;
  await tick(env, 1);
  assert.strictEqual(counts.sign, 1, 'session-expired re-login must re-click SIGN IN (latch re-armed)');
  assert.strictEqual(counts.cont, 0, 'passenger Continue must still not click');
  await tick(env, 1);
  assert.strictEqual(counts.sign, 1, 're-login SIGN IN must not repeat every tick');
  console.log('PASS: session-expired re-login re-arms sign-in latch');
}

async function testAdditionalMobileNumber() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
  const { body, MockInput } = env;
  const { passRoot } = makePassengerRoot(env);
  const addMob = new MockInput({ id: 'additionalMobileNumber' });
  passRoot.appendChild(addMob);
  body.appendChild(passRoot);
  await boot(env, basePayload({ mobile: '9123456789' }));
  assert.strictEqual(addMob.value, '9123456789', 'additionalMobileNumber must be filled when mobileNumber is absent');
  console.log('PASS: #additionalMobileNumber selector fills mobile');
}

(async function main() {
  await testReviewAutofillContinues();
  await testReviewManualHalts();
  await testInfantPrenextFallbackCreatesRow();
  await testInfantMissingBlocksContinue();
  await testPaymentCategoryFallback();
  await testSessionReloginLatch();
  await testAdditionalMobileNumber();
  console.log('ALL_PARITY_FIX_CHECKS_PASS');
})().catch(err => {
  console.error(err);
  process.exit(1);
});
        """.trimIndent()
    }
}
