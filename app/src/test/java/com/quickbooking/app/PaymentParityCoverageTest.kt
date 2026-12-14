package com.quickbooking.app

import com.google.gson.Gson
import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

private class PlainPaymentCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * 1:1 payment parity with the IRCTC booking extension bundled in /sdcard/base.apk
 * (assets/web_extension/login.js paymentChoiceMap).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PaymentParityCoverageTest {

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

    private val expectedLabels = linkedMapOf(
        "IRCTC_IPAY" to "IRCTC iPay (Credit Card/Debit Card/UPI)",
        "UPI_VPA" to "BHIM/ UPI/ USSD",
        "DEBIT_CARD" to "Debit Card with PIN",
        "NETBANKING" to "Netbanking",
        "CASH_CARD" to "Wallets / Cash Card",
        "E_WALLET" to "IRCTC eWallet",
        "CREDIT_CARD" to "Payment Gateway / Credit Card / Debit Card",
        "MULTIPLE_GATEWAY" to "Multiple Payment Service",
        "SCAN_AND_PAY" to "Bharat QR / Scan & Pay",
        "COD" to "Pay-On-Delivery/Pay later"
    )

    private fun profileFor(
        method: String,
        payment: PaymentDetails = PaymentDetails(method = method),
        passengerMode: String = BookingOptions.PASSENGER_PAYMENT_MODES[0]
    ): BookingProfile = BookingProfile(
        name = "Pay-$method",
        journey = Journey(
            fromCode = "TNA",
            fromName = "THANE",
            toCode = "LNL",
            toName = "LONAVALA",
            date = "15-12-2026",
            travelClass = "SL",
            quota = "GENERAL (GN)",
            trainNumber = "12123",
            paymentMode = passengerMode,
            paymentMethod = method
        ),
        passengers = listOf(Passenger(name = "Asha Rao", age = 31)),
        payment = payment
    )

    @Test
    fun catalogMatchesReferencePaymentChoiceMapExactly() {
        assertEquals(expectedLabels.keys.toList(), BookingOptions.PAYMENT_METHODS)
        expectedLabels.forEach { (key, label) ->
            assertEquals("label for $key", label, BookingOptions.paymentMethodLabel(key))
            assertEquals("pymt key for $key", key, BookingOptions.pymtChoiceKey(key))
            assertEquals("normalizes $key", key, BookingOptions.normalizePaymentMethod(key))
        }

        val legacy = mapOf(
            "IRCTC iPay" to "IRCTC_IPAY",
            "IRCTC iPay (Credit Card/Debit Card/UPI)" to "IRCTC_IPAY",
            "UPI" to "UPI_VPA",
            "BHIM_UPI" to "UPI_VPA",
            "BHIM/ UPI/ USSD" to "UPI_VPA",
            "BHIM/UPI/USSD" to "UPI_VPA",
            "Net Banking" to "NETBANKING",
            "Internet Banking" to "NETBANKING",
            "NET_BANKING" to "NETBANKING",
            "Wallets / Cash Card" to "CASH_CARD",
            "Wallet" to "CASH_CARD",
            "WALLET" to "CASH_CARD",
            "IRCTC eWallet" to "E_WALLET",
            "Card" to "CREDIT_CARD",
            "PAYMENT_GATEWAY" to "CREDIT_CARD",
            "Bharat QR / Scan & Pay" to "SCAN_AND_PAY",
            "Pay-On-Delivery/Pay later" to "COD"
        )
        legacy.forEach { (value, expected) ->
            assertEquals("legacy '$value'", expected, BookingOptions.normalizePaymentMethod(value))
        }
        assertEquals("blank defaults to UPI", "UPI_VPA", BookingOptions.normalizePaymentMethod(""))
        assertEquals("unknown defaults to UPI", "UPI_VPA", BookingOptions.normalizePaymentMethod("nonsense"))

        // New forms start on the reference default instead of a removed legacy value.
        assertEquals("UPI_VPA", PaymentDetails().method)
        assertEquals("UPI_VPA", Journey().paymentMethod)
    }

    @Test
    fun fieldRequirementHelpersMatchReferenceSemantics() {
        assertTrue(BookingOptions.requiresCardFields("IRCTC_IPAY"))
        assertTrue(BookingOptions.requiresCardFields("DEBIT_CARD"))
        assertTrue(BookingOptions.requiresCardFields("CREDIT_CARD"))
        assertTrue(BookingOptions.requiresCardFields("MULTIPLE_GATEWAY"))
        assertFalse(BookingOptions.requiresCardFields("UPI_VPA"))
        assertFalse(BookingOptions.requiresCardFields("CASH_CARD"))

        assertTrue(BookingOptions.requiresUpiFields("IRCTC_IPAY"))
        assertTrue(BookingOptions.requiresUpiFields("UPI_VPA"))
        assertTrue(BookingOptions.requiresUpiFields("MULTIPLE_GATEWAY"))
        assertTrue(BookingOptions.requiresUpiFields("SCAN_AND_PAY"))
        assertFalse(BookingOptions.requiresUpiFields("DEBIT_CARD"))

        assertTrue(BookingOptions.requiresBankFields("NETBANKING"))
        assertTrue(BookingOptions.requiresBankFields("CREDIT_CARD"))
        assertTrue(BookingOptions.requiresBankFields("MULTIPLE_GATEWAY"))
        assertFalse(BookingOptions.requiresBankFields("UPI_VPA"))

        assertTrue(BookingOptions.requiresWalletFields("CASH_CARD"))
        assertFalse(BookingOptions.requiresWalletFields("E_WALLET"))
        assertFalse(BookingOptions.requiresWalletFields("COD"))

        assertTrue(BookingOptions.isQrPayment("SCAN_AND_PAY", ""))
        assertTrue(BookingOptions.isQrPayment("UPI_VPA", "Pay using QR"))
        assertFalse(BookingOptions.isQrPayment("UPI_VPA", "Pay using UPI app"))
        assertFalse(BookingOptions.isQrPayment("UPI_VPA", "Pay using UPI ID"))
    }

    @Test
    fun payloadCarriesCanonicalKeyAndLabelForAllTenChoices() {
        expectedLabels.forEach { (key, label) ->
            val payload = BookingPayloadBuilder.fromProfile(profileFor(key))
            assertEquals("pymtChoiceKey $key", key, payload.pymtChoiceKey)
            assertEquals("paymentMethodKey $key", key, payload.paymentMethodKey)
            assertEquals("paymentMethodLabel $key", label, payload.paymentMethodLabel)
            assertEquals("paymentMethod $key", label, payload.paymentMethod)
        }
    }

    @Test
    fun payloadBuildsPassengerModeAndFallsBackToJourneyMethod() {
        val upi = BookingPayloadBuilder.fromProfile(
            profileFor("UPI_VPA", passengerMode = BookingOptions.PASSENGER_PAYMENT_MODES[1])
        )
        assertEquals(1, upi.paymentModeCode)
        assertEquals(BookingOptions.PASSENGER_PAYMENT_MODES[1], upi.paymentModeLabel)

        val blankPayment = BookingPayloadBuilder.fromProfile(
            profileFor("Net Banking", payment = PaymentDetails(method = ""))
        )
        assertEquals("NETBANKING", blankPayment.pymtChoiceKey)
        assertEquals("NETBANKING", blankPayment.paymentMethodKey)

        val qr = BookingPayloadBuilder.fromProfile(
            profileFor("UPI_VPA", payment = PaymentDetails(method = "UPI_VPA", upiMode = "Pay using QR"))
        )
        assertTrue(qr.qrPayment)

        val scan = BookingPayloadBuilder.fromProfile(profileFor("SCAN_AND_PAY"))
        assertTrue(scan.qrPayment)
    }

    @Test
    fun payloadCarriesEveryReferencePaymentField() {
        val payment = PaymentDetails(
            method = "CREDIT_CARD",
            fillManually = false,
            autofillOtp = true,
            bank = "HDFC Bank",
            cardSegment = "Razorpay",
            cardGateway = "Razorpay",
            cardNumber = "4111111111111111",
            nameOnCard = "Asha Rao",
            expiryMonth = "12",
            expiryYear = "2030",
            cvv = "123",
            cardPin = "4321",
            upiMode = "Pay using UPI ID",
            upiMethod = "PhonePe UPI",
            upiApp = "PhonePe",
            vpa = "asha@okhdfcbank",
            autofillUpi = true,
            upiPin = "1234",
            qrPayment = false,
            bankingType = "Corporate",
            corporateId = "CORP9",
            netBankingUsername = "netuser",
            netBankingPassword = "netpass",
            eWallet = "Mobikwik Wallet",
            walletUsername = "wuser",
            walletPassword = "wpass",
            autofillCaptchaPassword = true,
            staticPassword = "staticpw",
            delaySec = "00:45"
        )
        val payload = BookingPayloadBuilder.fromProfile(profileFor("CREDIT_CARD", payment))

        assertEquals("4111111111111111", payload.cardNumber)
        assertEquals("Asha Rao", payload.cardHolder)
        assertEquals("12", payload.expMon)
        assertEquals("2030", payload.expYr)
        assertEquals("123", payload.cvv)
        assertEquals("4321", payload.cardPin)
        assertEquals("Razorpay", payload.cardGateway)
        assertEquals("Razorpay", payload.cardSegment)
        assertEquals("asha@okhdfcbank", payload.vpa)
        assertEquals("1234", payload.upiPin)
        assertEquals("HDFC Bank", payload.bankChoice)
        assertEquals("PhonePe", payload.upiApp)
        assertEquals("CORP9", payload.corporateId)
        assertEquals("netuser", payload.netBankingUser)
        assertEquals("netpass", payload.netBankingPass)
        assertEquals("Mobikwik Wallet", payload.eWallet)
        assertEquals("wuser", payload.walletUser)
        assertEquals("wpass", payload.walletPass)
        assertEquals("staticpw", payload.staticPassword)
        assertEquals("00:45", payload.delaySec)
        assertTrue(payload.autofillUpi)
        assertTrue(payload.autofillOtp)
        assertTrue(payload.autofillCaptchaPassword)
        assertTrue(payload.pymtAutofill)

        val json = BookingPayloadBuilder.toJson(payload)
        listOf(
            "paymentMethodKey", "paymentMethodLabel", "cardNumber", "cardHolder", "expMon", "expYr",
            "cvv", "cardPin", "cardGateway", "netBankingUser", "netBankingPass", "walletUser",
            "walletPass", "staticPassword", "upiPin", "autofillUpi", "qrPayment"
        ).forEach { field ->
            assertTrue("JSON missing $field", json.contains("\"$field\""))
        }
    }

    @Test
    fun paymentDetailsSurviveJsonRoundTripWithNewFields() {
        val payment = PaymentDetails(
            method = "CASH_CARD",
            cardPin = "9876",
            cardGateway = "HDFC Bank Debit Card",
            qrPayment = true,
            eWallet = "Paytm Wallet",
            walletUsername = "walletuser",
            walletPassword = "walletpass",
            staticPassword = "staticsecret",
            upiPin = "1357",
            autofillUpi = true
        )
        val gson = Gson()
        val restored = gson.fromJson(gson.toJson(payment), PaymentDetails::class.java)
        assertEquals(payment, restored)
    }

    @Test
    fun viewModelPaymentSettersPersistCanonicalValues() = runTest(dispatcher) {
        val blob = InMemoryBlobStore()
        val cipher = PlainPaymentCipher()
        val store = ProfileStore(blob, cipher, dispatcher)
        val ids = IrctcIdStore(blob, cipher, dispatcher)
        val vm = FormEditorViewModel("new", "PAY_FORM", store, ids)
        advanceUntilIdle()

        vm.setPaymentMethod("UPI_VPA")
        advanceUntilIdle()
        assertEquals("UPI_VPA", vm.state.value.profile.payment.method)
        assertEquals("UPI_VPA", vm.state.value.profile.journey.paymentMethod)
        assertEquals(
            BookingOptions.PASSENGER_PAYMENT_MODES[1],
            vm.state.value.profile.journey.paymentMode
        )

        vm.setPaymentMethod("CASH_CARD")
        advanceUntilIdle()
        assertEquals("CASH_CARD", vm.state.value.profile.payment.method)
        assertEquals(
            BookingOptions.PASSENGER_PAYMENT_MODES[0],
            vm.state.value.profile.journey.paymentMode
        )

        vm.setCardGateway("HDFC Bank Debit Card")
        vm.setCardPin("12ab34cd5678")
        vm.setCardNumber("4111 1111 1111 1111")
        vm.setQrPayment(true)
        vm.setEWallet("Paytm Wallet")
        vm.setWalletUsername("wuser")
        vm.setWalletPassword("wpass")
        vm.setStaticPassword("staticpw")
        vm.setUpiPin("1234")
        vm.setAutofillUpi(true)
        advanceUntilIdle()

        val pay = vm.state.value.profile.payment
        assertEquals("HDFC Bank Debit Card", pay.cardGateway)
        assertEquals("HDFC Bank Debit Card", pay.cardSegment)
        assertEquals("123456", pay.cardPin)
        assertEquals("4111111111111111", pay.cardNumber)
        assertTrue(pay.qrPayment)
        assertEquals("Paytm Wallet", pay.eWallet)
        assertEquals("wuser", pay.walletUsername)
        assertEquals("wpass", pay.walletPassword)
        assertEquals("staticpw", pay.staticPassword)
        assertEquals("1234", pay.upiPin)
        assertTrue(pay.autofillUpi)

        vm.save()
        advanceUntilIdle()
        val saved = store.get(vm.state.value.profile.id)
        assertEquals(pay, saved?.payment)
    }

    @Test
    fun mockDomPaymentSelectionAndGatewayCoverAllTenChoices() {
        val foundNode = findNodeBinary()
        Assume.assumeTrue("Node.js not available; MockDOM harness skipped (not a pass)", foundNode != null)
        val nodeBin = foundNode!!

        val sample = BookingPayloadBuilder.fromProfile(
            BookingProfile(passengers = listOf(Passenger(name = "Sample", age = 30)))
        )
        val sampleJson = BookingPayloadBuilder.toJson(sample)
        val template = AutoFillScript.build(sample).replace(sampleJson, "__PAYLOAD__")
        assertTrue("Template placeholder was not injected", template.contains("var DATA = __PAYLOAD__;"))

        val templateFile = tempFolder.newFile("payment_script_template.js")
        templateFile.writeText(template, Charsets.UTF_8)
        val harnessFile = tempFolder.newFile("payment_parity_harness.js")
        harnessFile.writeText(PAYMENT_HARNESS_ENV_JS + "\n" + PAYMENT_HARNESS_JS, Charsets.UTF_8)

        val proc = ProcessBuilder(nodeBin.absolutePath, harnessFile.absolutePath, templateFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        assertTrue("Node payment harness timed out:\n$output", proc.waitFor(90, TimeUnit.SECONDS))
        assertEquals("Node payment harness failed:\n$output", 0, proc.exitValue())
        assertTrue(
            "Expected ALL_PAYMENT_PARITY_CHECKS_PASS in output:\n$output",
            output.contains("ALL_PAYMENT_PARITY_CHECKS_PASS")
        )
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

    companion object {
        // Verbatim minimal browser environment used by the IRCTC automation script.
        private val PAYMENT_HARNESS_ENV_JS = """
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

        private val PAYMENT_HARNESS_JS = """
const fs = require('fs');
const vm = require('vm');
const assert = require('assert');

const template = fs.readFileSync(process.argv[2], 'utf8');

async function flushMicrotasks() {
  for (let i = 0; i < 80; i++) await Promise.resolve();
}

function buildScript(payload) {
  const json = JSON.stringify(payload);
  return template.replace('var DATA = __PAYLOAD__;', 'var DATA = ' + json + ';');
}

function basePayload(overrides) {
  const p = {
    fromCode: 'NDLS', fromDisplay: 'NEW DELHI - NDLS',
    toCode: 'CNB', toDisplay: 'KANPUR CENTRAL - CNB',
    quotaCode: 'GN', travelClass: '3A',
    paymentMethod: 'BHIM/ UPI/ USSD', paymentMethodKey: 'UPI_VPA', paymentMethodLabel: 'BHIM/ UPI/ USSD',
    pymtChoiceKey: 'UPI_VPA', pymtAutofill: true, fareLimit: 0,
    delaySec: 'No delay', passengers: [{ name: 'Asha', age: 30 }],
    autofillOtp: false
  };
  return Object.assign(p, overrides || {});
}

async function boot(env, payload) {
  const res = vm.runInNewContext(buildScript(payload), env.sandbox);
  await flushMicrotasks();
  return res;
}

async function tick(env, times) {
  const n = times || 1;
  for (let i = 0; i < n; i++) {
    await env.intervals[0].fn();
    await flushMicrotasks();
  }
}

function diagEvents(env) {
  return env.events.filter(e => e.type === 'diag').map(e => JSON.parse(e.payload));
}

function attentionEvents(env) {
  return env.events.filter(e => e.type === 'attention').map(e => e.payload);
}

function makePaymentPage(env, categoryLabel, opts) {
  opts = opts || {};
  const body = env.body, MockElement = env.MockElement;
  const root = new MockElement('app-payment-options');
  const counts = { category: 0, sub: 0, wallet: 0, bank: 0, upiApp: 0, pay: 0, decoy: 0, paytm: 0 };
  const decoys = opts.decoys || [];
  for (const d of decoys) {
    const decoy = new MockElement('div', { class: 'bank-type' }, d);
    decoy._onClick = () => { counts.decoy++; decoy.classList.add('bank-type-active'); };
    root.appendChild(decoy);
  }
  const cat = new MockElement('div', { class: 'bank-type' }, categoryLabel);
  cat._onClick = () => { counts.category++; cat.classList.add('bank-type-active'); };
  root.appendChild(cat);

  if (opts.upiMethod) {
    const m = new MockElement('li', {}, opts.upiMethod);
    m._onClick = () => { counts.sub++; };
    const list = new MockElement('ul', { class: 'bank-list' });
    list.appendChild(m);
    root.appendChild(list);
  }
  if (opts.paytmOnly) {
    const m = new MockElement('li', {}, 'Paytm UPI');
    m._onClick = () => { counts.sub++; counts.paytm++; };
    const list = new MockElement('ul', { class: 'bank-list' });
    list.appendChild(m);
    root.appendChild(list);
  }
  if (opts.bank) {
    const b = new MockElement('li', {}, opts.bank);
    b._onClick = () => { counts.bank++; };
    const list = new MockElement('ul', { class: 'bank-list' });
    list.appendChild(b);
    root.appendChild(list);
  }
  if (opts.wallet) {
    const w = new MockElement('span', { class: 'payment-option' }, opts.wallet);
    w._onClick = () => { counts.wallet++; };
    root.appendChild(w);
  }
  if (opts.ewalletTile) {
    const w = new MockElement('span', { class: 'payment-option' }, 'IRCTC eWallet');
    w._onClick = () => { counts.wallet++; };
    root.appendChild(w);
  }
  if (opts.upiApp) {
    const a = new MockElement('div', { class: 'upi-app' }, opts.upiApp);
    a._onClick = () => { counts.upiApp++; };
    root.appendChild(a);
  }
  const pay = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Pay & Book');
  pay._onClick = () => { counts.pay++; };
  root.appendChild(pay);

  body.appendChild(root);
  return counts;
}

const CASES = [
  { key: 'IRCTC_IPAY', label: 'IRCTC iPay (Credit Card/Debit Card/UPI)' },
  { key: 'UPI_VPA', label: 'BHIM/ UPI/ USSD', upiMethod: 'PhonePe UPI', upiApp: 'PhonePe' },
  { key: 'DEBIT_CARD', label: 'Debit Card with PIN', decoys: ['Credit Card'] },
  { key: 'NETBANKING', label: 'Netbanking', bank: 'State Bank of India', bankChoice: 'State Bank of India', bankingType: 'Corporate', corporateId: 'CORP123' },
  { key: 'CASH_CARD', label: 'Wallets / Cash Card', wallet: 'Mobikwik Wallet', eWallet: 'Mobikwik Wallet' },
  { key: 'E_WALLET', label: 'IRCTC eWallet', ewalletTile: true, staticPassword: 'ewallet-secret' },
  { key: 'CREDIT_CARD', label: 'Payment Gateway / Credit Card / Debit Card', decoys: ['Debit Card with PIN'] },
  { key: 'MULTIPLE_GATEWAY', label: 'Multiple Payment Service' },
  // QR gate: Bharat QR tile selected, then Pay & Book opens the gateway
  // where the scannable QR renders (no early halt on the methods page).
  { key: 'SCAN_AND_PAY', label: 'Bharat QR / Scan & Pay' },
  { key: 'COD', label: 'Pay-On-Delivery/Pay later' }
];

async function testAllCategories() {
  for (const c of CASES) {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, c.label, c);
    let corporateInput = null;
    if (c.corporateId) {
      corporateInput = new env.MockInput({ formcontrolname: 'corporateId' });
      env.body.appendChild(corporateInput);
    }
    await boot(env, basePayload({
      paymentMethodKey: c.key, paymentMethodLabel: c.label, pymtChoiceKey: c.key, paymentMethod: c.label,
      upiMode: c.key === 'UPI_VPA' ? 'Pay using UPI app' : '',
      upiMethod: c.upiMethod || '', upiApp: c.upiApp || '',
      bankChoice: c.bankChoice || '', bankingType: c.bankingType || '', corporateId: c.corporateId || '',
      eWallet: c.eWallet || '', staticPassword: c.staticPassword || '', cardGateway: ''
    }));
    await tick(env);
    if (c.key === 'SCAN_AND_PAY') {
      // Bounded QR inner-row wait (<=6 ticks): this mock page exposes no
      // inner sub-rows and no provider list, so Continue fires once the
      // wait expires — still exactly one Pay & Book click.
      await tick(env, 7);
    }
    assert.strictEqual(counts.category, 1, c.key + ': expected exactly one category click');
    assert.strictEqual(counts.decoy, 0, c.key + ': decoy category must never be clicked');
    if (c.upiMethod) assert(counts.sub >= 1, c.key + ': expected UPI method tile click');
    if (c.upiApp) assert.strictEqual(counts.upiApp, 1, c.key + ': expected one .upi-app click');
    if (c.bank) assert.strictEqual(counts.bank, 1, c.key + ': expected bank tile click');
    if (c.wallet) assert.strictEqual(counts.wallet, 1, c.key + ': expected wallet tile click');
    if (c.ewalletTile) assert.strictEqual(counts.wallet, 1, c.key + ': expected eWallet sub tile click');
    if (c.expectNoPay) {
      assert.strictEqual(counts.pay, 0, c.key + ': must halt before Pay & Book');
      assert.strictEqual(env.sandbox.__qbState.halted, true, c.key + ': must halt');
      assert(attentionEvents(env).some(t => t.indexOf('Bharat QR') !== -1 || t.indexOf('Scan') !== -1), c.key + ': expected scan attention');
    } else {
      assert.strictEqual(counts.pay, 1, c.key + ': expected exactly one Pay & Book click');
      assert(attentionEvents(env).length >= 1, c.key + ': expected an attention event');
    }
    if (c.corporateId) {
      assert.strictEqual(corporateInput.value, c.corporateId, c.key + ': corporate ID must be filled');
    }
    await tick(env);
    assert.strictEqual(counts.category, 1, c.key + ': category must not be re-clicked');
    if (!c.expectNoPay) assert.strictEqual(counts.pay, 1, c.key + ': Pay must not be re-clicked');
  }
  console.log('PASS: all 10 payment categories map to the right tile and click once');
}

async function testLegacyKeys() {
  const legacy = [
    { key: 'BHIM_UPI', label: 'UPI' },
    { key: 'NET_BANKING', label: 'Net Banking' },
    { key: 'WALLET', label: 'Wallets / Cash Card' },
    { key: 'PAYMENT_GATEWAY', label: 'Card' }
  ];
  const expectedLabel = {
    'BHIM_UPI': 'BHIM/ UPI/ USSD',
    'NET_BANKING': 'Netbanking',
    'WALLET': 'Wallets / Cash Card',
    'PAYMENT_GATEWAY': 'Payment Gateway / Credit Card / Debit Card'
  };
  for (const l of legacy) {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, expectedLabel[l.key], {});
    await boot(env, basePayload({ paymentMethodKey: l.key, pymtChoiceKey: l.key, paymentMethodLabel: '' }));
    await tick(env);
    assert.strictEqual(counts.category, 1, 'legacy ' + l.key + ': expected category click');
    assert.strictEqual(counts.pay, 1, 'legacy ' + l.key + ': expected Pay & Book click');
  }
  console.log('PASS: legacy payment keys normalize inside the automation script');
}

async function testUpiModeVariants() {
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', { paytmOnly: true });
    await boot(env, basePayload({
      paymentMethodKey: 'UPI_VPA', pymtChoiceKey: 'UPI_VPA', paymentMethodLabel: 'BHIM/ UPI/ USSD',
      upiMode: 'Pay using UPI app', upiMethod: 'PhonePe UPI', upiApp: 'PhonePe'
    }));
    await tick(env);
    assert.strictEqual(counts.paytm, 1, 'PhonePe UPI absent: expected Paytm UPI fallback');
    assert(diagEvents(env).some(d => d.d.indexOf('Paytm UPI fallback') !== -1), 'expected fallback diag');
    console.log('PASS: PhonePe UPI -> Paytm UPI fallback');
  }
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', {});
    const vpaInput = new env.MockInput({ id: 'vpaCheck' });
    env.body.appendChild(vpaInput);
    await boot(env, basePayload({
      paymentMethodKey: 'UPI_VPA', pymtChoiceKey: 'UPI_VPA', paymentMethodLabel: 'BHIM/ UPI/ USSD',
      upiMode: 'Pay using UPI ID', vpa: 'demo@okhdfcbank'
    }));
    await tick(env);
    assert.strictEqual(vpaInput.value, 'demo@okhdfcbank', 'UPI ID mode must fill #vpaCheck');
    assert.strictEqual(counts.pay, 1, 'UPI ID mode must click Pay & Book');
    console.log('PASS: UPI ID mode fills VPA');
  }
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', {});
    await boot(env, basePayload({
      paymentMethodKey: 'UPI_VPA', pymtChoiceKey: 'UPI_VPA', paymentMethodLabel: 'BHIM/ UPI/ USSD',
      upiMode: 'Pay using QR', qrPayment: true
    }));
    await tick(env);
    assert.strictEqual(counts.pay, 1, 'QR mode must click Pay & Book to open the gateway QR');
    assert.strictEqual(counts.category, 1, 'QR mode: category clicked once');
    assert(diagEvents(env).some(d => d.d.indexOf('UPI QR mode') !== -1), 'QR mode: gateway diag');
    console.log('PASS: QR mode opens gateway via Pay & Book');
  }
}

async function testQrGateSelection() {
  // Dry-run OFF: SCAN_AND_PAY selects IRCTC iPay, then clicks Pay & Book.
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'Bharat QR / Scan & Pay', {
      decoys: ['IRCTC iPay (Credit Card/Debit Card/UPI)']
    });
    await boot(env, basePayload({
      paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
      paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
      qrPayment: true, upiMode: 'Pay using QR'
    }));
    await tick(env, 8); // bounded QR inner-row wait (<=6 ticks), then Continue
    assert.strictEqual(counts.decoy, 1, 'QR gate: IRCTC iPay tile clicked once');
    assert.strictEqual(counts.pay, 1, 'QR gate: Pay & Book clicked to open gateway');
    assert(diagEvents(env).some(d => d.d.indexOf('QR gate attempt 0:') !== -1), 'QR gate: attempt-0 diag');
    console.log('PASS: QR gate selects iPay + clicks Pay & Book (dry-run OFF)');
  }
  // Dry-run ON: iPay selected, but Continue/Pay & Book is NEVER clicked.
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'Bharat QR / Scan & Pay', {
      decoys: ['IRCTC iPay (Credit Card/Debit Card/UPI)']
    });
    await boot(env, basePayload({
      paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
      paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
      qrPayment: true, upiMode: 'Pay using QR', dryRun: true
    }));
    await tick(env, 8); // bounded QR inner-row wait, then dry-run halt fires
    assert.strictEqual(counts.decoy, 1, 'QR gate dry-run: IRCTC iPay tile clicked once');
    assert.strictEqual(counts.pay, 0, 'QR gate dry-run: Pay & Book must NOT be clicked');
    assert.strictEqual(env.sandbox.__qbState.halted, true, 'QR gate dry-run: must halt');
    assert(diagEvents(env).some(d => d.d.indexOf('Dry-Run: Ready to open IRCTC iPay QR Gate') !== -1), 'QR gate dry-run: banner diag');
    console.log('PASS: QR gate dry-run pauses before Continue');
  }
  // Live 1-tap toggle hook: __qbSetQrPay(true) repoints DATA at the QR gate.
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'Bharat QR / Scan & Pay', {
      decoys: ['IRCTC iPay (Credit Card/Debit Card/UPI)']
    });
    await boot(env, basePayload({
      paymentMethodKey: 'UPI_VPA', pymtChoiceKey: 'UPI_VPA',
      paymentMethodLabel: 'BHIM/ UPI/ USSD', paymentMethod: 'BHIM/ UPI/ USSD',
      qrPayment: false, upiMode: 'Pay using UPI app'
    }));
    const setQr = (env.sandbox.window && env.sandbox.window.__qbSetQrPay) || env.sandbox.__qbSetQrPay;
    assert.strictEqual(typeof setQr, 'function', 'QR toggle hook installed');
    assert.strictEqual(counts.decoy, 0, 'QR toggle: iPay untouched before toggle');
    const payBefore = counts.pay;
    setQr(true);
    await tick(env, 8); // bounded QR inner-row wait, then Continue
    assert.strictEqual(counts.decoy, 1, 'QR toggle: iPay tile clicked after live toggle');
    assert.strictEqual(counts.pay, payBefore + 1, 'QR toggle: Pay & Book clicked once after live toggle');
    console.log('PASS: live __qbSetQrPay(true) arms the QR gate mid-run');
  }
}

async function testQrPhaseAGuardsLegacyChoice() {
  // Live payload shape (QR pill / upiMode="Pay using QR" on a saved IRCTC
  // iPay method): keys stay IRCTC_IPAY while qrPayment=true. Phase A clicks
  // BHIM/ UPI/ USSD, but the SPA provider list is NOT rendered in the same
  // tick, so the legacy fallback runs too — it must NOT re-click the saved
  // iPay category radio (that steals the selection back from BHIM, then
  // fails iPay sub-verification). It must resolve to the QR gate, click
  // Continue once, and leave the iPay decoy untouched.
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', {
      decoys: ['IRCTC iPay (Credit Card/Debit Card/UPI)']
    });
    await boot(env, basePayload({
      paymentMethodKey: 'IRCTC_IPAY', pymtChoiceKey: 'IRCTC_IPAY',
      paymentMethodLabel: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
      paymentMethod: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
      qrPayment: true, upiMode: 'Pay using QR', upiMethod: 'PhonePe UPI'
    }));
    await tick(env, 8); // bounded QR inner-row wait (no sub-rows in mock), then Continue once
    assert.strictEqual(counts.decoy, 0, 'QR chain: saved iPay radio must not steal the BHIM selection');
    assert.strictEqual(counts.category, 1, 'QR chain: BHIM row clicked exactly once (Phase A)');
    assert.strictEqual(counts.pay, 1, 'QR chain: Continue/Pay & Book clicked exactly once');
    assert(!diagEvents(env).some(d => d.d.indexOf('Payment sub-option not selected for IRCTC_IPAY') !== -1),
      'QR chain: no iPay sub-verification FAIL');
    assert(diagEvents(env).some(d => d.d.indexOf('BHIM/UPI/USSD row clicked') !== -1),
      'QR chain: Phase A row diag');
    assert(diagEvents(env).some(d => d.d.indexOf('QR gate attempt 0:') !== -1),
      'QR chain: legacy resolved to the QR gate attempt machine');
    console.log('PASS: QR chain Phase A owns BHIM; legacy never re-clicks the saved iPay radio');
  }
  // Zero regression: QR OFF keeps the plain IRCTC iPay flow (decoy clicked,
  // BHIM row untouched).
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', {
      decoys: ['IRCTC iPay (Credit Card/Debit Card/UPI)']
    });
    await boot(env, basePayload({
      paymentMethodKey: 'IRCTC_IPAY', pymtChoiceKey: 'IRCTC_IPAY',
      paymentMethodLabel: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
      paymentMethod: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
      qrPayment: false, upiMode: ''
    }));
    await tick(env);
    assert.strictEqual(counts.decoy, 1, 'QR OFF: saved iPay category still selected');
    assert.strictEqual(counts.category, 0, 'QR OFF: BHIM row never clicked');
    assert.strictEqual(counts.pay, 1, 'QR OFF: Pay & Book clicked once');
    console.log('PASS: non-QR IRCTC iPay flow unchanged');
  }
}

async function testQrGateExhaustionRecovers() {
  // Attempt machine exhausted (attempt 2, Phase A already clicked BHIM,
  // no gate-tile match, no provider list on screen): must NOT wait
  // quietly forever (the 2026-12-14 live deadlock). It restarts from
  // BHIM with bounded cycles, then halts truthfully naming PhonePe —
  // never a false "scan QR" claim, never an infinite silent loop.
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', {
    decoys: ['IRCTC iPay (Credit Card/Debit Card/UPI)']
  });
  await boot(env, basePayload({
    paymentMethodKey: 'IRCTC_IPAY', pymtChoiceKey: 'IRCTC_IPAY',
    paymentMethodLabel: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    paymentMethod: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    qrPayment: true, upiMode: 'Pay using QR', upiMethod: 'PhonePe UPI'
  }));
  const S = env.sandbox.__qbState;
  for (let cycle = 1; cycle <= 3; cycle++) {
    S.qrGateAttempt = 2;
    S.qrBhimRowClicked = true; // Phase A done: legacy SCAN_AND_PAY governs
    S.paymentMethodClicked = false;
    await tick(env);
    if (cycle < 3) {
      assert.strictEqual(S.qrGateAttempt, 0, 'cycle ' + cycle + ': attempt machine restarted at BHIM');
      assert.strictEqual(S.qrBhimRowClicked, false, 'cycle ' + cycle + ': BHIM latch cleared for Phase A retry');
      assert(diagEvents(env).some(d => d.d.indexOf('QR gate exhausted — restarting from BHIM (cycle ' + cycle + ')') !== -1),
        'cycle ' + cycle + ': restart diag');
    }
  }
  assert.strictEqual(S.halted, true, 'exhaustion: truthful halt after bounded cycles');
  assert.strictEqual(S.haltReason, 'PhonePe provider row not found — select BHIM/ UPI/ USSD then PhonePe manually',
    'exhaustion: halt reason names PhonePe, never a false Scan-QR claim');
  assert.strictEqual(counts.decoy, 0, 'exhaustion: saved iPay radio never re-clicked');
  assert.strictEqual(counts.pay, 0, 'exhaustion: Pay & Book never clicked without a verified provider');
  console.log('PASS: QR gate exhaustion restarts BHIM chain (bounded) then halts truthfully');
}

async function testQrInnerNeedlePriority() {
  // Live 2026-12-14: BHIM inner rows rendered as a SHORT Paytm row
  // ("Paytm UPI") and a LONGER PhonePe row ("PhonePe UPI PG CHARGES
  // ..."). Shortest-match across all needles clicked Paytm -> QR-less
  // Paytm gateway. Needle priority must click PhonePe (configured
  // upiMethod first) even though its row text is longer. The PhonePe
  // row text is >48 chars so Phase B (provider list) cannot mask the
  // legacy inner-selection path under test.
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', {
    upiMethod: 'PhonePe UPI PG CHARGES (UPTO):- UPI: NIL CHARGES APPLICABLE',
    paytmOnly: true
  });
  await boot(env, basePayload({
    paymentMethodKey: 'IRCTC_IPAY', pymtChoiceKey: 'IRCTC_IPAY',
    paymentMethodLabel: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    paymentMethod: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    qrPayment: true, upiMode: 'Pay using QR', upiMethod: 'PhonePe UPI'
  }));
  await tick(env);
  assert.strictEqual(counts.paytm, 0, 'needle priority: short Paytm row must not win over PhonePe');
  assert.strictEqual(counts.sub, 1, 'needle priority: exactly one inner sub-row clicked');
  assert.strictEqual(counts.pay, 1, 'needle priority: Pay & Book clicked once');
  assert(diagEvents(env).some(d => d.d.indexOf('Inner sub-option') !== -1 && d.d.indexOf('PHONEPE') !== -1),
    'needle priority: clicked inner row is PhonePe');
  console.log('PASS: QR inner sub-row selection prefers PhonePe UPI over shorter Paytm UPI row');
}

async function testQrPhonePeInnerRowPreferred() {
  // Live shape: PhonePe inner row label is "PhonePe PG CHARGES..."
  // (NO "UPI" after the name) while the Paytm row is the short exact
  // "Paytm UPI". Configured-method needles miss PhonePe entirely;
  // the strict PHONEPE-only inner-row finder must still select it.
  // Row text >48 chars keeps Phase B (provider list) out of this path.
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', {
    upiMethod: 'PhonePe PG CHARGES (UPTO):- UPI: NIL CHARGES APPLICABLE',
    paytmOnly: true
  });
  await boot(env, basePayload({
    paymentMethodKey: 'IRCTC_IPAY', pymtChoiceKey: 'IRCTC_IPAY',
    paymentMethodLabel: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    paymentMethod: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    qrPayment: true, upiMode: 'Pay using QR', upiMethod: 'PhonePe UPI'
  }));
  await tick(env);
  assert.strictEqual(counts.paytm, 0, 'PhonePe inner row: Paytm row must not be clicked');
  assert.strictEqual(counts.sub, 1, 'PhonePe inner row: exactly one inner sub-row clicked');
  assert.strictEqual(counts.pay, 1, 'PhonePe inner row: Pay & Book clicked once');
  assert(diagEvents(env).some(d => d.d.indexOf('PhonePe row') !== -1), 'PhonePe inner row: PhonePe-row diag');
  console.log('PASS: QR BHIM inner selection finds PhonePe PG row (no UPI suffix) over Paytm');
}

async function testQrBhimSkipsPaytmInnerRow() {
  // Live DOM (2026-12-14 dump): BHIM inner rows are Paytm UPI /
  // Amazon Pay only — no PhonePe row. Clicking Paytm routes to the
  // QR-less Paytm gateway and back-navigation loses the payment
  // context. Attempt 0 must SKIP the Paytm row (no click, no
  // Pay & Book) and advance the gate to iPay (attempt 1).
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const counts = makePaymentPage(env, 'BHIM/ UPI/ USSD', { paytmOnly: true });
  await boot(env, basePayload({
    paymentMethodKey: 'IRCTC_IPAY', pymtChoiceKey: 'IRCTC_IPAY',
    paymentMethodLabel: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    paymentMethod: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    qrPayment: true, upiMode: 'Pay using QR', upiMethod: 'PhonePe UPI'
  }));
  // boot() already ticks once (advance to attempt 1); further ticks
  // cycle BHIM-skip -> exhaustion reset (no iPay tile in this mock)
  // and must end in the bounded truthful halt — with zero Paytm clicks
  // and zero Pay & Book clicks throughout.
  await tick(env, 24);
  assert.strictEqual(counts.paytm, 0, 'BHIM skip: Paytm inner row must never be clicked');
  assert.strictEqual(counts.pay, 0, 'BHIM skip: Pay & Book must not be clicked into the Paytm gateway');
  assert(diagEvents(env).some(d => d.d.indexOf('advancing QR gate to Multiple/PhonePe') !== -1), 'BHIM skip: advance diag');
  assert.strictEqual(env.sandbox.__qbState.halted, true, 'BHIM skip: bounded cycles end in truthful halt');
  assert.strictEqual(env.sandbox.__qbState.haltReason,
    'PhonePe provider row not found — select BHIM/ UPI/ USSD then PhonePe manually',
    'BHIM skip: halt names PhonePe, never a false Scan-QR claim');
  console.log('PASS: QR BHIM attempt skips Paytm-only inner rows and advances to iPay gate');
}

async function testQrMultiplePhonePeAttempt() {
  // Attempt 2 = Multiple Payment Service -> PhonePe inner row
  // (reference fallback). Strict PhonePe-only rule: Paytm row in the
  // same list must not be clicked; PayU never used for QR.
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const counts = makePaymentPage(env, 'Multiple Payment Service', {
    upiMethod: 'PhonePe PG CHARGES (UPTO):- UPI: NIL CHARGES APPLICABLE',
    paytmOnly: true
  });
  await boot(env, basePayload({
    paymentMethodKey: 'IRCTC_IPAY', pymtChoiceKey: 'IRCTC_IPAY',
    paymentMethodLabel: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    paymentMethod: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    qrPayment: true, upiMode: 'Pay using QR', upiMethod: 'PhonePe UPI'
  }));
  const S = env.sandbox.__qbState;
  S.qrGateAttempt = 2;
  S.qrBhimRowClicked = true; // Phase A done: legacy SCAN_AND_PAY governs
  S.paymentMethodClicked = false;
  const payBefore = counts.pay; // boot tick may have clicked via iPay path
  await tick(env);
  assert.strictEqual(counts.paytm, 0, 'Multiple attempt: Paytm row must not be clicked');
  assert.strictEqual(counts.sub, 1, 'Multiple attempt: PhonePe inner row clicked once');
  assert.strictEqual(counts.pay, payBefore + 1, 'Multiple attempt: Pay & Book clicked once');
  assert(diagEvents(env).some(d => d.d.indexOf('QR gate attempt 2: Multiple/PhonePe selected') !== -1),
    'Multiple attempt: attempt-2 diag');
  console.log('PASS: QR attempt 2 selects Multiple -> PhonePe inner row, never Paytm');
}

async function testIpayInnerSubOption() {
  // Category highlight alone leaves IRCTC selectedPaymentType null
  // ("Please select payment type."). The gate must click the iPay inner
  // sub-row, verify it active, and only then click Continue.
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const { MockElement, body } = env;
  const counts = { category: 0, inner: 0, pay: 0, gateway: 0 };
  let innerActive = false;
  const root = new MockElement('app-payment-options');
  const cat = new MockElement('div', { class: 'bank-type' }, 'IRCTC iPay (Credit Card/Debit Card/UPI)');
  cat._onClick = () => { counts.category++; cat.classList.add('bank-type-active'); };
  const inner = new MockElement('div', {}, 'UPI QR');
  inner._onClick = () => { counts.inner++; innerActive = true; inner.classList.add('selected'); };
  cat.appendChild(inner);
  root.appendChild(cat);
  const pay = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  pay._onClick = () => {
    counts.pay++;
    if (innerActive) counts.gateway++;
  };
  root.appendChild(pay);
  body.appendChild(root);
  await boot(env, basePayload({
    paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
    paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
    qrPayment: true, upiMode: 'Pay using QR'
  }));
  await tick(env, 2);
  assert.strictEqual(counts.inner, 1, 'iPay inner sub-option clicked exactly once');
  assert.strictEqual(counts.pay, 1, 'Continue clicked exactly once');
  assert.strictEqual(counts.gateway, 1, 'gateway opened after inner selection (no payment-type toast)');
  assert(diagEvents(env).some(d => d.d.indexOf('Inner sub-option') !== -1), 'inner sub-option diag');
  console.log('PASS: iPay inner sub-option selected before Continue (no payment-type toast)');
}

async function testQrGateNoManualHalt() {
  // Inner sub-row exists but never marks active in the DOM: the QR gate
  // must still click Continue once (no manual-select halt, no click
  // loop), and a resulting toast advances the attempt machine quietly.
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const { MockElement, body } = env;
  const counts = { inner: 0, pay: 0 };
  const root = new MockElement('app-payment-options');
  const cat = new MockElement('div', { class: 'bank-type' }, 'IRCTC iPay (Credit Card/Debit Card/UPI)');
  cat._onClick = () => { cat.classList.add('bank-type-active'); };
  const inner = new MockElement('div', {}, 'UPI');
  inner._onClick = () => { counts.inner++; };
  cat.appendChild(inner);
  root.appendChild(cat);
  const pay = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  pay._onClick = () => {
    counts.pay++;
    const toast = new MockElement('div', {}, 'Please select payment type.');
    const x = new MockElement('span', {}, '×');
    toast.appendChild(x);
    body.appendChild(toast);
  };
  root.appendChild(pay);
  body.appendChild(root);
  await boot(env, basePayload({
    paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
    paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
    qrPayment: true, upiMode: 'Pay using QR'
  }));
  await tick(env, 3);
  // Toast on attempt 0 advances the machine: attempt 1 re-clicks the
  // inner sub-option once more (bounded attempts, not a tick loop).
  assert.strictEqual(counts.inner, 2, 'QR gate: inner clicked once per attempt (attempt 0 + toast-advance attempt 1)');
  assert.strictEqual(counts.pay, 2, 'QR gate: Continue clicked per attempt despite unverifiable active state');
  assert.strictEqual(env.sandbox.__qbState.halted, false, 'QR gate: must not halt manual-select');
  assert(!diagEvents(env).some(d => d.d.indexOf('manually for SCAN_AND_PAY') !== -1), 'QR gate: no manual-select FAIL diag');
  assert(!attentionEvents(env).some(t => t.indexOf('sub-option manually') !== -1), 'QR gate: no manual-select attention');
  console.log('PASS: QR gate clicks inner sub-option once + Continue, never manual-halts');
}

async function testBookingConfirmationParser() {
  function outcomeEvents(env) {
    return env.events.filter(e => e.type === 'payment_outcome').map(e => JSON.parse(e.payload));
  }
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/booking-confirmation' });
    const { MockElement, body } = env;
    ['Ticket Booked Successfully', 'PNR Number: 8534927160', 'Current Status: CNF',
     'Coach: S4 Berth: 32', 'Train No: 22178 MAHARANI EXP'].forEach(tx => {
      body.appendChild(new MockElement('div', {}, tx));
    });
    await boot(env, basePayload({}));
    await tick(env, 1);
    const outcomes = outcomeEvents(env);
    assert.strictEqual(outcomes.length, 1, 'confirmation: exactly one outcome emitted');
    assert.strictEqual(outcomes[0].kind, 'BOOKED', 'confirmation: kind BOOKED');
    assert.strictEqual(outcomes[0].pnr, '8534927160', 'confirmation: 10-digit PNR parsed');
    assert(outcomes[0].message.indexOf('BOOKED • PNR 8534927160 (CNF)') !== -1, 'confirmation: BOOKED pill text: ' + outcomes[0].message);
    assert.strictEqual(outcomes[0].statusText, 'CNF', 'confirmation: CNF status');
    assert.strictEqual(outcomes[0].trainNumber, '22178', 'confirmation: train number');
    assert(outcomes[0].coachBerth.indexOf('S4') !== -1, 'confirmation: coach parsed');
    console.log('PASS: booking confirmation parser extracts PNR + CNF + coach/berth');
  }
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/response' });
    const { MockElement, body } = env;
    body.appendChild(new MockElement('div', {}, 'Payment Failed. Transaction declined by bank.'));
    await boot(env, basePayload({}));
    await tick(env, 1);
    const outcomes = outcomeEvents(env);
    assert.strictEqual(outcomes.length, 1, 'failed: exactly one outcome emitted');
    assert.strictEqual(outcomes[0].kind, 'FAILED', 'failed: kind FAILED');
    assert(outcomes[0].message.indexOf('PAYMENT FAILED / PENDING') !== -1, 'failed: pill text: ' + outcomes[0].message);
    console.log('PASS: failed payment parser emits PAYMENT FAILED / PENDING');
  }
}

async function testQrBhimPhonepeChain() {
  // Exact reference chain (video): click BHIM/ UPI/ USSD row on Payment
  // Methods -> IRCTC transitions to Pay & Book provider list -> click
  // PhonePe row -> click orange Pay & Book. No external app launch.
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const { MockElement, body } = env;
  const counts = { bhim: 0, provider: 0, payBook: 0, methodsContinue: 0 };
  let providerActive = false;
  let transitioned = false;
  const root = new MockElement('app-payment-options');
  const cat = new MockElement('div', { class: 'bank-type' }, 'BHIM/ UPI/ USSD');
  cat._onClick = () => {
    counts.bhim++;
    cat.classList.add('bank-type-active');
    if (!transitioned) {
      transitioned = true;
      const phonepe = new MockElement('div', {}, 'PhonePe');
      phonepe._onClick = () => { counts.provider++; providerActive = true; phonepe.classList.add('selected'); };
      const payu = new MockElement('div', {}, 'PayU');
      payu._onClick = () => { counts.provider += 100; };
      const payBook = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, '₹ 98.15 | Pay & Book');
      payBook._onClick = () => { counts.payBook++; assert(providerActive, 'BHIM chain: provider must be selected before Pay & Book'); };
      [phonepe, payu, payBook].forEach(el => body.appendChild(el));
    }
  };
  root.appendChild(cat);
  const methodsBtn = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  methodsBtn._onClick = () => { counts.methodsContinue++; };
  root.appendChild(methodsBtn);
  body.appendChild(root);
  await boot(env, basePayload({
    paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
    paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
    qrPayment: true, upiMode: 'Pay using QR', upiMethod: 'PhonePe UPI'
  }));
  await tick(env, 3);
  assert.strictEqual(counts.bhim, 1, 'BHIM chain: BHIM/UPI/USSD row clicked once');
  assert.strictEqual(counts.provider, 1, 'BHIM chain: PhonePe provider row clicked once');
  assert.strictEqual(counts.payBook, 1, 'BHIM chain: orange Pay & Book clicked once');
  assert.strictEqual(counts.methodsContinue, 0, 'BHIM chain: methods-page Continue never clicked');
  assert(diagEvents(env).some(d => d.d.indexOf('BHIM/UPI/USSD row clicked') !== -1), 'BHIM chain: row diag');
  assert(diagEvents(env).some(d => d.d.indexOf('QR provider selected') !== -1), 'BHIM chain: provider diag');
  assert(diagEvents(env).some(d => d.d.indexOf('QR Pay & Book clicked') !== -1), 'BHIM chain: pay&book diag');
  console.log('PASS: exact BHIM row -> PhonePe provider -> Pay & Book QR chain');
}

async function testQrProviderPhonePeOnly() {
  // Pay & Book UPI list [Paytm, PhonePe, PayU] with QR: ON must pick
  // PhonePe ONLY — even when the saved form's upiMethod says "Paytm UPI"
  // and Paytm is the shortest/first row (the old shortest-match trap).
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const { MockElement, body } = env;
  const counts = { bhim: 0, paytm: 0, phonepe: 0, payu: 0, payBook: 0 };
  let phonepeActive = false;
  let transitioned = false;
  const root = new MockElement('app-payment-options');
  const cat = new MockElement('div', { class: 'bank-type' }, 'BHIM/ UPI/ USSD');
  cat._onClick = () => {
    counts.bhim++;
    cat.classList.add('bank-type-active');
    if (!transitioned) {
      transitioned = true;
      const paytm = new MockElement('div', {}, 'Paytm');
      paytm._onClick = () => { counts.paytm++; };
      const phonepe = new MockElement('div', {}, 'PhonePe');
      phonepe._onClick = () => { counts.phonepe++; phonepeActive = true; phonepe.classList.add('selected'); };
      const payu = new MockElement('div', {}, 'PayU');
      payu._onClick = () => { counts.payu++; };
      const payBook = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, '₹ 98.15 | Pay & Book');
      payBook._onClick = () => {
        counts.payBook++;
        assert(phonepeActive, 'PhonePe-only: Pay & Book must fire only after PhonePe is selected');
      };
      [paytm, phonepe, payu, payBook].forEach(el => body.appendChild(el));
    }
  };
  root.appendChild(cat);
  body.appendChild(root);
  await boot(env, basePayload({
    paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
    paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
    qrPayment: true, upiMode: 'Pay using QR', upiMethod: 'Paytm UPI'
  }));
  await tick(env, 3);
  assert.strictEqual(counts.bhim, 1, 'PhonePe-only: BHIM row clicked once');
  assert.strictEqual(counts.phonepe, 1, 'PhonePe-only: PhonePe row clicked exactly once');
  assert.strictEqual(counts.paytm, 0, 'PhonePe-only: Paytm row must never be clicked');
  assert.strictEqual(counts.payu, 0, 'PhonePe-only: PayU row must never be clicked');
  assert.strictEqual(counts.payBook, 1, 'PhonePe-only: orange Pay & Book clicked exactly once');
  // No QR DOM anywhere -> the 6/6 scan stage must NOT be entered.
  assert(!attentionEvents(env).some(t => t.indexOf('6/6 Scan QR to Pay') !== -1),
    'PhonePe-only: 6/6 stage requires a rendered QR');
  assert(!attentionEvents(env).some(t => t.indexOf('Bharat QR') !== -1),
    'PhonePe-only: no Bharat QR wording without a QR');
  console.log('PASS: [Paytm, PhonePe, PayU] selects PhonePe only, then Pay & Book');
}

async function testQrSixOfSixGate() {
  // "6/6 Scan QR to Pay" may only be entered when a real QR DOM exists on
  // PhonePe Checkout; without one the halt must be truthful.
  {
    const env = createStrictMockEnv({ href: 'https://mercury-t2.phonepe.com/pg/transact' });
    const { MockElement, body } = env;
    body.appendChild(new MockElement('div', {}, 'Pay using any UPI app'));
    await boot(env, basePayload({
      paymentMethodKey: 'SCAN_AND_PAY', pymtChoiceKey: 'SCAN_AND_PAY',
      paymentMethodLabel: 'Bharat QR / Scan & Pay', paymentMethod: 'Bharat QR / Scan & Pay',
      qrPayment: true, upiMode: 'Pay using QR'
    }));
    await tick(env, 4);
    assert(!attentionEvents(env).some(t => t.indexOf('6/6 Scan QR to Pay') !== -1),
      'QR gate: no 6/6 attention without a QR DOM');
    assert(!attentionEvents(env).some(t => t.indexOf('Bharat QR') !== -1),
      'QR gate: no Bharat QR wording without a QR DOM');
    assert.strictEqual(env.sandbox.__qbState.halted, true, 'QR gate: truthful halt without a QR');
    assert.strictEqual(env.sandbox.__qbState.haltReason, 'No QR rendered — complete payment manually',
      'QR gate: truthful halt reason');
  }
  {
    const env = createStrictMockEnv({ href: 'https://mercury-t2.phonepe.com/pg/transact' });
    const { MockElement, body } = env;
    body.appendChild(new MockElement('div', {}, 'Scan via any UPI app'));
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
    assert.strictEqual(env.sandbox.__qbState.qrReadySent, true, 'QR gate: ready latch with QR DOM');
    assert(attentionEvents(env).some(t => t.indexOf('6/6 Scan QR to Pay') !== -1),
      'QR gate: 6/6 attention only with a rendered QR');
    assert.strictEqual(env.sandbox.__qbState.halted, false, 'QR gate: hold, never halt with a QR');
  }
  console.log('PASS: 6/6 Scan QR to Pay is gated on a real PhonePe QR DOM');
}

async function testDelay() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const counts = makePaymentPage(env, 'IRCTC iPay (Credit Card/Debit Card/UPI)', {});
  const fixed = env.sandbox.Date.now();
  await boot(env, basePayload({
    paymentMethodKey: 'IRCTC_IPAY', pymtChoiceKey: 'IRCTC_IPAY', paymentMethodLabel: 'IRCTC iPay (Credit Card/Debit Card/UPI)',
    delaySec: '00:02'
  }));
  await tick(env, 2);
  assert.strictEqual(counts.category, 0, 'delaySec must postpone category selection');
  env.sandbox.Date.now = () => fixed + 2100;
  await tick(env, 1);
  assert.strictEqual(counts.category, 1, 'delaySec must allow selection after the wait');
  console.log('PASS: delaySec is honored without blocking forever');
}

function addCardGatewayFields(env) {
  const MockElement = env.MockElement, MockInput = env.MockInput, MockSelect = env.MockSelect;
  const card = new MockInput({ id: 'card_no' });
  const holder = new MockInput({ id: 'name' });
  const month = new MockSelect({ id: 'expMonthSelect', options: [{ text: '01', value: '01' }, { text: '02', value: '02' }] });
  const year = new MockSelect({ id: 'expYearSelect', options: [{ text: '2026', value: '2026' }, { text: '2027', value: '2027' }] });
  const cvv = new MockInput({ id: 'cvv_no' });
  const staticPass = new MockInput({ id: 'staticPassword' });
  const vpa = new MockInput({ id: 'upi' });
  const otp = new MockInput({ id: 'otp' });
  const submit = new MockElement('button', { id: 'submitBtn', type: 'submit' }, 'SUBMIT');
  let submitCount = 0;
  submit._onClick = () => { submitCount++; };
  [card, holder, month, year, cvv, staticPass, vpa, otp, submit].forEach(el => env.body.appendChild(el));
  return { card, holder, month, year, cvv, staticPass, vpa, otp, submit, getSubmitCount: () => submitCount };
}

async function testGateway() {
  {
    const env = createStrictMockEnv({ href: 'https://secure.paytmpayments.com/theia/processTransaction' });
    const f = addCardGatewayFields(env);
    await boot(env, basePayload({
      paymentMethodKey: 'CREDIT_CARD', pymtChoiceKey: 'CREDIT_CARD', paymentMethodLabel: 'Payment Gateway / Credit Card / Debit Card',
      cardGateway: 'Credit Card', cardNumber: '4111111111111111', cardHolder: 'Test User',
      expMon: '01', expYr: '2026', cvv: '123', vpa: 'demo@okhdfcbank',
      staticPassword: 'static-secret', upiApp: 'PhonePe', autofillOtp: true
    }));
    await tick(env);
    assert.strictEqual(f.card.value, '4111111111111111', 'card number must be filled');
    assert.strictEqual(f.holder.value, 'Test User', 'card holder must be filled');
    assert.strictEqual(f.month.value, '01', 'expiry month must be selected');
    assert.strictEqual(f.year.value, '2026', 'expiry year must be selected');
    assert.strictEqual(f.cvv.value, '123', 'CVV must be filled');
    assert.strictEqual(f.vpa.value, 'demo@okhdfcbank', 'VPA must be filled on gateway');
    assert.strictEqual(f.staticPass.value, 'static-secret', 'static password must be filled');
    assert.strictEqual(f.getSubmitCount(), 1, 'gateway must click exactly one submit');
    assert.strictEqual(env.sandbox.__qbState.halted, true, 'gateway must halt after submit');
    assert(attentionEvents(env).some(t => t.indexOf('Complete payment OTP / PIN') !== -1), 'expected OTP attention');
    assert.strictEqual(env.doc.activeElement, f.otp, 'autofillOtp must focus the OTP input');
    assert(diagEvents(env).some(d => d.s === 'PAYMENT' && d.st === 'PASS' && d.d.indexOf('gateway submit clicked') !== -1), 'expected PAYMENT PASS diag');
    const blob = JSON.stringify(env.events);
    assert(blob.indexOf('4111111111111111') === -1, 'card number must never be logged');
    assert(blob.indexOf('static-secret') === -1, 'static password must never be logged');
    await tick(env, 1);
    assert.strictEqual(f.getSubmitCount(), 1, 'submit must not be re-clicked');
    console.log('PASS: card gateway fills fields and clicks one submit');
  }
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    const counts = makePaymentPage(env, 'Payment Gateway / Credit Card / Debit Card', {});
    await boot(env, basePayload({
      paymentMethodKey: 'CREDIT_CARD', pymtChoiceKey: 'CREDIT_CARD', paymentMethodLabel: 'Payment Gateway / Credit Card / Debit Card',
      cardGateway: 'Credit Card', cardNumber: '4111111111111111', cardHolder: 'Test User',
      expMon: '01', expYr: '2026', cvv: '123'
    }));
    await tick(env);
    assert.strictEqual(counts.category, 1, 'flow: category clicked');
    assert.strictEqual(counts.pay, 1, 'flow: Pay & Book clicked');
    env.body.children = [];
    env.doc.location.href = 'https://secure.paytmpayments.com/theia/processTransaction';
    const f = addCardGatewayFields(env);
    env.events.length = 0;
    await tick(env);
    assert.strictEqual(f.getSubmitCount(), 1, 'flow: gateway must submit exactly once after navigation');
    assert(attentionEvents(env).some(t => t.indexOf('Complete payment OTP / PIN') !== -1), 'flow: gateway must emit OTP attention after navigation');
    assert.strictEqual(env.sandbox.__qbState.halted, true, 'flow: gateway halt');
    console.log('PASS: category -> gateway navigation still fills and submits once');
  }
  {
    const env = createStrictMockEnv({ href: 'https://api.razorpay.com/v1/standard_checkout' });
    const vpa = new env.MockInput({ id: 'upi' });
    const submit = new env.MockElement('button', { id: 'upi-sbmt' }, 'PAY');
    let submitCount = 0;
    submit._onClick = () => { submitCount++; };
    env.body.appendChild(vpa); env.body.appendChild(submit);
    await boot(env, basePayload({
      paymentMethodKey: 'UPI_VPA', pymtChoiceKey: 'UPI_VPA', paymentMethodLabel: 'BHIM/ UPI/ USSD',
      upiMode: 'Pay using UPI ID', vpa: 'user@okhdfcbank'
    }));
    await tick(env);
    assert.strictEqual(vpa.value, 'user@okhdfcbank', 'gateway VPA must be filled');
    assert.strictEqual(submitCount, 1, 'UPI gateway must click one submit');
    assert.strictEqual(env.sandbox.__qbState.halted, true, 'UPI gateway must halt after submit');
    console.log('PASS: UPI VPA gateway fills and submits once');
  }
  {
    const env = createStrictMockEnv({ href: 'https://www.mobikwik.com/payment/irctc' });
    const pass = new env.MockInput({ id: 'staticPassword' });
    const submit = new env.MockElement('button', { id: 'btnSubmit' }, 'CONTINUE');
    let submitCount = 0;
    submit._onClick = () => { submitCount++; };
    env.body.appendChild(pass); env.body.appendChild(submit);
    await boot(env, basePayload({
      paymentMethodKey: 'E_WALLET', pymtChoiceKey: 'E_WALLET', paymentMethodLabel: 'IRCTC eWallet',
      staticPassword: 'ewallet-secret'
    }));
    await tick(env);
    assert.strictEqual(pass.value, 'ewallet-secret', 'eWallet static password must be filled');
    assert.strictEqual(submitCount, 1, 'eWallet gateway must click one submit');
    console.log('PASS: eWallet static-password gateway fills and submits once');
  }
  {
    const env = createStrictMockEnv({ href: 'https://secure.paytmpayments.com/theia/processTransaction' });
    const f = addCardGatewayFields(env);
    await boot(env, basePayload({
      paymentMethodKey: 'CREDIT_CARD', pymtChoiceKey: 'CREDIT_CARD', paymentMethodLabel: 'Payment Gateway / Credit Card / Debit Card',
      cardGateway: 'Credit Card', cardNumber: '', expMon: '', expYr: '', cvv: ''
    }));
    await tick(env);
    assert.strictEqual(f.getSubmitCount(), 0, 'gateway must not submit without required card fields');
    assert.strictEqual(env.sandbox.__qbState.halted, false, 'gateway must wait for manual fields');
    console.log('PASS: incomplete gateway fields are never submitted');
  }
}

(async function main() {
  await testAllCategories();
  await testLegacyKeys();
  await testUpiModeVariants();
  await testQrGateSelection();
  await testQrPhaseAGuardsLegacyChoice();
  await testQrGateExhaustionRecovers();
  await testQrInnerNeedlePriority();
  await testQrPhonePeInnerRowPreferred();
  await testQrBhimSkipsPaytmInnerRow();
  await testQrMultiplePhonePeAttempt();
  await testIpayInnerSubOption();
  await testQrGateNoManualHalt();
  await testQrBhimPhonepeChain();
  await testQrProviderPhonePeOnly();
  await testQrSixOfSixGate();
  await testBookingConfirmationParser();
  await testDelay();
  await testGateway();
  console.log('ALL_PAYMENT_PARITY_CHECKS_PASS');
})().catch(err => {
  console.error(err);
  process.exit(1);
});
        """.trimIndent()
    }
}
