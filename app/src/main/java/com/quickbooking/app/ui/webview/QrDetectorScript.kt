package com.quickbooking.app.ui.webview

/**
 * Scannable UPI QR detector for slot WebViews (read-only).
 *
 * Delivered as a separate snippet injected by [BookingWebViewManager] on slot
 * page finishes, rather than inside AutoFillScript, so the AutoFill automation
 * flows (login, search, payment clicks, UPI launch) are untouched. The snippet
 * only inspects the DOM and emits `qr_code` events over the existing
 * `QbBridge.post` bridge; it never clicks. The only page writes are
 * cosmetic: a cyan outline on the QR card container (outside the QR
 * quiet zone), crisp white 14px padding on the QR element itself, and
 * scroll-into-view centering inside its tile (the SVG path serializes
 * a detached clone, rasterizes via a detached canvas/Image).
 *
 * Fingerprint caveat: when the experimental fingerprint shim is ON, its canvas
 * patch adds +-1 per-channel noise to `toDataURL()` of small (<=512px) canvases.
 * QR decoders usually tolerate that, but img/svg candidates are scored above
 * canvas candidates, and a tainted/noisy canvas extraction fails gracefully.
 */
object QrDetectorScript {

    const val SNIPPET: String = """(function() {
  if (window.__qbQrInstalled) return;
  try { window.__qbQrInstalled = true; } catch (e0) { return; }
  try { console.error('[QBZOOM] detector installed'); } catch (e0b) {}
  var lastSig = null;
  var lastZoomSigPosted = null;
  var svgInFlight = false;
  function postQr(obj) {
    try {
      var json = JSON.stringify(obj);
      if (window.QbBridge && typeof window.QbBridge.post === 'function') { window.QbBridge.post('qr_code', json); }
    } catch (e) {}
  }
  function emit(kind, dataUrl, src, extra) {
    try {
      var raw = dataUrl || src || '';
      if (!raw) return;
      var baseSig = kind + ':' + (dataUrl ? ('data:' + raw.length + ':' + raw.slice(0, 80)) : ('src:' + raw.slice(0, 80) + ':' + raw.length));
      var zSig = (extra && extra.zoomSig) ? String(extra.zoomSig) : '';
      if (baseSig === lastSig && zSig === lastZoomSigPosted) return;
      lastSig = baseSig;
      lastZoomSigPosted = zSig;
      var obj = {};
      if (dataUrl) { obj.dataUrl = dataUrl; } else { obj.src = src; }
      if (extra) {
        if (typeof extra.zoomFactor === 'number') obj.zoomFactor = extra.zoomFactor;
        if (extra.zoomSig) obj.zoomSig = String(extra.zoomSig);
      }
      postQr(obj);
    } catch (e) {}
  }
  function clearIfEmitted() {
    try {
      clearQrZoom();
      try { window.__qbQrZoomLocked = false; } catch (e0) {}
      clearHighlight();
      if (lastSig !== null) { lastSig = null; lastZoomSigPosted = null; postQr({ clear: true }); }
    } catch (e) {}
  }
  var highlighted = null;
  var prevOutline = '';
  var prevRadius = '';
  function clearHighlight() {
    try {
      if (highlighted) {
        try { highlighted.style.outline = prevOutline; } catch (e) {}
        try { highlighted.style.borderRadius = prevRadius; } catch (e2) {}
        highlighted = null;
      }
    } catch (e3) {}
  }
  function highlightQr(el) {
    try {
      if (!el || highlighted === el) return;
      clearHighlight();
      prevOutline = '';
      prevRadius = '';
      try { prevOutline = el.style ? String(el.style.outline || '') : ''; } catch (e) {}
      try { prevRadius = el.style ? String(el.style.borderRadius || '') : ''; } catch (e2) {}
      try { el.style.outline = '3px solid #00E5FF'; } catch (e3) {}
      try { el.style.borderRadius = '12px'; } catch (e4) {}
      highlighted = el;
      try { if (typeof el.scrollIntoView === 'function') el.scrollIntoView({ block: 'center', inline: 'center' }); } catch (e5) {}
    } catch (e6) {}
  }
  var zoomedCard = null;
  var zoomedFactor = 0;
  var zoomedViewportW = 0;
  var qrCenteredSignature = null;
  var pendingZoom = null;
  function qrLayoutSignature(node) {
    // Transform-immune layout signature of the QR card: href + tag/class +
    // offset* box (rect fallback when offset* is undefined, e.g. mock DOM)
    // + rounded innerWidth. A stable signature means the card was already
    // zoomed+centered once, so later scans must not re-scroll/re-zoom.
    try {
      var href = '';
      try { href = String((window.location && window.location.href) || ''); } catch (e0) { href = ''; }
      var tag = '';
      try { tag = String((node && node.tagName) || ''); } catch (e1) { tag = ''; }
      var cls = '';
      try { cls = attrOf(node, 'class'); } catch (e2) { cls = ''; }
      var rect = null;
      try { rect = (node && typeof node.getBoundingClientRect === 'function') ? node.getBoundingClientRect() : null; } catch (e3) { rect = null; }
      var left = 0;
      try { left = (node && typeof node.offsetLeft === 'number') ? node.offsetLeft : (rect ? Number(rect.left) || 0 : 0); } catch (e4) { left = rect ? Number(rect.left) || 0 : 0; }
      var top = 0;
      try { top = (node && typeof node.offsetTop === 'number') ? node.offsetTop : (rect ? Number(rect.top) || 0 : 0); } catch (e5) { top = rect ? Number(rect.top) || 0 : 0; }
      var lw = 0;
      try { lw = (node && typeof node.offsetWidth === 'number') ? node.offsetWidth : (rect ? Number(rect.width) || 0 : 0); } catch (e6) { lw = rect ? Number(rect.width) || 0 : 0; }
      var lh = 0;
      try { lh = (node && typeof node.offsetHeight === 'number') ? node.offsetHeight : (rect ? Number(rect.height) || 0 : 0); } catch (e7) { lh = rect ? Number(rect.height) || 0 : 0; }
      var iw = 0;
      try { iw = Math.round(Number(window.innerWidth) || 0); } catch (e8) { iw = 0; }
      return href + '|' + tag + '|' + cls + '|' + left + ',' + top + ',' + lw + ',' + lh + '|' + iw;
    } catch (e9) { return ''; }
  }
  function clearQrZoom() {
    try {
      qrCenteredSignature = null;
      pendingZoom = null;
      clearCrispQrStyles();
      zoomedCard = null;
      zoomedFactor = 0;
      zoomedViewportW = 0;
    } catch (e3) {}
  }
  var crispEl = null;
  var prevCrisp = null;
  function cssSet(el, prop, value) {
    try {
      if (el.style && typeof el.style.setProperty === 'function') { el.style.setProperty(prop, value, 'important'); return; }
    } catch (e) {}
    try { el.style[prop] = value; } catch (e2) {}
  }
  function cssGet(el, prop) {
    try { return el.style ? String(el.style[prop] || '') : ''; } catch (e) { return ''; }
  }
  function applyCrispQrStyles(el) {
    // Crisp scannable rendering on the QR element itself: pixelated
    // scaling (no blur), pure-white background, 14px white quiet-zone
    // padding, no shadow. Restored verbatim on clear/unlock.
    try {
      if (!el || crispEl === el) return;
      clearCrispQrStyles();
      prevCrisp = {
        padding: cssGet(el, 'padding'),
        background: cssGet(el, 'background'),
        boxShadow: cssGet(el, 'boxShadow'),
        imageRendering: cssGet(el, 'imageRendering')
      };
      cssSet(el, 'padding', '14px');
      cssSet(el, 'background', '#FFFFFF');
      cssSet(el, 'box-shadow', 'none');
      try { if (el.style) el.style.imageRendering = 'pixelated'; } catch (e) {}
      crispEl = el;
    } catch (e2) {}
  }
  function clearCrispQrStyles() {
    try {
      if (crispEl && prevCrisp) {
        cssSet(crispEl, 'padding', prevCrisp.padding);
        cssSet(crispEl, 'background', prevCrisp.background);
        cssSet(crispEl, 'box-shadow', prevCrisp.boxShadow);
        try { crispEl.style.imageRendering = prevCrisp.imageRendering; } catch (e) {}
      }
      crispEl = null;
      prevCrisp = null;
    } catch (e3) {}
  }
  try { window.__qbQrZoomUnlock = function(){ clearQrZoom(); clearHighlight(); window.__qbQrZoomLocked = false; }; } catch (eU) {}
  function findQrCard(el) {
    // Card = closest pane-sized ancestor (<=62% of viewport width) so the
    // zoom targets the QR pane (QR + expiry) instead of the whole payment
    // dialog, whose width already fills the screen (factor ~1, no zoom).
    // Falls back to the "Scan via any UPI app" phrase container, then el.
    try {
      var vw0 = 0;
      try { vw0 = Number(window.innerWidth) || 0; } catch (e0) {}
      var maxW = vw0 ? vw0 * 0.62 : 0;
      var phraseCard = null;
      var node = el;
      for (var depth = 0; depth < 7 && node; depth++) {
        var txt = '';
        try { txt = node.textContent ? String(node.textContent) : ''; } catch (e) { txt = ''; }
        if (!phraseCard && txt && txt.indexOf('Scan via any UPI app') !== -1) phraseCard = node;
        if (depth >= 1 && maxW > 0) {
          var r = null;
          try { r = (typeof node.getBoundingClientRect === 'function') ? node.getBoundingClientRect() : null; } catch (e2) {}
          var nw = 0;
          try { nw = Number(node.offsetWidth) || 0; } catch (e2b) {}
          if (!nw && r) nw = Number(r.width) || 0;
          if (nw > 0 && nw <= maxW) return node;
        }
        try { node = node.parentElement || node.parentNode || null; } catch (e3) { node = null; }
      }
      return phraseCard || el;
    } catch (e4) { return el; }
  }
  function zoomQrCardToFit(el, pageHint) {
    try {
      try {
        console.error('[QBZOOM] zoom entry el=' + (el ? el.tagName : 'null') +
          ' iw=' + window.innerWidth + ' ow=' + (el ? el.offsetWidth : -1));
      } catch (eDbgE) {}
      window.__qbQrZoomLocked = true;
      applyCrispQrStyles(el);
      var card = findQrCard(el);
      if (!card) return;
      var vw = 0;
      var vh = 0;
      try {
        if (window.visualViewport) {
          vw = Number(window.visualViewport.width) || 0;
          vh = Number(window.visualViewport.height) || 0;
        }
      } catch (e0) {}
      if (!vw) { try { vw = Number(window.innerWidth) || 0; } catch (e1) {} }
      if (!vh) { try { vh = Number(window.innerHeight) || 0; } catch (e2) {} }
      var qrW = 0;
      var qrH = 0;
      try { qrW = Number(el.offsetWidth) || 0; qrH = Number(el.offsetHeight) || 0; } catch (e3) {}
      if (!vw || !vh || !qrW || !qrH) return;
      // Fit the ENTIRE QR square (incl. its 14px crisp padding) to <=72%
      // of BOTH visible dimensions: 14%+ pure-white quiet zone on every
      // side, never touching a tile edge. The manager applies this as
      // NATIVE WebView zoom (crisp re-rasterization, no DOM clipping) —
      // no CSS transform here (it cropped quiet zones + blurred modules).
      var factor = pageHint ? Math.min((vw * 0.72) / qrW, (vh * 0.72) / qrH) : 1;
      if (factor < 0.25) factor = 0.25;
      if (factor > 4) factor = 4;
      var signature = qrLayoutSignature(card) + '|' + Math.round(vw) + 'x' + Math.round(vh) + '|' + Math.round(factor * 100);
      if (signature && signature === qrCenteredSignature && zoomedCard === card) {
        return;
      }
      qrCenteredSignature = signature;
      zoomedCard = card; zoomedFactor = factor; zoomedViewportW = vw;
      pendingZoom = { zoomFactor: Math.round(factor * 100) / 100, zoomSig: signature };
      try {
        console.error('[QBZOOM] vw=' + vw + ' vh=' + vh + ' qrW=' + qrW + ' qrH=' + qrH +
          ' factor=' + factor.toFixed(2) +
          ' card=' + (card.tagName || '') + '/' + String(card.className || '').slice(0, 40));
      } catch (eDbg) {}
      try { if (typeof el.scrollIntoView === 'function') el.scrollIntoView({ block: 'center', inline: 'center' }); } catch (e4) {}
      // One-shot delayed re-center: native zoom (applied by the manager
      // from pendingZoom) shifts the visual center after this scroll;
      // re-center once at the final zoom, nudged up 7% of viewport height
      // so the QR quiet zone clears the floating slot-switcher chrome.
      // Signature-locked: never loops.
      try {
        setTimeout(function() {
          try { if (typeof el.scrollIntoView === 'function') el.scrollIntoView({ block: 'center', inline: 'center' }); } catch (eDly) {}
          try { window.scrollBy(0, -Math.round((window.innerHeight || 0) * 0.07)); } catch (eDly2) {}
        }, 700);
      } catch (e5) {}
    } catch (e8) {}
  }
  function attrOf(node, name) {
    try {
      if (node && typeof node.getAttribute === 'function') { var v = node.getAttribute(name); if (v) return String(v); }
    } catch (e) {}
    try { var p = node ? node[name] : null; if (p) return String(p); } catch (e2) {}
    return '';
  }
  function ancestorBoost(el) {
    var re = /qr|upi|scan|bhim|pay/i;
    var boost = 0;
    try {
      var node = el;
      for (var depth = 0; depth < 6 && node; depth++) {
        var cls = '';
        var id = '';
        var text = '';
        try { cls = attrOf(node, 'class'); } catch (e) { cls = ''; }
        try { id = attrOf(node, 'id'); } catch (e2) { id = ''; }
        try { text = node.textContent ? String(node.textContent).slice(0, 200) : ''; } catch (e3) { text = ''; }
        if (re.test(cls) || re.test(id) || re.test(text)) { boost += 45; break; }
        try { node = node.parentElement || node.parentNode || null; } catch (e4) { node = null; }
      }
    } catch (e5) {}
    return boost;
  }
  function extractSvg(el, extra) {
    svgInFlight = true;
    var url = null;
    try {
      var str = '';
      try {
        var clone = (el && typeof el.cloneNode === 'function') ? el.cloneNode(true) : el;
        try {
          if (clone && typeof clone.setAttribute === 'function' && !clone.getAttribute('xmlns')) {
            clone.setAttribute('xmlns', 'http://www.w3.org/2000/svg');
          }
        } catch (e) {}
        str = new XMLSerializer().serializeToString(clone);
      } catch (e2) {
        svgInFlight = false;
        clearIfEmitted();
        return;
      }
      if (!str) { svgInFlight = false; clearIfEmitted(); return; }
      var blob = new Blob([str], { type: 'image/svg+xml;charset=utf-8' });
      url = URL.createObjectURL(blob);
      var img = new Image();
      img.onload = function() {
        try {
          var c = document.createElement('canvas');
          c.width = 512;
          c.height = 512;
          var ctx = null;
          try { ctx = c.getContext('2d'); } catch (e) { ctx = null; }
          if (!ctx) { clearIfEmitted(); }
          else {
            try { ctx.fillStyle = '#ffffff'; ctx.fillRect(0, 0, 512, 512); } catch (e2) {}
            ctx.drawImage(img, 0, 0, 512, 512);
            var du = null;
            try { du = c.toDataURL('image/png'); } catch (e3) { du = null; }
            if (du && String(du).slice(0, 10) === 'data:image') { emit('svg', String(du), null, extra); }
            else { clearIfEmitted(); }
          }
        } catch (e4) {
          try { clearIfEmitted(); } catch (e5) {}
        }
        try { if (url) URL.revokeObjectURL(url); } catch (e6) {}
        svgInFlight = false;
      };
      img.onerror = function() {
        try { if (url) URL.revokeObjectURL(url); } catch (e) {}
        svgInFlight = false;
        clearIfEmitted();
      };
      img.src = url;
    } catch (e) {
      svgInFlight = false;
      try { if (url) URL.revokeObjectURL(url); } catch (e2) {}
      clearIfEmitted();
    }
  }
  function scan() {
    try {
      if (!document || typeof document.querySelectorAll !== 'function') return;
      var pageHint = false;
      try {
        var bodyText = '';
        try { bodyText = document.body ? String(document.body.innerText || document.body.textContent || '') : ''; } catch (e) { bodyText = ''; }
        bodyText = bodyText.slice(0, 4000);
        pageHint = /scan.*(upi|qr)|upi.*qr|qr code/i.test(bodyText);
      } catch (e) { pageHint = false; }
      var nodes = document.querySelectorAll('canvas, img, svg');
      var best = null;
      var bestScore = -1;
      var bestKind = '';
      for (var i = 0; i < nodes.length; i++) {
        try {
          var el = nodes[i];
          if (!el) continue;
          var tag = el.tagName ? String(el.tagName).toLowerCase() : '';
          var kind = (tag === 'img') ? 'img' : ((tag === 'svg') ? 'svg' : ((tag === 'canvas') ? 'canvas' : ''));
          if (!kind) continue;
          var rect = null;
          try { rect = (typeof el.getBoundingClientRect === 'function') ? el.getBoundingClientRect() : null; } catch (e) { rect = null; }
          var w = 0;
          var h = 0;
          // offsetWidth ignores CSS transforms: after zoom-to-fit scales
          // the card, getBoundingClientRect would report the scaled size
          // and this element would fail the size filter every other scan
          // (zoom oscillation). Prefer layout size, fall back to rect.
          try { w = (el.offsetWidth || (rect && rect.width) || el.width || 0); } catch (e2) { w = 0; }
          try { h = (el.offsetHeight || (rect && rect.height) || el.height || 0); } catch (e3) { h = 0; }
          w = Number(w) || 0;
          h = Number(h) || 0;
          if (w < 80 || w > 600 || h < 80 || h > 600) continue;
          var aspect = w / h;
          if (aspect < 0.7 || aspect > 1.4) continue;
          var visible = false;
          try { visible = (el.offsetParent !== null) || !!(rect && rect.width > 0 && rect.height > 0); } catch (e4) { visible = !!(rect && rect.width > 0); }
          if (!visible) continue;
          var score = 10;
          score += Math.max(0, 20 - Math.abs(aspect - 1) * 50);
          if (kind === 'img') { score += 10; } else if (kind === 'svg') { score += 9; }
          if (w >= 150 && w <= 420 && h >= 150 && h <= 420) { score += 5; }
          score += ancestorBoost(el);
          try {
            if (kind === 'img') {
              var srcAttr = String(el.currentSrc || el.src || attrOf(el, 'src') || '');
              var altAttr = attrOf(el, 'alt') || attrOf(el, 'title');
              if (/qr/i.test(srcAttr) || /qr/i.test(altAttr)) { score += 50; }
              else if (/upi/i.test(altAttr)) { score += 30; }
            }
          } catch (e5) {}
          if (pageHint) { score += 25; }
          if (score > bestScore) { bestScore = score; best = el; bestKind = kind; }
        } catch (e6) {}
      }
      try {
        console.error('[QBZOOM] scan best=' + (best ? (best.tagName || '') + '/' + bestKind : 'none') +
          ' score=' + bestScore + ' lastSig=' + (lastSig ? 'set' : 'null'));
      } catch (eDbgS) {}
      if (!best || bestScore < 45) { clearIfEmitted(); return; }
      highlightQr(findQrCard(best));
      zoomQrCardToFit(best, pageHint);
      var zx = pendingZoom;
      if (bestKind === 'img') {
        var src = '';
        try { src = String(best.currentSrc || best.src || attrOf(best, 'src') || ''); } catch (e) { src = ''; }
        if (!src) { clearIfEmitted(); return; }
        if (src.slice(0, 10) === 'data:image') { emit('img', src, null, zx); } else { emit('img', null, src, zx); }
        return;
      }
      if (bestKind === 'canvas') {
        var dataUrl = null;
        try { dataUrl = best.toDataURL('image/png'); } catch (e) { dataUrl = null; }
        if (dataUrl && String(dataUrl).slice(0, 10) === 'data:image') { emit('canvas', String(dataUrl), null, zx); }
        else { clearIfEmitted(); }
        return;
      }
      if (bestKind === 'svg') {
        if (svgInFlight) return;
        extractSvg(best, zx);
        return;
      }
    } catch (e) {}
  }
  try { setTimeout(scan, 800); } catch (e) {}
  try { setInterval(scan, 3000); } catch (e) {}
})();"""
}
