package com.quickbooking.app

import androidx.compose.ui.text.TextRange
import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.StationRepository
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.InvoiceDetails
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.Station
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.profile.StationInputCursor
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import com.quickbooking.app.ui.webview.BookingPipelineStage
import com.quickbooking.app.ui.webview.BookingTestReportLogger
import com.quickbooking.app.ui.webview.BookingViewModel
import com.quickbooking.app.ui.webview.QbBridge
import com.quickbooking.app.ui.webview.ReportSink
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

private class PlainTextCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

@OptIn(ExperimentalCoroutinesApi::class)
class AutoFillScriptVerificationTest {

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

    private fun loadRealStationsRepo(): StationRepository {
        val candidates = listOf(
            File("src/main/assets/stations.json"),
            File("app/src/main/assets/stations.json"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/app/src/main/assets/stations.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate stations.json for verification tests")
        return StationRepository(null).apply {
            loadFromJson(file.readText(Charsets.UTF_8))
        }
    }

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
    fun stationSearchRankingExactTnaAndFourTierOrder() {
        val repo = loadRealStationsRepo()
        for (query in listOf("tna", " tna ", "TNA")) {
            val results = repo.search(query, limit = 10)
            assertTrue("Expected results for '$query'", results.isNotEmpty())
            assertEquals("THANE - TNA must rank at index 0 for '$query'", "TNA", results[0].code)
            assertEquals("THANE - TNA", results[0].display())
        }

        // Strict 4-tier priority order: Exact code -> Code starts-with -> Name starts-with -> Contains
        val syntheticJson = """
            [
              {"code": "XTNA", "name": "ZEBRA HALT"},
              {"code": "XXTN", "name": "ABCTNA JUNCTION"},
              {"code": "BCTN", "name": "TNA NAGAR"},
              {"code": "TNAC", "name": "DELTA TOWN"},
              {"code": "TNAB", "name": "CHARLIE TOWN"},
              {"code": "TNA", "name": "THANE"}
            ]
        """.trimIndent()
        val tierRepo = StationRepository(null).apply { loadFromJson(syntheticJson) }
        val ranked = tierRepo.search("tna", limit = 10)
        assertEquals(
            listOf("TNA", "TNAB", "TNAC", "BCTN", "XXTN", "XTNA"),
            ranked.map { it.code }
        )
    }

    @Test
    fun stationInputCursorKeepsSelectionAtEndAcrossEditsSelectionsSwapsAndClears() {
        var field = StationInputCursor.withCursorAtEnd("")
        assertEquals(TextRange(0), field.selection)

        for (partial in listOf("t", "tn", "tna", "THANE")) {
            field = StationInputCursor.withCursorAtEnd(partial)
            assertEquals(partial, field.text)
            assertEquals(TextRange(partial.length), field.selection)
            assertNull(field.composition)
        }

        val thane = Station("TNA", "THANE")
        val lonavala = Station("LNL", "LONAVALA")

        var fromField = StationInputCursor.applySelection(thane)
        var toField = StationInputCursor.applySelection(lonavala)
        assertEquals("THANE - TNA", fromField.text)
        assertEquals(TextRange("THANE - TNA".length), fromField.selection)
        assertNull(fromField.composition)
        assertEquals("LONAVALA - LNL", toField.text)
        assertEquals(TextRange("LONAVALA - LNL".length), toField.selection)
        assertNull(toField.composition)

        // Simulate swapping From & To displays
        val swappedFrom = StationInputCursor.withCursorAtEnd(toField.text)
        val swappedTo = StationInputCursor.withCursorAtEnd(fromField.text)
        assertEquals(TextRange(swappedFrom.text.length), swappedFrom.selection)
        assertEquals(TextRange(swappedTo.text.length), swappedTo.selection)
        assertNull(swappedFrom.composition)
        assertNull(swappedTo.composition)

        // Simulate clearing both fields
        fromField = StationInputCursor.withCursorAtEnd("")
        toField = StationInputCursor.withCursorAtEnd("")
        assertEquals("", fromField.text)
        assertEquals(TextRange(0), fromField.selection)
        assertEquals(TextRange(0), toField.selection)
    }

    @Test
    fun viewModelTracksCountdownAttentionAndStallRetry() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), PlainTextCipher(), dispatcher)
        val created = store.upsert(
            BookingProfile(
                name = "CountdownForm",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = Validation.formatDate(LocalDate.now().plusDays(3)),
                    travelClass = "3A",
                    quota = "TATKAL (TQ)",
                    trainNumber = "12123"
                ),
                passengers = listOf(Passenger(name = "Asha", age = 30))
            )
        )!!
        val vm = BookingViewModel(created.id, store)
        advanceUntilIdle()

        assertTrue("TATKAL countdown label expected", vm.state.value.countdownLabel.contains("TATKAL"))
        assertTrue("Countdown target expected", vm.state.value.countdownTargetEpochMs > 0L)

        vm.onScriptEvent("attention", "Enter login CAPTCHA")
        assertEquals(1, vm.state.value.attentionTick)
        vm.onScriptEvent("attention", "Review CAPTCHA required")
        assertEquals(2, vm.state.value.attentionTick)

        vm.onScriptEvent("stall", "PASSENGER_FILL")
        assertTrue("Stall must surface the Step Retry pill", vm.state.value.isStalled)

        vm.onScriptEvent("stall_clear", "")
        assertFalse("Recovery must clear the stall pill", vm.state.value.isStalled)

        vm.onScriptEvent("stall", "PASSENGER_FILL")
        vm.retryRequested()
        advanceUntilIdle()
        assertFalse("Retry must clear the stall flag", vm.state.value.isStalled)
    }

    @Test
    fun formEditorAndPayloadBuilderNeverPreserveOrPassSearchTrainNumber() = runTest(dispatcher) {
        val futureDate = Validation.formatDate(LocalDate.now().plusDays(2))

        for (badTrain in listOf("SEARCH", "search", " Search ", "AUTO", "NONE", "NULL")) {
            val payload = BookingPayloadBuilder.fromProfile(
                BookingProfile(
                    id = "scrub-$badTrain",
                    name = "ScrubCheck",
                    journey = Journey(
                        fromCode = "TNA",
                        fromName = "THANE",
                        toCode = "LNL",
                        toName = "LONAVALA",
                        date = futureDate,
                        trainNumber = badTrain,
                        username = "u1",
                        password = "p1"
                    ),
                    passengers = listOf(Passenger(name = "Asha", age = 27))
                )
            )
            assertEquals("PayloadBuilder must scrub '$badTrain'", "", payload.trainNumber)
        }

        val store = ProfileStore(InMemoryBlobStore(), PlainTextCipher(), dispatcher)
        val ids = IrctcIdStore(InMemoryBlobStore(), PlainTextCipher(), dispatcher)
        val seeded = store.upsert(
            BookingProfile(
                name = "SearchSeeded",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = futureDate,
                    travelClass = "3A",
                    quota = "GENERAL (GN)",
                    trainNumber = "SEARCH",
                    username = "irctc_u",
                    password = "irctc_p"
                ),
                passengers = listOf(Passenger(name = "Rohan", age = 29, gender = "Male"))
            )
        )!!

        val vm = FormEditorViewModel(seeded.id, null, store, ids)
        advanceUntilIdle()

        vm.bookNow().join()
        advanceUntilIdle()

        assertEquals("", vm.state.value.profile.journey.trainNumber)
        assertEquals("", store.get(seeded.id)?.journey?.trainNumber)
        assertEquals("availability/${seeded.id}", vm.navEvent.value)
        vm.consumeNav()

        // requestBookNow() + confirmQuotaBooking() must never navigate to booking/ while train is SEARCH
        vm.setTrain("SEARCH", "Invalid")
        assertEquals("", vm.state.value.profile.journey.trainNumber)
        vm.requestBookNow().join()
        advanceUntilIdle()
        assertNull(vm.state.value.pendingBookingId)
        vm.confirmQuotaBooking()
        assertFalse(vm.navEvent.value.orEmpty().startsWith("booking/"))
        vm.consumeNav()

        // Selecting a valid train enables confirmQuotaBooking() -> booking/{id} with valid trainNumber
        vm.applyTrainSelection(
            profileId = seeded.id,
            selection = SelectedTrain(number = "12302", name = "HOWRAH RAJDHANI", travelClass = "3A"),
            pickedDate = futureDate,
            pickedQuota = "GENERAL (GN)"
        )
        advanceUntilIdle()
        vm.requestBookNow().join()
        advanceUntilIdle()

        assertEquals(seeded.id, vm.state.value.pendingBookingId)
        vm.confirmQuotaBooking()
        assertEquals("booking/${seeded.id}", vm.navEvent.value)
        val finalPayload = BookingPayloadBuilder.fromProfile(store.get(seeded.id)!!)
        assertEquals("12302", finalPayload.trainNumber)
    }

    private fun buildSamplePayloads(): List<Pair<String, String>> {
        val futureDate = Validation.formatDate(LocalDate.now().plusDays(2))
        val tatkalUpi = BookingPayloadBuilder.fromProfile(
            BookingProfile(
                id = "p-tatkal-upi",
                name = "TatkalUpi",
                journey = Journey(
                    fromCode = "NDLS",
                    fromName = "NEW DELHI",
                    toCode = "CNB",
                    toName = "KANPUR CENTRAL",
                    date = futureDate,
                    travelClass = "3A",
                    quota = "TATKAL (TQ)",
                    trainNumber = "12302",
                    trainName = "HOWRAH RAJDHANI",
                    username = "demo_user",
                    password = "demo_pass",
                    loginManually = false,
                    availabilityTiming = "AT_8AM",
                    autoRefreshTime = "59:57 (Recommended)",
                    mobile = "9876543210",
                    paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[1],
                    paymentMethod = "UPI"
                ),
                passengers = listOf(
                    Passenger(name = "Riya Sharma", age = 28, gender = "Female", berth = "Lower", meal = "Veg", optBerth = true),
                    Passenger(name = "Amit Verma", age = 31, gender = "Male", berth = "Side Lower", meal = "Jain", bedRoll = true)
                ),
                children = listOf(
                    Passenger(name = "Aarav", age = 2, gender = "Male")
                ),
                invoice = InvoiceDetails(
                    gstin = "27AABCU9603R1ZM",
                    name = "Acme Corp",
                    flatOrBlock = "12B",
                    streetOrLane = "MG Road",
                    pin = "400601",
                    areaOrLocality = "Thane West",
                    city = "Thane"
                ),
                payment = PaymentDetails(method = "UPI", fillManually = false, upiMethod = "PhonePe UPI")
            )
        )

        val generalCard = BookingPayloadBuilder.fromProfile(
            BookingProfile(
                id = "p-general-card",
                name = "GeneralCard",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = futureDate,
                    travelClass = "SL",
                    quota = "GENERAL (GN)",
                    trainNumber = "11041",
                    trainName = "DR SNSI EXP",
                    username = "demo_user",
                    password = "demo_pass",
                    loginManually = true,
                    availabilityTiming = "ON_LOAD",
                    noFood = true,
                    coachPreferred = true,
                    coachId = "S4",
                    bookingOption = BookingOptions.BOOKING_CHOICES[1],
                    mobile = "9988776655",
                    paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[0],
                    paymentMethod = "Card"
                ),
                passengers = listOf(
                    Passenger(name = "Kiran Patil", age = 42, gender = "Male", berth = "Lower")
                ),
                payment = PaymentDetails(method = "Card", fillManually = false, cardSegment = "Credit Card")
            )
        )

        val walletManual = BookingPayloadBuilder.fromProfile(
            BookingProfile(
                id = "p-wallet-manual",
                name = "WalletManual",
                journey = Journey(
                    fromCode = "CSMT",
                    fromName = "C SHIVAJI MAH T",
                    toCode = "PUNE",
                    toName = "PUNE JN",
                    date = futureDate,
                    travelClass = "CC",
                    quota = "PREMIUM TATKAL (PT)",
                    trainNumber = "12127",
                    trainName = "INTERCITY EXP",
                    username = "demo_user",
                    password = "demo_pass",
                    loginManually = false,
                    availabilityTiming = "MANUAL",
                    mobile = "9123456789",
                    paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[0],
                    paymentMethod = "Wallets / Cash Card"
                ),
                passengers = listOf(
                    Passenger(name = "Meera Joshi", age = 35, gender = "Female", berth = "Window Side")
                ),
                payment = PaymentDetails(method = "Wallets / Cash Card", fillManually = false, eWallet = "Mobikwik Wallet")
            )
        )

        val netBankingFareLimit = BookingPayloadBuilder.fromProfile(
            BookingProfile(
                id = "p-netbank",
                name = "NetBankFareLimit",
                journey = Journey(
                    fromCode = "BCT",
                    fromName = "MUMBAI CENTRAL",
                    toCode = "ADI",
                    toName = "AHMEDABAD JN",
                    date = futureDate,
                    travelClass = "2A",
                    quota = "GENERAL (GN)",
                    trainNumber = "12901",
                    trainName = "GUJARAT MAIL",
                    username = "demo_user",
                    password = "demo_pass",
                    availabilityTiming = "ON_LOAD",
                    fareLimit = 2500,
                    mobile = "9000011111",
                    paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[0],
                    paymentMethod = "Net Banking"
                ),
                passengers = listOf(
                    Passenger(name = "Suresh Nair", age = 50, gender = "Male")
                ),
                payment = PaymentDetails(
                    method = "Net Banking",
                    fillManually = false,
                    bank = "State Bank of India",
                    bankingType = "Corporate"
                )
            )
        )

        return listOf(
            "tatkalUpi" to AutoFillScript.build(tatkalUpi),
            "generalCard" to AutoFillScript.build(generalCard),
            "walletManual" to AutoFillScript.build(walletManual),
            "netBankingFareLimit" to AutoFillScript.build(netBankingFareLimit)
        )
    }

    @Test
    fun autoFillScriptSanityChecksEs2018ThisBindingSelectorsAndDiagnosticHooks() {
        val scripts = buildSamplePayloads()
        val requiredAnchors = listOf(
            "INVALID_TRAINS = new Set(['', 'SEARCH'",
            "p-dropdown[formControlName=\"travelClass\"]",
            "p-dropdown[formControlName=\"journeyQuota\"]",
            ".ui-dropdown-items li",
            ".p-dropdown-items li",
            "p-dropdownitem li",
            "[role=\"option\"]",
            "dismissWelcomeModal()",
            "dismissOverlays()",
            "ENGLISH",
            "resolveTextInput",
            "nativeSetInputValue",
            "desc.set.call(el, str)",
            "sDesc.set.call(selectEl, chosen.value)",
            "findLeafClassTile",
            "isLoadedAvailabilityBox",
            "selected-class",
            "function isLoaderPresent()",
            "LOGIN / REGISTER",
            "stopRefreshBtn",
            "timerBox",
            "QbBridge.post",
            "preloaderP",
            "disable-book",
            "__QB_EVT__:",
            "loginGiveUp",
            "findLastVisibleMenuToggle",
            "QB_BOOT_",
            "emitDiag",
            "reportMissingSelector",
            "__qbErrHooked",
            "diag_error",
            "window.onerror",
            "unhandledrejection",
            "console.error",
            "aria-checked",
            "ensurePaymentModeSelected",
            "SIGN IN clicked",
            "trackStall",
            "__qbStepRetry",
            "emit('attention'"
        )
        val requiredDiagStages = listOf(
            "INIT",
            "POPUP_DISMISS",
            "LOGIN",
            "JOURNEY_SEARCH",
            "TRAIN_LIST",
            "CLASS_AVAILABILITY",
            "PASSENGER_FILL",
            "REVIEW",
            "PAYMENT"
        )

        for ((label, js) in scripts) {
            assertFalse("$label must not contain ES2020 optional chaining ?.", js.contains("?."))
            assertFalse("$label must not contain ES2020 nullish coalescing ??", js.contains("??"))
            assertFalse("$label must not contain ES2021 .replaceAll(", js.contains(".replaceAll("))
            assertFalse("$label must not contain unescaped Kotlin template literal", js.contains("\${'$'}"))

            for (anchor in requiredAnchors) {
                assertTrue("$label missing required anchor: $anchor", js.contains(anchor))
            }
            for (stage in requiredDiagStages) {
                assertTrue("$label missing diagnostic stage '$stage'", js.contains("'$stage'"))
            }
        }
    }

    @Test
    fun nodeCheckAndStrictBrandCheckMockDomAcrossAllNineStagesAndDiagnostics() {
        val foundNode = findNodeBinary()
        Assume.assumeTrue("Node.js not available; MockDOM harness skipped (not a pass)", foundNode != null)
        val nodeBin = foundNode!!

        val scripts = buildSamplePayloads()
        val scriptFiles = scripts.map { (name, js) ->
            val f = tempFolder.newFile("${name}.js")
            f.writeText(js, Charsets.UTF_8)
            val checkProc = ProcessBuilder(nodeBin.absolutePath, "--check", f.absolutePath)
                .redirectErrorStream(true)
                .start()
            val checkOut = checkProc.inputStream.bufferedReader().readText()
            assertTrue("node --check failed for $name: $checkOut", checkProc.waitFor(10, TimeUnit.SECONDS))
            assertEquals("node --check exit code for $name: $checkOut", 0, checkProc.exitValue())
            name to f.absolutePath
        }.toMap()

        val harnessFile = tempFolder.newFile("verify_layer1_vm.js")
        harnessFile.writeText(NODE_VM_HARNESS_JS, Charsets.UTF_8)

        val proc = ProcessBuilder(
            nodeBin.absolutePath,
            harnessFile.absolutePath,
            scriptFiles.getValue("tatkalUpi"),
            scriptFiles.getValue("generalCard"),
            scriptFiles.getValue("walletManual")
        ).redirectErrorStream(true).start()

        val output = proc.inputStream.bufferedReader().readText()
        assertTrue("Node VM harness timed out: $output", proc.waitFor(30, TimeUnit.SECONDS))
        assertEquals("Node VM harness failed:\n$output", 0, proc.exitValue())
        assertTrue("Expected ALL_LAYER1_VM_CHECKS_PASS in output:\n$output", output.contains("ALL_LAYER1_VM_CHECKS_PASS"))
    }

    @Test
    fun bookingTestReportLoggerAndViewModelTrackAllNineStagesAndErrors() = runTest(dispatcher) {
        var nowMs = 1_700_000_000_000L
        var latestReport = ""
        val sink = ReportSink { content -> latestReport = content }
        val logger = BookingTestReportLogger(sink = sink, clockMillis = { nowMs })

        logger.startRun(
            profileName = "MorningTatkal",
            fromCode = "TNA",
            toCode = "LNL",
            trainNumber = "12123",
            travelClass = "CC",
            quota = "TATKAL (TQ)"
        )
        assertTrue(latestReport.contains("INIT                 | PASS    |  +0000ms"))
        assertTrue(latestReport.contains("OverallStatus: IN_PROGRESS"))

        nowMs += 450L
        logger.recordStage("POPUP_DISMISS", "PASS", "Dismissed welcome modal", "https://www.irctc.co.in/nget/train-search")
        nowMs += 1200L
        logger.recordStage("LOGIN", "FAIL", "Missing selector: .h_menu_drop_button", "https://www.irctc.co.in/nget/train-search")
        nowMs += 300L
        logger.recordError("console.error", "Uncaught TypeError: widget undefined", "https://www.irctc.co.in/nget/booking/train-list")
        nowMs += 900L
        logger.recordStage("JOURNEY_SEARCH", "PASS", "Clicked Search Trains", "https://www.irctc.co.in/nget/train-search")
        logger.recordStage("TRAIN_LIST", "PASS", "Found 12123", "https://www.irctc.co.in/nget/booking/train-list")
        logger.recordStage("CLASS_AVAILABILITY", "PASS", "Clicked Book Now", "https://www.irctc.co.in/nget/booking/train-list")
        logger.recordStage("PASSENGER_FILL", "PASS", "Filled 1 passenger", "https://www.irctc.co.in/nget/booking/psgninput")
        logger.recordStage("REVIEW", "PASS", "CAPTCHA pause reached", "https://www.irctc.co.in/nget/booking/reviewBooking")
        logger.recordStage("PAYMENT", "PASS", "Payment handoff", "https://www.irctc.co.in/nget/payment/bkgPaymentOptions")

        val report = logger.renderReport()
        for (stage in BookingPipelineStage.values()) {
            assertTrue("Missing stage ${stage.name} in report", report.contains(stage.name))
        }
        assertTrue(report.contains("ElapsedMs: 2850"))
        assertTrue(report.contains("OverallStatus: FAIL"))
        assertTrue(report.contains("LOGIN                | FAIL    |  +1650ms | Missing selector: .h_menu_drop_button"))
        assertTrue(report.contains("[console.error] Uncaught TypeError: widget undefined | url=https://www.irctc.co.in/nget/booking/train-list"))

        // Also verify BookingViewModel wires diag & diag_error JSON events into ReportSink
        val store = ProfileStore(InMemoryBlobStore(), PlainTextCipher(), dispatcher)
        val created = store.upsert(
            BookingProfile(
                name = "VmReportTest",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = Validation.formatDate(LocalDate.now().plusDays(1)),
                    trainNumber = "12123"
                ),
                passengers = listOf(Passenger(name = "Riya", age = 26))
            )
        )!!
        var vmReport = ""
        val vm = BookingViewModel(created.id, store, ReportSink { vmReport = it })
        advanceUntilIdle()
        assertTrue(vmReport.contains("Profile: VmReportTest"))
        assertTrue(vmReport.contains("INIT                 | PASS"))

        vm.onScriptEvent(
            "diag",
            """{"s":"JOURNEY_SEARCH","st":"PASS","d":"Search clicked","url":"https://www.irctc.co.in/nget/train-search"}"""
        )
        vm.onScriptEvent(
            "diag_error",
            """{"src":"window.onerror","msg":"Boom error","url":"https://www.irctc.co.in/nget/booking/train-list"}"""
        )
        assertTrue(vmReport.contains("JOURNEY_SEARCH       | PASS"))
        assertTrue(vmReport.contains("[window.onerror] Boom error | url=https://www.irctc.co.in/nget/booking/train-list"))

        // Verify QbBridge post() & onEvent() do NOT recurse/StackOverflowError
        val delivered = mutableListOf<Pair<String, String>>()
        val bridge = QbBridge { t, p -> delivered.add(t to p) }
        bridge.post("log", "hello")
        bridge.onEvent("stage", "LOGIN|ready")
        assertEquals(listOf("log" to "hello", "stage" to "LOGIN|ready"), delivered)

        // Verify third-party dishaSdk error does not mark healthy stages/overall FAIL
        var benignReport = ""
        val benignLogger = BookingTestReportLogger(sink = ReportSink { benignReport = it }, clockMillis = { nowMs })
        benignLogger.startRun("CleanRun", "TNA", "LNL", "12123", "SL", "GENERAL (GN)")
        benignLogger.recordError("webview_console", "Uncaught ReferenceError: dishaSdk is not defined", "https://www.irctc.co.in/nget/train-search")
        benignLogger.recordError("console.error", "ERROR o.unsubscribe is not a function", "https://www.irctc.co.in/nget/train-search")
        for (stage in BookingPipelineStage.values()) {
            if (stage != BookingPipelineStage.INIT) {
                benignLogger.recordStage(stage.name, "PASS", "ok", "https://www.irctc.co.in")
            }
        }
        assertTrue(benignReport.contains("OverallStatus: PASS"))
        assertTrue(benignReport.contains("[3P_WARN] [webview_console] Uncaught ReferenceError: dishaSdk is not defined"))
        assertTrue(benignReport.contains("[3P_WARN] [console.error] ERROR o.unsubscribe is not a function"))
    }

    @Test
    fun confirmDialogNearbyStationAcceptsYesOnceAndNeverLoopsBookNow() {
        val foundNode = findNodeBinary()
        Assume.assumeTrue("Node.js not available; MockDOM harness skipped (not a pass)", foundNode != null)
        val nodeBin = foundNode!!

        val tatkalJs = buildSamplePayloads().first { it.first == "tatkalUpi" }.second
        val scriptFile = tempFolder.newFile("tatkal_confirm_dialog.js")
        scriptFile.writeText(tatkalJs, Charsets.UTF_8)
        val harnessFile = tempFolder.newFile("verify_confirm_dialog_vm.js")
        harnessFile.writeText(CONFIRM_DIALOG_NODE_HARNESS_JS, Charsets.UTF_8)

        val proc = ProcessBuilder(nodeBin.absolutePath, harnessFile.absolutePath, scriptFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        assertTrue("Node confirm-dialog harness timed out:\n$output", proc.waitFor(30, TimeUnit.SECONDS))
        assertEquals("Node confirm-dialog harness failed:\n$output", 0, proc.exitValue())
        assertTrue("Expected CONFIRM_DIALOG_VM_PASS in output:\n$output", output.contains("CONFIRM_DIALOG_VM_PASS"))
    }

    companion object {
        private val CONFIRM_DIALOG_NODE_HARNESS_JS = """
const fs = require('fs');
const vm = require('vm');
const assert = require('assert');

const scriptPath = process.argv[2];
const tatkalJs = fs.readFileSync(scriptPath, 'utf8');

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

async function flushMicrotasks() { for (let i = 0; i < 60; i++) await Promise.resolve(); }
function getDiagEvents(events) { return events.filter(e => e.type === 'diag').map(e => JSON.parse(e.payload)); }

(async function main() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/train-list' });
  const { body, MockElement, events } = env;

  // Nearby-station confirmation dialog as reported (p-confirmdialog + ui-confirmdialog close icon).
  // The dialog is removed on Yes click (real IRCTC dismisses it), but we still run multiple ticks
  // after to prove there is no repeated accept/click loop.
  const confirmDlg = new MockElement('p-confirmdialog', { class: 'ng-tns-c1-0' });
  const header = new MockElement('div', { class: 'ui-dialog-titlebar' }, 'Confirmation');
  const closeIcon = new MockElement('button', { class: 'ui-dialog-titlebar-close ui-confirmdialog-close' }, '×');
  let closeClicks = 0;
  closeIcon._onClick = () => { closeClicks++; };
  header.appendChild(closeIcon);
  confirmDlg.appendChild(header);
  const content = new MockElement('div', { class: 'ui-dialog-content' }, 'Confirmation You searched trains from TNA (MUMBAI) to LNL but booking from LTT to LNL. Do you want to continue with it?');
  confirmDlg.appendChild(content);
  const footer = new MockElement('div', { class: 'ui-dialog-footer' });
  let yesClicks = 0;
  let noClicks = 0;
  const yesBtn = new MockElement('button', { class: 'ui-button ui-confirmdialog-acceptbutton' }, 'Yes');
  yesBtn._onClick = () => {
    yesClicks++;
    // Simulate IRCTC dismissing the dialog after acceptance.
    if (confirmDlg.parentNode) confirmDlg.parentNode.removeChild(confirmDlg);
  };
  const noBtn = new MockElement('button', { class: 'ui-button ui-confirmdialog-rejectbutton' }, 'No');
  noBtn._onClick = () => { noClicks++; };
  footer.appendChild(yesBtn);
  footer.appendChild(noBtn);
  confirmDlg.appendChild(footer);
  body.appendChild(confirmDlg);

  // Train card for the requested train (tatkalUpi payload uses 12302)
  const card = new MockElement('app-train-avl-enq');
  card.appendChild(new MockElement('div', { class: 'train-heading' }, '12302 HOWRAH RAJDHANI'));
  const clsTd = new MockElement('td');
  const clsTile = new MockElement('div', {}, 'AC 3 Tier (3A)');
  clsTd.appendChild(clsTile);
  card.appendChild(clsTd);
  const bookBtn = new MockElement('button', { class: 'btnDefault train_Search' }, 'Book Now');
  let bookNowClicks = 0;
  bookBtn._onClick = () => { bookNowClicks++; };
  card.appendChild(bookBtn);
  // Clicking class tile reveals an already-available/selected box so the script can proceed to Book Now.
  clsTile._onClick = () => {
    const linkTd = new MockElement('td', { class: 'link' });
    const preAvl = new MockElement('div', { class: 'pre-avl selected-class' }, 'AVAILABLE-0021');
    linkTd.appendChild(preAvl);
    card.appendChild(linkTd);
  };
  body.appendChild(card);

  const boot = vm.runInNewContext(tatkalJs, env.sandbox);
  assert.strictEqual(boot, 'QB_BOOT_1', 'script should boot once');

  // Run once, then invoke 900ms tick callback 8 times (simulate repeated polling).
  await flushMicrotasks();
  const tick = env.intervals.find(x => x.ms === 900);
  assert(tick && typeof tick.fn === 'function', 'expected 900ms interval tick to be registered');
  for (let i = 0; i < 8; i++) {
    await tick.fn();
    await flushMicrotasks();
  }

  assert.strictEqual(yesClicks, 1, 'Yes must be clicked exactly once (no repeated accept loop)');
  assert.strictEqual(noClicks, 0, 'No must never be clicked for a booking-continuation confirmation');
  assert.strictEqual(closeClicks, 0, 'Close/× must never be clicked for a booking-continuation confirmation');
  assert(bookNowClicks <= 1, 'Book Now must be clicked at most once across repeated ticks (no infinite loop); got ' + bookNowClicks);

  const diags = getDiagEvents(events);
  const halts = diags.filter(d => d.st === 'HALT' || d.st === 'FAIL');
  const fatalHalts = halts.filter(d => d.s !== 'CONFIRM_DIALOG');
  assert.strictEqual(fatalHalts.length, 0, 'No unexpected halting/failing diag events: ' + JSON.stringify(fatalHalts));
  const diagErrors = events.filter(e => e.type === 'diag_error');
  assert.strictEqual(diagErrors.length, 0, 'No diag_error events expected: ' + JSON.stringify(diagErrors));

  const confirmPass = diags.find(d => d.s === 'CONFIRM_DIALOG' && d.st === 'PASS');
  assert(confirmPass, 'Expected CONFIRM_DIALOG PASS diag; got diags: ' + JSON.stringify(diags));
  const logs = events.filter(e => e.type === 'log').map(e => String(e.payload || ''));
  assert(logs.some(m => m.indexOf('Accepted confirmation dialog') !== -1), 'Expected log containing "Accepted confirmation dialog"; got: ' + JSON.stringify(logs));

  console.log('CONFIRM_DIALOG_VM_PASS');
})().catch(err => { console.error(err && err.stack ? err.stack : err); process.exit(1); });
""".trimIndent()

        private val NODE_VM_HARNESS_JS = """
const fs = require('fs');
const vm = require('vm');
const assert = require('assert');

const [tatkalUpiPath, generalCardPath, walletManualPath] = process.argv.slice(2);
const tatkalJs = fs.readFileSync(tatkalUpiPath, 'utf8');
const generalCardJs = fs.readFileSync(generalCardPath, 'utf8');
const walletManualJs = fs.readFileSync(walletManualPath, 'utf8');

function createStrictMockEnv(overrides) {
  let activeEl = null;
  const events = [];
  const winListeners = {};
  const consoleErrors = [];
  let intervals = [];
  let timeouts = [];
  let intervalIdSeq = 1;
  let strictInputBrandHits = 0;
  let strictTextAreaBrandHits = 0;
  let strictSelectBrandHits = 0;

  class ClassList {
    constructor(el) { this.el = el; }
    _arr() { return String(this.el.className || '').trim().split(/\s+/).filter(Boolean); }
    contains(c) { return this._arr().indexOf(c) !== -1; }
    add() {
      const s = new Set(this._arr());
      for (let i = 0; i < arguments.length; i++) s.add(arguments[i]);
      this.el.className = Array.from(s).join(' ');
    }
    remove() {
      const drop = new Set(Array.prototype.slice.call(arguments));
      this.el.className = this._arr().filter(c => !drop.has(c)).join(' ');
    }
  }

  class MockElement {
    constructor(tag, attrs, text) {
      attrs = attrs || {};
      text = text || '';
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
        if (['class', 'id', 'disabled', 'checked', 'type', 'name', 'options', 'selectedIndex', 'onClick', 'value'].indexOf(k) === -1) {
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
    setAttribute(k, v) {
      const lk = k.toLowerCase();
      if (lk === 'class') this.className = String(v);
      else if (lk === 'id') this.id = String(v);
      else this.attributes[lk] = String(v);
    }
    appendChild(c) {
      c.parentNode = this;
      this.children.push(c);
      return c;
    }
    removeChild(c) {
      const idx = this.children.indexOf(c);
      if (idx >= 0) this.children.splice(idx, 1);
      c.parentNode = null;
    }
    addEventListener(t, fn) {
      (this._listeners[t] = this._listeners[t] || []).push(fn);
    }
    dispatchEvent(ev) {
      const list = this._listeners[ev.type] || [];
      list.forEach(fn => fn(ev));
      return true;
    }
    click() {
      if (this._onClick) this._onClick(this);
      this.dispatchEvent({ type: 'click', target: this });
    }
    focus() { activeEl = this; }
    scrollIntoView() {}
    getBoundingClientRect() { return { width: 100, height: 30, top: 10, left: 10 }; }
    closest(sel) {
      let cur = this;
      while (cur && cur.tagName) {
        if (matchesAny(cur, sel)) return cur;
        cur = cur.parentNode;
      }
      return null;
    }
    querySelectorAll(sel) {
      const out = [];
      walk(this, el => {
        if (el !== this && matchesAny(el, sel)) out.push(el);
      });
      return out;
    }
    querySelector(sel) { return this.querySelectorAll(sel)[0] || null; }
    getElementsByName(name) {
      const out = [];
      walk(this, el => { if (el.name === name) out.push(el); });
      return out;
    }
  }

  class MockInput extends MockElement {
    constructor(attrs, text) { super('input', attrs, text); }
  }
  class MockTextArea extends MockElement {
    constructor(attrs, text) { super('textarea', attrs, text); }
  }
  class MockSelect extends MockElement {
    constructor(attrs, text) { super('select', attrs, text); }
  }

  Object.defineProperty(MockInput.prototype, 'value', {
    configurable: true,
    get() { return this._value; },
    set(v) {
      if (!(this instanceof MockInput)) throw new TypeError('Illegal invocation');
      strictInputBrandHits++;
      this._value = String(v);
    }
  });
  Object.defineProperty(MockTextArea.prototype, 'value', {
    configurable: true,
    get() { return this._value; },
    set(v) {
      if (!(this instanceof MockTextArea)) throw new TypeError('Illegal invocation');
      strictTextAreaBrandHits++;
      this._value = String(v);
    }
  });
  Object.defineProperty(MockSelect.prototype, 'value', {
    configurable: true,
    get() { return this._value; },
    set(v) {
      if (!(this instanceof MockSelect)) throw new TypeError('Illegal invocation');
      strictSelectBrandHits++;
      this._value = String(v);
    }
  });

  function walk(node, fn) {
    for (const c of node.children) {
      fn(c);
      walk(c, fn);
    }
  }

  function matchesSimple(el, part) {
    let p = part.trim();
    if (!p) return false;
    const notParts = [];
    p = p.replace(/:not\(([^)]+)\)/g, (_, inner) => { notParts.push(inner); return ''; });
    for (const np of notParts) {
      if (matchesSimple(el, np)) return false;
    }
    const tagM = p.match(/^([a-zA-Z0-9_-]+)/);
    if (tagM && el.tagName !== tagM[1].toUpperCase()) return false;
    const idM = p.match(/#([a-zA-Z0-9_-]+)/g);
    if (idM) {
      for (const idTok of idM) {
        if (el.id !== idTok.slice(1)) return false;
      }
    }
    const clsM = p.replace(/\[[^\]]*\]/g, '').match(/\.([a-zA-Z0-9_-]+)/g);
    if (clsM) {
      for (const cTok of clsM) {
        if (!el.classList.contains(cTok.slice(1))) return false;
      }
    }
    const attrRx = /\[([a-zA-Z0-9_-]+)(?:(\*?=)"([^"]*)")?\]/g;
    let am;
    while ((am = attrRx.exec(p)) !== null) {
      const k = am[1].toLowerCase();
      const op = am[2];
      const val = am[3];
      const actual = el.getAttribute(k);
      if (actual === null) return false;
      if (op === '=' && actual.toLowerCase() !== val.toLowerCase()) return false;
      if (op === '*=' && actual.toLowerCase().indexOf(val.toLowerCase()) === -1) return false;
    }
    return true;
  }

  function matchesSingleSelector(el, sel) {
    const tokens = sel.trim().split(/\s+/);
    if (tokens.length === 1) return matchesSimple(el, tokens[0]);
    if (tokens.indexOf('>') !== -1) {
      const parts = sel.split('>').map(s => s.trim());
      return matchesSimple(el, parts[parts.length - 1]) && el.parentNode && matchesSingleSelector(el.parentNode, parts.slice(0, -1).join('>'));
    }
    if (!matchesSimple(el, tokens[tokens.length - 1])) return false;
    let cur = el.parentNode;
    const prefix = tokens.slice(0, -1).join(' ');
    while (cur && cur.tagName) {
      if (matchesSingleSelector(cur, prefix)) return true;
      cur = cur.parentNode;
    }
    return false;
  }

  function matchesAny(el, sel) {
    return sel.split(',').some(s => matchesSingleSelector(el, s));
  }

  const root = new MockElement('html');
  const body = new MockElement('body');
  root.appendChild(body);

  const doc = {
    body,
    documentElement: root,
    location: { href: (overrides && overrides.href) || 'https://www.irctc.co.in/nget/train-search' },
    get activeElement() { return activeEl || body; },
    createElement(tag) {
      if (tag === 'input') return new MockInput();
      if (tag === 'textarea') return new MockTextArea();
      if (tag === 'select') return new MockSelect();
      return new MockElement(tag);
    },
    getElementById(id) {
      let found = null;
      walk(root, el => { if (!found && el.id === id) found = el; });
      return found;
    },
    querySelectorAll(sel) { return root.querySelectorAll(sel); },
    querySelector(sel) { return root.querySelector(sel); },
    getElementsByName(name) { return root.getElementsByName(name); }
  };

  const mockConsole = {
    log: () => {},
    warn: () => {},
    error: function() {
      consoleErrors.push(Array.prototype.slice.call(arguments).join(' '));
    }
  };

  const RealDate = Date;
  const fixedNowMs = new RealDate('2026-12-07T06:30:00.000Z').getTime(); // 12:00 IST (deterministic)
  function MockDate(v) {
    if (!(this instanceof MockDate)) return new RealDate(v === undefined ? fixedNowMs : v).toString();
    return new RealDate(v === undefined ? fixedNowMs : v);
  }
  MockDate.now = () => fixedNowMs;
  MockDate.UTC = RealDate.UTC;
  MockDate.parse = RealDate.parse;
  MockDate.prototype = RealDate.prototype;

  const sandbox = {
    document: doc,
    HTMLInputElement: MockInput,
    HTMLTextAreaElement: MockTextArea,
    HTMLSelectElement: MockSelect,
    Event: function(type) { this.type = type; },
    KeyboardEvent: function(type, init) { this.type = type; Object.assign(this, init || {}); },
    MouseEvent: function(type, init) { this.type = type; Object.assign(this, init || {}); },
    QbBridge: {
      post: (type, payload) => events.push({ via: 'post', type, payload })
    },
    getComputedStyle: (el) => ({ display: el.style.display || 'block', visibility: el.style.visibility || 'visible', opacity: el.style.opacity || '1' }),
    setTimeout: (fn) => { fn(); return 1; },
    clearTimeout: () => {},
    setInterval: (fn, ms) => { const id = intervalIdSeq++; intervals.push({ id, fn, ms }); return id; },
    clearInterval: (id) => { intervals = intervals.filter(x => x.id !== id); },
    addEventListener: (t, fn) => { (winListeners[t] = winListeners[t] || []).push(fn); },
    dispatchWindowEvent: (t, ev) => { (winListeners[t] || []).forEach(fn => fn(ev)); },
    Date: MockDate, Math, RegExp, Set, Array, Object, String, Number, Boolean, Promise, parseInt, parseFloat, isNaN,
    console: mockConsole
  };
  sandbox.window = sandbox;
  sandbox.location = doc.location;

  return {
    sandbox, doc, body, events, intervals, winListeners, consoleErrors,
    MockElement, MockInput, MockTextArea, MockSelect,
    getBrandHits: () => ({ input: strictInputBrandHits, textarea: strictTextAreaBrandHits, select: strictSelectBrandHits })
  };
}

async function flushMicrotasks() {
  for (let i = 0; i < 60; i++) await Promise.resolve();
}

function getDiagEvents(events) {
  return events
    .filter(e => e.type === 'diag')
    .map(e => JSON.parse(e.payload));
}

function getDiagErrors(events) {
  return events
    .filter(e => e.type === 'diag_error')
    .map(e => JSON.parse(e.payload));
}

async function testHappyPathAllNineStages() {
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/train-search' });
  const { body, MockElement, MockInput, MockTextArea, MockSelect, events } = env;

  // Verify brand check actually throws TypeError('Illegal invocation') if wrong `this` is passed
  assert.throws(() => {
    const desc = Object.getOwnPropertyDescriptor(MockInput.prototype, 'value');
    desc.set.call(new MockElement('div'), 'bad');
  }, /Illegal invocation/);
  assert.throws(() => {
    const desc = Object.getOwnPropertyDescriptor(MockTextArea.prototype, 'value');
    desc.set.call(new MockInput(), 'bad');
  }, /Illegal invocation/);
  assert.throws(() => {
    const desc = Object.getOwnPropertyDescriptor(MockSelect.prototype, 'value');
    desc.set.call(new MockInput(), 'bad');
  }, /Illegal invocation/);

  // 1. Welcome modal + Login dialog
  const welcome = new MockElement('div', { class: 'ui-dialog' }, 'Alert');
  const okBtn = new MockElement('button', {}, 'OK');
  okBtn._onClick = () => { body.removeChild(welcome); };
  welcome.appendChild(okBtn);
  body.appendChild(welcome);

  const loginDlg = new MockElement('app-login');
  const userInp = new MockInput({ formcontrolname: 'userid' });
  const passInp = new MockInput({ formcontrolname: 'password', type: 'password' });
  const loginCap = new MockInput({ id: 'captcha', formcontrolname: 'captcha' });
  loginDlg.appendChild(userInp);
  loginDlg.appendChild(passInp);
  loginDlg.appendChild(loginCap);
  body.appendChild(loginDlg);

  const boot = vm.runInNewContext(tatkalJs, env.sandbox);
  assert.strictEqual(boot, 'QB_BOOT_1');
  await flushMicrotasks();

  assert.strictEqual(userInp.value, 'demo_user');
  assert.strictEqual(passInp.value, 'demo_pass');

  // 2. Logged in -> Journey Search with PrimeNG .p-dropdown-items li & p-dropdownitem li
  body.removeChild(loginDlg);
  const header = new MockElement('app-header');
  header.appendChild(new MockElement('a', { class: 'logout' }, 'LOGOUT'));
  body.appendChild(header);

  const originHost = new MockElement('p-autocomplete', { id: 'origin', formcontrolname: 'origin' });
  const originInp = new MockInput({});
  const originUl = new MockElement('ul', { role: 'listbox' });
  originInp.addEventListener('input', () => {
    originUl.children = [];
    const opt = new MockElement('li', { role: 'option' }, 'NEW DELHI - NDLS');
    opt._onClick = () => { originInp.value = 'NEW DELHI - NDLS'; };
    originUl.appendChild(opt);
  });
  originHost.appendChild(originInp);
  originHost.appendChild(originUl);

  const destHost = new MockElement('p-autocomplete', { id: 'destination', formcontrolname: 'destination' });
  const destInp = new MockInput({});
  const destUl = new MockElement('ul', { role: 'listbox' });
  destInp.addEventListener('input', () => {
    destUl.children = [];
    const opt = new MockElement('li', { role: 'option' }, 'KANPUR CENTRAL - CNB');
    opt._onClick = () => { destInp.value = 'KANPUR CENTRAL - CNB'; };
    destUl.appendChild(opt);
  });
  destHost.appendChild(destInp);
  destHost.appendChild(destUl);

  const calHost = new MockElement('p-calendar', { id: 'jDate', formcontrolname: 'jDate' });
  const dateInp = new MockInput({});
  calHost.appendChild(dateInp);

  // PrimeNG v14+ .p-dropdown-items li & p-dropdownitem li
  const clsDd = new MockElement('p-dropdown', { formControlName: 'travelClass' });
  const clsLbl = new MockElement('span', { class: 'p-dropdown-label' }, 'All Classes');
  const clsList = new MockElement('ul', { class: 'p-dropdown-items' });
  const clsItemWrap = new MockElement('p-dropdownitem');
  const clsLi = new MockElement('li', {}, 'AC 3 Tier (3A)');
  clsLi._onClick = () => { clsLbl.textContent = 'AC 3 Tier (3A)'; };
  clsItemWrap.appendChild(clsLi);
  clsList.appendChild(clsItemWrap);
  clsDd.appendChild(clsLbl);
  clsDd.appendChild(clsList);

  const quotaDd = new MockElement('p-dropdown', { formControlName: 'journeyQuota' });
  const quotaLbl = new MockElement('span', { class: 'ui-dropdown-label' }, 'GENERAL');
  const quotaList = new MockElement('ul', { class: 'ui-dropdown-items' });
  const qTq = new MockElement('li', { role: 'option' }, 'TATKAL');
  qTq._onClick = () => { quotaLbl.textContent = 'TATKAL'; };
  quotaList.appendChild(qTq);
  quotaDd.appendChild(quotaLbl);
  quotaDd.appendChild(quotaList);

  const searchBtn = new MockElement('button', { class: 'search_btn train_Search' }, 'Search Trains');
  let searchClicked = false;
  searchBtn._onClick = () => { searchClicked = true; };

  body.appendChild(originHost);
  body.appendChild(destHost);
  body.appendChild(calHost);
  body.appendChild(clsDd);
  body.appendChild(quotaDd);
  body.appendChild(searchBtn);

  await env.intervals[0].fn();
  await flushMicrotasks();
  assert.strictEqual(searchClicked, true, 'Search Trains must be clicked');
  assert.strictEqual(clsLbl.textContent, 'AC 3 Tier (3A)');
  assert.strictEqual(quotaLbl.textContent, 'TATKAL');

  // 3. Train List + Class Availability
  body.removeChild(originHost);
  body.removeChild(destHost);
  body.removeChild(calHost);
  body.removeChild(clsDd);
  body.removeChild(quotaDd);
  body.removeChild(searchBtn);
  env.doc.location.href = 'https://www.irctc.co.in/nget/booking/train-list';

  const card = new MockElement('app-train-avl-enq');
  card.appendChild(new MockElement('div', { class: 'train-heading' }, '12302 HOWRAH RAJDHANI'));
  const clsTd = new MockElement('td');
  const clsTile = new MockElement('div', {}, 'AC 3 Tier (3A)');
  clsTd.appendChild(clsTile);
  card.appendChild(clsTd);
  const bookBtn = new MockElement('button', { class: 'btnDefault train_Search disable-book' }, 'Book Now');
  let bookNowClicked = false;
  bookBtn._onClick = () => { bookNowClicked = true; };
  card.appendChild(bookBtn);
  clsTile._onClick = () => {
    const linkTd = new MockElement('td', { class: 'link' });
    const preAvl = new MockElement('div', { class: 'pre-avl' }, 'AVAILABLE-0021');
    preAvl._onClick = () => {
      preAvl.classList.add('selected-class');
      bookBtn.classList.remove('disable-book');
    };
    linkTd.appendChild(preAvl);
    card.appendChild(linkTd);
  };
  body.appendChild(card);

  await env.intervals[0].fn();
  await flushMicrotasks();
  assert.strictEqual(bookNowClicked, true, 'Book Now must be clicked');

  // 4. Multi-Passenger + Infant + GST (also exercise TextArea brand check!) + Continue
  body.removeChild(card);
  env.doc.location.href = 'https://www.irctc.co.in/nget/booking/psgninput';
  const passRoot = new MockElement('app-passenger-input');

  function makePaxRow() {
    const r = new MockElement('app-passenger');
    const n = new MockInput({ formcontrolname: 'passengerName' });
    const a = new MockInput({ formcontrolname: 'passengerAge' });
    const g = new MockSelect({
      formcontrolname: 'passengerGender',
      options: [{ text: 'Male', value: 'M' }, { text: 'Female', value: 'F' }]
    });
    const b = new MockSelect({
      formcontrolname: 'passengerBerthChoice',
      options: [{ text: 'LOWER', value: 'LB' }, { text: 'SIDE LOWER', value: 'SL' }]
    });
    const m = new MockSelect({
      formcontrolname: 'passengerFoodChoice',
      options: [{ text: 'Veg', value: 'V' }, { text: 'Jain', value: 'J' }]
    });
    r.appendChild(n); r.appendChild(a); r.appendChild(g); r.appendChild(b); r.appendChild(m);
    return { r, n, a, g, b, m };
  }
  const pax0 = makePaxRow();
  const pax1 = makePaxRow();
  passRoot.appendChild(pax0.r);
  passRoot.appendChild(pax1.r);

  const infRow = new MockElement('app-infant');
  const infName = new MockInput({ name: 'infant-name' });
  const infAge = new MockSelect({ formcontrolname: 'age', options: [{ text: '2', value: '2' }] });
  const infGen = new MockSelect({ formcontrolname: 'gender', options: [{ text: 'Male', value: 'M' }] });
  infRow.appendChild(infName); infRow.appendChild(infAge); infRow.appendChild(infGen);
  passRoot.appendChild(infRow);

  const gstIn = new MockInput({ formcontrolname: 'gstIn' });
  const gstStreet = new MockInput({ formcontrolname: 'street' });
  passRoot.appendChild(gstIn);
  passRoot.appendChild(gstStreet);

  const mobInp = new MockInput({ id: 'mobileNumber', formcontrolname: 'mobileNumber' });
  passRoot.appendChild(mobInp);

  // BHIM/UPI payment-mode radio (PrimeNG container) must be verified before Continue
  const bhimHost = new MockElement('p-radiobutton', { name: 'paymentType' });
  const bhimBox = new MockElement('div', { class: 'ui-radiobutton-box', role: 'radio' });
  bhimBox._onClick = () => { bhimBox.setAttribute('aria-checked', 'true'); bhimBox.classList.add('ui-state-active'); };
  bhimHost.appendChild(bhimBox);
  bhimHost.appendChild(new MockElement('label', {}, 'BHIM/UPI ₹10/- + GST'));
  passRoot.appendChild(bhimHost);

  const passCont = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  let passContClicked = false;
  passCont._onClick = () => { passContClicked = true; };
  passRoot.appendChild(passCont);
  body.appendChild(passRoot);

  await env.intervals[0].fn();
  await flushMicrotasks();

  assert.strictEqual(pax0.n.value, 'Riya Sharma');
  assert.strictEqual(pax0.g.value, 'F');
  assert.strictEqual(pax1.n.value, 'Amit Verma');
  assert.strictEqual(pax1.m.value, 'J');
  assert.strictEqual(infName.value, 'Aarav');
  assert.strictEqual(gstIn.value, '27AABCU9603R1ZM');
  assert.strictEqual(gstStreet.value, 'MG Road');
  assert.strictEqual(mobInp.value, '9876543210');
  assert.strictEqual(bhimBox.getAttribute('aria-checked'), 'true', 'BHIM/UPI must be selected & verified');
  assert.strictEqual(passContClicked, true);

  // 5. Review page with CAPTCHA halt
  body.removeChild(passRoot);
  env.doc.location.href = 'https://www.irctc.co.in/nget/booking/reviewbooking';
  const rev = new MockElement('app-review-booking');
  const capDiv = new MockElement('div', { class: 'captcha_div' });
  const revCap = new MockInput({ id: 'captcha', formcontrolname: 'captcha' });
  capDiv.appendChild(revCap);
  rev.appendChild(capDiv);
  rev.appendChild(new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue'));
  body.appendChild(rev);

  await env.intervals[0].fn();
  await flushMicrotasks();
  assert.strictEqual(env.sandbox.__qbState.halted, true);

  // 6. Payment selection
  env.sandbox.__qbPaused = false;
  env.sandbox.__qbState.halted = false;
  body.removeChild(rev);
  env.doc.location.href = 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions';
  const payRoot = new MockElement('app-payment-options');
  const payType = new MockElement('div', { id: 'pay-type' });
  const bhim = new MockElement('div', { class: 'bank-type' }, 'BHIM/ UPI/ USSD');
  bhim._onClick = () => { bhim.classList.add('bank-type-active'); };
  payType.appendChild(bhim);
  payRoot.appendChild(payType);
  const subOpt = new MockElement('span', { class: 'payment-option' }, 'PhonePe UPI');
  let subClicked = false;
  subOpt._onClick = () => { subClicked = true; };
  payRoot.appendChild(subOpt);
  const payBtn = new MockElement('button', { class: 'mob-bot-btn search_btn' }, 'Pay & Book');
  let payClicked = false;
  payBtn._onClick = () => { payClicked = true; };
  payRoot.appendChild(payBtn);
  body.appendChild(payRoot);

  await env.intervals[0].fn();
  await flushMicrotasks();

  assert.strictEqual(subClicked, true);
  assert.strictEqual(payClicked, true);

  const diags = getDiagEvents(events);
  const diagErrors = getDiagErrors(events);
  assert.strictEqual(diagErrors.length, 0, 'Expected zero diag_error on happy path: ' + JSON.stringify(diagErrors));

  const requiredStages = [
    'INIT', 'POPUP_DISMISS', 'LOGIN', 'JOURNEY_SEARCH',
    'TRAIN_LIST', 'CLASS_AVAILABILITY', 'PASSENGER_FILL', 'REVIEW', 'PAYMENT'
  ];
  for (const s of requiredStages) {
    assert(
      diags.some(d => d.s === s && d.st === 'PASS'),
      'Missing PASS diag for stage ' + s + '. Got: ' + JSON.stringify(diags)
    );
  }
  assert(!diags.some(d => d.st === 'FAIL'), 'Happy path must emit zero FAIL diags: ' + JSON.stringify(diags));

  const hits = env.getBrandHits();
  assert(hits.input > 0, 'Expected MockInput prototype setter calls');
  assert(hits.select > 0, 'Expected MockSelect prototype setter calls');

  // Verify HTMLTextAreaElement.prototype.value brand check via resolveTextInput() fallback
  {
    const taEnv = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/train-search' });
    const hdr = new taEnv.MockElement('app-header');
    hdr.appendChild(new taEnv.MockElement('a', { class: 'logout' }, 'LOGOUT'));
    taEnv.body.appendChild(hdr);
    const taCal = new taEnv.MockElement('p-calendar', { id: 'jDate', formcontrolname: 'jDate' });
    const taDate = new taEnv.MockTextArea({});
    taCal.appendChild(taDate);
    taEnv.body.appendChild(taCal);
    const taOrig = new taEnv.MockElement('p-autocomplete', { id: 'origin', formcontrolname: 'origin' });
    taOrig.appendChild(new taEnv.MockInput({ value: 'NEW DELHI - NDLS' }));
    const taDest = new taEnv.MockElement('p-autocomplete', { id: 'destination', formcontrolname: 'destination' });
    taDest.appendChild(new taEnv.MockInput({ value: 'KANPUR CENTRAL - CNB' }));
    taEnv.body.appendChild(taOrig);
    taEnv.body.appendChild(taDest);
    assert.strictEqual(vm.runInNewContext(tatkalJs, taEnv.sandbox), 'QB_BOOT_1');
    await flushMicrotasks();
    assert(taDate.value.length > 0, 'Expected MockTextArea date value to be set via HTMLTextAreaElement.prototype.value');
    assert(taEnv.getBrandHits().textarea > 0, 'Expected MockTextArea prototype setter calls');
    assert.strictEqual(getDiagErrors(taEnv.events).length, 0, 'Expected zero diag_error for textarea brand check');
  }

  // Ensure no visible diagnostic box was added to DOM
  assert.strictEqual(env.doc.getElementById('timerBox'), null);
  assert.strictEqual(env.doc.getElementById('stopRefreshBtn'), null);
}

async function testCardAndWalletAndNoCaptchaReview() {
  // General + loginManually + Review without CAPTCHA + Card payment
  const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/reviewbooking' });
  const { body, MockElement, events } = env;
  const rev = new MockElement('app-review-booking');
  const revCont = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
  let revContClicked = false;
  revCont._onClick = () => { revContClicked = true; };
  rev.appendChild(revCont);
  body.appendChild(rev);

  assert.strictEqual(vm.runInNewContext(generalCardJs, env.sandbox), 'QB_BOOT_1');
  await flushMicrotasks();
  assert.strictEqual(revContClicked, true, 'Review without CAPTCHA must click Continue');

  body.removeChild(rev);
  env.doc.location.href = 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions';
  const payRoot = new MockElement('app-payment-options');
  const cardCat = new MockElement('div', { class: 'bank-type' }, 'Payment Gateway / Credit Card / Debit Card');
  let catClicked = false;
  cardCat._onClick = () => { catClicked = true; cardCat.classList.add('bank-type-active'); };
  payRoot.appendChild(cardCat);
  const payBtn = new MockElement('button', { class: 'mob-bot-btn search_btn' }, 'Pay & Book');
  let payClicked = false;
  payBtn._onClick = () => { payClicked = true; };
  payRoot.appendChild(payBtn);
  body.appendChild(payRoot);

  await env.intervals[0].fn();
  await flushMicrotasks();
  assert.strictEqual(catClicked, true);
  assert.strictEqual(payClicked, true);
  const diags = getDiagEvents(events);
  assert(diags.some(d => d.s === 'REVIEW' && d.st === 'PASS'));
  assert(diags.some(d => d.s === 'PAYMENT' && d.st === 'PASS'));

  // Wallet variant
  const wEnv = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
  const wPay = new wEnv.MockElement('app-payment-options');
  const wCat = new wEnv.MockElement('div', { class: 'bank-type' }, 'Wallets / Cash Card');
  const wSub = new wEnv.MockElement('span', { class: 'payment-option' }, 'Mobikwik Wallet');
  let wSubClicked = false;
  wSub._onClick = () => { wSubClicked = true; };
  const wBtn = new wEnv.MockElement('button', { class: 'mob-bot-btn search_btn' }, 'Pay & Book');
  let wBtnClicked = false;
  wBtn._onClick = () => { wBtnClicked = true; };
  wPay.appendChild(wCat); wPay.appendChild(wSub); wPay.appendChild(wBtn);
  wEnv.body.appendChild(wPay);

  assert.strictEqual(vm.runInNewContext(walletManualJs, wEnv.sandbox), 'QB_BOOT_1');
  await flushMicrotasks();
  assert.strictEqual(wSubClicked, true);
  assert.strictEqual(wBtnClicked, true);
}

async function testMissingSelectorsDeduplicationAndErrorListeners() {
  // 1. Broken Journey Search (missing #jDate, button.search_btn.train_Search) + dedupe on 2nd tick
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/train-search' });
    const header = new env.MockElement('app-header');
    header.appendChild(new env.MockElement('a', { class: 'logout' }, 'LOGOUT'));
    env.body.appendChild(header);
    env.body.appendChild(new env.MockElement('app-jp-input'));

    assert.strictEqual(vm.runInNewContext(tatkalJs, env.sandbox), 'QB_BOOT_1');
    await flushMicrotasks();
    await env.intervals[0].fn();
    await flushMicrotasks();

    const jFails = getDiagEvents(env.events).filter(d => d.s === 'JOURNEY_SEARCH' && d.st === 'FAIL');
    assert(jFails.some(d => d.d.indexOf('#origin') !== -1), 'Expected missing #origin diag');
    assert(jFails.some(d => d.d.indexOf('#jDate') !== -1), 'Expected missing #jDate diag');
    assert(jFails.some(d => d.d.indexOf('button.search_btn.train_Search') !== -1), 'Expected missing Search button diag');
    // Verify deduplicated across 2 ticks
    const originFails = jFails.filter(d => d.d === 'Missing selector: #origin');
    assert.strictEqual(originFails.length, 1, 'Missing selector diag must be deduplicated');
  }

  // 2. Missing train + missing class/Book Now + missing Passenger Continue + empty Review + empty Payment
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/train-list' });
    const wrongCard = new env.MockElement('app-train-avl-enq');
    wrongCard.appendChild(new env.MockElement('div', { class: 'train-heading' }, '99999 OTHER EXPRESS'));
    env.body.appendChild(wrongCard);
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    assert(getDiagEvents(env.events).some(d => d.s === 'TRAIN_LIST' && d.st === 'FAIL'));
  }

  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/train-list' });
    const card = new env.MockElement('app-train-avl-enq');
    card.appendChild(new env.MockElement('div', { class: 'train-heading' }, '12302 HOWRAH RAJDHANI'));
    env.body.appendChild(card);
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    const clsFails = getDiagEvents(env.events).filter(d => d.s === 'CLASS_AVAILABILITY' && d.st === 'FAIL');
    assert(clsFails.length >= 1, 'Expected CLASS_AVAILABILITY missing selector diag');
  }

  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
    env.body.appendChild(new env.MockElement('app-passenger-input'));
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    const paxFails = getDiagEvents(env.events).filter(d => d.s === 'PASSENGER_FILL' && d.st === 'FAIL');
    assert(paxFails.some(d => d.d.indexOf('app-passenger') !== -1), 'Expected PASSENGER_FILL missing app-passenger diag');
  }

  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
    const passRoot = new env.MockElement('app-passenger-input');
    const row0 = new env.MockElement('app-passenger');
    row0.appendChild(new env.MockInput({ formcontrolname: 'passengerName' }));
    row0.appendChild(new env.MockInput({ formcontrolname: 'passengerAge' }));
    row0.appendChild(new env.MockSelect({ formcontrolname: 'passengerGender', options: [{ text: 'Female', value: 'F' }] }));
    const row1 = new env.MockElement('app-passenger');
    row1.appendChild(new env.MockInput({ formcontrolname: 'passengerName' }));
    row1.appendChild(new env.MockInput({ formcontrolname: 'passengerAge' }));
    row1.appendChild(new env.MockSelect({ formcontrolname: 'passengerGender', options: [{ text: 'Male', value: 'M' }] }));
    passRoot.appendChild(row0);
    passRoot.appendChild(row1);
    passRoot.appendChild(new env.MockInput({ id: 'mobileNumber', formcontrolname: 'mobileNumber' }));
    const bhimHost = new env.MockElement('p-radiobutton', { name: 'paymentType' });
    const bhimBox = new env.MockElement('div', { class: 'ui-radiobutton-box', role: 'radio' });
    bhimBox._onClick = () => { bhimBox.setAttribute('aria-checked', 'true'); };
    bhimHost.appendChild(bhimBox);
    bhimHost.appendChild(new env.MockElement('label', {}, 'BHIM/UPI ₹10/- + GST'));
    passRoot.appendChild(bhimHost);
    env.body.appendChild(passRoot);
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    const paxFails = getDiagEvents(env.events).filter(d => d.s === 'PASSENGER_FILL' && d.st === 'FAIL');
    assert(paxFails.some(d => d.d.indexOf('Continue') !== -1), 'Expected PASSENGER_FILL missing Continue diag');
  }

  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/reviewbooking' });
    env.body.appendChild(new env.MockElement('app-review-booking'));
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    assert(getDiagEvents(env.events).some(d => d.s === 'REVIEW' && d.st === 'FAIL'));
  }

  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
    env.body.appendChild(new env.MockElement('app-payment-options'));
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    const payFails = getDiagEvents(env.events).filter(d => d.s === 'PAYMENT' && d.st === 'FAIL');
    assert(payFails.some(d => d.d.indexOf('.bank-type') !== -1));
    assert(payFails.some(d => d.d.indexOf('Pay & Book') !== -1));
  }

  // 3. Error listeners & idempotent hooking across re-injection
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/train-search' });
    assert.strictEqual(vm.runInNewContext(tatkalJs, env.sandbox), 'QB_BOOT_1');
    await flushMicrotasks();
    assert.strictEqual(env.sandbox.__qbErrHooked, true);

    env.sandbox.dispatchWindowEvent('error', { message: 'Uncaught ReferenceError: x', filename: 'main.js', lineno: 42 });
    env.sandbox.dispatchWindowEvent('unhandledrejection', { reason: new Error('Promise rejected') });
    env.sandbox.console.error('Console failure test');
    env.sandbox.console.error('__QB_EVT__:{"t":"diag","p":"loop_should_be_ignored"}');

    let errs = getDiagErrors(env.events);
    assert(errs.some(e => e.src === 'window.onerror' && e.msg.indexOf('Uncaught ReferenceError') !== -1));
    assert(errs.some(e => e.src === 'unhandledrejection' && e.msg.indexOf('Promise rejected') !== -1));
    assert(errs.some(e => e.src === 'console.error' && e.msg.indexOf('Console failure test') !== -1));
    assert(!errs.some(e => e.msg.indexOf('__QB_EVT__') !== -1), '__QB_EVT__ must be ignored in console.error wrapper');
    assert.strictEqual(env.consoleErrors.length, 2, 'Original console.error must still be preserved');

    // Re-inject in same sandbox -> QB_BOOT_2, still idempotent (only 1 error emitted per console.error)
    assert.strictEqual(vm.runInNewContext(tatkalJs, env.sandbox), 'QB_BOOT_2');
    await flushMicrotasks();
    const beforeCount = getDiagErrors(env.events).length;
    env.sandbox.console.error('Post reinject error');
    const afterCount = getDiagErrors(env.events).length;
    assert.strictEqual(afterCount - beforeCount, 1, 'Error hook must remain idempotent across re-injections');
  }
}

async function testLoginAutoSignInPaymentVerificationAndStallRetry() {
  function buildPassengerPage(env, bhimOnClick, cardsOnClick) {
    const { body, MockElement, MockInput, MockSelect } = env;
    const passRoot = new MockElement('app-passenger-input');
    for (let p = 0; p < 2; p++) {
      const row = new MockElement('app-passenger');
      row.appendChild(new MockInput({ formcontrolname: 'passengerName' }));
      row.appendChild(new MockInput({ formcontrolname: 'passengerAge' }));
      row.appendChild(new MockSelect({ formcontrolname: 'passengerGender', options: [{ text: 'Female', value: 'F' }, { text: 'Male', value: 'M' }] }));
      row.appendChild(new MockSelect({ formcontrolname: 'passengerBerthChoice', options: [{ text: 'LOWER', value: 'LB' }] }));
      row.appendChild(new MockSelect({ formcontrolname: 'passengerFoodChoice', options: [{ text: 'Veg', value: 'V' }] }));
      passRoot.appendChild(row);
    }
    const inf = new MockElement('app-infant');
    inf.appendChild(new MockInput({ name: 'infant-name' }));
    inf.appendChild(new MockSelect({ formcontrolname: 'age', options: [{ text: '2', value: '2' }] }));
    inf.appendChild(new MockSelect({ formcontrolname: 'gender', options: [{ text: 'Male', value: 'M' }] }));
    passRoot.appendChild(inf);
    passRoot.appendChild(new MockInput({ formcontrolname: 'gstIn' }));
    passRoot.appendChild(new MockInput({ formcontrolname: 'street' }));
    passRoot.appendChild(new MockInput({ id: 'mobileNumber', formcontrolname: 'mobileNumber' }));

    // Reproduce real IRCTC PrimeNG DOM: Option 0 (Cards, pre-selected) + Option 1 (BHIM/UPI, sibling outside label),
    // where each p-radiobutton[name="paymentType"] wraps an input[name="paymentType"]!
    const payGroup = new MockElement('div', { class: 'payment-group' });
    const cardRow = new MockElement('div', { class: 'pay-row' });
    const cardHost = new MockElement('p-radiobutton', { name: 'paymentType' });
    const cardBox = new MockElement('div', { class: 'ui-radiobutton-box ui-state-active', role: 'radio', 'aria-checked': 'true' });
    const cardInp = new MockInput({ type: 'radio', name: 'paymentType' });
    cardInp.checked = true;
    cardBox._onClick = cardsOnClick || (() => {});
    cardHost.appendChild(cardInp);
    cardHost.appendChild(cardBox);
    cardRow.appendChild(cardHost);
    cardRow.appendChild(new MockElement('label', { class: 'ui-radiobutton-label' }, 'Pay through Credit & Debit Cards / Net banking ₹15/- + GST'));
    payGroup.appendChild(cardRow);

    const bhimRow = new MockElement('div', { class: 'pay-row' });
    const bhimHost = new MockElement('p-radiobutton', { name: 'paymentType' });
    const bhimBox = new MockElement('div', { class: 'ui-radiobutton-box', role: 'radio' });
    const bhimInp = new MockInput({ type: 'radio', name: 'paymentType' });
    bhimBox._onClick = bhimOnClick;
    bhimHost.appendChild(bhimInp);
    bhimHost.appendChild(bhimBox);
    bhimRow.appendChild(bhimHost);
    bhimRow.appendChild(new MockElement('label', { class: 'ui-radiobutton-label' }, 'Pay through BHIM/UPI ₹10/- + GST'));
    payGroup.appendChild(bhimRow);

    passRoot.appendChild(payGroup);
    const cont = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
    const state = { contClicked: false };
    cont._onClick = () => { state.contClicked = true; };
    passRoot.appendChild(cont);
    body.appendChild(passRoot);
    return { cardBox, cardInp, bhimBox, bhimInp, state };
  }

  // 1a. Login: credentials + CAPTCHA focus + attention event + auto SIGN IN
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/train-search' });
    const { body, MockElement, MockInput, events } = env;
    const header = new MockElement('app-header');
    header.appendChild(new MockElement('a', {}, 'LOGIN'));
    body.appendChild(header);

    const dlg = new MockElement('app-login');
    const user = new MockInput({ formcontrolname: 'userid' });
    const pass = new MockInput({ formcontrolname: 'password' });
    const cap = new MockInput({ id: 'captcha', formcontrolname: 'captcha' });
    const signBtn = new MockElement('button', { type: 'submit' }, 'SIGN IN');
    let signClicked = false;
    signBtn._onClick = () => { signClicked = true; };
    dlg.appendChild(user); dlg.appendChild(pass); dlg.appendChild(cap); dlg.appendChild(signBtn);
    body.appendChild(dlg);

    assert.strictEqual(vm.runInNewContext(tatkalJs, env.sandbox), 'QB_BOOT_1');
    await flushMicrotasks();
    assert.strictEqual(user.value, 'demo_user');
    assert.strictEqual(pass.value, 'demo_pass');
    assert.strictEqual(env.doc.activeElement, cap, 'CAPTCHA must be focused');
    assert(events.some(e => e.type === 'attention'), 'Expected attention event for CAPTCHA');
    assert.strictEqual(signClicked, false, 'SIGN IN must wait for CAPTCHA input');

    cap.value = 'AB12';
    await env.intervals[0].fn();
    await flushMicrotasks();
    env.sandbox.__qbState.captchaStableSinceMs = env.sandbox.Date.now() - 2000;
    await env.intervals[0].fn();
    await flushMicrotasks();
    assert.strictEqual(signClicked, true, 'SIGN IN must auto-click once CAPTCHA is entered');
  }

  // 1b. Login without CAPTCHA box auto-clicks SIGN IN immediately once credentials fill
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/train-search' });
    const { body, MockElement, MockInput } = env;
    const dlg = new MockElement('app-login');
    const user = new MockInput({ formcontrolname: 'userid' });
    const pass = new MockInput({ formcontrolname: 'password' });
    const signBtn = new MockElement('button', { type: 'submit' }, 'SIGN IN');
    let signClicked = false;
    signBtn._onClick = () => { signClicked = true; };
    dlg.appendChild(user); dlg.appendChild(pass); dlg.appendChild(signBtn);
    body.appendChild(dlg);

    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    assert.strictEqual(user.value, 'demo_user');
    assert.strictEqual(pass.value, 'demo_pass');
    assert.strictEqual(signClicked, true, 'SIGN IN must auto-click when login dialog has no CAPTCHA input');
  }

  // 2a. BHIM/UPI radio selected and verified BEFORE Continue (Cards option 0 stays unselected/unclicked)
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
    let cardsWasClicked = false;
    const page = buildPassengerPage(
      env,
      () => {
        page.cardBox.classList.remove('ui-state-active');
        page.cardBox.setAttribute('aria-checked', 'false');
        page.cardInp.checked = false;
        page.bhimBox.setAttribute('aria-checked', 'true');
        page.bhimBox.classList.add('ui-state-active');
        page.bhimInp.checked = true;
      },
      () => { cardsWasClicked = true; }
    );
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    assert.strictEqual(cardsWasClicked, false, 'BHIM/UPI must not accidentally click Cards option 0');
    assert.strictEqual(page.bhimBox.getAttribute('aria-checked'), 'true', 'BHIM/UPI radio must be selected');
    assert.strictEqual(page.state.contClicked, true, 'Continue must click after BHIM/UPI is verified');
  }

  // 2b. Index fallback when labels are missing still picks BHIM option 1 instead of Cards option 0 (pymt_mode * 2 + 1 fix)
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
    const { body, MockElement, MockInput, MockSelect } = env;
    const passRoot = new MockElement('app-passenger-input');
    for (let p = 0; p < 2; p++) {
      const row = new MockElement('app-passenger');
      row.appendChild(new MockInput({ formcontrolname: 'passengerName' }));
      row.appendChild(new MockInput({ formcontrolname: 'passengerAge' }));
      row.appendChild(new MockSelect({ formcontrolname: 'passengerGender', options: [{ text: 'Female', value: 'F' }, { text: 'Male', value: 'M' }] }));
      passRoot.appendChild(row);
    }
    const inf2b = new MockElement('app-infant');
    inf2b.appendChild(new MockInput({ name: 'infant-name' }));
    inf2b.appendChild(new MockSelect({ formcontrolname: 'age', options: [{ text: '2', value: '2' }] }));
    inf2b.appendChild(new MockSelect({ formcontrolname: 'gender', options: [{ text: 'Male', value: 'M' }] }));
    passRoot.appendChild(inf2b);
    passRoot.appendChild(new MockInput({ formcontrolname: 'gstIn' }));
    passRoot.appendChild(new MockInput({ id: 'mobileNumber', formcontrolname: 'mobileNumber' }));
    const host0 = new MockElement('p-radiobutton', { name: 'paymentType' });
    host0.appendChild(new MockInput({ type: 'radio', name: 'paymentType' }));
    let host0Clicked = false;
    host0._onClick = () => { host0Clicked = true; };
    const host1 = new MockElement('p-radiobutton', { name: 'paymentType' });
    const host1Inp = new MockInput({ type: 'radio', name: 'paymentType' });
    host1.appendChild(host1Inp);
    host1._onClick = () => { host1.setAttribute('aria-checked', 'true'); host1Inp.checked = true; };
    passRoot.appendChild(host0);
    passRoot.appendChild(host1);
    const cont = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Continue');
    let contClicked = false;
    cont._onClick = () => { contClicked = true; };
    passRoot.appendChild(cont);
    body.appendChild(passRoot);

    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    assert.strictEqual(host0Clicked, false, 'Fallback index must never mix p-radiobutton + input to hit option 0');
    assert.strictEqual(host1Inp.checked, true, 'Fallback index must pick p-radiobutton[1]');
    assert.strictEqual(contClicked, true, 'Continue must click once p-radiobutton[1] is verified');
  }

  // 2c. All payment gateway categories on bkgpaymentoptions select cleanly and emit attention for OTP/PIN
  {
    const modeChecks = [
      { key: 'IRCTC_IPAY', label: 'IRCTC iPay', catText: 'IRCTC iPay (Credit Card/Debit Card/UPI)' },
      { key: 'NET_BANKING', label: 'Net Banking', catText: 'Netbanking' },
      { key: 'WALLET', label: 'Wallets / Cash Cards', catText: 'Wallets / Cash Card' },
      { key: 'E_WALLET', label: 'IRCTC eWallet', catText: 'IRCTC eWallet' },
      { key: 'PAYMENT_GATEWAY', label: 'Payment Gateway / Cards', catText: 'Multiple Payment Service' }
    ];
    for (const mc of modeChecks) {
      const patchedJs = generalCardJs
        .replace(/"pymtChoiceKey":"[^"]*"/, '"pymtChoiceKey":"' + mc.key + '"')
        .replace(/"paymentMethod":"[^"]*"/, '"paymentMethod":"' + mc.label + '"');
      const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/payment/bkgpaymentoptions' });
      const { body, MockElement, events } = env;
      const pay = new MockElement('app-payment-options');
      const catCard = new MockElement('div', { class: 'bank-type' }, mc.catText);
      let catClicked = false;
      catCard._onClick = () => { catClicked = true; catCard.classList.add('bank-type-active'); };
      const payBtn = new MockElement('button', { class: 'mob-bot-btn search_btn', type: 'submit' }, 'Pay & Book');
      let payClicked = false;
      payBtn._onClick = () => { payClicked = true; };
      pay.appendChild(catCard);
      if (mc.key === 'WALLET') {
        pay.appendChild(new MockElement('span', { class: 'payment-option' }, 'Mobikwik Wallet'));
      }
      if (mc.key === 'IRCTC_IPAY') {
        // iPay sub-choice: method tile must verify before Pay & Book.
        pay.appendChild(new MockElement('span', { class: 'payment-option' }, 'PhonePe UPI'));
      }
      if (mc.key === 'NET_BANKING') {
        // Payload defaults an untouched bank dropdown to BANKS.first().
        pay.appendChild(new MockElement('span', { class: 'payment-option' }, 'State Bank of India'));
      }
      pay.appendChild(payBtn);
      body.appendChild(pay);

      vm.runInNewContext(patchedJs, env.sandbox);
      await flushMicrotasks();
      assert.strictEqual(catClicked, true, 'Expected category click for ' + mc.key);
      assert.strictEqual(payClicked, true, 'Expected Pay & Book click for ' + mc.key);
      assert(events.some(e => e.type === 'attention'), 'Expected OTP/PIN attention alert for ' + mc.key);
    }
  }

  // 3. Stubborn radio: Continue stays blocked, automation halts after retries
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/booking/psgninput' });
    const page = buildPassengerPage(env, () => {});
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    assert.strictEqual(page.state.contClicked, false, 'Continue must not click with unverified payment mode');
    for (let i = 0; i < 6; i++) {
      env.sandbox.__qbState.payModeRetryAtMs = 0;
      await env.intervals[0].fn();
      await flushMicrotasks();
    }
    assert.strictEqual(page.state.contClicked, false, 'Continue must never click with unverified payment mode');
    assert.strictEqual(env.sandbox.__qbState.halted, true, 'Automation must halt for manual payment selection');
    const fails = getDiagEvents(env.events).filter(d => d.s === 'PASSENGER_FILL' && d.st === 'FAIL');
    assert(fails.some(d => d.d.indexOf('Payment mode') !== -1), 'Expected Payment mode FAIL diag');
  }

  // 4. Please Wait stall emits stall event + __qbStepRetry resets step flags
  {
    const env = createStrictMockEnv({ href: 'https://www.irctc.co.in/nget/train-search' });
    const { body, MockElement, events } = env;
    const hdr = new MockElement('app-header');
    hdr.appendChild(new MockElement('a', { class: 'logout' }, 'LOGOUT'));
    body.appendChild(hdr);
    const loader = new MockElement('div', { class: 'loader' }, 'Please Wait...');
    body.appendChild(loader);
    vm.runInNewContext(tatkalJs, env.sandbox);
    await flushMicrotasks();
    env.sandbox.__qbState.stallSinceMs = env.sandbox.Date.now() - 20000;
    await env.intervals[0].fn();
    await flushMicrotasks();
    assert(!events.some(e => e.type === 'stall'), 'Stall must NOT emit before 45s');
    env.sandbox.__qbState.stallSinceMs = env.sandbox.Date.now() - 46000;
    await env.intervals[0].fn();
    await flushMicrotasks();
    assert(events.some(e => e.type === 'stall'), 'Expected stall event after 45s on Please Wait');

    body.removeChild(loader);
    await env.intervals[0].fn();
    await flushMicrotasks();
    assert(events.some(e => e.type === 'stall_clear'), 'Expected stall_clear once IRCTC recovers');

    env.sandbox.__qbState.passengerContinueClicked = true;
    env.sandbox.__qbState.halted = true;
    assert.strictEqual(env.sandbox.__qbStepRetry(), true);
    assert.strictEqual(env.sandbox.__qbState.passengerContinueClicked, false);
    assert.strictEqual(env.sandbox.__qbState.halted, false);
  }
}

(async function main() {
  await testHappyPathAllNineStages();
  await testCardAndWalletAndNoCaptchaReview();
  await testMissingSelectorsDeduplicationAndErrorListeners();
  await testLoginAutoSignInPaymentVerificationAndStallRetry();
  console.log('ALL_LAYER1_VM_CHECKS_PASS');
})().catch(err => {
  console.error(err);
  process.exit(1);
});
""".trimIndent()
    }
}
