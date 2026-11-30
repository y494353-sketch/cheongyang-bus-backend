package com.example.cheongyangbus.review

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import java.io.IOException
import java.util.concurrent.Executors

data class ReviewListState(val loading: Boolean = false, val items: List<RouteReview> = emptyList(), val error: String? = null)
data class ReviewSubmitState(val submitting: Boolean = false, val saved: Boolean = false, val error: String? = null)

/** 화면 회전 중에도 진행 중인 작업과 등록 결과를 유지합니다. */
class ReviewViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ReviewDependencies.repository(application)
    private val executor = Executors.newSingleThreadExecutor()
    val isTemporary: Boolean get() = repository.isTemporary
    val listState = MutableLiveData(ReviewListState())
    val submitState = MutableLiveData(ReviewSubmitState())

    fun load(route: ReviewRoute) {
        if (listState.value?.loading == true) return
        listState.value = ReviewListState(loading = true)
        executor.execute {
            try { listState.postValue(ReviewListState(items = repository.list(route))) }
            catch (error: Exception) { listState.postValue(ReviewListState(error = message(error))) }
        }
    }

    fun submit(route: ReviewRoute, author: ReviewAuthor, draft: ReviewDraft) {
        if (submitState.value?.let { it.submitting || it.saved } == true) return
        submitState.value = ReviewSubmitState(submitting = true)
        executor.execute {
            try {
                repository.create(route, author, draft)
                submitState.postValue(ReviewSubmitState(saved = true))
            } catch (error: Exception) {
                submitState.postValue(ReviewSubmitState(error = message(error)))
            }
        }
    }

    private fun message(error: Exception): String = when (error) {
        is IOException, is IllegalArgumentException -> error.message ?: "평가 처리에 실패했습니다. 다시 시도해 주세요."
        else -> "평가 데이터를 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."
    }

    override fun onCleared() { executor.shutdown(); super.onCleared() }
}
