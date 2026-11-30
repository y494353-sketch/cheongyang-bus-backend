# 청양버스 서버 (Spring Boot + MySQL)

앱 ↔ 이 서버 ↔ MySQL 순서로 연결됩니다. 앱은 MySQL에 직접 붙지 않습니다.

## 1. MySQL 준비 (MySQL 8.0.16 이상)

`db/01_schema.sql` → `db/02_seed.sql` 순서로 실행합니다. 01은 `cheongyang_bus` DB를 지우고 새로 만듭니다.
그다음 `db/03_community.sql` → `db/04_community_comments.sql` → `db/05_route_review.sql`(노선 평가)을 실행합니다. 03~05는 이미 쓰는 DB에 실행해도 기존 데이터를 지우지 않습니다.
02에는 관리자 계정(아이디 `admin` / 비밀번호 `admin1234`)이 들어 있습니다.

```bash
mysql -u root -p --default-character-set=utf8mb4 < db/01_schema.sql
mysql -u root -p --default-character-set=utf8mb4 < db/02_seed.sql
mysql -u root -p --default-character-set=utf8mb4 < db/03_community.sql
mysql -u root -p --default-character-set=utf8mb4 < db/04_community_comments.sql
mysql -u root -p --default-character-set=utf8mb4 < db/05_route_review.sql
```

서버 전용 계정을 만들어 root 대신 씁니다.

```sql
CREATE USER 'cybus'@'localhost' IDENTIFIED BY '여기에_비밀번호';
GRANT SELECT, INSERT, UPDATE, DELETE ON cheongyang_bus.* TO 'cybus'@'localhost';
```

## 2. 서버 실행 (JDK 17 이상)

DB 비밀번호는 코드에 넣지 않고 환경변수 `DB_PASSWORD`로 넘깁니다.

```bash
cd server
chmod +x gradlew                      # zip으로 받으면 실행 권한이 빠져 있음
DB_PASSWORD=여기에_비밀번호 ./gradlew bootRun
```

Windows:

```bat
cd server
set DB_PASSWORD=여기에_비밀번호
gradlew.bat bootRun
```

계속 띄워 둘 때는 `./gradlew bootJar` 후 `java -jar build/libs/cheongyangbus-server-1.0.jar`.
MySQL이 다른 컴퓨터에 있으면 `DB_URL`, 계정 이름이 다르면 `DB_USER` 환경변수도 넘깁니다.

### 건의 사항·버그 리포트 메일 설정

앱의 내 정보 › 건의 사항·버그 신고는 서버가 관리자 메일로 보냅니다. 보내는 메일 계정도 코드에 넣지 않고 환경변수로 넘깁니다.

| 환경변수 | 내용 | 기본값 |
|---|---|---|
| `MAIL_USERNAME` | 보내는 메일 주소 (예: 팀 Gmail) | 없음 — 비어 있으면 신고 API가 503 |
| `MAIL_PASSWORD` | 그 계정의 비밀번호. Gmail은 2단계 인증을 켜고 만든 **앱 비밀번호** 16자리 | 없음 |
| `REPORT_TO` | 받을 관리자 메일 | `admin@example.com` |
| `MAIL_HOST` / `MAIL_PORT` | Gmail이 아니면 그 메일 서비스의 SMTP 주소·포트 | `smtp.gmail.com` / `587` |

```bat
set DB_PASSWORD=여기에_비밀번호
set MAIL_USERNAME=보내는주소@gmail.com
set MAIL_PASSWORD=앱비밀번호16자리
set REPORT_TO=관리자주소@gmail.com
gradlew.bat bootRun
```

확인: 브라우저에서 `http://서버주소:8080/api/schedules?origin=청양&dest=대전` → 시간표 JSON이 나오면 정상.
(서버 방화벽에서 8080 포트를 열어야 휴대폰이 접속할 수 있습니다.)

## 3. 앱 연결

`app/src/main/java/com/example/cheongyangbus/data/Api.kt`의 `BASE_URL`을 `http://서버주소:8080`으로 바꿉니다.

## API

| 요청 | 내용 | 응답 |
|---|---|---|
| `POST /api/auth/signup` `{loginId, password}` | 회원가입 (BCrypt 해시 저장) | 201 가입 / 409 아이디 중복 |
| `POST /api/auth/login` `{loginId, password}` | 로그인 | 200 `{loginId, role, token}` / 401 실패 |
| `POST /api/auth/logout` | 로그아웃 (토큰 폐기) | 200 |
| `GET /api/regions?origin=청양` 또는 `?dest=청양` | 시간표가 있는 지역 목록 | 목록 |
| `GET /api/schedules?origin=청양&dest=대전` | 시간표 (출발 시각 순) | 목록 |
| `GET /api/notices` | 공지사항 (최신순) | 목록 |
| `GET /api/favorites?loginId=아이디` | 내 즐겨찾기 (각 편에 `active`: 1 운행 / 0 관리자가 삭제한 노선·시간표) | 목록 |
| `POST /api/favorites` `{loginId, scheduleId}` | 즐겨찾기 추가 | 200 |
| `DELETE /api/favorites?loginId=아이디&scheduleId=1` | 즐겨찾기 해제 | 200 |

시간표 한 편: `{scheduleId, routeId, originRegion, originTerminal, destRegion, destTerminal, departure, arrival, durationText}`

### 건의 사항·버그 리포트 API

| 요청 | 내용 | 응답 |
|---|---|---|
| `POST /api/reports` `{type, content, device}` + `X-Auth-Token` | `type`은 `SUGGESTION`(건의 사항) 또는 `BUG`(버그 리포트), 내용 1~2,000자. 관리자 메일로 `[청양버스] 버그 리포트 - 아이디` 제목의 메일을 보냄 (보낸 회원·시각·기기 포함). 한 회원당 1분에 한 번 | 200 / 400 입력 오류 / 401 로그인 필요 / 429 너무 자주 / 502 메일 발송 실패 / 503 메일 설정 없음 |

### 노선 평가 API

로그인 응답의 `token`을 `X-Auth-Token` 헤더로 보내야 합니다 (없거나 만료되면 401). 작성자는 서버가 토큰으로 정합니다.

| 요청 | 내용 | 응답 |
|---|---|---|
| `GET /api/routes/{routeId}/reviews` | 노선 평가 목록 (최신순). 사용 중지된 노선도 조회 가능 | 200 `{"items": [...]}` / 404 없는 노선 |
| `POST /api/routes/{routeId}/reviews` `{rating, comment}` + `Idempotency-Key` 헤더 | 평가 등록 (별점 1~5, 후기 1~1,000자). 같은 키로 다시 보내면 처음 평가를 그대로 돌려줌 | 201 등록 / 200 같은 요청 재전송 / 404 없거나 사용 중지된 노선 / 409 같은 키에 다른 내용 / 422 입력 오류 |

평가 한 건: `{id, routeId, author: {id, displayName}, rating, comment, createdAt}` — `createdAt`은 UTC `2026-11-30T03:12:45.123Z` 형식

### 관리자 API

로그인 응답의 `token`을 `X-Auth-Token` 헤더로 보내야 하고, 관리자(`users.role = 'ADMIN'`)가 아니면 401입니다.
토큰은 서버 메모리에만 있어서 서버를 다시 켜면 관리자도 다시 로그인해야 합니다.
실패하면 `{"message": "이유"}`를 같이 보냅니다.

| 요청 | 내용 | 응답 |
|---|---|---|
| `GET /api/admin/routes` | 노선 목록 (노선별 시간표 수 포함) | 목록 |
| `POST /api/admin/routes` `{originRegion, originTerminal, destRegion, destTerminal}` | 노선 추가 (새 지역·터미널은 함께 생성, 터미널을 비우면 지역 이름 사용) | 201 / 400 / 409 이미 있음 |
| `DELETE /api/admin/routes/{id}` | 노선 삭제 = **사용 중지** (DB에서 지우지 않음). 그 노선 시간표는 검색에서 빠지고, 즐겨찾기에는 `active: 0`으로 남음. 같은 노선을 다시 추가하면 다시 사용 | 200 / 404 |
| `GET /api/admin/schedules` | 전체 시간표 | 목록 |
| `POST /api/admin/schedules` `{routeId, departure, arrival}` | 시간표 추가 (HH:mm 검증) | 201 / 400 / 409 같은 출발 시각 |
| `PUT /api/admin/schedules/{id}` `{routeId, departure, arrival}` | 시간표 수정 | 200 / 400 / 404 / 409 |
| `DELETE /api/admin/schedules/{id}` | 시간표 삭제 = **사용 중지** (DB에서 지우지 않음). 검색에서 빠지고 즐겨찾기에는 `active: 0`으로 남음. 같은 노선·같은 출발 시각을 다시 추가하면 다시 사용 | 200 / 404 |
| `POST /api/admin/notices` `{title, content}` | 공지 등록 | 201 / 400 |
| `PUT /api/admin/notices/{id}` `{title, content}` | 공지 수정 | 200 / 400 / 404 |
| `DELETE /api/admin/notices/{id}` | 공지 삭제 | 200 |
| `GET /api/admin/users` | 회원 목록 (비밀번호 해시 제외) | 목록 |
| `DELETE /api/admin/users/{loginId}` | 회원 삭제 (즐겨찾기·노선 평가도 삭제, 관리자는 불가) | 200 / 400 / 404 |
