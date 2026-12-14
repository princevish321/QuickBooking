package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.slots.SlotPreviewCapture
import com.quickbooking.app.ui.webview.BookingViewModel
import com.quickbooking.app.ui.webview.PortalStage
import com.quickbooking.app.ui.webview.QrDetectorScript
import com.quickbooking.app.ui.webview.SlotStepMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

/** File-private cipher (same-package clash avoidance with other test files). */
private class GridPlainTextCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * Grid-feature tests: VM session-started guard (tab switching must never
 * re-trigger initial load), VM QR-code event flows, and a Node mock-DOM run
 * of the QR detector snippet (emit on detect, dedupe, clear on disappear).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GridSuiteTest {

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

    private suspend fun newVm(): BookingViewModel {
        val store = ProfileStore(InMemoryBlobStore(), GridPlainTextCipher(), dispatcher)
        val created = store.upsert(
            BookingProfile(
                name = "GridSuite",
                journey = Journey(
                    fromCode = "LNL",
                    toCode = "TNA",
                    date = Validation.formatDate(LocalDate.now().plusDays(3)),
                    travelClass = "2S",
                    quota = "GENERAL (GN)",
                    trainNumber = "11010",
                    username = "raahulvis"
                ),
                passengers = listOf(Passenger(name = "Rahul", age = 28))
            )
        )!!
        return BookingViewModel(created.id, store)
    }

    @Test
    fun sessionStartedLatchOnlyFirstCallTrue() = runTest(dispatcher) {
        val vm = newVm()
        advanceUntilIdle()
        assertFalse(vm.hasStartedSession)
        assertTrue(vm.markSessionStarted())
        assertTrue(vm.hasStartedSession)
        assertFalse(vm.markSessionStarted())
        assertFalse(vm.markSessionStarted())
        assertTrue(vm.hasStartedSession)
    }

    @Test
    fun stepMapperIsTruthfulAboutCompletedSteps() {
        // Step indices follow the 6-step pipeline.
        assertEquals(1, SlotStepMapper.stepFor(PortalStage.LOADING))
        assertEquals(2, SlotStepMapper.stepFor(PortalStage.LOGIN))
        assertEquals(3, SlotStepMapper.stepFor(PortalStage.JOURNEY_SEARCH))
        assertEquals(4, SlotStepMapper.stepFor(PortalStage.TRAIN_SELECTION))
        assertEquals(5, SlotStepMapper.stepFor(PortalStage.PASSENGER_DETAILS))
        assertEquals(6, SlotStepMapper.stepFor(PortalStage.PAYMENT_SELECTION))
        assertEquals(6, SlotStepMapper.stepFor(PortalStage.COMPLETED))

        // No fake early checkmarks: during LOGIN nothing is checked yet.
        assertEquals(
            Triple(false, false, false),
            SlotStepMapper.checklist(PortalStage.LOGIN)
        )
        // During TRAIN_SELECTION only login is truthfully complete.
        assertEquals(
            Triple(true, false, false),
            SlotStepMapper.checklist(PortalStage.TRAIN_SELECTION)
        )
        // PASSENGER_DETAILS: login + train done, passenger not yet.
        assertEquals(
            Triple(true, true, false),
            SlotStepMapper.checklist(PortalStage.PASSENGER_DETAILS)
        )
        // REVIEW onward: all three steps actually happened.
        assertEquals(
            Triple(true, true, true),
            SlotStepMapper.checklist(PortalStage.REVIEW_JOURNEY)
        )
        assertEquals(
            Triple(true, true, true),
            SlotStepMapper.checklist(PortalStage.COMPLETED)
        )
    }

    @Test
    fun blankWhiteSampleDetection() {
        val white = 0xFFFFFFFF.toInt()
        val dark = 0xFF10131F.toInt()
        assertTrue(SlotPreviewCapture.isBlankWhiteSamples(List(100) { white }))
        assertTrue(SlotPreviewCapture.isBlankWhiteSamples(emptyList()))
        assertFalse(SlotPreviewCapture.isBlankWhiteSamples(List(100) { dark }))
        // 97% white is not blank enough to suppress.
        val mixed = List(97) { white } + List(3) { dark }
        assertFalse(SlotPreviewCapture.isBlankWhiteSamples(mixed))
        // 99% white is blank.
        val almostAllWhite = List(99) { white } + List(1) { dark }
        assertTrue(SlotPreviewCapture.isBlankWhiteSamples(almostAllWhite))
        // Near-black frames (unready WebView surface) are blank too.
        val black = 0xFF05070A.toInt()
        assertTrue(SlotPreviewCapture.isBlankFrameSamples(List(100) { black }))
        assertFalse(SlotPreviewCapture.isBlankFrameSamples(List(50) { black } + List(50) { dark }))
        // Frame hash: identical frames hash equal, changed frames differ.
        val frameA = listOf(0xFF10131F.toInt(), 0xFFFFFFFF.toInt(), 0xFF224466.toInt())
        val frameB = listOf(0xFF10131F.toInt(), 0xFFFFFFFF.toInt(), 0xFF224467.toInt())
        assertEquals(
            SlotPreviewCapture.frameHash(frameA),
            SlotPreviewCapture.frameHash(frameA.toList())
        )
        assertTrue(SlotPreviewCapture.frameHash(frameA) != SlotPreviewCapture.frameHash(frameB))
    }

    @Test
    fun qrEventsSetFlowsMutuallyExclusivelyAndClearOnNavigation() = runTest(dispatcher) {
        val vm = newVm()
        advanceUntilIdle()
        assertEquals(null, vm.qrCodeDataUrl.value)
        assertEquals(null, vm.qrSourceUrl.value)

        vm.onScriptEvent("qr_code", """{"src":"https://pay.example/qr.png"}""")
        assertEquals("https://pay.example/qr.png", vm.qrSourceUrl.value)
        assertEquals(null, vm.qrCodeDataUrl.value)

        vm.onScriptEvent("qr_code", """{"dataUrl":"data:image/png;base64,QUJD"}""")
        assertEquals("data:image/png;base64,QUJD", vm.qrCodeDataUrl.value)
        assertEquals(null, vm.qrSourceUrl.value)

        // Re-emitting the same QR is idempotent via the detector signature;
        // the VM simply keeps the latest payload.
        vm.onScriptEvent("qr_code", """{"clear":true}""")
        assertEquals(null, vm.qrCodeDataUrl.value)
        assertEquals(null, vm.qrSourceUrl.value)

        vm.onScriptEvent("qr_code", """{"src":"https://pay.example/qr2.png"}""")
        assertEquals("https://pay.example/qr2.png", vm.qrSourceUrl.value)
        vm.onPageStarted("https://www.irctc.co.in/nget/booking/payment")
        assertEquals(null, vm.qrSourceUrl.value)
        assertEquals(null, vm.qrCodeDataUrl.value)
    }

    @Test
    fun qrDetectorSnippetEmitsAndClearsInMockDom() {
        val node = findNodeBinary()
        assumeTrue("node not available for QR detector mock-DOM test", node != null)
        val snippetFile = tempFolder.newFile("qr_snippet.js")
        snippetFile.writeText(QrDetectorScript.SNIPPET)
        val harnessFile = tempFolder.newFile("qr_harness.js")
        harnessFile.writeText(QR_HARNESS_JS)

        val check = ProcessBuilder(node!!.absolutePath, "--check", snippetFile.absolutePath)
            .redirectErrorStream(true).start()
        val checkOut = check.inputStream.bufferedReader().readText()
        assertEquals("node --check failed: $checkOut", 0, check.waitFor())

        val run = ProcessBuilder(node.absolutePath, harnessFile.absolutePath, snippetFile.absolutePath)
            .redirectErrorStream(true).start()
        val out = run.inputStream.bufferedReader().readText()
        val code = run.waitFor()
        assertEquals("QR harness failed:\n$out", 0, code)
        assertTrue(out.contains("ALL_QR_CHECKS_PASS"))
    }

    private fun findNodeBinary(): File? {
        val explicit = File("/data/user/0/ai.antigem/files/usr/bin/node")
        if (explicit.exists() && explicit.canExecute()) return explicit
        val pathDirs = System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
        for (dir in pathDirs) {
            val candidate = File(dir, "node")
            if (candidate.exists() && candidate.canExecute()) return candidate
        }
        return null
    }

    companion object {
        private val QR_HARNESS_JS = """
const fs = require('fs');
const vm = require('vm');
const shim = fs.readFileSync(process.argv[2], 'utf8');
let failures = 0;
function check(name, cond, detail) {
  if (cond) { console.log('PASS ' + name); }
  else { failures++; console.log('FAIL ' + name + (detail !== undefined ? ' :: ' + detail : '')); }
}
const events = [];
const intervals = [];
const timeouts = [];
function makeEl(tag, props) {
  const el = {
    tagName: tag.toUpperCase(),
    children: [],
    offsetParent: {},
    offsetWidth: 200, offsetHeight: 200, width: 200, height: 200,
    className: '', id: '', alt: '', title: '', textContent: '',
    style: {},
    scrollIntoView: function() { this.__scrolled = true; this.__scrollCount = (this.__scrollCount||0)+1; },
    parentElement: null, parentNode: null,
    getBoundingClientRect: function() { return { width: 200, height: 200, top: 0, left: 0 }; },
    getAttribute: function(n) {
      if (n === 'class') return this.className;
      if (n === 'id') return this.id;
      if (n === 'alt') return this.alt;
      if (n === 'src') return this.currentSrc || this.src || '';
      return null;
    }
  };
  Object.assign(el, props || {});
  return el;
}
const qrContainer = makeEl('div', { className: 'qr-pay-box', textContent: 'Scan via any UPI app This QR will expire in 04:59' });
const qrImg = makeEl('img', { alt: 'QR code', currentSrc: 'https://pay.example/qr.png', src: 'https://pay.example/qr.png' });
qrImg.parentElement = qrContainer; qrImg.parentNode = qrContainer;
const qrCanvas = makeEl('canvas', {});
qrCanvas.toDataURL = function() { return 'data:image/png;base64,CANVASQR'; };
let elements = [qrImg, qrCanvas];
const sandbox = {
  console: console,
  innerWidth: 1000,
  innerHeight: 1000,
  setInterval: function(fn) { intervals.push(fn); return intervals.length; },
  setTimeout: function(fn) { timeouts.push(fn); return timeouts.length; },
  clearInterval: function() {}, clearTimeout: function() {},
  Promise: Promise, JSON: JSON, Math: Math, Number: Number, String: String, Array: Array, Object: Object,
  document: {
    body: { innerText: 'Scan UPI QR code to pay', textContent: 'Scan UPI QR code to pay' },
    querySelectorAll: function() { return elements; },
    createElement: function() { return makeEl('canvas', {}); }
  },
  QbBridge: { post: function(type, payload) { events.push({ type: type, payload: payload }); } }
};
sandbox.window = sandbox;
sandbox.navigator = {};
vm.createContext(sandbox);
try {
  vm.runInContext(shim, sandbox, { filename: 'qr_snippet.js' });
  check('snippet installs without throwing', true);
} catch (e) {
  check('snippet installs without throwing', false, e && e.stack);
}
check('snippet registered an interval scan', intervals.length >= 1, String(intervals.length));
function runScans() { intervals.forEach(function(fn) { fn(); }); }
runScans();
const qrEvents1 = events.filter(function(e) { return e.type === 'qr_code'; });
check('qr_code emitted for detected QR', qrEvents1.length === 1, JSON.stringify(events));
check('payload references the QR img src', qrEvents1.length === 1 && qrEvents1[0].payload.indexOf('pay.example/qr.png') !== -1, qrEvents1[0] && qrEvents1[0].payload);
// Crisp quiet-zone fit: QR 200px in a 1000x1000 viewport ->
// factor = min(0.72*1000/200, 0.72*1000/200) = 3.6, posted for NATIVE zoom.
var zoomPayload = {};
try { zoomPayload = JSON.parse(qrEvents1[0].payload); } catch (e) {}
check('detector posts native zoom factor at 72% of both dims', zoomPayload.zoomFactor === 3.6, JSON.stringify(zoomPayload));
check('QR element has 14px white quiet-zone padding', qrImg.style.padding === '14px', JSON.stringify(qrImg.style));
check('QR element renders crisp pixelated on white', qrImg.style.imageRendering === 'pixelated' && qrImg.style.background === '#FFFFFF', JSON.stringify(qrImg.style));
check('cyan outline on card container only (not QR element)', !!(qrContainer.style.outline && qrContainer.style.outline.indexOf('#00E5FF') !== -1 && qrContainer.style.borderRadius === '12px' && !(qrImg.style.outline && qrImg.style.outline.indexOf('#00E5FF') !== -1)), JSON.stringify(qrContainer.style) + ' / ' + JSON.stringify(qrImg.style));
check('QR element scrolled into view', qrImg.__scrolled === true);
check('QR zoom lock engaged', sandbox.__qbQrZoomLocked === true, String(sandbox.__qbQrZoomLocked));
runScans();
const qrEvents2 = events.filter(function(e) { return e.type === 'qr_code'; });
check('rescan dedupes unchanged QR (no re-emit)', qrEvents2.length === 1, JSON.stringify(qrEvents2));
check('QR element not re-scrolled on rescan (one-shot lock)', qrImg.__scrollCount === 1, String(qrImg.__scrollCount));
runScans();
check('QR zoom-locked: further scan does not re-scroll card', qrContainer.__scrollCount === 1, String(qrContainer.__scrollCount));
check('QR zoom-locked: crisp padding stays (no re-zoom drift)', qrImg.style.padding === '14px', JSON.stringify(qrImg.style));
elements = [];
runScans();
const qrEvents3 = events.filter(function(e) { return e.type === 'qr_code'; });
check('clear emitted once when QR disappears', qrEvents3.length === 2 && qrEvents3[1].payload.indexOf('clear') !== -1, JSON.stringify(qrEvents3));
check('QR crisp styles released on clear (padding restored)', qrImg.style.padding === '', JSON.stringify(qrImg.style));
check('QR zoom lock released on clear', sandbox.__qbQrZoomLocked === false, String(sandbox.__qbQrZoomLocked));
runScans();
const qrEvents4 = events.filter(function(e) { return e.type === 'qr_code'; });
check('no repeated clear spam', qrEvents4.length === 2, JSON.stringify(qrEvents4));
if (failures === 0) { console.log('ALL_QR_CHECKS_PASS'); process.exit(0); }
console.log('QR_FAIL failures=' + failures);
process.exit(1);
""".trimIndent()
    }
}
