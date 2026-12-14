package com.quickbooking.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quickbooking.app.data.model.Station
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class StationRepository(
    private val appContext: Context?
) {
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _stations = MutableStateFlow<List<Station>>(emptyList())
    val stations: StateFlow<List<Station>> = _stations.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    @Volatile
    private var snapshot: List<Station> = emptyList()

    @Volatile
    private var codeIndex: Map<String, Station> = emptyMap()

    private val loadJob: Job? = if (appContext != null) {
        scope.launch { runCatching { loadLocal() } }
    } else {
        null
    }

    suspend fun awaitLoaded() {
        loadJob?.join()
    }

    /** Loads stations from an explicit JSON string (useful for JVM tests and preloading). */
    fun loadFromJson(json: String) {
        val listType = object : TypeToken<List<Station>>() {}.type
        val raw: List<Station> = gson.fromJson(json, listType) ?: emptyList()
        val clean = raw
            .map { Station(code = it.code.trim().uppercase(Locale.ROOT), name = it.name.trim()) }
            .filter { it.code.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { it.code }
        codeIndex = clean.associateBy { it.code }
        snapshot = clean
        _stations.value = clean
        _loaded.value = true
    }

    private fun loadLocal() {
        val ctx = appContext ?: return
        val json = ctx.assets.open(ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        loadFromJson(json)
    }

    fun find(code: String): Station? =
        codeIndex[code.trim().uppercase(Locale.ROOT)]

    /**
     * Ranks station search results strictly across the entire dataset:
     * 1. Exact station code match (e.g. "tna" -> THANE - TNA #1)
     * 2. Station code starts-with match
     * 3. Station name starts-with match
     * 4. Contains match (fallback)
     */
    fun search(query: String, limit: Int = 12): List<Station> {
        val raw = query.trim().uppercase(Locale.ROOT)
        if (raw.isEmpty()) return snapshot.take(limit)

        // If the query already looks like "NAME - CODE", rank using the extracted code too.
        val codeToken = if (raw.contains(" - ")) raw.substringAfterLast(" - ").trim() else raw
        val nameToken = if (raw.contains(" - ")) raw.substringBeforeLast(" - ").trim() else raw

        val exactCode = ArrayList<Station>(2)
        val prefixCode = ArrayList<Station>()
        val nameStarts = ArrayList<Station>()
        val containsMatch = ArrayList<Station>()

        codeIndex[codeToken]?.let { exactCode += it }

        for (st in snapshot) {
            val code = st.code
            val name = st.name.uppercase(Locale.ROOT)
            when {
                code == raw || (codeToken.isNotEmpty() && code == codeToken) -> {
                    if (exactCode.none { it.code == code }) exactCode += st
                }
                code.startsWith(raw) || (codeToken.length >= 2 && code.startsWith(codeToken)) -> {
                    prefixCode += st
                }
                name.startsWith(raw) || (nameToken.length >= 2 && name.startsWith(nameToken)) -> {
                    nameStarts += st
                }
                code.contains(raw) || name.contains(raw) -> containsMatch += st
            }
        }

        prefixCode.sortWith(compareBy<Station> { it.code.length }.thenBy { it.code })
        nameStarts.sortWith(compareBy<Station> { it.name.length }.thenBy { it.name })
        containsMatch.sortWith(compareBy<Station> { it.name }.thenBy { it.code })

        return (exactCode + prefixCode + nameStarts + containsMatch)
            .distinctBy { it.code }
            .take(limit)
    }

    suspend fun searchOnIo(query: String, limit: Int = 12): List<Station> =
        withContext(Dispatchers.IO) {
            if (snapshot.isEmpty() && appContext != null) {
                runCatching { loadLocal() }
            }
            search(query, limit)
        }

    companion object {
        private const val ASSET = "stations.json"
    }
}
