package com.arkoupdate.app

/** Mirrors the newsroom's review restrictions for presenting actions. The API checks each decision. */
internal class ReviewOptions(
    role: String?,
    val own: Boolean,
    val notice: Boolean,
    noticeAllowed: Boolean = false,
    scope: String = "",
    district: String = ""
) {
    val canReview = !own && role in setOf("editor", "senior_editor") && (!notice || noticeAllowed)
    val areas = buildList {
        if (canReview && !notice) {
            if (scope == "local" && district.isNotBlank()) add("local")
            if (role == "senior_editor") addAll(listOf("national", "international"))
        }
    }
    val canPublish = canReview && (notice || areas.isNotEmpty())
    val initialArea = areas.indexOf(scope).coerceAtLeast(0)

    fun canSubmit(action: String, note: String): Boolean {
        if (!canReview || note.length > 2000) return false
        val hasFeedback = note.trim().length >= 5
        return when (action) {
            "publish" -> canPublish && (notice || hasFeedback)
            "return", "reject" -> hasFeedback
            else -> false
        }
    }
}
