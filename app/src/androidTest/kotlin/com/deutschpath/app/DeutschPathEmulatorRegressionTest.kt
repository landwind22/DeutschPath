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
        verifyRoleplayAndVoiceCallFlow()
        verifyVideoRadioAndMatchBlitzFlows()
        verifyAlphabetPhonicsLabFlow()
        verifyMasteryLabFlow()
        verifyKlaraVideoCallAndExplainFlow()
        verifyOptionalPackInstallAndRemove()
    }

    private fun verifyRoadmapAndLessonFlow() {
        waitForText("DeutschPath")
        composeRule.onNodeWithText("DeutschPath").assertIsDisplayed()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Unit 1 · Hallo & Willkommen"))
        composeRule.onNodeWithText("Section 1: Rookie", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Unit 1 · Hallo & Willkommen").assertIsDisplayed()

        val firstRunNodes = composeRule.onAllNodesWithText("Start Lesson 1", substring = true).fetchSemanticsNodes()
        if (firstRunNodes.isNotEmpty()) {
            composeRule.onAllNodesWithText("Start Lesson 1", substring = true).onFirst().performClick()
        } else {
            if (composeRule.onAllNodesWithText("Hello & Introductions").fetchSemanticsNodes().isEmpty()) {
                composeRule.onNodeWithText("Unit 1 · Hallo & Willkommen").performClick()
                waitForText("Hello & Introductions")
            }
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Hello & Introductions"))
            composeRule.onAllNodesWithText("Hello & Introductions").onFirst().performClick()
        }
        waitForText("1 of 5", substring = true)
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Guten Morgen"))
        composeRule.onNodeWithText("Guten Morgen").performClick()
        composeRule.onNodeWithText("Check").performClick()
        waitForText("Explain My Answer")
        composeRule.onNodeWithText("Explain My Answer").performClick()
        waitForText("Example:", substring = true)
        composeRule.onNodeWithContentDescription("Exit lesson").performClick()
        waitForText("Leave this lesson?")
        composeRule.onNodeWithText("Leave lesson").performClick()
        waitForGone("1 of 5", substring = true)
        waitForText("Unit 1 · Hallo & Willkommen")
    }

    private fun verifyGuidebookFlow() {
        val collapsedNodes = composeRule.onAllNodesWithContentDescription("Open guidebook for Greetings & First Steps")
            .fetchSemanticsNodes()
        if (collapsedNodes.isNotEmpty()) {
            composeRule.onNodeWithContentDescription("Open guidebook for Greetings & First Steps").performClick()
        } else {
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Guidebook"))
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
        val addNodes = composeRule.onAllNodesWithContentDescription("Add Kaffee to review deck").fetchSemanticsNodes()
        if (addNodes.isNotEmpty()) {
            composeRule.onAllNodesWithContentDescription("Add Kaffee to review deck").onFirst().performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithContentDescription("Add Kaffee to review deck").fetchSemanticsNodes().isEmpty() &&
                    composeRule.onAllNodesWithContentDescription("In review deck").fetchSemanticsNodes().isNotEmpty()
            }
        } else {
            assertTrue(composeRule.onAllNodesWithContentDescription("In review deck").fetchSemanticsNodes().isNotEmpty())
        }
        composeRule.onAllNodesWithText("Review (", substring = true).onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("Review (0)").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Show answer").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Review (1)").fetchSemanticsNodes().isNotEmpty()) {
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
        listOf("America", "Lukas offered to use informal 'du'").forEach { answer ->
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(answer))
            composeRule.onNodeWithText(answer).performClick()
        }
        val completeMatcher = hasText("Complete Story", substring = true) or hasText("Re-read complete", substring = true)
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(completeMatcher)
        composeRule.onAllNodes(completeMatcher).onFirst().performClick()
        waitForText("Gut gemacht!", substring = true)
        composeRule.onNodeWithText("Finish").performClick()
        waitForGone("Gut gemacht!", substring = true)
        val completedStoryMatcher = hasText("Im Treppenhaus — Neue Nachbarn", substring = true) and
            hasContentDescription("Story completed")
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodes(completedStoryMatcher).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(completedStoryMatcher).onFirst().assertIsDisplayed()
    }

    private fun verifyRoleplayAndVoiceCallFlow() {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Im Café bestellen"))
        composeRule.onNodeWithText("Im Café bestellen").performClick()
        waitForText("Guten Tag! Was möchten Sie trinken?")
        composeRule.onNodeWithText("Ich möchte einen Kaffee, bitte.").performClick()
        waitForText("Sehr gern!", substring = true)
        composeRule.onNodeWithText("Haben Sie auch Kuchen?").performClick()
        waitForText("Apfelkuchen", substring = true)
        composeRule.onNodeWithContentDescription("Switch to voice call").performClick()
        waitForText("End Call")
        composeRule.onNodeWithText("Switch to Chat").performClick()
        waitForGone("End Call")
        waitForText("Write in German...")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForGone("Write in German...")
        waitForText("Im Café bestellen")
    }

    private fun verifyVideoRadioAndMatchBlitzFlows() {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Play Match Blitz"))
        composeRule.onNodeWithText("Play Match Blitz").performClick()
        waitForText("Finish")
        composeRule.onNodeWithText("Finish").performClick()
        waitForText("Runde beendet!")
        composeRule.onNodeWithText("Back to Practice").performClick()
        waitForGone("Runde beendet!")
        waitForText("Match Blitz (60s)")

        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Video Lessons (", substring = true))
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Hallo aus Berlin!"))
        composeRule.onNodeWithText("Hallo aus Berlin!").performClick()
        waitForText("Interactive Subtitles", substring = true)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("0:12", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("could not play", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(composeRule.onAllNodesWithText("could not play", substring = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForGone("Interactive Subtitles", substring = true)
        waitForText("Video Lessons (", substring = true)

        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("DeutschRadio (", substring = true))
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Host:", substring = true))
        composeRule.onAllNodesWithText("Host:", substring = true).onFirst().performClick()
        waitForText("Play Show")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForGone("Play Show")
        waitForText("DeutschRadio (", substring = true)
    }

    private fun verifyAlphabetPhonicsLabFlow() {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Open Alphabet Lab"))
        composeRule.onNodeWithText("Open Alphabet Lab").performClick()
        waitForText("Das Alphabet · Phonics Lab")
        composeRule.onNodeWithText("Ä").performClick()
        composeRule.onNodeWithText("Rules").performClick()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Ich-Laut", substring = true))
        waitForText("Ich-Laut", substring = true)
        composeRule.onNodeWithText("Test").performClick()
        waitForText("1 / 18")
        composeRule.onNodeWithText("Reveal & Listen").performClick()
        waitForText("Got It")
        composeRule.onNodeWithText("Words").performClick()
        waitForText("Finger")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForGone("Das Alphabet · Phonics Lab")
        waitForText("Practice Hub")
    }

    private fun verifyMasteryLabFlow() {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Open Mastery Lab"))
        composeRule.onNodeWithText("Open Mastery Lab").performClick()
        waitForText("Mastery & Fluency Lab")
        waitForText("bekommen", substring = true)
        composeRule.onNodeWithText("Idioms").performClick()
        waitForText("Alles klar!")
        composeRule.onNodeWithText("Charts").performClick()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("1. Noun Gender Signals", substring = true))
        waitForText("1. Noun Gender Signals", substring = true)
        composeRule.onNodeWithText("90-Day").performClick()
        waitForText("Reveal Answer")
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForGone("Mastery & Fluency Lab")
        waitForText("Practice Hub")
    }

    private fun verifyKlaraVideoCallAndExplainFlow() {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Call Klara"))
        composeRule.onNodeWithText("Call Klara").performClick()
        waitForText("German hidden — tap to peek")
        composeRule.onNodeWithText("German hidden — tap to peek").performClick()
        waitForText("Hide DE")
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Hint"))
        composeRule.onNodeWithText("Hint").performClick()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Mir geht es gut!"))
        composeRule.onNodeWithText("Mir geht es gut!").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("Turn 1/5", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("End Call").performClick()
        waitForText("Call Complete!")
        waitForText("Call Transcript")
        composeRule.onNodeWithText("Done").performClick()
        waitForText("Practice Hub")
        composeRule.onNodeWithText("Profile").performClick()
        waitForText("What Klara & Bruno Remember")
        composeRule.onNodeWithText("Call Streak").assertIsDisplayed()
    }

    /** A status snackbar can cover the row that the test taps next. */
    private fun dismissSnackbar() {
        if (composeRule.onAllNodesWithContentDescription("Dismiss").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithContentDescription("Dismiss").onFirst().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithContentDescription("Dismiss").fetchSemanticsNodes().isEmpty()
            }
        }
    }

    private fun removePack(removeDesc: String) {
        dismissSnackbar()
        composeRule.onNodeWithContentDescription(removeDesc).performClick()
        composeRule.onNodeWithText("Remove pack").performClick()
    }

    private fun verifyOptionalPackInstallAndRemove() {
        val bridgePackTitle = "Section 3: Traveler A1–A2 (Units 9–11)"
        val bridgeInstallDesc = "Install $bridgePackTitle"
        val bridgeRemoveDesc = "Remove $bridgePackTitle"
        val immersionTitle = "Immersion Media Pack (Stories, Radio & Video)"
        val immersionInstallDesc = "Install $immersionTitle"
        val immersionRemoveDesc = "Remove $immersionTitle"

        composeRule.onNodeWithText("Profile").performClick()
        waitForText("Profile & Offline Lab")
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("On-device AI and memory"))
        composeRule.onNodeWithText("On-device AI and memory").assertIsDisplayed()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(bridgePackTitle))

        var installedBridge = false
        var installedImmersion = false
        var primaryFailure: Throwable? = null
        try {
            if (composeRule.onAllNodesWithContentDescription(bridgeRemoveDesc).fetchSemanticsNodes().isEmpty()) {
                composeRule.onNodeWithContentDescription(bridgeInstallDesc).performClick()
                installedBridge = true
                composeRule.waitUntil(timeoutMillis = 25_000L) {
                    composeRule.onAllNodesWithContentDescription(bridgeRemoveDesc).fetchSemanticsNodes().isNotEmpty()
                }
            }
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(immersionTitle))
            if (composeRule.onAllNodesWithContentDescription(immersionRemoveDesc).fetchSemanticsNodes().isEmpty()) {
                dismissSnackbar()
                composeRule.onNodeWithContentDescription(immersionInstallDesc).performClick()
                installedImmersion = true
                composeRule.waitUntil(timeoutMillis = 25_000L) {
                    composeRule.onAllNodesWithContentDescription(immersionRemoveDesc).fetchSemanticsNodes().isNotEmpty()
                }
            }
            if (installedImmersion) {
                removePack(immersionRemoveDesc)
                composeRule.waitUntil(timeoutMillis = 15_000L) {
                    composeRule.onAllNodesWithContentDescription(immersionRemoveDesc).fetchSemanticsNodes().isEmpty()
                }
                installedImmersion = false
            }

            composeRule.onNodeWithText("Path").performClick()
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("DeutschPath"))
            waitForText("DeutschPath")
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Unit 1 · Hallo & Willkommen"))
            composeRule.onNodeWithText("Unit 1 · Hallo & Willkommen").assertIsDisplayed()
            composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Unit 9", substring = true))
            composeRule.onAllNodesWithText("Unit 9", substring = true).onFirst().assertIsDisplayed()
        } catch (t: Throwable) {
            primaryFailure = t
            throw t
        } finally {
            if (installedBridge || installedImmersion) {
                try {
                    composeRule.onNodeWithText("Profile").performClick()
                    // A tab keeps its scroll position, so the title can be off-screen.
                    composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Profile & Offline Lab"))
                    if (installedImmersion) {
                        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(immersionTitle))
                        if (composeRule.onAllNodesWithContentDescription(immersionRemoveDesc).fetchSemanticsNodes().isNotEmpty()) {
                            removePack(immersionRemoveDesc)
                        }
                    }
                    if (installedBridge) {
                        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(bridgePackTitle))
                        composeRule.waitUntil(timeoutMillis = 20_000L) {
                            composeRule.onAllNodesWithContentDescription(bridgeRemoveDesc).fetchSemanticsNodes().isNotEmpty() ||
                                composeRule.onAllNodesWithContentDescription(bridgeInstallDesc).fetchSemanticsNodes().isNotEmpty()
                        }
                        if (composeRule.onAllNodesWithContentDescription(bridgeRemoveDesc).fetchSemanticsNodes().isNotEmpty()) {
                            removePack(bridgeRemoveDesc)
                            composeRule.waitUntil(timeoutMillis = 15_000L) {
                                composeRule.onAllNodesWithContentDescription(bridgeInstallDesc).fetchSemanticsNodes().isNotEmpty()
                            }
                        }
                    }
                } catch (cleanupError: Throwable) {
                    if (primaryFailure == null) throw cleanupError else primaryFailure.addSuppressed(cleanupError)
                }
            }
        }
    }
}
