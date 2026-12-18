package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.data.curriculum.CurriculumCourse
import com.example.data.curriculum.CurriculumModule
import com.example.data.curriculum.CurriculumRepository
import com.example.data.local.TopicEntity
import com.example.data.studytools.AcademicContext
import com.example.ui.screens.CurriculumTopicSelectorDialog
import com.example.ui.theme.SageTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class CurriculumTopicSelectorDialogTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleTopics(): List<TopicEntity> = listOf(
        TopicEntity(id = 1L, title = "Data Structures & Algorithms", mode = "LEARNING"),
        TopicEntity(id = 2L, title = "Neural Networks & Backpropagation", mode = "SOCRATIC")
    )

    @Test
    fun curriculumDialog_displaysCleanHierarchyAndNoOverlaps() {
        val repo = CurriculumRepository(ApplicationProvider.getApplicationContext())
        val courses = repo.getCoursesForSemester("cse_aiml", 3)
        assertTrue("Expected CSE AI&ML Semester 3 courses", courses.isNotEmpty())
        val firstCourse = courses.first()

        var dismissed = false
        var selectedCourse: CurriculumCourse? = null
        var selectedModule: CurriculumModule? = null

        composeTestRule.setContent {
            SageTheme {
                // Busy underlying screen to confirm visual isolation
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1030))
                        .padding(16.dp)
                ) {
                    Column {
                        repeat(12) { idx ->
                            Text(
                                text = "UNDERLYING CHAT MESSAGE #$idx - SHOULD NOT BLEED THROUGH DIALOG",
                                color = Color.White,
                                fontSize = 18.sp
                            )
                        }
                    }

                    CurriculumTopicSelectorDialog(
                        curriculumRepository = repo,
                        allTopics = sampleTopics(),
                        activeTopicId = 1L,
                        activeAcademicContext = AcademicContext(
                            department = "CSE (AI & ML)",
                            semester = 3,
                            courseCode = firstCourse.code,
                            courseName = firstCourse.title,
                            module = firstCourse.modules.firstOrNull()?.title.orEmpty()
                        ),
                        onSelectCurriculumTopic = { c, m, _ ->
                            selectedCourse = c
                            selectedModule = m
                        },
                        onSelectExistingTopic = {},
                        onCreateCustomTopic = { _, _ -> },
                        onDeleteTopic = {},
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        // Verify header, tabs, search, filters, and first course are displayed
        composeTestRule.onNodeWithText("Select Study Topic").assertIsDisplayed()
        composeTestRule.onNodeWithTag("close_topic_selector_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tab_curriculum_syllabus").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tab_custom_topics").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curriculum_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("department_filter_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("semester_filter_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("course_card_${firstCourse.code}").assertExists()
        composeTestRule.onNodeWithText(firstCourse.title).assertIsDisplayed()

        // Geometry check 1: Header title must not overlap Close button
        val titleBounds = composeTestRule.onNodeWithText("Select Study Topic").getUnclippedBoundsInRoot()
        val closeBounds = composeTestRule.onNodeWithTag("close_topic_selector_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Title right (${titleBounds.right}) must not overlap Close button left (${closeBounds.left})",
            titleBounds.right <= closeBounds.left
        )

        // Geometry check 2: Search input must not be squished below Material 3 height
        val searchBounds = composeTestRule.onNodeWithTag("curriculum_search_input").getUnclippedBoundsInRoot()
        assertTrue(
            "Search input height (${searchBounds.height}) should be >= 52dp",
            searchBounds.height >= 52.dp
        )

        // Geometry check 3: Course title Text must not overlap expand button
        val courseTitleBounds = composeTestRule
            .onNodeWithText(firstCourse.title, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val expandBounds = composeTestRule
            .onNodeWithTag("course_expand_${firstCourse.code}", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Course title right (${courseTitleBounds.right}) must not overlap expand control left (${expandBounds.left})",
            courseTitleBounds.right <= expandBounds.left
        )

        // Capture visual screenshot of expanded default dialog over busy underlying screen
        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "build/outputs/roborazzi/topic_selector_pixel8_expanded.png"
        )

        // Collapse first course and capture collapsed cards state
        composeTestRule.onNodeWithTag("course_expand_${firstCourse.code}").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "build/outputs/roborazzi/topic_selector_pixel8_collapsed.png"
        )

        // Re-expand and select first module
        composeTestRule.onNodeWithTag("course_expand_${firstCourse.code}").performClick()
        composeTestRule.waitForIdle()
        val firstModule = firstCourse.modules.first()
        composeTestRule.onNodeWithTag("module_item_${firstModule.id}").performClick()
        composeTestRule.waitForIdle()

        assertNotNull(selectedCourse)
        assertEquals(firstCourse.code, selectedCourse?.code)
        assertEquals(firstModule.id, selectedModule?.id)
        assertTrue("Selecting a module should dismiss dialog", dismissed)
    }

    @Test
    fun curriculumDialog_searchAndCustomTopicsAndCloseWorkCleanly() {
        val repo = CurriculumRepository(ApplicationProvider.getApplicationContext())
        var dismissed = false

        composeTestRule.setContent {
            SageTheme {
                CurriculumTopicSelectorDialog(
                    curriculumRepository = repo,
                    allTopics = sampleTopics(),
                    activeTopicId = 1L,
                    activeAcademicContext = null,
                    onSelectCurriculumTopic = { _, _, _ -> },
                    onSelectExistingTopic = {},
                    onCreateCustomTopic = { _, _ -> },
                    onDeleteTopic = {},
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeTestRule.waitForIdle()

        // Search filters courses
        composeTestRule.onNodeWithTag("curriculum_search_input").performTextInput("Data")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SEARCH RESULTS").assertIsDisplayed()

        // Switch to Custom Topics tab and verify layout
        composeTestRule.onNodeWithTag("tab_custom_topics").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("create_custom_topic_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Data Structures & Algorithms").assertIsDisplayed()

        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "build/outputs/roborazzi/topic_selector_pixel8_custom_topics.png"
        )

        // Click close button
        composeTestRule.onNodeWithTag("close_topic_selector_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue("Close button must dismiss dialog", dismissed)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi", sdk = [36])
    fun curriculumDialog_compactScreen_rendersCleanlyWithoutOverlap() {
        val repo = CurriculumRepository(ApplicationProvider.getApplicationContext())
        val firstCourse = repo.getCoursesForSemester("cse_aiml", 3).first()

        composeTestRule.setContent {
            SageTheme {
                CurriculumTopicSelectorDialog(
                    curriculumRepository = repo,
                    allTopics = sampleTopics(),
                    activeTopicId = 1L,
                    activeAcademicContext = AcademicContext(
                        department = "CSE (AI & ML)",
                        semester = 3,
                        courseCode = firstCourse.code
                    ),
                    onSelectCurriculumTopic = { _, _, _ -> },
                    onSelectExistingTopic = {},
                    onCreateCustomTopic = { _, _ -> },
                    onDeleteTopic = {},
                    onDismiss = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Select Study Topic").assertIsDisplayed()
        composeTestRule.onNodeWithTag("course_card_${firstCourse.code}").assertExists()
        composeTestRule.onNodeWithText(firstCourse.title).assertIsDisplayed()

        val titleBounds = composeTestRule.onNodeWithText("Select Study Topic").getUnclippedBoundsInRoot()
        val closeBounds = composeTestRule.onNodeWithTag("close_topic_selector_button").getUnclippedBoundsInRoot()
        assertTrue(titleBounds.right <= closeBounds.left)

        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "build/outputs/roborazzi/topic_selector_compact_360dp.png"
        )
    }
}
