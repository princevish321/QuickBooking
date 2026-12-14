package com.quickbooking.app.data.local

import android.content.Context
import com.quickbooking.app.data.model.TrainInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

import java.util.Locale

class TrainCatalogRepository(
    private val appContext: Context? = null,
    initialTrains: List<TrainInfo> = emptyList()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var numberIndex: Map<String, TrainInfo> =
        initialTrains.associateBy { it.number.uppercase(Locale.ROOT) }

    private val _trains = MutableStateFlow(initialTrains)
    val trains: StateFlow<List<TrainInfo>> = _trains.asStateFlow()

    private val _loaded = MutableStateFlow(initialTrains.isNotEmpty() || appContext == null)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val loadJob: Job? = if (appContext != null && initialTrains.isEmpty()) {
        scope.launch { runCatching { load() } }
    } else {
        null
    }

    suspend fun awaitLoaded() {
        loadJob?.join()
    }

    private fun load() {
        val ctx = appContext ?: return
        val raw = ctx.assets.open(ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val regex = Regex("\"([^\"]+)\"")
        val parsed = regex.findAll(raw).mapNotNull { match ->
            val entry = match.groupValues[1]
            val idx = entry.indexOf(" - ")
            if (idx <= 0) return@mapNotNull null
            val number = entry.substring(0, idx).trim()
            val name = entry.substring(idx + 3).trim()
            TrainInfo(number = number, name = name)
        }.distinctBy { it.number }.toList()
        _trains.value = parsed
        numberIndex = parsed.associateBy { it.number.uppercase(Locale.ROOT) }
        _loaded.value = true
    }

    fun find(number: String): TrainInfo? {
        val clean = number.trim().substringBefore(" - ").trim()
        if (clean.isEmpty()) return null
        return numberIndex[clean.uppercase(Locale.ROOT)]
    }

    fun search(query: String, limit: Int = 15): List<TrainInfo> {
        val raw = query.trim().uppercase(Locale.ROOT)
        val source = _trains.value
        if (raw.isEmpty()) return source.take(limit)
        val parts = if (raw.contains(" - ")) {
            listOf(raw.substringBefore(" - ").trim(), raw.substringAfterLast(" - ").trim())
        } else {
            listOf(raw)
        }
        val numToken = parts.firstOrNull { it.isNotEmpty() && it.all { c -> c.isDigit() } } ?: raw
        val nameToken = parts.firstOrNull { it.any { c -> c.isLetter() } } ?: raw

        val exactNum = ArrayList<TrainInfo>(2)
        val prefixNum = ArrayList<TrainInfo>()
        val prefixName = ArrayList<TrainInfo>()
        val containsMatch = ArrayList<TrainInfo>()

        for (t in source) {
            val num = t.number.uppercase(Locale.ROOT)
            val name = t.name.uppercase(Locale.ROOT)
            when {
                num == raw || (numToken.isNotEmpty() && num == numToken) -> exactNum += t
                num.startsWith(raw) || (numToken.length >= 2 && num.startsWith(numToken)) -> prefixNum += t
                name.startsWith(raw) || (nameToken.length >= 2 && name.startsWith(nameToken)) -> prefixName += t
                num.contains(raw) || name.contains(raw) -> containsMatch += t
            }
        }

        prefixNum.sortBy { it.number }
        prefixName.sortBy { it.name }
        containsMatch.sortBy { it.number }

        return (exactNum + prefixNum + prefixName + containsMatch)
            .distinctBy { it.number }
            .take(limit)
    }

    companion object {
        private const val ASSET = "trains.txt"
    }
}
