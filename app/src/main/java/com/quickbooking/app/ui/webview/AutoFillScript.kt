package com.quickbooking.app.ui.webview

object AutoFillScript {

    fun build(payload: WebBookingPayload): String {
        val payloadJson = BookingPayloadBuilder.toJson(payload)
        return """
(function() {
  'use strict';
  var DATA = $payloadJson;
  var INVALID_TRAINS = new Set(['', 'SEARCH', 'AUTO', 'NONE', 'NULL']);
  var CLASS_NAMES = {
    '1A': ['AC FIRST CLASS', 'FIRST AC', '(1A)'],
    '2A': ['AC 2 TIER', '2 TIER', '(2A)'],
    '3A': ['AC 3 TIER', '3 TIER', '(3A)'],
    '3E': ['AC 3 ECONOMY', '3 ECONOMY', '(3E)'],
    'SL': ['SLEEPER', '(SL)'],
    'CC': ['AC CHAIR CAR', 'CHAIR CAR', '(CC)'],
    'EC': ['EXEC. CHAIR CAR', 'EXECUTIVE CHAIR', '(EC)'],
    '2S': ['SECOND SITTING', '(2S)'],
    'FC': ['FIRST CLASS', '(FC)'],
    'EA': ['ANUBHUTI CLASS', '(EA)'],
    'EV': ['VISTADOME AC', '(EV)'],
    'VS': ['VISTADOME NON AC', '(VS)'],
    'VC': ['VISTADOME CHAIR CAR', '(VC)']
  };

  if (!window.__qbState) {
    window.__qbState = {
      gen: 0,
      running: false,
      halted: false,
      haltReason: '',
      overlaySignaled: false,
      loginOpened: false,
      lastLoginAttemptMs: 0,
      loginAttemptCount: 0,
      loginGiveUp: false,
      bootLogged: false,
      credsFilled: false,
      captchaFocused: false,
      captchaAttentionSent: false,
      captchaLastValue: '',
      captchaStableSinceMs: 0,
      signInClicked: false,
      ipIssueKey: '',
      pleaseWaitSinceMs: 0,
      stuckSentFor: 0,
      loginDialogWasAbsent: false,
      loginDoneLogged: false,
      journeyStarted: false,
      journeyAttempts: 0,
      journeyDone: false,
      searchClicked: false,
      searchClickedAtMs: 0,
      trainSelected: false,
      classClickedAtMs: 0,
      avlBoxClickedAtMs: 0,
      bookClicked: false,
      bookClickedAtMs: 0,
      bookNowCooldownUntilMs: 0,
      bookNowAcceptClicked: false,
      confirmDialogSeen: false,
      confirmDialogHandledAtMs: 0,
      bookClickCount: 0,
      avlWaitingScheduled: false,
      avlTimerDone: false,
      passengerFilled: false,
      passengerContinueClicked: false,
      payModeAttempts: 0,
      payModeRetryAtMs: 0,
      payModeVerified: false,
      payModeLabel: '',
      stallSinceMs: 0,
      stallEmitted: false,
      stopRefreshClicked: false,
      retryAtMs: 0,
      reviewHandled: false,
      reviewCaptchaFocused: false,
      reviewCaptchaLastValue: '',
      reviewCaptchaStableSinceMs: 0,
      reviewCaptchaSubmittedVal: '',
      infantAddClickedAtMs: 0,
      reviewContinueClicked: false,
      paymentMethodClicked: false,
      paymentAttentionSent: false,
      paymentPageSeenMs: 0,
      paymentDelayDiag: false,
      paymentCatClicked: false,
      paymentCatLabel: '',
      paymentWaitStartMs: 0,
      gatewayFilled: false,
      gatewaySubmitted: false,
      gatewayAttentionSent: false,
      gatewayIncompleteAttentionSent: false,
      gatewayUpiAppClicked: false,
      gatewayDiagSent: false,
      mobikwikLoginClicked: false,
      amazonEmailFilled: false,
      amazonPasswordFilled: false,
      amazonPayClicked: false,
      walletGatewayAttentionSent: false,
      paymentOutcomeKind: '',
      paytmUpiOptionClicked: false,
      paytmUpiAppClicked: false,
      paytmUpiIdOptionClicked: false,
      paytmUpiIdRadioClicked: false,
      paytmUpiIdRadio: null,
      phonepeAppClicked: false,
      phonepeCollectFilled: false,
      phonepeVerifyClicked: false,
      phonepeProceedClicked: false,
      lastStage: '',
      lastAvl: '',
      diagSent: {},
      missingReported: {},
      timerInterval: null,
      elapsedSec: 0,
      qbCaptchaSig: '',
      qbFallbackIdx: 0,
      qbBackupOrder: null,
      qbFallbackEmittedKey: '',
      qbTrainMissingSinceMs: 0,
      sessionExpiredKey: '',
      qbFareGuardKey: '',
      passengerCaptchaFocused: false,
      notYetRetryTimer: null,
      notYetRetryStartedAtMs: 0,
      irctcClockEl: null,
      irctcClockObserver: null,
      irctcClockApiLastMs: 0,
      irctcClockApiSentAtMs: 0
    };
  }
  var S = window.__qbState;
  if (!S.diagSent) S.diagSent = {};
  if (!S.missingReported) S.missingReported = {};
  if (typeof S.bookNowCooldownUntilMs !== 'number') S.bookNowCooldownUntilMs = 0;
  if (typeof S.bookNowAcceptClicked !== 'boolean') S.bookNowAcceptClicked = false;
  if (typeof S.confirmDialogSeen !== 'boolean') S.confirmDialogSeen = false;
  if (typeof S.confirmDialogHandledAtMs !== 'number') S.confirmDialogHandledAtMs = 0;
  if (typeof S.bookClickCount !== 'number') S.bookClickCount = 0;
  if (typeof S.paymentPageSeenMs !== 'number') S.paymentPageSeenMs = 0;
  if (typeof S.paymentWaitStartMs !== 'number') S.paymentWaitStartMs = 0;
  if (typeof S.paymentAttentionSent !== 'boolean') S.paymentAttentionSent = false;
  if (typeof S.gatewayFilled !== 'boolean') S.gatewayFilled = false;
  if (typeof S.gatewaySubmitted !== 'boolean') S.gatewaySubmitted = false;
  if (typeof S.gatewayAttentionSent !== 'boolean') S.gatewayAttentionSent = false;
  if (typeof S.paymentOutcomeKind !== 'string') S.paymentOutcomeKind = '';
  if (typeof S.mobikwikLoginClicked !== 'boolean') S.mobikwikLoginClicked = false;
  if (typeof S.amazonEmailFilled !== 'boolean') S.amazonEmailFilled = false;
  if (typeof S.amazonPasswordFilled !== 'boolean') S.amazonPasswordFilled = false;
  if (typeof S.amazonPayClicked !== 'boolean') S.amazonPayClicked = false;
  if (typeof S.walletGatewayAttentionSent !== 'boolean') S.walletGatewayAttentionSent = false;
  if (typeof S.paytmUpiOptionClicked !== 'boolean') S.paytmUpiOptionClicked = false;
  if (typeof S.paytmUpiAppClicked !== 'boolean') S.paytmUpiAppClicked = false;
  if (typeof S.paytmUpiIdOptionClicked !== 'boolean') S.paytmUpiIdOptionClicked = false;
  if (typeof S.paytmUpiIdRadioClicked !== 'boolean') S.paytmUpiIdRadioClicked = false;
  if (typeof S.phonepeAppClicked !== 'boolean') S.phonepeAppClicked = false;
  if (typeof S.phonepeCollectFilled !== 'boolean') S.phonepeCollectFilled = false;
  if (typeof S.phonepeVerifyClicked !== 'boolean') S.phonepeVerifyClicked = false;
  if (typeof S.phonepeProceedClicked !== 'boolean') S.phonepeProceedClicked = false;
  if (typeof S.loginDialogWasAbsent !== 'boolean') S.loginDialogWasAbsent = false;
  if (typeof S.reviewCaptchaLastValue !== 'string') S.reviewCaptchaLastValue = '';
  if (typeof S.reviewCaptchaStableSinceMs !== 'number') S.reviewCaptchaStableSinceMs = 0;
  if (typeof S.reviewCaptchaSubmittedVal !== 'string') S.reviewCaptchaSubmittedVal = '';
  if (typeof S.infantAddClickedAtMs !== 'number') S.infantAddClickedAtMs = 0;
  if (typeof S.qbCaptchaSig !== 'string') S.qbCaptchaSig = '';
  if (typeof S.qbFallbackIdx !== 'number') S.qbFallbackIdx = 0;
  if (typeof S.qbFallbackEmittedKey !== 'string') S.qbFallbackEmittedKey = '';
  if (typeof S.qbTrainMissingSinceMs !== 'number') S.qbTrainMissingSinceMs = 0;
  if (typeof S.sessionExpiredKey !== 'string') S.sessionExpiredKey = '';
  if (typeof S.qbFareGuardKey !== 'string') S.qbFareGuardKey = '';
  if (typeof S.passengerCaptchaFocused !== 'boolean') S.passengerCaptchaFocused = false;
  if (typeof S.notYetRetryTimer === 'undefined') S.notYetRetryTimer = null;
  if (typeof S.notYetRetryStartedAtMs !== 'number') S.notYetRetryStartedAtMs = 0;
  if (typeof S.irctcClockEl === 'undefined') S.irctcClockEl = null;
  if (typeof S.irctcClockObserver === 'undefined') S.irctcClockObserver = null;
  if (typeof S.irctcClockApiLastMs !== 'number') S.irctcClockApiLastMs = 0;
  if (typeof S.irctcClockApiSentAtMs !== 'number') S.irctcClockApiSentAtMs = 0;
  S.gen = (S.gen || 0) + 1;
  var MY_GEN = S.gen;
  // Clear any fast-retry timer left by a previous generation (its callback
  // would also self-clear on gen mismatch, this just stops it immediately).
  try { if (S.notYetRetryTimer != null && typeof clearInterval === 'function') clearInterval(S.notYetRetryTimer); } catch (eBootRetry) {}
  S.notYetRetryTimer = null;
  S.notYetRetryStartedAtMs = 0;
  // Disconnect any clock MutationObserver from a previous generation; the new
  // generation re-finds and re-attaches it via the periodic clock scan below.
  try { if (S.irctcClockObserver != null && typeof S.irctcClockObserver.disconnect === 'function') S.irctcClockObserver.disconnect(); } catch (eBootClock) {}
  S.irctcClockObserver = null;
  S.irctcClockEl = null;
  S.running = false;
  window.__qbPaused = false;
  S.halted = false;

  function emit(type, payload) {
    var msg = payload == null ? '' : String(payload);
    var t = String(type || '');
    var delivered = false;
    try {
      if (window.QbBridge) {
        if (typeof window.QbBridge.post === 'function') {
          window.QbBridge.post(t, msg);
          delivered = true;
        } else if (typeof window.QbBridge.onEvent === 'function') {
          window.QbBridge.onEvent(t, msg);
          delivered = true;
        }
      }
    } catch (e) {
      delivered = false;
    }
    if (!delivered) {
      try {
        var cfn = (console && (console.warn || console.info || console.log)) ? (console.warn || console.info || console.log) : null;
        if (cfn) cfn.call(console, '__QB_EVT__:' + JSON.stringify({ t: t, p: msg }));
      } catch (e2) {}
    }
  }

  function log(msg) {
    emit('log', msg);
  }

  function setStage(stage, msg) {
    var key = stage + '|' + msg;
    if (S.lastStage !== key) {
      S.lastStage = key;
      emit('stage', key);
    }
  }

  function halt(reason) {
    if (S.halted && S.haltReason === reason) return;
    S.halted = true;
    S.haltReason = reason;
    window.__qbPaused = true;
    emit('halted', reason);
  }

  function getCurrentHref() {
    if (window.location && window.location.href) return String(window.location.href).toLowerCase();
    if (document.location && document.location.href) return String(document.location.href).toLowerCase();
    return '';
  }

  function emitDiag(stage, status, detail) {
    var st = String(stage || '');
    var stCode = String(status || 'INFO');
    var det = String(detail == null ? '' : detail);
    var key = st + '|' + stCode + '|' + det;
    if (!S.diagSent) S.diagSent = {};
    if (S.diagSent[key]) return;
    S.diagSent[key] = true;
    try {
      emit('diag', JSON.stringify({ s: st, st: stCode, d: det, url: getCurrentHref() }));
    } catch (e) {}
  }

  function reportMissingSelector(stage, selectorDesc) {
    var st = String(stage || '');
    var desc = String(selectorDesc || '');
    var key = st + '|' + desc;
    if (!S.missingReported) S.missingReported = {};
    if (S.missingReported[key]) return;
    S.missingReported[key] = true;
    emitDiag(st, 'FAIL', 'Missing selector: ' + desc);
  }

  // ---- Tatkal speed suite: dry-run, backup fallback, captcha magnifier ----
  // All additive/default-off: with DATA.dryRun falsy and no backup classes/train
  // configured, every helper below is a no-op and existing flows are untouched.
  function qbIsDryRun() {
    return !!(DATA && DATA.dryRun === true);
  }

  // Dry-run success halt: records PASS, notifies Kotlin, and halts WITHOUT ever
  // clicking Pay & Book / a gateway submit. Callers gate this at the exact
  // existing click sites, after the existing sub-choice verification gate.
  function qbDryRunHalt(detail) {
    emitDiag('DRY_RUN', 'PASS', detail || 'Dry-run: reached Pay & Book — payment NOT triggered');
    try {
      emit('dry_run', JSON.stringify({ url: getCurrentHref(), reason: detail || 'pay_book' }));
    } catch (e) {}
    halt('Dry-run: reached Pay & Book — payment NOT triggered');
  }

  function qbIsUnavailableAvl(txt) {
    var t = upper(txt || '');
    if (!t) return false;
    return t.indexOf('NOT AVAILABLE') !== -1 || t.indexOf('REGRET') !== -1 ||
      t.indexOf('NO MORE BOOKING') !== -1 ||
      /(^|\s|-|:)(RLWL|PQWL|TQWL|GNWL|WL)\s*-?\d*/.test(t);
  }

  function qbFallbackConfigured() {
    var hasClasses = !!(DATA.backupClasses && DATA.backupClasses.length);
    var bt = upper(DATA.backupTrainNumber || '');
    var hasTrain = !!bt && bt !== upper(DATA.trainNumber || '');
    return hasClasses || hasTrain;
  }

  // Snapshot the ordered backup classes once (DATA.travelClass mutates as we
  // switch classes, so the walking order must not be recomputed from it).
  function qbBackupOrder() {
    if (!S.qbBackupOrder) {
      var raw = (DATA.backupClasses && DATA.backupClasses.length) ? DATA.backupClasses : [];
      var out = [];
      for (var i = 0; i < raw.length; i++) {
        var c = upper(raw[i] || '');
        if (c && out.indexOf(c) === -1) out.push(c);
      }
      S.qbBackupOrder = out;
    }
    return S.qbBackupOrder;
  }

  async function qbTryNextBackupClass(card) {
    var order = qbBackupOrder();
    while ((S.qbFallbackIdx || 0) < order.length) {
      var cls = order[S.qbFallbackIdx];
      S.qbFallbackIdx++;
      if (cls === upper(DATA.travelClass || '')) continue;
      var tile = findLeafClassTile(card, cls);
      if (!tile) continue;
      clickEl(tile);
      await sleep(600);
      if (S.gen !== MY_GEN) return null;
      DATA.travelClass = cls;
      S.trainSelected = true;
      S.classClickedAtMs = Date.now();
      S.avlBoxClickedAtMs = 0;
      S.bookClicked = false;
      S.bookClickedAtMs = 0;
      log('Backup class ' + cls + ' selected on train ' + upper(DATA.trainNumber || ''));
      emitDiag('CLASS_AVAILABILITY', 'PASS', 'Backup class ' + cls + ' selected (primary class unavailable)');
      var a2 = extractAvailabilityText(card);
      if (a2) reportAvailability(a2);
      return cls;
    }
    return null;
  }

  function qbEmitTrainFallback(reason) {
    var bt = upper(DATA.backupTrainNumber || '');
    if (!bt || bt === upper(DATA.trainNumber || '')) return;
    var firstCls = (DATA.backupClasses && DATA.backupClasses.length)
      ? upper(DATA.backupClasses[0] || '')
      : upper(DATA.travelClass || 'SL');
    var key = bt + '|' + firstCls + '|' + (reason || '');
    if (S.qbFallbackEmittedKey === key) return;
    S.qbFallbackEmittedKey = key;
    try {
      emit('fallback_suggested', JSON.stringify({
        trainNumber: bt,
        trainName: DATA.backupTrainName || '',
        travelClass: firstCls || upper(DATA.travelClass || 'SL'),
        reason: reason || 'PRIMARY_UNAVAILABLE'
      }));
    } catch (e) {}
    log('Primary train/class unavailable — backup train suggested: ' + bt + ' ' + firstCls);
  }

  function qbFindCaptchaInput(ctx) {
    try {
      var sel = ctx === 'REVIEW'
        ? 'input#captcha, input[formcontrolname="captcha"], .captcha_div input'
        : 'app-login input#captcha, app-login input[formcontrolname="captcha"], input#captcha, input[placeholder*="Enter Captcha"]';
      var inp = document.querySelector(sel);
      if (inp && isVisible(inp)) return inp;
    } catch (e) {}
    return null;
  }

  // Kotlin captcha-magnifier bar writes the user's reading back into whichever
  // captcha field (login or review) is currently visible.
  window.__qbSetCaptcha = function(v) {
    try {
      var inp = qbFindCaptchaInput('LOGIN') || qbFindCaptchaInput('REVIEW') ||
        document.querySelector('input#captcha, .captcha_div input, app-login input[formcontrolname="captcha"]');
      if (!inp) return false;
      nativeSetInputValue(inp, String(v == null ? '' : v), false);
      try { inp.focus(); } catch (e2) {}
      return true;
    } catch (e) {
      return false;
    }
  };

  // SMS/Notification OTP autofill (user-consented Payment Permissions):
  // fills the currently visible payment OTP input (gateway or IRCTC
  // page) with the extracted code. Fill-only; existing flows own submit.
  window.__qbSetPaymentOtp = function(v) {
    try {
      var code = String(v == null ? '' : v).replace(/\D/g, '');
      if (!code) return false;
      var sels = [
        'input[formcontrolname*="otp"]', 'input[name*="otp"]', 'input[id*="otp"]',
        'input[placeholder*="OTP"]', 'input[placeholder*="otp"]',
        'input[autocomplete="one-time-code"]', 'input[name*="code"]'
      ];
      var inp = null;
      for (var s = 0; s < sels.length && !inp; s++) {
        var cand = document.querySelector(sels[s]);
        if (cand && isVisible(cand)) inp = cand;
      }
      if (!inp) return false;
      nativeSetInputValue(inp, code, false);
      try { inp.focus(); } catch (e2) {}
      emitDiag('PAYMENT', 'PASS', 'Payment OTP auto-filled from SMS/notification');
      return true;
    } catch (e) {
      return false;
    }
  };

  // 1-tap QR Pay live toggle (grid tile / HUD pill): repoints DATA at the
  // Bharat QR gate (or back to the pre-toggle method) and resets the
  // payment latches so the next tick re-selects cleanly on the passenger
  // radio (stage 5/6) and the Payment Methods gate (stage 6/6).
  window.__qbSetQrPay = function(on) {
    try {
      var want = on === true;
      DATA.qrPayment = want;
      if (want) {
        DATA.paymentMethodKey = 'SCAN_AND_PAY';
        DATA.pymtChoiceKey = 'SCAN_AND_PAY';
        DATA.paymentMethodLabel = 'BHIM/ UPI/ USSD';
        DATA.paymentMethod = 'BHIM/ UPI/ USSD';
        if (!DATA.upiMethod) DATA.upiMethod = 'PhonePe UPI';
        DATA.upiMode = 'Pay using QR';
        DATA.paymentModeCode = 1;
      } else {
        if (upper(DATA.paymentMethodKey || DATA.pymtChoiceKey || '') === 'SCAN_AND_PAY') {
          DATA.paymentMethodKey = 'IRCTC_IPAY';
          DATA.pymtChoiceKey = 'IRCTC_IPAY';
          DATA.paymentMethodLabel = 'IRCTC iPay (Credit Card/Debit Card/UPI)';
          DATA.paymentMethod = 'IRCTC iPay (Credit Card/Debit Card/UPI)';
        }
        if (upper(DATA.upiMode || '') === 'PAY USING QR') DATA.upiMode = 'Pay using UPI app';
      }
      S.paymentCatClicked = false;
      S.paymentNextClicked = false;
      S.paymentMethodClicked = false;
      S.paymentWaitStartMs = 0;
      S.qrGateClicked = false;
      S.qrGateAttempt = 0;
      S.qrGateAttemptClickedFor = -1;
      S.qrGateCycles = 0;
      S.qrInnerWaitTicks = 0;
      S.qrInnerDumpSent = false;
      S.innerClickKey = null;
      S.qrTabClicked = false;
      S.qrScrollCount = 0;
      S.qrBhimRowClicked = false;
      S.qrProviderClicked = false;
      S.qrProviderPayClicked = false;
      S.qrProviderSelectRetries = 0;
      S.qrProviderUnverifiedSent = false;
      S.qrRevealClicked = false;
      S.qrNoQrHaltSent = false;
      S.qrGatewayBackTried = false;
      S.qrTriedTabTexts = null;
      S.qrWaitTicks = 0;
      S.qrReadySent = false;
      S.halted = false;
      S.haltReason = '';
      emitDiag('PAYMENT', 'PASS', want ? 'QR Pay ON (1-tap) — Bharat QR gate armed' : 'QR Pay OFF (1-tap)');
      return true;
    } catch (e) {
      return false;
    }
  };

  function qbCaptchDataUrlHash(s) {
    var h = 5381;
    for (var i = 0; i < s.length; i++) {
      h = ((h << 5) + h + s.charCodeAt(i)) >>> 0;
    }
    return h.toString(36);
  }

  // Emit the captcha image (canvas data URL) ONLY when its signature changes;
  // the canvas is redrawn each call (900ms tick) so a rotated same-URL captcha
  // is still detected, but the bridge event fires only on change.
  function qbEmitCaptchaImage(ctx, inp) {
    try {
      if (!inp || !isVisible(inp)) {
        if (S.qbCaptchaSig) {
          S.qbCaptchaSig = '';
          emit('captcha', JSON.stringify({ context: '', image: null }));
        }
        return;
      }
      var img = null;
      var sels = ['.captcha_div img', 'app-login img', 'img[src*="captcha" i]', 'img[id*="captcha" i]'];
      for (var si = 0; si < sels.length && !img; si++) {
        try {
          var cand = document.querySelector(sels[si]);
          if (cand && isVisible(cand)) img = cand;
        } catch (eSel) {}
      }
      if (!img) {
        var node = inp;
        for (var lvl = 0; lvl < 3 && node && !img; lvl++) {
          node = node.parentElement;
          if (node && node.querySelector) {
            var sib = node.querySelector('img');
            if (sib && isVisible(sib)) img = sib;
          }
        }
      }
      var dataUrl = null;
      if (img) {
        var src0 = img.currentSrc || img.src || '';
        if (src0 && src0.indexOf('data:') === 0) {
          dataUrl = src0;
        } else {
          try {
            var c = document.createElement('canvas');
            c.width = img.naturalWidth || img.width || 0;
            c.height = img.naturalHeight || img.height || 0;
            if (c.width > 0 && c.height > 0) {
              var g = c.getContext('2d');
              g.drawImage(img, 0, 0);
              dataUrl = c.toDataURL('image/png');
            }
          } catch (eImg) {
            dataUrl = null;
          }
        }
      }
      var sig = ctx + '|' + (img ? (img.currentSrc || img.src || '') : 'noimg') + '|' +
        (dataUrl ? (dataUrl.length + ':' + qbCaptchDataUrlHash(dataUrl)) : '');
      if (sig === S.qbCaptchaSig) return;
      S.qbCaptchaSig = sig;
      emit('captcha', JSON.stringify({ context: ctx, image: dataUrl }));
    } catch (e) {}
  }

  function qbFindCaptchaImg(inp) {
    var img = null;
    try {
      var sels = ['.captcha_div img', 'app-login img', 'img[src*="captcha" i]', 'img[id*="captcha" i]'];
      for (var si = 0; si < sels.length && !img; si++) {
        try {
          var cand = document.querySelector(sels[si]);
          if (cand && isVisible(cand)) img = cand;
        } catch (eSel) {}
      }
      if (!img && inp) {
        var node = inp;
        for (var lvl = 0; lvl < 3 && node && !img; lvl++) {
          node = node.parentElement;
          if (node && node.querySelector) {
            var sib = node.querySelector('img');
            if (sib && isVisible(sib)) img = sib;
          }
        }
      }
    } catch (e) {}
    return img;
  }

  function qbRestoreCaptchaZoom(img) {
    try {
      if (!img || !img.__qbZoomed) return;
      img.__qbZoomed = false;
      var orig = img.__qbOrigStyle || null;
      if (img.style) {
        try {
          if (orig && typeof img.style.setProperty === 'function') {
            img.style.setProperty('transform', orig.transform || '');
            img.style.setProperty('transform-origin', orig.transformOrigin || '');
            img.style.setProperty('transition', orig.transition || '');
          }
        } catch (e1) {}
        try {
          if (orig && orig.cssText) img.style.cssText = orig.cssText;
        } catch (e2) {}
        try {
          img.style.transform = orig ? (orig.transform || '') : '';
          img.style.transformOrigin = orig ? (orig.transformOrigin || '') : '';
          img.style.transition = orig ? (orig.transition || '') : '';
        } catch (e3) {}
      }
    } catch (e) {}
  }

  // CAPTCHA focus/zoom: scroll the field to centre, focus it, and temporarily
  // magnify the captcha image (scale 1.6) for readability; the original inline
  // style is stored and restored when the input blurs.
  function focusCaptchaField(inp, img) {
    try {
      if (!inp) return false;
      if (!img) img = qbFindCaptchaImg(inp);
      var alreadyZoomed = !!(img && img.__qbZoomed);
      var isFocused = false;
      try { isFocused = (document.activeElement === inp); } catch (e0) { isFocused = false; }
      if (isFocused && alreadyZoomed) return true;
      try { scrollElCenter(inp); } catch (e1) {}
      try { if (!isFocused && typeof inp.focus === 'function') inp.focus(); } catch (e2) {}
      if (img && !alreadyZoomed) {
        var orig = { cssText: '', transform: '', transformOrigin: '', transition: '' };
        try {
          if (img.style) {
            orig.cssText = img.style.cssText || '';
            orig.transform = img.style.transform || '';
            orig.transformOrigin = img.style.transformOrigin || '';
            orig.transition = img.style.transition || '';
          }
        } catch (e3) {}
        img.__qbOrigStyle = orig;
        img.__qbZoomed = true;
        try {
          if (img.style) {
            try {
              if (typeof img.style.setProperty === 'function') {
                img.style.setProperty('transform', 'scale(1.6)');
                img.style.setProperty('transform-origin', 'center');
                img.style.setProperty('transition', 'transform 0.2s ease');
              }
            } catch (e4) {}
            img.style.transform = 'scale(1.6)';
            img.style.transformOrigin = 'center';
            img.style.transition = 'transform 0.2s ease';
          }
        } catch (e5) {}
        try {
          if (typeof inp.addEventListener === 'function' && !img.__qbBlurHooked) {
            img.__qbBlurHooked = true;
            var zoomImg = img;
            inp.addEventListener('blur', function() { qbRestoreCaptchaZoom(zoomImg); });
            try { inp.addEventListener('focusout', function() { qbRestoreCaptchaZoom(zoomImg); }); } catch (e6b) {}
          }
        } catch (e6) {}
      }
      return true;
    } catch (e) {
      return false;
    }
  }

  // Fare surge guard: per-passenger fare (total / passengers+children) vs the
  // saved per-passenger fareLimit. Holds the Continue/Review submit (returns
  // true) when exceeded; with a backup configured it surfaces
  // fare_surge_backup for Kotlin to switch, otherwise fare_exceed + halt.
  // window.__qbFareProceeded (set via __qbProceedFare) is the user override.
  function qbFareSurgeGuard(stage) {
    try {
      if (window.__qbFareProceeded) return false;
      var limit = (DATA && typeof DATA.fareLimit === 'number') ? DATA.fareLimit : 0;
      if (!(limit > 0)) return false;
      var fareEl = null;
      try {
        fareEl = document.querySelectorAll('.top-header')[2] || document.querySelector('.payable-total');
      } catch (e0) { fareEl = null; }
      if (!fareEl) return false;
      var fMatch = String(fareEl.innerText || fareEl.textContent || '').match(/[\d,]+\.?\d*/);
      if (!fMatch) return false;
      var total = parseFloat(fMatch[0].replace(/,/g, ''));
      if (isNaN(total)) return false;
      var count = 0;
      try { count += (DATA.passengers && DATA.passengers.length) || 0; } catch (e1) {}
      try { count += (DATA.children && DATA.children.length) || 0; } catch (e2) {}
      if (!(count >= 1)) count = 1;
      var perPax = total / count;
      if (!(perPax > limit)) return false;
      var stg = String(stage || 'PASSENGER_FILL');
      var key = stg + '|' + total + '|' + limit + '|' + perPax;
      var firstTime = (S.qbFareGuardKey !== key);
      if (firstTime) S.qbFareGuardKey = key;
      if (qbFallbackConfigured()) {
        if (firstTime) {
          try { emit('fare_surge_backup', JSON.stringify({ perPax: perPax, limit: limit })); } catch (e3) {}
        }
        return true;
      }
      if (firstTime) {
        try { emit('fare_exceed', JSON.stringify({ perPax: perPax, limit: limit, total: total })); } catch (e4) {}
        emitDiag(stg, 'FAIL', 'Fare limit exceeded');
      }
      halt('⚠ Fare Limit Exceeded (₹' + perPax + ' > ₹' + limit + ')');
      return true;
    } catch (e) {
      return false;
    }
  }

  if (typeof window.__qbFareProceeded === 'undefined') window.__qbFareProceeded = false;
  window.__qbProceedFare = function() {
    try {
      window.__qbFareProceeded = true;
      S.halted = false;
      S.haltReason = '';
      window.__qbPaused = false;
    } catch (e) {}
    return true;
  };

  window.__qbEmitFn = emit;
  window.__qbHrefFn = getCurrentHref;
  if (!window.__qbErrHooked) {
    window.__qbErrHooked = true;
    var inErrHook = false;
    var safeEmitDiagError = function(src, msg) {
      if (inErrHook) return;
      inErrHook = true;
      try {
        var text = String(msg == null ? '' : msg);
        if (text.indexOf('__QB_EVT__') !== -1) return;
        var fn = typeof window.__qbEmitFn === 'function' ? window.__qbEmitFn : emit;
        var hrefFn = typeof window.__qbHrefFn === 'function' ? window.__qbHrefFn : getCurrentHref;
        fn('diag_error', JSON.stringify({ src: src, msg: text.slice(0, 500), url: hrefFn() }));
      } catch (e) {
      } finally {
        inErrHook = false;
      }
    }
    if (typeof window.addEventListener === 'function') {
      window.addEventListener('error', function(ev) {
        try {
          var emsg = (ev && ev.message) ? String(ev.message) : ((ev && ev.error && ev.error.message) ? String(ev.error.message) : 'Window error');
          if (ev && ev.filename) emsg += ' @ ' + ev.filename + ':' + (ev.lineno || 0);
          safeEmitDiagError('window.onerror', emsg);
        } catch (e1) {}
      });
      window.addEventListener('unhandledrejection', function(ev) {
        try {
          var reason = ev ? ev.reason : null;
          var rmsg = (reason && reason.message) ? String(reason.message) : String(reason || 'Unhandled rejection');
          safeEmitDiagError('unhandledrejection', rmsg);
        } catch (e2) {}
      });
    }
    if (typeof console !== 'undefined' && typeof console.error === 'function') {
      var origConsoleError = console.error;
      console.error = function() {
        try {
          origConsoleError.apply(console, arguments);
        } catch (e3) {}
        try {
          var parts = [];
          for (var i = 0; i < arguments.length; i++) {
            var a = arguments[i];
            if (a && typeof a === 'object' && a.message) {
              parts.push(String(a.message));
            } else if (a && typeof a === 'object') {
              try { parts.push(JSON.stringify(a)); } catch (je) { parts.push(String(a)); }
            } else {
              parts.push(String(a));
            }
          }
          safeEmitDiagError('console.error', parts.join(' '));
        } catch (e4) {}
      };
    }
  }

  function norm(s) {
    return String(s || '').replace(/\s+/g, ' ').trim();
  }

  function upper(s) {
    return norm(s).toUpperCase();
  }

  function escapeRx(s) {
    return String(s || '').replace(/[.*+?^${'$'}{}()|[\]\\]/g, '\\${'$'}&');
  }

  function isVisible(el) {
    if (!el) return false;
    try {
      if (el.hasAttribute && el.hasAttribute('hidden')) return false;
      if (el.style && (el.style.display === 'none' || el.style.visibility === 'hidden' || el.style.opacity === '0')) {
        return false;
      }
      var st = window.getComputedStyle ? window.getComputedStyle(el) : null;
      if (st && (st.display === 'none' || st.visibility === 'hidden' || st.opacity === '0')) {
        return false;
      }
      var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      return !r || (r.width > 0 && r.height > 0);
    } catch (e) {
      return true;
    }
  }

  function sleep(ms) {
    return new Promise(function(resolve) { setTimeout(resolve, ms); });
  }

  // Humanized micro-cadence: randomized 50-160ms pause between actions so
  // login/station/passenger fills do not arrive as 0ms machine bursts.
  function humanDelay() {
    return sleep(50 + Math.floor(Math.random() * 111));
  }

  function resolveTextInput(target) {
    if (!target) return null;
    var tag = target.tagName ? target.tagName.toUpperCase() : '';
    if (tag === 'INPUT' || tag === 'TEXTAREA') return target;
    if (typeof target.querySelector === 'function') {
      return target.querySelector('input:not([type="hidden"]):not([disabled])') ||
             target.querySelector('input') ||
             target.querySelector('textarea');
    }
    return null;
  }

  function nativeSetInputValue(target, val, shouldBlur) {
    var el = resolveTextInput(target);
    if (!el) return false;
    var str = String(val == null ? '' : val);
    try {
      var proto = (el.tagName && el.tagName.toUpperCase() === 'TEXTAREA')
        ? window.HTMLTextAreaElement.prototype
        : window.HTMLInputElement.prototype;
      var desc = proto ? Object.getOwnPropertyDescriptor(proto, 'value') : null;
      if (desc && typeof desc.set === 'function') {
        desc.set.call(el, str);
      } else {
        el.value = str;
      }
    } catch (e) {
      el.value = str;
    }
    try { el.dispatchEvent(new Event('input', { bubbles: true })); } catch (e1) {}
    try { el.dispatchEvent(new Event('change', { bubbles: true })); } catch (e2) {}
    try { el.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true, key: 'a' })); } catch (e3) {}
    if (shouldBlur) {
      try { el.dispatchEvent(new Event('blur', { bubbles: true })); } catch (e4) {}
    }
    return true;
  }

  function clickEl(el) {
    if (!el) return false;
    try {
      if (typeof el.scrollIntoView === 'function') {
        el.scrollIntoView({ block: 'center', inline: 'nearest' });
      }
    } catch (e) {}
    try {
      var PEv = (typeof PointerEvent !== 'undefined') ? PointerEvent : MouseEvent;
      var ptrOpts = { bubbles: true, cancelable: true, pointerId: 1, pointerType: 'touch' };
      el.dispatchEvent(new PEv('pointerdown', ptrOpts));
    } catch (e0) {}
    try { el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true })); } catch (e1) {}
    try {
      var PEv2 = (typeof PointerEvent !== 'undefined') ? PointerEvent : MouseEvent;
      var ptrOpts2 = { bubbles: true, cancelable: true, pointerId: 1, pointerType: 'touch' };
      el.dispatchEvent(new PEv2('pointerup', ptrOpts2));
    } catch (e0b) {}
    try { el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true })); } catch (e2) {}
    try {
      if (typeof el.click === 'function') {
        el.click();
      } else {
        el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
      }
    } catch (e3) {
      try { el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true })); } catch (e4) {}
    }
    return true;
  }

  function setNativeSelect(selectEl, candidates) {
    if (!selectEl || !selectEl.options) return false;
    var list = Array.isArray(candidates) ? candidates : [candidates];
    var cleanCands = [];
    for (var c = 0; c < list.length; c++) {
      var u = upper(list[c]);
      if (u) cleanCands.push(u);
    }
    if (!cleanCands.length) return false;

    var matchedIdx = -1;
    // Pass 1: exact text, label, or value match
    for (var i = 0; i < selectEl.options.length && matchedIdx < 0; i++) {
      var opt = selectEl.options[i];
      var ot = upper(opt.text || opt.textContent);
      var ov = upper(opt.value);
      for (var k = 0; k < cleanCands.length; k++) {
        if (ot === cleanCands[k] || ov === cleanCands[k]) {
          matchedIdx = i;
          break;
        }
      }
    }
    // Pass 2: word-boundary / contains match
    for (var i2 = 0; i2 < selectEl.options.length && matchedIdx < 0; i2++) {
      var opt2 = selectEl.options[i2];
      var ot2 = upper(opt2.text || opt2.textContent);
      for (var k2 = 0; k2 < cleanCands.length; k2++) {
        if (ot2 && ot2.indexOf(cleanCands[k2]) !== -1) {
          matchedIdx = i2;
          break;
        }
      }
    }
    if (matchedIdx < 0) return false;

    var chosen = selectEl.options[matchedIdx];
    selectEl.selectedIndex = matchedIdx;
    try {
      var sProto = window.HTMLSelectElement ? window.HTMLSelectElement.prototype : null;
      var sDesc = sProto ? Object.getOwnPropertyDescriptor(sProto, 'value') : null;
      if (sDesc && typeof sDesc.set === 'function') {
        sDesc.set.call(selectEl, chosen.value);
      } else {
        selectEl.value = chosen.value;
      }
    } catch (e) {
      selectEl.value = chosen.value;
    }
    try { selectEl.dispatchEvent(new Event('change', { bubbles: true })); } catch (e1) {}
    try { selectEl.dispatchEvent(new Event('blur', { bubbles: true })); } catch (e2) {}
    return true;
  }

  function isLoaderPresent() {
    var pre = document.getElementById('preloaderP');
    if (pre && isVisible(pre)) return true;
    var loaders = document.querySelectorAll('.loader, .loading, p-blockui, .ui-blockui, .ngx-spinner-overlay, img[src*="loader"], .progress-spinner');
    for (var i = 0; i < loaders.length; i++) {
      if (isVisible(loaders[i])) return true;
    }
    return false;
  }

  function hasCriticalModalText(textUp) {
    var words = [
      'OTP', 'CAPTCHA', 'NO BERTH', 'NO SEATS', 'INSUFFICIENT', 'SESSION EXPIRED',
      'UNABLE TO PROCESS', 'PAYMENT FAILED', 'AUTHENTICATION FAILED', 'INVALID USER',
      'INCORRECT', 'BLOCKED'
    ];
    for (var i = 0; i < words.length; i++) {
      if (textUp.indexOf(words[i]) !== -1) return true;
    }
    return false;
  }

  function isConfirmDialogText(textUp) {
    var t = String(textUp || '');
    if (!t) return false;
    return t.indexOf('DO YOU WANT TO CONTINUE') !== -1 ||
      t.indexOf('BOOKING FROM') !== -1 ||
      t.indexOf('YOU SEARCHED TRAINS FROM') !== -1 ||
      t.indexOf('DIFFERENT STATION') !== -1 ||
      t.indexOf('I AGREE') !== -1 ||
      t.indexOf('CONTINUE WITH') !== -1;
  }

  function isConfirmDialogEl(el) {
    if (!el) return false;
    var tag = el.tagName ? String(el.tagName).toUpperCase() : '';
    var cls = String(el.className || (el.getAttribute ? el.getAttribute('class') : '') || '');
    if (tag === 'P-CONFIRMDIALOG') return true;
    if (cls.indexOf('ui-confirmdialog') !== -1 || cls.indexOf('p-confirm-dialog') !== -1 || cls.indexOf('confirmdialog') !== -1) return true;
    return isConfirmDialogText(upper(el.innerText || el.textContent));
  }

  function dialogHasVisibleButton(dlg) {
    if (!dlg) return false;
    var btns = dlg.querySelectorAll('button');
    for (var i = 0; i < btns.length; i++) {
      if (isVisible(btns[i])) return true;
    }
    return false;
  }

  function findConfirmationDialogs() {
    var out = [];
    var i;
    var explicit = document.querySelectorAll('p-confirmdialog, .ui-confirmdialog, .p-confirm-dialog');
    for (i = 0; i < explicit.length; i++) {
      var edlg = explicit[i];
      if (!norm(edlg.innerText || edlg.textContent)) continue;
      if (!dialogHasVisibleButton(edlg)) continue;
      if (out.indexOf(edlg) === -1) out.push(edlg);
    }
    var generic = document.querySelectorAll('div[role="dialog"], .ui-dialog, .p-dialog, .modal.show');
    for (i = 0; i < generic.length; i++) {
      var dlg = generic[i];
      if (!isVisible(dlg)) continue;
      if (!isConfirmDialogText(upper(dlg.innerText || dlg.textContent))) continue;
      if (!dialogHasVisibleButton(dlg)) continue;
      if (out.indexOf(dlg) === -1) out.push(dlg);
    }
    return out;
  }

  function isNegativeConfirmButtonText(t) {
    var up = String(t || '');
    if (!up) return true;
    if (up === 'NO' || up === 'CANCEL' || up === 'CLOSE' || up === 'DISMISS' || up === 'LATER' || up === 'X' || up === '×') return true;
    if (up.indexOf('CANCEL') === 0 || up.indexOf('CLOSE') === 0 || up.indexOf('DISMISS') === 0 ||
        up.indexOf('LATER') === 0 || up.indexOf('NO,') === 0 || up.indexOf('NO ') === 0) return true;
    return false;
  }

  function positiveConfirmWord(t) {
    var up = String(t || '');
    if (!up || isNegativeConfirmButtonText(up)) return '';
    var exact = ['YES', 'ACCEPT', 'CONTINUE', 'OK', 'I AGREE', 'PROCEED', 'YES, CONTINUE'];
    var i;
    for (i = 0; i < exact.length; i++) {
      if (up === exact[i]) return exact[i];
    }
    var words = ['I AGREE', 'CONTINUE', 'ACCEPT', 'PROCEED', 'YES'];
    for (i = 0; i < words.length; i++) {
      if (up.indexOf(words[i]) !== -1) return words[i];
    }
    if (up.indexOf('OKAY') === 0 || up.indexOf('OK ') === 0 || up.indexOf(' OK') !== -1) return 'OK';
    return '';
  }

  function findAcceptButton(dlg) {
    var i;
    var preferred = dlg.querySelectorAll('.ui-confirmdialog-acceptbutton, .p-confirmdialog-accept-button, .ui-dialog-footer button, .p-dialog-footer button');
    for (i = 0; i < preferred.length; i++) {
      var pbtn = preferred[i];
      if (!isVisible(pbtn)) continue;
      var plabel = positiveConfirmWord(upper(pbtn.innerText || pbtn.textContent));
      if (plabel) return { btn: pbtn, label: plabel };
    }
    var btns = dlg.querySelectorAll('button');
    // Exact matches win over partial matches on any visible button.
    for (i = 0; i < btns.length; i++) {
      if (!isVisible(btns[i])) continue;
      var bt = upper(btns[i].innerText || btns[i].textContent);
      var exactLabel = positiveConfirmWord(bt);
      if (exactLabel && bt === exactLabel) return { btn: btns[i], label: exactLabel };
    }
    for (i = 0; i < btns.length; i++) {
      if (!isVisible(btns[i])) continue;
      var ct = upper(btns[i].innerText || btns[i].textContent);
      var label = positiveConfirmWord(ct);
      if (label) return { btn: btns[i], label: label };
    }
    return null;
  }

  function acceptConfirmationDialogs() {
    var acted = false;
    var dialogs = findConfirmationDialogs();
    for (var i = 0; i < dialogs.length; i++) {
      var dlg = dialogs[i];
      var txtUp = upper(dlg.innerText || dlg.textContent);
      if (!txtUp || hasCriticalModalText(txtUp)) continue;
      var picked = findAcceptButton(dlg);
      // Never click the header ×, No, Cancel, Close or Dismiss on a confirmation.
      if (!picked || !picked.btn) continue;
      var now = Date.now();
      var seenAttr = null;
      try { seenAttr = dlg.getAttribute ? dlg.getAttribute('data-qb-confirm-handled') : null; } catch (e0) {}
      var handledAt = parseInt(seenAttr, 10) || 0;
      if (handledAt && now - handledAt < 2500) continue;
      clickEl(picked.btn);
      S.confirmDialogSeen = true;
      S.confirmDialogHandledAtMs = now;
      S.bookNowAcceptClicked = true;
      S.bookClicked = true;
      S.bookClickedAtMs = now;
      S.bookNowCooldownUntilMs = now + 12000;
      log('Accepted confirmation dialog: ' + picked.label);
      if (!handledAt) {
        try { if (dlg.setAttribute) dlg.setAttribute('data-qb-confirm-handled', String(now)); } catch (e1) {}
        emitDiag('CONFIRM_DIALOG', 'PASS', 'Accepted confirmation dialog: ' + picked.label);
      }
      acted = true;
      break;
    }
    return acted;
  }

  function dismissConfirmDialogs() {
    return acceptConfirmationDialogs();
  }

  function dismissWelcomeModal() {
    var acted = false;
    var dialogs = document.querySelectorAll('p-confirmdialog, .ui-confirmdialog, .p-confirm-dialog, .ui-dialog, p-dialog .p-dialog, .p-dialog, div[role="dialog"], .modal.show');
    for (var i = 0; i < dialogs.length; i++) {
      var dlg = dialogs[i];
      if (!isVisible(dlg)) continue;
      // Defensive: a booking-continuation confirmation must only be accepted, never closed.
      if (isConfirmDialogEl(dlg)) continue;
      if (dlg.querySelector('input[formcontrolname="userid"], input[type="password"], app-login')) continue;
      var txtUp = upper(dlg.innerText || dlg.textContent);
      if (hasCriticalModalText(txtUp)) continue;
      var btns = dlg.querySelectorAll('button, a.btn, span.ui-button-text');
      var dlgActed = false;
      for (var b = 0; b < btns.length; b++) {
        var btn = btns[b];
        if (!isVisible(btn)) continue;
        var bt = upper(btn.innerText || btn.textContent).trim();
        if (bt === 'OK' || bt === 'ACCEPT' || bt === 'I AGREE' || bt === 'ENGLISH' || bt === 'CLOSE' || bt === 'GOT IT' || bt === 'DISMISS' || bt === 'LATER') {
          clickEl(btn);
          log('Dismissed modal button: ' + bt);
          dlgActed = true;
          acted = true;
          break;
        }
      }
      if (!dlgActed) {
        var closeBtn = dlg.querySelector('.ui-dialog-titlebar-close, .p-dialog-header-close, button[aria-label="Close"]');
        if (closeBtn && isVisible(closeBtn)) {
          clickEl(closeBtn);
          acted = true;
        }
      }
    }
    return acted;
  }

  function hasVisibleConfirmDialog() {
    return findConfirmationDialogs().length > 0;
  }

  function resetBookNowLock() {
    S.bookClickCount = 0;
    S.bookNowCapAttentionSent = false;
    S.bookClicked = false;
    S.bookClickedAtMs = 0;
    S.bookNowCooldownUntilMs = 0;
    S.bookNowAcceptClicked = false;
    S.confirmDialogSeen = false;
    S.confirmDialogHandledAtMs = 0;
  }

  function bookingFlowAdvanced() {
    var href = getCurrentHref();
    if (href.indexOf('/booking/psgninput') !== -1 || href.indexOf('/booking/passenger') !== -1 ||
        href.indexOf('passenger-input') !== -1 || href.indexOf('/login') !== -1 ||
        href.indexOf('reviewbooking') !== -1) {
      return true;
    }
    if (document.querySelector('app-passenger-input, app-passenger, app-review-booking')) return true;
    var mobile = document.getElementById('mobileNumber');
    if (mobile && isVisible(mobile)) return true;
    var login = document.querySelector('app-login');
    if (login && isVisible(login)) return true;
    return false;
  }

  function syncBookNowLockAfterTransition() {
    if (hasVisibleConfirmDialog()) return;
    if (bookingFlowAdvanced()) resetBookNowLock();
  }

  function fastDismissWelcomeOnce() {
    var acted = false;
    var dialogs = document.querySelectorAll('.ui-dialog, p-dialog .p-dialog, .p-dialog, div[role="dialog"], .modal.show');
    for (var i = 0; i < dialogs.length; i++) {
      var dlg = dialogs[i];
      if (!isVisible(dlg)) continue;
      // The fast boot loop must never touch a booking-continuation confirmation.
      if (isConfirmDialogEl(dlg)) continue;
      if (dlg.querySelector('input[formcontrolname="userid"], input[type="password"], app-login')) continue;
      var txtUp = upper(dlg.innerText || dlg.textContent);
      if (hasCriticalModalText(txtUp)) continue;
      var btns = dlg.querySelectorAll('button, a');
      var wanted = ['ENGLISH', 'I AGREE', 'OK', 'ACCEPT', 'GOT IT', 'LATER'];
      var picked = null;
      for (var w = 0; w < wanted.length && !picked; w++) {
        for (var b = 0; b < btns.length; b++) {
          if (!isVisible(btns[b])) continue;
          if (upper(btns[b].innerText || btns[b].textContent).trim() === wanted[w]) {
            picked = btns[b];
            break;
          }
        }
      }
      if (!picked) continue;
      var lastClick = 0;
      try { lastClick = parseInt(picked.getAttribute ? picked.getAttribute('data-qb-fast-clicked') : '', 10) || 0; } catch (e0) {}
      if (lastClick && Date.now() - lastClick < 700) continue;
      try { if (picked.setAttribute) picked.setAttribute('data-qb-fast-clicked', String(Date.now())); } catch (e1) {}
      clickEl(picked);
      log('Quick-dismissed welcome/language modal: ' + upper(picked.innerText || picked.textContent));
      acted = true;
      break;
    }
    return acted;
  }

  function hasVisibleWelcomeDialog() {
    var dialogs = document.querySelectorAll('.ui-dialog, p-dialog .p-dialog, .p-dialog, div[role="dialog"], .modal.show');
    for (var i = 0; i < dialogs.length; i++) {
      var dlg = dialogs[i];
      if (!isVisible(dlg)) continue;
      if (isConfirmDialogEl(dlg)) continue;
      if (dlg.querySelector('input[formcontrolname="userid"], input[type="password"], app-login')) continue;
      if (hasCriticalModalText(upper(dlg.innerText || dlg.textContent))) continue;
      return true;
    }
    return false;
  }

  function startFastDismissLoop() {
    if (window.__qbFastDismissInterval) {
      clearInterval(window.__qbFastDismissInterval);
      window.__qbFastDismissInterval = null;
    }
    var startedAt = Date.now();
    var myGen = MY_GEN;
    window.__qbFastDismissInterval = setInterval(function() {
      try {
        var elapsed = Date.now() - startedAt;
        if (S.gen !== myGen || elapsed >= 10000 ||
            (elapsed >= 2500 && S.overlaySignaled && !hasVisibleWelcomeDialog())) {
          clearInterval(window.__qbFastDismissInterval);
          window.__qbFastDismissInterval = null;
          return;
        }
        // Paused (pre-warm/user hold) still dismisses pure-UI startup
        // modals; no stage advance happens while paused.
        if (!S.halted) fastDismissWelcomeOnce();
      } catch (e) {
        try {
          clearInterval(window.__qbFastDismissInterval);
          window.__qbFastDismissInterval = null;
        } catch (e2) {}
      }
    }, 120);
  }

  // IRCTC welcome language modal ("Welcome to IRCTC — please select your
  // preferred language"): dedicated scan because this modal is not a
  // p-dialog/ui-dialog and the generic welcome dismissal can miss it.
  // Guarded by the welcome/language body text so unrelated "English"
  // links are never clicked.
  function dismissLanguageModal() {
    try {
      var bodyTxt = upper(document.body ? (document.body.innerText || document.body.textContent || '') : '');
      if (bodyTxt.indexOf('WELCOME TO IRCTC') === -1 &&
          bodyTxt.indexOf('PREFERRED LANGUAGE') === -1) return false;
      var els = document.querySelectorAll('button, span, div, a');
      for (var i = 0; i < els.length; i++) {
        var el = els[i];
        if (!isVisible(el)) continue;
        var bt = upper(el.innerText || el.textContent).trim();
        if (bt === 'ENGLISH') {
          clickEl(el);
          log('Dismissed welcome language modal: ENGLISH');
          return true;
        }
      }
    } catch (e) {}
    return false;
  }

  function dismissOverlays() {
    if (dismissLanguageModal()) return true;
    // Accept a booking-continuation confirmation BEFORE any generic welcome/close logic.
    var acted = acceptConfirmationDialogs();
    var confirmPending = hasVisibleConfirmDialog();
    if (!confirmPending && dismissWelcomeModal()) acted = true;

    var lastTxn = document.getElementById('last_txn_header');
    if (!confirmPending && lastTxn && isVisible(lastTxn)) {
      var txnBtns = lastTxn.querySelectorAll('button');
      if (txnBtns.length > 1 && isVisible(txnBtns[1])) {
        clickEl(txnBtns[1]);
        acted = true;
      }
    }

    var quickDismissBtns = document.querySelectorAll('.close-btn, #dod-close');
    for (var q = 0; q < quickDismissBtns.length; q++) {
      if (!confirmPending && isVisible(quickDismissBtns[q])) {
        clickEl(quickDismissBtns[q]);
        acted = true;
      }
    }

    var dishaSdk = document.getElementById('askDishaSdk');
    if (dishaSdk && dishaSdk.style) {
      dishaSdk.style.position = 'static';
    }
    var dishaSelectors = '#askDishaLauncher, #askDishaLuncher, #disha-banner, .disha-close, img[src*="disha"], div[id*="disha"] button, button[aria-label="Close AskDisha"]';
    var dishaEls = document.querySelectorAll(dishaSelectors);
    for (var i = 0; i < dishaEls.length; i++) {
      var el = dishaEls[i];
      if (isVisible(el)) {
        try {
          if (el.tagName && el.tagName.toUpperCase() === 'BUTTON') {
            clickEl(el);
          } else {
            el.style.display = 'none';
          }
          acted = true;
        } catch (e) {}
      }
    }

    var langBtns = document.querySelectorAll('a, button, span');
    for (var j = 0; j < langBtns.length; j++) {
      if (confirmPending) break;
      var lb = langBtns[j];
      if (!isVisible(lb)) continue;
      var lbTxt = upper(lb.innerText || lb.textContent);
      if (lbTxt === 'ENGLISH' && (lb.tagName === 'BUTTON' || (lb.closest && lb.closest('.lang-dropdown, .h_head1, header, .ui-dialog, [role="dialog"]')))) {
        clickEl(lb);
        log('Selected language: ENGLISH');
        acted = true;
        break;
      }
      if (lbTxt === 'LATER' && lb.tagName === 'BUTTON') {
        clickEl(lb);
        acted = true;
        break;
      }
    }

    // Clear benign "please select class" toast on train list so selection can retry cleanly
    if (!confirmPending && document.querySelector('app-train-avl-enq') && !document.querySelector('app-passenger-input, app-passenger')) {
      var toasts = document.querySelectorAll('p-toastitem, .ui-toast-message, .p-toast-message');
      for (var t = 0; t < toasts.length; t++) {
        if (!isVisible(toasts[t])) continue;
        var tUp = upper(toasts[t].innerText || toasts[t].textContent);
        if (tUp.indexOf('PLEASE SELECT CLASS') !== -1) {
          var closeIcon = toasts[t].querySelector('a, .ui-toast-close-icon, .p-toast-icon-close');
          if (closeIcon) clickEl(closeIcon);
          S.bookClicked = false;
          S.trainSelected = false;
          log('Cleared please select class toast; retrying class/date selection');
          acted = true;
        }
      }
    }

    if (!S.overlaySignaled && document.querySelector('app-header, header, .h_menu_drop_button, #origin, app-login, app-train-avl-enq, app-passenger-input, app-review-booking, .bank-type')) {
      S.overlaySignaled = true;
      emit('overlay_done', '1');
      emitDiag('POPUP_DISMISS', 'PASS', acted ? 'Overlays dismissed' : 'Portal ready');
    } else if (acted) {
      emitDiag('POPUP_DISMISS', 'PASS', 'Overlays dismissed');
    }
    return acted;
  }

  function scrollElCenter(el) {
    if (!el || typeof el.scrollIntoView !== 'function') return;
    try { el.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'nearest' }); }
    catch (e) { try { el.scrollIntoView({ block: 'center', inline: 'nearest' }); } catch (e2) {} }
  }

  function loginRegisterTargets() {
    var out = [];
    var els = document.querySelectorAll('a, button, [role="button"], span.loginText, label');
    for (var i = 0; i < els.length; i++) {
      var t = upper(els[i].innerText || els[i].textContent || els[i].getAttribute('aria-label'));
      if (!t || t.length > 32) continue;
      if (t === 'LOGIN' || t === 'LOGIN / REGISTER' || t.indexOf('LOGIN / REGISTER') !== -1 || t === 'SIGN IN') {
        if (isVisible(els[i])) out.push(els[i]);
      }
    }
    return out;
  }

  function isLoggedIn() {
    var loginInput = document.querySelector('app-login input[formcontrolname="userid"], input[formcontrolname="userid"], input[formcontrolname="userId"]');
    if (loginInput && isVisible(loginInput)) {
      return false;
    }
    if (document.querySelector('a[aria-label*="Logout"], .logout, span[title*="Logout"], i.fa-sign-out')) {
      return true;
    }
    var bodyUp = upper(document.body ? (document.body.innerText || document.body.textContent) : '');
    if (bodyUp.indexOf('LOGOUT') !== -1 || bodyUp.indexOf('MY ACCOUNT') !== -1) {
      return true;
    }
    var navScope = document.querySelector('app-header, header, .h_head1, .nav-bar');
    if (navScope) {
      var navUp = upper(navScope.textContent);
      if (navUp.indexOf('LOGOUT') !== -1 || navUp.indexOf('MY ACCOUNT') !== -1) {
        return true;
      }
    }
    return false;
  }

  function findVisibleLoginTrigger() {
    var targets = loginRegisterTargets();
    if (targets.length > 0) return targets[0];

    var iconSelectors = [
      'a[aria-label*="Login"]',
      'a[aria-label*="LOGIN"]',
      'button[aria-label*="Login"]',
      'button[aria-label*="LOGIN"]',
      'app-header i.fa-user',
      '.h_head1 i.fa-user',
      'header i.fa-user',
      'a.loginText',
      'button.btn-login'
    ];
    for (var s = 0; s < iconSelectors.length; s++) {
      var iconEls = document.querySelectorAll(iconSelectors[s]);
      for (var k = iconEls.length - 1; k >= 0; k--) {
        if (isVisible(iconEls[k])) return iconEls[k];
      }
    }
    return null;
  }

  function findLastVisibleMenuToggle() {
    var menuEls = document.querySelectorAll('.h_menu_drop_button a, .h_menu_drop_button, button[aria-label="Menu"], i.fa-bars');
    for (var i = menuEls.length - 1; i >= 0; i--) {
      if (isVisible(menuEls[i])) return menuEls[i];
    }
    return null;
  }

  function findSignInButton() {
    // Header login lives in app-login; the post-Book-Now login modal may
    // render outside app-login (PrimeNG dialog / form), so search the
    // dialog container holding the userid input before falling back to a
    // document-wide SIGN IN text match (submit-button fallback stays
    // scoped to dialog containers only, never the whole page).
    var scopes = [];
    var dlg = document.querySelector('app-login');
    if (dlg) scopes.push(dlg);
    try {
      var uidInp = document.querySelector('input[formcontrolname="userid"], input[formcontrolname="userId"], input[placeholder*="User Name"], input[placeholder*="user name" i]');
      if (uidInp && uidInp.closest) {
        var ctr = uidInp.closest('app-login, .p-dialog, .ui-dialog, .p-confirm-dialog, [role="dialog"], .modal, form');
        if (ctr && scopes.indexOf(ctr) === -1) scopes.push(ctr);
      }
    } catch (eScope) {}
    var s, i, el, t, els;
    for (s = 0; s < scopes.length; s++) {
      els = scopes[s].querySelectorAll('button, input[type="submit"], a');
      for (i = 0; i < els.length; i++) {
        el = els[i];
        if (!isVisible(el)) continue;
        t = upper(el.innerText || el.textContent || el.value || el.getAttribute('aria-label'));
        if (t.indexOf('SIGN IN') !== -1 || t.indexOf('SIGNIN') !== -1) return el;
      }
    }
    for (s = 0; s < scopes.length; s++) {
      els = scopes[s].querySelectorAll('button, input[type="submit"], a');
      for (i = 0; i < els.length; i++) {
        el = els[i];
        if (!isVisible(el)) continue;
        t = upper(el.innerText || el.textContent || el.value || el.getAttribute('aria-label'));
        if (t === 'LOGIN') return el;
      }
    }
    for (s = 0; s < scopes.length; s++) {
      var fb = scopes[s].querySelector('button[type="submit"], input[type="submit"], button.search_btn');
      if (fb && isVisible(fb)) return fb;
    }
    els = document.querySelectorAll('button, input[type="submit"], a');
    for (i = 0; i < els.length; i++) {
      el = els[i];
      if (!isVisible(el)) continue;
      t = upper(el.innerText || el.textContent || el.value || el.getAttribute('aria-label'));
      if (t.indexOf('SIGN IN') !== -1 || t.indexOf('SIGNIN') !== -1) return el;
    }
    return null;
  }

  function firstVisibleLoginInput(sel) {
    try {
      var els = document.querySelectorAll(sel);
      for (var i = 0; i < els.length; i++) {
        if (isVisible(els[i])) return els[i];
      }
      return els.length ? els[0] : null;
    } catch (e) {
      return null;
    }
  }

  // Post-Book-Now login modal present? The modal may sit outside app-login
  // (PrimeNG dialog) with placeholder-only inputs, so match the userid and
  // password fields document-wide and require both visible. Used by
  // runTick / fillPassengers to interrupt TRAIN_SELECTION etc. and route to
  // handleLogin in place (no navigation); after a successful modal SIGN IN
  // the pending IRCTC transition proceeds to the passenger page on its own.
  function detectLoginModal() {
    try {
      var u = firstVisibleLoginInput('input[formcontrolname="userid"], input[formcontrolname="userId"], input[formcontrolname="userName"], input[formcontrolname="username"], input[name="userid"], input[placeholder*="User Name"], input[placeholder*="user name" i]');
      if (!u || !isVisible(u)) return false;
      var p = null;
      try {
        var ctr = (u.closest ? u.closest('app-login, .p-dialog, .ui-dialog, .p-confirm-dialog, [role="dialog"], .modal, form') : null);
        if (ctr) {
          var cands = ctr.querySelectorAll('input[formcontrolname="password"], input[formcontrolname="userPassword"], input[type="password"], input[placeholder="Password"], input[placeholder*="password" i]');
          for (var i = 0; i < cands.length; i++) {
            if (isVisible(cands[i])) { p = cands[i]; break; }
          }
        }
      } catch (eCtr) { p = null; }
      if (!p) {
        p = firstVisibleLoginInput('input[formcontrolname="password"], input[formcontrolname="userPassword"], input[placeholder="Password"], input[placeholder*="password" i], input[type="password"]');
      }
      return !!(p && isVisible(p));
    } catch (e) {
      return false;
    }
  }

  async function handleLogin() {
    var userInp = firstVisibleLoginInput('app-login input[formcontrolname="userid"], input[formcontrolname="userid"], input[formcontrolname="userId"], input[formcontrolname="userName"], input[formcontrolname="username"], input[name="userid"], input[placeholder*="User Name"], input[placeholder*="user name" i]');
    var passInp = firstVisibleLoginInput('app-login input[formcontrolname="password"], input[formcontrolname="password"], input[formcontrolname="userPassword"], app-login input[type="password"], input[type="password"], input[placeholder="Password"], input[placeholder*="password" i]');
    var captchaInp = firstVisibleLoginInput('app-login input#captcha, app-login input[formcontrolname="captcha"], input#captcha, input[formcontrolname="captcha"], input[placeholder*="Enter Captcha"]');

    if (userInp && passInp && isVisible(userInp)) {
      // Session-expired re-login on the same page: the dialog had disappeared
      // (we were logged in) and SIGN IN was already clicked once. Re-arm the
      // latch + CAPTCHA attention so a fresh expiry does not stall forever,
      // including the no-CAPTCHA path which has no other reset.
      if (S.signInClicked && S.loginDialogWasAbsent) {
        S.signInClicked = false;
        S.captchaFocused = false;
        S.captchaAttentionSent = false;
        S.captchaSubmittedVal = '';
        S.lastLoginErrTxt = '';
        S.captchaLastValue = '';
        S.captchaStableSinceMs = 0;
      }
      S.loginDialogWasAbsent = false;
      S.loginGiveUp = false;
      if (DATA.loginManually) {
        setStage('LOGIN', 'Manual login — enter credentials & sign in');
        emitDiag('LOGIN', 'PASS', 'Manual login form detected');
        if (captchaInp && isVisible(captchaInp)) {
          qbEmitCaptchaImage('LOGIN', captchaInp);
          if (!S.captchaFocused && document.activeElement !== captchaInp) {
            S.captchaFocused = true;
            focusCaptchaField(captchaInp, null);
          } else if (document.activeElement === captchaInp) {
            focusCaptchaField(captchaInp, null);
          }
        }
        return true;
      }
      if (isLoaderPresent()) {
        setStage('LOGIN', 'Waiting for login dialog to load');
        return true;
      }

      var activeEl = document.activeElement;
      var userTypingCaptcha = !!(captchaInp && activeEl === captchaInp);

      if (DATA.username && userInp.value !== DATA.username && activeEl !== userInp && !userTypingCaptcha) {
        nativeSetInputValue(userInp, DATA.username, true);
        await humanDelay();
        if (S.gen !== MY_GEN) return true;
      }
      if (DATA.password && passInp.value !== DATA.password && activeEl !== passInp && !userTypingCaptcha) {
        nativeSetInputValue(passInp, DATA.password, true);
      }
      S.credsFilled = true;
      emitDiag('LOGIN', 'PASS', (captchaInp && isVisible(captchaInp)) ? 'Credentials filled; CAPTCHA present' : 'Credentials filled');

      if (captchaInp && isVisible(captchaInp)) {
        qbEmitCaptchaImage('LOGIN', captchaInp);
        if (!S.captchaFocused && document.activeElement !== captchaInp) {
          S.captchaFocused = true;
          focusCaptchaField(captchaInp, null);
        } else if (document.activeElement === captchaInp) {
          focusCaptchaField(captchaInp, null);
        }
        if (!S.captchaAttentionSent) {
          S.captchaAttentionSent = true;
          emit('attention', 'Enter login CAPTCHA');
        }
        var loginErrEl = document.querySelector('app-login .loginError, app-login .alert-danger, app-login .error_div, .p-dialog .loginError, .ui-dialog .loginError, [role="dialog"] .alert-danger, .modal .alert-danger, .p-dialog .alert-danger');
        var loginErrTxt = loginErrEl && isVisible(loginErrEl) ? norm(loginErrEl.innerText || loginErrEl.textContent) : '';
        if (loginErrTxt && loginErrTxt !== S.lastLoginErrTxt && S.signInClicked) {
          S.lastLoginErrTxt = loginErrTxt;
          S.signInClicked = false;
          S.captchaFocused = false;
          S.captchaSubmittedVal = '';
        }
        var capVal = String(captchaInp.value || '').trim();
        if (capVal !== S.captchaLastValue) {
          S.captchaLastValue = capVal;
          S.captchaStableSinceMs = Date.now();
        }
        var minIdleMs = DATA.autofillCaptchas ? 300 : 1200;
        if (capVal.length < 4) {
          S.signInClicked = false;
        } else if (DATA.autoSubmitCaptcha !== false && !S.signInClicked && capVal !== S.captchaSubmittedVal && Date.now() - (S.captchaStableSinceMs || 0) >= Math.min(minIdleMs, 250)) {
          var signBtn = findSignInButton();
          if (signBtn && !signBtn.disabled) {
            S.signInClicked = true;
            S.captchaSubmittedVal = capVal;
            clickEl(signBtn);
            log('Login CAPTCHA entered - SIGN IN clicked');
          }
        }
        setStage('LOGIN', S.signInClicked ? 'SIGN IN submitted' : 'Enter login CAPTCHA - Sign In auto-clicks');
      } else {
        if (DATA.username && DATA.password && !S.signInClicked) {
          var directSignBtn = findSignInButton();
          if (directSignBtn && !directSignBtn.disabled) {
            S.signInClicked = true;
            clickEl(directSignBtn);
            log('Credentials filled (no CAPTCHA) - SIGN IN clicked');
          }
        }
        setStage('LOGIN', S.signInClicked ? 'SIGN IN submitted' : 'Credentials filled — tap Sign In');
      }
      return true;
    }

    S.loginDialogWasAbsent = true;
    var loginDlg = document.querySelector('app-login');
    if (loginDlg && isVisible(loginDlg) && !isLoaderPresent()) {
      if (!userInp) reportMissingSelector('LOGIN', 'app-login input[formcontrolname="userid"]');
      if (!passInp) reportMissingSelector('LOGIN', 'app-login input[formcontrolname="password"]');
    }

    if (document.querySelector('app-train-avl-enq, app-passenger-input, app-passenger, #mobileNumber, app-review-booking, app-payment-options, .bank-type')) {
      return false;
    }

    if (!DATA.loginManually && DATA.username && !isLoggedIn() && !S.loginGiveUp) {
      if (isLoaderPresent()) {
        setStage('LOGIN', 'Waiting for IRCTC portal before login');
        return true;
      }

      var now = Date.now();
      // Login pacing: at least 2000ms between in-page login-open attempts.
      // Retries re-click LOGIN / REGISTER in place only -- never reload
      // the page for a login retry; stage text surfaces once per attempt
      // via setStage below ('Opening IRCTC Login (n/3)').
      if (!S.loginOpened || (now - S.lastLoginAttemptMs >= 2000)) {
        S.lastLoginAttemptMs = now;
        S.loginAttemptCount = (S.loginAttemptCount || 0) + 1;

        var trigger = findVisibleLoginTrigger();
        if (!trigger) {
          var menuBtn = findLastVisibleMenuToggle();
          if (menuBtn) {
            setStage('LOGIN', 'Opening IRCTC menu for Login');
            clickEl(menuBtn);
            await sleep(450);
            if (S.gen !== MY_GEN) return true;
            trigger = findVisibleLoginTrigger();
            if (!trigger) {
              var navBtns = document.querySelectorAll('.nav-bar button, .ui-sidebar a, .ui-sidebar button, .sidebar button, .h_menu_drop_button_new a');
              for (var nb = 0; nb < navBtns.length; nb++) {
                if (isVisible(navBtns[nb])) {
                  trigger = navBtns[nb];
                  break;
                }
              }
            }
          }
        }

        if (trigger) {
          S.loginOpened = true;
          setStage('LOGIN', 'Opening IRCTC Login');
          clickEl(trigger);
          await sleep(400);
          if (S.gen !== MY_GEN) return true;
          if (detectLoginModal()) {
            return true;
          }
        }

        if (S.loginAttemptCount >= 3) {
          S.loginGiveUp = true;
          reportMissingSelector('LOGIN', trigger ? 'app-login input[formcontrolname="userid"]' : 'LOGIN / REGISTER trigger');
          log('Login dialog not open after ' + S.loginAttemptCount + ' attempts — proceeding to Journey Search');
          return false;
        }
        setStage('LOGIN', 'Opening IRCTC Login (' + S.loginAttemptCount + '/3)');
      }
      return true;
    }

    if (isLoggedIn() && !S.loginDoneLogged) {
      S.loginDoneLogged = true;
      emitDiag('LOGIN', 'PASS', 'IRCTC session logged in');
      log('IRCTC session logged in — starting Journey Search');
    }
    return false;
  }

  function hasBoundaryCode(text, code) {
    var t = upper(text);
    var c = upper(code);
    if (!c) return false;
    var rx = new RegExp('(?:^|\\s|-|\\()' + escapeRx(c) + '(?:\\s|${'$'}|-|\\))', 'i');
    return rx.test(t);
  }

  function matchStationOption(options, code) {
    var c = upper(code);
    var dashCode = ' - ' + c;
    // Pass 1: pretty_login.js clickStnItem() parity (" - " + code && split(" - ").length < 3)
    for (var i = 0; i < options.length; i++) {
      var ot = upper(options[i].innerText || options[i].textContent);
      if (ot.indexOf('STATIONS') !== -1 && ot.indexOf('---') !== -1) continue;
      if (ot.indexOf(dashCode) !== -1 && ot.split(' - ').length < 3) return options[i];
    }
    // Pass 2: suffix "- CODE" or exact "CODE"
    var suffix = '- ' + c;
    for (var i2 = 0; i2 < options.length; i2++) {
      var ot2 = upper(options[i2].innerText || options[i2].textContent);
      if (ot2.slice(-suffix.length) === suffix || ot2 === c) return options[i2];
    }
    // Pass 3: boundary match
    for (var j = 0; j < options.length; j++) {
      var ot3 = upper(options[j].innerText || options[j].textContent);
      if (hasBoundaryCode(ot3, c)) return options[j];
    }
    return null;
  }

  async function selectStation(selector, code) {
    var host = document.querySelector(selector);
    if (!host) return false;
    var inp = resolveTextInput(host);
    if (!inp) return false;
    var curVal = norm(inp.value);
    if (curVal.indexOf('-') !== -1 && hasBoundaryCode(curVal, code)) return true;

    try { inp.focus(); } catch (e) {}
    nativeSetInputValue(inp, code, false);
    await sleep(450);
    if (S.gen !== MY_GEN) return false;

    for (var attempt = 0; attempt < 5; attempt++) {
      var opts = host.querySelectorAll('ul[role="listbox"] li[role="option"], .ui-autocomplete-items li, .p-autocomplete-items li, [role="option"]');
      if (!opts.length) {
        opts = document.querySelectorAll('.ui-autocomplete-panel:not([style*="display: none"]) li, .p-autocomplete-panel:not([style*="display: none"]) li, ul[role="listbox"] li[role="option"]');
      }
      if (!opts.length && (attempt === 1 || attempt === 3)) {
        clickEl(inp);
      }
      var match = matchStationOption(opts, code);
      if (match && isVisible(match)) {
        clickEl(match);
        await sleep(250);
        if (S.gen !== MY_GEN) return false;
        if (hasBoundaryCode(inp.value, code)) {
          log('Selected station: ' + norm(inp.value));
          return true;
        }
      }
      await sleep(250);
      if (S.gen !== MY_GEN) return false;
    }
    return false;
  }

  async function selectPrimeDropdown(selector, candidates, exactFirst) {
    var dd = document.querySelector(selector);
    if (!dd) return false;
    if (dd.tagName && dd.tagName.toUpperCase() === 'SELECT') {
      return setNativeSelect(dd, candidates);
    }
    var labelEl = dd.querySelector('.ui-dropdown-label, .p-dropdown-label');
    var currentTxt = upper(labelEl ? (labelEl.innerText || labelEl.textContent) : (dd.innerText || dd.textContent));
    var cleanCands = [];
    for (var c = 0; c < candidates.length; c++) {
      var u = upper(candidates[c]);
      if (u) cleanCands.push(u);
    }
    if (cleanCands.length && currentTxt) {
      for (var k = 0; k < cleanCands.length; k++) {
        if (currentTxt === cleanCands[k] || currentTxt.indexOf('(' + cleanCands[k] + ')') !== -1) {
          return true;
        }
      }
    }

    var trigger = dd.querySelector('.ui-dropdown-label, .p-dropdown-label, .ui-dropdown-trigger, .p-dropdown-trigger') || dd;
    clickEl(trigger);
    await sleep(300);
    if (S.gen !== MY_GEN) return false;

    var items = dd.querySelectorAll('.ui-dropdown-items li, .p-dropdown-items li, p-dropdownitem li, [role="option"]');
    if (!items.length) {
      items = document.querySelectorAll('.ui-dropdown-items li, .p-dropdown-items li, p-dropdownitem li, [role="option"]');
    }
    if (!items.length) return false;

    var matched = null;
    // Pass 1: exact text or explicit (CODE)
    for (var i = 0; i < items.length && !matched; i++) {
      var itUp = upper(items[i].innerText || items[i].textContent);
      for (var m = 0; m < cleanCands.length; m++) {
        if (itUp === cleanCands[m] || itUp.indexOf('(' + cleanCands[m] + ')') !== -1) {
          matched = items[i];
          break;
        }
      }
    }
    // Pass 2: word boundary (ensures TATKAL doesn't hit PREMIUM TATKAL before TATKAL)
    if (!matched && !exactFirst) {
      for (var i2 = 0; i2 < items.length && !matched; i2++) {
        var itUp2 = upper(items[i2].innerText || items[i2].textContent);
        for (var m2 = 0; m2 < cleanCands.length; m2++) {
          if (itUp2.indexOf(cleanCands[m2]) !== -1) {
            matched = items[i2];
            break;
          }
        }
      }
    } else if (!matched) {
      for (var i3 = 0; i3 < items.length && !matched; i3++) {
        var itUp3 = upper(items[i3].innerText || items[i3].textContent);
        for (var m3 = 0; m3 < cleanCands.length; m3++) {
          var rx = new RegExp('(?:^|\\s)' + escapeRx(cleanCands[m3]) + '(?:\\s|${'$'})');
          if (rx.test(itUp3) && (cleanCands[m3] !== 'TATKAL' || itUp3.indexOf('PREMIUM') === -1)) {
            matched = items[i3];
            break;
          }
        }
      }
    }

    if (matched && isVisible(matched)) {
      clickEl(matched);
      await sleep(200);
      return true;
    }
    return false;
  }

  function parseMonthNameToIndex(name) {
    var months = ['JANUARY','FEBRUARY','MARCH','APRIL','MAY','JUNE','JULY','AUGUST','SEPTEMBER','OCTOBER','NOVEMBER','DECEMBER'];
    var up = upper(name);
    for (var i = 0; i < months.length; i++) {
      if (up.indexOf(months[i]) !== -1 || up.indexOf(months[i].slice(0, 3)) !== -1) return i;
    }
    return -1;
  }

  async function selectJourneyDate(ddMmYyyy, dateSlash) {
    var calHost = document.querySelector('#jDate, p-calendar[formcontrolname="jDate"], p-calendar');
    var dateInp = resolveTextInput(calHost) || document.querySelector('input[placeholder*="Journey Date"], input[placeholder*="DD/MM/YYYY"]');
    if (!dateInp) return false;
    var targetSlash = norm(dateSlash);
    if (norm(dateInp.value) === targetSlash) return true;

    var parts = ddMmYyyy.split('-');
    var targetDay = parseInt(parts[0], 10);
    var targetMonthIdx = parseInt(parts[1], 10) - 1;
    var targetYear = parseInt(parts[2], 10);

    clickEl(dateInp);
    await sleep(300);
    if (S.gen !== MY_GEN) return false;

    var panel = (calHost ? calHost.querySelector('.ui-datepicker, .p-datepicker') : null) ||
                document.querySelector('.ui-datepicker:not([style*="display: none"]), .p-datepicker:not([style*="display: none"])');

    if (panel && isVisible(panel) && !isNaN(targetDay)) {
      for (var step = 0; step < 12; step++) {
        var mEl = panel.querySelector('.ui-datepicker-month, .p-datepicker-month');
        var yEl = panel.querySelector('.ui-datepicker-year, .p-datepicker-year');
        var curMonth = mEl ? parseMonthNameToIndex(mEl.innerText || mEl.textContent) : -1;
        var curYear = yEl ? parseInt(norm(yEl.innerText || yEl.textContent), 10) : -1;
        if (curMonth === targetMonthIdx && curYear === targetYear) break;
        if (curMonth >= 0 && curYear > 0) {
          var diff = (targetYear - curYear) * 12 + (targetMonthIdx - curMonth);
          var navBtn = diff > 0
            ? panel.querySelector('.ui-datepicker-next, .p-datepicker-next')
            : panel.querySelector('.ui-datepicker-prev, .p-datepicker-prev');
          if (!navBtn) break;
          clickEl(navBtn);
          await sleep(220);
          if (S.gen !== MY_GEN) return false;
        } else {
          break;
        }
      }

      var days = panel.querySelectorAll('td:not(.ui-datepicker-other-month):not(.p-datepicker-other-month):not(.ui-state-disabled):not(.p-disabled) a, td:not(.ui-datepicker-other-month):not(.p-datepicker-other-month):not(.ui-state-disabled):not(.p-disabled) span');
      for (var d = 0; d < days.length; d++) {
        var dayTxt = norm(days[d].innerText || days[d].textContent);
        if (dayTxt === String(targetDay) && !days[d].classList.contains('ui-state-disabled') && !days[d].classList.contains('p-disabled')) {
          clickEl(days[d]);
          await sleep(250);
          if (S.gen !== MY_GEN) return false;
          if (norm(dateInp.value) !== targetSlash) {
            nativeSetInputValue(dateInp, targetSlash, true);
          }
          log('Selected journey date: ' + norm(dateInp.value || targetSlash));
          return true;
        }
      }
    }

    nativeSetInputValue(dateInp, targetSlash, true);
    return norm(dateInp.value) === targetSlash;
  }

  async function fillJourneyForm() {
    if (!DATA.loginManually && DATA.username && !isLoggedIn() && !S.loginGiveUp) return false;
    if (isLoaderPresent()) return true;
    if (document.querySelector('app-train-avl-enq, app-passenger-input, app-passenger, app-review-booking, app-payment-options, app-booking-confirmation')) return false;

    var originEl = document.querySelector('#origin, p-autocomplete[formcontrolname="origin"]');
    var destEl = document.querySelector('#destination, p-autocomplete[formcontrolname="destination"]');
    var dateHostEl = document.querySelector('#jDate, p-calendar[formcontrolname="jDate"], input[placeholder*="Journey Date"], input[placeholder*="DD/MM/YYYY"]');
    var quotaCheckEl = document.querySelector('p-dropdown[formControlName="journeyQuota"], #journeyQuota');
    var searchBtnCheckEl = document.querySelector('button.search_btn.train_Search, app-jp-input button[type="submit"]');
    var formExpected = !!(originEl || destEl || dateHostEl || quotaCheckEl || searchBtnCheckEl || document.querySelector('app-jp-input') || getCurrentHref().indexOf('train-search') !== -1);
    if (formExpected) {
      if (!originEl) reportMissingSelector('JOURNEY_SEARCH', '#origin');
      if (!destEl) reportMissingSelector('JOURNEY_SEARCH', '#destination');
      if (!dateHostEl) reportMissingSelector('JOURNEY_SEARCH', '#jDate');
      if (!quotaCheckEl) reportMissingSelector('JOURNEY_SEARCH', '#journeyQuota');
      if (!searchBtnCheckEl) reportMissingSelector('JOURNEY_SEARCH', 'button.search_btn.train_Search');
    }
    if (!originEl || !destEl || !isVisible(originEl)) return false;

    setStage('JOURNEY_SEARCH', 'Filling Journey Search (' + DATA.fromCode + ' to ' + DATA.toCode + ')');

    var okFrom = await selectStation('#origin, p-autocomplete[formcontrolname="origin"]', DATA.fromCode);
    await humanDelay();
    if (S.gen !== MY_GEN) return true;
    if (S.gen !== MY_GEN) return true;
    var okTo = await selectStation('#destination, p-autocomplete[formcontrolname="destination"]', DATA.toCode);
    if (S.gen !== MY_GEN) return true;
    var okDate = DATA.dateDdMmYyyy
      ? await selectJourneyDate(DATA.dateDdMmYyyy, DATA.dateSlash)
      : false;
    if (!DATA.dateDdMmYyyy) reportMissingSelector('JOURNEY_SEARCH', 'valid journey date');
    if (S.gen !== MY_GEN) return true;

    var clsCandidates = CLASS_NAMES[DATA.travelClass] ? [DATA.travelClass].concat(CLASS_NAMES[DATA.travelClass]) : [DATA.travelClass];
    await selectPrimeDropdown('p-dropdown[formControlName="travelClass"], #journeyClass', clsCandidates, false);
    if (S.gen !== MY_GEN) return true;
    var okQuota = await selectPrimeDropdown('p-dropdown[formControlName="journeyQuota"], #journeyQuota', [DATA.quotaLabel, DATA.quotaCode], true);
    if (S.gen !== MY_GEN) return true;

    if (okFrom && okTo && okDate && (okQuota || !document.querySelector('p-dropdown[formControlName="journeyQuota"], #journeyQuota'))) {
      var canSearch = !S.searchClicked || (Date.now() - S.searchClickedAtMs > 6000 && !isLoaderPresent());
      if (canSearch) {
        var searchBtn = document.querySelector('button.search_btn.train_Search, app-jp-input button[type="submit"]');
        if (searchBtn && isVisible(searchBtn) && !searchBtn.disabled) {
          S.searchClicked = true;
          S.searchClickedAtMs = Date.now();
          S.journeyDone = true;
          clickEl(searchBtn);
          log('Clicked Search Trains');
          emitDiag('JOURNEY_SEARCH', 'PASS', 'Search Trains clicked (' + DATA.fromCode + '->' + DATA.toCode + ')');
        }
      }
    }
    return true;
  }

  // Train-selection scroll lock + click dispatch (local to this region).
  // Shared clickEl()/scrollElCenter() scroll with inline:'nearest', which in
  // a narrow 4-Grid pane drifts into the left filter sidebar. These helpers
  // align card/class/date/BookNow targets to the train-cards column instead.
  // clickEl already sends pointerdown/mousedown/pointerup/mouseup + el.click();
  // qbDispatchClick mirrors that sequence with the locked scroll (and no
  // second 'nearest' scroll from clickEl).
  function qbScrollCardIntoView(el) {
    if (!el || typeof el.scrollIntoView !== 'function') return;
    try { el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'end' }); }
    catch (e) { try { el.scrollIntoView({ block: 'center', inline: 'end' }); } catch (e2) {} }
  }

  function qbDispatchClick(el) {
    if (!el) return false;
    qbScrollCardIntoView(el);
    try {
      var PEv = (typeof PointerEvent !== 'undefined') ? PointerEvent : MouseEvent;
      var ptrOpts = { bubbles: true, cancelable: true, pointerId: 1, pointerType: 'touch' };
      el.dispatchEvent(new PEv('pointerdown', ptrOpts));
    } catch (e0) {}
    try { el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true })); } catch (e1) {}
    try {
      var PEv2 = (typeof PointerEvent !== 'undefined') ? PointerEvent : MouseEvent;
      var ptrOpts2 = { bubbles: true, cancelable: true, pointerId: 1, pointerType: 'touch' };
      el.dispatchEvent(new PEv2('pointerup', ptrOpts2));
    } catch (e0b) {}
    try { el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true })); } catch (e2) {}
    try {
      if (typeof el.click === 'function') {
        el.click();
      } else {
        el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
      }
    } catch (e3) {
      try { el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true })); } catch (e4) {}
    }
    return true;
  }

  // True when the clicked date tile (or its cell/wrapper) actually shows a
  // selected/active marker — used for the bounded ~600ms retry in Step 4b.
  function qbPreAvlTileSelected(card, tile) {
    try {
      if (!tile) return false;
      var hasSelWord = function(el) {
        try {
          var c = String((el && el.className) || '');
          return /(?:^|\s)(selected-class|selected|active)(?![A-Za-z0-9_-])/.test(c);
        } catch (eCls) { return false; }
      };
      if (hasSelWord(tile)) return true;
      try {
        if (tile.getAttribute && tile.getAttribute('aria-selected') === 'true') return true;
      } catch (eAria) {}
      if (tile.closest) {
        try { if (tile.closest('.selected-class')) return true; } catch (eClose) {}
        try {
          var td = tile.closest('td');
          if (td && (hasSelWord(td) || (td.getAttribute && td.getAttribute('aria-selected') === 'true'))) return true;
        } catch (eTd) {}
      }
      if (card && card.querySelector) {
        var sel = card.querySelector('.selected-class');
        if (sel) {
          if (sel === tile) return true;
          try { if (tile.contains && tile.contains(sel)) return true; } catch (eC1) {}
          try { if (sel.contains && sel.contains(tile)) return true; } catch (eC2) {}
        }
      }
    } catch (e) {}
    return false;
  }

  function findLeafClassTile(card, targetCls) {
    if (!card || !targetCls) return null;
    var candidates = [targetCls];
    if (CLASS_NAMES[targetCls]) candidates = candidates.concat(CLASS_NAMES[targetCls]);
    var els = card.querySelectorAll('ul[role="tablist"] li, td:not(.link) div, .pre-avl, pre-avl, div.col-xs-12, span, div');
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (!isVisible(el)) continue;
      if (el.closest && (el.closest('td.link') || el.closest('.train-heading') || el.closest('button'))) continue;
      if (el.querySelectorAll('div, table').length > 2) continue;
      var txt = upper(el.innerText || el.textContent);
      if (!txt || txt.length > 80) continue;
      for (var c = 0; c < candidates.length; c++) {
        var rx = new RegExp('(?:^|\\s|\\()' + escapeRx(upper(candidates[c])) + '(?:\\s|\\)|${'$'}|•)');
        if (rx.test(txt)) return el;
      }
    }
    return null;
  }

  function extractAvailabilityText(card) {
    if (!card) return '';
    var sel = card.querySelector('.selected-class, .pre-avl.selected-class, .AVAILABLE, .RAC, .WL');
    var scope = sel || card;
    var txt = norm(scope.innerText || scope.textContent);
    var rx = /\b(AVAILABLE\s*-?\s*\d+|CURR_AVBL\s*-?\s*\d+|RAC\s*-?\d+|RLWL\s*\d+|PQWL\s*\d+|TQWL\s*\d+|GNWL\s*\d+|WL\s*-?\d+|REGRET|NOT AVAILABLE)\b/i;
    var m = txt.match(rx);
    if (!m && sel) {
      txt = norm(card.innerText || card.textContent);
      m = txt.match(rx);
    }
    return m ? upper(m[1]).replace(/\s+/g, '') : '';
  }

  function isLoadedAvailabilityBox(card) {
    if (!card) return false;
    var avl = extractAvailabilityText(card);
    return avl.length > 0 && avl.indexOf('#') === -1;
  }

  function findMatchingPreAvlBox(card) {
    var boxes = card.querySelectorAll('td.link .pre-avl, .pre-avl');
    if (!boxes.length) return null;
    var candidates = [];
    for (var i = 0; i < boxes.length; i++) {
      if (!isVisible(boxes[i])) continue;
      if ((boxes[i].closest && boxes[i].closest('td.link')) || extractAvailabilityText(boxes[i])) {
        candidates.push(boxes[i]);
      }
    }
    if (!candidates.length) {
      for (var j = 0; j < boxes.length; j++) {
        if (isVisible(boxes[j])) candidates.push(boxes[j]);
      }
    }
    if (!candidates.length) return null;

    var parts = String(DATA.dateDdMmYyyy || '').split('-');
    var dayNum = parts.length === 3 ? String(parseInt(parts[0], 10)) : '';
    var months = ['JAN','FEB','MAR','APR','MAY','JUN','JUL','AUG','SEP','OCT','NOV','DEC'];
    var monIdx = parts.length === 3 ? parseInt(parts[1], 10) - 1 : -1;
    var monAbbr = (monIdx >= 0 && monIdx < 12) ? months[monIdx] : '';
    if (dayNum && monAbbr) {
      var rx = new RegExp('(?:^|\\s|0)' + escapeRx(dayNum) + '\\s*' + escapeRx(monAbbr) + '(?:\\s|${'$'}|,)', 'i');
      for (var k = 0; k < candidates.length; k++) {
        var bt = upper(candidates[k].innerText || candidates[k].textContent);
        if (rx.test(bt)) return candidates[k];
      }
      // Pass 2 (only when the primary day-MON shape missed): hyphenated
      // separator, reversed MON-day order, or full month name. Still an
      // exact journey-date match — never falls back to a wrong-date tile.
      var monthsFull = ['JANUARY','FEBRUARY','MARCH','APRIL','MAY','JUNE','JULY','AUGUST','SEPTEMBER','OCTOBER','NOVEMBER','DECEMBER'];
      var monForms = [monAbbr];
      if (monIdx >= 0 && monIdx < 12 && monthsFull[monIdx] !== monAbbr) monForms.push(monthsFull[monIdx]);
      for (var mf = 0; mf < monForms.length; mf++) {
        var rxSep = new RegExp('(?:^|\\s|0)' + escapeRx(dayNum) + '[\\s\\-,]*' + escapeRx(monForms[mf]) + '(?:\\s|${'$'}|,)', 'i');
        var rxRev = new RegExp('(?:^|\\s)' + escapeRx(monForms[mf]) + '[\\s\\-,]*' + escapeRx(dayNum) + '(?:\\s|${'$'}|,)', 'i');
        for (var k2 = 0; k2 < candidates.length; k2++) {
          var bt2 = upper(candidates[k2].innerText || candidates[k2].textContent);
          if (rxSep.test(bt2) || rxRev.test(bt2)) return candidates[k2];
        }
      }
    }
    return candidates.length === 1 ? candidates[0] : null;
  }

  function isCorrectClassTabActive(card, targetCls) {
    var activeTab = card.querySelector('ul[role="tablist"] li.ui-state-active, ul[role="tablist"] li.p-highlight, ul[role="tablist"] li.ui-tabview-selected, ul[role="tablist"] li[aria-selected="true"], td:not(.link).active, td:not(.link) .ui-state-active');
    if (!activeTab) return true;
    var txt = upper(activeTab.innerText || activeTab.textContent);
    var candidates = [targetCls];
    if (CLASS_NAMES[targetCls]) candidates = candidates.concat(CLASS_NAMES[targetCls]);
    for (var i = 0; i < candidates.length; i++) {
      var rx = new RegExp('(?:^|\\s|\\()' + escapeRx(upper(candidates[i])) + '(?:\\s|\\)|${'$'}|•)');
      if (rx.test(txt)) return true;
    }
    return false;
  }

  function getIstNowMs() {
    var now = new Date();
    var utcMs = now.getTime() + (now.getTimezoneOffset() * 60000);
    var serverOffset = (typeof DATA.serverOffsetMs === 'number' ? DATA.serverOffsetMs : 0) || 0;
    return utcMs + (330 * 60000) + serverOffset;
  }

  function shouldWaitForOpenWindow() {
    if (DATA.clickOption !== 0 || S.avlTimerDone) return -1;
    var istNow = new Date(getIstNowMs());
    var openHour = 8;
    if (DATA.quotaCode === 'TQ' || DATA.quotaCode === 'PT') {
      openHour = (DATA.travelClass === 'SL' || DATA.travelClass === 'FC' || DATA.travelClass === '2S') ? 11 : 10;
    }
    var targetIst = new Date(istNow.getTime());
    targetIst.setHours(openHour, 0, 0, 0);
    var diffMs = targetIst.getTime() - istNow.getTime();
    // Hold at ANY lead time today: login/search already ran, we wait on the
    // train list until the exact fire instant. Past today's opening
    // (diffMs <= 0) falls through to immediate click below.
    if (diffMs > 0) {
      var refreshOffsetSec = (typeof DATA.refreshSecIndex === 'number' ? DATA.refreshSecIndex : 1) + 56;
      var fireMs = targetIst.getTime() - (60 - refreshOffsetSec) * 1000;
      S.avlFireAtMs = fireMs;
      var waitMs = fireMs - istNow.getTime();
      return waitMs > 0 ? waitMs : 0;
    }
    return -1;
  }

  function reportAvailability(avl) {
    if (avl && S.lastAvl !== avl) {
      S.lastAvl = avl;
      emit('avl', avl);
    }
  }

  // "Booking not yet started" fast retry: every 350ms (instead of waiting
  // for the next ~900ms main tick) re-dispatch the availability-cell click
  // while the premature-click toast is visible and Book Now is not yet
  // enabled; the first tick Book Now enables, dispatch Book Now itself.
  // Stops when Book Now is clicked here, the toast disappears without
  // Book Now enabling, a continuation dialog/flow advance is seen, the gen
  // changes, or after ~15s / ~43 ticks. All sync + guarded try/catch for
  // mock-DOM safety (tick-count bound works even if Date.now is frozen).
  function qbNotYetToastVisible() {
    try {
      var t = upper(document.body ? (document.body.innerText || document.body.textContent || '') : '');
      return t.indexOf('NOT YET STARTED') !== -1 ||
        t.indexOf('TATKAL BOOKING NOT ALLOWED') !== -1 ||
        t.indexOf('BOOKING NOT ALLOWED') !== -1 ||
        t.indexOf('BOOKING IS NOT YET') !== -1 ||
        t.indexOf('NOT YET OPEN') !== -1;
    } catch (e) {
      return false;
    }
  }

  // First enabled "Book Now" button STRICTLY inside the given train card,
  // or null. Pass 1 keeps the original train_Search selectors; pass 2 is a
  // generic-button fallback (any button whose text contains "Book Now") for
  // cards whose button lost those classes. Disabled means: disabled
  // property/attribute, aria-disabled, disable-book/p-disabled classes.
  function qbFindEnabledBookNow(card) {
    try {
      if (!card || typeof card.querySelectorAll !== 'function') return null;
      var isEnabledBookNow = function(btn) {
        try {
          if (!btn || !isVisible(btn)) return false;
          var bTxt = upper(btn.innerText || btn.textContent);
          if (bTxt.indexOf('BOOK NOW') === -1) return false;
          if (btn.disabled) return false;
          if (btn.hasAttribute && btn.hasAttribute('disabled')) return false;
          if (btn.getAttribute && btn.getAttribute('aria-disabled') === 'true') return false;
          var bCls = String(btn.className || (btn.getAttribute ? btn.getAttribute('class') : '') || '');
          if (bCls.indexOf('disable-book') !== -1 || bCls.indexOf('p-disabled') !== -1 || bCls.indexOf('ui-state-disabled') !== -1) return false;
          return true;
        } catch (eBtn) { return false; }
      };
      var btns = card.querySelectorAll('button.btnDefault.train_Search, button.train_Search');
      for (var b = 0; b < btns.length; b++) {
        if (isEnabledBookNow(btns[b])) return btns[b];
      }
      var allBtns = card.querySelectorAll('button');
      for (var b2 = 0; b2 < allBtns.length; b2++) {
        if (isEnabledBookNow(allBtns[b2])) return allBtns[b2];
      }
    } catch (e) {}
    return null;
  }

  function qbBookNowEnabled(card) {
    try {
      return qbFindEnabledBookNow(card) !== null;
    } catch (e) {
      return false;
    }
  }

  // --- Tatkal high-load Book Now unlocker -----------------------------------
  // When IRCTC shows its "experiencing High Load" toast during the tatkal
  // window, the toast overlay and disabled states can leave Book Now
  // unclickable even though the window is open. This bounded loop (max 8
  // attempts, 400-650ms apart, never a page reload) dismisses the error
  // toast, clears blocking disabled/pointer-events state STRICTLY inside
  // the matched train card, re-dispatches the date tile + Book Now with the
  // same native-event helper as the normal path, and stops on flow advance
  // (login/passenger navigation or the p-confirmdialog, which it accepts).
  var QB_HIGHLOAD_MAX_ATTEMPTS = 8;

  function qbHighLoadToastVisible() {
    try {
      var t = upper(document.body ? (document.body.innerText || document.body.textContent || '') : '');
      return t.indexOf('HIGH LOAD') !== -1;
    } catch (e) { return false; }
  }

  function qbDismissHighLoadToast() {
    try {
      var sels = ['.p-toast-message-error', '.ui-toast-message-error', 'p-toast .p-toast-message'];
      for (var si = 0; si < sels.length; si++) {
        var els = document.querySelectorAll(sels[si]);
        for (var i = 0; i < els.length; i++) {
          try {
            els[i].style.pointerEvents = 'none';
            els[i].style.display = 'none';
            if (typeof els[i].remove === 'function') els[i].remove();
          } catch (eOne) {}
        }
      }
      var containers = document.querySelectorAll('.p-toast, .ui-toast');
      for (var c = 0; c < containers.length; c++) {
        try { containers[c].style.pointerEvents = 'none'; } catch (eC) {}
      }
    } catch (e) {}
  }

  // First "Book Now" button inside card regardless of disabled state (for
  // the unlocker only; the normal path keeps using qbFindEnabledBookNow).
  function qbFindBookNowAnyState(card) {
    try {
      if (!card || typeof card.querySelectorAll !== 'function') return null;
      var match = function(btn) {
        try {
          if (!btn || !isVisible(btn)) return false;
          return upper(btn.innerText || btn.textContent).indexOf('BOOK NOW') !== -1;
        } catch (eB) { return false; }
      };
      var btns = card.querySelectorAll('button.btnDefault.train_Search, button.train_Search');
      for (var b = 0; b < btns.length; b++) { if (match(btns[b])) return btns[b]; }
      var allBtns = card.querySelectorAll('button');
      for (var b2 = 0; b2 < allBtns.length; b2++) { if (match(allBtns[b2])) return allBtns[b2]; }
    } catch (e) {}
    return null;
  }

  function qbClearBlockingState(el) {
    try {
      if (!el) return;
      try { el.disabled = false; } catch (eD) {}
      try { if (el.removeAttribute) { el.removeAttribute('disabled'); el.removeAttribute('aria-disabled'); } } catch (eA) {}
      try {
        if (el.classList && typeof el.classList.remove === 'function') {
          el.classList.remove('disable-book'); el.classList.remove('p-disabled');
          el.classList.remove('ui-state-disabled'); el.classList.remove('disable-look');
        } else if (el.className) {
          el.className = String(el.className).replace(/disable-book|p-disabled|ui-state-disabled|disable-look/g, ' ').replace(/\s+/g, ' ').trim();
        }
      } catch (eCls) {}
      try { el.style.pointerEvents = ''; } catch (ePe) {}
    } catch (e) {}
  }

  function qbStopHighLoadUnlockRetry() {
    try {
      if (S.highLoadRetryTimer != null && typeof clearTimeout === 'function') clearTimeout(S.highLoadRetryTimer);
    } catch (e) {}
    try { S.highLoadRetryTimer = null; } catch (e2) {}
  }

  // Deterministic 0/750/1500/2250ms first-attempt spread from train+class
  // (mirrors TatkalHighLoadUnlocker's hashSpreadMs contract) so multi-slot
  // runs do not fire Book Now in the same millisecond on a shared IP.
  function qbHighLoadStaggerMs() {
    try {
      var s = String(DATA.trainNumber || '') + String(DATA.travelClass || '');
      var h = 0;
      for (var i = 0; i < s.length; i++) h += (i + 1) * s.charCodeAt(i);
      return (h % 4) * 750;
    } catch (e) { return 0; }
  }

  function qbStartHighLoadUnlockRetry(card) {
    try {
      if (!card || typeof setTimeout !== 'function') return false;
      if (S.highLoadRetryTimer != null) return true;
      var genAtStart = MY_GEN;
      var attempts = 0;
      var unlockCard = card;
      var schedule = function(delayMs) {
        S.highLoadRetryTimer = setTimeout(function() {
          try {
            S.highLoadRetryTimer = null;
            if (S.gen !== genAtStart) return;
            if (S.halted || window.__qbPaused) return;
            if (S.bookClicked) return;
            try { if (bookingFlowAdvanced()) return; } catch (eFlow) {}
            try {
              if (hasVisibleConfirmDialog()) { try { acceptConfirmationDialogs(); } catch (eAcc) {} return; }
            } catch (eGate) {}
            if (isLoaderPresent()) { schedule(400); return; }
            // Re-find detached card by train number (same pattern as fast-retry).
            try {
              var detached = false;
              if (typeof document.contains === 'function') detached = !document.contains(unlockCard);
              else if (typeof unlockCard.isConnected === 'boolean') detached = !unlockCard.isConnected;
              if (detached) {
                var cardsNow = document.querySelectorAll('app-train-avl-enq');
                var tNum = upper(DATA.trainNumber || '');
                for (var ci = 0; ci < cardsNow.length; ci++) {
                  var hdr = cardsNow[ci].querySelector('.train-heading') || cardsNow[ci];
                  if (upper(hdr.innerText || hdr.textContent).indexOf(tNum) !== -1) { unlockCard = cardsNow[ci]; break; }
                }
              }
            } catch (eRefind) {}
            if (attempts >= QB_HIGHLOAD_MAX_ATTEMPTS) {
              try { log('High-load unlocker: exhausted ' + QB_HIGHLOAD_MAX_ATTEMPTS + ' attempts — leaving flow to main tick'); } catch (eLog) {}
              return;
            }
            attempts++;
            qbDismissHighLoadToast();
            // Date tile first (strict match only; null = never wrong-date).
            var box = null;
            try { box = findMatchingPreAvlBox(unlockCard); } catch (eBox) { box = null; }
            if (box) {
              qbClearBlockingState(box);
              try { S.avlBoxClickedAtMs = Date.now(); } catch (eGate2) {}
              qbDispatchClick(box);
            }
            var btn = null;
            try { btn = qbFindBookNowAnyState(unlockCard); } catch (eBtn) { btn = null; }
            if (!btn) { schedule(400 + Math.floor(Math.random() * 250)); return; }
            qbClearBlockingState(btn);
            var nowMs = Date.now();
            S.bookClicked = true;
            S.bookClickedAtMs = nowMs;
            S.bookNowCooldownUntilMs = nowMs + 12000;
            S.bookClickCount = (S.bookClickCount || 0) + 1;
            qbDispatchClick(btn);
            try { log('High-load unlocker: attempt ' + attempts + '/' + QB_HIGHLOAD_MAX_ATTEMPTS + ' dispatched Book Now for ' + upper(DATA.trainNumber || '')); } catch (eLog2) {}
            // Confirm dialog may render a beat later: accept once (gen-guarded).
            try {
              setTimeout(function() {
                try {
                  if (S.gen !== genAtStart) return;
                  if (hasVisibleConfirmDialog()) acceptConfirmationDialogs();
                } catch (eConf) {}
              }, 350);
            } catch (eTimer) {}
            if (attempts < QB_HIGHLOAD_MAX_ATTEMPTS) schedule(400 + Math.floor(Math.random() * 250));
          } catch (eAttempt) {}
        }, delayMs);
      };
      schedule(qbHighLoadStaggerMs());
      return true;
    } catch (e) {
      return false;
    }
  }

  function qbStopNotYetRetry() {
    try {
      if (S.notYetRetryTimer != null && typeof clearInterval === 'function') {
        clearInterval(S.notYetRetryTimer);
      }
    } catch (e) {}
    try { S.notYetRetryTimer = null; } catch (e2) {}
    try { S.notYetRetryStartedAtMs = 0; } catch (e3) {}
  }

  function qbStartNotYetRetry(card) {
    try {
      if (!card || typeof setInterval !== 'function') return false;
      if (S.notYetRetryTimer != null) return true;
      var genAtStart = MY_GEN;
      var startedAt = Date.now();
      var ticks = 0;
      var fastCard = card;
      var loggedFast = false;
      var timerId = null;
      var stopSelf = function() {
        try { if (timerId != null && typeof clearInterval === 'function') clearInterval(timerId); } catch (eStop) {}
        try { if (S.notYetRetryTimer === timerId) S.notYetRetryTimer = null; } catch (eStop2) {}
        try { if (S.notYetRetryStartedAtMs === startedAt) S.notYetRetryStartedAtMs = 0; } catch (eStop3) {}
      };
      timerId = setInterval(function() {
        try {
          ticks++;
          if (S.gen !== genAtStart || ticks > 43 || Date.now() - startedAt > 15000) { stopSelf(); return; }
          if (S.halted || window.__qbPaused) { stopSelf(); return; }
          if (S.bookClicked) { stopSelf(); return; }
          try { if (bookingFlowAdvanced()) { stopSelf(); return; } } catch (eFlow) {}
          if (isLoaderPresent()) return;
          // Captured card may have been re-rendered away: re-find it by train
          // number before probing for the date box / Book Now on a dead node.
          try {
            var detached = false;
            if (typeof document.contains === 'function') detached = !document.contains(fastCard);
            else if (typeof fastCard.isConnected === 'boolean') detached = !fastCard.isConnected;
            if (detached) {
              var cardsNow = document.querySelectorAll('app-train-avl-enq');
              var tNum = upper(DATA.trainNumber || '');
              for (var ci = 0; ci < cardsNow.length; ci++) {
                var hdr = cardsNow[ci].querySelector('.train-heading') || cardsNow[ci];
                if (upper(hdr.innerText || hdr.textContent).indexOf(tNum) !== -1) {
                  fastCard = cardsNow[ci];
                  break;
                }
              }
            }
          } catch (eRefind) {}
          // A continuation dialog already showing means Book Now worked:
          // accept it here via the shared helper, don't wait for the main tick.
          try {
            if (hasVisibleConfirmDialog()) {
              try { acceptConfirmationDialogs(); } catch (eAccept) {}
              stopSelf();
              return;
            }
          } catch (eConfirmGate) {}
          // Book Now is probed BEFORE the toast-gone stop: once enabled,
          // dispatch it on this 350ms tick (same bookkeeping as Step 4c in
          // selectTrainAndBook) instead of stopping and waiting ~900ms for
          // the main tick. Until enabled, keep re-dispatching the date box.
          var fastBookBtn = null;
          try { fastBookBtn = qbFindEnabledBookNow(fastCard); } catch (eFastBook) { fastBookBtn = null; }
          if (fastBookBtn) {
            var fastCooldownActive = !!S.bookNowCooldownUntilMs && Date.now() < S.bookNowCooldownUntilMs;
            if (fastCooldownActive || (S.bookClickCount || 0) >= 3) return;
            var fastNowMs = Date.now();
            S.bookClicked = true;
            S.bookClickedAtMs = fastNowMs;
            S.bookNowCooldownUntilMs = fastNowMs + 12000;
            S.bookClickCount = (S.bookClickCount || 0) + 1;
            qbDispatchClick(fastBookBtn);
            try { log('Fast-retry: clicked Book Now for ' + upper(DATA.trainNumber || '') + ' (' + DATA.travelClass + ')'); } catch (eFastLog) {}
            stopSelf();
            // p-confirmdialog may render a beat after the click: accept "Yes"
            // once, shortly after, via the shared helper (gen-guarded).
            try {
              setTimeout(function() {
                try {
                  if (S.gen !== genAtStart) return;
                  if (hasVisibleConfirmDialog()) acceptConfirmationDialogs();
                } catch (eFastConfirm) {}
              }, 350);
            } catch (eFastTimer) {}
            return;
          }
          if (!qbNotYetToastVisible()) { stopSelf(); return; }
          var box = null;
          try { box = findMatchingPreAvlBox(fastCard); } catch (eBox) { box = null; }
          if (!box) return;
          try { S.avlBoxClickedAtMs = Date.now(); } catch (eGate) {}
          qbDispatchClick(box);
          if (!loggedFast) {
            loggedFast = true;
            try { log('Fast-retry: booking not yet started — re-clicking availability cell'); } catch (eLog) {}
          }
        } catch (eTick) {}
      }, 350);
      S.notYetRetryTimer = timerId;
      try { S.notYetRetryStartedAtMs = startedAt; } catch (eStore) {}
      return true;
    } catch (e) {
      return false;
    }
  }

  async function selectTrainAndBook() {
    var cards = document.querySelectorAll('app-train-avl-enq');
    if (!cards.length) return false;

    setStage('TRAIN_SELECTION', 'Searching train list for ' + (DATA.trainNumber || 'manual pick'));
    var cleanTrain = upper(DATA.trainNumber);
    if (INVALID_TRAINS.has(cleanTrain)) {
      emitDiag('TRAIN_LIST', 'FAIL', 'No valid train configured (' + cleanTrain + ')');
      halt('No valid train selected — pick train and class manually');
      return true;
    }

    var targetCard = null;
    for (var i = 0; i < cards.length; i++) {
      var header = cards[i].querySelector('.train-heading') || cards[i];
      if (upper(header.innerText || header.textContent).indexOf(cleanTrain) !== -1) {
        targetCard = cards[i];
        break;
      }
    }
    if (!targetCard) {
      reportMissingSelector('TRAIN_LIST', 'app-train-avl-enq for train ' + cleanTrain);
      // Backup-train suggestion (additive, only when configured): the list may
      // still be rendering, so only suggest after the primary card has been
      // missing for a sustained period while other cards are present.
      if (qbFallbackConfigured()) {
        if (!S.qbTrainMissingSinceMs) {
          S.qbTrainMissingSinceMs = Date.now();
        } else if (Date.now() - S.qbTrainMissingSinceMs > 10000) {
          qbEmitTrainFallback('PRIMARY_TRAIN_UNAVAILABLE');
        }
      }
      return true;
    }
    S.qbTrainMissingSinceMs = 0;
    emitDiag('TRAIN_LIST', 'PASS', 'Matched train card ' + cleanTrain);

    if (isLoaderPresent()) {
      setStage('TRAIN_SELECTION', 'Loading availability for ' + cleanTrain + ' (' + DATA.travelClass + ')');
      return true;
    }

    var avlStatus = extractAvailabilityText(targetCard);
    reportAvailability(avlStatus);

    // Early-click guard: IRCTC "not yet started" style toasts mean we fired
    // 1-2s prematurely. Backdate the re-click gates AND start the 350ms
    // fast-retry interval (qbStartNotYetRetry) so the availability cell is
    // re-clicked within 350ms once slots actually open, not just on the
    // next ~900ms main tick.
    try {
      var bodyTxtNow = upper(document.body ? (document.body.innerText || document.body.textContent || '') : '');
      if (bodyTxtNow.indexOf('NOT YET STARTED') !== -1 ||
          bodyTxtNow.indexOf('TATKAL BOOKING NOT ALLOWED') !== -1 ||
          bodyTxtNow.indexOf('BOOKING NOT ALLOWED') !== -1 ||
          bodyTxtNow.indexOf('BOOKING IS NOT YET') !== -1 ||
          bodyTxtNow.indexOf('NOT YET OPEN') !== -1) {
        if (!S.notYetStartedDiagSent) {
          S.notYetStartedDiagSent = true;
          emitDiag('CLASS_AVAILABILITY', 'PASS', 'Booking not yet started — will retry availability click');
        }
        S.classClickedAtMs = 0;
        S.avlBoxClickedAtMs = 0;
        if (!S.bookClicked) {
          // Book Now was not actually advancing: allow an immediate retry.
          S.bookClickedAtMs = 0;
        }
        qbStartNotYetRetry(targetCard);
        return true;
      }
      S.notYetStartedDiagSent = false;
      qbStopNotYetRetry();
    } catch (eNy) {}

    // Tatkal high-load unlocker: toast visible + Book Now not yet clicked →
    // dismiss the blocking toast and run the bounded surgical retry loop
    // (no page reload; session/queue preserved). Dormant in the normal path.
    try {
      if (!S.bookClicked && qbHighLoadToastVisible()) {
        qbDismissHighLoadToast();
        qbStartHighLoadUnlockRetry(targetCard);
        return true;
      }
    } catch (eHl) {}

    if (DATA.clickOption === 1) {
      setStage('TRAIN_SELECTION', 'Manual mode — tap class & Book Now');
      emitDiag('CLASS_AVAILABILITY', 'PASS', 'Manual mode — awaiting class/Book Now');
      return true;
    }

    var waitMs = shouldWaitForOpenWindow();
    if (waitMs > 0) {
      if (!S.avlWaitingScheduled) {
        S.avlWaitingScheduled = true;
        showStopRefreshButton();
        setTimeout(function() { S.avlTimerDone = true; }, waitMs);
      }
      // Live countdown streamed every tick (single-tab banner + grid footer
      // via stageMessage telemetry).
      var fireDate = new Date(S.avlFireAtMs || (Date.now() + waitMs));
      var pad2 = function(v) { return (v < 10 ? '0' : '') + v; };
      var fireClock = pad2(fireDate.getHours()) + ':' + pad2(fireDate.getMinutes()) + ':' + pad2(fireDate.getSeconds());
      setStage('TRAIN_SELECTION', '⏳ Waiting for ' + fireClock + ' (' + Math.ceil(waitMs / 1000) + 's)');
      if (S.stopRefreshClicked) {
        setStage('TRAIN_SELECTION', 'Refresh stopped — tap class & Book Now manually');
        emitDiag('CLASS_AVAILABILITY', 'PASS', 'User stopped refresh — manual selection');
        return true;
      }
      return true;
    }

    // Recover a genuinely stalled Book Now click only after the cooldown; never re-click
    // while a booking-continuation confirmation is visible.
    var nowMs = Date.now();
    if (hasVisibleConfirmDialog()) {
      S.confirmDialogSeen = true;
      if (!S.bookClicked) {
        S.bookClicked = true;
        S.bookClickedAtMs = nowMs;
      }
    } else if (bookingFlowAdvanced()) {
      resetBookNowLock();
    } else if (S.bookClicked && S.bookClickedAtMs > 0 && (nowMs - S.bookClickedAtMs > 3500) &&
               nowMs >= (S.bookNowCooldownUntilMs || 0)) {
      S.bookClicked = false;
      S.bookClickedAtMs = 0;
      S.bookNowAcceptClicked = false;
    }

    var hasSelected = !!targetCard.querySelector('.selected-class');
    var avlLoaded = isLoadedAvailabilityBox(targetCard);
    var hasDateBoxes = !!targetCard.querySelector('td.link .pre-avl');
    var rightTabActive = isCorrectClassTabActive(targetCard, DATA.travelClass);

    // Step 1 (clickInitialClass parity): Click the class tab if not expanded yet or wrong class active
    if ((!avlLoaded && !hasDateBoxes) || !rightTabActive) {
      if (!S.trainSelected || !rightTabActive || (Date.now() - S.classClickedAtMs > 2500)) {
        var tile = findLeafClassTile(targetCard, DATA.travelClass);
        if (tile) {
          S.trainSelected = true;
          S.classClickedAtMs = Date.now();
          qbScrollCardIntoView(targetCard);
          qbDispatchClick(tile);
          log('Clicked class ' + DATA.travelClass + ' on train ' + cleanTrain);
          await sleep(500);
          if (S.gen !== MY_GEN) return true;
          if (isLoaderPresent()) return true;
          avlStatus = extractAvailabilityText(targetCard);
          reportAvailability(avlStatus);
          hasSelected = !!targetCard.querySelector('.selected-class');
          avlLoaded = isLoadedAvailabilityBox(targetCard);
          hasDateBoxes = !!targetCard.querySelector('td.link .pre-avl');
        } else if (!targetCard.querySelector('.pre-avl') && !avlLoaded) {
          reportMissingSelector('CLASS_AVAILABILITY', 'class tile (' + DATA.travelClass + ')');
        }
      }
    }

    if (isLoaderPresent()) return true;

    // Step 2 / 4b (clickClassBox parity): select the journey-date .pre-avl
    // box until .selected-class is applied. Real pointer/mouse sequence via
    // qbDispatchClick; if the tile shows no selected/active marker within
    // ~600ms, retry the click exactly once (bounded, re-found tile).
    if (!hasSelected && (avlLoaded || hasDateBoxes || targetCard.querySelector('.pre-avl'))) {
      var preAvlBox = findMatchingPreAvlBox(targetCard);
      if (preAvlBox && (!S.avlBoxClickedAtMs || (Date.now() - S.avlBoxClickedAtMs > 700))) {
        S.avlBoxClickedAtMs = Date.now();
        qbDispatchClick(preAvlBox);
        log('Clicked .pre-avl slot for ' + cleanTrain + ' (' + DATA.travelClass + ')');
        emitDiag('CLASS_AVAILABILITY', 'PASS', 'Clicked .pre-avl for ' + cleanTrain + ' (' + DATA.travelClass + ')');
        await sleep(300);
        if (S.gen !== MY_GEN) return true;
        avlStatus = extractAvailabilityText(targetCard);
        reportAvailability(avlStatus);
        hasSelected = !!targetCard.querySelector('.selected-class');
        if (!hasSelected && !qbPreAvlTileSelected(targetCard, preAvlBox)) {
          await sleep(300);
          if (S.gen !== MY_GEN) return true;
          hasSelected = !!targetCard.querySelector('.selected-class');
          if (!hasSelected && !qbPreAvlTileSelected(targetCard, preAvlBox)) {
            var retryBox = null;
            try { retryBox = findMatchingPreAvlBox(targetCard); } catch (eRetryFind) { retryBox = null; }
            if (!retryBox) retryBox = preAvlBox;
            S.avlBoxClickedAtMs = Date.now();
            qbDispatchClick(retryBox);
            log('Retried .pre-avl slot click for ' + cleanTrain + ' (' + DATA.travelClass + ')');
            await sleep(300);
            if (S.gen !== MY_GEN) return true;
            avlStatus = extractAvailabilityText(targetCard);
            reportAvailability(avlStatus);
            hasSelected = !!targetCard.querySelector('.selected-class');
          }
        }
      }
    }

    if (isLoaderPresent()) return true;

    // Backup-class walking (additive, only when backups are configured): the
    // currently selected class on the primary train is unavailable, so try the
    // next backup class tile on the SAME card (one switch per tick; this never
    // consumes a Book Now attempt). When every backup class is exhausted,
    // suggest the backup train to Kotlin instead of clicking Book Now.
    if (qbFallbackConfigured() && hasSelected && !S.bookClicked && !hasVisibleConfirmDialog()) {
      var qbCurAvl = extractAvailabilityText(targetCard);
      if (qbIsUnavailableAvl(qbCurAvl)) {
        var qbSwitched = await qbTryNextBackupClass(targetCard);
        if (S.gen !== MY_GEN) return true;
        if (qbSwitched) return true;
        qbEmitTrainFallback(qbCurAvl || 'PRIMARY_CLASS_UNAVAILABLE');
        return true;
      }
    }

    var hasAnyPreAvl = !!targetCard.querySelector('.pre-avl');
    if (hasAnyPreAvl && !hasSelected) {
      return true;
    }

    // Step 3 / 4c (clickBookNowTrain parity): ONLY click Book Now when enabled AND without disable-book
    var bookCooldownActive = !!S.bookNowCooldownUntilMs && Date.now() < S.bookNowCooldownUntilMs;
    if ((S.bookClickCount || 0) >= 3 && !S.bookClicked && !bookCooldownActive) {
      if (!S.bookNowCapAttentionSent) {
        S.bookNowCapAttentionSent = true;
        emit('attention', 'Book Now clicked repeatedly without advancing — check train/class manually');
      }
      emitDiag('CLASS_AVAILABILITY', 'FAIL', 'Book Now attempt cap reached');
      halt('Book Now did not advance after retries — select train/class manually');
      return true;
    }
    if (!S.bookClicked && !bookCooldownActive && !hasVisibleConfirmDialog()) {
      var bookBtn = qbFindEnabledBookNow(targetCard);
      if (bookBtn) {
        S.bookClicked = true;
        S.bookClickedAtMs = Date.now();
        S.bookNowCooldownUntilMs = S.bookClickedAtMs + 12000;
        S.bookClickCount = (S.bookClickCount || 0) + 1;
        qbDispatchClick(bookBtn);
        log('Clicked Book Now for ' + cleanTrain + ' (' + DATA.travelClass + ')');
        emitDiag('CLASS_AVAILABILITY', 'PASS', 'Clicked Book Now for ' + cleanTrain + ' (' + DATA.travelClass + ')');
        // p-confirmdialog may appear a beat after Book Now: accept "Yes"
        // now via the shared helper. A later appearance is still accepted
        // each tick by dismissOverlays -> acceptConfirmationDialogs.
        await sleep(300);
        if (S.gen !== MY_GEN) return true;
        try { if (hasVisibleConfirmDialog()) acceptConfirmationDialogs(); } catch (eConfirm) {}
      } else {
        var anyBookBtns = targetCard.querySelectorAll('button.btnDefault.train_Search, button.train_Search, button');
        var foundAnyBookBtn = false;
        for (var b = 0; b < anyBookBtns.length && !foundAnyBookBtn; b++) {
          if (upper(anyBookBtns[b].innerText || anyBookBtns[b].textContent).indexOf('BOOK NOW') !== -1) foundAnyBookBtn = true;
        }
        if (!foundAnyBookBtn) {
          reportMissingSelector('CLASS_AVAILABILITY', 'Book Now button (button.btnDefault.train_Search)');
        }
      }
    }
    return true;
  }

  function ensureElapsedTimerBox() {
    var box = document.getElementById('timerBox');
    if (!box) {
      box = document.createElement('div');
      box.id = 'timerBox';
      box.textContent = S.elapsedSec + 's';
      box.style.cssText = 'position:fixed;bottom:61px;left:10px;width:40px;height:40px;background:#d32f2f;color:#fff;font-weight:bold;font-size:14px;border-radius:8px;display:flex;align-items:center;justify-content:center;z-index:999999;box-shadow:0 2px 6px rgba(0,0,0,0.4);pointer-events:none;';
      document.body.appendChild(box);
    }
    if (!S.timerInterval) {
      S.timerInterval = setInterval(function() {
        var inp = document.querySelector('#mobileNumber, input[formcontrolname="passengerName"], app-passenger');
        if (!inp || document.querySelector('app-review-booking')) {
          clearInterval(S.timerInterval);
          S.timerInterval = null;
          var oldBox = document.getElementById('timerBox');
          if (oldBox && oldBox.parentNode) oldBox.parentNode.removeChild(oldBox);
          return;
        }
        S.elapsedSec += 1;
        var b = document.getElementById('timerBox');
        if (b) b.textContent = S.elapsedSec + 's';
        emit('elapsed', S.elapsedSec);
      }, 1000);
    }
  }

  function clearTimerAndRetryUi() {
    if (S.timerInterval) {
      clearInterval(S.timerInterval);
      S.timerInterval = null;
    }
    var box = document.getElementById('timerBox');
    if (box && box.parentNode) box.parentNode.removeChild(box);
    var stopBtn = document.getElementById('stopRefreshBtn');
    if (stopBtn && stopBtn.parentNode) stopBtn.parentNode.removeChild(stopBtn);
  }

  // Post-payment outcome detection: mirrors PaymentOutcomeDetector (Kotlin).
  // Emits 'payment_outcome' {kind,pnr,message,url} once per kind per page;
  // PENDING may later upgrade to BOOKED/FAILED. Returns true when a payment
  // outcome is showing so no other automation step runs afterwards.
  function handlePostPaymentOutcome() {
    try {
      var t = document.body ? (document.body.innerText || document.body.textContent || '') : '';
      t = String(t).slice(0, 20000);
      var up = upper(t);
      if (!up) return false;
      var pnr = '';
      var pnrMatch = up.match(/PNR[^0-9]{0,24}?([0-9]{10})/);
      if (pnrMatch) pnr = pnrMatch[1];
      var bookedPhrases = ['BOOKING CONFIRMATION', 'TICKET BOOKED', 'SUCCESSFULLY BOOKED', 'YOUR TICKET HAS BEEN BOOKED', 'BOOKING SUCCESSFUL', 'TICKET CONFIRMED'];
      var isBooked = !!pnr;
      for (var i = 0; i < bookedPhrases.length && !isBooked; i++) {
        if (up.indexOf(bookedPhrases[i]) !== -1) isBooked = true;
      }
      if (!isBooked && document.querySelector && document.querySelector('app-booking-confirmation')) isBooked = true;
      var failedPhrases = ['TRANSACTION FAILED', 'PAYMENT FAILED', 'BOOKING FAILED', 'PAYMENT DECLINED', 'TRANSACTION DECLINED', 'PAYMENT UNSUCCESSFUL', 'TXN FAILED', 'BOOKING CANNOT BE COMPLETED'];
      var failPhrase = '';
      for (var j = 0; j < failedPhrases.length; j++) {
        if (up.indexOf(failedPhrases[j]) !== -1) { failPhrase = failedPhrases[j]; break; }
      }
      var paidPhrases = ['PAYMENT SUCCESSFUL', 'PAYMENT COMPLETED', 'TRANSACTION SUCCESSFUL', 'PAYMENT PENDING', 'TRANSACTION PENDING', 'PAYMENT IS BEING PROCESSED', 'CHECKING PAYMENT STATUS'];
      var isPaid = false;
      for (var k = 0; k < paidPhrases.length; k++) {
        if (up.indexOf(paidPhrases[k]) !== -1) { isPaid = true; break; }
      }
      // Ticket details for the BOOKED banner: booking status
      // (CNF / RAC / WL<n>), train number, coach + berth.
      var statusText = '';
      var wlMatch = up.match(/WL\s*-?\s*(\d{1,3})/);
      if (wlMatch) {
        statusText = 'WL ' + wlMatch[1];
      } else if (up.indexOf('RAC') !== -1) {
        statusText = 'RAC';
      } else if (up.indexOf('CNF') !== -1 || up.indexOf('CONFIRMED') !== -1) {
        statusText = 'CNF';
      } else if (up.indexOf('CAN/CNF') !== -1 || up.indexOf('NOT CONFIRMED') !== -1) {
        statusText = 'NOT CONFIRMED';
      }
      var trainNumber = '';
      var trainMatch = up.match(/TRAIN\s*(?:NO|NUMBER)?[^0-9]{0,12}(\d{5})/);
      if (!trainMatch) trainMatch = up.match(/(\d{5})\s+[A-Z][A-Z ]{2,30}(EXPRESS|MAIL|SUPERFAST|VANDE)/);
      if (trainMatch) trainNumber = trainMatch[1];
      var coachBerth = '';
      var coachMatch = up.match(/COACH\s*[:\-]?\s*([A-Z]{1,2}\d{1,3})/);
      var berthMatch = up.match(/(?:BERTH|SEAT\s*NO\.?)\s*[:\-]?\s*(\d{1,3})/);
      if (coachMatch) coachBerth = coachMatch[1];
      if (berthMatch) coachBerth = coachBerth ? (coachBerth + ' • ' + berthMatch[1]) : berthMatch[1];

      var kind = '';
      var message = '';
      if (isBooked) {
        kind = 'BOOKED';
        if (pnr) {
          message = 'BOOKED • PNR ' + pnr + (statusText ? ' (' + statusText + ')' : '');
          if (trainNumber) message += ' • Train ' + trainNumber;
          if (coachBerth) message += ' • Coach/Berth ' + coachBerth;
        } else {
          message = 'Ticket Booked — booking confirmation reached';
        }
      } else if (failPhrase) {
        kind = 'FAILED';
        var idx = up.indexOf(failPhrase);
        var start = Math.max(0, idx - 40);
        var snippet = norm(t.slice(start, idx + failPhrase.length + 180));
        message = 'PAYMENT FAILED / PENDING: ' + (snippet || failPhrase);
      } else if (isPaid) {
        kind = 'PENDING';
        message = 'Payment completed — checking IRCTC ticket confirmation...';
      }
      if (!kind) return false;
      if (S.paymentOutcomeKind === kind) return true;
      S.paymentOutcomeKind = kind;
      emit('payment_outcome', JSON.stringify({
        kind: kind, pnr: pnr, message: message, url: getCurrentHref(),
        statusText: statusText, trainNumber: trainNumber, coachBerth: coachBerth
      }));
      log(message);
      emitDiag('PAYMENT', kind === 'FAILED' ? 'FAIL' : 'PASS', 'PAYMENT ' + kind + ': ' + message);
      if (kind === 'BOOKED') {
        clearTimerAndRetryUi();
        setStage('COMPLETED', message);
      }
      return true;
    } catch (e) {
      return false;
    }
  }

  function showStopRefreshButton() {
    var btn = document.getElementById('stopRefreshBtn');
    if (btn) return;
    btn = document.createElement('button');
    btn.id = 'stopRefreshBtn';
    btn.textContent = 'Stop refresh';
    btn.style.cssText = 'position:fixed;bottom:61px;left:60px;padding:8px 14px;background:#9C5DF7;color:#fff;font-weight:bold;font-size:13px;border:none;border-radius:18px;z-index:999999;box-shadow:0 2px 8px rgba(0,0,0,0.35);';
    btn.onclick = function() {
      S.stopRefreshClicked = true;
      if (btn.parentNode) btn.parentNode.removeChild(btn);
      log('User tapped Stop refresh');
    };
    document.body.appendChild(btn);
  }

  function isRadioSelected(el) {
    if (!el) return false;
    if (el.checked === true) return true;
    var aria = el.getAttribute ? el.getAttribute('aria-checked') : null;
    if (aria === 'true' || aria === 'checked') return true;
    var cls = String(el.className || '');
    var padded = ' ' + cls.replace(/[\s]+/g, ' ') + ' ';
    if (padded.indexOf(' ui-state-active ') !== -1 || padded.indexOf(' p-radiobutton-checked ') !== -1 ||
        padded.indexOf(' p-highlight ') !== -1 || padded.indexOf(' active ') !== -1) {
      return true;
    }
    var host = el.closest ? el.closest('p-radiobutton, label, div[role="radio"]') : null;
    if (host) {
      var hostAria = host.getAttribute ? host.getAttribute('aria-checked') : null;
      if (hostAria === 'true' || hostAria === 'checked') return true;
      var inp = host.querySelector('input[type="radio"]');
      if (inp && inp.checked) return true;
      var box = host.querySelector('.ui-radiobutton-box, .p-radiobutton-box');
      if (box) {
        var boxAria = box.getAttribute ? box.getAttribute('aria-checked') : null;
        if (boxAria === 'true' || String(box.className || '').indexOf('active') !== -1) return true;
      }
    }
    return false;
  }

  function adjacentElement(el, offset) {
    if (!el) return null;
    if (offset > 0 && el.nextElementSibling) return el.nextElementSibling;
    if (offset < 0 && el.previousElementSibling) return el.previousElementSibling;
    var p = el.parentElement;
    if (!p || !p.children) return null;
    var ch = p.children;
    for (var i = 0; i < ch.length; i++) {
      if (ch[i] === el) return ch[i + offset] || null;
    }
    return null;
  }

  function findAdjacentRadioLabel(radioHost) {
    if (!radioHost) return null;
    var sib = adjacentElement(radioHost, 1);
    if (sib && (sib.tagName === 'LABEL' || String(sib.className || '').indexOf('radiobutton-label') !== -1)) {
      return sib;
    }
    var prev = adjacentElement(radioHost, -1);
    if (prev && (prev.tagName === 'LABEL' || String(prev.className || '').indexOf('radiobutton-label') !== -1)) {
      return prev;
    }
    var parent = radioHost.parentElement;
    if (parent && parent.querySelectorAll && parent.querySelectorAll('p-radiobutton, input[type="radio"]').length === 1) {
      return parent.querySelector('label');
    }
    return null;
  }

  function radioHostText(radioHost) {
    if (!radioHost) return '';
    var parts = [
      radioHost.getAttribute ? (radioHost.getAttribute('label') || '') : '',
      radioHost.getAttribute ? (radioHost.getAttribute('aria-label') || '') : '',
      radioHost.innerText || radioHost.textContent || ''
    ];
    var adj = findAdjacentRadioLabel(radioHost);
    if (adj) parts.push(adj.innerText || adj.textContent || '');
    var parent = radioHost.parentElement;
    if (parent && parent.querySelectorAll && parent.querySelectorAll('p-radiobutton, input[type="radio"]').length === 1) {
      parts.push(parent.innerText || parent.textContent || '');
    }
    return upper(parts.join(' '));
  }

  function resolveRadioParts(target) {
    if (!target) return { host: null, box: null, inp: null, lbl: null };
    var host = (target.closest && target.closest('p-radiobutton, div[role="radio"]')) || target;
    var box = (host.querySelector && host.querySelector('.ui-radiobutton-box, .p-radiobutton-box, div[role="radio"]')) ||
      (target.tagName !== 'INPUT' ? target : null);
    var inp = (host.querySelector && host.querySelector('input[type="radio"]')) ||
      (target.tagName === 'INPUT' ? target : null);
    var lbl = (host.querySelector && host.querySelector('label')) || null;
    if (!lbl && inp && inp.id) {
      lbl = document.querySelector('label[for="' + inp.id + '"]');
    }
    if (!lbl) {
      lbl = findAdjacentRadioLabel(host);
    }
    return { host: host, box: box, inp: inp, lbl: lbl };
  }

  function findRadioByLabel(pattern) {
    var needle = upper(pattern);
    if (!needle) return null;

    var pRadios = document.querySelectorAll('p-radiobutton');
    for (var i = 0; i < pRadios.length; i++) {
      var pr = pRadios[i];
      if (radioHostText(pr).indexOf(needle) !== -1) {
        return pr.querySelector('.ui-radiobutton-box, .p-radiobutton-box, div[role="radio"], input[type="radio"]') || pr;
      }
    }

    var labels = document.querySelectorAll('label');
    for (var l = 0; l < labels.length; l++) {
      var lbl = labels[l];
      var lt = upper((lbl.innerText || lbl.textContent || '') + ' ' + (lbl.getAttribute ? (lbl.getAttribute('aria-label') || '') : ''));
      if (!lt || lt.indexOf(needle) === -1) continue;
      var forId = lbl.getAttribute ? lbl.getAttribute('for') : null;
      var linked = forId ? document.getElementById(forId) : null;
      if (linked) {
        var linkedHost = (linked.closest && linked.closest('p-radiobutton')) || linked;
        return linkedHost.querySelector('.ui-radiobutton-box, .p-radiobutton-box, div[role="radio"], input[type="radio"]') || linkedHost;
      }
      var inside = lbl.querySelector('p-radiobutton, .ui-radiobutton-box, .p-radiobutton-box, div[role="radio"], input[type="radio"]');
      if (inside) {
        var insideHost = (inside.closest && inside.closest('p-radiobutton')) || inside;
        return insideHost.querySelector('.ui-radiobutton-box, .p-radiobutton-box, div[role="radio"], input[type="radio"]') || insideHost;
      }
      var lp = lbl.parentElement;
      if (lp && lp.querySelectorAll && lp.querySelectorAll('p-radiobutton, input[type="radio"]').length === 1) {
        var single = lp.querySelector('.ui-radiobutton-box, .p-radiobutton-box, div[role="radio"], input[type="radio"]') || lp.querySelector('p-radiobutton');
        if (single) return single;
      }
    }

    var inputs = document.querySelectorAll('input[type="radio"]');
    for (var k = 0; k < inputs.length; k++) {
      var inp = inputs[k];
      if (radioHostText(inp).indexOf(needle) !== -1) {
        var inpHost = (inp.closest && inp.closest('p-radiobutton')) || inp;
        return inpHost.querySelector('.ui-radiobutton-box, .p-radiobutton-box, div[role="radio"]') || inp;
      }
    }
    return null;
  }

  function dispatchRadioEvents(el) {
    if (!el) return;
    var inp = el.tagName === 'INPUT' ? el : (el.querySelector ? el.querySelector('input[type="radio"]') : null);
    if (!inp) return;
    try { inp.dispatchEvent(new Event('click', { bubbles: true })); } catch (e0) {}
    try { inp.dispatchEvent(new Event('input', { bubbles: true })); } catch (e1) {}
    try { inp.dispatchEvent(new Event('change', { bubbles: true })); } catch (e2) {}
  }

  // Ensures the saved passenger-page payment mode is actually checked before Continue.
  // Verifies aria-checked / :checked / .ui-state-active and retries the PrimeNG container/label/input.
  async function ensurePaymentModeSelected() {
    // QR gate (reference chain): BHIM/UPI radio (₹10+GST) — it lands on
    // IRCTC's Pay & Book UPI provider page (PhonePe/Paytm/PayU). The ₹15
    // Credit radio routes to Multiple→PayU checkout with no UPI QR.
    var qrGate = DATA.qrPayment === true;
    var wantsBhim = qrGate || DATA.paymentModeCode === 1;
    var label = wantsBhim ? 'BHIM/UPI' : 'Credit & Debit Cards';
    var patterns = wantsBhim
      ? ['Pay through BHIM/UPI', 'BHIM/UPI', 'BHIM / UPI', '10/-']
      : ['Pay through Credit & Debit Cards', 'Credit & Debit Cards', 'Cards, Net banking', '15/-'];
    var target = null;
    for (var p = 0; p < patterns.length && !target; p++) {
      target = findRadioByLabel(patterns[p]);
    }
    if (!target) {
      // Never mix p-radiobutton and input[name="paymentType"] in one list: each PrimeNG row has both (pymt_mode * 2 + 1).
      var primeHosts = document.querySelectorAll('p-radiobutton[name="paymentType"]');
      if (primeHosts.length > DATA.paymentModeCode) {
        target = primeHosts[DATA.paymentModeCode];
      } else {
        var nativeInps = document.querySelectorAll('input[type="radio"][name="paymentType"]');
        if (nativeInps.length > DATA.paymentModeCode) {
          target = nativeInps[DATA.paymentModeCode];
        }
      }
    }
    if (!target) {
      if (!S.payModeWaitStartMs) {
        S.payModeWaitStartMs = Date.now();
      }
      if (Date.now() - (S.payModeWaitStartMs || 0) < 6000) {
        return false; // give the PrimeNG payment group time to mount
      }
      var anyPayRadio = document.querySelectorAll('p-radiobutton[name="paymentType"], input[type="radio"][name="paymentType"]');
      if (anyPayRadio.length > 0) {
        // Payment radios exist but could not be matched: never continue with an unverified mode.
        emitDiag('PASSENGER_FILL', 'FAIL', 'Payment mode radio not found: ' + label);
        halt('Select payment mode manually: ' + label);
        return false;
      }
      emitDiag('PASSENGER_FILL', 'FAIL', 'Payment mode radio not found: ' + label);
      halt('Select payment mode manually: ' + label);
      return false;
    }
    S.payModeWaitStartMs = 0;
    S.payModeLabel = label;
    if (isRadioSelected(target)) {
      S.payModeVerified = true;
      return true;
    }
    S.payModeVerified = false;
    var now = Date.now();
    if (now < (S.payModeRetryAtMs || 0)) return false;
    S.payModeAttempts = (S.payModeAttempts || 0) + 1;
    S.payModeRetryAtMs = now + 700;

    var parts = resolveRadioParts(target);
    scrollElCenter(parts.box || parts.host || target);
    if (parts.box) {
      clickEl(parts.box);
      dispatchRadioEvents(parts.box);
    }
    if (parts.lbl && parts.lbl !== parts.box) {
      clickEl(parts.lbl);
    }
    if (parts.inp && parts.inp !== parts.box) {
      clickEl(parts.inp);
      dispatchRadioEvents(parts.inp);
    }
    if (parts.host && parts.host !== parts.box && parts.host !== parts.inp) {
      clickEl(parts.host);
      dispatchRadioEvents(parts.host);
    }
    await sleep(120);
    if (S.gen !== MY_GEN) return false;
    S.payModeVerified = isRadioSelected(target) ||
      (parts.box && isRadioSelected(parts.box)) ||
      (parts.inp && parts.inp.checked === true) ||
      isRadioSelected(parts.host);
    if (S.payModeVerified) {
      log('Payment mode verified: ' + label);
      emitDiag('PASSENGER_FILL', 'PASS', 'Payment mode verified: ' + label);
    }
    return S.payModeVerified;
  }

  function setCheckboxByPattern(pattern, checked) {
    var boxes = document.querySelectorAll('p-checkbox, input[type="checkbox"]');
    for (var i = 0; i < boxes.length; i++) {
      var el = boxes[i];
      var wrap = (el.closest && el.closest('p-checkbox')) || el.parentElement || el;
      var txt = upper(wrap.innerText || wrap.textContent);
      if (!txt || txt.indexOf(upper(pattern)) === -1) continue;
      var native = wrap.querySelector('input[type="checkbox"]');
      var box = wrap.querySelector('.ui-chkbox-box, .p-checkbox-box');
      var curChecked = native ? native.checked : (box && box.classList.contains('ui-state-active'));
      if (Boolean(curChecked) !== Boolean(checked)) {
        clickEl(box || native || wrap);
      }
      return true;
    }
    return false;
  }

  async function fillPassengers() {
    var passPage = document.querySelector('app-passenger-input, app-passenger, #mobileNumber, input[formcontrolname="passengerName"]');
    if (!passPage) return false;
    if (document.querySelector('app-review-booking')) return false;
    // Session expired mid-flow: the login dialog is back over the passenger
    // page. Fall through to handleLogin (later in this tick) instead of
    // clicking Continue behind the modal.
    if (detectLoginModal()) return false;

    // Passenger-page CAPTCHA (when present): surface the magnifier image and
    // focus/zoom the field without blocking the passenger fills below.
    var passCaptchaVisible = false;
    var passCaptchaVal = '';
    try {
      var passCaptchaInp = qbFindCaptchaInput('REVIEW') || document.querySelector('input#captcha, .captcha_div input');
      if (passCaptchaInp && isVisible(passCaptchaInp)) {
        passCaptchaVisible = true;
        passCaptchaVal = String(passCaptchaInp.value || '').trim();
        qbEmitCaptchaImage('PASSENGER', passCaptchaInp);
        if (!S.passengerCaptchaFocused && document.activeElement !== passCaptchaInp) {
          S.passengerCaptchaFocused = true;
          focusCaptchaField(passCaptchaInp, null);
        } else if (document.activeElement === passCaptchaInp) {
          focusCaptchaField(passCaptchaInp, null);
        }
      }
    } catch (ePassCap) {}

    setStage('PASSENGER_DETAILS', 'Auto-filling Passenger Details');
    ensureElapsedTimerBox();

    // Watch passenger-page error toast + auto-retry (pretty_login.js L1210-1220)
    var errToast = document.querySelector('p-toastitem .ui-toast-message-error, .ui-toast-message-error, p-toast .p-toast-message-error, p-toastitem');
    if (errToast && isVisible(errToast)) {
      var errTxt = norm(errToast.innerText || errToast.textContent);
      if (errTxt) log('IRCTC passenger error toast: ' + errTxt);
      if (DATA.autoRetryOnError && !S.stopRefreshClicked) {
        showStopRefreshButton();
        var closeToast = errToast.querySelector('a, .ui-toast-close-icon, .p-toast-icon-close');
        if (closeToast) clickEl(closeToast);
        if (!isLoaderPresent() && Date.now() >= S.retryAtMs) {
          S.retryAtMs = Date.now() + 1600;
          S.passengerContinueClicked = false;
        }
      }
    }

    if (isLoaderPresent()) return true;

    // Add adult rows until enough rows exist
    var rows = document.querySelectorAll('app-passenger');
    if (rows.length < DATA.passengers.length) {
      var addSpans = document.querySelectorAll('span, a, button');
      var foundAddBtn = false;
      for (var a = 0; a < addSpans.length; a++) {
        var at = upper(addSpans[a].innerText || addSpans[a].textContent);
        if (at.indexOf('ADD PASSENGER') !== -1 && isVisible(addSpans[a])) {
          foundAddBtn = true;
          clickEl(addSpans[a]);
          await sleep(250);
          return true;
        }
      }
      if (!foundAddBtn && rows.length === 0) {
        reportMissingSelector('PASSENGER_FILL', 'app-passenger row');
      }
    }

    var passengersVerified = true;
    rows = document.querySelectorAll('app-passenger');
    for (var i = 0; i < DATA.passengers.length; i++) {
      var p = DATA.passengers[i];
      var row = rows[i];
      if (!row) return true; // Wait strictly for row i; NEVER fall back to document!

      var nameInp = row.querySelector('p-autocomplete[formcontrolname="passengerName"] input, input[formcontrolname="passengerName"], input[placeholder*="Passenger Name"]');
      if (!nameInp) reportMissingSelector('PASSENGER_FILL', 'input[formcontrolname="passengerName"]');
      if (nameInp && norm(nameInp.value) !== norm(p.name) && document.activeElement !== nameInp) {
        nativeSetInputValue(nameInp, p.name, true);
        await humanDelay();
        if (S.gen !== MY_GEN) return true;
      }
      var ageInp = row.querySelector('input[formcontrolname="passengerAge"], input[placeholder*="Age"]');
      if (!ageInp) reportMissingSelector('PASSENGER_FILL', 'input[formcontrolname="passengerAge"]');
      if (ageInp && norm(ageInp.value) !== String(p.age) && document.activeElement !== ageInp) {
        nativeSetInputValue(ageInp, String(p.age), true);
        await humanDelay();
        if (S.gen !== MY_GEN) return true;
      }
      var genderSel = row.querySelector('select[formcontrolname="passengerGender"]');
      if (!genderSel) reportMissingSelector('PASSENGER_FILL', 'select[formcontrolname="passengerGender"]');
      if (genderSel) {
        var genderOk = setNativeSelect(genderSel, [p.genderLabel, p.genderCode]);
        if (!genderOk) {
          var gOpt = (genderSel.options && genderSel.selectedIndex >= 0) ? genderSel.options[genderSel.selectedIndex] : null;
          var gTxt = gOpt ? upper((gOpt.text || '') + ' ' + (gOpt.value || '')) : '';
          var gCodeHit = false;
          if (p.genderCode) {
            try { gCodeHit = (' ' + gTxt + ' ').indexOf(' ' + upper(p.genderCode) + ' ') !== -1; } catch (eGCode) { gCodeHit = false; }
          }
          if (!norm(gTxt) || (gTxt.indexOf(upper(p.genderLabel || '')) === -1 && !gCodeHit)) passengersVerified = false;
        }
        await humanDelay();
        if (S.gen !== MY_GEN) return true;
      }

      var berthSel = row.querySelector('select[formcontrolname="passengerBerthChoice"]');
      if (berthSel && p.berthCode) setNativeSelect(berthSel, [p.berthLabel, p.berthCode]);
      else if (!berthSel && p.berthCode) reportMissingSelector('PASSENGER_FILL', 'select[formcontrolname="passengerBerthChoice"]');

      var mealSel = row.querySelector('select[formcontrolname="passengerFoodChoice"]');
      if (!mealSel && ((p.mealCode && p.mealCode !== 'D') || DATA.noFood)) {
        reportMissingSelector('PASSENGER_FILL', 'select[formcontrolname="passengerFoodChoice"]');
      }
      if (mealSel && !DATA.noFood && p.mealCode !== 'D') {
        setNativeSelect(mealSel, [p.mealLabel, p.mealCode]);
      } else if (mealSel && DATA.noFood) {
        setNativeSelect(mealSel, ['NO FOOD', 'D']);
      }

      var natSel = row.querySelector('select[formcontrolname="passengerNationality"]');
      // Attempt-only: nationality defaults to India in the payload, so a
      // missing select is the common case and must not fail diagnostics.
      if (natSel && p.nationality) setNativeSelect(natSel, [p.nationality, 'IN']);

      if (nameInp && document.activeElement !== nameInp && norm(nameInp.value) !== norm(p.name)) passengersVerified = false;
      if (ageInp && document.activeElement !== ageInp && norm(ageInp.value) !== String(p.age)) passengersVerified = false;

      var optBerthBox = row.querySelector('input[formcontrolname="childBerthFlag"], input[formcontrolname="optBerth"]');
      if (optBerthBox && Boolean(optBerthBox.checked) !== Boolean(p.optBerth)) {
        clickEl(optBerthBox);
      }
      var bedRollBox = row.querySelector('input[formcontrolname="bedRoll"], input[formcontrolname="passengerBedRoll"]');
      if (bedRollBox && Boolean(bedRollBox.checked) !== Boolean(p.bedRoll)) {
        clickEl(bedRollBox);
      }
      // ID / concession / DOB / HP-card details: attempt fills when the
      // saved fields exist; absence is reported, never blocks Continue.
      if (p.idType) {
        var idTypeSel = row.querySelector('select[formcontrolname*="idType"], select[formcontrolname*="passengerIdType"], select[formcontrolname*="idCardType"]');
        if (idTypeSel) setNativeSelect(idTypeSel, [p.idType]);
        else reportMissingSelector('PASSENGER_FILL', 'passenger ID type select');
      }
      if (p.idNumber) {
        var idNumInp = row.querySelector('input[formcontrolname*="idNumber"], input[formcontrolname*="passengerId"], input[placeholder*="ID Card"], input[placeholder*="ID Number"]');
        if (idNumInp && document.activeElement !== idNumInp) nativeSetInputValue(idNumInp, p.idNumber, true);
        else if (!idNumInp) reportMissingSelector('PASSENGER_FILL', 'passenger ID number input');
      }
      if (p.concession) {
        var concSel = row.querySelector('select[formcontrolname*="concession"]');
        if (concSel) setNativeSelect(concSel, [p.concession]);
      }
      if (p.dob) {
        var dobInp = row.querySelector('input[formcontrolname*="dob"], input[formcontrolname*="dateOfBirth"]');
        if (dobInp && document.activeElement !== dobInp) nativeSetInputValue(dobInp, p.dob, true);
      }
      if (p.cardNo) {
        var hpCardInp = row.querySelector('input[formcontrolname*="cardNo"], input[formcontrolname*="idCardNo"], input[formcontrolname*="cardNumber"]');
        if (hpCardInp && document.activeElement !== hpCardInp) nativeSetInputValue(hpCardInp, p.cardNo, true);
        else if (!hpCardInp) reportMissingSelector('PASSENGER_FILL', 'HP/ID card number input');
      }
      if (p.cardValidity) {
        var hpValInp = row.querySelector('input[formcontrolname*="cardValidity"], input[formcontrolname*="cardValid"]');
        if (hpValInp && document.activeElement !== hpValInp) nativeSetInputValue(hpValInp, p.cardValidity, true);
      }
      {
        var bifBox = row.querySelector('input[formcontrolname*="bookIfBerth"], input[formcontrolname*="confirmBerthFlag"]');
        if (bifBox && Boolean(bifBox.checked) !== Boolean(p.bookIfBerth)) clickEl(bifBox);
      }
    }

    // Infant/child details
    var infantPending = false;
    var childrenComplete = true;
    if (DATA.children && DATA.children.length > 0) {
      var childRows = document.querySelectorAll('app-infant, div[formarrayname="infantList"] > div');
      if (!childRows.length) {
        var infNameEls = document.querySelectorAll('input[name="infant-name"]');
        var derived = [];
        for (var infIdx = 0; infIdx < infNameEls.length; infIdx++) {
          if (infNameEls[infIdx].parentNode && infNameEls[infIdx].parentNode.parentNode) {
            derived.push(infNameEls[infIdx].parentNode.parentNode);
          }
        }
        childRows = derived;
      }
      if (childRows.length < DATA.children.length) {
        var infLinks = document.querySelectorAll('span, a, button');
        for (var inf = 0; inf < infLinks.length; inf++) {
          var it = upper(infLinks[inf].innerText || infLinks[inf].textContent);
          if (it.indexOf('ADD INFANT') !== -1 && it.indexOf('WITHOUT') !== -1 && isVisible(infLinks[inf])) {
            clickEl(infLinks[inf]);
            await sleep(250);
            return true;
          }
        }
        // Reference (login.js autofillPassenger children loop) adds each infant
        // row via prenext[2] before filling it. Fall back to that control and
        // wait for the row instead of continuing without the child. Surface a
        // missing selector first so diagnostics stay accurate while waiting.
        reportMissingSelector('PASSENGER_FILL', 'infant row (app-infant)');
        var contPreCheck = document.querySelectorAll('button.mob-bot-btn.search_btn, button.train_Search.btnDefault[type="submit"], button.search_btn.train_Search, button[type="submit"]');
        var hasContPreCheck = false;
        for (var cp = 0; cp < contPreCheck.length; cp++) {
          if (upper(contPreCheck[cp].innerText || contPreCheck[cp].textContent).indexOf('CONTINUE') !== -1) {
            hasContPreCheck = true;
            break;
          }
        }
        if (!hasContPreCheck) {
          reportMissingSelector('PASSENGER_FILL', 'Continue button on passenger page');
        }
        var prenextEls = document.querySelectorAll('.prenext');
        var infantAddBtn = prenextEls.length > 2 ? prenextEls[2] : null;
        if (infantAddBtn && isVisible(infantAddBtn) && Date.now() - (S.infantAddClickedAtMs || 0) >= 2500) {
          S.infantAddClickedAtMs = Date.now();
          clickEl(infantAddBtn);
          log('Clicked prenext infant-add button');
          await sleep(250);
          if (S.gen !== MY_GEN) return true;
          infantPending = true;
        } else if (infantAddBtn && isVisible(infantAddBtn)) {
          // Add just clicked on an earlier tick: the row is still mounting.
          infantPending = true;
        }
      }
      childRows = document.querySelectorAll('app-infant, div[formarrayname="infantList"] > div');
      if (!childRows.length) {
        var infNameEls2 = document.querySelectorAll('input[name="infant-name"]');
        var derived2 = [];
        for (var infIdx2 = 0; infIdx2 < infNameEls2.length; infIdx2++) {
          if (infNameEls2[infIdx2].parentNode && infNameEls2[infIdx2].parentNode.parentNode) {
            derived2.push(infNameEls2[infIdx2].parentNode.parentNode);
          }
        }
        childRows = derived2;
      }
      if (childRows.length < DATA.children.length && infantPending) {
        // Row still mounting after the prenext.add click: do not Continue
        // without the child this tick (Continue gate below enforces it).
        childRows = [];
      }
      for (var c = 0; c < DATA.children.length; c++) {
        var ch = DATA.children[c];
        var crow = childRows[c];
        if (!crow) break;
        var cname = crow.querySelector('input[name="infant-name"], input[formcontrolname="name"], input[placeholder*="Name"]');
        if (cname && norm(cname.value) !== norm(ch.name) && document.activeElement !== cname) {
          nativeSetInputValue(cname, ch.name, true);
        }
        if (cname && document.activeElement !== cname && norm(cname.value) !== norm(ch.name)) childrenComplete = false;
        var cage = crow.querySelector('select[formcontrolname="age"], input[formcontrolname="age"]');
        if (cage && cage.tagName === 'SELECT') {
          setNativeSelect(cage, [String(ch.age)]);
        } else if (cage && document.activeElement !== cage) {
          nativeSetInputValue(cage, String(ch.age), true);
        }
        var cgen = crow.querySelector('select[formcontrolname="gender"]');
        if (cgen) setNativeSelect(cgen, [ch.genderLabel, ch.genderCode]);
      }
      if (childRows.length < DATA.children.length) childrenComplete = false;
    }

    if (DATA.boardingPoint) {
      await selectPrimeDropdown('p-dropdown[formcontrolname="boardingStation"], select[formcontrolname="boardingStation"]', [DATA.boardingPoint], false);
      if (S.gen !== MY_GEN) return true;
    }

    // Contact mobile
    var mobInp = document.querySelector('#mobileNumber, input[formcontrolname="mobileNumber"], #additionalMobileNumber');
    if (DATA.mobile && !mobInp) {
      reportMissingSelector('PASSENGER_FILL', '#mobileNumber');
    }
    if (mobInp && DATA.mobile && norm(mobInp.value) !== DATA.mobile && document.activeElement !== mobInp) {
      nativeSetInputValue(mobInp, DATA.mobile, true);
    }
    if (mobInp && DATA.mobile && document.activeElement !== mobInp && norm(mobInp.value) !== DATA.mobile) passengersVerified = false;

    // GST details (any invoice field enables the block; the GST checkbox
    // and GSTIN verification only run when a GSTIN is actually saved)
    var gstVerified = true;
    if (DATA.gstin || DATA.invoiceName || DATA.invoiceFlat || DATA.invoiceStreet ||
        DATA.invoicePin || DATA.invoiceArea || DATA.invoiceCity) {
      if (DATA.gstin) setCheckboxByPattern('GST', true);
      var gstIn = document.querySelector('input[formcontrolname="gstIn"], input[placeholder*="GSTIN"]');
      if (DATA.gstin && !gstIn) {
        reportMissingSelector('PASSENGER_FILL', 'GSTIN input (gstin form set but input absent)');
        gstVerified = false;
      }
      if (DATA.gstin && gstIn && document.activeElement !== gstIn) nativeSetInputValue(gstIn, DATA.gstin, true);
      if (DATA.gstin && gstIn && document.activeElement !== gstIn && norm(gstIn.value) !== norm(DATA.gstin)) gstVerified = false;
      var gstName = document.querySelector('input[formcontrolname="nameOnGst"]');
      if (gstName && DATA.invoiceName && document.activeElement !== gstName) nativeSetInputValue(gstName, DATA.invoiceName, true);
      var gstFlat = document.querySelector('input[formcontrolname="flat"]');
      if (gstFlat && DATA.invoiceFlat && document.activeElement !== gstFlat) nativeSetInputValue(gstFlat, DATA.invoiceFlat, true);
      var gstStreet = document.querySelector('input[formcontrolname="street"]');
      if (gstStreet && DATA.invoiceStreet && document.activeElement !== gstStreet) nativeSetInputValue(gstStreet, DATA.invoiceStreet, true);
      var gstPin = document.querySelector('input[formcontrolname="pin"]');
      if (gstPin && DATA.invoicePin && document.activeElement !== gstPin) nativeSetInputValue(gstPin, DATA.invoicePin, true);
      var gstArea = document.querySelector('input[formcontrolname="area"]');
      if (gstArea && DATA.invoiceArea && document.activeElement !== gstArea) nativeSetInputValue(gstArea, DATA.invoiceArea, true);
      var gstCity = document.querySelector('input[formcontrolname="city"], select[formcontrolname="city"]');
      if (gstCity && DATA.invoiceCity) {
        if (gstCity.tagName === 'SELECT') setNativeSelect(gstCity, [DATA.invoiceCity]);
        else if (document.activeElement !== gstCity) nativeSetInputValue(gstCity, DATA.invoiceCity, true);
      }
    }

    // Preferences
    var autoUp = document.getElementById('autoUpgradation');
    if (autoUp) {
      if (Boolean(autoUp.checked) !== Boolean(DATA.autoUpgradation)) clickEl(autoUp);
    } else {
      setCheckboxByPattern('Consider for Auto Upgradation', DATA.autoUpgradation);
    }

    var confBerths = document.getElementById('confirmberths');
    if (confBerths) {
      if (Boolean(confBerths.checked) !== Boolean(DATA.bookOnlyIfConfirmed)) clickEl(confBerths);
    } else {
      setCheckboxByPattern('Book only if confirm berths are allotted', DATA.bookOnlyIfConfirmed);
    }

    if (DATA.noFood) {
      var noFoodEl = document.getElementById('noFood');
      if (noFoodEl && !noFoodEl.checked) clickEl(noFoodEl);
    }

    if (DATA.coachPreferred && DATA.coachId) {
      setCheckboxByPattern('Preferred Coach', true);
      var coachInp = document.querySelector('input[formcontrolname="coachId"], input[placeholder*="Coach"]');
      if (coachInp && document.activeElement !== coachInp) nativeSetInputValue(coachInp, DATA.coachId, true);
    }

    if (DATA.bookingOptionIndex === 1 || DATA.bookingOptionIndex === 2 || DATA.bookingOptionIndex === 3) {
      var choiceText = DATA.bookingOptionIndex === 1
        ? 'SAME COACH'
        : (DATA.bookingOptionIndex === 2 ? '1 LOWER BERTH' : '2 LOWER BERTH');
      var okChoiceDd = await selectPrimeDropdown('p-dropdown[formControlName="reservationChoice"], p-dropdown[formcontrolname="reservationChoice"]', [choiceText], false);
      if (S.gen !== MY_GEN) return true;
      if (!okChoiceDd) {
        var radioChoice = findRadioByLabel(choiceText);
        if (radioChoice && !isRadioSelected(radioChoice)) clickEl(radioChoice);
      }
    }

    // Travel insurance: click the configured radio; gate Continue on it
    // being selected when the radio is present in the DOM (absent radio =
    // attempt-only, matching the previous behaviour).
    var insuranceOk = true;
    if (DATA.travelInsurance) {
      var insYes = document.querySelector('#travelInsuranceOptedYes-0 div[role="radio"], #travelInsuranceOptedYes-0 input[type="radio"]') || findRadioByLabel('Yes and I accept');
      if (insYes && !isRadioSelected(insYes)) clickEl(insYes);
      insuranceOk = !insYes || isRadioSelected(insYes);
    } else {
      var insNo = document.querySelector('#travelInsuranceOptedNo-0 div[role="radio"], #travelInsuranceOptedNo-0 input[type="radio"]') || findRadioByLabel("No, I don");
      if (insNo && !isRadioSelected(insNo)) clickEl(insNo);
      insuranceOk = !insNo || isRadioSelected(insNo);
    }

    // Passenger-page Payment Mode: must be verified before Continue
    var payModeOk = await ensurePaymentModeSelected();
    if (S.gen !== MY_GEN) return true;
    if (!payModeOk && S.payModeAttempts >= 5) {
      emitDiag('PASSENGER_FILL', 'FAIL', 'Payment mode could not be selected: ' + (S.payModeLabel || ''));
      halt('Select payment mode manually: ' + (S.payModeLabel || 'payment'));
      return true;
    }

    S.passengerFilled = true;

    // Click Continue once all core fields populated, payment mode settled
    // and retry cooldown elapsed. infantPending (prenext add in flight)
    // blocks Continue until the infant row exists and is filled. In autofill
    // mode a visible passenger CAPTCHA also gates Continue until >=4 chars
    // are entered (mirrors the login/review auto-submit gating); when the
    // CAPTCHA is absent or autofill is off this is a no-op.
    if (payModeOk && passengersVerified && childrenComplete && gstVerified && insuranceOk && !infantPending && (!passCaptchaVisible || !DATA.autofillCaptchas || passCaptchaVal.length >= 4) && !S.passengerContinueClicked && !isLoaderPresent() && Date.now() >= S.retryAtMs) {
      if (qbFareSurgeGuard('PASSENGER_FILL')) return true;
      var contBtns = document.querySelectorAll('button.mob-bot-btn.search_btn, button.train_Search.btnDefault[type="submit"], button.search_btn.train_Search, button[type="submit"]');
      var foundContBtn = false;
      for (var cb = 0; cb < contBtns.length; cb++) {
        var btn = contBtns[cb];
        var bt = upper(btn.innerText || btn.textContent);
        if (bt.indexOf('CONTINUE') !== -1) {
          foundContBtn = true;
          if (isVisible(btn) && !btn.disabled) {
            S.passengerContinueClicked = true;
            clickEl(btn);
            log('Clicked Continue on Passenger Details');
            emitDiag('PASSENGER_FILL', 'PASS', 'Passenger details filled & Continue clicked');
            break;
          }
        }
      }
      if (!foundContBtn) {
        reportMissingSelector('PASSENGER_FILL', 'Continue button on passenger page');
      }
    }
    return true;
  }

  async function handleReviewPage() {
    var rev = document.querySelector('app-review-booking, #review');
    if (!rev && getCurrentHref().indexOf('reviewbooking') === -1) return false;

    clearTimerAndRetryUi();
    setStage('REVIEW_JOURNEY', 'Review Journey ready');
    var avl = extractAvailabilityText(document.body);
    if (avl) emit('avl', avl);

    if (document.getElementsByName('aadhaarConsent').length > 0) {
      emitDiag('REVIEW', 'PASS', 'Aadhaar OTP consent detected — halted for manual completion');
      halt('Aadhaar OTP verification required — complete manually');
      return true;
    }

    var captchaInp = document.querySelector('input#captcha, input[formcontrolname="captcha"], .captcha_div input');
    if (captchaInp && isVisible(captchaInp)) {
      qbEmitCaptchaImage('REVIEW', captchaInp);
      if (!S.reviewCaptchaFocused) {
        S.reviewCaptchaFocused = true;
        focusCaptchaField(captchaInp, null);
        emit('attention', 'Review CAPTCHA required');
      } else if (document.activeElement === captchaInp) {
        focusCaptchaField(captchaInp, null);
      }
      if (DATA.autofillCaptchas) {
        // Reference (login.js autofillReviewCaptcha + submitCaptcha booking
        // branch): autofill ON submits the filled CAPTCHA via Continue;
        // autofill OFF only focuses the input for manual entry.
        var revCapVal = String(captchaInp.value || '').trim();
        if (revCapVal !== S.reviewCaptchaLastValue) {
          S.reviewCaptchaLastValue = revCapVal;
          S.reviewCaptchaStableSinceMs = Date.now();
        }
        setStage('REVIEW_JOURNEY', 'Review CAPTCHA — waiting for autofill');
        var revMinIdleMs = 300;
        if (revCapVal.length >= 4 && DATA.autoSubmitCaptcha !== false && revCapVal !== S.reviewCaptchaSubmittedVal &&
            Date.now() - (S.reviewCaptchaStableSinceMs || 0) >= Math.min(revMinIdleMs, 250) && !isLoaderPresent()) {
          var revBtns = document.querySelectorAll('button.mob-bot-btn.search_btn, button.btnDefault.train_Search, button.search_btn.train_Search, button[type="submit"]');
          for (var ri = 0; ri < revBtns.length; ri++) {
            var rbt = upper(revBtns[ri].innerText || revBtns[ri].textContent);
            if (rbt.indexOf('CONTINUE') !== -1 && isVisible(revBtns[ri]) && !revBtns[ri].disabled) {
              if (qbFareSurgeGuard('REVIEW')) return true;
              S.reviewCaptchaSubmittedVal = revCapVal;
              S.reviewContinueClicked = true;
              clickEl(revBtns[ri]);
              log('Review CAPTCHA filled — Continue clicked');
              emitDiag('REVIEW', 'PASS', 'Review Journey CAPTCHA filled — Continue clicked (no CAPTCHA halt)');
              return true;
            }
          }
          reportMissingSelector('REVIEW', 'Review Continue button after CAPTCHA autofill');
        }
        return true;
      }
      emitDiag('REVIEW', 'PASS', 'Review Journey CAPTCHA focused & halted');
      halt('Review Journey ready — enter CAPTCHA and tap Continue');
      return true;
    }

    // If captcha container is present but input hasn't finished mounting, wait instead of auto-continuing
    if (document.querySelector('.captcha_div')) {
      return true;
    }

    if (!S.reviewContinueClicked && !isLoaderPresent()) {
      var btns = document.querySelectorAll('button.mob-bot-btn.search_btn, button.btnDefault.train_Search, button.search_btn.train_Search, button[type="submit"]');
      var foundRevBtn = false;
      for (var i = 0; i < btns.length; i++) {
        var bt = upper(btns[i].innerText || btns[i].textContent);
        if (bt.indexOf('CONTINUE') !== -1) {
          foundRevBtn = true;
          if (isVisible(btns[i]) && !btns[i].disabled) {
            if (qbFareSurgeGuard('REVIEW')) return true;
            S.reviewContinueClicked = true;
            clickEl(btns[i]);
            log('Review Journey has no CAPTCHA — clicked Continue');
            emitDiag('REVIEW', 'PASS', 'Review Journey Continue clicked (no CAPTCHA)');
            return true;
          }
        }
      }
      if (!foundRevBtn) {
        reportMissingSelector('REVIEW', 'Review Continue button or CAPTCHA input');
      }
    }
    return true;
  }

  var PAYMENT_CHOICES = {
    'IRCTC_IPAY': { 'label': 'IRCTC iPay (Credit Card/Debit Card/UPI)', 'needles': ['IRCTC IPAY'] },
    'UPI_VPA': { 'label': 'BHIM/ UPI/ USSD', 'needles': ['BHIM/ UPI/ USSD', 'BHIM/UPI', 'BHIM'] },
    'DEBIT_CARD': { 'label': 'Debit Card with PIN', 'needles': ['DEBIT CARD WITH PIN'] },
    'NETBANKING': { 'label': 'Netbanking', 'needles': ['NETBANKING', 'NET BANKING'] },
    'CASH_CARD': { 'label': 'Wallets / Cash Card', 'needles': ['WALLETS / CASH CARD', 'WALLETS'] },
    'E_WALLET': { 'label': 'IRCTC eWallet', 'needles': ['IRCTC EWALLET', 'E-WALLET'] },
    'CREDIT_CARD': { 'label': 'Payment Gateway / Credit Card / Debit Card', 'needles': ['PAYMENT GATEWAY / CREDIT CARD / DEBIT CARD', 'PAYMENT GATEWAY', 'CARDS, NET BANKING'] },
    'MULTIPLE_GATEWAY': { 'label': 'Multiple Payment Service', 'needles': ['MULTIPLE PAYMENT SERVICE'] },
    'SCAN_AND_PAY': { 'label': 'Bharat QR / Scan & Pay', 'needles': ['BHARAT QR', 'SCAN & PAY', 'SCAN AND PAY'] },
    'COD': { 'label': 'Pay-On-Delivery/Pay later', 'needles': ['PAY-ON-DELIVERY', 'PAY ON DELIVERY', 'PAY LATER'] }
  };

  function normalizePaymentChoice(raw) {
    var k = upper(raw);
    if (k === 'BHIM_UPI') return 'UPI_VPA';
    if (k === 'NET_BANKING') return 'NETBANKING';
    if (k === 'WALLET') return 'CASH_CARD';
    if (k === 'PAYMENT_GATEWAY') return 'CREDIT_CARD';
    if (k === 'BHIM/ UPI/ USSD' || k === 'BHIM/UPI' || k === 'BHIM UPI') return 'UPI_VPA';
    if (k === 'NET BANKING') return 'NETBANKING';
    if (k === 'WALLETS / CASH CARD' || k === 'WALLETS') return 'CASH_CARD';
    if (k === 'IRCTC IPAY (CREDIT CARD/DEBIT CARD/UPI)') return 'IRCTC_IPAY';
    if (k === 'DEBIT CARD WITH PIN') return 'DEBIT_CARD';
    if (k === 'PAYMENT GATEWAY / CREDIT CARD / DEBIT CARD') return 'CREDIT_CARD';
    if (k === 'MULTIPLE PAYMENT SERVICE') return 'MULTIPLE_GATEWAY';
    if (k === 'BHARAT QR / SCAN & PAY') return 'SCAN_AND_PAY';
    if (k === 'PAY-ON-DELIVERY/PAY LATER') return 'COD';
    return k;
  }

  function paymentChoiceFromLabel(label) {
    var up = upper(label);
    if (!up) return '';
    for (var key in PAYMENT_CHOICES) {
      if (!PAYMENT_CHOICES.hasOwnProperty(key)) continue;
      var def = PAYMENT_CHOICES[key];
      for (var n = 0; n < def.needles.length; n++) {
        if (up.indexOf(def.needles[n]) !== -1) return key;
      }
    }
    return '';
  }

  function makePaymentCandidate(raw) {
    var choice = normalizePaymentChoice(raw);
    if (!PAYMENT_CHOICES[choice]) choice = paymentChoiceFromLabel(raw);
    if (!PAYMENT_CHOICES[choice]) return null;
    return { 'choice': choice, 'raw': upper(raw), 'def': PAYMENT_CHOICES[choice] };
  }

  function resolvePaymentChoice() {
    var list = [];
    var seen = {};
    var key1 = norm(DATA.paymentMethodKey || '');
    var key2 = norm(DATA.pymtChoiceKey || '');
    var keys = [key1, key2];
    for (var k = 0; k < keys.length; k++) {
      if (!keys[k]) continue;
      var seenKey = upper(keys[k]);
      if (seen[seenKey]) continue;
      seen[seenKey] = true;
      var cand = makePaymentCandidate(keys[k]);
      if (cand) list.push(cand);
    }
    var labelChoice = paymentChoiceFromLabel(DATA.paymentMethodLabel || DATA.paymentMethod);
    if (labelChoice && !seen[labelChoice]) {
      seen[labelChoice] = true;
      list.push({ 'choice': labelChoice, 'raw': '', 'def': PAYMENT_CHOICES[labelChoice] });
    }
    // Reference fallback (login.js checkBankChoice + autofillPaymentSelection):
    // BHIM/UPI tile absent -> Multiple Payment Service (Paytm/PhonePe gateway).
    var hasMultiple = false;
    for (var mc = 0; mc < list.length; mc++) {
      if (list[mc].choice === 'MULTIPLE_GATEWAY') hasMultiple = true;
    }
    // QR mode never routes via Multiple→PayU (no UPI QR there).
    if (list.length && list[0].choice === 'UPI_VPA' && !hasMultiple && DATA.qrPayment !== true) {
      list.push({ 'choice': 'MULTIPLE_GATEWAY', 'raw': 'MULTIPLE_GATEWAY', 'def': PAYMENT_CHOICES['MULTIPLE_GATEWAY'] });
    }
    if (!list.length) {
      list.push({ 'choice': 'UPI_VPA', 'raw': 'BHIM_UPI', 'def': PAYMENT_CHOICES['UPI_VPA'] });
    }
    return { 'candidates': list, 'choice': list[0].choice, 'raw': list[0].raw, 'def': list[0].def };
  }

  function parsePaymentDelaySec(value) {
    var s = upper(value);
    if (!s || s.indexOf('NO') === 0) return 0;
    var m = s.match(/(\d+):(\d+)/);
    if (m) {
      var sec = parseInt(m[1], 10) * 60 + parseInt(m[2], 10);
      if (isNaN(sec) || sec < 0) return 0;
      return Math.min(60, sec);
    }
    var n = parseInt(s, 10);
    if (isNaN(n) || n < 0) return 0;
    return Math.min(60, n);
  }

  function isPaymentTileUsable(el, choice) {
    if (!el || !isVisible(el)) return false;
    var ct = upper(el.innerText || el.textContent);
    if (!ct || ct.length > 140) return false;
    if (choice === 'CREDIT_CARD' && ct.indexOf('DEBIT CARD WITH PIN') !== -1 && ct.indexOf('CREDIT') === -1) return false;
    if (choice === 'DEBIT_CARD' && ct.indexOf('CREDIT CARD') !== -1 && ct.indexOf('DEBIT CARD') === -1) return false;
    return true;
  }

  function paymentFallbackNeedles(rawChoice) {
    var out = [];
    var label = upper(DATA.paymentMethodLabel || DATA.paymentMethod);
    if (label) out.push(label);
    if (rawChoice === 'PAYMENT_GATEWAY') out = out.concat(['MULTIPLE PAYMENT SERVICE', 'CARDS', 'PAYMENT GATEWAY']);
    if (rawChoice === 'CREDIT_CARD' || rawChoice === 'MULTIPLE_GATEWAY') out.push('CARDS, NET BANKING');
    if (rawChoice === 'WALLET') out.push('WALLETS');
    if (rawChoice === 'NET_BANKING') out.push('NET BANKING');
    if (rawChoice === 'BHIM_UPI') out = out.concat(['BHIM', 'UPI']);
    return out;
  }

  function findPaymentCategoryTile(choice, def, rawChoice) {
    var cats = document.querySelectorAll('#pay-type .bank-type, .bank-type, #pay-type > div, app-payment-options li, .pm-method-head, .pm-method');
    var needles = def.needles.slice();
    var fallback = paymentFallbackNeedles(rawChoice);
    var i, n, ct;
    for (i = 0; i < cats.length; i++) {
      if (!isPaymentTileUsable(cats[i], choice)) continue;
      ct = upper(cats[i].innerText || cats[i].textContent);
      for (n = 0; n < needles.length; n++) {
        if (needles[n] && ct === needles[n]) return cats[i];
      }
    }
    for (i = 0; i < cats.length; i++) {
      if (!isPaymentTileUsable(cats[i], choice)) continue;
      ct = upper(cats[i].innerText || cats[i].textContent);
      for (n = 0; n < needles.length; n++) {
        if (needles[n] && ct.indexOf(needles[n]) === 0) return cats[i];
      }
    }
    for (i = 0; i < cats.length; i++) {
      if (!isPaymentTileUsable(cats[i], choice)) continue;
      ct = upper(cats[i].innerText || cats[i].textContent);
      for (n = 0; n < needles.length; n++) {
        if (needles[n] && ct.indexOf(needles[n]) !== -1) return cats[i];
      }
    }
    for (i = 0; i < cats.length; i++) {
      if (!isPaymentTileUsable(cats[i], choice)) continue;
      ct = upper(cats[i].innerText || cats[i].textContent);
      for (n = 0; n < fallback.length; n++) {
        if (fallback[n] && fallback[n].length >= 3 && ct.indexOf(fallback[n]) !== -1) return cats[i];
      }
    }
    return null;
  }

  function isPaymentTileActive(el) {
    if (!el) return false;
    try {
      if (el.classList && el.classList.contains('bank-type-active')) return true;
      if (el.classList && (el.classList.contains('ui-state-active') || el.classList.contains('selected') || el.classList.contains('active'))) return true;
      var aria = el.getAttribute ? (el.getAttribute('aria-selected') || el.getAttribute('aria-checked')) : null;
      if (aria && String(aria).toLowerCase() === 'true') return true;
      var inner = el.querySelector ? el.querySelector('.bank-type-active, .ui-state-active, input[type="radio"]:checked') : null;
      if (inner) return true;
    } catch (e) {}
    return false;
  }

  // IRCTC shows "Info: Please select payment type." when Continue is
  // clicked with only the category accordion highlighted (its internal
  // selectedPaymentType is still null). Dismiss the toast (close X when
  // present) so the caller can re-select the inner sub-option and retry.
  function dismissPaymentTypeToast() {
    var found = false;
    try {
      var nodes = document.querySelectorAll('div, span, p');
      for (var i = 0; i < nodes.length; i++) {
        if (!isVisible(nodes[i])) continue;
        var t = upper(nodes[i].innerText || nodes[i].textContent || '');
        if (t.indexOf('PLEASE SELECT PAYMENT TYPE') === -1) continue;
        if (t.length > 160) continue;
        found = true;
        var box = nodes[i];
        for (var d = 0; d < 3 && box; d++) {
          var closers = box.querySelectorAll ? box.querySelectorAll('button, a, span, div') : [];
          for (var c = 0; c < closers.length; c++) {
            var ct = upper(closers[c].innerText || closers[c].textContent || closers[c].getAttribute('aria-label') || '');
            if (ct === '×' || ct === 'X' || ct.indexOf('CLOSE') !== -1 || ct.indexOf('OK') === 0) {
              try { clickEl(closers[c]); } catch (e0) {}
              break;
            }
          }
          box = box.parentElement || box.parentNode || null;
          if (box && upper(box.innerText || box.textContent || '').length > 300) break;
        }
        break;
      }
    } catch (e) {}
    return found;
  }

  // Inner selectable sub-row of an expanded category accordion: search the
  // category subtree first (shortest matching leaf), then the page-level
  // sub-option lists (same selectors as findPaymentOptionByText).
  function findInnerSubOption(catEl, needles) {
    if (!catEl) return null;
    var subs = null;
    try { subs = catEl.querySelectorAll('li, label, div, span, p-radiobutton, .pm-option, .option-name, .pm-chip'); } catch (e0) { subs = null; }
    var catTextNorm = upper(catEl.innerText || catEl.textContent || '').replace(/\s+/g, ' ').trim();
    function leafOf(best) {
      // Prefer the clickable leaf/radio host inside the match.
      try {
        var leaf = best.querySelector ? best.querySelector('label, li, p-radiobutton, input[type="radio"]') : null;
        if (leaf && isVisible(leaf)) return leaf;
      } catch (e1) {}
      return best;
    }
    // Needle priority (configured method first — PhonePe UPI before
    // Paytm UPI): shortest-match across ALL needles once clicked the
    // Paytm row ("PAYTM UPI PG CHARGES...") and routed to a QR-less
    // Paytm gateway (live, 2026-12-14). Search per needle in order:
    // category descendants first, then the page level.
    for (var n = 0; n < needles.length; n++) {
      var nd = upper(needles[n]);
      if (!nd) continue;
      var best = null;
      var bestLen = -1;
      if (subs) {
        for (var i = 0; i < subs.length; i++) {
          var el = subs[i];
          if (el === catEl || !isVisible(el)) continue;
          var t = upper(el.innerText || el.textContent || '');
          if (!t || t.length > 80) continue;
          // Skip descendants that merely echo the category label (e.g.
          // the "BHIM/ UPI/ USSD" span inside its own tile): clicking
          // them re-toggles the category instead of selecting an inner
          // method row — the "Please select payment type." toast path.
          if (t.replace(/\s+/g, ' ').trim() === catTextNorm) continue;
          if (t.indexOf(nd) !== -1 && (bestLen === -1 || t.length < bestLen)) {
            best = el;
            bestLen = t.length;
          }
        }
      }
      if (best) return leafOf(best);
      var pageSub = findPaymentOptionByText([nd], catEl);
      // A sibling category tile (.bank-type) is not an inner sub-row.
      if (pageSub && !(pageSub.classList && pageSub.classList.contains('bank-type'))) return pageSub;
    }
    return null;
  }

  // BHIM-category inner provider row for PhonePe. Live DOM rows look
  // like "Paytm UPI PG CHARGES (UPTO):- UPI: NIL" / "PhonePe PG
  // CHARGES..." — the PhonePe label may omit "UPI" after the name, so
  // the configured-method needle ("PHONEPE UPI") misses it while the
  // shorter Paytm row matches -> QR-less Paytm gateway (live x2,
  // 2026-12-14). Strict provider rule (same as Phase B): PHONEPE
  // present, PAYTM/PAYU absent (excludes list wrappers), shortest
  // row text wins. Broad scan across docs/iframes.
  function findPhonePeInnerRow(catEl) {
    var best = null;
    var bestLen = -1;
    var docs0 = qrDocs();
    for (var di = 0; di < docs0.length; di++) {
      var rows = [];
      try { rows = docs0[di].querySelectorAll('li, label, div, span, p-radiobutton, .pm-option, .option-name, .pm-chip'); } catch (e0) { continue; }
      for (var i = 0; i < rows.length; i++) {
        var el = rows[i];
        if (!el || el === catEl) continue;
        var vis = false;
        try { vis = isVisible(el); } catch (eV) {}
        if (!vis) {
          // Below-fold rows fail viewport visibility but are still
          // present and clickable after scrolling into view.
          try { vis = !!(el.getClientRects && el.getClientRects().length > 0); } catch (eV2) {}
        }
        if (!vis) continue;
        var t = '';
        try { t = upper(el.innerText || el.textContent || ''); } catch (e1) { continue; }
        // Logo-only rows may carry the provider name in img alt /
        // aria-label instead of text.
        try {
          var ariaNow = el.getAttribute ? (el.getAttribute('aria-label') || '') : '';
          if (ariaNow) t += ' ' + upper(ariaNow);
          var imgEls = el.querySelectorAll ? el.querySelectorAll('img') : [];
          for (var k2 = 0; k2 < imgEls.length; k2++) {
            var altNow = imgEls[k2].getAttribute ? (imgEls[k2].getAttribute('alt') || '') : '';
            if (altNow) t += ' ' + upper(altNow);
          }
        } catch (e2) {}
        t = t.replace(/\s+/g, ' ').trim();
        if (!t || t.length > 120) continue;
        if (t.indexOf('PHONEPE') === -1) continue;
        if (t.indexOf('PAYTM') !== -1 || t.indexOf('PAYU') !== -1) continue;
        // <= : on equal text length prefer the later (deeper) element —
        // a wrapper sharing the row text must not win over the row
        // itself, or the synthetic click never reaches the row handler.
        if (bestLen === -1 || t.length <= bestLen) { best = el; bestLen = t.length; }
      }
    }
    return best;
  }

  // Expand the category (when needed), click its inner sub-option row and
  // verify the DOM marks it active before any Continue click. Returns
  // true = verified active, false = sub-rows exist but could not be
  // verified, null = page exposes no inner sub-rows (do not block).
  // Click a category tile: prefer the accordion head button when the
  // tile is a .pm-method container (reference IRCTC payment UI).
  function clickCategoryTile(el) {
    if (!el) return;
    var head = null;
    try { head = el.querySelector ? el.querySelector('.pm-method-head') : null; } catch (e0) { head = null; }
    clickEl(head && isVisible(head) ? head : el);
  }

  async function ensureInnerSubSelected(catEl, needles) {
    if (!catEl) return null;
    var sub = findInnerSubOption(catEl, needles);
    if (!sub && !isPaymentTileActive(catEl)) {
      // Accordion may need the category click first to reveal sub-rows.
      clickCategoryTile(catEl);
      await sleep(350);
      if (S.gen !== MY_GEN) return false;
      sub = findInnerSubOption(catEl, needles);
    }
    if (!sub) {
      // Category may already be active (e.g. Phase A clicked BHIM/ UPI/
      // USSD): inner method rows render async — give the SPA one beat
      // and search again instead of returning null instantly, which made
      // Continue fire before any sub-row existed ("Please select
      // payment type." toast, observed live 2026-12-14).
      await sleep(350);
      if (S.gen !== MY_GEN) return false;
      sub = findInnerSubOption(catEl, needles);
    }
    if (!sub) return null;
    // Verified = the sub-row itself (or its row wrapper) is marked
    // selected. Category-active alone is NOT enough (that is exactly the
    // highlighted-but-unselected state behind "Please select payment
    // type.").
    function subActive(el) {
      if (!el) return false;
      if (isPaymentTileActive(el)) return true;
      // Row-wrapper marking counts, but the category tile itself does not:
      // catEl active with no sub-row selected is exactly the faulty state.
      var row = el.parentElement || el.parentNode || null;
      return !!(row && row !== catEl && isPaymentTileActive(row));
    }
    if (subActive(sub)) {
      emitDiag('PAYMENT', 'PASS', 'Inner sub-option already active: ' + upper(sub.innerText || sub.textContent || '').slice(0, 40));
      return true;
    }
    // Click exactly once per (category, needles) until a toast/retry
    // reset clears the latch — repeated clicking is the scroll/click loop
    // the QR gate must avoid.
    var clickKey = upper(catEl.innerText || catEl.textContent || '').slice(0, 40) + '|' + needles.join('|');
    if (S.innerClickKey === clickKey) {
      return false;
    }
    S.innerClickKey = clickKey;
    clickEl(sub);
    await sleep(300);
    if (S.gen !== MY_GEN) return false;
    var ok = subActive(sub);
    emitDiag('PAYMENT', ok ? 'PASS' : 'PASS',
      'Inner sub-option ' + (ok ? 'selected+verified' : 'clicked (active state not readable)') +
      ': ' + upper(sub.innerText || sub.textContent || '').slice(0, 40));
    return ok;
  }

  function paymentSubSelectors() {
    return '.bank-list li, .bank-list label, .bank-list .bank-type, .payment_box label, .payment-option, .wallet-list li, app-payment-options table td div, app-payment-options li, .upi-app, .bank-type, .pm-option, .option-name, .pm-method-sub li, .pm-method-sub label, .pm-method-sub .pm-option, .pm-chip';
  }

  function findPaymentOptionByText(needles, excludeEl) {
    var opts = document.querySelectorAll(paymentSubSelectors());
    var clean = [];
    for (var c = 0; c < needles.length; c++) {
      var u = upper(needles[c]);
      if (u) clean.push(u);
    }
    if (!clean.length) return null;
    var i, n, ot, el;
    for (i = 0; i < opts.length; i++) {
      el = opts[i];
      if (el === excludeEl) continue;
      if (!isVisible(el)) continue;
      ot = upper(el.innerText || el.textContent);
      if (!ot || ot.length > 120) continue;
      for (n = 0; n < clean.length; n++) {
        if (ot === clean[n]) return el;
      }
    }
    for (i = 0; i < opts.length; i++) {
      el = opts[i];
      if (el === excludeEl) continue;
      if (!isVisible(el)) continue;
      ot = upper(el.innerText || el.textContent);
      if (!ot || ot.length > 120) continue;
      for (n = 0; n < clean.length; n++) {
        if (ot.indexOf(clean[n]) === 0 || (clean[n].length >= 4 && ot.indexOf(clean[n]) !== -1)) return el;
      }
    }
    return null;
  }

  function selectUpiMethodTile(catEl) {
    var method = norm(DATA.upiMethod);
    if (!method) method = 'PhonePe UPI';
    var picked = findPaymentOptionByText([method], catEl);
    if (!picked && upper(method).indexOf('PHONEPE') !== -1) {
      picked = findPaymentOptionByText(['PAYTM UPI', 'PAYTM', 'PAYTM PAYMENTS BANK'], catEl);
      if (picked) emitDiag('PAYMENT', 'PASS', 'PhonePe UPI unavailable — selected Paytm UPI fallback');
    }
    if (picked) {
      clickEl(picked);
      return true;
    }
    return false;
  }

  function selectUpiAppTile() {
    var want = upper(DATA.upiApp);
    var apps = document.querySelectorAll('.upi-app, .upi-app-list li, .upi-apps .upi-app');
    var i, at;
    if (want) {
      for (i = 0; i < apps.length; i++) {
        if (!isVisible(apps[i])) continue;
        at = upper(apps[i].innerText || apps[i].textContent);
        if (at && (at.indexOf(want) !== -1 || want.indexOf(at) !== -1)) {
          clickEl(apps[i]);
          return true;
        }
      }
      // Razorpay checkout: app rows are div[role="button"] tiles (rzp_upi.js).
      var roleBtns = document.querySelectorAll('div[role="button"]');
      for (i = 0; i < roleBtns.length; i++) {
        if (!isVisible(roleBtns[i])) continue;
        at = upper(roleBtns[i].innerText || roleBtns[i].textContent);
        if (at && at.indexOf(want) !== -1) {
          clickEl(roleBtns[i]);
          return true;
        }
      }
    }
    return false;
  }

  function setPaymentField(selectors, value) {
    if (value == null || String(value) === '') return false;
    var els = document.querySelectorAll(selectors);
    var el = null;
    for (var ei = 0; ei < els.length; ei++) { if (isVisible(els[ei])) { el = els[ei]; break; } }
    if (!el) return false;
    var str = String(value);
    if (el.tagName === 'SELECT') {
      var selOk = setNativeSelect(el, [str]);
      if (selOk) {
        try { el.dispatchEvent(new Event('input', { bubbles: true })); } catch (eSel) {}
      }
      return selOk;
    }
    if (String(el.value) === str) return true;
    return nativeSetInputValue(el, str, true);
  }

  // UPI collect: after a successful VPA fill, auto-trigger a visible
  // Verify & Pay / Pay button; the Pay & Book main button is handled later
  // by the payment selection flow and is explicitly excluded here.
  async function qbTriggerVerifyAndPay(filled) {
    try {
      if (!filled) return false;
      // Dry-run: never trigger UPI collect verification here; halt at the
      // payment gate instead (the Pay & Book dry-run gate below then also
      // stays inert on a Step Retry re-run while halted).
      if (qbIsDryRun()) {
        setStage('PAYMENT_SELECTION', 'DRY-RUN COMPLETE • Reached Payment Gate');
        qbDryRunHalt('Dry-run: reached payment gate — payment NOT triggered');
        return false;
      }
      var btns = document.querySelectorAll('button');
      for (var i = 0; i < btns.length; i++) {
        var btn = btns[i];
        if (!btn || btn.disabled) continue;
        if (!isVisible(btn)) continue;
        var bt = upper(btn.innerText || btn.textContent);
        if (!bt) continue;
        if (bt.indexOf('PAY & BOOK') !== -1 || bt.indexOf('PAY AND BOOK') !== -1) continue;
        if (bt.indexOf('VERIFY AND PAY') !== -1 || bt.indexOf('VERIFY & PAY') !== -1 || bt === 'PAY') {
          clickEl(btn);
          await sleep(300);
          if (S.gen !== MY_GEN) return false;
          emitDiag('PAYMENT', 'PASS', 'Verify & Pay triggered');
          return true;
        }
      }
    } catch (e) {}
    return false;
  }

  function describePaymentFieldSet(choice) {
    var parts = [];
    if (norm(DATA.cardNumber)) parts.push('card');
    if (norm(DATA.expMon) || norm(DATA.expYr)) parts.push('expiry');
    if (norm(DATA.cvv)) parts.push('cvv');
    if (norm(DATA.cardPin)) parts.push('cardPin');
    if (norm(DATA.vpa)) parts.push('vpa');
    if (norm(DATA.staticPassword)) parts.push('staticPassword');
    if (norm(DATA.upiApp) || norm(DATA.upiMethod)) parts.push('upiApp');
    if (norm(DATA.netBankingUser) || norm(DATA.netBankingPass)) parts.push('netBanking');
    if (norm(DATA.walletUser) || norm(DATA.walletPass)) parts.push('wallet');
    return choice + (parts.length ? ' [' + parts.join(', ') + ']' : ' [no credentials]');
  }

  function paymentCardFieldsComplete() {
    return !!norm(DATA.cardNumber) && !!norm(DATA.expMon) && !!norm(DATA.expYr) && (!!norm(DATA.cvv) || !!norm(DATA.cardPin));
  }

  function gatewayRequiredFieldsMet(choice) {
    var mode = upper(DATA.upiMode);
    if (choice === 'UPI_VPA' || choice === 'IRCTC_IPAY') {
      if (DATA.qrPayment === true || mode.indexOf('QR') !== -1) return false;
      if (mode.indexOf('UPI ID') !== -1 || mode.indexOf('VPA') !== -1) return !!norm(DATA.vpa);
      if (choice === 'UPI_VPA') return !!norm(DATA.upiApp) || !!norm(DATA.upiMethod) || !!norm(DATA.vpa);
      return !!norm(DATA.vpa) || paymentCardFieldsComplete() || !!norm(DATA.upiApp);
    }
    if (choice === 'DEBIT_CARD' || choice === 'CREDIT_CARD' || choice === 'MULTIPLE_GATEWAY') return paymentCardFieldsComplete();
    if (choice === 'NETBANKING') return !!norm(DATA.netBankingUser) && !!norm(DATA.netBankingPass);
    if (choice === 'CASH_CARD') {
      var walletText = upper(DATA.eWallet);
      if (walletText.indexOf('MOBIKWIK') !== -1) return !!norm(DATA.walletUser);
      if (walletText.indexOf('AMAZON') !== -1) return !!norm(DATA.walletUser) && !!norm(DATA.walletPass);
      return (!!norm(DATA.walletUser) && !!norm(DATA.walletPass)) || !!norm(DATA.staticPassword);
    }
    if (choice === 'E_WALLET') return !!norm(DATA.staticPassword);
    return false;
  }

  // Presence-based DOM verification: if a required field exists on this gateway
  // its fill must have succeeded before we submit; absent fields (gateway flows
  // that collect them later / in iframes) do not block.
  function gatewayDomVerified(choice, f) {
    function present(sel) { return !!document.querySelector(sel); }
    if (choice === 'DEBIT_CARD' || choice === 'CREDIT_CARD' || choice === 'MULTIPLE_GATEWAY') {
      if (present('#cardNoMasked,#card_no,#cardNum,#cardnumber,input[formcontrolname*="card"],input[name*="cardNo"],input[id*="cardNo"]') && !f.card) return false;
      if (present('#month,#expMonthSelect,#expmonth,#year,#expYearSelect,#cardExpiry,input[name*="expiry"]') && !f.exp) return false;
      if (present('#cvv,#cvv_no,#cvm_masked,#cardSecurityCode,input[name*="cvv"],input[type="password"][name*="pin"],#cardPin') && !f.cvv) return false;
      return true;
    }
    if (choice === 'NETBANKING') {
      if (present('#logininput,input[name*="user"],input[id*="user"],input[formcontrolname*="user"]') && !f.user) return false;
      if (present('#ap_password,input[type="password"][name*="pass"],input[formcontrolname*="pass"]') && !f.pass) return false;
      return true;
    }
    if (choice === 'UPI_VPA' || choice === 'IRCTC_IPAY') {
      if (f.vpa || S.gatewayUpiAppClicked) return true;
      return !present('#vpaCheck,#upi,#upi-collect-input,input[name*="vpa"],input[formcontrolname*="vpa"]');
    }
    if (choice === 'CASH_CARD') {
      if (present('#logininput,#ap_email,input[name*="user"],input[id*="user"],input[formcontrolname*="user"]') && !f.user) return false;
      return true;
    }
    if (choice === 'E_WALLET') {
      if (present('#staticPassword,input[name*="static"],input[formcontrolname*="static"]') && !f.staticPass) return false;
      return true;
    }
    return true;
  }


  function findGatewaySubmit() {
    var explicit = document.querySelectorAll('#upi-sbmt,#iPayUpi-sbmt,#PayByQrButton,#submitBtn,#btnSubmit,#proceed-btn,#next,#paytBtn2,#submitBtn2,#submit_btn,.btn-Yellow');
    var i, label;
    for (i = 0; i < explicit.length; i++) {
      if (!isVisible(explicit[i]) || explicit[i].disabled) continue;
      label = upper(explicit[i].innerText || explicit[i].textContent || (explicit[i].getAttribute ? explicit[i].getAttribute('value') : ''));
      if (label.indexOf('CANCEL') !== -1 || label.indexOf('CLOSE') !== -1 || label.indexOf('BACK') !== -1) continue;
      return explicit[i];
    }
    var btns = document.querySelectorAll('button, input[type="submit"], a.btn, div[role="button"]');
    var wanted = ['PAY', 'SUBMIT', 'CONTINUE', 'PROCEED', 'VERIFY', 'LOGIN'];
    for (i = 0; i < btns.length; i++) {
      if (!isVisible(btns[i]) || btns[i].disabled) continue;
      label = upper(btns[i].innerText || btns[i].textContent || (btns[i].getAttribute ? btns[i].getAttribute('value') : ''));
      if (!label || label.indexOf('CANCEL') !== -1 || label.indexOf('CLOSE') !== -1 || label.indexOf('BACK') !== -1 || label.indexOf('DECLINE') !== -1) continue;
      for (var w = 0; w < wanted.length; w++) {
        if (label.indexOf(wanted[w]) !== -1) return btns[i];
      }
    }
    return null;
  }

  function findGatewayOtpInput() {
    return document.querySelector('input[formcontrolname*="otp"], input[name*="otp"], input[id*="otp"], input[placeholder*="OTP"], input[placeholder*="otp"], input[name*="password"]');
  }

  function maskPaymentTail(value) {
    var s = String(value == null ? '' : value);
    if (!s) return '';
    if (s.length <= 4) return '****';
    return '****' + s.slice(-4);
  }

  function isPaymentGatewayUrl() {
    var href = getCurrentHref();
    if (!href) return false;
    var hosts = [
      'irctcpayments.com', 'irctcipay.com', 'razorpay', 'payu.in', 'phonepe',
      'paytmpayments', 'paytm.in', 'paytm.com', 'mobikwik', 'amazonpay', 'www.amazon.in', 'hdfcbank', 'hdfc.bank.in', 'kotak',
      'icicibank', 'ipg-online', 'sbi.bank.in', 'billdesk', 'ccavenue'
    ];
    for (var i = 0; i < hosts.length; i++) {
      if (href.indexOf(hosts[i]) !== -1) return true;
    }
    return false;
  }

  function isPaytmGateway() {
    return getCurrentHref().indexOf('paytmpayments') !== -1;
  }

  function isPhonePeGateway() {
    return getCurrentHref().indexOf('phonepe') !== -1;
  }

  function isMobikwikGateway() {
    return getCurrentHref().indexOf('mobikwik') !== -1;
  }

  function isAmazonPayGateway() {
    var href = getCurrentHref();
    return href.indexOf('amazonpay.amazon.in') !== -1 || href.indexOf('www.amazon.in') !== -1;
  }

  function walletChoiceActive() {
    var resolved = resolvePaymentChoice();
    return !!resolved && resolved.choice === 'CASH_CARD';
  }

  function isQrPaymentMode() {
    var m = upper(DATA.upiMode);
    return DATA.qrPayment === true || m.indexOf('QR') !== -1;
  }

  // QR-gate active: saved/overridden SCAN_AND_PAY, or any QR UPI mode.
  function isQrGateActive() {
    try {
      var resolved = resolvePaymentChoice();
      if (resolved && resolved.choice === 'SCAN_AND_PAY') return true;
    } catch (e) {}
    return DATA.qrPayment === true;
  }

  function qrElementHint(el) {
    try {
      var hay = '';
      hay += String(el.id || '') + ' ';
      hay += String(el.className || '') + ' ';
      hay += String(el.getAttribute ? (el.getAttribute('alt') || '') : '') + ' ';
      hay += String(el.getAttribute ? (el.getAttribute('src') || '') : '') + ' ';
      var node = el;
      for (var d = 0; d < 3 && node; d++) {
        try { hay += ' ' + String(node.className || ''); } catch (e1) {}
        try { hay += ' ' + String(node.id || ''); } catch (e2) {}
        node = node.parentElement || node.parentNode || null;
      }
      return /qr|bharat|scan/i.test(hay);
    } catch (e) { return false; }
  }

  // Gateway documents to search: main doc + same-origin iframes (PayU
  // hosted checkout renders its option rows inside a subframe; the
  // reference payu_upi.js reads iframe.contentDocument the same way).
  function qrDocs() {
    var docs = [document];
    try {
      var frames = document.querySelectorAll('iframe');
      for (var f = 0; f < frames.length; f++) {
        try {
          var fd = frames[f].contentDocument;
          if (fd) docs.push(fd);
        } catch (e0) {}
      }
    } catch (e1) {}
    return docs;
  }

  // Scannable QR element on a gateway page: sizeable, roughly square
  // canvas/img/svg. QR-hinted nodes win; any large canvas is accepted.
  function findQrGatewayElement() {
    var nodes = [];
    var docs0 = qrDocs();
    for (var di = 0; di < docs0.length; di++) {
      try {
        var found = docs0[di].querySelectorAll('canvas, img, svg');
        for (var fi = 0; fi < found.length; fi++) nodes.push(found[fi]);
      } catch (e0) {}
    }
    var best = null;
    var bestScore = -1;
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!el || !isVisible(el)) continue;
      var rect = null;
      try { rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null; } catch (e0) { rect = null; }
      var w = rect ? rect.width : 0;
      var h = rect ? rect.height : 0;
      if (!w) { try { w = el.offsetWidth || el.width || 0; } catch (e1) { w = 0; } }
      if (!h) { try { h = el.offsetHeight || el.height || 0; } catch (e2) { h = 0; } }
      if (w < 60 || h < 60) continue;
      var aspect = w / h;
      if (aspect < 0.6 || aspect > 1.6) continue;
      var score = w * h;
      if (qrElementHint(el)) score *= 4;
      if (el.tagName === 'CANVAS') score *= 2;
      if (uqrBodyHint(el)) score *= 2;
      if (score > bestScore) { bestScore = score; best = el; }
    }
    return best;
  }

  function uqrBodyHint(el) {
    try {
      var node = el;
      for (var d = 0; d < 4 && node; d++) {
        var t = upper(node.innerText || node.textContent || '');
        if (t.indexOf('SCAN') !== -1 && (t.indexOf('UPI') !== -1 || t.indexOf('QR') !== -1)) return true;
        node = node.parentElement || node.parentNode || null;
      }
    } catch (e) {}
    return false;
  }

  // "UPI QR / Scan & Pay / Show QR" tab or button inside a gateway page.
  // PhonePe PG QR (reference phonepe_upi_new.js): once the QR timer
  // label (.lighter.dark2.width-fit-content) has text, the scannable QR
  // lives in the last .flex1 block — promote/center that block.
  function findPhonePeQrHost() {
    var divs = document.querySelectorAll('div');
    var timerSeen = false;
    for (var i = 0; i < divs.length; i++) {
      var cn = String(divs[i].className || '');
      if (cn.indexOf('lighter') !== -1 && cn.indexOf('dark2') !== -1 &&
          cn.indexOf('width-fit-content') !== -1 &&
          String(divs[i].innerText || divs[i].textContent || '').trim()) {
        timerSeen = true;
        break;
      }
    }
    if (!timerSeen) return null;
    var flex = document.querySelectorAll('.flex1');
    if (!flex.length) return null;
    var host = flex[flex.length - 1];
    if (!host || !isVisible(host)) return null;
    try {
      var inner = host.querySelector ? host.querySelector('canvas, img, svg') : null;
      if (inner && isVisible(inner)) return inner;
    } catch (e0) {}
    return host;
  }

  function findQrTabButton() {
    // iPay gateway exposes a dedicated QR reveal button by class.
    try {
      var ipayBtns = document.querySelectorAll('.ipay-qr-button');
      for (var b = 0; b < ipayBtns.length; b++) {
        if (isVisible(ipayBtns[b]) && !ipayBtns[b].disabled) return ipayBtns[b];
      }
    } catch (eIp) {}
    var needles = ['SCAN & PAY', 'SCAN AND PAY', 'UPI QR', 'SHOW QR', 'GENERATE QR', 'QR CODE', 'PAY USING QR', 'BHARAT QR', 'SCAN QR', 'SCAN VIA ANY UPI APP'];
    // Paytm PG / PayU list a bare "UPI" option row (no QR wording) that
    // expands to the QR/app choices — accept it there as the QR reveal
    // tab. (Exact-label match only; iPay's VPA tab is never targeted.)
    if (isPaytmGateway() || getCurrentHref().indexOf('payu') !== -1) needles.push('UPI');
    var btns = [];
    var tabDocs = qrDocs();
    for (var tdi = 0; tdi < tabDocs.length; tdi++) {
      try {
        var foundBtns = tabDocs[tdi].querySelectorAll('button, a, [role="tab"], [role="button"], li, span, div');
        for (var fbi = 0; fbi < foundBtns.length; fbi++) btns.push(foundBtns[fbi]);
      } catch (e0) {}
    }
    var best = null;
    var bestLen = -1;
    for (var i = 0; i < btns.length; i++) {
      var el = btns[i];
      if (!isVisible(el) || el.disabled) continue;
      var t = upper(el.innerText || el.textContent || (el.getAttribute ? el.getAttribute('value') : ''));
      if (!t || t.length > 48) continue;
      var tn = t.replace(/\s+/g, ' ').trim();
      for (var n = 0; n < needles.length; n++) {
        // Generic 'UPI' (Paytm PG reveal row) matches only short UPI
        // labels — never app-flow phrases like "Pay Using UPI Apps".
        var hit = needles[n] === 'UPI'
          ? (tn === 'UPI' || tn === 'PAYTM UPI' ||
             (tn.indexOf('PAYTM UPI') !== -1 && tn.length <= 40) ||
             (tn.indexOf('UPI') === 0 && tn.length <= 40 && tn.indexOf('UPI APP') === -1))
          : t.indexOf(needles[n]) !== -1;
        if (hit && S.qrTriedTabTexts && S.qrTriedTabTexts.indexOf(tn) !== -1) hit = false;
        if (hit) {
          if (bestLen === -1 || t.length < bestLen) { best = el; bestLen = t.length; }
          break;
        }
      }
    }
    return best;
  }

  // Gateway QR screen: click the QR tab once, then center the rendered QR
  // and hold (returning true) so the fill/submit flow never fires — the
  // user scans with any UPI app. Returns false when neither a QR element
  // nor a QR tab exists yet (caller falls through to the legacy handlers).
  // Exact reference QR chain (video + base.apk): Payment Methods ->
  // click BHIM/ UPI/ USSD row -> Pay & Book provider list (Paytm /
  // PhonePe / PayU) -> click configured provider row (PhonePe default)
  // -> click orange Pay & Book -> PhonePe Checkout QR. Returns true
  // when this chain handled the tick (incl. waiting for transition).
  function findBhimRow() {
    var cands = [];
    var docs0 = qrDocs();
    for (var di = 0; di < docs0.length; di++) {
      try {
        var found = docs0[di].querySelectorAll('.bank-type, .pm-method-head, .pm-method, app-payment-options li');
        for (var fi = 0; fi < found.length; fi++) cands.push(found[fi]);
      } catch (e0) {}
    }
    for (var i = 0; i < cands.length; i++) {
      var el = cands[i];
      if (!el || !isVisible(el)) continue;
      var t = upper(el.innerText || el.textContent || '');
      if (t && t.length <= 140 && t.indexOf('BHIM') !== -1) return el;
    }
    return null;
  }

  // Pay & Book UPI provider list (Paytm / PhonePe / PayU). QR mode must
  // open PhonePe Checkout — it is the ONLY provider that renders a
  // scannable QR inside a mobile WebView; Paytm PG / PayU fall back to
  // "Enter UPI ID" (no QR). Strict port of the reference rule: match
  // PHONEPE only (case-insensitive), never a row naming PAYTM or PAYU,
  // never a wrapper listing several providers — regardless of what the
  // saved form's upiMethod/upiApp says.
  function findQrProviderRow() {
    var docs0 = qrDocs();
    var best = null;
    var bestLen = -1;
    for (var di = 0; di < docs0.length; di++) {
      var rows = [];
      try { rows = docs0[di].querySelectorAll('button, a, [role="tab"], [role="radio"], [role="option"], li, label, div, span, p-radiobutton'); } catch (e0) { continue; }
      for (var i = 0; i < rows.length; i++) {
        var el = rows[i];
        if (!el || !isVisible(el) || el.disabled) continue;
        var t = upper(el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (!t || t.length > 48) continue;
        if (t.indexOf('PHONEPE') === -1) continue;
        if (t.indexOf('PAYTM') !== -1 || t.indexOf('PAYU') !== -1) continue;
        if (bestLen === -1 || t.length < bestLen) {
          best = el;
          bestLen = t.length;
        }
      }
    }
    return best;
  }

  // Selected/checked proof on the PhonePe row before Pay & Book fires:
  // aria state, selected/active/checked class (row or parent), a checked
  // radio inside the row, or a visible orange check icon.
  function qrProviderSelected(el) {
    if (!el) return false;
    try {
      var aria = el.getAttribute
        ? (el.getAttribute('aria-checked') || el.getAttribute('aria-selected') || el.getAttribute('data-selected'))
        : null;
      if (aria === 'true') return true;
      var stateRx = /(?:^|[\s-])(selected|active|checked|is-selected|p-highlight|ui-state-active)(?:$|[\s-])/;
      if (stateRx.test(String(el.className || ''))) return true;
      var inputs = el.querySelectorAll ? el.querySelectorAll('input[type="radio"], input[type="checkbox"]') : [];
      for (var i = 0; i < inputs.length; i++) {
        if (inputs[i].checked) return true;
      }
      var checks = el.querySelectorAll
        ? el.querySelectorAll('.pi-check, .fa-check, .fa-check-circle, .check-icon, [class*="check"]')
        : [];
      for (var c = 0; c < checks.length; c++) {
        if (checks[c] && isVisible(checks[c])) return true;
      }
      var p = el.parentElement;
      for (var d = 0; d < 2 && p; d++) {
        if (stateRx.test(String(p.className || ''))) return true;
        p = p.parentElement;
      }
    } catch (eSel) {}
    return false;
  }

  // Does the provider list expose selection state at all? Used to decide
  // whether an unverified PhonePe row must block Pay & Book: if no row in
  // the list carries any state signal, there is nothing to verify and the
  // click itself is the only available proof.
  function qrProviderListHasState() {
    var docs0 = qrDocs();
    var stateRx = /(?:^|[\s-])(selected|active|checked|is-selected|p-highlight|ui-state-active)(?:$|[\s-])/;
    for (var di = 0; di < docs0.length; di++) {
      var rows = [];
      try { rows = docs0[di].querySelectorAll('button, a, [role="tab"], [role="radio"], [role="option"], li, label, div, span, p-radiobutton'); } catch (e0) { continue; }
      for (var i = 0; i < rows.length; i++) {
        var el = rows[i];
        if (!el || !isVisible(el)) continue;
        var t = '';
        try { t = upper(el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim(); } catch (eT) { continue; }
        if (!t || t.length > 48) continue;
        if (t.indexOf('PHONEPE') === -1 && t.indexOf('PAYTM') === -1 && t.indexOf('PAYU') === -1) continue;
        try {
          if (stateRx.test(String(el.className || ''))) return true;
          if (el.getAttribute && (el.getAttribute('aria-checked') !== null || el.getAttribute('aria-selected') !== null)) return true;
          var ins = el.querySelectorAll ? el.querySelectorAll('input[type="radio"], input[type="checkbox"]') : [];
          if (ins && ins.length) return true;
          var p = el.parentElement;
          for (var d = 0; d < 2 && p; d++) {
            if (stateRx.test(String(p.className || ''))) return true;
            p = p.parentElement;
          }
        } catch (eS) {}
      }
    }
    return false;
  }

  function findPayBookOrangeButton() {
    var btns = document.querySelectorAll('button, a.btn, [role="button"], input[type="submit"]');
    var found = null;
    for (var i = 0; i < btns.length; i++) {
      if (!isVisible(btns[i]) || btns[i].disabled) continue;
      var t = upper(btns[i].innerText || btns[i].textContent || (btns[i].getAttribute ? btns[i].getAttribute('value') : ''));
      if (t.indexOf('PAY & BOOK') !== -1) found = btns[i];
    }
    return found;
  }

  async function handleQrBhimChain() {
    if (!isQrGateActive()) return false;
    // Phase B: Pay & Book provider list present?
    var providerRow = findQrProviderRow();
    if (providerRow) {
      if (!S.qrProviderClicked) {
        S.qrProviderClicked = true;
        scrollElCenter(providerRow);
        clickEl(providerRow);
        emitDiag('PAYMENT', 'PASS', 'QR provider selected: ' + upper(providerRow.innerText || providerRow.textContent || '').slice(0, 30));
        await sleep(300);
        if (S.gen !== MY_GEN) return true;
      }
      // Selected/checked proof before Pay & Book: the SPA may re-render the
      // list, so re-resolve the row, then (if the list exposes selection
      // state at all) re-click exactly once when the state is missing.
      providerRow = findQrProviderRow() || providerRow;
      if (!qrProviderSelected(providerRow) && qrProviderListHasState() &&
          (S.qrProviderSelectRetries || 0) < 1) {
        S.qrProviderSelectRetries = (S.qrProviderSelectRetries || 0) + 1;
        scrollElCenter(providerRow);
        clickEl(providerRow);
        emitDiag('PAYMENT', 'PASS', 'QR provider re-clicked — verifying selected state');
        await sleep(300);
        if (S.gen !== MY_GEN) return true;
        providerRow = findQrProviderRow() || providerRow;
      }
      if (qbIsDryRun()) {
        setStage('PAYMENT_SELECTION', '6/6 Dry-Run: Ready to open IRCTC iPay QR Gate');
        qbDryRunHalt('Dry-Run: Ready to open IRCTC iPay QR Gate');
        return true;
      }
      // Hard gate: if the list exposes selection state and PhonePe never
      // showed it, never submit Pay & Book on an unverified provider —
      // a stray Paytm/PayU selection would open a QR-less gateway.
      if (qrProviderListHasState() && !qrProviderSelected(providerRow)) {
        if (!S.qrProviderUnverifiedSent) {
          S.qrProviderUnverifiedSent = true;
          emit('attention', 'Select PhonePe manually — selection unverified');
          emitDiag('PAYMENT', 'PASS', 'PhonePe row selected-state unverified — Pay & Book blocked');
          halt('PhonePe selection unverified — select PhonePe manually');
        }
        return true;
      }
      var pb = findPayBookOrangeButton();
      if (pb && !S.qrProviderPayClicked) {
        S.qrProviderPayClicked = true;
        S.paymentMethodClicked = true;
        S.paymentWaitStartMs = Date.now();
        clickEl(pb);
        emitDiag('PAYMENT', 'PASS', 'QR Pay & Book clicked — opening UPI gateway QR');
        if (!S.paymentAttentionSent) {
          S.paymentAttentionSent = true;
          emit('attention', 'Opening UPI QR gateway — scan the QR code');
        }
      }
      return true;
    }
    // Phase A: Payment Methods BHIM/UPI/USSD row click (direct, per video).
    if (!S.qrBhimRowClicked) {
      var bhimRow = findBhimRow();
      if (bhimRow) {
        S.qrBhimRowClicked = true;
        scrollElCenter(bhimRow);
        clickCategoryTile(bhimRow);
        emitDiag('PAYMENT', 'PASS', 'BHIM/UPI/USSD row clicked on Payment Methods');
        await sleep(400);
        if (S.gen !== MY_GEN) return true;
        // Provider list may already be rendered after the SPA transition.
        if (findQrProviderRow()) return handleQrBhimChain();
        // Not transitioned yet: let the legacy fallback run this tick
        // (inner sub-option + Continue) instead of stalling here.
        return false;
      }
    }
    return false;
  }

  async function handleQrGateway() {
    if (!isQrGateActive()) return false;
    var qrEl = isPhonePeGateway() ? findPhonePeQrHost() : null;
    if (!qrEl) qrEl = findQrGatewayElement();
    if (!qrEl) {
      if (!S.qrTabClicked) {
        var tab = findQrTabButton();
        if (tab) {
          S.qrTabClicked = true;
          S.qrWaitTicks = 0;
          S.qrLastTabText = upper(tab.innerText || tab.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 40);
          scrollElCenter(tab);
          clickEl(tab);
          emitDiag('PAYMENT', 'PASS', 'QR tab selected on gateway — waiting for QR code');
          await sleep(600);
          if (S.gen !== MY_GEN) return true;
          qrEl = findQrGatewayElement();
        }
      } else {
        // Tab clicked but no QR rendered: after a few ticks assume a
        // wrong/shortest-match tab was hit — blacklist its text and
        // try the next candidate instead of waiting forever.
        S.qrWaitTicks = (S.qrWaitTicks || 0) + 1;
        if (S.qrWaitTicks >= 6) {
          if (!S.qrTriedTabTexts) S.qrTriedTabTexts = [];
          if (S.qrLastTabText) S.qrTriedTabTexts.push(S.qrLastTabText);
          S.qrTabClicked = false;
          S.qrWaitTicks = 0;
          emitDiag('PAYMENT', 'PASS', 'QR tab produced no QR — trying next candidate');
        }
      }
      if (!qrEl) {
        // No QR/tab yet on Paytm PG / PayU: some option rows lazy-render
        // below the fold — gentle reveal-scrolls (bounded) before giving
        // up this tick to the legacy handlers.
        if (!S.qrTabClicked && (isPaytmGateway() || getCurrentHref().indexOf('payu') !== -1)) {
          S.qrScrollCount = (S.qrScrollCount || 0) + 1;
          if (S.qrScrollCount <= 3) {
            try { window.scrollBy(0, 600); } catch (e0) {}
            try {
              var sDocs = qrDocs();
              for (var sdi = 1; sdi < sDocs.length; sdi++) {
                var sw = sDocs[sdi].defaultView;
                if (sw) sw.scrollBy(0, 600);
              }
            } catch (e1) {}
            await sleep(400);
            if (S.gen !== MY_GEN) return true;
            var tab2 = findQrTabButton();
            if (tab2) {
              S.qrTabClicked = true;
              scrollElCenter(tab2);
              clickEl(tab2);
              emitDiag('PAYMENT', 'PASS', 'QR tab selected on gateway after reveal-scroll — waiting for QR code');
              await sleep(600);
              if (S.gen !== MY_GEN) return true;
              qrEl = findQrGatewayElement();
              if (!qrEl) return true;
            }
          }
        }
        // Tab clicked: wait for the render. No tab found: return false so
        // the legacy gateway handlers run their QR halts/fallbacks.
        return S.qrTabClicked === true;
      }
    }
    scrollElCenter(qrEl);
    setStage('PAYMENT_SELECTION', '6/6 Scan QR to Pay');
    if (!S.qrReadySent) {
      S.qrReadySent = true;
      emit('attention', '6/6 Scan QR to Pay — scan with PhonePe / GPay / Paytm');
      emitDiag('PAYMENT', 'PASS', 'QR code ready on gateway — manual scan with any UPI app');
    }
    return true;
  }

  // QR truth gate for the legacy gateway handlers (Paytm PG / PhonePe /
  // PayU). "6/6 Scan QR to Pay" and any scan wording may only be emitted
  // when a real QR element exists in the DOM. Otherwise, in order:
  //   1) QR present -> hold the 6/6 scan stage;
  //   2) no QR     -> click a QR-reveal option once (bounded);
  //   3) still no QR -> ONE-SHOT history.back() to Payment Methods to
  //      reselect PhonePe (cross-navigation latch via window.name with a
  //      10-minute expiry so it can never loop);
  //   4) truthful manual halt — never "Scan the Bharat QR" without a QR.
  function qrGatewayGate() {
    var qrEl = isPhonePeGateway() ? findPhonePeQrHost() : null;
    if (!qrEl) qrEl = findQrGatewayElement();
    if (qrEl) {
      scrollElCenter(qrEl);
      setStage('PAYMENT_SELECTION', '6/6 Scan QR to Pay');
      if (!S.qrReadySent) {
        S.qrReadySent = true;
        emit('attention', '6/6 Scan QR to Pay — scan with any UPI app');
        emitDiag('PAYMENT', 'PASS', 'QR code ready on gateway — manual scan with any UPI app');
      }
      return true;
    }
    if (!S.qrRevealClicked) {
      S.qrRevealClicked = true;
      var reveal = findQrRevealOption();
      if (reveal) {
        scrollElCenter(reveal);
        clickEl(reveal);
        emitDiag('PAYMENT', 'PASS', 'QR reveal option clicked — waiting for QR code');
        return true;
      }
    }
    // Grace ticks: let a lazy QR render (bounded, no retry loop) before
    // deciding this gateway cannot show a QR.
    S.qrNoQrTicks = (S.qrNoQrTicks || 0) + 1;
    if (S.qrNoQrTicks < 3) return true;
    if (!S.qrGatewayBackTried) {
      S.qrGatewayBackTried = true;
      var marked = false;
      var markAt = 0;
      try {
        var nm = String(window.name || '');
        var mm = nm.match(/qbQrBack:(\d+)/);
        if (mm) {
          markAt = parseInt(mm[1], 10) || 0;
          marked = (Date.now() - markAt) < 600000;
        }
      } catch (eNm) {}
      if (!marked) {
        try { window.name = String(window.name || '') + ' qbQrBack:' + Date.now(); } catch (eSetNm) {}
        emit('attention', 'No QR here — reopening PhonePe QR');
        emitDiag('PAYMENT', 'PASS', 'No QR on this gateway — one-shot back to Payment Methods to reselect PhonePe');
        try { history.back(); } catch (eBack) {}
        return true;
      }
    }
    if (!S.qrNoQrHaltSent) {
      S.qrNoQrHaltSent = true;
      emit('attention', 'No QR rendered — complete payment manually');
      emitDiag('PAYMENT', 'PASS', 'QR mode without a QR DOM — truthful manual halt (Bharat QR wording suppressed)');
      halt('No QR rendered — complete payment manually');
    }
    return true;
  }

  // A QR-reveal control on a gateway that hides the QR behind an option
  // ("Show QR", "Scan QR", "QR Code", "Bharat QR", "View QR").
  function findQrRevealOption() {
    var docs0 = qrDocs();
    var best = null;
    var bestLen = -1;
    for (var di = 0; di < docs0.length; di++) {
      var els = [];
      try { els = docs0[di].querySelectorAll('button, a, [role="button"], label, li, div, span'); } catch (e0) { continue; }
      for (var i = 0; i < els.length; i++) {
        var el = els[i];
        if (!el || !isVisible(el) || el.disabled) continue;
        var t = '';
        try { t = upper(el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim(); } catch (eT) { continue; }
        if (!t || t.length > 32) continue;
        if (t.indexOf('QR') === -1) continue;
        // Skip rows naming a provider (they are list entries, not reveals).
        if (t.indexOf('PHONEPE') !== -1 || t.indexOf('PAYTM') !== -1 || t.indexOf('PAYU') !== -1) continue;
        if (bestLen === -1 || t.length < bestLen) { best = el; bestLen = t.length; }
      }
    }
    return best;
  }

  function findPaytmUpiRoot() {
    try { return document.getElementById('ptm-upi'); } catch (e) { return null; }
  }

  function paytmButtonVisibleTop(el) {
    if (!el || !isVisible(el)) return false;
    try {
      var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      return !r || r.top > 0;
    } catch (e) {
      return true;
    }
  }

  function paytmButtonLabel(el) {
    if (!el) return '';
    return upper(el.innerText || el.textContent || (el.getAttribute ? el.getAttribute('value') : ''));
  }

  function findPaytmPrimaryButton() {
    var btns = document.querySelectorAll('.btn.btn-primary');
    for (var i = 0; i < btns.length; i++) {
      if (!paytmButtonVisibleTop(btns[i]) || btns[i].disabled) continue;
      if (paytmButtonLabel(btns[i]).indexOf('CANCEL') !== -1) continue;
      return btns[i];
    }
    return null;
  }

  function findButtonByTextWords(words) {
    var btns = document.querySelectorAll('button, .btn, a.btn, div[role="button"], input[type="submit"]');
    for (var i = 0; i < btns.length; i++) {
      if (!isVisible(btns[i]) || btns[i].disabled) continue;
      var label = paytmButtonLabel(btns[i]);
      if (!label || label.indexOf('CANCEL') !== -1) continue;
      for (var w = 0; w < words.length; w++) {
        if (label.indexOf(words[w]) !== -1) return btns[i];
      }
    }
    return null;
  }

  function findPaytmAppOption(root) {
    var target = null;
    try {
      if (root.children && root.children[0] && root.children[0].children && root.children[0].children[0]) {
        target = root.children[0].children[0];
      }
    } catch (e) { target = null; }
    if (target) return target;
    var desc = root.querySelectorAll('div, span, li, a');
    var phrases = ['PAY USING UPI', 'UPI'];
    for (var p = 0; p < phrases.length; p++) {
      var best = null;
      var bestLen = -1;
      for (var i = 0; i < desc.length; i++) {
        if (!isVisible(desc[i])) continue;
        var t = upper(desc[i].innerText || desc[i].textContent);
        if (t.indexOf(phrases[p]) === -1) continue;
        if (bestLen === -1 || t.length < bestLen) { best = desc[i]; bestLen = t.length; }
      }
      if (best) return best;
    }
    return null;
  }

  function findPaytmUpiIdOption(root) {
    var desc = root.querySelectorAll('div, span, li, a, label');
    var best = null;
    var bestLen = -1;
    for (var i = 0; i < desc.length; i++) {
      if (!isVisible(desc[i])) continue;
      var t = upper(desc[i].innerText || desc[i].textContent);
      if (t.indexOf('UPI ID') === -1) continue;
      // <= so a leaf with the same text as its container (visited later in
      // document order) wins over the container, matching the reference
      // click on the inner div.
      if (bestLen === -1 || t.length <= bestLen) { best = desc[i]; bestLen = t.length; }
    }
    if (best) return best;
    var divs = root.querySelectorAll('div');
    if (divs.length > 1) {
      var inner = divs[1].querySelectorAll ? divs[1].querySelectorAll('div')[0] : null;
      return inner || divs[1];
    }
    if (root.children && root.children[0]) return root.children[0];
    return null;
  }

  function ancestorTextUp(el, levels) {
    var cur = el;
    var out = '';
    var i;
    for (i = 0; i < levels && cur; i++) {
      out += ' ' + (cur.innerText || cur.textContent || '');
      cur = cur.parentNode || cur.parentElement;
    }
    return upper(out);
  }

  function findPaytmUpiIdRadio() {
    var radios = document.querySelectorAll('[name="upiMode"]');
    if (!radios.length && typeof document.getElementsByName === 'function') {
      radios = document.getElementsByName('upiMode');
    }
    // Prefer the shallowest ancestor labelled UPI ID: a high ancestor's text
    // aggregates every radio row and would match the wrong radio.
    var level, i;
    for (level = 1; level <= 3; level++) {
      for (i = 0; i < radios.length; i++) {
        if (ancestorTextUp(radios[i], level).indexOf('UPI ID') !== -1) return radios[i];
      }
    }
    if (radios.length > 1) return radios[1];
    return radios.length ? radios[0] : null;
  }

  function isTextLikePaymentInput(el) {
    if (!el) return false;
    var t = '';
    try { t = upper(el.type || (el.getAttribute ? el.getAttribute('type') : '') || ''); } catch (e) { t = ''; }
    return t !== 'RADIO' && t !== 'CHECKBOX' && t !== 'HIDDEN' && t !== 'SUBMIT' && t !== 'BUTTON' && t !== 'PASSWORD';
  }

  function findPaytmUpiIdInput(radio) {
    if (!radio) return null;
    var cur = radio.parentNode || radio.parentElement;
    for (var level = 0; level < 4 && cur; level++) {
      if (typeof cur.querySelectorAll === 'function') {
        var inputs = cur.querySelectorAll('input');
        for (var i = 0; i < inputs.length; i++) {
          if (inputs[i] !== radio && isTextLikePaymentInput(inputs[i])) return inputs[i];
        }
      }
      cur = cur.parentNode || cur.parentElement;
    }
    return null;
  }

  function findPaytmPayButton() {
    var btns = document.querySelectorAll('.btn.btn-primary, .btn-primary');
    var i, label;
    for (i = 0; i < btns.length; i++) {
      if (!isVisible(btns[i]) || btns[i].disabled) continue;
      label = paytmButtonLabel(btns[i]);
      if (!label || label.indexOf('CANCEL') !== -1) continue;
      if (label.indexOf('PAY') !== -1 || label.indexOf('PROCEED') !== -1) return btns[i];
    }
    for (i = 0; i < btns.length; i++) {
      if (!isVisible(btns[i]) || btns[i].disabled) continue;
      label = paytmButtonLabel(btns[i]);
      if (label && label.indexOf('CANCEL') !== -1) continue;
      if (label) return btns[i];
    }
    var plainBtns = document.querySelectorAll('button, input[type="submit"], div[role="button"]');
    for (i = 0; i < plainBtns.length; i++) {
      if (!isVisible(plainBtns[i]) || plainBtns[i].disabled) continue;
      label = paytmButtonLabel(plainBtns[i]);
      if (label === 'PAY' || label === 'PROCEED' || label.indexOf('PAY NOW') === 0 ||
          label.indexOf('MAKE PAYMENT') !== -1) {
        return plainBtns[i];
      }
    }
    return null;
  }

  function handlePaytmUpiId(root) {
    if (!S.paytmUpiIdOptionClicked) {
      var opt = findPaytmUpiIdOption(root);
      if (!opt) return true;
      S.paytmUpiIdOptionClicked = true;
      clickEl(opt);
    }
    if (!S.paytmUpiIdRadioClicked) {
      var radio = findPaytmUpiIdRadio();
      if (!radio) return true;
      S.paytmUpiIdRadio = radio;
      S.paytmUpiIdRadioClicked = true;
      clickEl(radio);
    }
    var filled = false;
    var sibling = S.paytmUpiIdRadio ? findPaytmUpiIdInput(S.paytmUpiIdRadio) : null;
    if (sibling) {
      if (String(sibling.value || '') === String(DATA.vpa)) {
        filled = true;
      } else {
        filled = nativeSetInputValue(sibling, DATA.vpa, true);
      }
    }
    if (!filled) {
      filled = setPaymentField('#vpaCheck,#upi,input[name*="vpa"],input[formcontrolname*="vpa"],input[placeholder*="UPI"],input[id*="upiId"],input[name*="upiId"]', DATA.vpa);
    }
    if (!filled) return true;
    var payBtn = findPaytmPayButton();
    if (!payBtn) return true;
    S.gatewaySubmitted = true;
    clickEl(payBtn);
    emit('attention', 'Complete payment in your UPI app');
    emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: paytm UPI ID submitted');
    halt('Payment gateway submitted — complete OTP/PIN manually');
    return true;
  }

  function handlePaytmGateway() {
    var root = findPaytmUpiRoot();
    if (!root) return false;
    if (walletChoiceActive()) {
      emit('attention', 'Wallet payment on this gateway — complete manually');
      emitDiag('PAYMENT', 'PASS', 'Wallet choice on Paytm gateway — manual completion');
      halt('Wallet payment on this gateway — complete manually');
      return true;
    }
    if (isQrPaymentMode()) {
      // QR truth gate: only a real QR DOM may produce scan wording.
      return qrGatewayGate();
    }
    var mode = upper(DATA.upiMode);
    if ((mode.indexOf('UPI ID') !== -1 || mode.indexOf('VPA') !== -1) && norm(DATA.vpa)) {
      return handlePaytmUpiId(root);
    }
    if (!S.paytmUpiOptionClicked) {
      var target = findPaytmAppOption(root);
      if (!target) return true;
      S.paytmUpiOptionClicked = true;
      clickEl(target);
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: Paytm Pay Using UPI Apps selected');
      return true;
    }
    if (!S.paytmUpiAppClicked) {
      var btn = findPaytmPrimaryButton();
      if (!btn) btn = findButtonByTextWords(['SELECT A UPI', 'SELECT UPI APP', 'PAY USING UPI']);
      if (!btn) return true;
      S.paytmUpiAppClicked = true;
      S.gatewaySubmitted = true;
      clickEl(btn);
      emit('attention', 'Opening your UPI app — complete PIN there');
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: paytm Select a UPI APP clicked');
      halt('Opening UPI app — complete PIN in the UPI app');
      return true;
    }
    return true;
  }

  function handlePhonePeGateway() {
    if (walletChoiceActive()) {
      emit('attention', 'Wallet payment on this gateway — complete manually');
      emitDiag('PAYMENT', 'PASS', 'Wallet choice on PhonePe gateway — manual completion');
      halt('Wallet payment on this gateway — complete manually');
      return true;
    }
    if (isQrPaymentMode()) {
      // QR truth gate: only a real QR DOM may produce scan wording.
      return qrGatewayGate();
    }
    var mode = upper(DATA.upiMode);
    var collectInput = null;
    try { collectInput = document.getElementById('upi-collect-input'); } catch (e) { collectInput = null; }
    var collectMode = (mode.indexOf('UPI ID') !== -1 || mode.indexOf('VPA') !== -1) && !!norm(DATA.vpa);
    if (collectMode && collectInput) {
      if (!S.phonepeCollectFilled) {
        var filledCollect = setPaymentField('#upi-collect-input', DATA.vpa);
        if (!filledCollect) filledCollect = nativeSetInputValue(collectInput, DATA.vpa, true);
        if (!filledCollect) return true;
        S.phonepeCollectFilled = true;
        return true;
      }
      if (!S.phonepeVerifyClicked) {
        var verify = null;
        try { verify = document.getElementById('upi-collect-verify'); } catch (e) { verify = null; }
        if (!verify) return true;
        S.phonepeVerifyClicked = true;
        S.phonepeVerifyClickedAtMs = Date.now();
        clickEl(verify);
        emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: phonepe UPI ID verify clicked');
        return true;
      }
      var verifiedName = null;
      try { verifiedName = document.getElementById('upi-verified-name'); } catch (e) { verifiedName = null; }
      if (!verifiedName || !norm(verifiedName.innerText || verifiedName.textContent || verifiedName.value)) {
        if (S.phonepeVerifyClickedAtMs && Date.now() - S.phonepeVerifyClickedAtMs > 20000) {
          S.phonepeVerifyClicked = false;
          S.phonepeVerifyClickedAtMs = 0;
          emit('attention', 'PhonePe UPI verification did not complete — re-check the UPI ID');
          halt('PhonePe UPI verification failed — tap Resume to retry verification');
        }
        return true;
      }
      if (!S.phonepeProceedClicked) {
        var proceedCollect = null;
        try { proceedCollect = document.getElementById('proceed-btn'); } catch (e) { proceedCollect = null; }
        if (!proceedCollect) return true;
        S.phonepeProceedClicked = true;
        S.gatewaySubmitted = true;
        clickEl(proceedCollect);
        emit('attention', 'Complete payment in your UPI app');
        emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: phonepe UPI ID submitted');
        halt('Opening UPI app — complete PIN in the UPI app');
      }
      return true;
    }
    if (!norm(DATA.upiApp)) return false;
    if (!S.phonepeAppClicked) {
      var want = upper(DATA.upiApp);
      var lis = document.querySelectorAll('li');
      var pickedLi = null;
      var i, j;
      for (i = 0; i < lis.length && !pickedLi; i++) {
        var spans = lis[i].querySelectorAll ? lis[i].querySelectorAll('span') : [];
        for (j = 0; j < spans.length; j++) {
          var spanText = upper(spans[j].innerText || spans[j].textContent);
          if (spanText && spanText.indexOf(want) !== -1) { pickedLi = lis[i]; break; }
        }
      }
      if (!pickedLi) {
        for (i = 0; i < lis.length && !pickedLi; i++) {
          var liText = upper(lis[i].innerText || lis[i].textContent);
          if (liText && liText.indexOf(want) !== -1) pickedLi = lis[i];
        }
      }
      if (!pickedLi) return false; // old-style page: let the generic handler try VPA inputs
      var rowDiv = null;
      try { rowDiv = pickedLi.querySelector ? pickedLi.querySelector('div') : null; } catch (e) { rowDiv = null; }
      S.phonepeAppClicked = true;
      clickEl(rowDiv || pickedLi);
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: phonepe UPI app selected');
      return true;
    }
    if (!S.phonepeProceedClicked) {
      var proceed = null;
      try { proceed = document.getElementById('proceed-btn'); } catch (e) { proceed = null; }
      if (!proceed) return true;
      S.phonepeProceedClicked = true;
      S.gatewaySubmitted = true;
      clickEl(proceed);
      emit('attention', 'Opening your UPI app — complete PIN there');
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: phonepe proceed clicked');
      halt('Opening UPI app — complete PIN in the UPI app');
    }
    return true;
  }

  // Downstream Mobikwik wallet checkout (reference: mobikwik_wallet.js —
  // fill #logininput with the wallet username, click #signinFrm, then OTP).
  function handleMobikwikWalletGateway() {
    if (!isMobikwikGateway()) return false;
    if (!walletChoiceActive()) return false;
    var wtext = upper(DATA.eWallet);
    if (wtext && wtext.indexOf('MOBIKWIK') === -1) return false;
    if (S.mobikwikLoginClicked) return true;
    if (!norm(DATA.walletUser)) {
      if (!S.walletGatewayAttentionSent) {
        S.walletGatewayAttentionSent = true;
        emit('attention', 'Enter Mobikwik wallet mobile number in gateway');
      }
      return true;
    }
    if (!setPaymentField('#logininput,input[name*="mobile"],input[inputmode="tel"],input[placeholder*="mobile" i],input[placeholder*="Mobile" i],input[type="tel"]', DATA.walletUser)) return true;
    var signinBtn = document.querySelector('#signinFrm');
    if (!signinBtn) signinBtn = findButtonByTextWords(['PROCEED', 'SEND OTP', 'LOGIN', 'CONTINUE', 'SIGN IN']);
    if (!signinBtn || !isVisible(signinBtn) || signinBtn.disabled) return true;
    S.mobikwikLoginClicked = true;
    S.gatewaySubmitted = true;
    clickEl(signinBtn);
    emit('attention', 'Complete Mobikwik OTP in the wallet app/page');
    emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: mobikwik wallet login submitted');
    halt('Mobikwik wallet OTP required — complete manually');
    return true;
  }

  // Downstream Amazon Pay wallet checkout (reference: amazonpay_wallet.js —
  // #ap_email_login/#ap_email + #continue, #ap_password + #signInSubmit,
  // then the pmts pay button; #apay-page-content marks the pay page).
  function handleAmazonPayWalletGateway() {
    if (!isAmazonPayGateway()) return false;
    if (!walletChoiceActive()) return false;
    var wtext = upper(DATA.eWallet);
    if (wtext && wtext.indexOf('AMAZON') === -1) return false;
    var donePage = document.querySelector('#apay-page-content');
    if (donePage) {
      var payBtnOnDone = document.querySelector('.a-button.a-button-primary.pmts-button-input') || document.querySelector('.a-button-input');
      if (payBtnOnDone && isVisible(payBtnOnDone) && !payBtnOnDone.disabled && !S.amazonPayClicked) {
        S.amazonPayClicked = true;
        S.gatewaySubmitted = true;
        clickEl(payBtnOnDone);
        emit('attention', 'Amazon Pay wallet payment submitted');
        emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: amazon pay button clicked');
        halt('Amazon Pay wallet submitted — complete manually');
        return true;
      }
      if (!S.amazonPayClicked) {
        S.amazonPayClicked = true;
        S.gatewaySubmitted = true;
        emit('attention', 'Amazon Pay wallet submitted — complete manually');
        emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: amazon pay wallet page reached');
        halt('Amazon Pay wallet submitted — complete manually');
      }
      return true;
    }
    if (!S.amazonEmailFilled) {
      var emailLogin = document.querySelector('#ap_email_login');
      var emailField = document.querySelector('#ap_email');
      if (!emailLogin && !emailField) return true;
      if (!norm(DATA.walletUser)) {
        if (!S.walletGatewayAttentionSent) {
          S.walletGatewayAttentionSent = true;
          emit('attention', 'Enter Amazon Pay email/mobile in gateway');
        }
        return true;
      }
      if (!setPaymentField(emailLogin ? '#ap_email_login' : '#ap_email', DATA.walletUser)) return true;
      var contBtn = document.querySelector('#continue');
      if (!contBtn || !isVisible(contBtn) || contBtn.disabled) return true;
      S.amazonEmailFilled = true;
      clickEl(contBtn);
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: amazon pay email submitted');
      return true;
    }
    if (!S.amazonPasswordFilled) {
      var pwField = document.querySelector('#ap_password');
      if (!pwField) return true;
      if (!norm(DATA.walletPass)) {
        if (!S.walletGatewayAttentionSent) {
          S.walletGatewayAttentionSent = true;
          emit('attention', 'Enter Amazon Pay wallet password in gateway');
        }
        return true;
      }
      if (!setPaymentField('#ap_password', DATA.walletPass)) return true;
      var signInBtn = document.querySelector('#signInSubmit');
      if (!signInBtn || !isVisible(signInBtn) || signInBtn.disabled) return true;
      S.amazonPasswordFilled = true;
      clickEl(signInBtn);
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: amazon pay password submitted');
      return true;
    }
    var payBtn = document.querySelector('.a-button.a-button-primary.pmts-button-input') ||
      document.querySelector('.a-button-input');
    if (payBtn && isVisible(payBtn) && !payBtn.disabled) {
      S.amazonPayClicked = true;
      S.gatewaySubmitted = true;
      clickEl(payBtn);
      emit('attention', 'Amazon Pay wallet payment submitted');
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: amazon pay button clicked');
      halt('Amazon Pay wallet submitted — complete manually');
    }
    return true;
  }

  async function handlePaymentGateway() {
    if (!isPaymentGatewayUrl()) return false;
    // Dry-run: stop on arrival at any gateway — never fill or submit.
    if (qbIsDryRun()) {
      setStage('PAYMENT_SELECTION', 'DRY-RUN COMPLETE • Reached Payment Gate');
      qbDryRunHalt('Dry-run: stopped at payment gateway');
      return true;
    }
    var href = getCurrentHref();
    var resolved = resolvePaymentChoice();
    var choice = resolved.choice;

    if (S.gatewaySubmitted) {
      var otpDone = findGatewayOtpInput();
      if (DATA.autofillOtp && otpDone && isVisible(otpDone) && document.activeElement !== otpDone) {
        scrollElCenter(otpDone);
        try { otpDone.focus(); } catch (e0) {}
      }
      if (!S.gatewayAttentionSent) {
        S.gatewayAttentionSent = true;
        emit('attention', 'Complete payment OTP / PIN');
      }
      return true;
    }

    if (isLoaderPresent()) return true;

    // QR gate: show the scannable QR (click QR tab, center it, hold).
    if (await handleQrGateway()) return true;
    if (S.gen !== MY_GEN) return true;

    if (isPaytmGateway() || findPaytmUpiRoot()) {
      if (handlePaytmGateway()) return true;
    }
    if (isPhonePeGateway()) {
      if (handlePhonePeGateway()) return true;
    }
    if (isMobikwikGateway()) {
      if (handleMobikwikWalletGateway()) return true;
    }
    if (isAmazonPayGateway()) {
      if (handleAmazonPayWalletGateway()) return true;
    }

    // Expand collapsed gateway sections once (iPay accordions, HDFC auth tabs,
    // Razorpay "more" methods) so their fields become visible to setPaymentField.
    if (!S.gatewayExpandedOnce) {
      S.gatewayExpandedOnce = true;
      var expanders = [
        '#cardAccordionBtn', '#upiAccordionBtn', '#netbankingAccordionBtn',
        '.auth-tab', '#other_credit', 'div[data-testid="more"]', 'span[data-testid="more"]'
      ];
      for (var ex = 0; ex < expanders.length; ex++) {
        var exEls = document.querySelectorAll(expanders[ex]);
        for (var exi = 0; exi < exEls.length; exi++) {
          var exEl = exEls[exi];
          if (!isVisible(exEl) || exEl.disabled) continue;
          var exText = upper(exEl.innerText || exEl.textContent || '');
          var isMore = expanders[ex].indexOf('more') !== -1;
          if (isMore && exText.indexOf('MORE') === -1 && exText !== '') continue;
          try { clickEl(exEl); } catch (eExp) {}
        }
      }
    }

    var filled = false;
    var sels = {
      cardNumber: '#cardNoMasked,#card_no,#cardNum,#cardnumber,[testid="edt_card_number"],input[formcontrolname*="card"],input[name*="cardNo"],input[id*="cardNo"]',
      cardHolder: '#nameOnCard,#card_holder,#bname,#name,[testid="edt_name_on_card"],input[name*="nameOnCard"]',
      expMonth: '#month,#expMonthSelect,#expmonth,select[id*="expMonth"]',
      expYear: '#year,#expYearSelect,select[id*="expYear"]',
      cvv: '#cvv,#cvv_no,#cvm_masked,#cardSecurityCode,[testid="edt_cvv"],input[name*="cvv"]',
      cardPin: 'input[type="password"][name*="pin"],#cardPin',
      vpa: '#vpaCheck,#upi,#upi-collect-input,input[name*="vpa"],input[formcontrolname*="vpa"]',
      staticPassword: '#staticPassword,input[name*="static"],input[formcontrolname*="static"]',
      netUser: '#logininput,#ap_email,input[name*="user"],input[id*="user"],input[formcontrolname*="user"]',
      netPass: '#ap_password,input[type="password"][name*="pass"],input[formcontrolname*="pass"]'
    };

    var cardOk = setPaymentField(sels.cardNumber, DATA.cardNumber);
    var holderOk = setPaymentField(sels.cardHolder, DATA.cardHolder || DATA.nameOnCard);
    var expMonOk = setPaymentField(sels.expMonth, DATA.expMon);
    var expYrOk = setPaymentField(sels.expYear, DATA.expYr);
    if (cardOk || holderOk || expMonOk || expYrOk) filled = true;
    // Kotak single-field expiry (#cardExpiry expects MMYY); HDFC-new testid expiry.
    var expMonNorm = norm(DATA.expMon);
    var expYrNorm = norm(DATA.expYr);
    var expShort = expYrNorm.length >= 2 ? expYrNorm.slice(-2) : expYrNorm;
    var mmyy = expMonNorm && expShort ? expMonNorm + expShort : '';
    if (norm(DATA.cardExpiry)) mmyy = norm(DATA.cardExpiry);
    var mmyyOk = false;
    if (mmyy) {
      mmyyOk = setPaymentField('#cardExpiry,[testid="edt_expiry_date"],input[name*="expiry"]', mmyy);
      if (mmyyOk) filled = true;
    }
    var cvvOk = setPaymentField(sels.cvv, DATA.cvv);
    var pinOk = setPaymentField(sels.cardPin, DATA.cardPin);
    var vpaOk = setPaymentField(sels.vpa, DATA.vpa);
    var staticOk = setPaymentField(sels.staticPassword, DATA.staticPassword);
    var netUserOk = setPaymentField(sels.netUser, DATA.netBankingUser || DATA.walletUser);
    var netPassOk = setPaymentField(sels.netPass, DATA.netBankingPass || DATA.walletPass);
    if (cvvOk || pinOk || vpaOk || staticOk || netUserOk || netPassOk) filled = true;

    // Generic wallet gateway (Paytm/PhonePe/Amazon/Mobikwik/Freecharge
    // login pages without a dedicated handler): fill the registered
    // wallet mobile number and click Proceed / Send OTP. The OTP that
    // follows is filled by the SMS/Notification autofill hook when the
    // form's Autofill OTP toggle is on.
    if (walletChoiceActive() && norm(DATA.walletUser)) {
      var walletMobOk = setPaymentField(
        'input[name*="mobile"],input[inputmode="tel"],input[placeholder*="mobile" i],input[placeholder*="Mobile" i],input[type="tel"]',
        DATA.walletUser);
      if (walletMobOk) {
        filled = true;
        if (!S.walletProceedClicked) {
          var proceedBtn = findButtonByTextWords(['PROCEED', 'SEND OTP', 'LOGIN', 'CONTINUE']);
          if (proceedBtn) {
            S.walletProceedClicked = true;
            clickEl(proceedBtn);
            emitDiag('PAYMENT', 'PASS', 'Wallet gateway: mobile filled + Proceed/Send OTP clicked');
            emit('attention', 'Wallet OTP sent — complete OTP in the wallet page/app');
          }
        }
        return true;
      }
    }

    if (!S.gatewayUpiAppClicked && norm(DATA.upiApp)) {
      if (selectUpiAppTile()) {
        S.gatewayUpiAppClicked = true;
        filled = true;
      }
    }

    // ICICI (ipg-online): #expmonth is a 0-indexed select (Jan=0).
    var iciciMon = document.querySelector('#expmonth');
    if (iciciMon && iciciMon.tagName === 'SELECT' && norm(DATA.expMon)) {
      var monIdx = parseInt(norm(DATA.expMon), 10) - 1;
      if (!isNaN(monIdx) && monIdx >= 0) {
        if (setPaymentField('#expmonth', String(monIdx))) { filled = true; expMonOk = true; }
      }
    }

    // PayU/Razorpay render UPI apps inside an iframe; retry the app tile there.
    if (!S.gatewayUpiAppClicked && norm(DATA.upiApp) && !filled) {
      var frames = document.querySelectorAll('iframe');
      for (var fi = 0; fi < frames.length; fi++) {
        try {
          var fdoc = frames[fi].contentDocument;
          if (!fdoc) continue;
          var tiles = fdoc.querySelectorAll('ul.upi-grid li, ul.pymtns-type-accordian li, li.flex-col, div[role="button"]');
          for (var ti = 0; ti < tiles.length; ti++) {
            var tTxt = upper(tiles[ti].innerText || tiles[ti].textContent || '');
            if (tTxt && tTxt.indexOf(upper(DATA.upiApp)) !== -1) {
              var clickTarget = tiles[ti].querySelector ? (tiles[ti].querySelector('.center-box') || tiles[ti]) : tiles[ti];
              clickEl(clickTarget);
              S.gatewayUpiAppClicked = true;
              filled = true;
              break;
            }
          }
          if (S.gatewayUpiAppClicked) break;
        } catch (ef) {}
      }
    }

    if (filled && !S.gatewayFilled) {
      S.gatewayFilled = true;
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: ' + describePaymentFieldSet(choice) + ' gateway fields filled');
    }

    var met = gatewayRequiredFieldsMet(choice);
    if (!met) {
      if (!S.gatewayIncompleteAttentionSent) {
        S.gatewayIncompleteAttentionSent = true;
        emit('attention', 'Enter payment details in gateway: ' + choice);
        emitDiag('PAYMENT', 'PASS', 'Gateway waiting for fields — ' + describePaymentFieldSet(choice) + ' @ ' + href);
      }
      return true;
    }

    var domOk = gatewayDomVerified(choice, {
      card: cardOk, exp: (expMonOk && expYrOk) || mmyyOk || expMonOk, cvv: cvvOk || pinOk,
      vpa: vpaOk, staticPass: staticOk, user: netUserOk, pass: netPassOk
    });
    if (!domOk) {
      if (!S.gatewayDomAttentionSent) {
        S.gatewayDomAttentionSent = true;
        emit('attention', 'Payment fields could not be filled on gateway — complete manually: ' + choice);
        emitDiag('PAYMENT', 'FAIL', 'Gateway required field not filled in DOM for ' + choice);
      }
      return true;
    }

    var submit = findGatewaySubmit();
    if (!submit) {
      reportMissingSelector('PAYMENT', 'gateway submit button');
      return true;
    }

    S.gatewaySubmitted = true;
    clickEl(submit);
    var otp = findGatewayOtpInput();
    if (DATA.autofillOtp && otp && isVisible(otp) && document.activeElement !== otp) {
      scrollElCenter(otp);
      try { otp.focus(); } catch (e1) {}
    }
    if (!S.gatewayAttentionSent) {
      S.gatewayAttentionSent = true;
      emit('attention', 'Complete payment OTP / PIN');
    }
    if (!S.gatewayDiagSent) {
      S.gatewayDiagSent = true;
      emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: ' + describePaymentFieldSet(choice) + ' gateway submit clicked');
    }
    halt('Payment gateway submitted — complete OTP/PIN manually');
    return true;
  }

  async function handlePaymentSelection() {
    var href = getCurrentHref();
    var payRoot = document.querySelector('app-payment-options, #pay-type, .bank-type');
    if (!payRoot && href.indexOf('bkgpaymentoptions') === -1) {
      S.paymentPageSeenMs = 0;
      S.paymentWaitStartMs = 0;
      return false;
    }

    clearTimerAndRetryUi();
    if (isLoaderPresent()) return true;

    if (!DATA.pymtAutofill) {
      if (!S.paymentAttentionSent) {
        S.paymentAttentionSent = true;
        emit('attention', 'Payment Methods ready — complete manually');
      }
      emitDiag('PAYMENT', 'PASS', 'Payment methods loaded (manual mode)');
      halt('Payment Methods loaded — complete payment manually');
      return true;
    }

    // Exact reference QR chain first (BHIM row -> provider -> Pay & Book).
    if (await handleQrBhimChain()) {
      if (S.gen !== MY_GEN) return true;
      return true;
    }
    if (S.gen !== MY_GEN) return true;

    // Clear any stale IRCTC "Please select payment type." toast upfront.
    if (dismissPaymentTypeToast()) {
      emitDiag('PAYMENT', 'PASS', 'Dismissed stale "Please select payment type" toast');
    }

    if (S.paymentMethodClicked) {
      // IRCTC rejected the Continue click ("Please select payment type." —
      // category highlighted but no inner sub-row selected). Dismiss the
      // toast and re-run selection (bounded: 2 retries) instead of waiting
      // out the 15s gateway-load timeout.
      if (dismissPaymentTypeToast()) {
        S.payTypeToastRetries = (S.payTypeToastRetries || 0) + 1;
        emitDiag('PAYMENT', 'PASS', 'Dismissed "Please select payment type" — re-selecting inner sub-option (retry ' + S.payTypeToastRetries + ')');
        if (S.payTypeToastRetries <= 2) {
          S.paymentMethodClicked = false;
          S.paymentCatClicked = false;
          S.paymentNextClicked = false;
          S.qrGateClicked = false;
          S.qrGateAttemptClickedFor = -1;
          S.innerClickKey = null;
          S.qrBhimRowClicked = false;
          S.qrProviderClicked = false;
          S.qrProviderPayClicked = false;
          S.qrProviderSelectRetries = 0;
          S.qrProviderUnverifiedSent = false;
          if (isQrGateActive()) {
            // QR: advance iPay -> Multiple -> Bharat tile instead of
            // re-clicking the same gate.
            S.qrGateAttempt = (S.qrGateAttempt || 0) + 1;
          }
          S.paymentWaitStartMs = 0;
          await sleep(400);
          if (S.gen !== MY_GEN) return true;
          return true;
        }
        if (isQrGateActive()) {
          // QR attempts exhausted via toasts: restart the BHIM chain
          // (bounded cycles) instead of halting with a misleading
          // "select sub-option manually" while PhonePe is automated.
          S.qrGateCycles = (S.qrGateCycles || 0) + 1;
          if (S.qrGateCycles < 3) {
            emitDiag('PAYMENT', 'PASS', 'QR toast retries exhausted — restarting BHIM chain (cycle ' + S.qrGateCycles + ')');
            S.payTypeToastRetries = 0;
            S.paymentMethodClicked = false;
            S.paymentCatClicked = false;
            S.paymentNextClicked = false;
            S.qrGateClicked = false;
            S.qrGateAttempt = 0;
            S.qrGateAttemptClickedFor = -1;
            S.innerClickKey = null;
            S.qrBhimRowClicked = false;
            S.qrProviderClicked = false;
            S.qrProviderPayClicked = false;
            S.qrProviderSelectRetries = 0;
            S.qrProviderUnverifiedSent = false;
            S.qrInnerWaitTicks = 0;
            S.paymentWaitStartMs = 0;
            await sleep(400);
            if (S.gen !== MY_GEN) return true;
            return true;
          }
          emitDiag('PAYMENT', 'PASS', 'QR toast cycles exhausted — halting for manual PhonePe selection');
        }
        if (!S.paymentAttentionSent) {
          S.paymentAttentionSent = true;
          emit('attention', 'IRCTC asks to select a payment type — tap the payment sub-option manually');
        }
        halt('Please select payment sub-option manually on Payment Methods');
        return true;
      }
      var otpInp = document.querySelector('input[formcontrolname*="otp"], input[name*="otp"], input[id*="otp"], input[placeholder*="OTP"], input[placeholder*="otp"]');
      if (otpInp && isVisible(otpInp)) {
        if (document.activeElement !== otpInp) {
          scrollElCenter(otpInp);
          try { otpInp.focus(); } catch (e) {}
        }
        if (!S.paymentAttentionSent) {
          S.paymentAttentionSent = true;
          emit('attention', 'Complete payment OTP / PIN');
        }
        emitDiag('PAYMENT', 'PASS', 'Payment method selected — awaiting OTP/PIN');
        halt('Payment method selected — complete OTP/PIN manually');
        return true;
      }
      if (!S.paymentWaitStartMs) S.paymentWaitStartMs = Date.now();
      if (Date.now() - S.paymentWaitStartMs >= 15000) {
        // QR gate bounced back without a toast: advance to the next
        // gate (iPay -> Multiple -> Bharat tile) instead of halting.
        if (isQrGateActive() && (S.qrGateAttempt || 0) < 2) {
          S.qrGateAttempt = (S.qrGateAttempt || 0) + 1;
          S.paymentMethodClicked = false;
          S.paymentCatClicked = false;
          S.paymentNextClicked = false;
          S.qrGateClicked = false;
          S.qrGateAttemptClickedFor = -1;
          S.innerClickKey = null;
          S.qrBhimRowClicked = false;
          S.qrProviderClicked = false;
          S.qrProviderPayClicked = false;
          S.qrProviderSelectRetries = 0;
          S.qrProviderUnverifiedSent = false;
          S.paymentWaitStartMs = 0;
          emitDiag('PAYMENT', 'PASS', 'QR gate did not load — advancing to next gate attempt ' + S.qrGateAttempt);
          return true;
        }
        if (!S.paymentAttentionSent) {
          S.paymentAttentionSent = true;
          emit('attention', 'Complete payment OTP / PIN');
        }
        emitDiag('PAYMENT', 'PASS', 'Payment gateway did not load — waiting for manual completion');
        halt('Payment gateway did not load — complete payment manually');
      }
      return true;
    }

    // Fare limit safety check (reference: total fare vs fare_limit)
    if (DATA.fareLimit > 0) {
      var fareEl = document.querySelectorAll('.top-header')[2] || document.querySelector('.payable-total');
      if (fareEl) {
        var fMatch = String(fareEl.innerText || fareEl.textContent || '').match(/[\d,]+\.?\d*/);
        if (fMatch) {
          var totalFare = parseFloat(fMatch[0].replace(/,/g, ''));
          if (!isNaN(totalFare) && totalFare >= DATA.fareLimit) {
            emit('attention', 'Fare limit exceeded — verify payment');
            emitDiag('PAYMENT', 'PASS', 'Fare limit check halted payment');
            halt('Fare limit Rs.' + DATA.fareLimit + ' exceeded (Rs.' + Math.round(totalFare) + ' total) — verify manually');
            return true;
          }
        }
      }
    }

    var resolved = resolvePaymentChoice();
    // QR chain Phase A owns the BHIM/ UPI/ USSD row (clicked this session).
    // The saved non-QR method (e.g. IRCTC_IPAY when QR came from
    // upiMode="Pay using QR" or the QR pill) must never win here: the
    // candidates loop below would re-click the iPay category radio — or
    // match it through the payload-label fallback needle — STEALING the
    // selection back from BHIM, then fail iPay sub-verification
    // ("Payment sub-option not selected"). Hand the page to the QR gate
    // with NO legacy candidates: the SCAN_AND_PAY attempt machine
    // re-resolves tiles needles-first (BHIM -> iPay -> Bharat QR) and only
    // clicks a tile that is not already active.
    var qrChainOwnsBhim = DATA.qrPayment === true && S.qrBhimRowClicked === true;
    if (qrChainOwnsBhim && resolved.choice !== 'UPI_VPA' && resolved.choice !== 'SCAN_AND_PAY') {
      resolved = {
        'candidates': [],
        'choice': 'SCAN_AND_PAY',
        'raw': 'SCAN_AND_PAY',
        'def': PAYMENT_CHOICES['SCAN_AND_PAY']
      };
    }
    var choice = resolved.choice;
    var def = resolved.def;
    var rawChoice = resolved.raw;

    if (!S.paymentPageSeenMs) S.paymentPageSeenMs = Date.now();
    var delaySec = parsePaymentDelaySec(DATA.delaySec);
    if (delaySec > 0 && Date.now() - S.paymentPageSeenMs < delaySec * 1000) {
      if (!S.paymentDelayDiag) {
        S.paymentDelayDiag = true;
        emitDiag('PAYMENT', 'PASS', 'Payment delay ' + delaySec + 's before selecting method');
      }
      return true;
    }

    setStage('PAYMENT_SELECTION', 'Selecting payment method: ' + (DATA.paymentMethodLabel || DATA.paymentMethod || def.label));

    var catEl = null;
    var candidates = resolved.candidates || [];
    for (var pc = 0; pc < candidates.length; pc++) {
      var cand = candidates[pc];
      var candTile = findPaymentCategoryTile(cand.choice, cand.def, cand.raw);
      if (candTile) {
        choice = cand.choice;
        def = cand.def;
        rawChoice = cand.raw;
        catEl = candTile;
        break;
      }
    }
    if (!catEl) {
      // QR chain Phase A already owns the category row: a missing tile here
      // is expected (the attempt machine uses BHIM -> iPay, never the
      // Bharat-QR tile) — don't pollute the report with a misleading
      // missing-selector FAIL while the chain is progressing.
      if (!qrChainOwnsBhim) {
        reportMissingSelector('PAYMENT', '.bank-type (' + (def.label || choice) + ')');
      }
    } else {
      if (!S.paymentCatClicked && !isPaymentTileActive(catEl)) {
        clickEl(catEl);
        S.paymentCatClicked = true;
        S.paymentCatLabel = def.label;
        await sleep(300);
        if (S.gen !== MY_GEN) return true;
        emitDiag('PAYMENT', 'PASS', 'Payment category selected: ' + def.label);
      } else if (!S.paymentCatClicked) {
        S.paymentCatClicked = true;
        S.paymentCatLabel = def.label;
      }
    }

    // If IRCTC requires clicking a NEXT button on category view before showing bank tiles (once per Retry cycle)
    if (catEl && !S.paymentNextClicked) {
      S.paymentNextClicked = true;
      var nextBtns = document.querySelectorAll('button.mob-bot-btn.search_btn, button.btn.btn-primary');
      for (var n = 0; n < nextBtns.length; n++) {
        var nt = upper(nextBtns[n].innerText || nextBtns[n].textContent);
        if (nt === 'NEXT' && isVisible(nextBtns[n])) {
          clickEl(nextBtns[n]);
          await sleep(300);
          if (S.gen !== MY_GEN) return true;
          break;
        }
      }
    }

    var subRequired = false;
    var subVerified = true;

    if (choice === 'IRCTC_IPAY') {
      // iPay sub-options (mode/method/app/VPA + inline card fields) mirror
      // the UPI_VPA handling below; previously iPay fell through with no
      // sub-choice verification and Pay & Book clicked unverified.
      var ipayMode = upper(DATA.upiMode);
      if (DATA.qrPayment === true || ipayMode.indexOf('QR') !== -1) {
        // QR gate: do NOT halt here (no QR exists yet). Select the inner
        // iPay sub-row first (else Continue pops "Please select payment
        // type."), then fall through to Pay & Book so IRCTC opens the
        // iPay gateway, where handleQrGateway shows the QR code.
        var ipayInnerOk = await ensureInnerSubSelected(catEl,
          ['SCAN & PAY', 'UPI QR', 'QR', 'UPI', 'BHIM', 'CREDIT CARD', 'DEBIT CARD']);
        if (S.gen !== MY_GEN) return true;
        subRequired = ipayInnerOk === false;
        subVerified = ipayInnerOk !== false;
        emitDiag('PAYMENT', 'PASS', 'iPay QR mode — opening gateway via Pay & Book to show QR code');
      } else if (ipayMode.indexOf('UPI ID') !== -1 || ipayMode.indexOf('VPA') !== -1) {
        var ipayVpaTile = findPaymentOptionByText(['VPA', 'UPI ID', 'UPI ID / VPA', 'BHIM VPA'], catEl);
        if (ipayVpaTile) {
          clickEl(ipayVpaTile);
          await sleep(250);
          if (S.gen !== MY_GEN) return true;
        }
        var ipayVpaFilled = setPaymentField('#vpaCheck,#upi,#upi-collect-input,input[name*="vpa"],input[formcontrolname*="vpa"]', DATA.vpa);
        if (ipayVpaFilled) {
          await qbTriggerVerifyAndPay(ipayVpaFilled);
          if (S.gen !== MY_GEN) return true;
        }
        if (!ipayVpaFilled && norm(DATA.vpa)) emitDiag('PAYMENT', 'PASS', 'iPay UPI ID / VPA input not present yet');
        subRequired = !!norm(DATA.vpa);
        subVerified = !!ipayVpaTile || ipayVpaFilled;
      } else {
        var ipayMethod = selectUpiMethodTile(catEl);
        if (!ipayMethod) emitDiag('PAYMENT', 'PASS', 'iPay UPI method tile not present yet: ' + (DATA.upiMethod || 'PhonePe UPI'));
        await sleep(250);
        if (S.gen !== MY_GEN) return true;
        var ipayAppOk = false;
        if (norm(DATA.upiApp)) {
          ipayAppOk = selectUpiAppTile();
          if (!ipayAppOk) emitDiag('PAYMENT', 'PASS', '.upi-app tile not present yet: ' + DATA.upiApp);
        }
        subRequired = !!norm(DATA.upiMethod) || !!norm(DATA.upiApp);
        subVerified = !!ipayMethod || ipayAppOk;
      }
      // Inline iPay card/static inputs rendered on IRCTC after the tile
      // click: fill only when present (same selectors as gateway fill).
      setPaymentField('#cardNoMasked,#card_no,#cardNum,#cardnumber,[testid="edt_card_number"],input[formcontrolname*="card"],input[name*="cardNo"],input[id*="cardNo"]', DATA.cardNumber);
      setPaymentField('#nameOnCard,#card_holder,#bname,#name,[testid="edt_name_on_card"],input[name*="nameOnCard"]', DATA.cardHolder || DATA.nameOnCard);
      setPaymentField('#month,#expMonthSelect,#expmonth,select[id*="expMonth"]', DATA.expMon);
      setPaymentField('#year,#expYearSelect,select[id*="expYear"]', DATA.expYr);
      setPaymentField('#cvv,#cvv_no,#cvm_masked,#cardSecurityCode,[testid="edt_cvv"],input[name*="cvv"]', DATA.cvv);
      setPaymentField('#staticPassword,input[name*="static"],input[formcontrolname*="static"]', DATA.staticPassword);
    } else if (choice === 'UPI_VPA') {
      var upiMode = upper(DATA.upiMode);
      if (DATA.qrPayment === true || upiMode.indexOf('QR') !== -1) {
        // QR gate (reference chain): select the inner configured UPI
        // method sub-row (PhonePe UPI default) first — else Continue pops
        // "Please select payment type." — then fall through to Pay & Book;
        // handleQrGateway takes over on the gateway.
        var upiQrNeedles = [];
        if (norm(DATA.upiMethod)) upiQrNeedles.push(upper(DATA.upiMethod));
        upiQrNeedles.push('PHONEPE UPI', 'PAYTM UPI', 'BHIM UPI', 'IRCTC IPAY UPI', 'UPI QR', 'QR', 'UPI');
        var upiInnerOk = await ensureInnerSubSelected(catEl, upiQrNeedles);
        if (S.gen !== MY_GEN) return true;
        subRequired = upiInnerOk === false;
        subVerified = upiInnerOk !== false;
        emitDiag('PAYMENT', 'PASS', 'UPI QR mode — opening gateway via Pay & Book to show QR code');
      } else if (upiMode.indexOf('UPI ID') !== -1 || upiMode.indexOf('VPA') !== -1) {
        var vpaTile = findPaymentOptionByText(['VPA', 'UPI ID', 'UPI ID / VPA', 'BHIM VPA'], catEl);
        if (vpaTile) {
          clickEl(vpaTile);
          await sleep(250);
          if (S.gen !== MY_GEN) return true;
        }
        var vpaFilled = setPaymentField('#vpaCheck,#upi,#upi-collect-input,input[name*="vpa"],input[formcontrolname*="vpa"]', DATA.vpa);
        if (vpaFilled) {
          await qbTriggerVerifyAndPay(vpaFilled);
          if (S.gen !== MY_GEN) return true;
        }
        if (!vpaFilled && norm(DATA.vpa)) emitDiag('PAYMENT', 'PASS', 'UPI ID / VPA input not present yet');
        subRequired = !!norm(DATA.vpa);
        subVerified = !!vpaTile || vpaFilled;
      } else {
        var pickedMethod = selectUpiMethodTile(catEl);
        if (!pickedMethod) emitDiag('PAYMENT', 'PASS', 'UPI method tile not present yet: ' + (DATA.upiMethod || 'PhonePe UPI'));
        await sleep(250);
        if (S.gen !== MY_GEN) return true;
        var upiAppOk = false;
        if (norm(DATA.upiApp)) {
          upiAppOk = selectUpiAppTile();
          if (!upiAppOk) emitDiag('PAYMENT', 'PASS', '.upi-app tile not present yet: ' + DATA.upiApp);
        }
        subRequired = !!norm(DATA.upiMethod) || !!norm(DATA.upiApp);
        subVerified = !!pickedMethod || upiAppOk;
      }
    } else if (choice === 'NETBANKING') {
      var bankChoiceText = upper(DATA.bankChoice);
      var bankWord = bankChoiceText.split(' ')[0];
      if (bankChoiceText) {
        var bankTile = findPaymentOptionByText([bankChoiceText, bankWord], catEl);
        subRequired = true;
        subVerified = !!bankTile;
        if (bankTile) {
          clickEl(bankTile);
          await sleep(250);
          if (S.gen !== MY_GEN) return true;
        } else {
          emitDiag('PAYMENT', 'PASS', 'Bank tile not present yet: ' + DATA.bankChoice);
        }
      }
      if (upper(DATA.bankingType).indexOf('CORPORATE') !== -1 && norm(DATA.corporateId)) {
        setPaymentField('input[formcontrolname*="corporate"],input[name*="corporate"],#corporateId,input[id*="corporate"]', DATA.corporateId);
      }
      setPaymentField('input[name*="user"],input[id*="user"],input[formcontrolname*="user"]', DATA.netBankingUser);
      setPaymentField('input[type="password"][name*="pass"],input[formcontrolname*="pass"]', DATA.netBankingPass);
    } else if (choice === 'CASH_CARD') {
      var walletText = upper(DATA.eWallet);
      if (walletText) {
        var walletTile = findPaymentOptionByText([walletText, walletText.split(' ')[0]], catEl);
        subRequired = true;
        subVerified = !!walletTile;
        if (walletTile) {
          clickEl(walletTile);
          await sleep(250);
          if (S.gen !== MY_GEN) return true;
        }
      }
      setPaymentField('input[name*="user"],input[id*="user"],input[formcontrolname*="user"]', DATA.walletUser);
      setPaymentField('input[type="password"]', DATA.walletPass);
    } else if (choice === 'E_WALLET') {
      var ewTile = findPaymentOptionByText(['IRCTC EWALLET', 'E-WALLET'], catEl);
      if (ewTile) {
        clickEl(ewTile);
        await sleep(250);
        if (S.gen !== MY_GEN) return true;
      }
      setPaymentField('input[name*="mobile"],input[inputmode="tel"],input[type="tel"]', DATA.walletUser);
      var ewStaticOk = setPaymentField('#staticPassword,input[name*="static"],input[formcontrolname*="static"]', DATA.staticPassword);
      subRequired = !!ewTile || !!norm(DATA.staticPassword);
      subVerified = !!ewTile || ewStaticOk;
      if (DATA.walletAutoConfirm === true) {
        var ewConfirmBtn = document.querySelector('.ewallet-action-button--primary');
        if (ewConfirmBtn && isVisible(ewConfirmBtn) && !ewConfirmBtn.disabled) {
          // Dry-run gate (same rule as Pay & Book below): only halt-success
          // when the sub-choice was verified; otherwise fall through to the
          // existing sub-choice gate further down.
          if (qbIsDryRun() && (!subRequired || subVerified)) {
            setStage('PAYMENT_SELECTION', 'DRY-RUN COMPLETE • Reached Payment Gate');
            qbDryRunHalt('Dry-run: reached Pay & Book — payment NOT triggered');
            return true;
          }
          if (!qbIsDryRun()) {
            S.paymentMethodClicked = true;
            S.paymentWaitStartMs = Date.now();
            clickEl(ewConfirmBtn);
            emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: IRCTC eWallet confirm clicked');
            return true;
          }
          // Dry-run with an unverified sub-choice: never click; the existing
          // sub-choice gate below produces the usual attention/FAIL behavior.
        }
      }
    } else if (choice === 'DEBIT_CARD' || choice === 'CREDIT_CARD' || choice === 'MULTIPLE_GATEWAY') {
      var gatewayText = norm(DATA.cardGateway || DATA.cardSegment);
      if (gatewayText) {
        var gwTile = findPaymentOptionByText([gatewayText, gatewayText.split(' ')[0]], catEl);
        var genericGw = ['CREDIT CARD', 'DEBIT CARD', 'CARD', 'CREDIT', 'DEBIT'].indexOf(upper(gatewayText)) !== -1;
        subRequired = !genericGw;
        subVerified = !!gwTile || genericGw || !!(catEl && upper(catEl.innerText || catEl.textContent || '').indexOf(upper(gatewayText)) !== -1);
        if (gwTile) {
          clickEl(gwTile);
          await sleep(250);
          if (S.gen !== MY_GEN) return true;
        }
      } else if (choice === 'MULTIPLE_GATEWAY') {
        // UPI_VPA -> Multiple fallback (above): select the saved UPI
        // method/app gateway tile, falling back to Paytm as in the reference.
        var gwTile2 = null;
        var gwNeedleGroups = [];
        if (norm(DATA.upiMethod)) gwNeedleGroups.push([norm(DATA.upiMethod), upper(DATA.upiMethod).split(' ')[0]]);
        if (norm(DATA.upiApp)) gwNeedleGroups.push([norm(DATA.upiApp)]);
        gwNeedleGroups.push(['PAYTM']);
        for (var ng = 0; ng < gwNeedleGroups.length && !gwTile2; ng++) {
          gwTile2 = findPaymentOptionByText(gwNeedleGroups[ng], catEl);
        }
        subRequired = !!norm(DATA.upiMethod) || !!norm(DATA.upiApp);
        subVerified = !!gwTile2;
        if (gwTile2) {
          clickEl(gwTile2);
          await sleep(250);
          if (S.gen !== MY_GEN) return true;
        }
      }
      // Saved bank (CREDIT/MULTIPLE editors): click its tile when the
      // gateway page lists banks; absence is non-fatal (gateway governs).
      if (norm(DATA.bankChoice)) {
        var bankTile2 = findPaymentOptionByText(
          [upper(DATA.bankChoice), upper(DATA.bankChoice).split(' ')[0]], catEl);
        if (bankTile2) {
          clickEl(bankTile2);
          await sleep(250);
          if (S.gen !== MY_GEN) return true;
        } else {
          emitDiag('PAYMENT', 'PASS', 'Bank tile not present yet: ' + DATA.bankChoice);
        }
      }
      // Inline card fields rendered on IRCTC after the gateway tile click:
      // fill only when present (same selectors as the gateway fill).
      setPaymentField('#cardNoMasked,#card_no,#cardNum,#cardnumber,[testid="edt_card_number"],input[formcontrolname*="card"],input[name*="cardNo"],input[id*="cardNo"]', DATA.cardNumber);
      setPaymentField('#nameOnCard,#card_holder,#bname,#name,[testid="edt_name_on_card"],input[name*="nameOnCard"]', DATA.cardHolder || DATA.nameOnCard);
      setPaymentField('#month,#expMonthSelect,#expmonth,select[id*="expMonth"]', DATA.expMon);
      setPaymentField('#year,#expYearSelect,select[id*="expYear"]', DATA.expYr);
      setPaymentField('#cvv,#cvv_no,#cvm_masked,#cardSecurityCode,[testid="edt_cvv"],input[name*="cvv"]', DATA.cvv);
      setPaymentField('input[type="password"][name*="pin"],#cardPin', DATA.cardPin);
      setPaymentField('#staticPassword,input[name*="static"],input[formcontrolname*="static"]', DATA.staticPassword);
      setPaymentField('#vpaCheck,#upi,#upi-collect-input,input[name*="vpa"],input[formcontrolname*="vpa"]', DATA.vpa);
    } else if (choice === 'COD') {
      // Pay-On-Delivery / pay-later providers (ePayLater, Paytm Postpaid,
      // bank POD): click the inner provider sub-row when present, then
      // Continue to the provider page (fields auto-filled there). The
      // form's saved POD provider (DATA.bankChoice) is tried first.
      var podNeedles = [];
      if (norm(DATA.bankChoice)) podNeedles.push(upper(DATA.bankChoice));
      podNeedles.push('EPAYLATER', 'PAYTM POSTPAID', 'POSTPAID', 'PAY LATER', 'PAY ON DELIVERY', 'HDFC', 'SBI', 'ICICI');
      var podOk = await ensureInnerSubSelected(catEl, podNeedles);
      if (S.gen !== MY_GEN) return true;
      subRequired = podOk === false;
      subVerified = podOk !== false;
      emitDiag('PAYMENT', 'PASS', 'POD provider ' + (podOk === null ? 'tile selected (no inner rows)' : 'sub-row selected') + ' — opening via Continue');
    } else if (choice === 'SCAN_AND_PAY') {
      // QR gate, attempt machine (never manual-halt, never scroll-loop):
      // reference chain (base.apk): passenger-page BHIM/UPI radio ->
      // Payment Methods BHIM/UPI/USSD -> inner configured UPI method
      // (PhonePe UPI default) -> Continue -> PhonePe gateway QR.
      // Attempt 0 = BHIM/UPI (iPay only when no BHIM tile exists);
      // attempt 1 = IRCTC iPay (only when attempt 0 used BHIM); attempt
      // 2+ = the Bharat QR tile itself. Multiple→PayU is NEVER used for
      // QR (its checkout has no UPI QR). Each attempt clicks category +
      // inner sub-row exactly once, then falls through to Continue; a
      // "Please select payment type." toast (or a silent bounce back)
      // advances the machine.
      subRequired = false;
      subVerified = true;
      var qrAttempt = S.qrGateAttempt || 0;
      var qrGateTile = null;
      var qrGateName = '';
      if (qrAttempt <= 0) {
        var bhimTile0 = findPaymentCategoryTile('UPI_VPA', PAYMENT_CHOICES['UPI_VPA'], 'BHIM_UPI');
        if (bhimTile0) { qrGateTile = bhimTile0; qrGateName = 'BHIM/UPI/USSD'; }
        if (!qrGateTile) {
          // No BHIM tile: strict Multiple Payment Service tile FIRST
          // (same search as the attempt-2 block), iPay tile only if absent.
          var multCands0 = document.querySelectorAll('#pay-type .bank-type, .bank-type, #pay-type > div, app-payment-options li, .pm-method-head, .pm-method');
          for (var mc0 = 0; mc0 < multCands0.length; mc0++) {
            var mcEl0 = multCands0[mc0];
            if (!mcEl0 || !isVisible(mcEl0)) continue;
            var mcT0 = upper(mcEl0.innerText || mcEl0.textContent || '');
            if (mcT0 && mcT0.length <= 80 && mcT0.indexOf('MULTIPLE PAYMENT SERVICE') !== -1) {
              qrGateTile = mcEl0;
              qrGateName = 'Multiple/PhonePe';
              break;
            }
          }
        }
        if (!qrGateTile) {
          var ipayTile0 = findPaymentCategoryTile('IRCTC_IPAY', PAYMENT_CHOICES['IRCTC_IPAY'], 'IRCTC_IPAY');
          if (ipayTile0) { qrGateTile = ipayTile0; qrGateName = 'IRCTC iPay'; }
        }
      }
      if (!qrGateTile && qrAttempt === 1) {
        // Attempt 1: IRCTC iPay (only reachable when attempt 0 used BHIM,
        // since attempt 0 already falls back to iPay when BHIM is absent).
        var ipayTile1 = findPaymentCategoryTile('IRCTC_IPAY', PAYMENT_CHOICES['IRCTC_IPAY'], 'IRCTC_IPAY');
        if (ipayTile1) { qrGateTile = ipayTile1; qrGateName = 'IRCTC iPay'; }
      }
      if (!qrGateTile && qrAttempt === 2) {
        // Attempt 2: Multiple Payment Service -> PhonePe UPI inner row
        // (reference fallback "Switched to Multiple PhonePe"). Strict
        // text search (no payload-label fallback, which would match
        // the saved iPay tile). PayU is NEVER used for QR.
        var multCands = document.querySelectorAll('#pay-type .bank-type, .bank-type, #pay-type > div, app-payment-options li, .pm-method-head, .pm-method');
        for (var mc = 0; mc < multCands.length; mc++) {
          var mcEl = multCands[mc];
          if (!mcEl || !isVisible(mcEl)) continue;
          var mcT = upper(mcEl.innerText || mcEl.textContent || '');
          if (mcT && mcT.length <= 80 && mcT.indexOf('MULTIPLE PAYMENT SERVICE') !== -1) {
            qrGateTile = mcEl;
            qrGateName = 'Multiple/PhonePe';
            break;
          }
        }
      }
      if (qrGateTile) {
        if (S.qrGateAttemptClickedFor !== qrAttempt) {
          S.qrGateAttemptClickedFor = qrAttempt;
          S.qrGateClicked = true;
          S.qrInnerWaitTicks = 0;
          if (!isPaymentTileActive(qrGateTile)) {
            clickCategoryTile(qrGateTile);
            await sleep(300);
            if (S.gen !== MY_GEN) return true;
          }
          emitDiag('PAYMENT', 'PASS', 'QR gate attempt ' + qrAttempt + ': ' + qrGateName + ' selected — opening gateway QR');
        }
        // Inner sub-row click (exactly once per attempt via latch inside
        // ensureInnerSubSelected). Unverifiable active-state must NOT
        // block Continue here: IRCTC's own validation is the ground
        // truth, and a toast advances the attempt machine above.
        var innerNeedles;
        if (qrGateName === 'BHIM/UPI/USSD') {
          // Reference chain: configured UPI method sub-row (PhonePe UPI
          // default, else Paytm UPI / BHIM UPI / IRCTC iPay UPI).
          innerNeedles = [];
          if (norm(DATA.upiMethod)) innerNeedles.push(upper(DATA.upiMethod));
          innerNeedles.push('PHONEPE UPI', 'PAYTM UPI', 'BHIM UPI', 'IRCTC IPAY UPI', 'UPI QR', 'QR', 'UPI');
        } else if (qrGateName === 'Multiple/PhonePe') {
          innerNeedles = ['PHONEPE UPI', 'PHONEPE', 'PAYTM UPI', 'UPI'];
        } else {
          innerNeedles = ['SCAN & PAY', 'UPI QR', 'QR', 'UPI', 'BHIM'];
        }
        var phonePeInner = null;
        var qrInnerOk;
        if (qrGateName === 'BHIM/UPI/USSD' || qrGateName === 'Multiple/PhonePe') {
          // PhonePe inner provider row first (strict PHONEPE-only rule):
          // its label may omit "UPI" ("PhonePe PG CHARGES..."), which
          // the generic needle list misses in favour of Paytm.
          if (!S.qrInnerDumpSent) {
            S.qrInnerDumpSent = true;
            var dumpTexts = [];
            try {
              var dumpEls = document.querySelectorAll('li, label, div, span, p-radiobutton, [role="radio"]');
              for (var dI = 0; dI < dumpEls.length && dumpTexts.length < 30; dI++) {
                var dEl = dumpEls[dI];
                if (!dEl) continue;
                var dT = upper(dEl.innerText || dEl.textContent || '').replace(/\s+/g, ' ').trim();
                if (!dT || dT.length > 90) continue;
                if (dT.indexOf('UPI') === -1 && dT.indexOf('PHONEPE') === -1 && dT.indexOf('PAYTM') === -1 && dT.indexOf('PAYU') === -1 && dT.indexOf('CHARGE') === -1) continue;
                var dVis = false;
                try { dVis = isVisible(dEl); } catch (eDV) {}
                dumpTexts.push(dT.slice(0, 48) + (dVis ? ':V' : ':H'));
              }
            } catch (eDump) {}
            emitDiag('PAYMENT', 'PASS', 'BHIM inner DOM dump: ' + dumpTexts.join(' | '));
          }
          phonePeInner = findPhonePeInnerRow(qrGateTile);
          if (phonePeInner) {
            var pk = 'PHONEPE-INNER|' + upper(phonePeInner.innerText || phonePeInner.textContent || '').slice(0, 40);
            if (S.innerClickKey !== pk) {
              S.innerClickKey = pk;
              scrollElCenter(phonePeInner);
              clickEl(phonePeInner);
              await sleep(300);
              if (S.gen !== MY_GEN) return true;
              emitDiag('PAYMENT', 'PASS', 'Inner sub-option clicked (PhonePe row): ' + upper(phonePeInner.innerText || phonePeInner.textContent || '').slice(0, 40));
            }
            qrInnerOk = true;
          }
        }
        if (!phonePeInner) {
          if (qrGateName === 'BHIM/UPI/USSD') {
            // No PhonePe inner row under BHIM (live rows: Paytm UPI /
            // Amazon Pay only — DOM dump 2026-12-14). Clicking the
            // Paytm row routes to the QR-less Paytm gateway, whose
            // back-navigation loses the payment context. Advance to
            // the Multiple/PhonePe gate instead, staying on Payment Methods.
            var paytmInner = findInnerSubOption(qrGateTile, ['PAYTM UPI']);
            if (paytmInner) {
              emitDiag('PAYMENT', 'PASS', 'BHIM inner rows have no PhonePe row — advancing QR gate to Multiple/PhonePe (Paytm row skipped)');
              S.qrGateAttempt = 2;
              S.qrGateAttemptClickedFor = -1;
              S.qrGateClicked = false;
              S.qrInnerWaitTicks = 0;
              S.innerClickKey = null;
              await sleep(400);
              if (S.gen !== MY_GEN) return true;
              return true;
            }
          }
          if (qrGateName === 'Multiple/PhonePe') {
            // No PhonePe row under Multiple either: never fall back
            // to Paytm/PayU for QR. Restart the attempt machine
            // (bounded cycles), then a truthful manual halt.
            S.qrGateCycles = (S.qrGateCycles || 0) + 1;
            if (S.qrGateCycles >= 3) {
              emitDiag('PAYMENT', 'PASS', 'QR gate cycles exhausted — PhonePe row never appeared under Multiple');
              halt('PhonePe provider row not found — select PhonePe manually on Payment Methods');
              return true;
            }
            emitDiag('PAYMENT', 'PASS', 'No PhonePe row under Multiple — restarting QR gate (cycle ' + S.qrGateCycles + ')');
            S.qrGateAttempt = 0;
            S.qrGateAttemptClickedFor = -1;
            S.qrGateClicked = false;
            S.qrBhimRowClicked = false;
            S.qrProviderClicked = false;
            S.qrProviderPayClicked = false;
            S.qrProviderSelectRetries = 0;
            S.qrProviderUnverifiedSent = false;
            S.qrInnerWaitTicks = 0;
            S.innerClickKey = null;
            S.paymentCatClicked = false;
            S.paymentNextClicked = false;
            S.paymentMethodClicked = false;
            S.payTypeToastRetries = 0;
            await sleep(400);
            if (S.gen !== MY_GEN) return true;
            return true;
          }
          qrInnerOk = await ensureInnerSubSelected(qrGateTile, innerNeedles);
        }
        if (S.gen !== MY_GEN) return true;
        if (qrInnerOk === null) {
          // Inner method rows not rendered yet: wait quietly a bounded
          // number of ticks instead of clicking Continue into IRCTC's
          // "Please select payment type." toast. If the provider list
          // is already up, Phase B owns it next tick.
          S.qrInnerWaitTicks = (S.qrInnerWaitTicks || 0) + 1;
          if (S.qrInnerWaitTicks <= 6 && !findQrProviderRow()) {
            subRequired = true;
            subVerified = false;
          }
        } else {
          S.qrInnerWaitTicks = 0;
        }
      } else if (!catEl) {
        // No QR gate tile matched (attempts exhausted, or the provider
        // list replaced the categories). NEVER loop here quietly:
        // 1) provider list present -> Phase B selects PhonePe (never
        //    Paytm/PayU), verifies it, and clicks Pay & Book this tick;
        // 2) otherwise restart the attempt machine from BHIM — bounded
        //    cycles, then a truthful manual halt (never a false claim
        //    that a QR is on screen).
        var provRow2 = findQrProviderRow();
        if (provRow2) {
          S.qrProviderClicked = false;
          S.qrProviderPayClicked = false;
          S.qrProviderSelectRetries = 0;
          S.qrProviderUnverifiedSent = false;
          await handleQrBhimChain();
          if (S.gen !== MY_GEN) return true;
          return true;
        }
        S.qrGateCycles = (S.qrGateCycles || 0) + 1;
        if (S.qrGateCycles >= 3) {
          emitDiag('PAYMENT', 'PASS', 'QR gate cycles exhausted — PhonePe provider row never appeared');
          halt('PhonePe provider row not found — select BHIM/ UPI/ USSD then PhonePe manually');
          return true;
        }
        emitDiag('PAYMENT', 'PASS', 'QR gate exhausted — restarting from BHIM (cycle ' + S.qrGateCycles + ')');
        S.qrGateAttempt = 0;
        S.qrGateAttemptClickedFor = -1;
        S.qrGateClicked = false;
        S.qrBhimRowClicked = false;
        S.qrProviderClicked = false;
        S.qrProviderPayClicked = false;
        S.qrProviderSelectRetries = 0;
        S.qrProviderUnverifiedSent = false;
        S.qrInnerWaitTicks = 0;
        S.innerClickKey = null;
        S.paymentCatClicked = false;
        S.paymentNextClicked = false;
        S.paymentMethodClicked = false;
        S.payTypeToastRetries = 0;
        await sleep(400);
        if (S.gen !== MY_GEN) return true;
        return true;
      } else {
        emitDiag('PAYMENT', 'PASS', 'QR gate: Bharat QR tile selected — opening gateway via Continue');
      }
      if (qbIsDryRun() && subVerified) {
        setStage('PAYMENT_SELECTION', '6/6 Dry-Run: Ready to open IRCTC iPay QR Gate');
        qbDryRunHalt('Dry-Run: Ready to open IRCTC iPay QR Gate');
        return true;
      }
    }

    if (subRequired && !subVerified) {
      // QR gate never halts/manual-alarms here: it waits quietly for a
      // QR-capable tile (attempts advance via Continue/toast handling).
      if (choice !== 'SCAN_AND_PAY' && !S.paymentSubChoiceAttentionSent) {
        S.paymentSubChoiceAttentionSent = true;
        emit('attention', 'Select the payment sub-option manually for ' + choice);
        emitDiag('PAYMENT', 'FAIL', 'Payment sub-option not selected for ' + choice);
      }
      if (!document.querySelector('button.mob-bot-btn.search_btn, button.btn.btn-primary, button[type="submit"]')) {
        reportMissingSelector('PAYMENT', 'Pay & Book button');
      }
      return true;
    }

    var payBtns = document.querySelectorAll('button.mob-bot-btn.search_btn, button.btn.btn-primary, button[type="submit"]');
    var foundPayBtn = false;
    for (var k = 0; k < payBtns.length; k++) {
      var pt = upper(payBtns[k].innerText || payBtns[k].textContent);
      if (pt.indexOf('PAY & BOOK') !== -1 || pt.indexOf('MAKE PAYMENT') !== -1 || pt.indexOf('CONTINUE') !== -1 ||
          (choice === 'E_WALLET' && DATA.walletAutoConfirm === true && pt.indexOf('CONFIRM') !== -1)) {
        foundPayBtn = true;
        if (isVisible(payBtns[k]) && !payBtns[k].disabled) {
          // Dry-run gate: reaching this point means the sub-choice gate above
          // passed (verified, or none required). Halt-success WITHOUT clicking
          // and WITHOUT latching paymentMethodClicked (a later Step Retry must
          // be able to re-run this gate, still in dry-run).
          if (qbIsDryRun()) {
            setStage('PAYMENT_SELECTION', 'DRY-RUN COMPLETE • Reached Payment Gate');
            qbDryRunHalt('Dry-run: reached Pay & Book — payment NOT triggered');
            return true;
          }
          S.paymentMethodClicked = true;
          S.paymentWaitStartMs = Date.now();
          if (!S.paymentAttentionSent) {
            S.paymentAttentionSent = true;
            if (choice === 'NETBANKING') {
              emit('attention', 'Complete bank login / OTP for ' + (DATA.bankChoice || 'your bank'));
            } else if (choice === 'CASH_CARD') {
              emit('attention', 'Complete wallet OTP for ' + (DATA.eWallet || 'your wallet'));
            } else if (choice === 'E_WALLET') {
              emit('attention', 'Complete IRCTC eWallet confirmation / OTP');
            } else if (isQrGateActive()) {
              emit('attention', 'Opening IRCTC iPay QR gate — scan the QR code');
            } else {
              emit('attention', 'Complete payment OTP / PIN');
            }
          }
          clickEl(payBtns[k]);
          emitDiag('PAYMENT', 'PASS', 'PAYMENT PASS: ' + describePaymentFieldSet(choice) + ' — clicked Pay & Book');
          return true;
        }
      }
    }
    if (!foundPayBtn) {
      reportMissingSelector('PAYMENT', 'Pay & Book button');
    }
    return true;
  }

  // Client-IP / 503 fixer detection: IRCTC "Unable to Process Request"
  // modals carrying a Client IP (or bare 503/510 codes) mean this exit IP
  // is flagged or colliding across slots. Surface once per distinct key
  // and halt blind retries (VM pauses automation on the event).
  function detectClientIpIssue(bodyTxt) {
    try {
      var hasUnable = bodyTxt.indexOf('UNABLE TO PROCESS') !== -1;
      var hasClientIp = bodyTxt.indexOf('CLIENT IP') !== -1;
      var has510 = bodyTxt.indexOf('(510)') !== -1;
      var has503 = bodyTxt.indexOf('(503)') !== -1;
      if (!hasUnable && !hasClientIp && !has503 && !has510) return false;
      var m = bodyTxt.match(/CLIENT IP[^0-9]{0,24}([0-9]{1,3}(?:\.[0-9]{1,3}){3})/);
      var ip = m ? m[1] : '';
      var code = has510 ? '510' : (has503 ? '503' : '');
      var key = ip || code || 'unable';
      if (S.ipIssueKey !== key) {
        S.ipIssueKey = key;
        emit('ip_issue', JSON.stringify({
          ip: ip, code: code, unable: hasUnable, url: getCurrentHref()
        }));
        emitDiag('PAYMENT', 'PASS', 'Client IP issue detected: ' + (ip || code || 'unable'));
        halt('IRCTC Client IP issue' + (ip ? ' ' + ip : '') + ' — fix the exit IP before retrying');
      }
      return true;
    } catch (e) { return false; }
  }

  // Transient IRCTC high-load toast ("We are experiencing High Load -
  // Please retry"): emit once per toast appearance (key cleared when the
  // toast disappears, so a persistent toast never re-emits). Non-blocking:
  // does NOT halt the tick loop — the VM grants at most ONE keep-session
  // retry after a jittered backoff, then pauses for the user (see
  // SlotNetworkOrchestrator.shouldAutoRetryHighLoad). The Client-IP/503
  // flagged-IP modal above stays fully user-directed.
  function detectHighLoadToast(bodyTxt) {
    try {
      if (bodyTxt.indexOf('HIGH LOAD') !== -1) {
        var key = getCurrentHref();
        if (S.highLoadKey !== key) {
          S.highLoadKey = key;
          emit('high_load', JSON.stringify({ url: getCurrentHref() }));
          emitDiag('JOURNEY_SEARCH', 'PASS', 'IRCTC high-load toast detected');
        }
        return true;
      }
      S.highLoadKey = '';
      return false;
    } catch (e) { return false; }
  }

  // Stuck "Please Wait..." on the passenger page >15s: surface a targeted
  // Retry Continue instead of waiting for the generic 45s stall.
  function detectStuckPleaseWait(bodyTxt) {
    try {
      var href = getCurrentHref() || '';
      var onPsgn = href.indexOf('psgninput') !== -1;
      var hasWait = bodyTxt.indexOf('PLEASE WAIT') !== -1;
      var now = Date.now();
      if (onPsgn && hasWait) {
        if (!S.pleaseWaitSinceMs) S.pleaseWaitSinceMs = now;
        if (now - S.pleaseWaitSinceMs > 15000 && S.stuckSentFor !== S.pleaseWaitSinceMs) {
          S.stuckSentFor = S.pleaseWaitSinceMs;
          emit('stuck_spinner', JSON.stringify({ url: href }));
          emitDiag('PASSENGER_FILL', 'PASS', 'Please Wait stuck >15s on passenger page');
        }
      } else if (S.pleaseWaitSinceMs) {
        S.pleaseWaitSinceMs = 0;
        if (S.stuckSentFor) {
          S.stuckSentFor = 0;
          emit('stuck_clear', '');
        }
      }
    } catch (e) {}
  }

  // Session-expired auto-relogin: on train-list/psgninput/reviewBooking pages
  // an expiry banner means the IRCTC session is dead; on train-search the
  // same conclusion is drawn from a visible login/sign-in while mid-flow
  // flags are set. One-shot per episode (url + minute bucket) so the
  // redirect to train-search cannot loop.
  function detectSessionExpired() {
    try {
      var href = getCurrentHref() || '';
      var bodyTxt = upper(document.body ? (document.body.innerText || document.body.textContent || '') : '');
      var onFlowUrl = href.indexOf('train-list') !== -1 || href.indexOf('psgninput') !== -1 ||
        href.indexOf('reviewbooking') !== -1 || href.indexOf('review-booking') !== -1;
      var expiredText = bodyTxt.indexOf('SESSION EXPIRED') !== -1 ||
        bodyTxt.indexOf('PLEASE LOGIN AGAIN') !== -1 ||
        bodyTxt.indexOf('YOUR SESSION HAS TIMED OUT') !== -1;
      var detected = false;
      if (expiredText && onFlowUrl) detected = true;
      if (!detected && href.indexOf('train-search') !== -1 &&
          (S.trainSelected || S.bookClicked || S.paymentMethodClicked)) {
        var loggedOutSignal = false;
        try { loggedOutSignal = loginRegisterTargets().length > 0; } catch (e1) { loggedOutSignal = false; }
        if (!loggedOutSignal) {
          try { loggedOutSignal = !!findVisibleLoginTrigger(); } catch (e2) { loggedOutSignal = false; }
        }
        if (loggedOutSignal) detected = true;
      }
      if (!detected) return false;
      var minuteBucket = Math.floor(Date.now() / 60000);
      var key = href + '|' + minuteBucket;
      if (S.sessionExpiredKey === key) return true;
      S.sessionExpiredKey = key;
      try { emit('session_expired', JSON.stringify({ url: href })); } catch (e3) {}
      emitDiag('PASSENGER_FILL', 'PASS', 'Session expired — auto-relogin');
      emitDiag('PAYMENT', 'PASS', 'Session expired — auto-relogin');
      // Reset flags that would block the login/booking flow after the
      // redirect (mirrors the existing same-page re-login reset in
      // handleLogin plus the mid-flow latches checked above).
      S.signInClicked = false;
      S.captchaFocused = false;
      S.captchaAttentionSent = false;
      S.passengerCaptchaFocused = false;
      S.captchaSubmittedVal = '';
      S.lastLoginErrTxt = '';
      S.captchaLastValue = '';
      S.captchaStableSinceMs = 0;
      S.loginDialogWasAbsent = false;
      S.loginGiveUp = false;
      S.loginOpened = false;
      S.reviewCaptchaFocused = false;
      S.reviewCaptchaSubmittedVal = '';
      S.reviewCaptchaLastValue = '';
      S.reviewCaptchaStableSinceMs = 0;
      S.trainSelected = false;
      S.bookClicked = false;
      S.bookClickedAtMs = 0;
      S.searchClicked = false;
      S.passengerContinueClicked = false;
      S.reviewContinueClicked = false;
      S.paymentMethodClicked = false;
      S.qbCaptchaSig = '';
      try { resetBookNowLock(); } catch (e4) {}
      var target = (DATA && DATA.trainSearchUrl) || 'https://www.irctc.co.in/nget/train-search';
      try {
        if (window.location && typeof window.location.assign === 'function') {
          window.location.assign(target);
        } else if (window.location) {
          window.location.href = target;
        }
      } catch (e5) {
        try { window.location.href = target; } catch (e6) {}
      }
      return true;
    } catch (e) {
      return false;
    }
  }

  function trackStall() {
    var txt = upper(document.body ? (document.body.innerText || document.body.textContent) : '');
      detectClientIpIssue(txt);
      detectHighLoadToast(txt);
      detectStuckPleaseWait(txt);
    var stalledNow = isLoaderPresent() || txt.indexOf('PLEASE WAIT') !== -1;
    if (!stalledNow) {
      if (S.stallEmitted) {
        emit('stall_clear', '');
        log('IRCTC resumed - Step Retry cleared');
      }
      S.stallSinceMs = 0;
      S.stallEmitted = false;
      return;
    }
    if (!S.stallSinceMs) S.stallSinceMs = Date.now();
    if (!S.stallEmitted && Date.now() - S.stallSinceMs >= 45000) {
      S.stallEmitted = true;
      emit('stall', S.lastStage || 'IRCTC');
      log('IRCTC appears stalled - Step Retry available');
    }
  }

  window.__qbStepRetry = function() {
    S.passengerContinueClicked = false;
    S.searchClicked = false;
    S.trainSelected = false;
    S.bookClicked = false;
    S.bookClickedAtMs = 0;
    S.bookNowCooldownUntilMs = 0;
    S.bookNowAcceptClicked = false;
    S.confirmDialogSeen = false;
    S.confirmDialogHandledAtMs = 0;
    S.reviewContinueClicked = false;
    S.payModeRetryAtMs = 0;
    S.payModeAttempts = 0;
    S.paymentAttentionSent = false;
    // paymentMethodClicked intentionally preserved: a retry/resume must never re-submit a payment.
    S.paymentPageSeenMs = 0;
    S.paymentDelayDiag = false;
    S.paymentCatClicked = false;
    S.paymentCatLabel = '';
    S.paymentNextClicked = false;
    S.paymentWaitStartMs = 0;
    S.gatewayFilled = false;
    S.gatewayExpandedOnce = false;
    // gatewaySubmitted intentionally preserved (see paymentMethodClicked).
    S.gatewayAttentionSent = false;
    S.gatewayIncompleteAttentionSent = false;
    S.gatewayDomAttentionSent = false;
    S.paymentSubChoiceAttentionSent = false;
    S.gatewayUpiAppClicked = false;
    S.gatewayDiagSent = false;
    S.mobikwikLoginClicked = false;
    S.amazonEmailFilled = false;
    S.amazonPasswordFilled = false;
    S.amazonPayClicked = false;
    S.walletGatewayAttentionSent = false;
    if (S.paymentOutcomeKind !== 'BOOKED') S.paymentOutcomeKind = '';
    S.paytmUpiOptionClicked = false;
    S.paytmUpiAppClicked = false;
    S.paytmUpiIdOptionClicked = false;
    S.paytmUpiIdRadioClicked = false;
    S.paytmUpiIdRadio = null;
    S.phonepeAppClicked = false;
    S.phonepeCollectFilled = false;
    S.phonepeVerifyClicked = false;
    S.phonepeProceedClicked = false;
    S.signInClicked = false;
    S.captchaFocused = false;
    S.captchaAttentionSent = false;
    S.loginDialogWasAbsent = false;
    S.captchaSubmittedVal = '';
    S.reviewCaptchaSubmittedVal = '';
    S.reviewCaptchaLastValue = '';
    S.reviewCaptchaStableSinceMs = 0;
    // Re-arm captcha/fallback emission so a retry re-sends both. DATA.dryRun is
    // intentionally NOT touched here: a Step Retry in dry-run must stay dry-run.
    S.qbCaptchaSig = '';
    S.qbFallbackIdx = 0;
    S.qbBackupOrder = null;
    S.qbFallbackEmittedKey = '';
    S.qbTrainMissingSinceMs = 0;
    S.qbFareGuardKey = '';
    if (S.pleaseWaitSinceMs || S.stuckSentFor) {
      S.pleaseWaitSinceMs = 0;
      S.stuckSentFor = 0;
      try { emit('stuck_clear', ''); } catch (eStuckClear) {}
    }
    S.passengerCaptchaFocused = false;
    try { qbStopNotYetRetry(); } catch (eRetryStop) {}
    // window.__qbFareProceeded intentionally preserved across Step Retry: a
    // fare-proceed override (via __qbProceedFare) must not re-halt on the
    // same fare after a retry resets the flow latches above.
    S.infantAddClickedAtMs = 0;
    S.lastLoginErrTxt = '';
    S.retryAtMs = 0;
    S.stallSinceMs = 0;
    S.stallEmitted = false;
    S.halted = false;
    window.__qbPaused = false;
    log('Step retry requested');
    return true;
  };

  // --- IRCTC page header clock (server-time authority) ---
  var QB_DT_NAME_RE = /(\d{1,2})[- ]([A-Za-z]{3,9})[- ](\d{4})(?:[,\s]+\[?\s*|\[\s*)(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?\s*]?/;
  var QB_DT_NUM_RE = /(\d{1,2})[-/](\d{1,2})[-/](\d{4})(?:[,\s]+\[?\s*|\[\s*)(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?\s*]?/;
  var QB_DT_ISO_RE = /(\d{4})-(\d{1,2})-(\d{1,2})(?:[T,\s]+\[?\s*|\[\s*)(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?\s*]?/;
  var QB_TIME_RE = /\[?\s*(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?\s*]?/;
  function qbClockNodeText(node) {
    try {
      if (!node) return '';
      var t = '';
      try { t = node.textContent || ''; } catch (e0) { t = ''; }
      if (!t) { try { t = node.innerText || ''; } catch (e1) { t = ''; } }
      return t ? String(t) : '';
    } catch (e) { return ''; }
  }
  function qbExtractClockText(raw, allowTimeOnly) {
    try {
      var s = raw == null ? '' : String(raw);
      if (!s) return '';
      var m = s.match(QB_DT_NAME_RE) || s.match(QB_DT_NUM_RE) || s.match(QB_DT_ISO_RE);
      if (m) return m[0];
      if (allowTimeOnly) {
        var tm = s.match(QB_TIME_RE);
        if (tm) return tm[0];
      }
      return '';
    } catch (e) { return ''; }
  }
  function qbClockNodeAlive(node) {
    try {
      if (!node) return false;
      if (typeof node.isConnected === 'boolean') return node.isConnected;
      if (typeof document !== 'undefined' && document && typeof document.contains === 'function') {
        return !!document.contains(node);
      }
      return true;
    } catch (e) { return false; }
  }
  function qbDropClockCache() {
    try {
      if (S.irctcClockObserver != null && typeof S.irctcClockObserver.disconnect === 'function') {
        S.irctcClockObserver.disconnect();
      }
    } catch (eDisc) {}
    try { S.irctcClockObserver = null; } catch (e1) {}
    try { S.irctcClockEl = null; } catch (e2) {}
  }
  // Tick-edge observer: fires in the mutation microtask when the cached clock
  // element's displayed second changes, so the emit lands within ~50ms of the
  // tick instead of at the next periodic scan. Dedup: identical text within
  // 1000ms is not re-emitted (each new second is a new text, so ticks pass).
  function qbAttachClockObserver(el) {
    try {
      if (!el) return false;
      if (S.irctcClockEl === el && S.irctcClockObserver != null) return true;
      qbDropClockCache();
      S.irctcClockEl = el;
      if (typeof MutationObserver === 'undefined' || MutationObserver == null) return false;
      var obs = null;
      obs = new MutationObserver(function(muts) {
        try {
          if (S.gen !== MY_GEN) {
            try { if (obs != null) obs.disconnect(); } catch (eGenDisc) {}
            return;
          }
          var node = null;
          try { node = S.irctcClockEl; } catch (eNode) { node = null; }
          if (!node) return;
          var txt = qbExtractClockText(qbClockNodeText(node), true);
          if (!txt) return;
          var nowObs = Date.now();
          if (txt === S.irctcClockLastText && nowObs - (S.irctcClockSentAtMs || 0) < 1000) return;
          S.irctcClockLastText = txt;
          S.irctcClockSentAtMs = nowObs;
          emit('irctcClock', txt + '|' + nowObs);
        } catch (eObs) {}
      });
      try {
        obs.observe(el, { characterData: true, childList: true, subtree: true });
      } catch (eSrv) {
        try { obs.disconnect(); } catch (eSrv2) {}
        S.irctcClockObserver = null;
        return false;
      }
      S.irctcClockObserver = obs;
      return true;
    } catch (e) { return false; }
  }
  function qbPickClockCandidate(nodes, allowTimeOnly) {
    var bestFull = null;
    var bestTime = null;
    try {
      if (!nodes) return null;
      for (var i = 0; i < nodes.length; i++) {
        var nd = null;
        try { nd = nodes[i]; } catch (eNd) { nd = null; }
        if (!nd) continue;
        var rawNt = '';
        try { rawNt = String(nd.innerText || nd.textContent || ''); } catch (eNt) { rawNt = ''; }
        if (!rawNt) continue;
        var lenNt = rawNt.length;
        var fullNt = qbExtractClockText(rawNt, false);
        if (fullNt && (!bestFull || lenNt < bestFull.len)) {
          bestFull = { el: nd, text: fullNt, len: lenNt };
        }
        if (allowTimeOnly && !fullNt) {
          var timeNt = qbExtractClockText(rawNt, true);
          if (timeNt && (!bestTime || lenNt < bestTime.len)) {
            bestTime = { el: nd, text: timeNt, len: lenNt };
          }
        }
      }
    } catch (ePick) {}
    return bestFull || bestTime;
  }
  function qbFindHeaderClock() {
    try {
      var sels = 'header, nav, app-header, [class*="header" i], [id*="header" i], [class*="navbar" i], [class*="topbar" i], [class*="top-bar" i], [class*="time" i], [class*="date" i], [class*="clock" i]';
      var nodes = document.querySelectorAll(sels);
      var headerText = '';
      for (var i = 0; i < nodes.length; i++) {
        var t = (nodes[i].innerText || nodes[i].textContent || '');
        if (t) headerText += '\n' + t.slice(0, 4000);
      }
      if (headerText) {
        var m = qbExtractClockText(headerText, false);
        var allowTime = false;
        if (!m) {
          // Time-only matches are trusted only inside header containers
          // (train timetables in the body carry look-alike times).
          var tm0 = headerText.match(QB_TIME_RE);
          if (tm0) { m = tm0[0]; allowTime = true; }
        }
        if (m) {
          var cand = qbPickClockCandidate(nodes, allowTime);
          if (cand && cand.el) return { text: cand.text, el: cand.el };
          return { text: m, el: null };
        }
      }
      // Any short element carrying a FULL datetime (date+time is unambiguous).
      var all = document.querySelectorAll('body *');
      var scanned = 0;
      for (var j = 0; j < all.length && scanned < 600; j++) {
        var el = all[j];
        if (el.children && el.children.length > 3) continue;
        var own = (el.textContent || '').trim();
        if (!own || own.length > 120) continue;
        scanned++;
        var hit = qbExtractClockText(own, false);
        if (hit) return { text: hit, el: el };
      }
      var bodySlice = ((document.body && document.body.innerText) || '').slice(0, 3000);
      var hit2 = qbExtractClockText(bodySlice, false);
      return { text: hit2 || '', el: null };
    } catch (e) { return { text: '', el: null }; }
  }
  function qbFindHeaderClockText() {
    try {
      var r = qbFindHeaderClock();
      return r && r.text ? r.text : '';
    } catch (e) { return ''; }
  }
  // --- IRCTC API server-time interceptor (fetch/XHR timeStamp) ---
  function qbClockUrlOf(v) {
    try {
      if (v == null) return '';
      if (typeof v === 'string') return v;
      try { if (v.url) return String(v.url); } catch (eUrl1) {}
      return String(v);
    } catch (e) { return ''; }
  }
  function qbClockIsDigits(s) {
    try {
      if (!s || typeof s !== 'string' || s.length === 0) return false;
      for (var i = 0; i < s.length; i++) {
        var c = s.charCodeAt(i);
        if (c < 48 || c > 57) return false;
      }
      return true;
    } catch (e) { return false; }
  }
  function qbClockNormalizeEpoch(v) {
    try {
      var n = 0;
      try { n = (typeof v === 'number') ? v : Number(String(v == null ? '' : v).trim()); } catch (eNum) { return 0; }
      if (!isFinite(n) || !(n > 0)) return 0;
      if (n < 100000000000) return Math.round(n * 1000);
      return Math.round(n);
    } catch (e) { return 0; }
  }
  function qbFindTimestampShallow(node, depth) {
    try {
      if (!node || typeof node !== 'object') return 0;
      if (depth > 3) return 0;
      var keys = [];
      try {
        if (typeof Object !== 'undefined' && Object && typeof Object.keys === 'function') keys = Object.keys(node);
        else { for (var kk in node) keys.push(kk); }
      } catch (eKeys) { keys = []; }
      var i;
      var key = '';
      var val = null;
      for (i = 0; i < keys.length; i++) {
        key = keys[i];
        try { if (!/timestamp/i.test(String(key))) continue; } catch (eKeyRe) { continue; }
        try { val = node[key]; } catch (eVal) { val = null; }
        if (typeof val === 'number' && isFinite(val) && val > 0) return val;
        if (typeof val === 'string') {
          var sv2 = '';
          try { sv2 = val.trim ? val.trim() : String(val); } catch (eTrim) { sv2 = String(val); }
          if (qbClockIsDigits(sv2)) {
            var nv = Number(sv2);
            if (isFinite(nv) && nv > 0) return nv;
          }
        }
      }
      for (i = 0; i < keys.length; i++) {
        key = keys[i];
        try { val = node[key]; } catch (eVal2) { continue; }
        if (val && typeof val === 'object') {
          var foundDeep = qbFindTimestampShallow(val, depth + 1);
          if (foundDeep) return foundDeep;
        }
      }
      return 0;
    } catch (e) { return 0; }
  }
  function qbClockApiEmitFromText(txtRaw) {
    try {
      if (txtRaw == null) return;
      var txt = (typeof txtRaw === 'string') ? txtRaw : String(txtRaw);
      if (!txt) return;
      var valTs = 0;
      try {
        var parsed = JSON.parse(txt);
        valTs = qbFindTimestampShallow(parsed, 0);
      } catch (eJson) { valTs = 0; }
      if (!valTs) {
        try {
          var mTs = txt.match(/"timeStamp"\s*:\s*"?(\d{10,16})"?/i);
          if (mTs) valTs = Number(mTs[1]);
        } catch (eRx) { valTs = 0; }
      }
      if (!valTs) return;
      var epochMs = qbClockNormalizeEpoch(valTs);
      if (!epochMs) return;
      var nowApi = Date.now();
      try {
        if (epochMs === S.irctcClockApiLastMs && nowApi - (S.irctcClockApiSentAtMs || 0) < 1000) return;
        S.irctcClockApiLastMs = epochMs;
        S.irctcClockApiSentAtMs = nowApi;
      } catch (eDedupApi) {}
      emit('irctcClockApi', epochMs + '|' + nowApi);
    } catch (e) {}
  }
  // Install once per page: pass-through fetch/XHR wrappers that only observe
  // irctc.co.in responses (clone for fetch, responseText at readyState 4 for
  // XHR) and never alter or consume the page's own responses.
  function qbInstallClockApiHook() {
    try {
      if (window.__qbClockHooked) return true;
      window.__qbClockHooked = true;
      try {
        if (typeof window.fetch === 'function') {
          var origFetch = window.fetch;
          window.fetch = function() {
            var fetchUrl = '';
            try { fetchUrl = qbClockUrlOf(arguments && arguments[0]); } catch (eUrl) { fetchUrl = ''; }
            var result;
            try { result = origFetch.apply(this, arguments); } catch (eCall) { throw eCall; }
            try {
              if (result && typeof result.then === 'function' && fetchUrl && fetchUrl.indexOf('irctc.co.in') !== -1) {
                result.then(function(resp) {
                  try {
                    if (!resp || typeof resp.clone !== 'function') return;
                    var cloned = null;
                    try { cloned = resp.clone(); } catch (eClone) { return; }
                    if (!cloned || typeof cloned.text !== 'function') return;
                    var textP = null;
                    try { textP = cloned.text(); } catch (eText) { return; }
                    if (typeof textP === 'string') {
                      qbClockApiEmitFromText(textP);
                    } else if (textP && typeof textP.then === 'function') {
                      textP.then(function(t) {
                        try { qbClockApiEmitFromText(t); } catch (eT2) {}
                      }, function() {});
                    }
                  } catch (eResp) {}
                }, function() {});
              }
            } catch (eHook) {}
            return result;
          };
        }
      } catch (eFetchWrap) {}
      try {
        if (typeof XMLHttpRequest !== 'undefined' && XMLHttpRequest && XMLHttpRequest.prototype) {
          var proto = XMLHttpRequest.prototype;
          var origOpen = proto.open;
          var origSend = proto.send;
          if (typeof origOpen === 'function' && typeof origSend === 'function' && !proto.__qbClockWrapped) {
            proto.__qbClockWrapped = true;
            proto.open = function() {
              try {
                var u2 = '';
                try { u2 = arguments[1]; } catch (eA) { u2 = ''; }
                this.__qbClockUrl = (u2 == null ? '' : String(u2));
              } catch (eOpenStore) {}
              return origOpen.apply(this, arguments);
            };
            proto.send = function() {
              try {
                var xhr = this;
                var xurl = '';
                try { xurl = String(xhr.__qbClockUrl || ''); } catch (eU) { xurl = ''; }
                if (xurl && xurl.indexOf('irctc.co.in') !== -1) {
                  var onReady = function() {
                    try {
                      if (xhr.readyState !== 4) return;
                      var rt = '';
                      try { rt = xhr.responseText || ''; } catch (eR) { rt = ''; }
                      if (rt) qbClockApiEmitFromText(String(rt));
                    } catch (eReady) {}
                  };
                  try {
                    if (typeof xhr.addEventListener === 'function') {
                      xhr.addEventListener('readystatechange', onReady);
                    } else {
                      var prevOnRsc = null;
                      try { prevOnRsc = xhr.onreadystatechange; } catch (ePrev) { prevOnRsc = null; }
                      xhr.onreadystatechange = function(ev) {
                        try { if (prevOnRsc) prevOnRsc.call(xhr, ev); } catch (eP) {}
                        onReady();
                      };
                    }
                  } catch (eAdd) {}
                }
              } catch (eSendPre) {}
              return origSend.apply(this, arguments);
            };
          }
        }
      } catch (eXhrWrap) {}
      return true;
    } catch (e) { return false; }
  }
  try { qbInstallClockApiHook(); } catch (eClockHookBoot) {}
  function detectIrctcHeaderClock() {
    var now = Date.now();
    if (S.irctcClockScanAtMs && now - S.irctcClockScanAtMs < 500) return;
    S.irctcClockScanAtMs = now;
    var text = '';
    var foundEl = null;
    var cachedEl = null;
    try {
      try { cachedEl = S.irctcClockEl || null; } catch (eCache0) { cachedEl = null; }
      if (cachedEl) {
        if (qbClockNodeAlive(cachedEl)) {
          var cachedText = qbExtractClockText(qbClockNodeText(cachedEl), true);
          if (cachedText) {
            text = cachedText;
            foundEl = cachedEl;
            if (S.irctcClockObserver == null) qbAttachClockObserver(cachedEl);
          } else {
            qbDropClockCache();
          }
        } else {
          qbDropClockCache();
        }
      }
      if (!text) {
        var found = qbFindHeaderClock();
        text = found && found.text ? found.text : '';
        foundEl = found && found.el ? found.el : null;
        if (foundEl && foundEl !== cachedEl) qbAttachClockObserver(foundEl);
        else if (foundEl && S.irctcClockObserver == null) qbAttachClockObserver(foundEl);
      }
    } catch (eFindClock) {
      try { if (!text) text = qbFindHeaderClockText(); } catch (eFindClock2) { text = ''; }
    }
    if (!S.hdrDiagSent) {
      S.hdrDiagSent = true;
      try {
        var hsels = 'header, nav, app-header, [class*="header" i]';
        var hn = document.querySelectorAll(hsels);
        var htxt = '';
        for (var i = 0; i < hn.length && i < 4; i++) {
          htxt += ' [' + ((hn[i].innerText || hn[i].textContent || '').replace(/\s+/g, ' ').slice(0, 220)) + ']';
        }
        emit('log', 'QB-HDR-DIAG match=[' + (text || 'none') + '] header=' + htxt.slice(0, 600));
      } catch (eDiag) {}
    }
    if (!text) return;
    if (text === S.irctcClockLastText && now - (S.irctcClockSentAtMs || 0) < 15000) return;
    S.irctcClockLastText = text;
    S.irctcClockSentAtMs = now;
    emit('irctcClock', text + '|' + now);
  }

  async function runTick() {
    if (S.gen !== MY_GEN || S.running || S.halted) return;
    if (window.__qbPaused) {
      // Warm/user pause: still clear pure-UI startup modals (language/Alert
      // OK) so the portal is clean when the hold releases; no stage logic runs.
      try { fastDismissWelcomeOnce(); } catch (ePausedDismiss) {}
      try { dismissLanguageModal(); } catch (ePausedLang) {}
      return;
    }
    S.running = true;
    try {
      trackStall();
      try { detectIrctcHeaderClock(); } catch (eClock) {}
      try { if (detectSessionExpired()) return; } catch (eSess) {}
      if (!S.bootLogged) {
        S.bootLogged = true;
        log('IRCTC automation active (' + (DATA.fromCode || '?') + ' -> ' + (DATA.toCode || '?') + ', ' + (DATA.quotaCode || 'GN') + '/' + (DATA.travelClass || '') + ')');
        emitDiag('INIT', 'PASS', 'QB_BOOT_' + MY_GEN + ' active (' + (DATA.fromCode || '?') + '->' + (DATA.toCode || '?') + ')');
      }
      dismissOverlays();
      syncBookNowLockAfterTransition();
      if (handlePostPaymentOutcome()) return;
      if (document.querySelector('app-booking-confirmation')) {
        clearTimerAndRetryUi();
        setStage('COMPLETED', 'Booking confirmation reached');
        return;
      }
      // Post-Book-Now login modal interrupts any stage (incl. TRAIN_SELECTION
      // after a Book Now click): handle it in place before payment/review/
      // passenger/train handlers; after SIGN IN the pending IRCTC transition
      // proceeds to the passenger page on its own (no reload/navigation).
      if (detectLoginModal()) {
        if (await handleLogin()) return;
        if (S.gen !== MY_GEN) return;
      }
      if (await handlePaymentSelection()) return;
      if (S.gen !== MY_GEN) return;
      if (await handlePaymentGateway()) return;
      if (S.gen !== MY_GEN) return;
      if (await handleReviewPage()) return;
      if (S.gen !== MY_GEN) return;
      if (await fillPassengers()) return;
      if (S.gen !== MY_GEN) return;
      if (await handleLogin()) return;
      if (S.gen !== MY_GEN) return;
      if (await selectTrainAndBook()) return;
      if (S.gen !== MY_GEN) return;
      if (await fillJourneyForm()) return;
    } catch (err) {
      var errMsg = err && err.message ? err.message : String(err);
      log('Script error: ' + errMsg);
      emit('diag_error', JSON.stringify({ src: 'runTick', msg: String(errMsg).slice(0, 500), url: getCurrentHref() }));
    } finally {
      if (S.gen === MY_GEN) {
        S.running = false;
      }
    }
  }

  if (window.__qbInterval) {
    clearInterval(window.__qbInterval);
  }
  window.__qbInterval = setInterval(function() { runTick(); }, 900);
  startFastDismissLoop();
  runTick();
  return 'QB_BOOT_' + MY_GEN;
})();
        """.trimIndent()
    }

    /** Live 1-tap QR Pay toggle call for an already-injected script: mutates
     *  the closure DATA + resets payment latches via window.__qbSetQrPay
     *  (defined in the snippet), so a tab can switch to Bharat QR / Scan &
     *  Pay mid-run, before stage 6/6. */
    fun qrToggleCall(on: Boolean): String =
        "window.__qbSetQrPay && window.__qbSetQrPay(" + on.toString() + ")"

    /** SMS/Notification OTP autofill call for an already-injected script
     *  (user-consented; only emitted by the VM when the form's Autofill
     *  OTP toggle is on). */
    fun paymentOtpCall(otp: String): String {
        val clean = otp.filter { it.isDigit() }.take(8)
        return "window.__qbSetPaymentOtp && window.__qbSetPaymentOtp(\"" + clean + "\")"
    }
}
