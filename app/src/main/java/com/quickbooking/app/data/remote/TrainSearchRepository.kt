package com.quickbooking.app.data.remote

import com.quickbooking.app.data.model.Availability
import com.quickbooking.app.data.model.TrainSearchForm

class TrainSearchRepository(
    private val trains: TrainRepository
) {
    suspend fun search(form: TrainSearchForm): Result<List<Availability>> {
        return when (val result = trains.search(form)) {
            is SearchResult.Success -> Result.success(result.trains)
            is SearchResult.Error -> Result.failure(IllegalStateException(result.message))
        }
    }
}
