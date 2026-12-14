import pathlib, sys

p = pathlib.Path("app/src/main/java/com/quickbooking/app/ui/webview/FingerprintScript.kt")
s = p.read_text()

start_marker = "  try {\n    function patchPC(pc) {"
end_marker = "  } catch (e) {}\n})();"
assert s.count(start_marker) == 1, s.count(start_marker)
assert s.count(end_marker) == 1, s.count(end_marker)

i = s.index(start_marker)
j = s.index(end_marker)

new_block = """  try {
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
"""
s = s[:i] + new_block + s[j:]
p.write_text(s)
print("OK webrtc-hardstub")
assert "__qbStripSdp" not in p.read_text()
assert "__qbWebRtcStubbed" in p.read_text()
print("ALL OK")
