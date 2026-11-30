package com.example.cheongyangbus.review

import android.content.Context
import android.annotation.SuppressLint
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

/**
 * 계측 테스트 전용 저장소입니다. 앱은 서버(ApiReviewRepository)에 평가를 저장하고,
 * 테스트는 ReviewDependencies.replaceForTest 로 이 저장소를 끼워 서버 없이 화면을 확인합니다.
 */
class LocalReviewRepository(
    context: Context,
    preferenceName: String = "route_reviews_demo_v1",
    private val includeSamples: Boolean = true
) : ReviewRepository {
    override val isTemporary = true
    private val preferences = context.applicationContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)

    @Synchronized
    override fun list(route: ReviewRoute): List<RouteReview> = readAll()
        .filter { it.routeKey == route.localKey }
        .sortedWith(compareByDescending<RouteReview> { it.createdAtMillis }.thenByDescending { it.id })

    @Synchronized
    override fun create(route: ReviewRoute, author: ReviewAuthor, draft: ReviewDraft): RouteReview {
        require(draft.validationError() == null) { "별점과 후기를 확인해 주세요." }
        require(!author.localUserId.isNullOrBlank()) { "작성자 확인을 위해 다시 로그인해 주세요." }
        require(draft.clientRequestId.isNotBlank())
        val reviews = readAll().toMutableList()
        // 연속 터치와 화면 재생성 후 동일 요청을 다시 보내도 중복 등록하지 않습니다.
        reviews.firstOrNull {
            it.clientRequestId == draft.clientRequestId && it.authorId == author.localUserId &&
                it.routeKey == route.localKey
        }?.let { return it }
        val review = RouteReview(
            UUID.randomUUID().toString(), route.localKey, author.displayName,
            draft.rating, draft.comment.trim(), System.currentTimeMillis(),
            author.localUserId, draft.clientRequestId
        )
        reviews.add(review)
        save(reviews)
        return review
    }

    private fun readAll(): List<RouteReview> {
        val saved = preferences.getString("items", null)
        if (saved == null) {
            val samples = if (includeSamples) samples() else emptyList()
            save(samples)
            return samples
        }
        try {
            val array = JSONArray(saved)
            return (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                RouteReview(
                    item.getString("id"), item.getString("routeKey"), item.getString("authorName"),
                    item.getInt("rating"), item.getString("comment"), item.getLong("createdAtMillis"),
                    item.optString("authorId").takeIf { it.isNotBlank() },
                    item.optString("clientRequestId").takeIf { it.isNotBlank() }
                ).also { require(it.rating in 1..5) }
            }
        } catch (error: Exception) {
            throw IOException("임시 평가 데이터를 읽지 못했습니다. 기존 데이터는 보존됩니다.", error)
        }
    }

    @SuppressLint("UseKtx") // commit()의 성공 여부를 확인하여 저장 실패를 화면에 알립니다.
    private fun save(reviews: List<RouteReview>) {
        val array = JSONArray()
        reviews.forEach {
            array.put(JSONObject().put("id", it.id).put("routeKey", it.routeKey)
                .put("authorName", it.authorName).put("rating", it.rating).put("comment", it.comment)
                .put("createdAtMillis", it.createdAtMillis).put("authorId", it.authorId)
                .put("clientRequestId", it.clientRequestId))
        }
        if (!preferences.edit().putString("items", array.toString()).commit()) {
            throw IOException("기기에 평가를 저장하지 못했습니다. 다시 시도해 주세요.")
        }
    }

    private fun samples(): List<RouteReview> {
        val key = ReviewRoute("청양", "대전").localKey
        val now = System.currentTimeMillis()
        return listOf(
            RouteReview("sample-2", key, "예시 이용자 나", 4,
                "[예시 후기] 노선과 출발 시간을 확인하기 편했어요.", now - 3_600_000),
            RouteReview("sample-1", key, "예시 이용자 가", 5,
                "[예시 후기] 청양에서 대전까지 편하게 이동했어요.", now - 86_400_000)
        )
    }
}
