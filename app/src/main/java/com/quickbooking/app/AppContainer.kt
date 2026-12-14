package com.quickbooking.app

import android.app.Application
import com.quickbooking.app.data.local.AppLockStore
import com.quickbooking.app.data.local.BackupManager
import com.quickbooking.app.data.local.CryptoBox
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.PassengerLibraryStore
import com.quickbooking.app.data.local.PnrVaultStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.SeatDropStore
import com.quickbooking.app.data.local.SlotConfigStore
import com.quickbooking.app.data.local.StationRepository
import com.quickbooking.app.data.local.TrainCatalogRepository
import com.quickbooking.app.data.remote.TrainRepository
import com.quickbooking.app.data.remote.TrainSearchApi
import com.quickbooking.app.ui.webview.AndroidDownloadsReportSink
import com.quickbooking.app.ui.webview.ReportSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val crypto = CryptoBox()
    val profiles = ProfileStore(application, crypto)
    val irctcIds = IrctcIdStore(application, crypto)
    val passengerLibrary = PassengerLibraryStore(application, crypto)
    val passengerGroups = com.quickbooking.app.data.local.PassengerGroupStore(application, crypto)
    val pnrVault = PnrVaultStore(application, crypto)
    val slotConfigs = SlotConfigStore(application, crypto)
    val appLock = AppLockStore(application)
    val backup = BackupManager(profiles, irctcIds, passengerLibrary)
    val seatDrops = SeatDropStore(application, crypto)
    val stations = StationRepository(application)
    val trainCatalog = TrainCatalogRepository(application)
    val trains = TrainRepository(TrainSearchApi())
    val reportSink: ReportSink = AndroidDownloadsReportSink(application)

    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // Pre-warm encrypted stores and large assets off the main thread so Edit/open flows
        // hit in-memory caches instead of blocking on disk/crypto/JSON parse.
        warmupScope.launch {
            runCatching { profiles.awaitLoad() }
            runCatching { irctcIds.awaitLoad() }
            runCatching { passengerLibrary.awaitLoad() }
            runCatching { passengerGroups.awaitLoad() }
            runCatching { pnrVault.awaitLoad() }
            runCatching { appLock.awaitLoad() }
            runCatching { seatDrops.awaitLoad() }
            runCatching { slotConfigs.awaitLoad() }
            runCatching { stations.awaitLoaded() }
            runCatching { trainCatalog.awaitLoaded() }
        }
    }
}
