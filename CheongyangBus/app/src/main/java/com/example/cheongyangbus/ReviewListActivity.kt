package com.example.cheongyangbus

import android.os.Bundle
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.cheongyangbus.databinding.ActivityReviewListBinding
import com.example.cheongyangbus.review.ReviewAdapter
import com.example.cheongyangbus.review.ReviewViewModel

class ReviewListActivity : ReviewActivity() {
    private lateinit var model: ReviewViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!readReviewContext()) return
        val binding = ActivityReviewListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prepareScreen(binding.root, binding.toolbar)
        model = ViewModelProvider(this)[ReviewViewModel::class.java]
        val adapter = ReviewAdapter(bus, model.isTemporary,
            onWrite = { startActivity(bus.detailIntent(this).setClass(this, ReviewWriteActivity::class.java)) },
            onRetry = { model.load(reviewRoute) })
        binding.reviewList.layoutManager = LinearLayoutManager(this)
        binding.reviewList.adapter = adapter
        model.listState.observe(this) { adapter.update(it) }
    }

    override fun onResume() {
        super.onResume()
        if (::model.isInitialized) {
            if (!AccountStore.isLoggedIn(this)) { openReviewLogin(); return }
            model.load(reviewRoute)
        }
    }
}
