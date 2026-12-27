package com.flixclusive.feature.mobile.search.component.filter

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.flixclusive.core.presentation.mobile.theme.FlixclusiveTheme
import com.flixclusive.provider.filter.Filter
import com.flixclusive.provider.filter.FilterGroup
import com.flixclusive.provider.filter.FilterList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import strikt.api.expectThat
import strikt.assertions.isEqualTo

@RunWith(AndroidJUnit4::class)
class FilterBottomSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun showSheet(filter: Filter<*>) {
        var filters by mutableStateOf(FilterList(FilterGroup(filter.name, filter)))

        composeRule.setContent {
            val current by remember { derivedStateOf { FilterList(filters.toList()) } }

            FlixclusiveTheme {
                FilterBottomSheet(
                    filters = { current[0] },
                    onUpdateFilters = { filters = current },
                    onDismissRequest = {},
                )
            }
        }
    }

    @Test
    fun tappingASortOptionTwiceFlipsItsDirection() {
        val sort = Filter.Sort("Sort by", listOf("Rating", "Year"), Filter.Sort.Selection(0, false))
        showSheet(sort)

        composeRule.onNodeWithText("Year").performClick()
        composeRule.waitForIdle()
        expectThat(sort.state).isEqualTo(Filter.Sort.Selection(1, false))

        composeRule.onNodeWithText("Year").performClick()
        composeRule.waitForIdle()
        expectThat(sort.state).isEqualTo(Filter.Sort.Selection(1, true))

        composeRule.onNodeWithText("Year").performClick()
        composeRule.waitForIdle()
        expectThat(sort.state).isEqualTo(Filter.Sort.Selection(1, false))
    }

    @Test
    fun aSelectedRadioOptionIsShownRightAway() {
        showSheet(Filter.Select("Type", listOf("Movies", "Shows")))

        composeRule.onNodeWithText("Shows").performClick()

        composeRule.onAllNodes(isSelectable())[1].assertIsSelected()
    }

    @Test
    fun aCheckboxCanBeToggledBackAndForth() {
        showSheet(Filter.CheckBox("Subtitled"))

        composeRule.onNodeWithText("Subtitled").performClick()
        composeRule.onNode(isToggleable()).assertIsOn()

        composeRule.onNodeWithText("Subtitled").performClick()
        composeRule.onNode(isToggleable()).assertIsOff()
    }
}
