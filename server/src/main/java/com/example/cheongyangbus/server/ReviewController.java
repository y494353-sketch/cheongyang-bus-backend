package com.example.cheongyangbus.server;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 노선 평가(별점·후기) API. 테이블은 db/05_route_review.sql 기준입니다.
 * 로그인 때 받은 토큰을 X-Auth-Token 헤더로 보내야 하고, 작성자는 서버가 토큰으로 정합니다.
 *
 * GET  /api/routes/{routeId}/reviews   평가 목록 (최신순) → {"items": [...]}
 * POST /api/routes/{routeId}/reviews   평가 등록 {rating, comment} + Idempotency-Key 헤더
 *                                      201 등록 / 200 같은 요청 재전송 / 409 같은 키에 다른 내용 / 422 입력 오류
 */
@RestController
@RequestMapping("/api")
public class ReviewController {

    private static final String TOKEN = "X-Auth-Token";
    private static final int MAX_COMMENT = 1000;

    private final JdbcTemplate db;
    private final AuthTokens tokens;

    public ReviewController(JdbcTemplate db, AuthTokens tokens) {
        this.db = db;
        this.tokens = tokens;
    }

    public record ReviewRequest(Integer rating, String comment) {}

    /** 평가 한 건을 앱이 받는 모양으로. 작성 시각은 UTC 'yyyy-MM-ddTHH:mm:ss.SSSZ' */
    private static final String SELECT = """
            SELECT rv.review_id AS id, rv.route_id AS routeId,
                   u.login_id AS authorId, u.nickname AS displayName,
                   rv.rating, rv.comment,
                   CONCAT(DATE_FORMAT(rv.created_at, '%Y-%m-%dT%H:%i:%s.'),
                          LPAD(FLOOR(MICROSECOND(rv.created_at) / 1000), 3, '0'), 'Z') AS createdAt
            FROM route_review rv
            JOIN users u ON u.user_id = rv.user_id
            """;

    @GetMapping("/routes/{routeId}/reviews")
    public ResponseEntity<?> list(@RequestHeader(value = TOKEN, required = false) String token,
                                  @PathVariable int routeId) {
        if (tokens.loginId(token) == null) return error(401, "다시 로그인해 주세요.");
        // 운행 폐지(사용 중지)된 노선의 평가도 볼 수는 있음
        if (count("SELECT COUNT(*) FROM route WHERE route_id = ?", routeId) == 0) {
            return error(404, "노선을 찾을 수 없습니다.");
        }
        List<Map<String, Object>> rows = db.queryForList(
                SELECT + " WHERE rv.route_id = ? ORDER BY rv.created_at DESC, rv.review_id DESC", routeId);
        return ResponseEntity.ok(Map.of("items", rows.stream().map(ReviewController::toJson).toList()));
    }

    @PostMapping("/routes/{routeId}/reviews")
    public ResponseEntity<?> create(@RequestHeader(value = TOKEN, required = false) String token,
                                    @RequestHeader(value = "Idempotency-Key", required = false) String requestKey,
                                    @PathVariable int routeId,
                                    @RequestBody ReviewRequest r) {
        String loginId = tokens.loginId(token);
        if (loginId == null) return error(401, "다시 로그인해 주세요.");
        List<Integer> user = db.queryForList("SELECT user_id FROM users WHERE login_id = ?", Integer.class, loginId);
        if (user.isEmpty()) return error(401, "다시 로그인해 주세요.");
        // 평가는 사용 중인 노선에만 새로 작성
        if (count("SELECT COUNT(*) FROM route WHERE route_id = ? AND is_active = TRUE", routeId) == 0) {
            return error(404, "노선을 찾을 수 없습니다.");
        }
        if (requestKey == null || requestKey.isBlank() || requestKey.length() > 64) {
            return error(422, "등록 요청 키가 필요합니다.");
        }
        String comment = r == null || r.comment() == null ? "" : r.comment().strip();
        if (r == null || r.rating() == null || r.rating() < 1 || r.rating() > 5) {
            return error(422, "별점은 1~5점이어야 합니다.");
        }
        if (comment.isEmpty() || comment.length() > MAX_COMMENT) {
            return error(422, "후기는 1~1,000자로 입력해 주세요.");
        }
        int userId = user.get(0);

        // 같은 요청을 다시 보낸 경우(응답을 못 받고 재시도 등): 처음 등록한 평가를 그대로 돌려줌
        Map<String, Object> existing = find(userId, routeId, requestKey);
        if (existing == null) {
            try {
                db.update("""
                        INSERT INTO route_review (route_id, user_id, rating, comment, request_key, created_at)
                        VALUES (?, ?, ?, ?, ?, UTC_TIMESTAMP(3))
                        """, routeId, userId, r.rating(), comment, requestKey);
                return ResponseEntity.status(201).body(toJson(find(userId, routeId, requestKey)));
            } catch (DuplicateKeyException e) {
                existing = find(userId, routeId, requestKey);   // 동시에 두 번 들어온 경우
            }
        }
        boolean same = ((Number) existing.get("rating")).intValue() == r.rating() && comment.equals(existing.get("comment"));
        return same ? ResponseEntity.ok(toJson(existing))
                    : error(409, "같은 등록 요청에 다른 내용이 들어왔습니다. 평가 목록을 확인해 주세요.");
    }

    private Map<String, Object> find(int userId, int routeId, String requestKey) {
        List<Map<String, Object>> rows = db.queryForList(
                SELECT + " WHERE rv.user_id = ? AND rv.route_id = ? AND rv.request_key = ?", userId, routeId, requestKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private int count(String sql, Object... args) {
        Integer n = db.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    /** {id, routeId, author: {id, displayName}, rating, comment, createdAt} — ID 는 문자열 */
    private static Map<String, Object> toJson(Map<String, Object> row) {
        Map<String, Object> author = new LinkedHashMap<>();
        author.put("id", String.valueOf(row.get("authorId")));
        author.put("displayName", String.valueOf(row.get("displayName")));
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", String.valueOf(row.get("id")));
        item.put("routeId", String.valueOf(row.get("routeId")));
        item.put("author", author);
        item.put("rating", ((Number) row.get("rating")).intValue());
        item.put("comment", row.get("comment"));
        item.put("createdAt", row.get("createdAt"));
        return item;
    }

    private static ResponseEntity<?> error(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }
}
