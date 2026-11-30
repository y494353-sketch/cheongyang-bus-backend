package com.example.cheongyangbus

import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.cheongyangbus.data.Api
import com.example.cheongyangbus.data.ApiException
import com.example.cheongyangbus.databinding.ActivityReportBinding
import kotlinx.coroutines.launch
import java.io.IOException

/** 내 정보 › 건의 사항·버그 신고. 서버가 관리자 메일로 보냅니다. */
class ReportActivity : BaseActivity() {

    private lateinit var binding: ActivityReportBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReportBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prepareScreen(binding.root, binding.toolbar)

        binding.typeGroup.check(R.id.suggestionButton)
        binding.contentInput.setOnFocusChangeListener { _, _ -> binding.contentLayout.error = null }
        binding.sendButton.setOnClickListener { send() }
    }

    private fun send() {
        val type = if (binding.typeGroup.checkedButtonId == R.id.bugButton) "BUG" else "SUGGESTION"
        val content = binding.contentInput.text?.toString()?.trim().orEmpty()
        if (content.isEmpty()) {
            binding.contentLayout.error = getString(R.string.report_content_error)
            return
        }
        binding.contentLayout.error = null
        setSending(true)
        lifecycleScope.launch {
            try {
                Api.sendReport(AccountStore.token(this@ReportActivity), type, content, device())
                Toast.makeText(this@ReportActivity, R.string.report_sent, Toast.LENGTH_LONG).show()
                finish()
            } catch (e: IOException) {
                // 서버가 거절했으면 그 이유(ApiException), 연결이 안 되면 연결 오류 문구
                binding.errorText.text = if (e is ApiException) e.message
                    else getString(R.string.report_network_error)
                binding.errorText.isVisible = true
                setSending(false)
            }
        }
    }

    private fun setSending(sending: Boolean) {
        if (sending) binding.errorText.isVisible = false
        binding.sendButton.isEnabled = !sending
        binding.contentInput.isEnabled = !sending
        binding.typeGroup.isEnabled = !sending
        binding.progress.isVisible = sending
    }

    /** 버그를 확인할 때 쓰는 기기 정보 */
    private fun device() = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"
}
