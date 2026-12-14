package com.quickbooking.app

import androidx.compose.ui.text.TextRange
import com.quickbooking.app.data.local.StationRepository
import com.quickbooking.app.data.model.Station
import com.quickbooking.app.ui.profile.StationInputCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StationSearchAndCursorTest {

    private fun loadRealStationsRepo(): StationRepository {
        val candidates = listOf(
            File("src/main/assets/stations.json"),
            File("app/src/main/assets/stations.json"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/app/src/main/assets/stations.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate stations.json for test")
        return StationRepository(null).apply {
            loadFromJson(file.readText(Charsets.UTF_8))
        }
    }

    @Test
    fun exactStationCodeTnaRanksFirstInRealDataset() {
        val repo = loadRealStationsRepo()
        for (query in listOf("tna", " tna ", "TNA")) {
            val results = repo.search(query, limit = 8)
            assertTrue("Expected TNA search results for '$query'", results.isNotEmpty())
            assertEquals("Exact station code TNA must rank #1 for '$query'", "TNA", results.first().code)
            assertEquals("THANE - TNA", results.first().display())
        }
        assertNotNull(repo.find("tna"))
    }

    @Test
    fun strictFourTierRankingOrderIsRespected() {
        val json = """
            [
              {"code": "XXTN", "name": "ABCTNA JUNCTION"},
              {"code": "BCTN", "name": "TNA NAGAR"},
              {"code": "TNAB", "name": "TNABAGH"},
              {"code": "TNA", "name": "THANE"}
            ]
        """.trimIndent()
        val repo = StationRepository(null).apply { loadFromJson(json) }

        val ranked = repo.search("tna", limit = 10)
        assertEquals(listOf("TNA", "TNAB", "BCTN", "XXTN"), ranked.map { it.code })
    }

    @Test
    fun stationCursorMovesToEndOnSelectionAndProgrammaticUpdates() {
        val lonavala = Station(code = "LNL", name = "LONAVALA")
        val selected = StationInputCursor.applySelection(lonavala)

        assertEquals("LONAVALA - LNL", selected.text)
        assertEquals(TextRange(14, 14), selected.selection)
        assertEquals(selected.text.length, selected.selection.start)
        assertEquals(selected.text.length, selected.selection.end)
        assertNull(selected.composition)

        val updated = StationInputCursor.withCursorAtEnd("THANE - TNA")
        assertEquals(TextRange("THANE - TNA".length), updated.selection)
        assertNull(updated.composition)
    }
}
