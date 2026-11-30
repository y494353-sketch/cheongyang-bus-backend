package com.example.cheongyangbus

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import com.example.cheongyangbus.databinding.ActivityReviewWriteBinding
import com.example.cheongyangbus.review.ReviewAuthor
import com.example.cheongyangbus.review.ReviewDraft
import com.example.cheongyangbus.review.ReviewValidationError
import com.example.cheongyangbus.review.ReviewViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.UUID

class ReviewWriteActivity : ReviewActivity() {
    private lateinit var binding: ActivityReviewWriteBinding
    private lateinit var model: ReviewViewModel
    private lateinit var requestId: String
    private var discardDialogShowing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!readReviewContext()) return
        if (AccountStore.currentUserId(this) == null) { openReviewLogin(); return }

        binding = ActivityReviewWriteBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prepareScreen(binding.root, binding.toolbar)
        model = ViewModelProvider(this)[ReviewViewModel::class.java]
        requestId = savedInstanceState?.getString("review_request_id") ?: UUID.randomUUID().toString()
        binding.routeTitle.text = bus.route
        binding.routeInfo.text = getString(R.string.review_route_info,
            bus.origin, bus.destination, bus.departure, bus.arrival, bus.duration)
        binding.dataNotice.setText(if (model.isTemporary) R.string.review_demo_notice else R.string.review_api_notice)
        binding.ratingBar.setOnRatingBarChangeListener { _, rating, _ ->
            binding.ratingError.isVisible = false
            updateRatingLabel(rating.toInt())
        }
        binding.submitButton.setOnClickListener { submit() }
        binding.cancelButton.setOnClickListener { cancelWriting() }
        binding.toolbar.setNavigationOnClickListener { cancelWriting() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { cancelWriting() }
        })
        model.submitState.observe(this) { state ->
            binding.submitButton.isEnabled = !state.submitting && !state.saved
            binding.cancelButton.isEnabled = !state.submitting
            binding.ratingBar.isEnabled = !state.submitting
            binding.commentInput.isEnabled = !state.submitting
            binding.progress.isVisible = state.submitting
            binding.submitError.isVisible = state.error != null
            binding.submitError.text = state.error
            if (state.saved) {
                Toast.makeText(this, if (model.isTemporary) R.string.review_saved_demo
                    else R.string.review_saved_server, Toast.LENGTH_LONG).show()
                startActivity(bus.detailIntent(this).setClass(this, ReviewListActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
            }
        }
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (::binding.isInitialized) updateRatingLabel(binding.ratingBar.rating.toInt())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::requestId.isInitialized) outState.putString("review_request_id", requestId)
        super.onSaveInstanceState(outState)
    }

    private fun updateRatingLabel(rating: Int) {
        binding.ratingValue.text = if (rating == 0) getString(R.string.review_rating_hint)
            else getString(R.string.review_rating_value, rating)
    }

    private fun submit() {
        val draft = ReviewDraft(binding.ratingBar.rating.toInt(),
            binding.commentInput.text?.toString().orEmpty(), requestId)
        binding.ratingError.isVisible = false
        binding.commentLayout.error = null
        when (draft.validationError()) {
            ReviewValidationError.RATING -> {
                binding.ratingError.isVisible = true
                binding.ratingBar.requestFocus()
                return
            }
            ReviewValidationError.COMMENT, ReviewValidationError.TOO_LONG -> {
                binding.commentLayout.error = getString(if (draft.validationError() == ReviewValidationError.COMMENT)
                    R.string.review_comment_error else R.string.review_comment_long)
                binding.commentInput.requestFocus()
                return
            }
            null -> Unit
        }
        val userId = AccountStore.currentUserId(this) ?: run { openReviewLogin(); return }
        // 서버는 로그인 토큰으로 작성자를 정하고, 표시 이름은 서버 응답(회원 닉네임)을 씁니다.
        model.submit(reviewRoute, ReviewAuthor(displayName = userId, localUserId = userId, serverUserId = userId), draft)
    }

    private fun cancelWriting() {
        if (model.submitState.value?.submitting == true || discardDialogShowing) return
        if (binding.ratingBar.rating == 0f && binding.commentInput.text.isNullOrEmpty()) {
            finish()
            return
        }
        discardDialogShowing = true
        MaterialAlertDialogBuilder(this).setTitle(R.string.review_discard_title)
            .setMessage(R.string.review_discard_message)
            .setNegativeButton(R.string.review_keep_writing, null)
            .setPositiveButton(R.string.review_discard) { _, _ -> finish() }
            .setOnDismissListener { discardDialogShowing = false }.show()
    }
}
