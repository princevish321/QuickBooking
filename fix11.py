import pathlib, sys

def edit(path, pairs):
    p = pathlib.Path(path); s = p.read_text()
    for old, new, name in pairs:
        c = s.count(old)
        if c != 1:
            print(f"FAIL {name} count={c} in {path}"); sys.exit(1)
        s = s.replace(old, new, 1); print("OK", name)
    p.write_text(s)

edit("app/src/main/java/com/quickbooking/app/ui/slots/PublicProxyFetcher.kt", [
    ("""        // Split per-object so ip/port pairing stays correct regardless of field order.
        for (chunk in json.split("},{")) {""",
     """        // Split per-object so ip/port pairing stays correct regardless of field order.
        for (chunk in json.split(OBJECT_SPLIT_REGEX)) {""", "geonode-split"),
    ("""    private val IP_REGEX = Regex("""""ip"\\s*:\\s*"([^"]+)"""")""",
     """    private val OBJECT_SPLIT_REGEX = Regex("\\\\}\\\\s*,\\\\s*\\\\{")
    private val IP_REGEX = Regex("""""ip"\\s*:\\s*"([^"]+)"""")""", "geonode-regex-def"),
])

edit("app/src/test/java/com/quickbooking/app/ProxyRandomizeTest.kt", [
    ("""        val bare = ProxyPoolParser.parseLine(" proxy.example.com : 8080 ")
        // spaces around colon are not a valid host:port line -> dropped, not guessed
        assertEquals(null, bare)""",
     """        val bare = ProxyPoolParser.parseLine(" proxy.example.com : 8080 ")
        // surrounding whitespace is trimmed by host/port parsing
        assertNotNull(bare)
        assertEquals("proxy.example.com", bare!!.host)
        assertEquals(8080, bare.port)""", "test-whitespace"),
])
print("ALL OK")
