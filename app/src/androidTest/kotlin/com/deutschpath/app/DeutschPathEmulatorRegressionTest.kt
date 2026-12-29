package com.deutschpath.app

import androidx.compose.ui.test.assertIsDisplayed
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
        waitForText("Unit 1 · Hallo & Willkommen")
    }

    private fun verifyGuidebookFlow() {
        composeRule.onNodeWithText("Unit 1 · Hallo & Willkommen").performClick()
        waitForText("Guidebook")
        composeRule.onNodeWithText("Guidebook").performClick()
        waitForText("Learning Objectives")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForText("Unit 1 · Hallo & Willkommen")
    }

    private fun verifyReviewDictionaryFlow() {
        composeRule.onNodeWithText("Review").performClick()
        waitForText("Review & Dictionary")
        composeRule.onAllNodesWithText("Dictionary (", substring = true).onFirst().performClick()
        waitForText("Search German, English, or IPA")
        composeRule.onNodeWithText("Search German, English, or IPA").performClick()
        composeRule.onNodeWithText("Search German, English, or IPA").performTextInput("Kaffee")
        waitForText("Kaffee")
        val addNodes = composeRule.onAllNodesWithContentDescription("Add Kaffee to SRS deck").fetchSemanticsNodes()
        if (addNodes.isNotEmpty()) {
            composeRule.onAllNodesWithContentDescription("Add Kaffee to SRS deck").onFirst().performClick()
        } else {
            assertTrue(composeRule.onAllNodesWithContentDescription("In SRS deck").fetchSemanticsNodes().isNotEmpty())
        }
        composeRule.onAllNodesWithText("SRS (", substring = true).onFirst().performClick()
        composeRule.waitForIdle()
    }

    private fun verifyStoryCompletionPersists() {
        composeRule.onNodeWithText("Practice").performClick()
        waitForText("Practice Hub")
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Reading Stories"))
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Im Treppenhaus — Neue Nachbarn", substring = true))
        composeRule.onAllNodesWithText("Im Treppenhaus — Neue Nachbarn", substring = true).onFirst().performClick()
        waitForText("Comprehension Check")
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Complete Story", substring = true))
        composeRule.onAllNodesWithText("Complete Story", substring = true).onFirst().performClick()
        waitForText("Practice Hub")
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithContentDescription("Story completed").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithContentDescription("Story completed").onFirst().assertIsDisplayed()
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
        waitForText("Practice Hub")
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
        try {
            if (composeRule.onAllNodesWithContentDescription(removeDesc).fetchSemanticsNodes().isEmpty()) {
                composeRule.onAllNodesWithText("Install").onFirst().performClick()
                composeRule.waitUntil(timeoutMillis = 20_000L) {
                    composeRule.onAllNodesWithContentDescription(removeDesc).fetchSemanticsNodes().isNotEmpty()
                }
                installedByTest = true
            }
            composeRule.onNodeWithText("Path").performClick()
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Unit 6", substring = true))
            composeRule.onAllNodesWithText("Unit 6", substring = true).onFirst().assertIsDisplayed()
        } finally {
            if (installedByTest) {
                composeRule.onNodeWithText("Profile").performClick()
                waitForText("Profile & Offline Lab")
                composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(packTitle))
                composeRule.onNodeWithContentDescription(removeDesc).performClick()
                waitForText("Install")
            }
        }
    }
}
