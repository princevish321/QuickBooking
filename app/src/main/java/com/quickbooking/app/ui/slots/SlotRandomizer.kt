package com.quickbooking.app.ui.slots

import com.quickbooking.app.data.local.SlotConfigStore
import com.quickbooking.app.data.model.DeviceProfileGenerator
import com.quickbooking.app.data.model.ProxyPoolParser
import com.quickbooking.app.data.model.SlotRandomizePlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RandomizeSummary(
    val devicesRandomized: Int,
    val proxiesAssigned: Int,
    val fromPool: Int,
    val fromFetched: Int
)

/**
 * Applies a [SlotRandomizePlan] to all 4 slots: fresh distinct device seeds
 * with pendingReset=true (storage wiped on next slot open) and distinct
 * proxies — shuffled from the saved Proxy Pool first, topped up with live
 * tested public proxies when the pool is short. Runs entirely on IO.
 */
object SlotRandomizer {

    suspend fun randomizeAll(store: SlotConfigStore): RandomizeSummary =
        withContext(Dispatchers.IO) {
            store.awaitLoad()
            val pool = ProxyPoolParser.parseMultiline(store.cachedProxyPool())
                .distinctBy { ProxyPoolParser.key(it) }
            // Distinct healthy proxies for every slot: saved pool first,
            // topped up with live IRCTC-verified fetched proxies when the
            // pool is short (previously pool-only assignment reported
            // "0 proxies assigned" whenever the pool was empty). Fetched
            // entries are Akamai-checked by PublicProxyFetcher, so slots
            // never silently share one exit IP via an untested free proxy.
            val fetched = if (pool.size >= 4) {
                emptyList()
            } else {
                runCatching {
                    PublicProxyFetcher.fetchWorking(count = 4 - pool.size)
                }.getOrDefault(emptyList())
                    .filter { candidate ->
                        pool.none { ProxyPoolParser.key(it) == ProxyPoolParser.key(candidate) }
                    }
            }
            val plan = SlotRandomizePlan.plan(
                baseSeed = DeviceProfileGenerator.randomSeed(),
                pool = pool,
                fetched = fetched
            )
            var assigned = 0
            var fromPool = 0
            var fromFetched = 0
            for (assignment in plan) {
                val current = store.cached(assignment.slot)
                val proxy = assignment.proxy
                if (proxy != null) {
                    assigned++
                    if (proxy in pool) fromPool++ else fromFetched++
                }
                store.save(
                    current.copy(
                        deviceSeed = assignment.deviceSeed,
                        pendingDeviceReset = true,
                        proxy = proxy ?: current.proxy
                    )
                )
            }
            RandomizeSummary(
                devicesRandomized = plan.size,
                proxiesAssigned = assigned,
                fromPool = fromPool,
                fromFetched = fromFetched
            )
        }
}
