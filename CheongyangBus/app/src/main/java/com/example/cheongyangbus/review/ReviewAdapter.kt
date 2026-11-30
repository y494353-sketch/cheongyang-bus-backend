package com.example.cheongyangbus.review

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.DiffUtil
import com.example.cheongyangbus.BusTime
import com.example.cheongyangbus.R
import com.example.cheongyangbus.data.SeoulTime
import com.example.cheongyangbus.databinding.ItemReviewHeaderBinding
import com.example.cheongyangbus.databinding.ItemRouteReviewBinding
import java.util.Date

/** 요약과 빈 상태도 목록의 첫 항목으로 넣어 작은 화면에서 전체 내용을 스크롤합니다. */
class ReviewAdapter(
    private val bus: BusTime,
    private val temporary: Boolean,
    private val onWrite: () -> Unit,
    private val onRetry: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private var state = ReviewListState()

    fun update(value: ReviewListState) {
        val previous = state
        state = value
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = previous.items.size + 1
            override fun getNewListSize() = value.items.size + 1
            override fun areItemsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                if (oldPosition == 0 || newPosition == 0) oldPosition == newPosition
                else previous.items[oldPosition - 1].id == value.items[newPosition - 1].id
            override fun areContentsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                if (oldPosition == 0 && newPosition == 0) previous == value
                else previous.items[oldPosition - 1] == value.items[newPosition - 1]
        }).dispatchUpdatesTo(this)
    }

    private class Header(val binding: ItemReviewHeaderBinding) : RecyclerView.ViewHolder(binding.root)
    private class Review(val binding: ItemRouteReviewBinding) : RecyclerView.ViewHolder(binding.root)
    override fun getItemCount() = state.items.size + 1
    override fun getItemViewType(position: Int) = if (position == 0) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) Header(ItemReviewHeaderBinding.inflate(inflater, parent, false))
        else Review(ItemRouteReviewBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val context = holder.itemView.context
        if (holder is Header) with(holder.binding) {
            val summary = ReviewSummary.from(state.items)
            routeTitle.text = bus.route
            routeInfo.text = context.getString(R.string.review_route_info,
                bus.origin, bus.destination, bus.departure, bus.arrival, bus.duration)
            dataNotice.setText(if (temporary) R.string.review_demo_notice else R.string.review_api_notice)
            averageValue.text = when {
                state.loading || state.error != null -> "—"
                summary.count == 0 -> context.getString(R.string.review_average_empty)
                else -> context.getString(R.string.review_average_value, summary.average)
            }
            averageStars.rating = summary.average.toFloat()
            averageStars.isVisible = !state.loading && state.error == null && summary.count > 0
            reviewCount.isVisible = !state.loading && state.error == null
            reviewCount.text = context.getString(R.string.review_count, summary.count)
            progress.isVisible = state.loading
            statusMessage.isVisible = !state.loading && (state.error != null || state.items.isEmpty())
            statusMessage.text = state.error ?: context.getString(R.string.review_empty)
            retryButton.isVisible = state.error != null
            retryButton.setOnClickListener { onRetry() }
            writeButton.setOnClickListener { onWrite() }
        } else if (holder is Review) with(holder.binding) {
            val review = state.items[position - 1]
            authorName.text = review.authorName
            ratingText.text = context.getString(R.string.review_card_rating,
                "★".repeat(review.rating) + "☆".repeat(5 - review.rating), review.rating)
            ratingText.contentDescription = context.getString(R.string.review_rating_value, review.rating)
            commentText.text = review.comment
            createdAt.text = SeoulTime.formatter("yyyy.MM.dd HH:mm").format(Date(review.createdAtMillis))
        }
    }
}
