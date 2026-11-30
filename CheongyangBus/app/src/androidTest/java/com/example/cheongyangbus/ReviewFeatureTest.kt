package com.example.cheongyangbus

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.RatingBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cheongyangbus.review.*
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** 실제 기기에서 실행합니다. 화면 테스트는 서버 대신 테스트용 저장소를 쓰고, 로그인 정보는 테스트 후 복원합니다. */
class ReviewFeatureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val route = ReviewRoute("테스트 출발", "테스트 도착")
    private val author = ReviewAuthor("테스트 작성자", localUserId = "review_test_user")

    private fun repository(name: String) = LocalReviewRepository(context, name, includeSamples = false)
    private fun isolated(block: (LocalReviewRepository, String) -> Unit) {
        val name = "review_test_${UUID.randomUUID()}"
        try { block(repository(name), name) }
        finally { context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
    }

    @Test fun validatesRatingAndComment() {
        assertEquals(ReviewValidationError.RATING, ReviewDraft(0, "후기", "a").validationError())
        assertEquals(ReviewValidationError.RATING, ReviewDraft(6, "후기", "a").validationError())
        assertEquals(ReviewValidationError.COMMENT, ReviewDraft(3, " \n\t", "a").validationError())
        assertEquals(ReviewValidationError.TOO_LONG, ReviewDraft(3, "가".repeat(1001), "a").validationError())
        assertNull(ReviewDraft(1, "가".repeat(1000), "a").validationError())
        assertNull(ReviewDraft(5, "좋아요", "a").validationError())
    }

    @Test fun persistsSortsAndSeparatesDirections() = isolated { repository, name ->
        assertTrue(repository.list(route).isEmpty())
        repository.create(route, author, ReviewDraft(3, " 첫 후기 ", "first"))
        Thread.sleep(5)
        repository.create(route, ReviewAuthor("다른 작성자", "other"), ReviewDraft(5, "두 번째", "second"))
        val items = repository(name).list(route)
        assertEquals(2, items.size)
        assertEquals("다른 작성자", items.first().authorName)
        assertEquals("첫 후기", items.last().comment)
        assertEquals(4.0, ReviewSummary.from(items).average, 0.001)
        assertEquals(2, ReviewSummary.from(items).count)
        assertTrue(repository.list(ReviewRoute(route.destination, route.origin)).isEmpty())
        assertTrue(repository.list(ReviewRoute(route.origin, "다른 도착지")).isEmpty())
        assertEquals(ReviewRoute.from(BusTime("청양", "대전", "09:00", "10:20")).localKey,
            ReviewRoute.from(BusTime("청양", "대전", "13:00", "14:20")).localKey)
    }

    @Test fun duplicateRequestDoesNotCreateAnotherReview() = isolated { repository, _ ->
        val draft = ReviewDraft(5, "후기", "same-request")
        val first = repository.create(route, author, draft)
        assertEquals(first.id, repository.create(route, author, draft).id)
        assertEquals(1, repository.list(route).size)
    }

    @Test fun rejectsInvalidDraftAndUnknownAuthor() = isolated { repository, _ ->
        for (draft in listOf(ReviewDraft(0, "후기", "a"), ReviewDraft(5, " ", "b"),
            ReviewDraft(5, "가".repeat(1001), "c"))) {
            try { repository.create(route, author, draft); fail("잘못된 입력이 등록되었습니다.") }
            catch (_: IllegalArgumentException) { }
        }
        try { repository.create(route, ReviewAuthor("임의 작성자"), ReviewDraft(4, "후기", "d")); fail() }
        catch (_: IllegalArgumentException) { }
        assertTrue(repository.list(route).isEmpty())
        assertEquals(0.0, ReviewSummary.from(emptyList()).average, 0.0)
    }

    @Test fun corruptStorageIsPreserved() = isolated { repository, name ->
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        prefs.edit().putString("items", "손상된 테스트 데이터").commit()
        try { repository.list(route); fail() } catch (_: java.io.IOException) { }
        assertEquals("손상된 테스트 데이터", prefs.getString("items", null))
    }

    @Test fun apiNeedsRealRouteAndValidUrl() {
        try { ApiReviewRepository("ftp://example.test/api") { "token" }; fail() }
        catch (_: IllegalArgumentException) { }
        ApiReviewRepository("http://10.0.2.2:8080/api") { "token" } // 학교 서버·에뮬레이터용 http 허용
        val api = ApiReviewRepository("https://example.test/api") { null }
        try { api.list(route); fail("가짜 노선 ID로 서버 요청을 보내면 안 됩니다.") }
        catch (_: IllegalArgumentException) { }
        try { api.create(ReviewRoute("청양", "대전", "real-route"), author,
            ReviewDraft(5, "후기", "a")); fail() }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun uiValidationRegistrationAndRouteIsolation() {
        val session = context.getSharedPreferences("cheongyang_bus_session", Context.MODE_PRIVATE)
        val previousSession = session.all.toMap()
        // 서버 대신 테스트용 저장소 사용
        val fakeName = "review_test_${UUID.randomUUID()}"
        val fake = LocalReviewRepository(context, fakeName, includeSamples = false)
        ReviewDependencies.replaceForTest(fake)
        var activity: Activity? = null
        try {
            session.edit().putString("login_id", "review_test_user").putString("token", "review-test-token").commit()
            val bus = BusTime("테스트 출발", "테스트 도착", "09:00", "10:20")
            activity = launch(bus, ReviewWriteActivity::class.java)
            val writer = activity as ReviewWriteActivity
            main { writer.findViewById<android.view.View>(R.id.submitButton).performClick() }
            main { assertEquals(android.view.View.VISIBLE, writer.findViewById<android.view.View>(R.id.ratingError).visibility) }
            main {
                writer.findViewById<RatingBar>(R.id.ratingBar).rating = 4f
                writer.findViewById<TextInputEditText>(R.id.commentInput).setText("   ")
                writer.findViewById<android.view.View>(R.id.submitButton).performClick()
                assertNotNull(writer.findViewById<TextInputLayout>(R.id.commentLayout).error)
                writer.findViewById<TextInputEditText>(R.id.commentInput).setText("[기능 테스트] 등록 확인 후기")
            }
            // 화면 회전·재생성 후 별점과 후기 복원 확인
            val monitor = instrumentation.addMonitor(ReviewWriteActivity::class.java.name, null, false)
            main { writer.recreate() }
            val recreated = monitor.waitForActivityWithTimeout(10_000) as? ReviewWriteActivity
                ?: throw AssertionError("작성 화면이 복원되지 않았습니다.")
            instrumentation.removeMonitor(monitor)
            activity = recreated
            instrumentation.waitForIdleSync()
            main {
                assertEquals(4f, recreated.findViewById<RatingBar>(R.id.ratingBar).rating)
                assertEquals("[기능 테스트] 등록 확인 후기", recreated.findViewById<TextInputEditText>(R.id.commentInput).text.toString())
            }
            val listMonitor = instrumentation.addMonitor(ReviewListActivity::class.java.name, null, false)
            main {
                recreated.findViewById<android.view.View>(R.id.submitButton).performClick()
                recreated.findViewById<android.view.View>(R.id.submitButton).performClick()
            }
            val listActivity = listMonitor.waitForActivityWithTimeout(10_000)
                ?: throw AssertionError("등록 후 평가 목록으로 이동하지 않았습니다.")
            instrumentation.removeMonitor(listMonitor)
            activity = listActivity
            await { listActivity.findViewById<RecyclerView>(R.id.reviewList).adapter?.itemCount == 2 }
            val stored = fake.list(ReviewRoute.from(bus))
            assertEquals(1, stored.size)
            assertEquals("review_test_user", stored.first().authorName)
            assertEquals(4, stored.first().rating)
            main { listActivity.finish() }
            activity = launch(BusTime("테스트 도착", "테스트 출발", "09:00", "10:20"), ReviewListActivity::class.java)
            val reverse = activity!!
            await { reverse.findViewById<TextView>(R.id.statusMessage)?.text?.contains("아직 등록된 평가") == true }
            main { assertEquals(1, reverse.findViewById<RecyclerView>(R.id.reviewList).adapter!!.itemCount) }
        } finally {
            activity?.let { current -> main { current.finish() } }
            // 테스트용 저장소를 치우고 기존 로그인 정보를 되돌립니다.
            ReviewDependencies.replaceForTest(null)
            context.getSharedPreferences(fakeName, Context.MODE_PRIVATE).edit().clear().commit()
            session.edit().clear().apply {
                previousSession.forEach { (key, value) -> when (value) {
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                } }
            }.commit()
        }
    }

    private fun launch(bus: BusTime, activityClass: Class<out Activity>): Activity =
        instrumentation.startActivitySync(bus.detailIntent(context).setClass(context, activityClass)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            var ready = false
            main { ready = condition() }
            if (ready) return
            Thread.sleep(100)
        }
        fail("화면 결과를 기다리는 시간이 초과되었습니다.")
    }
}
