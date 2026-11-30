package com.example.cheongyangbus.review

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 서버(server/ReviewController, MySQL route_review)에 평가를 저장·조회합니다.
 * baseUrl 예: Api.BASE_URL + "/api". 로그인 토큰은 X-Auth-Token 헤더로 보냅니다.
 */
class ApiReviewRepository(
    private val baseUrl: String,
    private val accessToken: () -> String?
) : ReviewRepository {
    override val isTemporary = false

    init {
        // 학교/팀 서버와 에뮬레이터 테스트가 http 라서 http·https 모두 허용
        val url = URL(baseUrl)
        require((url.protocol == "https" || url.protocol == "http") && url.host.isNotBlank() &&
            url.userInfo == null && url.query == null && url.ref == null) { "인증 정보가 없는 API 주소를 사용하세요." }
    }

    override fun list(route: ReviewRoute): List<RouteReview> {
        val items = request("GET", path(route)).getJSONArray("items")
        return (0 until items.length()).map { decode(items.getJSONObject(it), route) }
            .sortedByDescending { it.createdAtMillis }
    }

    override fun create(route: ReviewRoute, author: ReviewAuthor, draft: ReviewDraft): RouteReview {
        require(draft.validationError() == null)
        require(!author.serverUserId.isNullOrBlank()) { "실제 서버 회원 정보 연동이 필요합니다." }
        require(draft.clientRequestId.isNotBlank())
        val body = JSONObject().put("rating", draft.rating).put("comment", draft.comment.trim())
        // 회원 ID와 작성자명은 전송하지 않습니다. 서버가 로그인 토큰으로 작성자를 결정합니다.
        return decode(request("POST", path(route), body, draft.clientRequestId), route)
    }

    private fun path(route: ReviewRoute): String {
        val id = requireNotNull(route.serverRouteId?.takeIf { it.isNotBlank() }) {
            "실제 서버 노선 ID 연동이 필요합니다."
        }
        return "/routes/${URLEncoder.encode(id, "UTF-8").replace("+", "%20")}/reviews"
    }

    private fun request(method: String, path: String, body: JSONObject? = null, requestId: String? = null): JSONObject {
        val token = accessToken()?.takeIf { it.isNotBlank() }
            ?: throw ApiRequestException("서버 로그인이 필요합니다.")
        val connection = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("X-Auth-Token", token)
            requestId?.let { connection.setRequestProperty("Idempotency-Key", it) }
            body?.let {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { writer -> writer.write(it.toString()) }
            }
            when (val status = connection.responseCode) {
                in 200..299 -> return connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                    JSONObject(it.readText())
                }
                401 -> throw ApiRequestException("로그인이 만료되었습니다. 다시 로그인해 주세요.")
                403 -> throw ApiRequestException("평가를 작성할 권한이 없습니다. 이용 조건을 확인해 주세요.")
                404 -> throw ApiRequestException("해당 노선을 찾을 수 없습니다.")
                409 -> throw ApiRequestException("등록 요청을 확인할 수 없습니다. 평가 목록을 확인해 주세요.")
                422 -> throw ApiRequestException("별점과 후기 내용을 확인해 주세요.")
                else -> throw ApiRequestException("서버 요청에 실패했습니다. 잠시 후 다시 시도해 주세요. ($status)")
            }
        } catch (error: ApiRequestException) {
            throw error
        } catch (error: java.net.SocketTimeoutException) {
            throw IOException("서버 응답이 늦어지고 있습니다. 목록을 확인하거나 다시 시도해 주세요.", error)
        } catch (error: IOException) {
            throw IOException("서버에 연결하지 못했습니다. 네트워크를 확인한 뒤 다시 시도해 주세요.", error)
        } finally {
            connection.disconnect()
        }
    }

    private class ApiRequestException(message: String) : IOException(message)

    private fun decode(item: JSONObject, route: ReviewRoute): RouteReview {
        require(item.getString("routeId") == route.serverRouteId) { "응답 노선이 일치하지 않습니다." }
        val author = item.getJSONObject("author")
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val createdAt = requireNotNull(formatter.parse(item.getString("createdAt"))).time
        return RouteReview(item.getString("id"), route.localKey, author.getString("displayName"),
            item.getInt("rating"), item.getString("comment"), createdAt, author.getString("id"))
            .also { require(it.rating in 1..5) }
    }
}
