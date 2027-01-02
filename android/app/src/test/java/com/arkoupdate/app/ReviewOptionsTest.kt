package com.arkoupdate.app

import org.junit.Assert.*
import org.junit.Test

class ReviewOptionsTest {
    @Test fun editorPublishesLocalNewsWithFeedback() {
        val local = ReviewOptions("editor", false, false, scope = "local", district = "Kathmandu")
        assertEquals(listOf("local"), local.areas)
        assertFalse(local.canSubmit("publish", " yes  "))
        assertTrue(local.canSubmit("publish", "Verified"))
        assertFalse(local.canSubmit("publish", "a".repeat(2001)))
        assertFalse(local.canSubmit("unknown", "Verified"))
    }

    @Test fun ordinaryEditorCanSendBackWiderStories() {
        for (scope in listOf("local", "national", "international")) {
            val review = ReviewOptions("editor", false, false, scope = scope)
            assertFalse(review.canSubmit("publish", "Verified"))
            assertTrue(review.canSubmit("return", "Add the district"))
            assertTrue(review.canSubmit("reject", "Already published"))
        }
    }

    @Test fun seniorEditorPreservesOriginalCoverage() {
        val local = ReviewOptions("senior_editor", false, false, scope = "local", district = "Baglung")
        assertEquals(listOf("local", "national", "international"), local.areas)
        val intl = ReviewOptions("senior_editor", false, false, scope = "international")
        assertEquals(listOf("national", "international"), intl.areas)
        assertEquals("international", intl.areas[intl.initialArea])
    }

    @Test fun authorPublicationIsSeparateFromIndependentReview() {
        for (notice in listOf(true, false)) {
            val review = ReviewOptions("senior_editor", true, notice, noticeAllowed = true)
            assertEquals(notice, review.canPostOwn)
            for (action in listOf("publish", "reject", "return")) assertFalse(review.canSubmit(action, "Checked"))
        }
    }

    @Test fun directPublishingRespectsCoverage() {
        for (role in listOf("reporter", "contributor", "admin", "super_admin", "reader", null)) {
            assertFalse(mayPostStory(role, "local"))
            assertFalse(mayPostNotice(role, "Municipality"))
        }
        assertTrue(mayPostStory("editor", "local"))
        assertTrue(mayPostNotice("editor", "District"))
        assertFalse(mayPostNotice("editor", "Federal"))
        assertFalse(mayPostStory("editor", "national"))
        assertTrue(mayPostStory("senior_editor", "international"))
        assertTrue(mayPostNotice("senior_editor", "Federal"))
        assertFalse(ReviewOptions("editor", false, false, scope="local").canPostOwn)
    }

    @Test fun noticesRequirePermissionAndFeedbackOnNegativeDecisions() {
        val blocked = ReviewOptions("editor", false, true, noticeAllowed = false)
        assertFalse(blocked.canReview)
        assertFalse(blocked.canSubmit("publish", "Verified"))
        val allowed = ReviewOptions("senior_editor", false, true, noticeAllowed = true)
        assertTrue(allowed.canSubmit("publish", ""))
        assertFalse(allowed.canSubmit("reject", "no"))
        assertFalse(allowed.canSubmit("return", "  abc "))
        assertTrue(allowed.canSubmit("return", "Please check date"))
    }

    @Test fun accountManagementDoesNotGiveEditorialRights() {
        for (role in listOf("super_admin", "admin", "reader", "reporter", "contributor", null)) {
            assertFalse(ReviewOptions(role, false, true, noticeAllowed = true).canReview)
            assertFalse(ReviewOptions(role, false, false, scope = "local", district = "Baglung").canPublish)
        }
    }
}
