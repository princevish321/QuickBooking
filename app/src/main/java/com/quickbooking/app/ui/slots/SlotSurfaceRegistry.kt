package com.quickbooking.app.ui.slots

import java.util.concurrent.ConcurrentHashMap

/** Process-local registry of live surface engines. Each :slotN process holds
 *  exactly one engine (created by its BookingWebViewScreen); the slot's
 *  SlotSurfaceService reads its engine from here to serve the SurfacePackage
 *  to the main-process SlotSurfaceClient. Main-process lookups always miss
 *  (no engines are created there), which is correct: packages are null until
 *  the owning slot process binds. */
object SlotSurfaceRegistry {
    private val engines = ConcurrentHashMap<Int, SurfaceControlViewHostEngine>()

    fun register(engine: SurfaceControlViewHostEngine) {
        engines[engine.slot] = engine
    }

    fun unregister(engine: SurfaceControlViewHostEngine) {
        engines.remove(engine.slot, engine)
    }

    fun engineFor(slot: Int): SurfaceControlViewHostEngine? = engines[slot]
}
