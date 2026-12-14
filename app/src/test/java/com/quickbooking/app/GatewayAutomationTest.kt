package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.webview.AutoFillEngine
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import com.quickbooking.app.ui.webview.BookingStage
import com.quickbooking.app.ui.webview.BookingViewModel
import com.quickbooking.app.ui.webview.BookingWebViewManager
import com.quickbooking.app.ui.webview.PortalStage
import com.quickbooking.app.ui.webview.ReportSink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

private class GatewayCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * External payment-gateway handoff: the sensitive-route blocker must NOT pause
 * automation on gateway hosts (Paytm PG / WEB UPI, PhonePe, Razorpay, iPay,
 * ...) when manual payment fill is unchecked, and the gateway branches in
 * AutoFillScript must drive Pay Using UPI Apps -> Select a UPI APP etc.
 * Hosts/selectors mirror /sdcard/base.apk assets/web_extension/manifest.json
 * and the payments scripts.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GatewayAutomationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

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

    @Test
    fun gatewayHostsMatchReferenceManifestAndRejectSpoofs() {
        val gatewayUrls = listOf(
            "https://secure.paytmpayments.com/theia/processTransaction",
            "https://checkout.paytm.com/theia/processTransaction",
            "https://securegw.paytm.com/pg",
            "https://pg.irctcpayments.com/pg/payment",
            "https://www.irctcipay.com/pgui/jsp/pay",
            "https://checkout-hosted.razorpay.com/checkout",
            "https://api.razorpay.com/v1/standard_checkout",
            "https://api.payu.in/payment/payment_details",
            "https://mercury-t2.phonepe.com/transact/pg",
            "https://walletapi.mobikwik.com/pay",
            "https://merchant.sbi.bank.in/pay",
            "https://smartgateway.hdfc.bank.in/payment",
            "https://hdfcbankpayments.hdfc.bank.in/pay",
            "https://allpaypg.kotak.com/pay",
            "https://allpaypg.kotak.bank.in/pay",
            "https://amazonpay.amazon.in/pay",
            "https://www.amazon.in/ap/signin",
            "https://www4.ipg-online.com/connect",
            "https://user@secure.paytmpayments.com:8443/theia"
        )
        gatewayUrls.forEach { url ->
            assertTrue("expected gateway: $url", AutoFillEngine.isPaymentGatewayRoute(url))
        }

        // IRCTC internal pages are NOT external gateways (payment-selection path).
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://www.irctc.co.in/nget/payment/bkgPaymentOptions"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://www.irctc.co.in/nget/train-search"))
        // Spoofs / lookalikes must not match.
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://secure.paytmpayments.com.evil.example/theia"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://evil.example/secure.paytmpayments.com"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://notpaytm.example/pay"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://www.amazon.in.evil.example/ap/signin"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute(""))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute(null))
        // Backward-compatible sensitive check still flags gateway/payment pages.
        assertTrue(AutoFillEngine.isSensitiveRoute("https://secure.paytmpayments.com/theia"))
    }

    @Test
    fun externalPaymentSchemesCoverUpiAndIntentDeepLinks() {
        listOf(
            "upi://pay?pa=asha@okaxis&pn=Asha",
            "intent://pay#Intent;scheme=upi;end",
            "tez://upi/pay",
            "tezupi://pay",
            "phonepe://pay",
            "paytmmp://pay",
            "paytm://pay",
            "gpay://pay",
            "bhim://pay",
            "UPI://PAY"
        ).forEach { url ->
            assertTrue("expected external scheme: $url", BookingWebViewManager.isExternalPaymentSchemeUrl(url))
        }
        listOf(
            "https://secure.paytmpayments.com/theia",
            "http://example.com/pay",
            "about:blank",
            ""
        ).forEach { url ->
            assertFalse("must stay in WebView: $url", BookingWebViewManager.isExternalPaymentSchemeUrl(url))
        }
    }

    private suspend fun TestScope.loadedGatewayVm(fillManually: Boolean): BookingViewModel {
        val store = ProfileStore(InMemoryBlobStore(), GatewayCipher(), dispatcher)
        val profile = BookingProfile(
            name = "GatewayForm",
            journey = Journey(
                fromCode = "TNA", fromName = "THANE",
                toCode = "LNL", toName = "LONAVALA",
                date = Validation.formatDate(LocalDate.now().plusDays(2)),
                travelClass = "SL", quota = "GENERAL (GN)",
                trainNumber = "12123",
                username = "irctc_u", password = "pw",
                mobile = "9876543210",
                paymentMode = "Pay through Credit & Debit Cards / Net Banking / Wallets / Bharat QR / Pay on Delivery and Others",
                paymentMethod = "UPI_VPA"
            ),
            passengers = listOf(Passenger(name = "Asha Rao", age = 31)),
            payment = PaymentDetails(
                method = "UPI_VPA", fillManually = fillManually,
                upiMode = "Pay using UPI app", upiMethod = "PhonePe UPI",
                upiApp = "PhonePe", vpa = "asha@okaxis"
            )
        )
        val created = store.upsert(profile)!!
        val vm = BookingViewModel(created.id, store, ReportSink { })
        advanceUntilIdle()
        assertTrue(
            "profile must validate cleanly, got: ${vm.state.value.validationErrors}",
            vm.state.value.validationErrors.isEmpty()
        )
        return vm
    }

    @Test
    fun viewModelContinuesAutomationOnGatewayWhenManualFillUnchecked() = runTest(dispatcher) {
        val vm = loadedGatewayVm(fillManually = false)
        val paytm = "https://secure.paytmpayments.com/theia/processTransaction"

        vm.onPageStarted(paytm)
        var st = vm.state.value
        assertFalse("gateway page must not pause automation", st.isAutomationPaused)
        assertEquals(PortalStage.PAYMENT_SELECTION, st.portalStage)
        assertEquals(BookingStage.RUNNING, st.bookingStage)
        assertTrue(st.stageMessage.contains("gateway", ignoreCase = true))

        vm.onPageFinished(paytm)
        st = vm.state.value
        assertFalse("gateway finish must not trigger sensitive handoff", st.isAutomationPaused)
        assertFalse("must not show sensitive-route blocker", st.stageMessage.contains("Sensitive route detected"))
        val script = vm.scriptToInject.value
        assertNotNull("gateway script must be injected on Paytm PG", script)
        assertTrue("injected script must carry gateway automation", script!!.contains("ptm-upi"))
        assertTrue("injected script must carry Paytm Select-a-UPI-APP step", script.contains("Select a UPI APP"))
        assertTrue("injected script must carry payload", script.contains("asha@okaxis"))
    }

    @Test
    fun viewModelKeepsManualHandoffOnGatewayWhenManualFillChecked() = runTest(dispatcher) {
        val vm = loadedGatewayVm(fillManually = true)
        vm.onPageFinished("https://secure.paytmpayments.com/theia/processTransaction")
        val st = vm.state.value
        assertTrue("manual-fill gateway must pause", st.isAutomationPaused)
        assertEquals(PortalStage.MANUAL_HANDOFF, st.portalStage)
        assertEquals(BookingStage.SENSITIVE_HALT, st.bookingStage)
        assertNull("no script injection in manual mode", vm.scriptToInject.value)
    }

    @Test
    fun retryReinjectsScriptOnGatewayAfterUserPause() = runTest(dispatcher) {
        val vm = loadedGatewayVm(fillManually = false)
        val phonepe = "https://mercury-t2.phonepe.com/transact/pg"
        vm.onPageStarted(phonepe)
        vm.togglePause()
        assertTrue(vm.state.value.isAutomationPaused)
        vm.retryRequested()
        advanceUntilIdle()
        assertFalse(vm.state.value.isAutomationPaused)
        val script = vm.scriptToInject.value
        assertNotNull("retry on gateway must re-inject automation", script)
        assertTrue(script!!.contains("phonepe"))
    }

    @Test
    fun mockDomPaytmPhonepeRazorpayGatewayFlowsClickAndFillExactlyOnce() {
        val foundNode = findNodeBinary()
        Assume.assumeTrue("Node.js not available; MockDOM harness skipped (not a pass)", foundNode != null)
        val nodeBin = foundNode!!

        val sample = BookingPayloadBuilder.fromProfile(
            BookingProfile(passengers = listOf(Passenger(name = "Sample", age = 30)))
        )
        val sampleJson = BookingPayloadBuilder.toJson(sample)
        val template = AutoFillScript.build(sample).replace(sampleJson, "__PAYLOAD__")
        assertTrue("template placeholder missing", template.contains("var DATA = __PAYLOAD__;"))

        val templateFile = tempFolder.newFile("gateway_script_template.js")
        templateFile.writeText(template, Charsets.UTF_8)
        val harnessFile = tempFolder.newFile("gateway_parity_harness.js")
        harnessFile.writeText(GATEWAY_ENV_JS + "\n" + GATEWAY_HARNESS_JS, Charsets.UTF_8)

        val proc = ProcessBuilder(nodeBin.absolutePath, harnessFile.absolutePath, templateFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        assertTrue("Node gateway harness timed out:\n$output", proc.waitFor(90, TimeUnit.SECONDS))
        assertEquals("Node gateway harness failed:\n$output", 0, proc.exitValue())
        assertTrue(
            "Expected ALL_GATEWAY_HARNESS_CHECKS_PASS in output:\n$output",
            output.contains("ALL_GATEWAY_HARNESS_CHECKS_PASS")
        )
    }

    companion object {
        private val GATEWAY_ENV_JS = """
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
    const attrRx = /\[([a-zA-Z0-9_-]+)(?:(\*?=)\"([^\"]*)\")?\]/g; let am;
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

        private val GATEWAY_HARNESS_JS = """
const fs = require('fs');
const vm = require('vm');
const assert = require('assert');

const template = fs.readFileSync(process.argv[2], 'utf8');

async function flushMicrotasks() { for (let i = 0; i < 80; i++) await Promise.resolve(); }

function buildScript(payload) {
  return template.replace('var DATA = __PAYLOAD__;', 'var DATA = ' + JSON.stringify(payload) + ';');
}

function basePayload(overrides) {
  const p = {
    fromCode: 'NDLS', fromDisplay: 'NEW DELHI - NDLS',
    toCode: 'CNB', toDisplay: 'KANPUR CENTRAL - CNB',
    quotaCode: 'GN', travelClass: '3A',
    paymentMethod: 'BHIM/ UPI/ USSD', paymentMethodKey: 'UPI_VPA', paymentMethodLabel: 'BHIM/ UPI/ USSD',
    pymtChoiceKey: 'UPI_VPA', pymtAutofill: true, fareLimit: 0,
    delaySec: 'No delay', passengers: [{ name: 'Asha', age: 30 }],
    autofillOtp: false, upiMode: '', upiMethod: '', upiApp: '', vpa: '', qrPayment: false
  };
  return Object.assign(p, overrides || {});
}

async function boot(env, payload) {
  vm.runInNewContext(buildScript(payload), env.sandbox);
  await flushMicrotasks();
}

async function tick(env, times) {
  const n = times || 1;
  for (let i = 0; i < n; i++) { await env.intervals[0].fn(); await flushMicrotasks(); }
}

function diagEvents(env) { return env.events.filter(e => e.type === 'diag').map(e => JSON.parse(e.payload)); }
function attentionEvents(env) { return env.events.filter(e => e.type === 'attention').map(e => e.payload); }
function assertNoSecrets(env, secrets, label) {
  const blob = JSON.stringify(env.events);
  for (const secret of secrets) {
    if (secret) assert.strictEqual(blob.indexOf(secret), -1, label + ': sensitive value leaked into events: ' + secret);
  }
}

async function testPaytmAppFlow() {
  const env = createStrictMockEnv({ href: 'https://secure.paytmpayments.com/theia/processTransaction' });
  const { MockElement, body } = env;
  let optionClicks = 0, selectClicks = 0, cancelClicks = 0;
  const root = new MockElement('div', { id: 'ptm-upi' });
  const level1 = new MockElement('div', {});
  const option = new MockElement('div', {}, 'Pay Using UPI Apps');
  option._onClick = () => { optionClicks++; };
  level1.appendChild(option); root.appendChild(level1); body.appendChild(root);
  const cancel = new MockElement('button', { class: 'btn btn-primary' }, 'CANCEL');
  cancel._onClick = () => { cancelClicks++; };
  const selectBtn = new MockElement('button', { class: 'btn btn-primary' }, 'Select a UPI APP');
  selectBtn._onClick = () => { selectClicks++; };
  body.appendChild(cancel); body.appendChild(selectBtn);

  await boot(env, basePayload({ upiMode: 'Pay using UPI app', upiApp: 'PhonePe', vpa: 'paytmsecret@okhdfc' }));
  // Boot tick: step 1 only (mirrors reference polling across ticks).
  assert.strictEqual(optionClicks, 1, 'paytm app: option must be clicked on first tick');
  assert.strictEqual(selectClicks, 0, 'paytm app: Select a UPI APP must wait for next tick');
  assert.strictEqual(env.sandbox.__qbState.paytmUpiOptionClicked, true, 'paytm app: option flag');
  await tick(env, 1);
  assert.strictEqual(optionClicks, 1, 'paytm app: option clicked exactly once');
  assert.strictEqual(selectClicks, 1, 'paytm app: Select a UPI APP clicked exactly once');
  assert.strictEqual(cancelClicks, 0, 'paytm app: CANCEL must never be clicked');
  assert.strictEqual(env.sandbox.__qbState.paytmUpiAppClicked, true, 'paytm app: app flag');
  assert.strictEqual(env.sandbox.__qbState.gatewaySubmitted, true, 'paytm app: submitted flag');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'paytm app: must halt for UPI PIN');
  assert(diagEvents(env).some(d => d.s === 'PAYMENT' && d.d.indexOf('Paytm Pay Using UPI Apps selected') !== -1), 'paytm app: option diag');
  assert(diagEvents(env).some(d => d.s === 'PAYMENT' && d.d.indexOf('paytm Select a UPI APP clicked') !== -1), 'paytm app: select diag');
  assert(attentionEvents(env).some(t => t.indexOf('Opening your UPI app') !== -1), 'paytm app: attention');
  assertNoSecrets(env, ['paytmsecret@okhdfc'], 'paytm app');
  await tick(env, 1);
  assert.strictEqual(selectClicks, 1, 'paytm app: select must not be re-clicked');
  console.log('PASS: Paytm app flow clicks option then Select a UPI APP exactly once');
}

async function testPaytmUpiIdFlow() {
  const env = createStrictMockEnv({ href: 'https://secure.paytmpayments.com/theia/processTransaction' });
  const { MockElement, MockInput, body } = env;
  let idOptionClicks = 0, appOptionClicks = 0, radio1Clicks = 0, radio2Clicks = 0, payClicks = 0, cancelClicks = 0;
  const root = new MockElement('div', { id: 'ptm-upi' });
  const wrap1 = new MockElement('div', {});
  const appOpt = new MockElement('div', {}, 'Pay Using UPI Apps');
  appOpt._onClick = () => { appOptionClicks++; };
  wrap1.appendChild(appOpt);
  const wrap2 = new MockElement('div', {});
  const idOpt = new MockElement('div', {}, 'Pay Using UPI ID');
  idOpt._onClick = () => { idOptionClicks++; };
  wrap2.appendChild(idOpt);
  root.appendChild(wrap1); root.appendChild(wrap2); body.appendChild(root);

  const radioBox = new MockElement('div', {});
  const r1Wrap = new MockElement('div', {}, 'UPI App');
  const radio1 = new MockInput({ name: 'upiMode', type: 'radio', onClick: () => { radio1Clicks++; } });
  r1Wrap.appendChild(radio1);
  const r2Wrap = new MockElement('div', {}, 'UPI ID');
  const radio2 = new MockInput({ name: 'upiMode', type: 'radio', onClick: () => { radio2Clicks++; } });
  const vpaInput = new MockInput({ name: 'vpa', type: 'text' });
  r2Wrap.appendChild(radio2); r2Wrap.appendChild(vpaInput);
  radioBox.appendChild(r1Wrap); radioBox.appendChild(r2Wrap); body.appendChild(radioBox);

  const cancel = new MockElement('button', { class: 'btn btn-primary' }, 'CANCEL');
  cancel._onClick = () => { cancelClicks++; };
  const payBtn = new MockElement('button', { class: 'btn btn-primary' }, 'Pay');
  payBtn._onClick = () => { payClicks++; };
  body.appendChild(cancel); body.appendChild(payBtn);

  await boot(env, basePayload({ upiMode: 'Pay using UPI ID', vpa: 'idsecret@okhdfc' }));
  await tick(env, 2);
  assert.strictEqual(idOptionClicks, 1, 'paytm ID: UPI ID option clicked exactly once');
  assert.strictEqual(appOptionClicks, 0, 'paytm ID: app option must not be clicked');
  assert.strictEqual(radio1Clicks, 0, 'paytm ID: wrong radio must not be clicked');
  assert.strictEqual(radio2Clicks, 1, 'paytm ID: UPI ID radio clicked exactly once');
  assert.strictEqual(vpaInput.value, 'idsecret@okhdfc', 'paytm ID: VPA filled into sibling input');
  assert.strictEqual(payClicks, 1, 'paytm ID: pay clicked exactly once');
  assert.strictEqual(cancelClicks, 0, 'paytm ID: CANCEL must never be clicked');
  assert.strictEqual(env.sandbox.__qbState.gatewaySubmitted, true, 'paytm ID: submitted');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'paytm ID: must halt');
  assert(diagEvents(env).some(d => d.s === 'PAYMENT' && d.d.indexOf('paytm UPI ID submitted') !== -1), 'paytm ID: diag');
  assert(attentionEvents(env).some(t => t.indexOf('Complete payment in your UPI app') !== -1), 'paytm ID: attention');
  assertNoSecrets(env, ['idsecret@okhdfc'], 'paytm ID');
  console.log('PASS: Paytm UPI-ID flow fills VPA + clicks pay exactly once');
}

async function testPaytmQrHalts() {
  const env = createStrictMockEnv({ href: 'https://secure.paytmpayments.com/theia/processTransaction' });
  const { MockElement, body } = env;
  let optionClicks = 0;
  const root = new MockElement('div', { id: 'ptm-upi' });
  const level1 = new MockElement('div', {});
  const option = new MockElement('div', {}, 'Pay Using UPI Apps');
  option._onClick = () => { optionClicks++; };
  level1.appendChild(option); root.appendChild(level1); body.appendChild(root);
  await boot(env, basePayload({ qrPayment: true, upiMode: 'Pay using QR', vpa: 'qrsecret@okhdfc' }));
  // Bounded grace ticks, then one-shot back, then truthful halt.
  await tick(env, 3);
  assert.strictEqual(optionClicks, 0, 'paytm QR: must not click UPI option');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'paytm QR: must halt once no QR exists');
  // QR truth gate: without a QR DOM the halt must be truthful — the
  // "Scan the Bharat QR" wording is only allowed when a QR renders.
  assert.strictEqual(
    env.sandbox.__qbState.haltReason,
    'No QR rendered — complete payment manually',
    'paytm QR: truthful halt reason'
  );
  assert(!attentionEvents(env).some(t => t.indexOf('Bharat QR') !== -1), 'paytm QR: never Bharat QR wording without a QR');
  assert(attentionEvents(env).some(t => t.indexOf('No QR rendered') !== -1), 'paytm QR: truthful attention');
  assertNoSecrets(env, ['qrsecret@okhdfc'], 'paytm QR');
  console.log('PASS: Paytm QR halts truthfully (no Bharat QR wording without a QR)');
}

async function testPhonePeAppFlow() {
  const env = createStrictMockEnv({ href: 'https://mercury-t2.phonepe.com/pg/transact' });
  const { MockElement, body } = env;
  let decoyClicks = 0, rowClicks = 0, proceedClicks = 0;
  const list = new MockElement('ul', {});
  const liDecoy = new MockElement('li', {});
  const decoyDiv = new MockElement('div', {}, '');
  decoyDiv._onClick = () => { decoyClicks++; };
  const decoySpan = new MockElement('span', {}, 'Google Pay');
  decoyDiv.appendChild(decoySpan); liDecoy.appendChild(decoyDiv); list.appendChild(liDecoy);
  const li = new MockElement('li', {});
  const rowDiv = new MockElement('div', {}, '');
  rowDiv._onClick = () => { rowClicks++; };
  const span = new MockElement('span', {}, 'PhonePe');
  rowDiv.appendChild(span); li.appendChild(rowDiv); list.appendChild(li);
  body.appendChild(list);
  const proceed = new MockElement('button', { id: 'proceed-btn' }, 'PROCEED');
  proceed._onClick = () => { proceedClicks++; };
  body.appendChild(proceed);

  await boot(env, basePayload({ upiMode: 'Pay using UPI app', upiApp: 'PhonePe', vpa: 'ppsecret@okhdfc' }));
  assert.strictEqual(rowClicks, 1, 'phonepe app: app row clicked on first tick');
  assert.strictEqual(proceedClicks, 0, 'phonepe app: proceed must wait next tick');
  await tick(env, 1);
  assert.strictEqual(rowClicks, 1, 'phonepe app: row clicked exactly once');
  assert.strictEqual(decoyClicks, 0, 'phonepe app: decoy row must not be clicked');
  assert.strictEqual(proceedClicks, 1, 'phonepe app: proceed clicked exactly once');
  assert.strictEqual(env.sandbox.__qbState.phonepeAppClicked, true, 'phonepe app: flag');
  assert.strictEqual(env.sandbox.__qbState.gatewaySubmitted, true, 'phonepe app: submitted');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'phonepe app: must halt');
  assert(diagEvents(env).some(d => d.s === 'PAYMENT' && d.d.indexOf('phonepe proceed clicked') !== -1), 'phonepe app: diag');
  assertNoSecrets(env, ['ppsecret@okhdfc'], 'phonepe app');
  await tick(env, 1);
  assert.strictEqual(proceedClicks, 1, 'phonepe app: proceed not re-clicked');
  console.log('PASS: PhonePe app-row + proceed click exactly once');
}

async function testPhonePeCollectFlow() {
  const env = createStrictMockEnv({ href: 'https://mercury-t2.phonepe.com/pg/transact' });
  const { MockElement, MockInput, body } = env;
  let verifyClicks = 0, proceedClicks = 0;
  const input = new MockInput({ id: 'upi-collect-input' });
  const verify = new MockElement('button', { id: 'upi-collect-verify' }, 'VERIFY');
  verify._onClick = () => { verifyClicks++; };
  const verified = new MockElement('div', { id: 'upi-verified-name' }, '');
  const proceed = new MockElement('button', { id: 'proceed-btn' }, 'PROCEED');
  proceed._onClick = () => { proceedClicks++; };
  [input, verify, verified, proceed].forEach(el => body.appendChild(el));

  await boot(env, basePayload({ upiMode: 'Pay using UPI ID', vpa: 'collectsecret@okhdfc', upiApp: '' }));
  assert.strictEqual(input.value, 'collectsecret@okhdfc', 'phonepe collect: VPA filled');
  assert.strictEqual(verifyClicks, 0, 'phonepe collect: verify waits next tick');
  await tick(env, 1);
  assert.strictEqual(verifyClicks, 1, 'phonepe collect: verify clicked once');
  assert.strictEqual(proceedClicks, 0, 'phonepe collect: proceed waits for verified name');
  verified.innerText = 'Test User';
  await tick(env, 1);
  assert.strictEqual(proceedClicks, 1, 'phonepe collect: proceed clicked once after verification');
  assert.strictEqual(env.sandbox.__qbState.gatewaySubmitted, true, 'phonepe collect: submitted');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'phonepe collect: must halt');
  assertNoSecrets(env, ['collectsecret@okhdfc'], 'phonepe collect');
  console.log('PASS: PhonePe collect flow fills, verifies, proceeds exactly once');
}

async function testRazorpayRoleButton() {
  const env = createStrictMockEnv({ href: 'https://api.razorpay.com/v1/standard_checkout' });
  const { MockElement, body } = env;
  let decoyClicks = 0, tileClicks = 0, submitClicks = 0;
  const decoy = new MockElement('div', { role: 'button' }, 'Google Pay');
  decoy._onClick = () => { decoyClicks++; };
  const tile = new MockElement('div', { role: 'button' }, 'PhonePe');
  tile._onClick = () => { tileClicks++; };
  const submit = new MockElement('button', { id: 'upi-sbmt' }, 'PAY');
  submit._onClick = () => { submitClicks++; };
  [decoy, tile, submit].forEach(el => body.appendChild(el));
  await boot(env, basePayload({ upiMode: 'Pay using UPI app', upiApp: 'PhonePe', vpa: 'rzpsecret@okhdfc' }));
  await tick(env, 1);
  assert.strictEqual(tileClicks, 1, 'razorpay: div[role=button] app tile clicked exactly once');
  assert.strictEqual(decoyClicks, 0, 'razorpay: decoy tile must not be clicked');
  assert.strictEqual(submitClicks, 1, 'razorpay: generic submit clicked exactly once');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'razorpay: must halt after submit');
  assertNoSecrets(env, ['rzpsecret@okhdfc'], 'razorpay');
  console.log('PASS: Razorpay div[role=button] app selection works via generic gateway');
}

async function testPaytmCardFallthrough() {
  const env = createStrictMockEnv({ href: 'https://secure.paytmpayments.com/theia/processTransaction' });
  const { MockElement, MockInput, body } = env;
  let submitClicks = 0;
  const card = new MockInput({ id: 'card_no' });
  const submit = new MockElement('button', { id: 'submitBtn', type: 'submit' }, 'SUBMIT');
  submit._onClick = () => { submitClicks++; };
  body.appendChild(card); body.appendChild(submit);
  await boot(env, basePayload({
    paymentMethodKey: 'CREDIT_CARD', pymtChoiceKey: 'CREDIT_CARD',
    paymentMethodLabel: 'Payment Gateway / Credit Card / Debit Card', cardGateway: 'Credit Card',
    cardNumber: '4111111111111111', cardHolder: 'Test User', expMon: '01', expYr: '2026', cvv: '123',
    vpa: 'cardsecret@okhdfc', upiApp: 'PhonePe', autofillOtp: true
  }));
  await tick(env, 1);
  assert.strictEqual(card.value, '4111111111111111', 'paytm fallthrough: card number filled generically');
  assert.strictEqual(submitClicks, 1, 'paytm fallthrough: generic submit clicked once');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'paytm fallthrough: must halt');
  assert(diagEvents(env).some(d => d.d.indexOf('gateway submit clicked') !== -1), 'paytm fallthrough: generic diag');
  assertNoSecrets(env, ['4111111111111111', 'cardsecret@okhdfc'], 'paytm fallthrough');
  console.log('PASS: Paytm host without #ptm-upi falls through to generic card gateway');
}

async function testMobikwikWalletFlow() {
  const env = createStrictMockEnv({ href: 'https://walletapi.mobikwik.com/pay' });
  const { MockElement, MockInput, body } = env;
  let signinClicks = 0, cancelClicks = 0;
  const login = new MockInput({ id: 'logininput' });
  const signin = new MockElement('button', { id: 'signinFrm' }, 'LOGIN');
  signin._onClick = () => { signinClicks++; };
  const cancel = new MockElement('button', {}, 'CANCEL');
  cancel._onClick = () => { cancelClicks++; };
  [login, signin, cancel].forEach(el => body.appendChild(el));
  await boot(env, basePayload({
    paymentMethodKey: 'CASH_CARD', pymtChoiceKey: 'CASH_CARD',
    paymentMethodLabel: 'Wallets / Cash Card',
    eWallet: 'Mobikwik Wallet', walletUser: '9812345678', walletPass: ''
  }));
  assert.strictEqual(login.value, '9812345678', 'mobikwik: wallet mobile filled into #logininput');
  assert.strictEqual(signinClicks, 1, 'mobikwik: #signinFrm clicked exactly once');
  assert.strictEqual(cancelClicks, 0, 'mobikwik: CANCEL must never be clicked');
  assert.strictEqual(env.sandbox.__qbState.mobikwikLoginClicked, true, 'mobikwik: login flag');
  assert.strictEqual(env.sandbox.__qbState.gatewaySubmitted, true, 'mobikwik: submitted flag');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'mobikwik: must halt for OTP');
  assert(diagEvents(env).some(d => d.s === 'PAYMENT' && d.d.indexOf('mobikwik wallet login submitted') !== -1), 'mobikwik: diag');
  assertNoSecrets(env, ['9812345678'], 'mobikwik');
  await tick(env, 1);
  assert.strictEqual(signinClicks, 1, 'mobikwik: signin not re-clicked');
  console.log('PASS: Mobikwik wallet fills #logininput + clicks #signinFrm exactly once');
}

async function testAmazonPayWalletFlow() {
  const env = createStrictMockEnv({ href: 'https://www.amazon.in/ap/signin' });
  const { MockElement, MockInput, body } = env;
  let continueClicks = 0, signInClicks = 0, payClicks = 0, cancelClicks = 0;
  const email = new MockInput({ id: 'ap_email_login' });
  const cont = new MockElement('button', { id: 'continue' }, 'Continue');
  cont._onClick = () => { continueClicks++; };
  const password = new MockInput({ id: 'ap_password', type: 'password' });
  const signIn = new MockElement('button', { id: 'signInSubmit' }, 'Sign in');
  signIn._onClick = () => { signInClicks++; };
  const payBtn = new MockElement('button', { class: 'a-button a-button-primary pmts-button-input a-button-input' }, 'Pay now');
  payBtn._onClick = () => { payClicks++; };
  const cancel = new MockElement('button', {}, 'CANCEL');
  cancel._onClick = () => { cancelClicks++; };
  [email, cont, password, signIn, payBtn, cancel].forEach(el => body.appendChild(el));
  await boot(env, basePayload({
    paymentMethodKey: 'CASH_CARD', pymtChoiceKey: 'CASH_CARD',
    paymentMethodLabel: 'Wallets / Cash Card',
    eWallet: 'Amazon Pay Wallet', walletUser: 'walletuser@example.com', walletPass: 'amazonsecretpass'
  }));
  assert.strictEqual(email.value, 'walletuser@example.com', 'amazon: email filled on first tick');
  assert.strictEqual(continueClicks, 1, 'amazon: #continue clicked on first tick');
  assert.strictEqual(signInClicks, 0, 'amazon: password step must wait next tick');
  await tick(env, 1);
  assert.strictEqual(password.value, 'amazonsecretpass', 'amazon: password filled on second tick');
  assert.strictEqual(signInClicks, 1, 'amazon: #signInSubmit clicked on second tick');
  assert.strictEqual(payClicks, 0, 'amazon: pay button must wait next tick');
  await tick(env, 1);
  assert.strictEqual(payClicks, 1, 'amazon: pmts pay button clicked exactly once');
  assert.strictEqual(cancelClicks, 0, 'amazon: CANCEL must never be clicked');
  assert.strictEqual(env.sandbox.__qbState.amazonPayClicked, true, 'amazon: pay flag');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'amazon: must halt after pay');
  assertNoSecrets(env, ['walletuser@example.com', 'amazonsecretpass'], 'amazon');
  await tick(env, 1);
  assert.strictEqual(payClicks, 1, 'amazon: pay not re-clicked');
  console.log('PASS: Amazon Pay wallet email -> password -> pay clicks exactly once each');
}

async function testPaytmWalletGuardHalts() {
  const env = createStrictMockEnv({ href: 'https://secure.paytmpayments.com/theia/processTransaction' });
  const { MockElement, body } = env;
  let optionClicks = 0, selectClicks = 0;
  const root = new MockElement('div', { id: 'ptm-upi' });
  const level1 = new MockElement('div', {});
  const option = new MockElement('div', {}, 'Pay Using UPI Apps');
  option._onClick = () => { optionClicks++; };
  level1.appendChild(option); root.appendChild(level1); body.appendChild(root);
  const selectBtn = new MockElement('button', { class: 'btn btn-primary' }, 'Select a UPI APP');
  selectBtn._onClick = () => { selectClicks++; };
  body.appendChild(selectBtn);
  await boot(env, basePayload({
    paymentMethodKey: 'CASH_CARD', pymtChoiceKey: 'CASH_CARD',
    paymentMethodLabel: 'Wallets / Cash Card',
    eWallet: 'Paytm Wallet', walletUser: 'paytmwallet9', walletPass: 'paytmsecretpass'
  }));
  await tick(env, 1);
  assert.strictEqual(optionClicks, 0, 'paytm wallet guard: UPI option must not be clicked');
  assert.strictEqual(selectClicks, 0, 'paytm wallet guard: Select a UPI APP must not be clicked');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'paytm wallet guard: must halt for manual wallet completion');
  assert(attentionEvents(env).some(t => t.indexOf('Wallet payment on this gateway') !== -1), 'paytm wallet guard: attention');
  assertNoSecrets(env, ['paytmwallet9', 'paytmsecretpass'], 'paytm wallet guard');
  console.log('PASS: Paytm Wallet choice on UPI gateway halts manually without UPI clicks');
}

async function testWalletOptionsProviderSelection(providerText, eWalletValue, user, pass) {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const { MockElement, MockInput, body } = env;
  let subClicks = 0, payClicks = 0;
  const payRoot = new MockElement('app-payment-options');
  const cat = new MockElement('div', { class: 'bank-type' }, 'Wallets / Cash Card');
  const sub = new MockElement('span', { class: 'payment-option' }, providerText);
  sub._onClick = () => { subClicks++; };
  const userInput = new MockInput({ name: 'user', type: 'text' });
  const passInput = new MockInput({ type: 'password' });
  const payBtn = new MockElement('button', { class: 'mob-bot-btn search_btn' }, 'Pay & Book');
  payBtn._onClick = () => { payClicks++; };
  [cat, sub, userInput, passInput, payBtn].forEach(el => payRoot.appendChild(el));
  body.appendChild(payRoot);
  await boot(env, basePayload({
    paymentMethodKey: 'CASH_CARD', pymtChoiceKey: 'CASH_CARD',
    paymentMethodLabel: 'Wallets / Cash Card',
    eWallet: eWalletValue, walletUser: user, walletPass: pass
  }));
  await tick(env, 1);
  assert.strictEqual(subClicks, 1, providerText + ': provider tile clicked exactly once');
  assert.strictEqual(userInput.value, user, providerText + ': wallet username filled');
  assert.strictEqual(passInput.value, pass, providerText + ': wallet password filled');
  assert.strictEqual(payClicks, 1, providerText + ': Pay & Book clicked exactly once');
  assertNoSecrets(env, [user, pass], providerText);
  console.log('PASS: IRCTC options page selects provider tile + Pay & Book for ' + providerText);
}

async function testIrctcEwalletAutoConfirm() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const { MockElement, MockInput, body } = env;
  let subClicks = 0, confirmClicks = 0;
  const payRoot = new MockElement('app-payment-options');
  const cat = new MockElement('div', { class: 'bank-type' }, 'IRCTC eWallet');
  const sub = new MockElement('span', { class: 'payment-option' }, 'IRCTC eWallet');
  sub._onClick = () => { subClicks++; };
  const txnInput = new MockInput({ id: 'staticPassword', type: 'password' });
  const confirmBtn = new MockElement('button', { class: 'ewallet-action-button--primary' }, 'CONFIRM');
  confirmBtn._onClick = () => { confirmClicks++; };
  [cat, sub, txnInput, confirmBtn].forEach(el => payRoot.appendChild(el));
  body.appendChild(payRoot);
  await boot(env, basePayload({
    paymentMethodKey: 'E_WALLET', pymtChoiceKey: 'E_WALLET',
    paymentMethodLabel: 'IRCTC eWallet',
    staticPassword: 'txnsecret1', walletAutoConfirm: true
  }));
  await tick(env, 1);
  assert.strictEqual(subClicks, 1, 'irctc ewallet: provider tile clicked exactly once');
  assert.strictEqual(txnInput.value, 'txnsecret1', 'irctc ewallet: transaction password filled');
  assert.strictEqual(confirmClicks, 1, 'irctc ewallet: auto-confirm clicked exactly once');
  assertNoSecrets(env, ['txnsecret1'], 'irctc ewallet');
  console.log('PASS: IRCTC eWallet fills transaction password + auto-confirm exactly once');
}

async function testQrGatewayFlow() {
  const env = createStrictMockEnv({ href: 'https://pg.irctcpayments.com/pg/payment' });
  const { MockElement, body } = env;
  let tabClicks = 0;
  const tab = new MockElement('button', {}, 'UPI QR');
  tab._onClick = () => { tabClicks++; };
  body.appendChild(tab);
  await boot(env, basePayload({
    paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
    paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
    qrPayment: true, upiMode: 'Pay using QR'
  }));
  await tick(env, 1);
  assert.strictEqual(tabClicks, 1, 'QR gateway: UPI QR tab clicked once');
  assert.strictEqual(env.sandbox.__qbState.qrReadySent, undefined, 'QR gateway: not ready before QR renders');
  const canvas = new MockElement('canvas', { id: 'qr-code' });
  canvas.getBoundingClientRect = () => ({ width: 220, height: 220, top: 40, left: 40 });
  body.appendChild(canvas);
  await tick(env, 1);
  assert.strictEqual(tabClicks, 1, 'QR gateway: tab not re-clicked');
  assert.strictEqual(env.sandbox.__qbState.qrReadySent, true, 'QR gateway: ready latch set');
  assert(attentionEvents(env).some(t => t.indexOf('6/6 Scan QR to Pay') !== -1), 'QR gateway: scan-ready attention');
  assert(diagEvents(env).some(d => d.s === 'PAYMENT' && d.d.indexOf('QR code ready') !== -1), 'QR gateway: ready diag');
  assertNoSecrets(env, [], 'QR gateway');
  await tick(env, 1);
  assert.strictEqual(tabClicks, 1, 'QR gateway: tab still clicked exactly once');
  console.log('PASS: QR gateway clicks UPI QR tab, centers QR, signals Scan QR to Pay');
}

async function testPhonePeQrPromotion() {
  // Reference phonepe_upi_new.js QR path: QR timer label present ->
  // last .flex1 block is the scannable QR -> center + Scan QR signal.
  const env = createStrictMockEnv({ href: 'https://mercury-t2.phonepe.com/pg/transact' });
  const { MockElement, body } = env;
  const timer = new MockElement('div', { class: 'lighter dark2 width-fit-content' }, 'Pay within 10:00');
  body.appendChild(timer);
  const flex = new MockElement('div', { class: 'flex1' });
  const canvas = new MockElement('canvas', { id: 'qr-code' });
  canvas.getBoundingClientRect = () => ({ width: 220, height: 220, top: 40, left: 40 });
  flex.appendChild(canvas);
  body.appendChild(flex);
  await boot(env, basePayload({
    paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
    paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
    qrPayment: true, upiMode: 'Pay using QR'
  }));
  await tick(env, 2);
  assert.strictEqual(env.sandbox.__qbState.qrReadySent, true, 'phonepe QR: promoted QR signals ready');
  assert(attentionEvents(env).some(t => t.indexOf('6/6 Scan QR to Pay') !== -1), 'phonepe QR: scan-to-pay attention');
  console.log('PASS: PhonePe PG QR promotion (flex1) signals Scan QR to Pay');
}

(async function main() {
  await testPaytmAppFlow();
  await testPaytmUpiIdFlow();
  await testPaytmQrHalts();
  await testQrGatewayFlow();
  await testPhonePeQrPromotion();
  await testPhonePeAppFlow();
  await testPhonePeCollectFlow();
  await testRazorpayRoleButton();
  await testPaytmCardFallthrough();
  await testMobikwikWalletFlow();
  await testAmazonPayWalletFlow();
  await testPaytmWalletGuardHalts();
  await testWalletOptionsProviderSelection('Amazon Pay Wallet', 'Amazon Pay Wallet', 'amazonuser9', 'amazonpass9');
  await testWalletOptionsProviderSelection('Paytm Wallet', 'Paytm Wallet', 'paytmuser9', 'paytmpass9');
  await testIrctcEwalletAutoConfirm();
  console.log('ALL_GATEWAY_HARNESS_CHECKS_PASS');
})().catch(err => { console.error(err); process.exit(1); });
        """.trimIndent()
    }
}
