package com.example.cheongyangbus.server;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 건의 사항·버그 리포트를 관리자 메일로 보냅니다.
 * 보내는 메일 계정은 application.properties 의 spring.mail.* (비밀번호는 환경변수 MAIL_PASSWORD),
 * 받는 주소는 app.report.to (환경변수 REPORT_TO) 입니다.
 *
 * POST /api/reports {type: "SUGGESTION" | "BUG", content, device} + X-Auth-Token
 *   200 보냄 / 400 입력 오류 / 401 로그인 필요 / 429 너무 자주 보냄 / 502 메일 발송 실패 / 503 메일 설정 없음
 */
@RestController
@RequestMapping("/api")
public class ReportController {

    private static final int MAX_CONTENT = 2000;
    private static final long INTERVAL_MILLIS = 60_000;   // 한 회원이 1분에 한 번만
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JavaMailSender mail;
    private final AuthTokens tokens;
    private final String to;
    private final String from;
    private final Map<String, Long> lastSent = new ConcurrentHashMap<>();

    public ReportController(JavaMailSender mail, AuthTokens tokens,
                            @Value("${app.report.to}") String to,
                            @Value("${spring.mail.username:}") String from) {
        this.mail = mail;
        this.tokens = tokens;
        this.to = to;
        this.from = from;
    }

    public record ReportRequest(String type, String content, String device) {}

    @PostMapping("/reports")
    public ResponseEntity<?> send(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                  @RequestBody ReportRequest r) {
        String loginId = tokens.loginId(token);
        if (loginId == null) return error(401, "다시 로그인해 주세요.");
        String kind = r == null ? null : switch (String.valueOf(r.type())) {
            case "SUGGESTION" -> "건의 사항";
            case "BUG" -> "버그 리포트";
            default -> null;
        };
        if (kind == null) return error(400, "건의 사항 또는 버그 리포트를 선택해 주세요.");
        String content = r.content() == null ? "" : r.content().strip();
        if (content.isEmpty() || content.length() > MAX_CONTENT) {
            return error(400, "내용을 1~2,000자로 입력해 주세요.");
        }
        if (from == null || from.isBlank() || to == null || to.isBlank()) {
            return error(503, "서버에 메일 설정이 되어 있지 않습니다.");
        }
        long now = System.currentTimeMillis();
        Long last = lastSent.get(loginId);
        if (last != null && now - last < INTERVAL_MILLIS) {
            return error(429, "잠시 후 다시 보내 주세요. (1분에 한 번)");
        }

        String device = r.device() == null ? "" : r.device().strip();
        if (device.length() > 200) device = device.substring(0, 200);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject("[청양버스] " + kind + " - " + loginId);
        message.setText("종류: " + kind + "\n"
                + "보낸 회원: " + loginId + "\n"
                + "보낸 시각: " + LocalDateTime.now(ZoneId.of("Asia/Seoul")).format(TIME) + " (한국 시간)\n"
                + "기기: " + (device.isEmpty() ? "-" : device) + "\n\n"
                + content + "\n");
        try {
            mail.send(message);
        } catch (MailException e) {
            return error(502, "메일을 보내지 못했습니다. 잠시 후 다시 시도해 주세요.");
        }
        lastSent.put(loginId, now);
        return ResponseEntity.ok(Map.of("message", "관리자에게 보냈습니다."));
    }

    private static ResponseEntity<?> error(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }
}
