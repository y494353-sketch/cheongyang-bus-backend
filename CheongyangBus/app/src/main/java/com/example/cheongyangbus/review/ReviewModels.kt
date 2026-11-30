package com.example.cheongyangbus.review

import com.example.cheongyangbus.BusTime

/** 임시 노선 키와 서버의 실제 노선 ID를 구분합니다. 방향이 다른 노선은 별개입니다. */
data class ReviewRoute(val origin: String, val destination: String, val serverRouteId: String? = null) {
    val localKey: String get() = "${origin.length}:$origin${destination.length}:$destination"
    val title: String get() = "$origin → $destination"

    companion object {
        fun from(bus: BusTime) = ReviewRoute(bus.origin, bus.destination, bus.routeId)
    }
}

data class ReviewAuthor(
    val displayName: String,
    val localUserId: String? = null,
    val serverUserId: String? = null
)

data class RouteReview(
    val id: String,
    val routeKey: String,
    val authorName: String,
    val rating: Int,
    val comment: String,
    val createdAtMillis: Long,
    val authorId: String? = null,
    val clientRequestId: String? = null
)

data class ReviewDraft(val rating: Int, val comment: String, val clientRequestId: String) {
    fun validationError(): ReviewValidationError? = when {
        rating !in 1..5 -> ReviewValidationError.RATING
        comment.isBlank() -> ReviewValidationError.COMMENT
        comment.trim().length > MAX_COMMENT_LENGTH -> ReviewValidationError.TOO_LONG
        else -> null
    }

    companion object { const val MAX_COMMENT_LENGTH = 1000 }
}

enum class ReviewValidationError { RATING, COMMENT, TOO_LONG }

data class ReviewSummary(val count: Int, val average: Double) {
    companion object {
        fun from(reviews: List<RouteReview>) = ReviewSummary(
            reviews.size, if (reviews.isEmpty()) 0.0 else reviews.map { it.rating }.average()
        )
    }
}

/** 모든 저장소는 백그라운드 스레드에서 호출합니다. 실제 이용 인증은 서버 연동 시 확장합니다. */
interface ReviewRepository {
    val isTemporary: Boolean
    fun list(route: ReviewRoute): List<RouteReview>
    fun create(route: ReviewRoute, author: ReviewAuthor, draft: ReviewDraft): RouteReview
}
