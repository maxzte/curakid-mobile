package com.misterio.core.domain.usecase

import com.misterio.core.domain.repository.MeasurementRepository
import java.util.UUID
import javax.inject.Inject

class AddMeasurementUseCase @Inject constructor(
    private val repository: MeasurementRepository
) {
    suspend operator fun invoke(
        childId: UUID,
        weight: Double?,
        height: Double?,
        headCirc: Double?,
    ): Result<Unit> {
        val provided = listOfNotNull(weight, height, headCirc)
        if (provided.none { it.isFinite() && it > 0.0 }) {
            return Result.failure(IllegalArgumentException("At least one measurement must be greater than zero"))
        }
        if (provided.any { !it.isFinite() || it <= 0.0 }) {
            return Result.failure(IllegalArgumentException("Measurements must be greater than zero"))
        }

        return repository.addMeasurement(childId, weight, height, headCirc)
    }
}
