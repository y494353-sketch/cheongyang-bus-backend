-- =====================================================================
--  노선 평가 (별점·후기) 테이블
--  사용 중인 DB에 그대로 실행해도 됩니다 (이미 있으면 건너뜀).
--  처음 설치: 01_schema → 02_seed → 03_community → 04_community_comments → 05_route_review
--
--  평가는 노선(route) 단위입니다. 같은 노선의 여러 출발편은 평가를 함께 씁니다.
--  같은 회원·같은 노선·같은 등록 요청 키(request_key)는 한 번만 저장됩니다 (재전송 중복 방지).
-- =====================================================================
USE cheongyang_bus;
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS route_review (
  review_id    BIGINT         NOT NULL AUTO_INCREMENT COMMENT '평가 번호',
  route_id     INT            NOT NULL                COMMENT '노선',
  user_id      INT            NOT NULL                COMMENT '작성 회원',
  rating       TINYINT        NOT NULL                COMMENT '별점 1~5',
  comment      VARCHAR(1000)  NOT NULL                COMMENT '후기 (앞뒤 공백 제거, 최대 1,000자)',
  request_key  VARCHAR(64)    NOT NULL                COMMENT '앱이 만든 등록 요청 키 (UUID)',
  created_at   DATETIME(3)    NOT NULL                COMMENT '작성 시각 (UTC)',
  PRIMARY KEY (review_id),
  UNIQUE KEY uk_review_request (user_id, route_id, request_key),
  KEY idx_review_route_time (route_id, created_at),
  CONSTRAINT fk_review_route FOREIGN KEY (route_id) REFERENCES route (route_id),
  CONSTRAINT fk_review_user  FOREIGN KEY (user_id)  REFERENCES users (user_id) ON DELETE CASCADE,
  CONSTRAINT ck_review_rating CHECK (rating BETWEEN 1 AND 5)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '노선 평가';
