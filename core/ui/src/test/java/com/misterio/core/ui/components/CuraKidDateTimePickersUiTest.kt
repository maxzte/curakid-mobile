package com.misterio.core.ui.components

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.ui.R
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class CuraKidDateTimePickersUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `BirthDateSelectableDates allows today and past and blocks tomorrow`() {
        val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val yesterday = LocalDate.now().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val tomorrow = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        assertTrue(BirthDateSelectableDates.isSelectableDate(today))
        assertTrue(BirthDateSelectableDates.isSelectableDate(yesterday))
        assertFalse(BirthDateSelectableDates.isSelectableDate(tomorrow))
    }

    @Test
    fun `FutureOrTodaySelectableDates allows today and future and blocks yesterday`() {
        val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val yesterday = LocalDate.now().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val tomorrow = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        assertTrue(FutureOrTodaySelectableDates.isSelectableDate(today))
        assertTrue(FutureOrTodaySelectableDates.isSelectableDate(tomorrow))
        assertFalse(FutureOrTodaySelectableDates.isSelectableDate(yesterday))
    }

    @Test
    fun `CuraKidDatePickerDialog confirms selected date and dismisses`() {
        var selected: LocalDate? = null
        var dismissed = false
        val initial = LocalDate.of(2026, 5, 15)

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                CuraKidDatePickerDialog(
                    onDismissRequest = { dismissed = true },
                    onDateSelected = { selected = it },
                    initialDate = initial
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.dialog_confirm)).performClick()
        assertNotNull(selected)
        assertTrue(dismissed)
    }

    @Test
    fun `CuraKidTimePickerDialog confirms selected time and dismisses`() {
        var selected: LocalTime? = null
        var dismissed = false
        val initial = LocalTime.of(14, 30)

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                CuraKidTimePickerDialog(
                    onDismissRequest = { dismissed = true },
                    onTimeSelected = { selected = it },
                    initialTime = initial
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.time_picker_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.dialog_confirm)).performClick()
        assertEquals(initial, selected)
        assertTrue(dismissed)
    }
}
