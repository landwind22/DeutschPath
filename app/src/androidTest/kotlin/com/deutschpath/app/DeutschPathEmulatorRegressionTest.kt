package com.deutschpath.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeutschPathEmulatorRegressionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun waitForText(text: String, substring: Boolean = false, timeoutMs: Long = 20_000L) {
        composeRule.waitUntil(timeoutMillis = timeoutMs) {
            composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForGone(text: String, substring: Boolean = false, timeoutMs: Long = 15_000L) {
        composeRule.waitUntil(timeoutMillis = timeoutMs) {
            composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun coldSeed_fullNavigation_lesson_guidebook_review_story_roleplay_and_packLifecycle() {
        verifyRoadmapAndLessonFlow()
        verifyGuidebookFlow()
        verifyReviewDictionaryFlow()
        verifyStoryCompletionPersists()
        verifyRoleplayMultiTurnFlow()
        verifyOptionalPackInstallAndRemove()
    }

    private fun verifyRoadmapAndLessonFlow() {
        waitForText("Unit 1 · Hallo & Willkommen")
        composeRule.onNodeWithText("DeutschPath").assertIsDisplayed()
        composeRule.onNodeWithText("Section 1: Rookie", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Unit 1 · Hallo & Willkommen").assertIsDisplayed()

        val firstRunNodes = composeRule.onAllNodesWithText("Start Lesson 1", substring = true).fetchSemanticsNodes()
        if (firstRunNodes.isNotEmpty()) {
            composeRule.onAllNodesWithText("Start Lesson 1", substring = true).onFirst().performClick()
        } else {
            composeRule.onNodeWithText("Unit 1 · Hallo & Willkommen").performClick()
            waitForText("Hello & Introductions")
            composeRule.onAllNodesWithText("Hello & Introductions").onFirst().performClick()
        }
        waitForText("1 of 5", substring = true)
        composeRule.onNodeWithContentDescription("Exit lesson").performClick()
        waitForGone("1 of 5", substring = true)
        waitForText("Unit 1 · Hallo & Willkommen")
    }

    private fun verifyGuidebookFlow() {
        val collapsedNodes = composeRule.onAllNodesWithContentDescription("Open guidebook for Greetings & First Steps")
            .fetchSemanticsNodes()
        if (collapsedNodes.isNotEmpty()) {
            composeRule.onNodeWithContentDescription("Open guidebook for Greetings & First Steps").performClick()
        } else {
            composeRule.onNodeWithText("Guidebook").performClick()
        }
        waitForText("Learning Objectives")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForGone("Learning Objectives")
        waitForText("Unit 1 · Hallo & Willkommen")
    }

    private fun verifyReviewDictionaryFlow() {
        composeRule.onNodeWithText("Review").performClick()
        waitForText("Review & Dictionary")
        composeRule.onAllNodesWithText("Dictionary (", substring = true).onFirst().performClick()
        waitForText("Search German, English, or IPA")
        composeRule.onNodeWithText("Search German, English, or IPA").performClick()
        composeRule.onNodeWithText("Search German, English, or IPA").performTextInput("Kaffee")
        composeRule.waitUntil(timeoutMillis = 20_000L) {
            composeRule.onAllNodesWithContentDescription("Hear der Kaffee").fetchSemanticsNodes().isNotEmpty()
        }
        val addNodes = composeRule.onAllNodesWithContentDescription("Add Kaffee to SRS deck").fetchSemanticsNodes()
        if (addNodes.isNotEmpty()) {
            composeRule.onAllNodesWithContentDescription("Add Kaffee to SRS deck").onFirst().performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithContentDescription("Add Kaffee to SRS deck").fetchSemanticsNodes().isEmpty() &&
                    composeRule.onAllNodesWithContentDescription("In SRS deck").fetchSemanticsNodes().isNotEmpty()
            }
        } else {
            assertTrue(composeRule.onAllNodesWithContentDescription("In SRS deck").fetchSemanticsNodes().isNotEmpty())
        }
        composeRule.onAllNodesWithText("SRS (", substring = true).onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("SRS (0)").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Show answer").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("SRS (1)").fetchSemanticsNodes().isNotEmpty()) {
            waitForText("der Kaffee")
        }
    }

    private fun verifyStoryCompletionPersists() {
        composeRule.onNodeWithText("Practice").performClick()
        waitForText("Practice Hub")
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Reading Stories"))
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Im Treppenhaus — Neue Nachbarn", substring = true))
        composeRule.onAllNodesWithText("Im Treppenhaus — Neue Nachbarn", substring = true).onFirst().performClick()
        waitForText("Comprehension Check")
        val completeMatcher = hasText("Complete Story", substring = true) or hasText("Re-read complete", substring = true)
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(completeMatcher)
        composeRule.onAllNodes(completeMatcher).onFirst().performClick()
        waitForGone("Comprehension Check")
        val completedStoryMatcher = hasText("Im Treppenhaus — Neue Nachbarn", substring = true) and
            hasContentDescription("Story completed")
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodes(completedStoryMatcher).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(completedStoryMatcher).onFirst().assertIsDisplayed()
    }

    private fun verifyRoleplayMultiTurnFlow() {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Im Café bestellen"))
        composeRule.onNodeWithText("Im Café bestellen").performClick()
        waitForText("Guten Tag! Was möchten Sie trinken?")
        composeRule.onNodeWithText("Ich möchte einen Kaffee, bitte.").performClick()
        waitForText("Sehr gern!", substring = true)
        composeRule.onNodeWithText("Haben Sie auch Kuchen?").performClick()
        waitForText("Apfelkuchen", substring = true)
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForGone("Guten Tag! Was möchten Sie trinken?")
        waitForText("Im Café bestellen")
    }

    private fun verifyOptionalPackInstallAndRemove() {
        val packTitle = "Traveler: A1–A2 Bridge (Unit 6)"
        val removeDesc = "Remove $packTitle"

        composeRule.onNodeWithText("Profile").performClick()
        waitForText("Profile & Offline Lab")
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("6 GB RAM & On-Device AI Governor"))
        composeRule.onNodeWithText("6 GB RAM & On-Device AI Governor").assertIsDisplayed()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(packTitle))

        var installedByTest = false
        var primaryFailure: Throwable? = null
        try {
            if (composeRule.onAllNodesWithContentDescription(removeDesc).fetchSemanticsNodes().isEmpty()) {
                composeRule.onAllNodesWithText("Install").onFirst().performClick()
                installedByTest = true
                composeRule.waitUntil(timeoutMillis = 20_000L) {
                    composeRule.onAllNodesWithContentDescription(removeDesc).fetchSemanticsNodes().isNotEmpty()
                }
            }
            composeRule.onNodeWithText("Path").performClick()
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Unit 6", substring = true))
            composeRule.onAllNodesWithText("Unit 6", substring = true).onFirst().assertIsDisplayed()
        } catch (t: Throwable) {
            primaryFailure = t
            throw t
        } finally {
            if (installedByTest) {
                try {
                    composeRule.onNodeWithText("Profile").performClick()
                    waitForText("Profile & Offline Lab")
                    composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(packTitle))
                    composeRule.waitUntil(timeoutMillis = 20_000L) {
                        composeRule.onAllNodesWithContentDescription(removeDesc).fetchSemanticsNodes().isNotEmpty() ||
                            composeRule.onAllNodesWithText("Install").fetchSemanticsNodes().isNotEmpty()
                    }
                    if (composeRule.onAllNodesWithContentDescription(removeDesc).fetchSemanticsNodes().isNotEmpty()) {
                        composeRule.onNodeWithContentDescription(removeDesc).performClick()
                        waitForText("Install")
                    }
                } catch (cleanupError: Throwable) {
                    if (primaryFailure == null) throw cleanupError else primaryFailure.addSuppressed(cleanupError)
                }
            }
        }
    }
}
