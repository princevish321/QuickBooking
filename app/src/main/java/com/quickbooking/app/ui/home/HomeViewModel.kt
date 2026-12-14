package com.quickbooking.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Station
import com.quickbooking.app.data.model.defaultDateString
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class HomeViewModel(
    private val store: ProfileStore
) : ViewModel() {

    val savedForms: StateFlow<List<BookingProfile>> = store.profiles
    val isLoaded: StateFlow<Boolean> = store.isLoaded
    val storageError: StateFlow<String?> = store.storageError

    private val _createdFormId = MutableStateFlow<String?>(null)
    val createdFormId: StateFlow<String?> = _createdFormId.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            store.reload()
        }
    }

    fun createForm(
        name: String,
        from: Station? = null,
        to: Station? = null,
        date: String = defaultDateString(),
        travelClass: String = "SL",
        quota: String = "GENERAL (GN)"
    ) {
        viewModelScope.launch {
            val cleanName = name.trim().ifBlank { "New Form" }
            val normDate = Validation.normalizeDateForApi(date).ifBlank { defaultDateString() }
            val profile = BookingProfile(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                journey = Journey(
                    fromCode = from?.code.orEmpty(),
                    fromName = from?.name.orEmpty(),
                    toCode = to?.code.orEmpty(),
                    toName = to?.name.orEmpty(),
                    date = normDate,
                    travelClass = travelClass,
                    quota = quota
                )
            )
            val saved = store.upsert(profile)
            if (saved != null) {
                _createdFormId.value = saved.id
            } else {
                _notice.value = "Could not create form"
            }
        }
    }

    fun duplicateForm(id: String) {
        viewModelScope.launch {
            val copy = store.duplicate(id)
            _notice.value = if (copy != null) "Duplicated '${copy.name}'" else "Duplicate failed"
        }
    }

    fun deleteForm(id: String) {
        viewModelScope.launch {
            val ok = store.delete(id)
            _notice.value = if (ok) "Deleted saved form" else "Delete failed"
        }
    }

    fun consumeCreatedForm() {
        _createdFormId.value = null
    }

    fun consumeNotice() {
        _notice.value = null
    }
}
