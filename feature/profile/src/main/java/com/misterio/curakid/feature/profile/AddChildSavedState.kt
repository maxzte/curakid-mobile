package com.misterio.curakid.feature.profile

import androidx.lifecycle.SavedStateHandle
import com.misterio.core.domain.model.Gender

internal object AddChildSavedState {
    const val KEY_NAME = "add_child_name"
    const val KEY_BIRTH_DATE = "add_child_birth_date"
    const val KEY_GENDER = "add_child_gender"
    const val KEY_PREMATURE = "add_child_premature"
    const val KEY_WEEKS = "add_child_weeks"
    const val KEY_ALLERGIES = "add_child_allergies"
    const val KEY_CHRONIC = "add_child_chronic"
    const val KEY_PAST = "add_child_past"
    const val KEY_FEATURES = "add_child_features"

    fun restore(handle: SavedStateHandle): AddChildFormState {
        val genderName = handle.get<String>(KEY_GENDER)
        val gender = genderName
            ?.let { raw -> runCatching { Gender.valueOf(raw) }.getOrNull() }
            ?: Gender.MALE

        return AddChildFormState(
            name = handle.get<String>(KEY_NAME) ?: "",
            birthDateMillis = handle.get<Long>(KEY_BIRTH_DATE) ?: 0L,
            gender = gender,
            isPremature = handle.get<Boolean>(KEY_PREMATURE) ?: false,
            gestationalWeeks = handle.get<Int>(KEY_WEEKS) ?: 0,
            allergies = handle.get<ArrayList<String>>(KEY_ALLERGIES)?.toList() ?: emptyList(),
            chronicDiseases = handle.get<ArrayList<String>>(KEY_CHRONIC)?.toList() ?: emptyList(),
            pastDiseases = handle.get<ArrayList<String>>(KEY_PAST)?.toList() ?: emptyList(),
            specialFeatures = handle.get<ArrayList<String>>(KEY_FEATURES)?.toList() ?: emptyList(),
        )
    }

    fun save(handle: SavedStateHandle, state: AddChildFormState) {
        handle[KEY_NAME] = state.name
        handle[KEY_BIRTH_DATE] = state.birthDateMillis
        handle[KEY_GENDER] = state.gender.name
        handle[KEY_PREMATURE] = state.isPremature
        handle[KEY_WEEKS] = state.gestationalWeeks
        handle[KEY_ALLERGIES] = ArrayList(state.allergies)
        handle[KEY_CHRONIC] = ArrayList(state.chronicDiseases)
        handle[KEY_PAST] = ArrayList(state.pastDiseases)
        handle[KEY_FEATURES] = ArrayList(state.specialFeatures)
    }
}
