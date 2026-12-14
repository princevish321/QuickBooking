package com.quickbooking.app.ui.webview

import com.google.gson.Gson
import com.quickbooking.app.data.model.DeviceProfile

/**
 * Document-start fingerprint/WebRTC shim for slot WebViews.
 *
 * Every patch is feature-checked and wrapped so a failure can never break the
 * host page (IRCTC Angular/captcha). Canvas noise applies only to small
 * (<=512px) canvases; large UI/captcha canvases are left untouched.
 */
object FingerprintScript {

    private val gson = Gson()

    fun build(profile: DeviceProfile): String {
        val profileMap = linkedMapOf<String, Any?>(
            "seed" to profile.seed,
            "model" to profile.model,
            "androidVersion" to profile.androidVersion,
            "chromeVersion" to profile.chromeVersion,
            "userAgent" to profile.userAgent,
            "screenWidth" to profile.screenWidth,
            "screenHeight" to profile.screenHeight,
            "availWidth" to profile.availWidth,
            "availHeight" to profile.availHeight,
            "devicePixelRatio" to profile.devicePixelRatio,
            "hardwareConcurrency" to profile.hardwareConcurrency,
            "deviceMemoryGb" to profile.deviceMemoryGb,
            "maxTouchPoints" to profile.maxTouchPoints,
            "gpuVendor" to profile.gpuVendor,
            "gpuRenderer" to profile.gpuRenderer,
            "canvasSeed" to profile.canvasSeed
        )
        val json = gson.toJson(profileMap)
        return JS_TEMPLATE.replace("__PROFILE_JSON__", json)
    }

    private val JS_TEMPLATE = """(function() {
  if (window.__qbFpInstalled) return;
  try { Object.defineProperty(window, '__qbFpInstalled', { value: true, configurable: true }); } catch (e) { try { window.__qbFpInstalled = true; } catch (e2) {} }
  var P = __PROFILE_JSON__;
  var suppressCanvasNoise = false;
  function def(obj, key, val) { try { Object.defineProperty(obj, key, { value: val, configurable: true, enumerable: true, writable: true }); } catch (e) { try { obj[key] = val; } catch (e2) {} } }
  function defGet(obj, key, fn) { try { Object.defineProperty(obj, key, { get: fn, configurable: true, enumerable: true }); } catch (e) {} }
  function nz(i) { var x = ((P.canvasSeed >>> 0) ^ Math.imul(i + 1, 2654435761)) >>> 0; x ^= (x >>> 13); x = Math.imul(x, 0x5bd1e995) >>> 0; x ^= (x >>> 15); return ((x >>> 0) % 3) - 1; }
  function clamp(v) { if (v < 0) return 0; if (v > 255) return 255; return v; }
  function isSmall(c) { return !!(c && c.width > 0 && c.height > 0 && c.width <= 512 && c.height <= 512); }
  function tweak(data) { if (!data) return; for (var i = 0; i < data.length; i += 4) { data[i] = clamp(data[i] + nz(i)); data[i + 1] = clamp(data[i + 1] + nz(i + 1)); data[i + 2] = clamp(data[i + 2] + nz(i + 2)); } }
  try { window.__qbFpNoise = nz; } catch (e) {}
  try {
    var navProto = (typeof Navigator !== 'undefined' && Navigator.prototype) ? Navigator.prototype : null;
    var navRoot = null;
    try { if (typeof navigator !== 'undefined' && navigator) navRoot = navigator; } catch (eNav) {}
    if (!navRoot) { try { if (window && window.navigator) navRoot = window.navigator; } catch (eNav2) {} }
    var navT = navProto || navRoot;
    if (navT) {
      defGet(navT, 'hardwareConcurrency', function() { return P.hardwareConcurrency; });
      defGet(navT, 'deviceMemory', function() { return P.deviceMemoryGb; });
      defGet(navT, 'maxTouchPoints', function() { return P.maxTouchPoints; });
      defGet(navT, 'webdriver', function() { return false; });
      defGet(navT, 'platform', function() { return 'Linux armv8l'; });
      // Match the native settings.userAgentString exactly (no "; wv)" token):
      // Akamai flags header-vs-JS UA mismatches. appVersion is UA minus "Mozilla/".
      defGet(navT, 'userAgent', function() { return P.userAgent; });
      defGet(navT, 'appVersion', function() { return String(P.userAgent || '').replace(/^Mozilla\//, ''); });
    }
  } catch (e) {}
  try {
    var navForUa = null;
    try { if (typeof navigator !== 'undefined' && navigator) navForUa = navigator; } catch (eNav3) {}
    if (!navForUa) { try { if (window && window.navigator) navForUa = window.navigator; } catch (eNav4) {} }
    if (navForUa) {
      var cv = String(P.chromeVersion || '126');
      var brands = [{ brand: 'Google Chrome', version: cv }, { brand: 'Chromium', version: cv }, { brand: 'Not A;Brand', version: '99' }];
      var uaData = {
        brands: brands,
        mobile: true,
        platform: 'Android',
        getHighEntropyValues: function(hints) {
          return Promise.resolve().then(function() {
            var r = { brands: brands, mobile: true, platform: 'Android' };
            var h = hints || [];
            if (h.indexOf('architecture') >= 0) r.architecture = 'arm';
            if (h.indexOf('bitness') >= 0) r.bitness = '64';
            if (h.indexOf('model') >= 0) r.model = P.model || '';
            if (h.indexOf('platformVersion') >= 0) r.platformVersion = String(P.androidVersion || '14') + '.0.0';
            if (h.indexOf('uaFullVersion') >= 0) r.uaFullVersion = cv + '.0.0.0.0';
            if (h.indexOf('fullVersionList') >= 0) r.fullVersionList = brands.map(function(b) { return { brand: b.brand, version: b.brand === 'Not A;Brand' ? '99.0.0.0' : (cv + '.0.0.0.0') }; });
            return r;
          });
        },
        toJSON: function() { return { brands: brands, mobile: true, platform: 'Android' }; }
      };
      def(navForUa, 'userAgentData', uaData);
    }
  } catch (e) {}
  try {
    var screenRoot = null;
    try { if (typeof screen !== 'undefined' && screen) screenRoot = screen; } catch (eScr) {}
    if (!screenRoot) { try { if (window && window.screen) screenRoot = window.screen; } catch (eScr2) {} }
    if (screenRoot) {
      var sT = (typeof Screen !== 'undefined' && Screen.prototype) ? Screen.prototype : screenRoot;
      defGet(sT, 'width', function() { return P.screenWidth; });
      defGet(sT, 'height', function() { return P.screenHeight; });
      defGet(sT, 'availWidth', function() { return P.availWidth; });
      defGet(sT, 'availHeight', function() { return P.availHeight; });
      defGet(sT, 'colorDepth', function() { return 24; });
    }
  } catch (e) {}
  try { defGet(window, 'devicePixelRatio', function() { return P.devicePixelRatio; }); } catch (e) {}
  try {
    function patchGL(Proto) {
      if (!Proto || !Proto.prototype || !Proto.prototype.getParameter) return;
      var orig = Proto.prototype.getParameter;
      Proto.prototype.getParameter = function(p) {
        try { if (p === 37445) return P.gpuVendor; if (p === 37446) return P.gpuRenderer; } catch (e) {}
        return orig.apply(this, arguments);
      };
    }
    if (typeof WebGLRenderingContext !== 'undefined') patchGL(WebGLRenderingContext);
    if (typeof WebGL2RenderingContext !== 'undefined') patchGL(WebGL2RenderingContext);
  } catch (e) {}
  try {
    if (typeof CanvasRenderingContext2D !== 'undefined' && CanvasRenderingContext2D.prototype && typeof CanvasRenderingContext2D.prototype.getImageData === 'function') {
      var origGetImageData = CanvasRenderingContext2D.prototype.getImageData;
      CanvasRenderingContext2D.prototype.getImageData = function() {
        var res = origGetImageData.apply(this, arguments);
        try {
          var cnv = (this && this.canvas) ? this.canvas : null;
          if (!suppressCanvasNoise && isSmall(cnv) && res && res.data) tweak(res.data);
        } catch (e) {}
        return res;
      };
    }
  } catch (e) {}
  try {
    if (typeof HTMLCanvasElement !== 'undefined' && HTMLCanvasElement.prototype && typeof HTMLCanvasElement.prototype.toDataURL === 'function') {
      var origToDataURL = HTMLCanvasElement.prototype.toDataURL;
      HTMLCanvasElement.prototype.toDataURL = function() {
        if (!isSmall(this)) return origToDataURL.apply(this, arguments);
        try {
          var copy = document.createElement('canvas');
          copy.width = this.width;
          copy.height = this.height;
          var cctx = copy.getContext('2d');
          if (!cctx || typeof cctx.drawImage !== 'function' || typeof cctx.getImageData !== 'function' || typeof cctx.putImageData !== 'function') {
            return origToDataURL.apply(this, arguments);
          }
          cctx.drawImage(this, 0, 0);
          suppressCanvasNoise = true;
          var id;
          try { id = cctx.getImageData(0, 0, copy.width, copy.height); } finally { suppressCanvasNoise = false; }
          if (!id || !id.data) return origToDataURL.apply(this, arguments);
          tweak(id.data);
          cctx.putImageData(id, 0, 0);
          return origToDataURL.apply(copy, arguments);
        } catch (e) {
          return origToDataURL.apply(this, arguments);
        }
      };
    }
  } catch (e) {}
  try {
    // Hard-stub WebRTC: no RTCPeerConnection at all, so neither local nor
    // public IPs can leak around a slot proxy. IRCTC does not use WebRTC.
    function notAllowedError() {
      try { return new DOMException('NotAllowedError', 'NotAllowedError'); } catch (e) {
        try { var x = new Error('NotAllowedError'); x.name = 'NotAllowedError'; return x; } catch (e2) { return 'NotAllowedError'; }
      }
    }
    function rejectNotAllowed() { return Promise.reject(notAllowedError()); }
    function RtcStub() {}
    try {
      RtcStub.prototype.addEventListener = function() {};
      RtcStub.prototype.removeEventListener = function() {};
      RtcStub.prototype.dispatchEvent = function() { return true; };
      RtcStub.prototype.addTrack = function() { return null; };
      RtcStub.prototype.removeTrack = function() {};
      RtcStub.prototype.getSenders = function() { return []; };
      RtcStub.prototype.getReceivers = function() { return []; };
      RtcStub.prototype.getTransceivers = function() { return []; };
      RtcStub.prototype.createOffer = function() { return rejectNotAllowed(); };
      RtcStub.prototype.createAnswer = function() { return rejectNotAllowed(); };
      RtcStub.prototype.setLocalDescription = function() { return rejectNotAllowed(); };
      RtcStub.prototype.setRemoteDescription = function() { return rejectNotAllowed(); };
      RtcStub.prototype.addIceCandidate = function() { return rejectNotAllowed(); };
      RtcStub.prototype.createDataChannel = function() { throw notAllowedError(); };
      RtcStub.prototype.getStats = function() { try { return Promise.resolve(new Map()); } catch (e) { return rejectNotAllowed(); } };
      RtcStub.prototype.close = function() {};
      try { RtcStub.prototype.iceGatheringState = 'complete'; } catch (e) {}
      try { RtcStub.prototype.iceConnectionState = 'closed'; } catch (e) {}
      try { RtcStub.prototype.signalingState = 'closed'; } catch (e) {}
    } catch (e) {}
    def(window, 'RTCPeerConnection', RtcStub);
    def(window, 'webkitRTCPeerConnection', RtcStub);
    def(window, 'mozRTCPeerConnection', RtcStub);
    try { window.__qbWebRtcStubbed = true; } catch (e) {}
    try {
      var md = (typeof navigator !== 'undefined') ? navigator.mediaDevices : null;
      if (md) { try { md.getUserMedia = function() { return rejectNotAllowed(); }; } catch (e) {} }
    } catch (e) {}
  } catch (e) {}
})();"""
}
