package com.example.cheongyangbus

import android.content.Intent
import android.widget.Toast
import com.example.cheongyangbus.review.ReviewRoute

/** 평가 화면의 로그인과 필수 노선 정보를 공통으로 확인합니다. */
abstract class ReviewActivity : BaseActivity() {
    protected lateinit var bus: BusTime
    protected val reviewRoute: ReviewRoute get() = ReviewRoute.from(bus)

    protected fun readReviewContext(): Boolean {
        if (!AccountStore.isLoggedIn(this)) {
            openReviewLogin()
            return false
        }
        if (intent.getStringExtra("origin").isNullOrBlank() ||
            intent.getStringExtra("destination").isNullOrBlank()) {
            Toast.makeText(this, R.string.review_invalid_route, Toast.LENGTH_LONG).show()
            finish()
            return false
        }
        bus = BusTime.fromIntent(intent)
        return true
    }

    protected fun openReviewLogin() {
        AccountStore.logout(this)
        Toast.makeText(this, R.string.review_login_required, Toast.LENGTH_LONG).show()
        startActivity(Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }
}
