package com.quickbooking.app.ui.profile

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.IrctcIdentity
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.UpiAppResolver
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.InstalledUpiApp
import com.quickbooking.app.data.model.InvoiceDetails
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.TrainSelection
import com.quickbooking.app.data.model.isValidTrainNumber
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

@Immutable
data class EditorState(
    val profile: BookingProfile = BookingProfile(),
    val errors: List<String> = emptyList(),
    val mobileNotice: String? = null,
    val toast: String? = null,
    val masked: Boolean = true,
    val tab: Int = 0,
    val showAddIdDialog: Boolean = false,
    val isLoading: Boolean = false,
    val isEditMode: Boolean = false,
    val quotaInfoMessage: String? = null,
    val pendingBookingId: String? = null,
    val tatkalWaitMessage: String? = null,
    val pendingTatkalBookingId: String? = null
)

class FormEditorViewModel(
    profileId: String?,
    initialName: String?,
    private val store: ProfileStore,
    private val irctcIds: IrctcIdStore
) : ViewModel() {

    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()

    private val _navEvent = MutableStateFlow<String?>(null)
    val navEvent: StateFlow<String?> = _navEvent.asStateFlow()

    val identities: StateFlow<List<IrctcIdentity>> = irctcIds.identities

    private val _installedUpiApps = MutableStateFlow<List<InstalledUpiApp>>(emptyList())
    val installedUpiApps: StateFlow<List<InstalledUpiApp>> = _installedUpiApps.asStateFlow()

    private var boundKey: String? = null
    private var usernameAutofillJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var upiAppsLoaded: Boolean = false

    init {
        bind(profileId, initialName)
    }

    fun bind(profileId: String?, initialName: String? = null, forceReload: Boolean = false) {
        val cleanId = profileId?.trim().takeUnless { it.isNullOrBlank() || it == "new" }
        val key = cleanId ?: "new:${initialName.orEmpty()}"
        if (!forceReload && boundKey == key && !_state.value.isLoading) {
            return
        }
        boundKey = key

        if (cleanId == null) {
            val fresh = BookingProfile(
                id = UUID.randomUUID().toString(),
                name = initialName?.trim()?.takeIf { it.isNotEmpty() } ?: "New Form"
            )
            _state.value = EditorState(
                profile = fresh,
                isLoading = false,
                isEditMode = false
            )
            return
        }

        val cached = store.cached(cleanId)
        if (cached != null) {
            _state.value = EditorState(
                profile = cached,
                errors = emptyList(),
                mobileNotice = null,
                toast = null,
                isLoading = false,
                isEditMode = true
            )
            if (forceReload) {
                val snapshotAtLaunch = _state.value.profile
                viewModelScope.launch {
                    val refreshed = store.get(cleanId) ?: return@launch
                    if (boundKey == key) {
                        _state.update { s ->
                            // Dirty guard: never clobber edits made while
                            // the refresh was in flight.
                            if (s.isEditMode && s.profile.id == cleanId &&
                                s.profile == snapshotAtLaunch
                            ) {
                                s.copy(profile = refreshed, isLoading = false)
                            } else s
                        }
                    }
                }
            }
            return
        }

        _state.update {
            it.copy(
                profile = BookingProfile(id = cleanId, name = ""),
                errors = emptyList(),
                mobileNotice = null,
                toast = null,
                isLoading = true,
                isEditMode = true
            )
        }

        viewModelScope.launch {
            val saved = store.get(cleanId)
            if (saved == null) {
                _state.update {
                    it.copy(
                        profile = BookingProfile(
                            id = cleanId,
                            name = initialName?.trim()?.takeIf { n -> n.isNotEmpty() } ?: "New Form"
                        ),
                        errors = listOf("Saved form '$cleanId' was not found"),
                        isLoading = false,
                        isEditMode = false
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        profile = saved,
                        errors = emptyList(),
                        toast = null,
                        quotaInfoMessage = null,
                        pendingBookingId = null,
                        tatkalWaitMessage = null,
                        pendingTatkalBookingId = null,
                        isLoading = false,
                        isEditMode = true
                    )
                }
            }
        }
    }

    fun reloadCurrentProfile() {
        val curId = _state.value.profile.id
        if (_state.value.isEditMode && curId.isNotBlank()) {
            bind(curId, forceReload = true)
        }
    }

    fun loadInstalledUpiApps(context: Context) {
        if (upiAppsLoaded) return
        // Refresh the process-wide resolver cache so apps installed/uninstalled
        // since the last editor open show up without restarting the app.
        UpiAppResolver.invalidate()
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            val apps = UpiAppResolver.getInstalledUpiApps(appContext)
            _installedUpiApps.value = apps
            upiAppsLoaded = true
        }
    }

    fun setPreferredUpiPackage(v: String) = editPayment { it.copy(preferredUpiPackage = v.trim()) }

    fun applyTrainSelection(
        profileId: String,
        selection: SelectedTrain,
        pickedDate: String? = null,
        pickedQuota: String? = null
    ) {
        viewModelScope.launch {
            val current = _state.value.profile
            if (current.id == profileId || current.id.isBlank()) {
                // In-memory form is authoritative: unsaved credential edits
                // must survive a train pick (disk-wins here previously
                // reverted edited Username/Password on return from
                // Availability). Apply on the CURRENT journey, then persist.
                val updated = current.copy(
                    journey = TrainSelection.apply(
                        current.journey, selection, pickedDate, pickedQuota
                    )
                )
                store.upsert(updated)
                boundKey = updated.id
                _state.update { it.copy(profile = updated, isLoading = false, isEditMode = true) }
            } else {
                val latest = store.get(profileId) ?: return@launch
                val updated = latest.copy(
                    journey = TrainSelection.apply(latest.journey, selection, pickedDate, pickedQuota)
                )
                store.upsert(updated)
            }
        }
    }

    fun applyPickedDate(profileId: String, date: String) {
        val norm = Validation.normalizeDateForApi(date).ifBlank { date }
        viewModelScope.launch {
            if (_state.value.profile.id == profileId && !_state.value.isLoading) {
                editJourney { it.copy(date = norm) }
                store.upsert(_state.value.profile)
            } else {
                val saved = store.get(profileId) ?: return@launch
                val updated = saved.copy(journey = saved.journey.copy(date = norm))
                store.upsert(updated)
                if (_state.value.profile.id == profileId) {
                    _state.update { it.copy(profile = updated, isLoading = false, isEditMode = true) }
                }
            }
        }
    }

    private fun editable(): Boolean = !_state.value.isLoading

    private inline fun editJourney(crossinline transform: (Journey) -> Journey) {
        if (!editable()) return
        _state.update { s ->
            s.copy(
                profile = s.profile.copy(journey = transform(s.profile.journey)),
                errors = emptyList(),
                mobileNotice = null
            )
        }
    }

    private inline fun editInvoice(crossinline transform: (InvoiceDetails) -> InvoiceDetails) {
        if (!editable()) return
        _state.update { s ->
            s.copy(
                profile = s.profile.copy(invoice = transform(s.profile.invoice)),
                errors = emptyList()
            )
        }
    }

    private inline fun editPayment(crossinline transform: (PaymentDetails) -> PaymentDetails) {
        if (!editable()) return
        _state.update { s ->
            s.copy(
                profile = s.profile.copy(payment = transform(s.profile.payment)),
                errors = emptyList()
            )
        }
    }

    fun setName(value: String) {
        if (!editable()) return
        _state.update { s -> s.copy(profile = s.profile.copy(name = value), errors = emptyList()) }
    }

    fun setTab(index: Int) {
        _state.update { it.copy(tab = index) }
    }

    fun toggleMasked() {
        _state.update { it.copy(masked = !it.masked) }
    }

    fun setShowAddIdDialog(show: Boolean) {
        _state.update { it.copy(showAddIdDialog = show) }
    }

    fun consumeToast() {
        _state.update { it.copy(toast = null) }
    }

    fun consumeNav() {
        _navEvent.value = null
    }

    fun setFrom(code: String, name: String) = editJourney {
        it.copy(fromCode = Validation.extractStationCode(code), fromName = name.trim())
    }

    fun setTo(code: String, name: String) = editJourney {
        it.copy(toCode = Validation.extractStationCode(code), toName = name.trim())
    }

    fun setDate(date: String) = editJourney {
        it.copy(date = Validation.normalizeDateForApi(date).ifBlank { date.trim() })
    }

    fun setClass(travelClass: String) = editJourney { it.copy(travelClass = travelClass.trim()) }
    fun setQuota(quota: String) = editJourney { it.copy(quota = quota.trim()) }

    fun setTrain(number: String, name: String) = editJourney {
        val cleanNo = if (number.trim().equals("SEARCH", ignoreCase = true)) "" else number.trim()
        it.copy(trainNumber = cleanNo, trainName = name.trim())
    }

    fun setBoarding(value: String) = editJourney { it.copy(boardingPoint = value.trim()) }

    fun setMobile(value: String) {
        val digits = value.filter { it.isDigit() }.take(10)
        editJourney { it.copy(mobile = digits) }
    }

    fun setUsername(value: String) {
        // Snapshot the password as of this edit: the async saved-ID lookup
        // may only overwrite it when the user has not touched it since
        // (manual password edits must never be clobbered by a late lookup).
        val passwordAtEdit = _state.value.profile.journey.password
        editJourney { it.copy(username = value) }
        usernameAutofillJob?.cancel()
        if (value.isBlank()) return
        usernameAutofillJob = viewModelScope.launch {
            val found = irctcIds.findLoaded(value)
            editJourney { j ->
                if (j.username != value || j.password != passwordAtEdit) {
                    j
                } else {
                    // Known saved ID -> its password; unknown/manual rename
                    // -> clear the previous account's password so save can
                    // never persist (newUser, oldUsersPassword).
                    j.copy(password = found?.password.orEmpty())
                }
            }
        }
    }

    fun setFareLimit(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(6)
        editJourney { it.copy(fareLimit = digits.toIntOrNull() ?: 0) }
    }

    fun setPassword(value: String) {
        // Manual password edits are authoritative: cancel any pending
        // saved-ID password autofill so it can never overwrite this edit.
        usernameAutofillJob?.cancel()
        editJourney { it.copy(password = value) }
    }
    fun setLoginManually(checked: Boolean) = editJourney { it.copy(loginManually = checked) }
    fun setAutoSubmitCaptcha(checked: Boolean) = editJourney { it.copy(autoSubmitCaptcha = checked) }

    /** 1-tap Passenger Group apply: Replace swaps the passenger lists,
     *  Append merges capped at 6 adults / 2 infants. */
    fun applyPassengerGroup(group: com.quickbooking.app.data.model.PassengerGroup, replace: Boolean) {
        if (!editable()) return
        _state.update { s ->
            val adults = group.passengers.take(Validation.MAX_PASSENGERS)
            val infants = group.children.take(Validation.MAX_CHILDREN)
            val mergedPassengers = if (replace) {
                adults
            } else {
                // Drop untouched blank rows (e.g. the default first passenger
                // of a new form) so Append does not strand a blank slot
                // ahead of the group and every slot counts against the cap.
                (s.profile.passengers.filterNot { it.name.isBlank() } + adults)
                    .take(Validation.MAX_PASSENGERS)
            }
            val mergedChildren = if (replace) {
                infants
            } else {
                (s.profile.children.filterNot { it.name.isBlank() } + infants)
                    .take(Validation.MAX_CHILDREN)
            }
            s.copy(
                profile = s.profile.copy(
                    passengers = mergedPassengers.ifEmpty { listOf(Passenger()) },
                    children = mergedChildren
                ),
                errors = emptyList(),
                toast = "Applied group '${group.name}'"
            )
        }
    }
    fun setAvailabilityTiming(value: String) = editJourney { it.copy(availabilityTiming = value) }
    fun setAutoRefreshTime(value: String) = editJourney { it.copy(autoRefreshTime = value) }
    fun setNoFood(checked: Boolean) = editJourney { it.copy(noFood = checked) }
    fun setAutoUpgradation(checked: Boolean) = editJourney { it.copy(autoUpgradation = checked) }
    fun setBookOnlyIfConfirmed(checked: Boolean) = editJourney { it.copy(bookOnlyIfConfirmed = checked) }
    fun setAutoRetryOnError(checked: Boolean) = editJourney { it.copy(autoRetryOnError = checked) }
    fun setTravelInsurance(checked: Boolean) = editJourney { it.copy(travelInsurance = checked) }
    fun setAutofillCaptchas(checked: Boolean) = editJourney { it.copy(autofillCaptchas = checked) }
    fun setBookingOption(value: String) = editJourney { it.copy(bookingOption = value) }
    fun setCoachPreferred(checked: Boolean) = editJourney { it.copy(coachPreferred = checked) }
    fun setCoachId(value: String) = editJourney { it.copy(coachId = value) }

    // Tatkal speed suite (all default-off; journeys loaded from old saves get false/"").
    fun setPreWarmLogin(checked: Boolean) = editJourney { it.copy(preWarmLogin = checked) }
    fun setDryRun(checked: Boolean) = editJourney { it.copy(dryRun = checked) }

    /** Backup train number; [name] optionally updates the backup train name in the same edit. */
    fun setBackupTrain(number: String, name: String? = null) = editJourney {
        it.copy(
            backupTrainNumber = number.filter { c -> c.isDigit() }.take(5),
            backupTrainName = if (name != null) name.trim() else it.backupTrainName
        )
    }

    fun setBackupClasses(csv: String) = editJourney { it.copy(backupClasses = csv.trim()) }
    fun setFallbackAutoSwitch(checked: Boolean) = editJourney { it.copy(fallbackAutoSwitch = checked) }

    fun saveIrctcIdentity(username: String, password: String) {
        usernameAutofillJob?.cancel()
        val formAtCall = _state.value.profile.journey
        viewModelScope.launch {
            val saved = irctcIds.save(username, password)
            if (saved) {
                // Only push the dialog credentials into the form when the
                // user has not touched username/password since the dialog
                // was used; a late completion must never clobber newer
                // manual edits made after dismissing the dialog.
                val now = _state.value.profile.journey
                if (now.username == formAtCall.username && now.password == formAtCall.password) {
                    editJourney { it.copy(username = username.trim(), password = password) }
                }
                _state.update { it.copy(showAddIdDialog = false, toast = "Saved IRCTC ID '$username'") }
            } else {
                _state.update {
                    it.copy(toast = "Could not save IRCTC ID '$username' (storage error)")
                }
            }
        }
    }

    fun setGstin(v: String) = editInvoice { it.copy(gstin = v) }
    fun setInvoiceName(v: String) = editInvoice { it.copy(name = v) }
    fun setFlatBlock(v: String) = editInvoice { it.copy(flatOrBlock = v) }
    fun setDoorBlock(v: String) = editInvoice { it.copy(doorOrDoorBlock = v) }
    fun setStreetLane(v: String) = editInvoice { it.copy(streetOrLane = v) }
    fun setPin(v: String) = editInvoice { it.copy(pin = v.filter { c -> c.isDigit() }.take(6)) }
    fun setAreaLocality(v: String) = editInvoice { it.copy(areaOrLocality = v) }
    fun setCity(v: String) = editInvoice { it.copy(city = v) }

    fun setPaymentMode(v: String) = editJourney { it.copy(paymentMode = v) }

    fun setPaymentMethod(v: String) {
        val key = com.quickbooking.app.data.model.BookingOptions.normalizePaymentMethod(v)
        val defaultPassengerMode = if (key == "UPI_VPA" || key == "SCAN_AND_PAY") {
            // BHIM/UPI radio (₹10+GST): reference QR chain lands on the
            // Pay & Book UPI provider page (PhonePe) — the ₹15 Credit
            // radio routes to Multiple→PayU with no UPI QR.
            com.quickbooking.app.data.model.BookingOptions.PASSENGER_PAYMENT_MODES[1]
        } else {
            com.quickbooking.app.data.model.BookingOptions.PASSENGER_PAYMENT_MODES[0]
        }
        if (!editable()) return
        _state.update { s ->
            s.copy(
                profile = s.profile.copy(
                    journey = s.profile.journey.copy(
                        paymentMethod = key,
                        paymentMode = defaultPassengerMode
                    ),
                    payment = s.profile.payment.copy(
                        method = key,
                        // Keep the QR flag in lockstep with the method so the
                        // 1-tap pill, radio, and payload agree after any pick.
                        qrPayment = key == "SCAN_AND_PAY"
                    )
                ),
                errors = emptyList()
            )
        }
    }
    fun setFillManually(v: Boolean) = editPayment { it.copy(fillManually = v) }
    fun setAutofillOtp(v: Boolean) = editPayment { it.copy(autofillOtp = v) }
    fun setBank(v: String) = editPayment { it.copy(bank = v) }
    fun setCardSegment(v: String) = editPayment { it.copy(cardSegment = v, cardGateway = v) }
    fun setCardGateway(v: String) = editPayment { it.copy(cardGateway = v, cardSegment = v) }
    fun setCardPin(v: String) = editPayment { it.copy(cardPin = v.filter { c -> c.isDigit() }.take(6)) }
    fun setQrPayment(v: Boolean) = editPayment { it.copy(qrPayment = v) }
    fun setCardNumber(v: String) = editPayment { it.copy(cardNumber = v.filter { c -> c.isDigit() }.take(19)) }
    fun setNameOnCard(v: String) = editPayment { it.copy(nameOnCard = v) }
    fun setExpiryMonth(v: String) = editPayment { it.copy(expiryMonth = v) }
    fun setExpiryYear(v: String) = editPayment { it.copy(expiryYear = v) }
    fun setCvv(v: String) = editPayment { it.copy(cvv = v.filter { c -> c.isDigit() }.take(4)) }
    fun setUpiMode(v: String) = editPayment { it.copy(upiMode = v) }
    fun setUpiMethod(v: String) = editPayment { it.copy(upiMethod = v) }
    fun setUpiApp(v: String) = editPayment { it.copy(upiApp = v) }
    fun setVpa(v: String) = editPayment { it.copy(vpa = v) }
    fun setAutofillUpi(v: Boolean) = editPayment { it.copy(autofillUpi = v) }
    fun setUpiPin(v: String) = editPayment { it.copy(upiPin = v) }
    fun setAutoPay(v: Boolean) = editPayment { it.copy(autoPay = v) }
    fun setBankingType(v: String) = editPayment { it.copy(bankingType = v) }
    fun setCorporateId(v: String) = editPayment { it.copy(corporateId = v) }
    fun setNetBankingUsername(v: String) = editPayment { it.copy(netBankingUsername = v) }
    fun setNetBankingPassword(v: String) = editPayment { it.copy(netBankingPassword = v) }
    fun setEWallet(v: String) = editPayment { it.copy(eWallet = v) }
    fun setWalletUsername(v: String) = editPayment { it.copy(walletUsername = v) }
    fun setWalletPassword(v: String) = editPayment { it.copy(walletPassword = v) }
    fun setWalletAutoConfirm(v: Boolean) = editPayment { it.copy(walletAutoConfirm = v) }
    fun setAutofillCaptchaPassword(v: Boolean) = editPayment { it.copy(autofillCaptchaPassword = v) }
    fun setStaticPassword(v: String) = editPayment { it.copy(staticPassword = v) }
    fun setDelaySec(v: String) = editPayment { it.copy(delaySec = v) }

    fun addPassenger() {
        if (!editable()) return
        _state.update { s ->
            if (s.profile.passengers.size >= Validation.MAX_PASSENGERS) {
                return@update s.copy(toast = "Maximum ${Validation.MAX_PASSENGERS} passengers allowed")
            }
            s.copy(profile = s.profile.copy(passengers = s.profile.passengers + Passenger()))
        }
    }

    /** Inserts a Master Passenger Library traveler: fills the first blank slot, else appends. */
    fun insertMasterPassenger(passenger: Passenger) {
        if (!editable()) return
        _state.update { s ->
            val list = s.profile.passengers.toMutableList()
            val blankIdx = list.indexOfFirst { it.name.isBlank() }
            when {
                blankIdx >= 0 -> list[blankIdx] = passenger
                list.size < Validation.MAX_PASSENGERS -> list.add(passenger)
                else -> return@update s.copy(
                    toast = "Maximum ${Validation.MAX_PASSENGERS} passengers allowed"
                )
            }
            s.copy(
                profile = s.profile.copy(passengers = list),
                errors = emptyList(),
                toast = "Passenger inserted from Library"
            )
        }
    }

    fun updatePassenger(index: Int, updated: Passenger) {
        if (!editable()) return
        _state.update { s ->
            val list = s.profile.passengers.toMutableList()
            if (index in list.indices) {
                list[index] = updated
            }
            s.copy(profile = s.profile.copy(passengers = list), errors = emptyList())
        }
    }

    fun removePassenger(index: Int) {
        if (!editable()) return
        _state.update { s ->
            if (s.profile.passengers.size <= 1) return@update s
            val list = s.profile.passengers.toMutableList().apply {
                if (index in indices) removeAt(index)
            }
            s.copy(profile = s.profile.copy(passengers = list))
        }
    }

    fun addChild() {
        if (!editable()) return
        _state.update { s ->
            if (s.profile.children.size >= Validation.MAX_CHILDREN) {
                return@update s.copy(toast = "Maximum ${Validation.MAX_CHILDREN} children allowed")
            }
            s.copy(profile = s.profile.copy(children = s.profile.children + Passenger(age = 2)))
        }
    }

    fun updateChild(index: Int, updated: Passenger) {
        if (!editable()) return
        _state.update { s ->
            val list = s.profile.children.toMutableList()
            if (index in list.indices) {
                list[index] = updated
            }
            s.copy(profile = s.profile.copy(children = list), errors = emptyList())
        }
    }

    fun removeChild(index: Int) {
        if (!editable()) return
        _state.update { s ->
            val list = s.profile.children.toMutableList().apply {
                if (index in indices) removeAt(index)
            }
            s.copy(profile = s.profile.copy(children = list))
        }
    }

    private suspend fun persistProfileAndVerify(): Triple<BookingProfile, BookingProfile?, List<String>> {
        // A_Save must snapshot exactly what the user sees: cancel any
        // pending saved-ID password autofill so it cannot land mid-save
        // and overwrite (or be overwritten by) the persisted credentials.
        usernameAutofillJob?.cancel()
        val current = _state.value.profile
        val errors = Validation.validate(current)
        persistIdentityIfNeeded(current.journey)
        val saved = store.upsert(current) ?: return Triple(current, null, errors)
        val readBack = store.get(saved.id) ?: return Triple(current, null, errors)
        return Triple(current, readBack, errors)
    }

    /** Profile to show after a save: [saved] normally, but the live profile
     *  when the user kept editing while the save was in flight — newer
     *  in-flight edits must never be overwritten by the completing save. */
    private fun profileAfterSave(snapshot: BookingProfile, saved: BookingProfile): BookingProfile =
        if (_state.value.profile == snapshot) saved else _state.value.profile

    private suspend fun persistIdentityIfNeeded(journey: Journey) {
        if (journey.username.isNotBlank() && journey.password.isNotBlank()) {
            irctcIds.save(journey.username, journey.password)
        }
    }

    /**
     * Persist-then-allow-back (master audit P1 "empty-form reopen"): editor
     * edits are memory-only until Save, while Create pre-persists a bare
     * shell — backing out without saving left the shell behind, so reopening
     * showed an empty form. Returns true only when the on-screen profile is
     * durably saved (re-persists once if edits landed mid-save).
     */
    suspend fun saveForBackNavigation(): Boolean {
        if (!editable()) return false
        repeat(2) {
            val (snapshot, saved, _) = persistProfileAndVerify()
            if (saved == null) {
                _state.update {
                    it.copy(toast = "Could not save the form — changes are still on screen")
                }
                return false
            }
            boundKey = saved.id
            val landed = _state.value.profile == snapshot
            _state.update { s ->
                s.copy(profile = profileAfterSave(snapshot, saved), isEditMode = true)
            }
            if (landed) return true
        }
        return _state.value.profile.id == boundKey
    }

    fun saveWithQuotaInfo() = save(showQuotaInfo = true)

    fun save(showQuotaInfo: Boolean = false) = viewModelScope.launch {
        if (!editable()) return@launch
        val (snapshot, saved, errors) = persistProfileAndVerify()
        if (saved == null) {
            _state.update {
                it.copy(
                    errors = listOf("Could not save the form — stored data could not be written"),
                    toast = "Save failed — your changes are still on screen"
                )
            }
            return@launch
        }
        boundKey = saved.id
        val quotaInfo = if (showQuotaInfo && errors.isEmpty()) checkQuotaBookingStartInfo(saved) else null
        _state.update { s ->
            val untouched = s.profile == snapshot
            s.copy(
                profile = profileAfterSave(snapshot, saved),
                isEditMode = true,
                errors = if (untouched) errors else s.errors,
                quotaInfoMessage = quotaInfo,
                pendingBookingId = null,
                toast = when {
                    !untouched -> "Form saved — newer edits are not saved yet"
                    errors.isEmpty() -> "Form saved successfully"
                    else -> "Form saved — ${errors.size} field(s) need attention"
                }
            )
        }
    }

    fun saveAndSearch() = viewModelScope.launch {
        if (!editable()) return@launch
        val (snapshot, saved, errors) = persistProfileAndVerify()
        if (saved == null) {
            _state.update { it.copy(toast = "Could not save form before search") }
            return@launch
        }
        boundKey = saved.id
        _state.update { it.copy(profile = profileAfterSave(snapshot, saved), isEditMode = true, errors = errors) }
        _navEvent.value = "availability/${saved.id}"
    }

    fun requestBookNow() = bookNow(showQuotaInfo = true, checkTatkalWait = false)

    fun startBooking() = bookNow(showQuotaInfo = false, checkTatkalWait = true)

    fun confirmQuotaBooking() {
        val id = _state.value.pendingBookingId ?: return
        _state.update { it.copy(quotaInfoMessage = null, pendingBookingId = null) }
        _navEvent.value = "booking/$id"
    }

    fun dismissQuotaInfo() {
        _state.update { it.copy(quotaInfoMessage = null, pendingBookingId = null) }
    }

    fun confirmTatkalWaitBooking() {
        val id = _state.value.pendingTatkalBookingId ?: return
        _state.update { it.copy(tatkalWaitMessage = null, pendingTatkalBookingId = null) }
        _navEvent.value = "booking/$id"
    }

    fun dismissTatkalWait() {
        _state.update { it.copy(tatkalWaitMessage = null, pendingTatkalBookingId = null) }
    }

    fun checkQuotaBookingStartInfo(
        profile: BookingProfile = _state.value.profile,
        now: java.time.LocalDateTime = java.time.LocalDateTime.now()
    ): String? {
        val journeyDate = Validation.parseDate(profile.journey.date) ?: return null
        val qCode = com.quickbooking.app.data.model.quotaCode(profile.journey.quota)
        val cls = profile.journey.travelClass.trim().uppercase(java.util.Locale.ROOT)
        val startDateTime = when (qCode) {
            "TQ", "PT" -> {
                val hour = if (cls in setOf("SL", "FC", "2S")) 11 else 10
                journeyDate.minusDays(1).atTime(hour, 0)
            }
            else -> journeyDate.minusDays(60).atTime(8, 0)
        }
        if (!startDateTime.isBefore(now)) return null
        val fmt = java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy", java.util.Locale.ENGLISH)
        val quotaLabel = com.quickbooking.app.data.model.quotaDisplayName(profile.journey.quota)
            .substringBefore(" (")
            .lowercase(java.util.Locale.ROOT)
            .replaceFirstChar { it.uppercaseChar() }
        return "Booking for this train and route in $quotaLabel quota was already started on ${startDateTime.toLocalDate().format(fmt)}."
    }

    fun bookNow(
        showQuotaInfo: Boolean = false,
        checkTatkalWait: Boolean = false
    ) = viewModelScope.launch {
        if (!editable()) return@launch
        val (snapshot, saved, errors) = persistProfileAndVerify()
        if (saved == null) {
            _state.update {
                it.copy(
                    errors = listOf("Could not save form before booking"),
                    toast = "Could not save form before booking"
                )
            }
            return@launch
        }
        boundKey = saved.id
        val sanitizedTrain = saved.journey.trainNumber.trim()
        if (sanitizedTrain.equals("SEARCH", ignoreCase = true) || !isValidTrainNumber(sanitizedTrain)) {
            val cleaned = if (sanitizedTrain.equals("SEARCH", ignoreCase = true)) {
                val fixed = saved.copy(journey = saved.journey.copy(trainNumber = ""))
                store.upsert(fixed) ?: saved
            } else {
                saved
            }
            _state.update {
                it.copy(
                    profile = profileAfterSave(snapshot, cleaned),
                    isEditMode = true,
                    errors = errors + "Select a live train first before opening WebView booking",
                    toast = "Select a live train first"
                )
            }
            if (errors.none { it.contains("From station") || it.contains("To station") || it.contains("Select a valid") || it.contains("date") }) {
                _navEvent.value = "availability/${cleaned.id}"
            }
            return@launch
        }
        if (errors.isNotEmpty()) {
            _state.update {
                it.copy(
                    profile = profileAfterSave(snapshot, saved),
                    isEditMode = true,
                    errors = errors,
                    toast = "Fix ${errors.size} validation issue(s) before booking"
                )
            }
            return@launch
        }
        if (checkTatkalWait) {
            val waitMsg = BookingOptions.tatkalLogoutWarningIfNeeded(
                saved.journey.travelClass,
                saved.journey.quota
            )
            if (waitMsg != null) {
                _state.update {
                    it.copy(
                        profile = profileAfterSave(snapshot, saved),
                        isEditMode = true,
                        errors = emptyList(),
                        tatkalWaitMessage = waitMsg,
                        pendingTatkalBookingId = saved.id
                    )
                }
                return@launch
            }
        }
        if (showQuotaInfo) {
            val info = checkQuotaBookingStartInfo(saved)
            if (info != null) {
                _state.update {
                    it.copy(
                        profile = profileAfterSave(snapshot, saved),
                        isEditMode = true,
                        errors = emptyList(),
                        quotaInfoMessage = info,
                        pendingBookingId = saved.id
                    )
                }
                return@launch
            }
        }
        _state.update {
            it.copy(
                profile = profileAfterSave(snapshot, saved),
                isEditMode = true,
                errors = emptyList(),
                quotaInfoMessage = null,
                pendingBookingId = null,
                tatkalWaitMessage = null,
                pendingTatkalBookingId = null
            )
        }
        _navEvent.value = "booking/${saved.id}"
    }
}
