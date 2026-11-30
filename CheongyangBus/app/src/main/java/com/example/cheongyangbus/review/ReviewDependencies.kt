package com.example.cheongyangbus.review

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.example.cheongyangbus.AccountStore
import com.example.cheongyangbus.data.Api

object ReviewDependencies {
    @Volatile private var instance: ReviewRepository? = null

    // 평가는 서버(MySQL route_review)에 저장합니다. 로그인 토큰은 화면을 열 때마다 새로 읽습니다.
    fun repository(context: Context): ReviewRepository = instance ?: synchronized(this) {
        instance ?: context.applicationContext.let { app ->
            ApiReviewRepository(Api.BASE_URL + "/api") { AccountStore.token(app) }
        }.also { instance = it }
    }

    // 계측 테스트에서 서버 대신 테스트용 저장소를 쓸 때만 사용합니다. null 이면 다시 서버 저장소.
    @VisibleForTesting
    fun replaceForTest(repository: ReviewRepository?) {
        instance = repository
    }
}
