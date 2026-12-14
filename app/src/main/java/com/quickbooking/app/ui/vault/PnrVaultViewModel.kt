package com.quickbooking.app.ui.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quickbooking.app.data.local.PnrVaultStore
import com.quickbooking.app.data.model.PnrRecord
import com.quickbooking.app.data.remote.PnrStatusApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PnrVaultViewModel(
    private val store: PnrVaultStore,
    private val api: PnrStatusApi = PnrStatusApi()
) : ViewModel() {

    val records: StateFlow<List<PnrRecord>> = store.records
    val isLoaded: StateFlow<Boolean> = store.isLoaded
    val storageError: StateFlow<String?> = store.storageError

    private val _refreshingPnrs = MutableStateFlow<Set<String>>(emptySet())
    val refreshingPnrs: StateFlow<Set<String>> = _refreshingPnrs.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _noticeIsError = MutableStateFlow(false)
    val noticeIsError: StateFlow<Boolean> = _noticeIsError.asStateFlow()

    /** 1-tap live refresh for one record: fetches, then updates status/chart/lastCheckedAt. */
    fun refresh(record: PnrRecord) {
        val pnr = record.pnr.filter { it.isDigit() }
        if (pnr.isBlank()) return
        if (pnr in _refreshingPnrs.value) return
        viewModelScope.launch {
            _refreshingPnrs.value = _refreshingPnrs.value + pnr
            try {
                val result = api.fetchPnrStatus(pnr)
                result.fold(
                    onSuccess = { info ->
                        val updated = store.updateStatus(
                            pnr = pnr,
                            status = info.status,
                            chartStatus = info.chartStatus,
                            checkedAt = System.currentTimeMillis()
                        )
                        _noticeIsError.value = updated == null
                        _notice.value = if (updated != null) {
                            "PNR $pnr: ${info.status}" +
                                info.chartStatus.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                        } else {
                            "PNR $pnr refreshed but could not be saved"
                        }
                    },
                    onFailure = { ex ->
                        _noticeIsError.value = true
                        _notice.value = ex.message ?: "Could not refresh PNR $pnr"
                    }
                )
            } finally {
                _refreshingPnrs.value = _refreshingPnrs.value - pnr
            }
        }
    }

    fun delete(pnr: String) {
        viewModelScope.launch {
            val ok = store.delete(pnr)
            _noticeIsError.value = !ok
            _notice.value = if (ok) "Removed PNR from vault" else "Delete failed"
        }
    }

    fun consumeNotice() {
        _notice.value = null
    }
}
