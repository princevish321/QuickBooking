package com.quickbooking.app

import com.quickbooking.app.data.model.DeviceProfile
import com.quickbooking.app.data.model.DeviceProfileGenerator
import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.SlotConfig
import com.quickbooking.app.data.model.SlotProcess
import com.quickbooking.app.ui.webview.FingerprintScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * 4-Slot suite coverage:
 *  - [SlotProcess] process-name mapping (slot suffixes, main-process rejection)
 *  - [DeviceProfileGenerator] determinism and internal UA/screen consistency
 *  - [ProxyConfig] validation, host:port parsing and java.net.Proxy mapping
 *  - [SlotConfig] defaults and displayTag precedence
 *  - [FingerprintScript] required JS anchors and profile substitution
 *  - FingerprintScript behaviour in a Node Mock-DOM (skipped via Assume when
 *    Node is absent, following AutoFillScriptVerificationTest's findNodeBinary).
 *
 * Pure-JVM sections use no Android APIs, so they run as plain unit tests.
 */
class SlotSuiteTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ------------------------------------------------------------------
    // SlotProcess
    // ------------------------------------------------------------------

    @Test
    fun slotProcessMapsAllFourSlotsAndFullProcessNames() {
        for (slot in 1..4) {
            assertEquals(slot, SlotProcess.slotForProcessName(":slot$slot"))
            assertEquals(slot, SlotProcess.slotForProcessName("com.quickbooking.app:slot$slot"))
            assertEquals("slot_$slot", SlotProcess.suffixForSlot(slot))
            assertEquals("slot_$slot", SlotProcess.suffixForProcessName(":slot$slot"))
            assertEquals(
                "slot_$slot",
                SlotProcess.suffixForProcessName("com.quickbooking.app:slot$slot")
            )
        }
        // Explicit contract examples.
        assertEquals(2, SlotProcess.slotForProcessName(":slot2"))
        assertEquals("slot_2", SlotProcess.suffixForSlot(2))
        assertEquals(3, SlotProcess.slotForProcessName("com.quickbooking.app:slot3"))
        assertEquals("slot_3", SlotProcess.suffixForProcessName("com.quickbooking.app:slot3"))
        // Suffixes for slots 1..4 are all distinct (WebView data-dir isolation).
        assertEquals(4, (1..4).map { SlotProcess.suffixForSlot(it) }.toSet().size)
    }

    @Test
    fun slotProcessRejectsMainUnknownAndBlankNames() {
        // Main process.
        assertNull(SlotProcess.slotForProcessName("com.quickbooking.app"))
        assertNull(SlotProcess.suffixForProcessName("com.quickbooking.app"))
        // Out-of-range / malformed slot suffixes.
        assertNull(SlotProcess.slotForProcessName(":slot9"))
        assertNull(SlotProcess.slotForProcessName(":slot0"))
        assertNull(SlotProcess.slotForProcessName(":slot5"))
        assertNull(SlotProcess.slotForProcessName(":slot"))
        assertNull(SlotProcess.slotForProcessName(":slotx"))
        assertNull(SlotProcess.slotForProcessName("com.quickbooking.app:other"))
        // Null / blank.
        assertNull(SlotProcess.slotForProcessName(null))
        assertNull(SlotProcess.slotForProcessName(""))
        assertNull(SlotProcess.slotForProcessName("   "))
        assertNull(SlotProcess.suffixForProcessName(null))
    }

    // ------------------------------------------------------------------
    // DeviceProfileGenerator
    // ------------------------------------------------------------------

    @Test
    fun deviceProfileGeneratorIsDeterministicAndSeedSensitive() {
        val p42a = DeviceProfileGenerator.generate(42)
        val p42b = DeviceProfileGenerator.generate(42)
        assertEquals(p42a, p42b)

        val p43 = DeviceProfileGenerator.generate(43)
        assertEquals(42L, p42a.seed)
        assertEquals(43L, p43.seed)
        // Data-class inequality is guaranteed by the differing seed field.
        assertTrue("generate(42) must differ from generate(43)", p42a != p43)

        // Safe seed-sensitivity sweep: many distinct UAs and at least two models.
        val profiles20 = (1L..20L).map { DeviceProfileGenerator.generate(it) }
        assertEquals(20, profiles20.size)
        assertTrue(
            "expected >=3 distinct userAgents over seeds 1..20, got " +
                profiles20.map { it.userAgent }.toSet().size,
            profiles20.map { it.userAgent }.toSet().size >= 3
        )
        assertTrue(
            "expected >=2 distinct models over seeds 1..20, got " +
                profiles20.map { it.model }.toSet().size,
            profiles20.map { it.model }.toSet().size >= 2
        )
    }

    @Test
    fun deviceProfileGeneratorInternalConsistencyAcrossSeeds() {
        for (seed in 1L..50L) {
            val p = DeviceProfileGenerator.generate(seed)
            val ctx = "seed=$seed profile=$p"
            assertEquals(ctx, seed, p.seed)
            assertTrue("$ctx UA must contain the model", p.userAgent.contains(p.model))
            assertTrue(
                "$ctx UA must contain Android version",
                p.userAgent.contains("Android " + p.androidVersion)
            )
            assertTrue(
                "$ctx UA must contain Chrome version",
                p.userAgent.contains("Chrome/" + p.chromeVersion)
            )
            assertEquals("$ctx availWidth must equal screenWidth", p.screenWidth, p.availWidth)
            assertTrue(
                "$ctx availHeight must be below screenHeight but above half of it",
                p.availHeight < p.screenHeight && p.availHeight > p.screenHeight / 2
            )
            assertEquals("$ctx maxTouchPoints", 5, p.maxTouchPoints)
            assertTrue(
                "$ctx hardwareConcurrency must be in 4..8",
                p.hardwareConcurrency in 4..8
            )
            assertTrue("$ctx deviceMemoryGb must be in 4..8", p.deviceMemoryGb in 4..8)
            // canvasSeed is intentionally unconstrained: any Int (including
            // negatives) is a valid noise seed, so there is nothing to assert.
        }
    }

    // ------------------------------------------------------------------
    // ProxyConfig
    // ------------------------------------------------------------------

    @Test
    fun proxyConfigBlankHostIsDirectAndValid() {
        val blank = ProxyConfig() // defaults: HTTPS, host="", port=0
        assertNull(blank.validate())
        assertFalse(blank.isConfigured())
        assertNull(blank.toJavaProxy())
        assertEquals("Direct", blank.describe())

        val blankExplicit = ProxyConfig(scheme = "HTTP", host = "  ", port = 0)
        assertNull(blankExplicit.validate())
        assertFalse(blankExplicit.isConfigured())
        assertNull(blankExplicit.toJavaProxy())
    }

    @Test
    fun proxyConfigValidatesHostPortAndScheme() {
        // validate() only checks host-only shape, not IP semantics: a bogus
        // numeric host string is still a non-blank host and passes.
        val bogusIp = ProxyConfig(scheme = "HTTP", host = "256.256.256.256", port = 8080)
        assertNull(bogusIp.validate())
        assertTrue(bogusIp.isConfigured())

        // Host set but port missing/out of range -> port error.
        val portZero = ProxyConfig(scheme = "HTTP", host = "1.2.3.4", port = 0)
        val portZeroErr = portZero.validate()
        assertNotNull(portZeroErr)
        assertTrue("port 0 error must mention port: $portZeroErr", portZeroErr!!.contains("port"))
        assertFalse(portZero.isConfigured())

        val portTooBig = ProxyConfig(scheme = "HTTP", host = "1.2.3.4", port = 70000)
        val portTooBigErr = portTooBig.validate()
        assertNotNull(portTooBigErr)
        assertTrue("port 70000 error must mention port: $portTooBigErr", portTooBigErr!!.contains("port"))
        assertFalse(portTooBig.isConfigured())

        // Unsupported scheme (with an otherwise valid host/port so the
        // scheme check is the one that fires).
        val ftp = ProxyConfig(scheme = "FTP", host = "1.2.3.4", port = 8080)
        val ftpErr = ftp.validate()
        assertNotNull(ftpErr)
        assertTrue("FTP error must mention scheme: $ftpErr", ftpErr!!.contains("scheme"))

        // Host must be host-only: no scheme, path, spaces or embedded port.
        val schemeInHost = ProxyConfig(scheme = "HTTP", host = "http://x", port = 8080)
        assertNotNull(schemeInHost.validate())
        for (badHost in listOf("x/y", "x y", "x:8080")) {
            assertNotNull(
                "host '$badHost' must be rejected",
                ProxyConfig(scheme = "HTTP", host = badHost, port = 8080).validate()
            )
        }

        // Port set without a host is rejected.
        assertNotNull(ProxyConfig(scheme = "HTTP", host = "", port = 8080).validate())

        // Valid schemes, including case-insensitive input.
        assertNull(ProxyConfig(scheme = "HTTP", host = "127.0.0.1", port = 8080).validate())
        assertNull(ProxyConfig(scheme = "HTTPS", host = "127.0.0.1", port = 8443).validate())
        assertNull(ProxyConfig(scheme = "SOCKS5", host = "127.0.0.1", port = 1080).validate())
        assertNull(ProxyConfig(scheme = "http", host = "127.0.0.1", port = 8080).validate())
        assertNull(ProxyConfig(scheme = "socks5", host = "127.0.0.1", port = 1080).validate())
    }

    @Test
    fun proxyConfigParseHostPort() {
        assertEquals("1.2.3.4" to 8080, ProxyConfig.parseHostPort("1.2.3.4:8080"))
        assertEquals("example.com" to 3128, ProxyConfig.parseHostPort("example.com:3128"))
        assertEquals("host" to 8080, ProxyConfig.parseHostPort("  host:8080  "))

        assertNull(ProxyConfig.parseHostPort("host"))
        assertNull(ProxyConfig.parseHostPort("host:abc"))
        assertNull(ProxyConfig.parseHostPort(":8080"))
        assertNull(ProxyConfig.parseHostPort("host:99999"))
        assertNull(ProxyConfig.parseHostPort("host:0"))
        assertNull(ProxyConfig.parseHostPort("host:"))
        assertNull(ProxyConfig.parseHostPort(""))
        assertNull(ProxyConfig.parseHostPort(null))
    }

    @Test
    fun proxyConfigToJavaProxyTypes() {
        val http = ProxyConfig(scheme = "HTTP", host = "127.0.0.1", port = 8080)
        assertTrue(http.isConfigured())
        assertEquals(Proxy.Type.HTTP, http.toJavaProxy()?.type())

        // HTTPS maps onto the HTTP java.net.Proxy type (see SlotModels).
        val https = ProxyConfig(scheme = "HTTPS", host = "127.0.0.1", port = 8443)
        assertEquals(Proxy.Type.HTTP, https.toJavaProxy()?.type())

        val socks = ProxyConfig(scheme = "SOCKS5", host = "127.0.0.1", port = 1080)
        val socksProxy = socks.toJavaProxy()
        assertNotNull(socksProxy)
        assertEquals(Proxy.Type.SOCKS, socksProxy?.type())
        assertEquals(1080, (socksProxy!!.address() as java.net.InetSocketAddress).port)

        // Scheme matching is case-insensitive.
        val socksLower = ProxyConfig(scheme = "socks5", host = "127.0.0.1", port = 1080)
        assertEquals(Proxy.Type.SOCKS, socksLower.toJavaProxy()?.type())

        // Unconfigured configs produce no java.net.Proxy (direct connection).
        assertNull(ProxyConfig(host = "127.0.0.1", port = 0).toJavaProxy())
        assertNull(ProxyConfig(host = "", port = 8080).toJavaProxy())
    }

    // ------------------------------------------------------------------
    // SlotConfig
    // ------------------------------------------------------------------

    @Test
    fun slotConfigDefaultsAndDisplayTagPrecedence() {
        val def = SlotConfig()
        assertEquals(1, def.slot)
        assertEquals("", def.formId)
        assertEquals("", def.formName)
        assertEquals("", def.tag)
        assertEquals(0L, def.deviceSeed)
        assertFalse(def.pendingDeviceReset)
        assertEquals(ProxyConfig(), def.proxy)
        assertEquals("", def.displayTag())
        assertEquals("Fallback", def.displayTag("Fallback"))

        // tag wins over formName and fallback, and is trimmed.
        val tagged = SlotConfig(slot = 2, formName = "FormName", tag = "  MyTag  ")
        assertEquals(2, tagged.slot)
        assertEquals("MyTag", tagged.displayTag("Fallback"))
        assertEquals("MyTag", tagged.displayTag())

        // Blank/whitespace tag falls through to formName (trimmed).
        val formed = SlotConfig(slot = 3, formName = "  FormName  ", tag = "   ")
        assertEquals(3, formed.slot)
        assertEquals("FormName", formed.displayTag("Fallback"))

        // Both blank falls through to the fallback.
        val plain = SlotConfig(slot = 4)
        assertEquals(4, plain.slot)
        assertEquals("FB", plain.displayTag("FB"))
    }

    // ------------------------------------------------------------------
    // FingerprintScript (pure string tests)
    // ------------------------------------------------------------------

    @Test
    fun fingerprintScriptContainsRequiredAnchorsAndProfileValues() {
        val profile = DeviceProfileGenerator.generate(7)
        val js = FingerprintScript.build(profile)

        assertFalse("profile placeholder must be replaced", js.contains("__PROFILE_JSON__"))

        val anchors = listOf(
            "__qbFpInstalled",
            "__qbFpNoise",
            "__qbWebRtcStubbed",
            "mozRTCPeerConnection",
            "NotAllowedError",
            "37445",
            "37446",
            profile.gpuRenderer,
            profile.gpuVendor,
            profile.model,
            "webkitRTCPeerConnection",
            "userAgentData",
            "hardwareConcurrency",
            "deviceMemory",
            "webdriver",
            "getImageData",
            "toDataURL"
        )
        for (anchor in anchors) {
            assertTrue("fingerprint shim missing anchor: $anchor", js.contains(anchor))
        }
    }

    @Test
    fun fingerprintScriptIsDeterministicAndSeedSensitive() {
        val p7 = DeviceProfileGenerator.generate(7)
        val js7 = FingerprintScript.build(p7)

        // Same seed (fresh profile instance) and same profile -> identical JS.
        assertEquals(p7, DeviceProfileGenerator.generate(7))
        assertEquals(js7, FingerprintScript.build(DeviceProfileGenerator.generate(7)))
        assertEquals(js7, FingerprintScript.build(p7))
        assertTrue(js7.contains(p7.canvasSeed.toString()))

        // A different seed with a different canvasSeed must produce different JS.
        val other = (8L..64L).map { DeviceProfileGenerator.generate(it) }
            .first { it.canvasSeed != p7.canvasSeed }
        val jsOther = FingerprintScript.build(other)
        assertFalse("different canvasSeed must change the shim JS", js7 == jsOther)
        assertTrue(
            "other profile canvasSeed must appear in its JS",
            jsOther.contains(other.canvasSeed.toString())
        )
    }

    // ------------------------------------------------------------------
    // FingerprintScript (Node Mock-DOM)
    // ------------------------------------------------------------------

    private fun findNodeBinary(): File? {
        val explicit = File("/data/user/0/ai.antigem/files/usr/bin/node")
        if (explicit.exists() && explicit.canExecute()) return explicit
        val pathDirs = System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
        for (dir in pathDirs) {
            if (dir.isBlank()) continue
            val candidate = File(dir, "node")
            if (candidate.exists() && candidate.canExecute()) return candidate
        }
        return null
    }

    @Test
    fun fingerprintScriptNodeMockDomPatchesHold() {
        val foundNode = findNodeBinary()
        Assume.assumeTrue(
            "Node.js not available; FingerprintScript MockDOM harness skipped (not a pass)",
            foundNode != null
        )
        val nodeBin = foundNode!!

        val profile = DeviceProfileGenerator.generate(7)
        val shimFile = tempFolder.newFile("fingerprint_shim.js")
        shimFile.writeText(FingerprintScript.build(profile), Charsets.UTF_8)

        val checkProc = ProcessBuilder(nodeBin.absolutePath, "--check", shimFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        val checkOut = checkProc.inputStream.bufferedReader().readText()
        assertTrue(
            "node --check failed for fingerprint shim: $checkOut",
            checkProc.waitFor(10, TimeUnit.SECONDS)
        )
        assertEquals("node --check exit code for fingerprint shim: $checkOut", 0, checkProc.exitValue())

        val harnessFile = tempFolder.newFile("fingerprint_node_harness.js")
        harnessFile.writeText(buildFingerprintNodeHarnessJs(profile), Charsets.UTF_8)

        val proc = ProcessBuilder(nodeBin.absolutePath, harnessFile.absolutePath, shimFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        assertTrue("Node FingerprintScript harness timed out:\n$output", proc.waitFor(30, TimeUnit.SECONDS))
        assertEquals("Node FingerprintScript harness failed:\n$output", 0, proc.exitValue())
        assertTrue(
            "Expected ALL_FINGERPRINT_MOCK_CHECKS_PASS in output:\n$output",
            output.contains("ALL_FINGERPRINT_MOCK_CHECKS_PASS")
        )
    }

    private fun jsString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /**
     * Node harness: installs Mock-DOM globals BEFORE evaluating the shim in a
     * vm sandbox (sandbox.window === sandbox mirrors the browser's
     * window === globalThis, without clobbering Node's own built-in globals).
     * Navigator and Screen are deliberately left undefined in the sandbox so
     * the shim's typeof-guarded instance fallbacks are exercised. Expected
     * profile values are interpolated from the Kotlin-generated profile.
     * Prints PASS/FAIL per check and exits non-zero on any failure.
     */
    private fun buildFingerprintNodeHarnessJs(profile: DeviceProfile): String = """
const fs = require('fs');
const vm = require('vm');
const shimPath = process.argv[2];
const shim = fs.readFileSync(shimPath, 'utf8');
const EXPECTED = {
  hardwareConcurrency: ${profile.hardwareConcurrency},
  deviceMemoryGb: ${profile.deviceMemoryGb},
  maxTouchPoints: ${profile.maxTouchPoints},
  screenWidth: ${profile.screenWidth},
  screenHeight: ${profile.screenHeight},
  availWidth: ${profile.availWidth},
  availHeight: ${profile.availHeight},
  devicePixelRatio: ${profile.devicePixelRatio},
  gpuVendor: ${jsString(profile.gpuVendor)},
  gpuRenderer: ${jsString(profile.gpuRenderer)},
  model: ${jsString(profile.model)},
  userAgent: ${jsString(profile.userAgent)},
  chromeVersion: ${jsString(profile.chromeVersion)},
  canvasSeed: ${profile.canvasSeed}
};
let failures = 0;
function check(name, cond, detail) {
  if (cond) { console.log('PASS ' + name); }
  else { failures++; console.log('FAIL ' + name + (detail !== undefined ? ' :: ' + detail : '')); }
}
function detailOf(v) { try { return String(v); } catch (e) { return '<unprintable>'; } }
function errDetail(e) { return e && e.stack ? e.stack : detailOf(e); }

class CanvasRenderingContext2D {
  constructor(canvas) { this.canvas = canvas; }
  getImageData(x, y, w, h) {
    const d = new Uint8ClampedArray(w * h * 4);
    for (let i = 0; i < d.length; i++) d[i] = 100;
    return { data: d, width: w, height: h };
  }
  putImageData() {}
  drawImage() {}
}
class HTMLCanvasElement {
  constructor(tag) { this.width = 64; this.height = 32; this._tag = tag || 'orig'; this._ctx = null; }
  getContext(type) { if (!this._ctx) this._ctx = new CanvasRenderingContext2D(this); return this._ctx; }
  toDataURL(type) { return 'data:' + this._tag; }
}
class WebGLRenderingContext { getParameter(p) { return 'REAL_' + p; } }
class WebGL2RenderingContext { getParameter(p) { return 'REAL_' + p; } }
const SDP_SAMPLE = 'v=0\r\n' +
  'a=candidate:1 1 udp 2122260223 192.168.1.5 54321 typ host\r\n' +
  'a=candidate:2 1 udp 1686052607 8.8.8.8 54321 typ srflx raddr 192.168.1.5\r\n' +
  'a=candidate:3 1 udp 100 10.0.0.1 9 typ relay\r\n';
class RTCPeerConnection {
  constructor(opts) { this.opts = opts || {}; }
  createOffer() { return Promise.resolve({ type: 'offer', sdp: SDP_SAMPLE }); }
  createAnswer() { return Promise.resolve({ type: 'answer', sdp: SDP_SAMPLE }); }
}

const sandbox = {
  console: console,
  setTimeout: setTimeout, clearTimeout: clearTimeout,
  setInterval: setInterval, clearInterval: clearInterval,
  Promise: Promise,
  Uint8ClampedArray: Uint8ClampedArray, Uint8Array: Uint8Array, ArrayBuffer: ArrayBuffer,
  Object: Object, Array: Array, String: String, Number: Number, Boolean: Boolean,
  Math: Math, JSON: JSON, RegExp: RegExp, Date: Date, Set: Set, Map: Map, Symbol: Symbol,
  parseInt: parseInt, parseFloat: parseFloat, isNaN: isNaN, isFinite: isFinite,
  encodeURIComponent: encodeURIComponent, decodeURIComponent: decodeURIComponent
};
sandbox.window = sandbox;
sandbox.self = sandbox;
sandbox.top = sandbox;
sandbox.parent = sandbox;
sandbox.globalThis = sandbox;
sandbox.navigator = {};
sandbox.screen = { width: 999, height: 999, availWidth: 1, availHeight: 1 };
sandbox.location = { href: 'https://www.irctc.co.in/', protocol: 'https:', host: 'www.irctc.co.in' };
sandbox.document = { createElement: function(tag) { return new HTMLCanvasElement('copy'); } };
sandbox.HTMLCanvasElement = HTMLCanvasElement;
sandbox.CanvasRenderingContext2D = CanvasRenderingContext2D;
sandbox.WebGLRenderingContext = WebGLRenderingContext;
sandbox.WebGL2RenderingContext = WebGL2RenderingContext;
sandbox.RTCPeerConnection = RTCPeerConnection;
sandbox.webkitRTCPeerConnection = RTCPeerConnection;

try {
  vm.runInNewContext(shim, sandbox, { filename: 'fingerprint_shim.js' });
  check('shim evaluates without throwing', true);
} catch (e) {
  check('shim evaluates without throwing', false, errDetail(e));
  console.log('SLOT_FINGERPRINT_NODE_FAIL failures=' + failures);
  process.exit(1);
}

function ctxGlobal(expr) {
  try { return vm.runInContext(expr, sandbox); } catch (e) { return undefined; }
}

const windowObj = sandbox;
const navigatorObj = sandbox.navigator;
const screenObj = sandbox.screen;

async function main() {
  const installed = windowObj.__qbFpInstalled !== undefined ? windowObj.__qbFpInstalled : ctxGlobal('window.__qbFpInstalled');
  check('window.__qbFpInstalled===true', installed === true, detailOf(installed));
  const noiseFn = windowObj.__qbFpNoise !== undefined ? windowObj.__qbFpNoise : ctxGlobal('window.__qbFpNoise');
  check('window.__qbFpNoise is function', typeof noiseFn === 'function', typeof noiseFn);
  const webRtcStubbed = windowObj.__qbWebRtcStubbed !== undefined ? windowObj.__qbWebRtcStubbed : ctxGlobal('window.__qbWebRtcStubbed');
  check('window.__qbWebRtcStubbed===true', webRtcStubbed === true, detailOf(webRtcStubbed));

  check('navigator.hardwareConcurrency', navigatorObj.hardwareConcurrency === EXPECTED.hardwareConcurrency, detailOf(navigatorObj.hardwareConcurrency));
  check('navigator.deviceMemory', navigatorObj.deviceMemory === EXPECTED.deviceMemoryGb, detailOf(navigatorObj.deviceMemory));
  check('navigator.maxTouchPoints', navigatorObj.maxTouchPoints === EXPECTED.maxTouchPoints, detailOf(navigatorObj.maxTouchPoints));
  check('navigator.webdriver===false', navigatorObj.webdriver === false, detailOf(navigatorObj.webdriver));
  check('navigator.userAgent matches profile UA exactly', navigatorObj.userAgent === EXPECTED.userAgent, detailOf(navigatorObj.userAgent));
  check('navigator.appVersion is UA minus Mozilla/', navigatorObj.appVersion === String(EXPECTED.userAgent).replace(/^Mozilla\//, ''), detailOf(navigatorObj.appVersion));
  check('navigator.userAgent has no ; wv) token', typeof navigatorObj.userAgent === 'string' && navigatorObj.userAgent.indexOf('; wv)') === -1, detailOf(navigatorObj.userAgent));

  check('screen.width', screenObj.width === EXPECTED.screenWidth, detailOf(screenObj.width));
  check('screen.height', screenObj.height === EXPECTED.screenHeight, detailOf(screenObj.height));
  check('screen.availWidth', screenObj.availWidth === EXPECTED.availWidth, detailOf(screenObj.availWidth));
  check('screen.availHeight', screenObj.availHeight === EXPECTED.availHeight, detailOf(screenObj.availHeight));

  const dpr = windowObj.devicePixelRatio !== undefined ? windowObj.devicePixelRatio : ctxGlobal('window.devicePixelRatio');
  check('window.devicePixelRatio', dpr === EXPECTED.devicePixelRatio, detailOf(dpr));

  try {
    const gl = new sandbox.WebGLRenderingContext();
    check('WebGL getParameter(37445)===gpuVendor', gl.getParameter(37445) === EXPECTED.gpuVendor, detailOf(gl.getParameter(37445)));
    check('WebGL getParameter(37446)===gpuRenderer', gl.getParameter(37446) === EXPECTED.gpuRenderer, detailOf(gl.getParameter(37446)));
    check('WebGL getParameter(1234) passes through to real', gl.getParameter(1234) === 'REAL_1234', detailOf(gl.getParameter(1234)));
  } catch (e) {
    check('WebGL mocks do not throw', false, errDetail(e));
  }

  try {
    const CanvasCtor = sandbox.HTMLCanvasElement;
    const small = new CanvasCtor('origSmall');
    small.width = 64;
    small.height = 32;
    const ctx = small.getContext('2d');
    check('canvas 2d context present', !!ctx);
    const img1 = ctx.getImageData(0, 0, 64, 32);
    const img2 = ctx.getImageData(0, 0, 64, 32);
    check('canvas getImageData length', !!(img1 && img1.data && img1.data.length === 64 * 32 * 4), detailOf(img1 && img1.data && img1.data.length));
    let alphaOk = true;
    let rangeOk = true;
    let deterministic = true;
    let anyNoise = false;
    if (img1 && img2 && img1.data && img2.data) {
      for (let i = 0; i < img1.data.length; i++) {
        const ch = i % 4;
        if (ch === 3) { if (img1.data[i] !== 100) alphaOk = false; }
        else {
          const v = img1.data[i];
          if (v < 99 || v > 101) rangeOk = false;
          if (v !== 100) anyNoise = true;
        }
        if (img1.data[i] !== img2.data[i]) deterministic = false;
      }
    } else { alphaOk = false; rangeOk = false; deterministic = false; }
    check('canvas alpha untouched (100)', alphaOk);
    check('canvas RGB noise within +-1 of 100', rangeOk);
    check('canvas noise deterministic across calls', deterministic);
    check('canvas noise present (some RGB != 100)', anyNoise);

    let smallUrl = null;
    let smallErr = null;
    try { smallUrl = small.toDataURL(); } catch (e) { smallErr = e; }
    check('small canvas toDataURL does not throw', smallErr === null, errDetail(smallErr));
    check('small canvas toDataURL starts with data:', typeof smallUrl === 'string' && smallUrl.indexOf('data:') === 0, detailOf(smallUrl));
    check('small canvas toDataURL uses noisy copy', smallUrl === 'data:copy', detailOf(smallUrl));

    const large = new CanvasCtor('origLarge');
    large.width = 600;
    large.height = 600;
    let largeUrl = null;
    try { largeUrl = large.toDataURL(); } catch (e) { largeUrl = 'THREW ' + errDetail(e); }
    check('large canvas toDataURL unchanged', largeUrl === 'data:origLarge', detailOf(largeUrl));
  } catch (e) {
    check('canvas mocks do not throw', false, errDetail(e));
  }

  try {
    let RTCWrapper = sandbox.RTCPeerConnection;
    const viaCtx = ctxGlobal('window.RTCPeerConnection');
    if (typeof viaCtx === 'function') RTCWrapper = viaCtx;
    const pc = new RTCWrapper({ iceServers: [{ urls: 'stun:x' }] });
    check('RTC hard-stub constructs', !!pc);
    let offerErr = null;
    try { await pc.createOffer(); } catch (e) { offerErr = e; }
    check('RTC createOffer rejects NotAllowedError', !!(offerErr && offerErr.name === 'NotAllowedError'), errDetail(offerErr));
    let ansErr = null;
    try { await pc.createAnswer(); } catch (e) { ansErr = e; }
    check('RTC createAnswer rejects NotAllowedError', !!(ansErr && ansErr.name === 'NotAllowedError'), errDetail(ansErr));
    let dcErr = null;
    try { pc.createDataChannel('x'); } catch (e) { dcErr = e; }
    check('RTC createDataChannel throws NotAllowedError', !!(dcErr && dcErr.name === 'NotAllowedError'), errDetail(dcErr));
    check('RTC stub getSenders empty', Array.isArray(pc.getSenders()) && pc.getSenders().length === 0);
    check('RTC stub getStats resolves empty', !!(await pc.getStats()));
    try { pc.close(); } catch (e) { check('RTC stub close does not throw', false, errDetail(e)); }
    const md = navigatorObj.mediaDevices;
    if (md && typeof md.getUserMedia === 'function') {
      let guErr = null;
      try { await md.getUserMedia({ video: true }); } catch (e) { guErr = e; }
      check('mediaDevices.getUserMedia rejects NotAllowedError', !!(guErr && guErr.name === 'NotAllowedError'), errDetail(guErr));
    }
  } catch (e) {
    check('WebRTC mocks do not throw', false, errDetail(e));
  }

  try {
    const uad = navigatorObj.userAgentData;
    check('navigator.userAgentData present', !!uad, typeof uad);
    if (uad) {
      check('userAgentData.mobile===true', uad.mobile === true, detailOf(uad.mobile));
      check('userAgentData.platform Android', uad.platform === 'Android', detailOf(uad.platform));
      const b0 = uad.brands && uad.brands[0];
      check('userAgentData.brands[0].version===chromeVersion', !!(b0 && b0.version === EXPECTED.chromeVersion), detailOf(b0 && b0.version));
      const he = await uad.getHighEntropyValues(['model', 'platformVersion']);
      check('getHighEntropyValues model', !!(he && he.model === EXPECTED.model), detailOf(he && he.model));
    }
  } catch (e) {
    check('userAgentData mocks do not throw', false, errDetail(e));
  }

  if (failures > 0) {
    console.log('SLOT_FINGERPRINT_NODE_FAIL failures=' + failures);
    process.exit(1);
  }
  console.log('ALL_FINGERPRINT_MOCK_CHECKS_PASS');
  process.exit(0);
}

main().catch(function(e) {
  console.log('FAIL harness threw :: ' + errDetail(e));
  console.log('SLOT_FINGERPRINT_NODE_FAIL failures=' + (failures + 1));
  process.exit(1);
});
""".trimIndent()
}
