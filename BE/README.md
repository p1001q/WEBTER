# WEBTER 백엔드

Spring Boot(Java 21) 기반 API 서버입니다. 인증·계정·서비스·평가/리뷰/댓글·저장·알림·신고·독립 팀·모음터·공유/분석 기반과 P1 API를 포함하며 Flyway V1~V36이 있습니다. 2026-12-04 develop(P1-7 #119 병합 커밋 5980285) 기준입니다. 운영에는 P1-1~6(#115, V19~V34 적용)까지 배포됐고 P1-7·P1-11(V35·V36 포함)은 병합 완료·배포 대기입니다. 범위와 상태는 문서 마지막 "P1 API 구현 현황"과 PM/docs/P1_개발인계.md를 참고합니다.

## 실행 환경

| 항목 | 버전 |
|---|---|
| Java | 21 (LTS) |
| Spring Boot | 4.1.2 |
| Gradle | 9.8.2 (래퍼 `./gradlew` 사용, 별도 설치 불필요) |
| DB | PostgreSQL 17 |

프로젝트는 Java 21을 기준으로 구성했습니다. 버전을 변경하면 `build.gradle`의 toolchain, `Dockerfile`, `.github/workflows/backend-check.yml`을 함께 맞춥니다.

## 로컬 실행

DB를 먼저 띄웁니다(Docker 필요).

```sh
cd BE
docker compose up -d db
./gradlew bootRun
```

기본(`local`)은 서버 메모리 세션이라 Redis 없이 실행됩니다. Redis 세션으로 확인하려면 Redis를 함께 띄우고 `redis-session` 프로파일을 추가합니다.

```sh
docker compose up -d db redis
SPRING_PROFILES_ACTIVE=local,redis-session ./gradlew bootRun
```

FE·BE·DB·Redis를 한 번에 띄우려면 저장소 루트의 `compose.yml`을 사용합니다(루트 [README](../README.md) 참고).

`bootRun`은 `local` 프로파일로 실행되고 `BE/.env`를 선택적으로 읽습니다. 비밀값은 이 파일 또는 로컬 환경변수로만 제공하고 커밋하지 않습니다. 기본 접속 정보는 `compose.yml`과 같은 `localhost:5432`, `webter/webter`입니다. 종료는 `docker compose down`이고, 데이터까지 지우려면 `down -v`를 씁니다.

## 명령어

| 명령어 | 용도 |
|---|---|
| `./gradlew bootRun` | 로컬 실행(`local` 프로파일) |
| `./gradlew test` | 테스트. Testcontainers가 운영과 같은 PostgreSQL 17과 Redis 7.4를 컨테이너로 띄우므로 Docker가 필요하다 |
| `./gradlew build` | 테스트 + 실행 jar 빌드 (`build/libs/app.jar`) |
| `docker build -t webter-backend .` | Docker 이미지 빌드 |

Docker 이미지는 JVM 힙을 컨테이너 메모리의 60%로 제한합니다(`Dockerfile`). 운영 compose의 앱 메모리 제한(768MiB)에서 힙 밖 메모리가 쓸 공간을 남기기 위한 값이며, 제한이 바뀌면 함께 조정합니다.

## 헬스체크

| 경로 | 의미 |
|---|---|
| `/health` | 전체 상태 |
| `/health/liveness` | 프로세스 생존 |
| `/health/readiness` | 요청을 받을 준비 상태(DB 연결 포함, Redis 세션이면 Redis 연결도 포함). DB가 내려가면 5초 안에 503, Redis가 응답하지 않아도 503 |

`IN/`의 배포 설정이 기본으로 기대하는 경로(`/health`)와 같습니다. DB 연결 대기 시간은 기본 30초 대신 5초(`spring.datasource.hikari.connection-timeout`)로 줄여, DB 장애 때 일반 요청도 5초 안에 실패합니다.

## 환경변수

`BE/.env.example`에 같은 목록이 있습니다. 비밀값은 코드와 레포에 넣지 않습니다.

| 변수 | 기본값 | 설명 |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | (`bootRun`만 `local`) | 운영에서는 지정하지 않는다 |
| `PORT` | `8080` | 수신 포트 |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `5432` / `webter` | DB 주소 |
| `DB_USER` / `DB_PASSWORD` | 없음 (`local`은 `webter`) | DB 계정 |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis 주소(로그인 세션 저장소). 메모리 세션(`local`·`test` 기본)에서는 쓰지 않는다 |
| `REDIS_PASSWORD` | 없음 | Redis 비밀번호 |
| `CORS_ALLOWED_ORIGINS` | 없음 (`local`은 `http://localhost:3000`) | API 호출을 허용할 프론트엔드 origin. 쉼표로 여러 개 지정 |
| `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | 없음 | 웹 OAuth 클라이언트 정보. 미설정이면 로그인 시작은 503이며 테스트용 인증으로 대체하지 않는다 |
| `AUTH_FRONTEND_ORIGIN` | `http://localhost:3000` | 로그인 후 이동할 프론트 origin. 경로·쿼리 없이 지정 |
| `AUTH_BACKEND_ORIGIN` | `http://localhost:8080` | 구글 콜백 주소를 조립할 백엔드 origin |
| `IMAGE_BUCKET` | 없음 | 이미지 저장 버킷. 비어 있으면 이미지 업로드는 꺼진다(업로드 API 503) |
| `IMAGE_REGION` | `ap-northeast-2` | 버킷 리전 |
| `IMAGE_S3_ENDPOINT` / `IMAGE_S3_PUBLIC_ENDPOINT` | 없음 | AWS가 아닌 S3 호환 저장소(로컬)를 쓸 때만 지정. 앞은 서버가, 뒤는 브라우저가 접속하는 주소 |
| `IMAGE_PUBLIC_BASE_URL` | 없음 | 저장한 이미지 주소의 앞부분(CloudFront 주소 등). 이 주소로 시작하는 이미지만 서비스에 연결할 수 있다 |
| `IMAGE_S3_ACCESS_KEY` / `IMAGE_S3_SECRET_KEY` | 없음 | 저장소 접근 키. 로컬은 S3 호환 저장소용 임의 값, 운영은 전용 IAM 사용자 키. 비우면 AWS 기본 자격증명 체인을 쓴다 |
| `WALLET_IDENTITY_SALT` | 없음 (`local`은 개발용 값) | 웹전 보상 재가입 중복 방지용 HMAC 비밀값. 비어 있으면 가입·첫 등록 보상을 지급하지 않는다 |
| `TOSS_SECRET_KEY` | 없음 | 토스페이먼츠 테스트 시크릿 키(`test_`로 시작할 때만 테스트 충전이 켜진다). 실제 키는 쓰지 않는다 |
| `APP_ANALYTICS_ENABLED` | `false` | 자체 상세 분석 수집 API의 저장 스위치. 꺼져 있으면 요청은 검증만 하고 저장하지 않는다. 처리 근거·고지 검토 뒤에만 켠다 |
| `SESSION_TIMEOUT` | `30m` | 비활동 기준 만료 시간. 메모리·Redis 세션 공통이며 현재 구현값이고 운영 정책은 미정 |
| `SESSION_COOKIE_SECURE` | `true` (`local`은 `false`) | HTTPS 환경은 Secure 쿠키 사용 |

## CORS

다른 origin의 프론트에서 호출하려면 `CORS_ALLOWED_ORIGINS`에 정확한 origin을 등록하고 요청에 `credentials: "include"`를 사용합니다. 세션 쿠키를 사용하므로 와일드카드 origin은 쓰지 않습니다. MVC의 `CorsConfig`를 Spring Security에서도 사용합니다. CORS 허용만으로 다른 사이트 간 쿠키 전달이 해결되지는 않으며 운영 도메인·프록시 구성은 미정입니다.

## 스키마 관리

- **로컬(`local`)·테스트(`test`)**: 스키마는 Flyway가 `src/main/resources/db/migration/`의 SQL로 만들고(`spring.flyway.enabled: true`), JPA는 엔티티와 DB가 맞는지 검증만 합니다(`ddl-auto: validate`). 엔티티가 DB와 다르면 앱이 시작할 때 오류가 납니다. CHECK·부분 인덱스·복합 FK 같은 제약은 JPA가 만들 수 없어서 SQL로 관리합니다.
- **운영**: 자동 생성을 쓰지 않습니다(`ddl-auto: none`). 앱 DB 계정에는 테이블 변경 권한이 없다는 `IN/` 설계에 맞춘 것입니다.
- **마이그레이션 규칙**: V1 초기 스키마·V2 카테고리/동의 문구·V3 수락 초대 제약·V4 닉네임 규칙 등이 있고, V14는 사용자 데이터를 초기화한 뒤 팀·모음터 구조를 추가합니다(ADMIN 회원·카테고리·약관 유지). V3·V4는 이미 앞 버전을 적용한 로컬 DB를 재생성하지 않도록 새 파일로 추가했고, 이후 스키마 변경도 새 파일(V5~)로 추가하며 V1은 수정하지 않습니다. 공유 DB에 적용한 SQL은 적용 이력과 팀 동기화를 확인합니다. 첫 배포 이후에는 적용한 파일을 바꾸지 않고 새 버전으로 추가합니다. 운영 DB에는 DDL 권한이 있는 관리자 계정으로 따로 실행하며, 실행 방법은 서버 환경이 정해질 때 정리합니다(`application.yaml`의 기본값은 `enabled: false`).
- **로컬 DB 다시 만들기**: `docker compose down -v && docker compose up -d`(데이터가 모두 지워집니다).

## 구조

```
BE/
├─ src/main/java/com/webter/
│  ├─ global/                       공통 기반(config, response, exception, entity, security)
│  └─ domain/<기능>/                기능별 패키지(user, webservice, review 등). 안에 controller·service·repository·entity·dto·exception을 둔다
├─ src/main/resources/
│  ├─ application.yaml              공통 설정(환경변수 기반)
│  ├─ application-local.yaml        로컬 개발 설정
│  └─ db/migration/                 Flyway 마이그레이션(V1 초기 23개 테이블, V2 기본 데이터, V3 수락 초대 제약)
├─ src/test/                        테스트(test 프로파일, Testcontainers PostgreSQL)
├─ Dockerfile                       멀티스테이지 이미지(비루트 실행)
└─ compose.yml                      로컬 개발용 PostgreSQL·Redis
```

## API 공통 규칙

- 모든 응답은 `ApiResponse`(`success`, `code`, `message`, `data`) 형식입니다. 실패하면 `data`는 비고 `code`로 원인을 구분합니다. 입력 검증 실패는 `data`에 필드별 메시지가 담깁니다.
- 업무 규칙 위반은 `BusinessException(ErrorCode)`를 던지면 `GlobalExceptionHandler`가 오류 응답으로 바꿉니다. 공통 코드는 `CommonErrorCode`, 기능별 코드는 각 기능 패키지의 `exception`에 둡니다. 코드 형식은 `{기능}_{HTTP 상태}_{번호}`입니다(예: `COMMON_404_01`).
- 예상하지 못한 예외는 내용을 응답에 담지 않습니다. DB 예외는 PostgreSQL 오류 원문에 키 값이 포함될 수 있어 Hibernate의 JDBC 오류 원문 로깅을 끄고 예외 종류·SQLState만 기록합니다. 구글 sub·이메일·토큰·비밀값을 로그에 추가하지 않습니다.
- 엔티티의 시각 컬럼은 `BaseCreatedEntity`(created_at) 또는 `BaseTimeEntity`(created_at + updated_at)를 상속해 자동으로 채웁니다.
- API 문서(Swagger UI)는 로컬에서만 열립니다(`http://localhost:8080/swagger-ui.html`).

## 인증·회원 API

구글 OIDC 범위는 `openid email`입니다. 구글 sub로 계정을 식별하며 이메일은 식별자로 쓰지 않습니다. 검증된 이메일만 비공개 회원 정보로 저장하고 구글 토큰·프로필 사진은 보관하지 않습니다. 로그인 후 `WEBTER_SESSION` 쿠키(HttpOnly, SameSite=Lax, 운영 기본 Secure)로 서버 세션을 사용합니다.

| 메서드 | 경로 | 용도·접근 |
|---|---|---|
| GET | `/api/auth/login/google?returnTo=...` | 로그인 시작. 구글 인증 화면으로 이동 |
| GET | `/login/oauth2/code/google` | Spring Security가 처리하는 구글 콜백 |
| GET | `/api/auth/csrf` | 변경 요청에 사용할 `headerName`, `token` 조회 |
| GET | `/api/auth/session` | 비회원도 200. 현재 로그인 상태와 본인 정보 조회 |
| GET | `/api/auth/username-available?username=...` | 가입 대기 세션만 아이디 중복 확인. 응답 `available` |
| POST | `/api/auth/signup` | 가입 대기 세션의 온보딩 최종 제출. 성공 201 |
| POST | `/api/auth/logout` | 현재 세션 무효화·쿠키 삭제 |
| PUT | `/api/users/me` | 회원 본인의 계정 설정 저장 |
| DELETE | `/api/users/me` | 회원 본인 탈퇴·현재 세션 무효화 |
| GET | `/api/policies/current` | 현재 약관 목록(`documentType`, `version`, `title`). 본문 조회 API는 아님 |

JSON 응답은 `ApiResponse`를 따릅니다. 로그인 시작·콜백은 리디렉션을 사용합니다. POST·PUT·DELETE 요청은 쿠키와 함께 `/api/auth/csrf`가 알려 준 헤더 이름·토큰을 보내야 합니다. 권한이 필요한 요청은 비로그인 401, 가입 대기의 회원 API 접근 등은 403입니다.

### 로그인 상태와 가입

`GET /api/auth/session`의 `data`는 `status`, `pending`, `member`입니다. 해당하지 않는 필드는 null입니다.

- `ANONYMOUS`: 비로그인. `pending`, `member` 모두 null.
- `SIGNUP_PENDING`: 구글 인증만 완료. `pending.email`은 본인 확인용 비공개 이메일이며 회원 권한은 없습니다. 이 단계에서는 DB에 회원을 저장하지 않습니다.
- `MEMBER`: 가입 완료. `member`는 `id`, `username`, `nickname`, `email`, `bio`, `links`(kind/url), `role`, `accountStatus`, `interests`(카테고리 코드)를 담습니다.

가입 본문은 `username`, `nickname`, `interests`(코드 배열, 건너뛰면 빈 배열), `consents`(`documentType`, `version` 배열)입니다. 이용약관 `TERMS`, 개인정보 수집·이용 `PRIVACY`, 만 14세 확인 `AGE_CONFIRMATION`의 현재 버전을 각각 한 번씩 보내야 합니다. 회원·소셜 연결·동의·관심 카테고리는 한 트랜잭션으로 저장하고 실패하면 전부 롤백합니다.

최종 제출의 아이디 중복은 `USER_409_01`, 이미 가입한 구글 계정은 `USER_409_02`, 약관 버전 변경은 `USER_409_03`입니다. 약관이 바뀌면 새 버전에 자동 동의시키지 않고 프론트가 버전 재조회·동의 해제·약관 단계 복귀를 처리합니다. 기존 회원 전체 재동의 API·정책은 이번 범위가 아닙니다.

### 계정 설정과 탈퇴

`PUT /api/users/me`는 `username`, `nickname`, `bio`, `links`(`kind`, `url`), `interests`, `contactEmail`을 전체 전송합니다. 소개는 최대 80자, 링크는 종류별 1개·최대 6개, 관심 카테고리는 최대 3개입니다. `contactEmail`(공개 연락 이메일)은 로그인 이메일과 별개의 선택 항목으로, 앞뒤 공백을 지운 뒤 비어 있으면 `null`로 저장하고 형식이 틀리면 `USER_400_05`로 거절합니다. 내 계정 응답과 공개 프로필(`GET /api/users/{id}`)에 함께 내려갑니다. 링크는 http(s)만 허용하며 스킴이 없으면 `https://`를 붙입니다. **보완한 최종 주소까지 300자**로 제한합니다. 응답의 링크는 종류 이름순이므로 프론트 입력칸도 실제 응답과 동기화합니다.링크 앞뒤에서는 ASCII 공백(스페이스·탭·개행)만 지우고, NBSP 등 유니코드 공백·제어문자와 점 구간(`.`·`..`, `%2e`·이중 인코딩 포함)이 든 주소는 거절합니다.
아이디(`username`)는 3~30자의 영문·숫자·마침표·밑줄(마침표 시작·끝·연속 불가)이며 대소문자를 받아 **소문자로 저장·중복 비교**합니다(규칙은 `PublicIdPolicy`). 아이디는 최근 14일 안에 최대 2번 바꿀 수 있고(서버 시간 기준, 이력은 `username_changes`), 초과하면 `USER_400_06`과 다음 변경 가능 시각이 든 안내로 거절합니다. 내 계정 응답의 `usernameChange`(`remaining` 0~2, `nextChangeAt`: 0일 때 가장 오래된 변경 + 14일, 아니면 null)로 남은 횟수를 알 수 있습니다.

탈퇴는 회원 행을 삭제합니다. 현재 DB 외래키에 따라 등록 서비스·좋아요·저장·동의·알림은 삭제하고 리뷰·댓글은 작성자를 비워 둡니다. 같은 구글 계정으로 재가입하면 새 회원입니다. 개인 서비스·모음터는 삭제하고 팀 소속은 제거하며, 마지막 소유자인 팀이 있으면 탈퇴를 거절합니다(팀 API 절).

새 닉네임 정책은 최소 1글자·가중 길이 16칸(완성형 한글 2, 영문/숫자/공백 1), 중간 단일 공백, 초성·모음·특수문자·이모지 금지입니다. 정책서에 확정했고 FE·BE 검증에 적용했습니다. BE는 `ValidNickname`(가입·계정 설정 요청)이 가중 길이와 허용 문자를 검사하며 아이디 규칙(`UserPatterns.USERNAME`)과 별개입니다. 부적절한 닉네임 금지는 정책이며 자동 욕설 필터는 두지 않습니다.

### 프론트 이동·로컬 설정

- 기존 회원 로그인 성공: 허용된 `returnTo`로 이동. 신규 인증 성공: `/onboarding?back=...`. 취소·실패: `/login?error=cancelled|failed&back=...`.
- `returnTo`는 내부 경로만 허용하며 외부 URL·역슬래시·제어문자·경로 우회 등은 차단합니다. 콜백과 프론트 이동은 설정된 origin을 기준으로 합니다.
- 이 PC의 독립 검증 포트는 BE `18082`, FE `3100`입니다. 이 구성이면 `PORT=18082`, `AUTH_BACKEND_ORIGIN=http://localhost:18082`, `AUTH_FRONTEND_ORIGIN=http://localhost:3100`, `CORS_ALLOWED_ORIGINS=http://localhost:3100`을 맞춥니다. HTTP 로컬에만 `SESSION_COOKIE_SECURE=false`를 사용합니다.
- Google Console의 웹 OAuth 클라이언트에는 콜백 `http://localhost:18082/login/oauth2/code/google`을 정확히 등록합니다. 클라이언트 ID·secret은 로컬 환경으로만 제공합니다. 이 문서 수정에서 콘솔 설정은 바꾸지 않았습니다.
- 인증 구현 자체는 기존 Flyway V1~V3를 사용합니다. 닉네임 최소 1글자를 허용하려고 `V4__allow_single_character_nickname.sql`을 추가했습니다(`users.nickname` CHECK를 2~20자에서 1~20자로 교체, 앞뒤 공백 금지는 유지). 형식·가중 길이는 애플리케이션이 검증합니다. 운영 DB에는 실행하지 않았으며 운영 스키마 변경은 관리자 계정으로 따로 적용해야 합니다.

### 검증 범위

2026-11-04 Java 21·독립 Testcontainers PostgreSQL에서 BE 전체 95개 테스트가 통과했습니다(닉네임 정책 적용 후 재실행 결과). 신규·기존 사용자, 가입 저장·롤백, 닉네임 가중 길이 경계, 권한·CSRF·세션 교체/유지/만료·로그아웃/탈퇴, 취소/실패·잘못된 복귀 경로, 약관 변경 재제출·링크 길이 경계·DB 오류 로그를 검사합니다. OIDC 흐름 자동 테스트는 가짜 공급자이며 실제 Google 검증과 구분합니다.

실제 Google 브라우저 재검증은 사용자가 완료했다고 보고했습니다. 이는 사용자 수동 검증 결과이며 이번 자동 테스트·문서 수정 중 재수행한 검증과 구분합니다. 닉네임 정책 적용 후의 실제 브라우저 확인은 아직 하지 않았습니다.

## 서비스 조회 API

로그인 없이 쓸 수 있고 공개 서비스만 돌려줍니다. 비공개(임시 비공개·최종 비공개) 서비스는 목록에 나오지 않고, 상세는 제작자 본인과 관리자만 볼 수 있으며 그 밖에는 404입니다.

| 메서드 | 경로 | 용도 |
|---|---|---|
| GET | `/api/categories` | 서비스 용도 카테고리(`code`, `name`, `sortOrder`) |
| GET | `/api/services` | 공개 서비스 목록(필터·정렬·검색·페이지) |
| GET | `/api/services/{id}` | 서비스 상세 |

- **목록 조건**: `q`(이름·한 줄 소개·설명·태그·카테고리 이름 검색과 표현 연결), `category`, `type`, `device`, `price`, `team`(팀 소유 서비스), `ownerUser`(그 회원의 개인 서비스), `language`, `availability`. 여러 값은 쉼표로 보내며 같은 항목 안은 OR, 항목 사이는 AND입니다. 값은 DB 코드값(예: `PLAY`, `SIDE`, `MOBILE`, `FREE`)입니다.
- **정렬**: `sort`는 `LATEST`(기본), `TRENDING`(최근 3일 점수), `POPULAR`(`period`로 `WEEK`·`MONTH`·`ALL`, 기본 전체), `RELEVANCE`(검색어 필요, 이름 3점·태그 2점·소개·설명·카테고리 이름 1점). 현재 서비스 공식 인기 점수는 유효 이용하기 ×1 + 현재 유효 추천 ×3 + 현재 유효 저장 ×5입니다. 리뷰 글 투표/하트 LIKE와 구분합니다. 기간은 일간 KST 당일 0시·주간 7일·월간 30일·트렌딩 72시간입니다. 정확한 지원 enum은 실제 API 계약을 따릅니다.
- **표현 연결 검색**: 검색어에 정해 둔 표현(예: `엑셀`, `심심풀이`, `공부`)이 들어 있으면 연결된 카테고리의 서비스도 결과에 넣습니다(`SearchExpressions`, 외부 호출·오타 보정 없음). 검색어와 표현은 소문자로 바꾸고 공백을 지워 포함 여부를 보며, 3자 이하 영문·숫자 표현(`ai`, `pdf` 등)은 단어 단위로만 비교합니다. 어느 정렬에서든 직접 일치한 서비스가 표현으로만 연결된 서비스보다 앞에 옵니다. 다른 어절이 있으면 한 글자 어절과 꾸밈말(`같은`, `될만한` 등)은 직접 일치 비교에서 뺍니다. 검색어가 있으면 응답에 `search`(`directTotal`: 직접 일치 수, `mappedCategories`: 연결한 카테고리 코드)가 붙습니다.
- **페이지**: `page`(0부터), `size`(기본 20, 최대 100). 응답은 `items`, `page`, `size`, `total`입니다.
- **응답의 집계**: `views`, `clicks`, `likes`, `saves`, `reviews`(`up`·`down`·`none`), `scores`(`threeDays`·`week`·`month`)는 저장된 기록에서 계산합니다. 집계에서 제외된 클릭, 제작자 리뷰, 숨겨진 리뷰는 세지 않습니다.
- **제작자 정보**: `id`, `username`, `nickname`만 공개하고 이메일은 담지 않습니다.

### 서비스 등록·관리 API

가입을 완료한 회원만 쓰며 상태를 바꾸는 요청은 CSRF 토큰이 필요합니다. 수정·삭제·운영 상태·버전 기록은 개인 소유자, 소유 팀 구성원(삭제는 소유자·관리자만, 팀 API 참고), 운영자만 할 수 있고, 권한이 없으면 서비스가 없는 것처럼 404로 답합니다.

| 메서드 | 경로 | 용도 |
|---|---|---|
| POST | `/api/services` | 서비스 등록(성공 201, 응답은 서비스 상세) |
| PUT | `/api/services/{id}` | 서비스 수정(등록 항목 전체 교체. 운영·공개 상태와 버전 기록은 바뀌지 않음) |
| DELETE | `/api/services/{id}` | 서비스 삭제(리뷰·댓글·버전 기록·좋아요·저장도 함께 삭제) |
| PUT | `/api/services/{id}/availability` | 운영 중/운영 중지 전환(`status`, 중지는 `reason` 필수·60자 이하) |
| PUT | `/api/services/{id}/versions` | 버전 기록을 보낸 목록으로 맞춤(`id`가 있으면 수정, 없으면 추가, 빠진 기록은 삭제) |
| POST | `/api/services/url-check` | 서비스 주소 검사(`url`, 수정 화면은 `selfId`). 결과는 항상 200이고 `state`가 `OK`·`FORMAT`·`DUPLICATE`·`UNREACHABLE` |
| GET | `/api/users/me/services` | 내가 등록한 서비스 전체(비공개·운영 중지 포함, 최신순) |

- **등록 규칙**: 이름 30자, 한 줄 소개 60자, 상세 설명 5000자, 서비스 용도 1~3개(코드, 첫 번째가 대표), 태그 10개 이하(앞의 `#` 제거, 대소문자 무시 중복 제거), 미리보기 8장 이하. 서비스 주소는 `https`만 받고 `github.com`·`gitlab.com`·`bitbucket.org`는 거절합니다. GitHub 링크는 저장소 주소만 받습니다. `ownership`은 `PERSONAL`/`TEAM`/`NEW_TEAM`입니다. 기존 팀은 `teamId`, 새 팀은 `team` 생성 입력을 사용하며 생략하면 개인 등록입니다. 구성원·한도 검증 후 등록 성공 트랜잭션에서 소유 주체를 확정하고 이후 변경하지 않습니다. 등록 확인 동의(`agreeRegistration`)가 필요합니다.
- **하루 등록 한도**: 한 계정당 하루 5개(한국 시간 기준). 중복·검증 실패처럼 저장에 실패한 요청은 횟수를 쓰지 않습니다. 등록 제한(`REGISTRATION_RESTRICTED`) 계정은 등록할 수 없습니다.
- **주소 중복**: 앞뒤 공백·끝의 `/`·대소문자를 무시하고 같은 주소는 등록할 수 없습니다. 수정 때 주소를 바꾸면 다시 검사합니다.
- **주소 검사의 접속 확인**: 서버가 주소로 GET 요청을 보내 상태 코드가 500 미만이면 접속 가능으로 봅니다. 사설·루프백·링크 로컬 주소는 접속하지 않고 리디렉션은 따라가지 않습니다. 확인한 주소와 실제 접속 주소가 달라질 수 있는 한계(DNS 재조회)가 있고, 정책서가 정한 최종 검사 방식은 아닙니다. 등록·수정은 `UrlSecurityChecks.requireChecked`로 검사하며, 수정은 주소 변경 시 검사합니다. 새 URL 검증과 트랜잭션 안 캐시 확인을 구분합니다. 외부 실제 이용 성공을 보장하는 API는 아닙니다.
- **이미지 주소**: 아이콘·썸네일·미리보기는 "이미지 업로드 API"로 올린 이 서버의 이미지 주소(`imageUrl`)만 받습니다. 외부 주소나 다른 경로는 `SERVICE_400_06`, 저장소에 없거나 실제 이미지가 아니면 `UPLOAD_400_03`·`UPLOAD_400_04`로 거절합니다. 수정할 때는 새로 연결하는 이미지만 저장소에서 확인하며, 확인은 DB 트랜잭션 밖에서 합니다. 이미지 저장소 설정(`IMAGE_BUCKET`)이 없으면 이미지를 연결할 수 없습니다(이미지 없는 서비스는 등록됩니다).

## 프로필·마이페이지 API

| 메서드 | 경로 | 용도·접근 |
|---|---|---|
| GET | `/api/users/{id}` | 제작자 프로필(공개). `username`, `nickname`, `bio`, `links`, `serviceCount`, `receivedLikes`. 이메일은 담지 않고 없거나 공개되지 않은 사용자는 404 |
| GET | `/api/users/me/saved` | 내가 저장한 서비스의 `serviceId`·`savedAt`(저장 시각 오름차순, 비공개 서비스 포함) |
| GET | `/api/users/me/liked` | 내가 좋아요한 서비스 id(좋아요 시각 오름차순) |
| GET | `/api/users/me/reviews` | 내가 쓴 리뷰(최근 순, 공개된 서비스의 글이 있는 리뷰만) |
| GET | `/api/users/me/comments` | 내가 쓴 댓글·답글(최근 순, 공개된 서비스의 삭제하지 않은 글만) |

- `/api/users/{id}`는 UUID 형식의 `id`만 로그인 없이 조회합니다. `/api/users/me/…`는 가입을 완료한 회원만 씁니다.
- `serviceCount`·`receivedLikes`는 공개된 서비스만 셉니다(좋아요만 세고 저장은 세지 않습니다).
- 리뷰·댓글은 `limit`(1~100, 기본 100)만큼 최근 것을 돌려주며 커서 페이지는 없습니다. 응답 형태는 서비스별 리뷰·댓글 조회와 같습니다.

## 알림 API

가입을 완료한 회원이 자기 알림만 다룹니다. 응답의 `NotificationView`는 `type`, `actor`(익명·비회원·탈퇴한 회원이면 null), `serviceId`·`serviceName`, `reviewId`·`commentId`(대상이 삭제됐으면 null), `quote`(본문 앞 100자), `invitation`(팀 초대 알림의 초대 번호와 상태), `read`, `createdAt`입니다.

| 메서드 | 경로 | 용도·접근 |
|---|---|---|
| GET | `/api/notifications` | 내 알림(최신순, 커서). `unread=true`로 안 읽은 알림만, `limit` 1~100(기본 20), `cursor` |
| GET | `/api/notifications/unread-count` | 안 읽은 알림 수 |
| PUT | `/api/notifications/{id}/read` | 읽음 처리(이미 읽었어도 같은 응답) |
| PUT | `/api/notifications/read-all` | 모두 읽음 |
| DELETE | `/api/notifications/{id}` | 한 건 삭제. 대기 중인 초대 알림은 `NOTIFICATION_409_01` |
| DELETE | `/api/notifications` | 지울 수 있는 알림을 모두 삭제(대기 중인 초대 알림은 남음) |

- 만드는 알림: 내 서비스(개인 소유자 또는 소유 팀 구성원)에 리뷰·댓글이 달림(`REVIEW_CREATED`, `COMMENT_CREATED`), 내 댓글에 답글(`COMMENT_REPLY`), 내 리뷰에 제작자 답글(`REVIEW_REPLY`, 처음 달 때만), 팀 초대와 그 수락·거절 결과(`TEAM_INVITATION*`), 역할 변경·제거·팀 삭제·빈 팀 삭제 예정(`TEAM_ROLE_CHANGED`·`TEAM_REMOVED`·`TEAM_DELETED`·`TEAM_EMPTY_WARNING`), 모음터 임시 비공개와 해제(`COLLECTION_HIDDEN`·`COLLECTION_UNHIDDEN`). 자기 행동은 알리지 않고 익명·비회원이 쓴 글은 작성자를 담지 않으며, 글 없이 평가만 남긴 경우는 알리지 않습니다.
- 운영 처리 알림: 신고 누적으로 서비스가 임시 비공개되면 등록자·팀원에게 `SERVICE_HIDDEN`, 관리자가 임시 비공개를 복구하면 `SERVICE_UNHIDDEN`, 최종 비공개하면 사유와 함께 `SERVICE_BLOCKED`를 보냅니다. 리뷰·제작자 답글·댓글·프로필이 임시 비공개되면 작성자에게 `CONTENT_HIDDEN`(`targetKind`로 대상 종류 구분), 서비스 등록 제한 제재는 사유와 함께 `REGISTRATION_RESTRICTED`를 보냅니다. 응답의 `reason`은 최종 비공개·등록 제한의 처리 사유입니다.
- 실시간·푸시는 없습니다. 화면이 주기적으로 조회합니다.

## 팀 API

팀은 서비스와 모음터의 독립 소유 주체입니다(서비스별 팀원 구조는 V14에서 제거). 소유자·관리자·일반 팀원 3단계이며 모든 권한은 서버가 `team_members`로 판정합니다. 요청·응답 모양과 오류 코드는 API 계약서(`p0-1-api-contract`)를 기준으로 하며 핵심만 적습니다.

- **공개 아이디**: 회원 `username`과 팀 `publicId`는 `public_handles`로 전체에서 유일합니다(소문자 비교, 형식·14일 2회 변경 제한은 `PublicIdPolicy`).
- **팀**: `POST /api/teams`, `GET /api/teams/{id}`·`/by-handle/{publicId}`·`?q=`(이름·아이디 검색, 제재 팀 제외), `PUT /api/teams/{id}`(소유자·관리자), `PUT .../public-id`(소유자), `DELETE /api/teams/{id}?confirm=공개아이디`(소유자, 서비스·모음터·소속·초대 삭제와 구성원 알림), `POST .../keep`(빈 팀 유지 요청), `GET /api/users/me/teams`, `GET /api/users/{id}/teams`.
- **구성원**: `GET .../members`(비로그인 포함 공개), `PUT .../members/{userId}/role`(소유자, 마지막 소유자 보호), `DELETE .../members/{userId}`(소유자는 누구든, 관리자는 일반 팀원만)·`.../members/me`(탈퇴).
- **초대**: `POST/GET .../invitations`, `GET .../invitation-candidates?q=`, `POST .../invitations/{id}/resend`(만료 초대만), `DELETE .../invitations/{id}`, 받는 사람은 `POST /api/invitations/{id}/accept|decline`. 유효기간 7일, 팀별 최근 24시간 50회(재전송 포함, 취소·거절해도 복구 없음), 대기 초대는 구성원 수에 넣지 않습니다.
- **가입 코드**: `GET/POST/DELETE .../join-code`(소유자·관리자, 팀당 활성 1개, 10시간, 재발급하면 이전 코드 즉시 무효), `POST /api/teams/join {code}`(승인 없이 일반 팀원, 회원·IP 기준 입력 시도 제한, 그 팀의 대기 초대 무효화).
- **한도**: 구성원 200명, 회원당 소속 50개, 하루 팀 생성 5개(한국 시간 자정 초기화, 삭제해도 복구 없음). 구성원·소속을 바꾸는 흐름은 팀 행 → 회원 행 순으로 잠가 동시 요청에서도 지킵니다.
- **서비스 소유**: `POST /api/services`의 `ownership`(`PERSONAL`·`TEAM`+`teamId`·`NEW_TEAM`+`team`). 소유 주체는 바꿀 수 없습니다. 하루 등록 5개는 개인·팀을 합산합니다. 서비스 수정·운영 상태·버전 기록·제작자 리뷰·답글은 모든 구성원, 서비스 삭제는 소유자·관리자만 합니다. 응답은 개인이면 `owner`, 팀이면 `team`이고(제재 팀은 "비공개된 팀"), 상세·내 서비스에는 `viewer`(`canManage`, `canDelete`)가 있습니다.
- **반응 정리**: 팀에 가입하면 그 팀 서비스의 내 좋아요·저장·평가값과 팀 모음터 좋아요를 지웁니다. 리뷰 본문은 유지하고 제작자 리뷰로 바꿉니다(익명 표시도 해제). 지운 반응은 탈퇴·역할 변경 뒤에도 복원하지 않습니다.
- **빈 팀 정리**: `TeamCleanupJob`(기본 1시간 간격, `app.team.cleanup-delay-ms`). 서비스·모음터(비공개 포함)가 모두 없는 팀은 기준 시각부터 23일째 소유자 전원에게 `TEAM_EMPTY_WARNING`, 30일째 삭제합니다.
- **회원 탈퇴**: 개인 서비스·모음터는 삭제하고 소속은 제거하며, 마지막 소유자인 팀이 있으면 `409 USER_409_04`로 거절합니다(자동 승계 없음). 팀 서비스는 남고 `services.owner_id`만 비워집니다.
- **제재 팀**: 이름·공개 아이디·이미지·소개·연락 정보를 가리고(`moderated: true`) 검색에서 제외합니다. 서비스·모음터의 공개 상태와 제작자 표시("비공개된 팀")만 바뀝니다.

## 모음터 API

- **모음터**: `POST /api/collections`(개인 5개·팀 10개, 비공개로 만든 뒤 서비스를 담아 공개), `GET /api/collections?sort=LATEST|POPULAR&q=`(공개·정상만, 인기순은 `포함 서비스 상세 이동 수 + 좋아요 수×3 + 공식 저장 수×5`↓ 동점 최신↓), `GET/PUT/DELETE /api/collections/{id}`, `PUT .../visibility`(처음 공개는 서비스 1개 이상, 운영자가 숨긴 모음터는 작성자가 공개로 못 바꿈). 관리는 개인 소유자 또는 팀 소유자·관리자만 합니다.
- **분류·서비스**: `POST .../nodes`, `PUT .../nodes/{id}`, `POST .../nodes/{id}/move`, `GET .../nodes/{id}/impact`, `DELETE .../nodes/{id}`, `POST .../items`, `POST .../items/{id}/move`, `DELETE .../items/{id}`. 분류는 모음터 포함 3단계·50개, 서비스는 200개(숨김 포함)이고 같은 모음터에 중복할 수 없습니다. 비공개·임시 비공개 서비스는 공개 응답에서 빠지고 관리 응답에는 `hidden: true` 자리표시자만 옵니다.
- **좋아요**: `PUT/DELETE .../like`. 개인 소유자·소속 팀원은 자기 모음터에 좋아요할 수 없고 비회원도 불가합니다.
- **모음터 저장**: `PUT/DELETE /api/collections/{id}/save`(공개·정상 모음터만 신규 저장, 개인 소유자와 팀 소유자·관리자는 거부, 일반 팀원은 저장 가능하나 공식 저장 수·인기 점수 0, 해제는 비공개 뒤에도 가능), `GET /api/users/me/saved-collections`(비공개·제재 중이면 `accessible=false`로 저장 해제만 가능, 재공개하면 복원). 팀 소유자·관리자로 역할이 바뀌면 자기 팀 모음터 저장은 삭제되고 자동 복원하지 않습니다. 서비스 저장·좋아요와 별개 관계입니다.
- **개인 저장 폴더**: 본인 전용 `GET/POST /api/users/me/folders`(트리·전체·미분류 수), `PUT /api/users/me/folders/{id}`(이름), `POST .../{id}/move`, `GET .../{id}/impact`, `DELETE .../{id}`, `GET .../items?scope=ALL|UNCLASSIFIED|FOLDER&folderId=&sort=LATEST|OLDEST|MANUAL`, `POST/DELETE .../{id}/items`, `POST .../{id}/items/{serviceId}/move`, `PUT .../services/{serviceId}`(소속 폴더 일괄 지정). 회원당 100개·3단계·이름 30자·같은 상위 이름 중복 불가는 회원 행 잠금과 DB UNIQUE·CHECK로 보장하고, 저장 해제·서비스 삭제·탈퇴 때 폴더 연결은 FK로 함께 지웁니다.
- **폴더→모음터 복사**: `GET /api/users/me/folders/{id}/copy-preview`, `POST .../{id}/copy-to-collection`(개인 모음터만). 선택 폴더가 모음터 루트, 하위 폴더가 분류가 되며 중복 서비스는 처음 위치에만 담고 비공개 서비스는 제외합니다. 한도 초과는 생성 전에 `FOLDER_409_05`로 거부하고 응답 data에 점검 결과를 담습니다. 서비스가 1개 이상 담기면 공개로 만들 수 있습니다(AUD-07).
- **목록**: `GET /api/users/me/collections`, `GET /api/users/{id}/collections`, `GET /api/teams/{id}/collections`, `GET /api/services/{id}/collections`.
- **신고·제재**: `POST /api/reports`의 `targetType`에 `TEAM`·`COLLECTION`이 있습니다. 서로 다른 회원 4명이면 자동 임시 비공개이고 모음터 제재는 원 서비스에 전파하지 않습니다.

## 분석 API

- **모음터 이동 기록**: `POST /api/collections/{id}/service-clicks`(`{serviceId}`). 모음터에서 포함 서비스 상세로 이동한 횟수를 `collections.service_click_count`에 누적하는 공식 기본 집계다. 공개·정상 모음터의 공개 서비스만 받고, 제작자·소속 팀원은 제외, 같은 주체의 같은 모음터 이동이 1분 10회를 넘으면 제외한다. 회원 UUID 또는 IP HMAC만 어뷰징 판단용으로 90일 보관한다.
- **자체 상세 분석 수집**: `POST /api/analytics/events`(`consent: true`, 방문자 키·분석 세션 ID, 최대 50개). 선택 동의가 없으면 400, `APP_ANALYTICS_ENABLED`가 꺼져 있으면 저장 없이 `accepted: 0`. 대상이 공개·정상일 때만 저장하고 제작자·팀원은 `excluded`로 표시하며 이벤트 ID로 멱등 처리, 봇 UA 제외, 같은 IP 분당 120회 제한. 로그인하면 같은 분석 세션의 이전 비회원 기록만 회원과 연결한다.
- **일별 집계 조회**: `GET /api/analytics/{SERVICE|COLLECTION|PROFILE|TEAM}/{id}/daily?from=&to=`. 개인 소유 서비스·모음터의 소유자와 개인 프로필의 본인만 볼 수 있고, 팀 소유 자산·팀 프로필은 상세 분석 보류(P1-Q202)로 역할과 관계없이, 권한이 없을 때도 404다.
- **개인 프로필 방문 분석**: `GET /api/creator-analytics/dashboard?scope=profile&from=&to=`(PDF·CSV는 `/report?scope=profile`). 로그인한 회원 본인의 개인 프로필만 대상이고 `profileId`를 보내면 본인 ID여야 하며 그 밖(타인·팀)은 404다. 프로필 조회 수(`profile_viewed`)와 기간 전체 중복 제거 순방문자(원본 보관 13개월 밖은 계산 불가), 직전 동일 길이 기간 비교, 일별 추이, 유입 경로를 돌려준다. 선택 동의 기반이며 본인·팀원 방문은 수집 단계에서 제외한다. 수집 기록이 없는 기간은 값 null(미수집), 오늘·미집계 날은 집계 중, 집계된 날의 0은 실제 0건이다. `APP_ANALYTICS_ENABLED`가 꺼져 있으면 이벤트가 저장되지 않아 미수집으로 보인다.
- **기간 비교(P1-7, Q357~361)**: `GET /api/creator-analytics/compare?scope=services|collection&serviceIds&collectionId&from&to&baseFrom&baseTo&equalDays&trendMonths`. 로그인한 회원 본인의 개인 서비스(`serviceIds`를 비우면 개인 서비스 전체)·개인 모음터만 대상이고 개인 프로필·팀 소유 자산에는 쓸 수 없다(프로필 400, 팀 403, 남의 자산 404). `from·to`는 현재 기간(B, 기본 최근 30일), `baseFrom·baseTo`는 기준 기간(A)이며 함께 줘야 하고(없으면 직전 동일 길이), 한 기간은 최대 366일이다. 종료일이 오늘(KST) 이후이면 진행 중인 기간으로 보고 오늘까지만 집계한다. `equalDays=true`는 두 기간을 짧은 쪽 일수에 맞춰 시작일부터 자른다. `trendMonths`(1~24, 기본 12)는 월별 추이 개월 수이며 회원당 분당 20회로 제한한다. 응답 `dashboard`는 기존 대시보드(current=B, previous=A), `compare.base·current`는 요청 범위·실제 집계 범위·일수·진행 중·동일 일수 절단 여부, `rows`는 지표별 값·일평균·값 종류(`VALUE` 실제 값(0 포함)·`NOT_COLLECTED`·`OUT_OF_RETENTION`·`UNAVAILABLE`·`ZERO_DENOMINATOR`)·변화 구분(`COMPUTED`는 변화율, `POINTS`는 비율의 %p 차이, `BASE_ZERO`·`NOT_COMPARABLE`은 변화율 없음), `compare.monthly`는 월별 전체 성과 추이(서비스: 공식 조회·이용하기 클릭·신규 반응·신규 저장·월 전체 중복 제거 순방문자, 모음터: 포함 서비스 이동·신규 좋아요·상세 조회)다. 순방문자는 각 기간의 실제 모집단에서 중복 제거하고 전환율은 각 기간의 분자·분모로 계산한다.
- **규칙 기반 성과 인사이트(P1-7, Q362~364)**: `compare.insights`(LLM·별도 AI 서버 없음). `items`는 관측 사실(`observation`)과 선택적 점검 제안(`suggestion`)을 분리하고 원인을 단정하지 않으며, `limited`는 표본 부족·미수집 등으로 제공하지 않은 규칙이다. 규칙: 카드 노출 대비 상세 이동, 상세 조회 대비 이용하기 클릭, 카드 직접 vs 상세 경유 이용 비중, 재방문 비중, 조회 대비 저장 비율, 캠페인별 전환·캠페인 간 차이, 버전 기록 전후(서비스 1개 선택 시), 상세 조회·이용하기 클릭·신규 저장·순방문자의 기간별 변화, 일반 검색·AI 검색 유입 변화. 임계값(개발자 재량): 비율 분모·기준 기간 최소 표본 30, 조회 대비 저장 최소 조회 50, 검색 유입 최소 20건, 변화율 ±20%(검색 ±30%, 경계 포함), 길이가 다른 두 기간은 일평균으로 비교한다. 기준과 근거는 `InsightEngine` 주석과 경계값 시험에 있다.
- **리포트 비교 조건**: `GET /api/creator-analytics/report`는 `baseFrom·baseTo·equalDays`를 받아 `/compare`와 같은 조건을 PDF·CSV(요약·일평균·값 구분·월별 추이·유입 분류·인사이트)에 적용한다. 기존 반복 제한·CSV 행 수 한도는 그대로이고, 파라미터가 없으면 직전 동일 길이 비교다.
- **수요조사·출시 후 성과(P1-7, Q365~367)**: `GET /api/creator-analytics/launch-performance?days=7|14|30`. 내가 출시 알림을 보낸 글(최근 20건)과 연결한 서비스의 출시 전후 성과다. `before`는 알림 발송 시점에 같은 트랜잭션으로 보존한 집계(`community_launch_snapshots`, V35: 투표 참여자 수, YES·CONDITIONAL·NO 수, 알림 신청자 수, 공개 의견 수)이며 발송 재시도는 스냅샷을 다시 만들지 않는다. 이 기능 이전의 발송은 `NOT_RECORDED`(복원 불가)로 표시하고 현재 집계로 채우지 않는다. `after`는 발송 다음 날부터 N일의 기존 유효 지표(공식 조회·이용하기 클릭, 동의 기반 순방문자, 신규 저장·리뷰)이며 발송 시각은 WEBTER 기록 시각이지 외부 서비스의 실제 배포 시각이 아니다. 투표자 개인과 실제 이용을 연결하거나 외부 서비스 이용을 추적하지 않는다(스냅샷은 합계만 저장).
- **검색 유입 분류(P1-11, Q458~466)**: 유입 출처(`entrySource`·`previousSource`) 허용 목록은 FE `ownAnalytics.ts`와 BE `SourceCatalog`가 같다(V36이 `analytics_events`에 새 행부터 CHECK 적용). 일반 검색(google·naver·bing·daum·duckduckgo), AI 검색(chatgpt·perplexity·gemini·claude·copilot), SNS(instagram·youtube·x·messenger), 직접 방문(direct), 출처 미확인(external), 내부 화면. Referrer 호스트가 정확히 일치할 때와 Referrer가 확인되지 않은 경우의 허용 `utm_source` 값(AI 검색)만 쓰고 전체 URL·검색어는 저장하지 않는다. Google 검색 결과의 AI 요약은 구분 근거가 없어 일반 검색에 포함한다. 대시보드·비교·PDF·CSV의 `sources`는 경로별 `rows`(`category` 포함)와 분류별 `groups`를 함께 준다.
- **검색로봇 제외**: `POST /api/services/{id}/events/VIEW|LAUNCH`와 `POST /api/collections/{id}/service-clicks`는 식별 가능한 로봇·미리보기 User-Agent 요청을 기록하지 않는다(공식 VIEW·LAUNCH, 상세 분석 연결, 인기 점수 원본 모두 증가 없음, 서비스 이벤트는 `analytics=bot` 응답). User-Agent 기반이라 모든 자동화 방문을 식별하지는 못한다.
- **배치**: 5분마다 KST 어제·오늘 일별 집계(`analytics_daily`)를 원본에서 다시 계산하고, 매일 03:30에 원본 13개월·모음터 이동 상세 90일·집계 5년 보관을 정리하며 삭제된 대상의 기록도 지운다. 회원 탈퇴 시 식별값은 지우고 본인 프로필 기록은 삭제한다.

## 이미지 업로드 API

이미지는 브라우저가 S3에 직접 올립니다(서버를 거치지 않음). 서버는 일회용 업로드 주소를 발급하고, 올린 파일이 실제 이미지인지 확인합니다.

| 메서드 | 경로 | 용도 |
|---|---|---|
| POST | `/api/uploads/images` | 업로드 주소 발급. 요청 `contentType`(`image/jpeg`·`image/png`·`image/webp`), `size`(byte, 5MB 이하). 응답 `uploadUrl`, `method`(PUT), `headers`, `imageUrl`, `expiresAt` |

- **올리는 방법**: 응답의 `uploadUrl`로 `method` 요청을 `headers`와 함께 보내며 본문에 파일을 싣습니다. 유효 시간은 5분이고 형식·크기는 주소 발급 때 서명에 들어갑니다. 올린 뒤 서비스 등록·수정에는 `imageUrl`을 보냅니다.
- **발급 조건**: 가입을 완료한 회원만, CSRF 토큰 필요. 형식·크기를 어기면 400, 저장소 설정(`IMAGE_BUCKET`)이 없으면 503입니다.
- **저장 경로**: `uploads/{연}/{월}/{무작위 UUID}.{확장자}`. 추측할 수 없는 이름을 씁니다.
- **검증**(`ImageVerifier`): 설정한 이미지 주소(`IMAGE_PUBLIC_BASE_URL`)로 시작하는 주소만 이 서버가 올린 이미지로 보고, 저장소에 있는지·5MB 이하인지·파일 앞부분(JPEG·PNG·WebP 서명)이 이미지인지 확인합니다. 유해성 검사는 하지 않습니다.
- **로컬**: `BE/compose.yml`의 `images`(S3Mock, S3 호환)를 씁니다. 서명·인증을 검사하지 않아 실제 AWS S3에서 적용되는 서명 제한(형식·크기 불일치 거절)은 로컬 테스트로 확인하지 못했습니다.
- **운영**: AWS S3(비공개 버킷)와 CloudFront를 씁니다(`IN/terraform/images.tf`). 앱 컨테이너는 EC2 역할 자격증명을 받지 못하므로, `uploads/` 경로의 `PutObject`·`GetObject`만 가진 전용 IAM 사용자의 접근 키를 `IMAGE_S3_ACCESS_KEY`·`IMAGE_S3_SECRET_KEY`로 받습니다(SSM 런타임 값, 발급 절차는 `IN/README.md`).

## 세션 저장소

로그인 세션은 Redis에 저장합니다(Spring Session). 운영(프로파일 없음)이 기본이고, `local`·`test` 프로파일은 서버 메모리 세션이며 `redis-session` 프로파일을 함께 켜면 Redis를 씁니다. 만료 시간은 `server.servlet.session.timeout`(`SESSION_TIMEOUT`) 하나로 정합니다. 세션 키 접두어는 `webter:session`이며, Redis 연결·명령 대기는 2초입니다.

- **직렬화**: 세션 값은 JSON으로 저장합니다(`RedisSessionSerializationConfig`). 로그인 주체·구글 인증 요청 정보·CSRF 토큰을 변환하며, 허용 목록에 없는 타입은 읽지 않습니다. 세션에 새 타입을 넣으면 이 설정에 허용 타입을 추가하고 Redis 세션 테스트로 확인합니다.
- **읽기 실패**: 읽을 수 없는 세션 값은 오류가 아니라 값이 없는 것으로 처리해 해당 회원만 로그아웃됩니다. 생성·마지막 접근 시각이나 만료 간격이 손상된 세션은 통째로 폐기하고 Redis에서 지웁니다. 필드가 늘거나 줄어도 기존 세션을 읽도록 설정했습니다.
- **크기·용량**: 세션 하나는 가입 대기 약 2.2KB, 회원 약 1.7KB, CSRF 토큰만 받은 비로그인 약 1.2KB입니다(로컬 Redis 7.4 실측). 운영 Redis 상한 96MB 기준 가입 대기 세션 약 4만 개, 비로그인 세션 약 8만 개로 추정하며 AOF 재작성 여유분은 반영하지 않았습니다. `GET /api/auth/csrf`만 호출해도 세션이 생겨 비로그인 세션도 용량을 씁니다.
- **메모리 상한**: 운영 Redis는 상한 도달 시 쓰기를 거절(`noeviction`)합니다. 도달하면 새 세션 생성과 기존 세션의 요청 모두 500이 됩니다(요청마다 세션을 갱신하기 때문). 세션 쿠키가 없는 요청과 `/health`는 영향이 없었습니다. 정책 변경은 `IN/` 범위라 이번에 다루지 않았습니다.
- **Redis 장애**: Redis를 일시정지한 로컬 측정에서 세션 쿠키가 있는 요청은 약 8초 뒤 500이었고, 쿠키 없는 요청은 정상이었습니다. 연결·명령 대기를 2초로 설정했는데 8초가 걸린 원인은 확인하지 못했습니다. readiness는 503입니다.

위 수치는 로컬 컨테이너 측정이며 운영 환경 검증이 아닙니다.

## 인증·회원 구현 기준

- 구글 인증과 WEBTER 가입 완료를 분리합니다. 검증된 구글 식별자와 자체 회원 고유 번호를 연결하며 `auth.users`나 Supabase Auth에 의존하지 않습니다.
- 온보딩 중간 입력·진행 단계는 저장하지 않습니다. 최종 제출에서 회원·계정 연결·필수 동의·관심 카테고리를 검증하고 함께 저장합니다. 가입 완료 전에는 회원 기능을 허용하지 않습니다.
- OIDC(`openid email`)·서버 세션 쿠키 `WEBTER_SESSION`(HttpOnly·SameSite=Lax)·변경 요청의 CSRF 헤더를 구현했습니다. 구글 토큰·사진은 보관하지 않고 검증된 이메일은 비공개로 저장합니다. 비활동 30분은 구현값이며 세션은 Redis에 저장합니다(로컬·테스트 기본은 서버 메모리). 운영 유지 기간·재인증·다중 기기·도메인/쿠키 전달·Redis의 세션 외 용도는 미정입니다.
- 팀 구성원 권한·초대·가입 코드·한도는 팀 API 절을 따릅니다. 서비스별 팀원·초대 구조와 등록자 자동 승계는 V14에서 제거했습니다.
- 정책과 ERD SQL 갱신은 Spring Security·업무 API·마이그레이션 구현 완료를 뜻하지 않습니다. 정책은 `PM/docs/정책서.md`, 테이블 설계는 작업공간의 현행 ERD 검토본을 참고하며 운영 반영 전에 별도 검증합니다.

## 구현된 기반과 업무 API 적용 사항

- [PR #8~#14](https://github.com/p1001q/WEBTER/pull/14): 가입·서비스·반응·리뷰·리뷰 투표·댓글·신고·집계·초대/팀원·알림·운영 조치·사용량 엔티티와 리포지토리를 구성했습니다. #14에서 PostgreSQL 17 Testcontainers 테스트 58개 통과를 보고했습니다.
- 팀 가입은 직접 초대 수락 또는 가입 코드로만 이루어지고, 정원·소속 한도는 팀·회원 행 잠금으로 동시 요청에서도 지킵니다(팀 API 절).
- 약관은 버전 행을 동의 이력에서 참조합니다. 현재 `draft-1`은 초안이며 실제 문구는 기존 동의가 가리키는 행을 덮어쓰지 않고 새 버전으로 추가합니다.
- 최신 확정값은 신고 런칭 초반 서로 다른 회원 **4명**(규모가 커지면 상향), 하루 등록 **5개**, 아이디 변경 **14일 내 2회**입니다. 서버 변경 이력·제약 적용이 필요하며 목업 상수는 아직 이전 값을 포함합니다.
- 서비스 단독 평가와 리뷰는 같은 평가 한 건을 공유하고 리뷰 글 투표는 별도입니다. 삭제 후 단독 평가 유지 등 미정 세부는 정책서대로 구분합니다.
- 서비스 삭제 시 하위 리뷰·댓글·버전·반응을 삭제합니다. 회원 탈퇴 시 본인 서비스·좋아요·저장·알림은 지우고 다른 서비스의 리뷰·댓글은 탈퇴한 사용자로 남깁니다. 리뷰 투표·팀 관계·초대는 현행 FK 규칙을 따르며 운영 기록·비회원 IP 보관은 미정입니다.
- API enum은 DB 코드값을 사용하고 프론트 어댑터에서 변환합니다. 익명 작성자 내부 ID를 공개 응답에 넣지 않고 본인 여부·권한을 따로 전달합니다. 저장 목록은 저장 시각 기준 정렬이 필요합니다.
- 목록 응답은 서비스 목록·검색·마이페이지 목록이 페이지 번호(offset) 방식, 알림·댓글·리뷰가 마지막 항목 기준(cursor) 방식입니다.
- 인증 후속으로 운영 세션 정책·제재 계정 처리·프로필 사진 서버 저장·아이디 변경 이력·도메인/프록시·쿠키 전달이 남아 있습니다. 실제 회원 탈퇴와 업무 목업의 화면 데이터 삭제를 혼동하지 않습니다.
- 알림은 9종(정책서 6.5)과 팀 초대 흐름입니다. 좋아요·저장·리뷰 투표 수신 알림은 제외합니다. V5가 알림 종류를 넓히고 초대에 거절됨 상태를 더했습니다.
- 이미지 업로드는 1차 연동에서 S3로 구현합니다. 비공개 버킷에 CloudFront를 앞에 두고 브라우저가 일회용 주소로 직접 올리며, 백업용 버킷과 분리합니다. 용량을 넘는 이미지는 브라우저에서 압축하고 서버가 형식·용량을 다시 검증합니다. 아직 구현하지 않았습니다.
- 관리자 페이지(신고 목록·처리, 임시 비공개 목록, 회원 제재 지정, 조치 이력)는 구현했고, P1 확장(대시보드·회원/자산 관리·공지·태그 현황 등)은 아래 "운영진 페이지 API (P1-6)"를 봅니다.
- 회원 탈퇴는 개인 서비스·모음터를 삭제하고 소속을 제거합니다. 마지막 소유자인 팀이 있으면 거절합니다(팀 API 절).

## 후속 작업

기능별 업무 API와 프론트 연동을 병행하고 저장 유지·소유권·실패를 확인합니다. 완료 후 구현에서 ERD와 API 명세서를 정리합니다. 데이터 관계·중복 제약·요청/응답은 각 기능 구현 전에 맞춥니다. 운영 마이그레이션 실행·배포 연결은 아직 후속입니다.

- 닉네임 최소 1글자를 위한 V4 마이그레이션의 운영 DB 적용(관리자 계정).
- 운영 세션 기간·재인증·여러 기기·도메인별 쿠키 전달과 계정 제재 세부 결정.
- 서비스·리뷰 등 업무 API 연결, 프로필 사진 업로드(이미지 S3 연동과 함께), 아이디 변경 이력·횟수 제한 적용.
- 새 마이그레이션이 필요한 변경: 아이디 변경 이력 테이블.


## 소통터·비공개 문의 API (V26~V29)

게시글·의견·투표·첨부·출시 알림은 `/api/community`, 비공개 문의는 `/api/inquiries`, 제재 이의 제기는 `/api/me/sanction`, 운영 처리는 `/api/admin/community`·`/api/admin/inquiries`다. 목록·상세·의견 열람(`GET /api/community/posts/**`)은 비회원도 되고, 그 밖의 요청은 가입을 완료한 회원만 보낸다. 정지 계정은 개인 식별 정보를 만드는 쓰기가 거절되고, 이의 제기 경로와 조회·이용하기·반응 같은 비식별 동작만 쓴다.

| 메서드 | 경로 | 용도·접근 |
|---|---|---|
| GET | `/api/community/posts?board=USER\|DEVELOPER\|SUGGESTION&q&sort=latest\|reactions&cursor&limit` | 포스트잇 카드 목록(공개만). 비회원 가능 |
| GET | `/api/community/posts/{id}` | 상세(본문·이미지·반응·투표 집계·관련 서비스·출시 카드·공식 답변). 비공개 글은 작성자만 |
| POST·PUT·DELETE | `/api/community/posts[/{id}]` | 작성(회원당 하루 5개, 제목 60·본문 5000·이미지 5)·수정·삭제. 게시판 유형은 못 바꾼다. 개발자 글은 첫 유효 투표 뒤 제목·본문·이미지 수정 불가, 공식 답변이 달린 건의는 삭제 불가 |
| PUT·DELETE | `/api/community/posts/{id}/empathy` | 공감·취소(사용자 게시판·건의, 자기 글 불가) |
| PUT·DELETE | `/api/community/posts/{id}/launch-subscription` | 출시 알림 신청·취소(개발자 게시판, 발송 뒤 신규 신청 불가) |
| PUT·DELETE | `/api/community/posts/{id}/vote` | 사용 의향 투표 `YES\|CONDITIONAL\|NO`·취소(개발자 게시판, 자기 글 불가, 종료 후 불가). 개인별 선택은 어떤 응답에도 없다 |
| POST | `/api/community/posts/{id}/poll/close` | 작성자의 투표 종료(재개 없음) |
| GET·PUT·DELETE | `/api/community/posts/{id}/opinions[/mine]` | 의견 목록(최신순)·내 의견 저장(글별 1개, 300자)·삭제. 의견 받기 OFF·운영진 강제 OFF에는 새 의견·수정 불가 |
| PUT | `/api/community/posts/{id}/opinion-setting` | 작성자의 의견 받기 ON/OFF |
| POST·DELETE | `/api/community/posts/{id}/services[/{attachmentId}]` | 관련 서비스 첨부(회원당 글별 3개, 중복 불가)·제거(첨부자·글 작성자·운영진, 연결만 삭제) |
| GET | `/api/community/my/launch-services`, `/my/launch-preview?postId=` | 출시 서비스 후보(내가 관리하는 공개·운영 중), 수신 인원 미리보기 |
| POST | `/api/community/posts/{id}/launch` | 수동 출시 알림(글당 1회, 확인한 인원과 다르면 409, 같은 내용 재시도는 중복 없이 허용) |
| POST·GET·PUT·DELETE | `/api/inquiries[/{id}]` | 비공개 문의 접수·내 목록·상세·답변 전 수정·취소 |
| POST | `/api/inquiries/attachments` | multipart `file`. 비공개 첨부(장당 5MB, JPG·PNG·WebP는 파일 내용으로 판정, 하루 10장) |
| GET | `/api/inquiries/{id}/attachments/{attachmentId}`, `/api/admin/inquiries/{id}/attachments/{attachmentId}` | 인증·권한(작성자/운영진)을 검사한 뒤 서버가 바이트를 내려준다. 저장소 주소·서명 주소는 노출하지 않는다 |
| GET·POST | `/api/me/sanction`, `/api/me/sanction/appeals[/{id}]` | 본인 제재 내역·이의 제기 등록(답변 대기 1건·하루 3건)·답변 확인. 본인 것만 |
| GET·POST | `/api/admin/inquiries`, `/{id}`, `/{id}/start`, `/{id}/answer` | 운영진 접수 목록·상세·처리 중 표시·답변(작성자에게 필수 알림 INQUIRY_ANSWER) |
| PUT | `/api/admin/community/posts/{id}/opinions-disabled`, `/settings/opinions-disabled`, `/opinions/{id}/hidden`, `/suggestions/{id}/status`, `/suggestions/{id}/answer` | 글별·전체 의견 강제 비활성화, 의견 숨김/복구, 건의 상태 변경(작성자에게 선택형 알림 SUGGESTION_STATUS)·공식 답변. 모두 조치 이력을 남긴다 |

- 신고 대상 `COMMUNITY_POST`·`COMMUNITY_OPINION`·`POST_SERVICE`(관련 서비스 첨부)를 `POST /api/reports`와 `/api/admin/reports`에 더했다. 이 대상은 신고가 쌓여도 자동 임시 비공개하지 않고 운영진 대기열로만 간다(정책: 신규 대상 임계값은 별도 검토).
- 비공개 문의 첨부는 저장소의 `private/inquiries/` 경로에 두고 `uploads/`(공개 이미지) 경로와 섞지 않는다. 문의에 연결되지 않은 임시본·취소로 끊긴 첨부는 하루 뒤 정리 작업(`app.inquiry.cleanup-delay-ms`)이 저장소와 DB에서 지운다. 저장소의 공개 읽기 차단은 인프라 설정으로 별도 확인해야 한다.
- 선택형 알림 `COMMUNITY_LAUNCH`·`POST_NEW_OPINION`·`SUGGESTION_STATUS`는 `NotificationDispatcher`로 발행하고 알림 클릭 시 `CommunityNotificationTargetAccess`가 최신 접근 권한을 확인한다.

## 운영진 페이지 API (P1-6)

모든 `/api/admin/**` 요청은 컨트롤러에 닿기 전에 `AdminAccessInterceptor`가 DB의 현재 역할(ADMIN)과 이용 제한 여부를 다시 확인하고(세션 역할 불신), 서비스도 `AdminGuard`로 한 번 더 확인한다. 운영진 권한 회수 시 다음 요청부터 403이다. 권한 계층(슈퍼관리자·상담원)은 없고 지정·회수는 개발자의 DB 직접 수정이다. 운영진 화면에는 DB 조작·서버 명령·비밀번호 조회·계정 대리 접속·이력 수정/삭제가 없다.

| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/api/admin/dashboard?range=today\|7d\|30d\|90d` | 회원·서비스·팀·모음터·소통터 글 수, 일별 신규 회원·서비스(KST), 미처리 신고·임시 비공개·미답변 문의·신규 건의 |
| GET | `/api/admin/members?q&status&from&to&page`, `/members/{id}` | 닉네임·아이디(부분)·이메일(정확히 일치) 검색, 상태·가입일 필터. 상세는 소속 팀·등록 서비스·모음터·게시글 수·신고·제재 이력(이메일은 마스킹, 저장 폴더·비공개 행동 이력 없음) |
| POST | `/api/admin/users/{id}/sanctions`, `/sanctions/release` | 기존 제재(경고·등록 제한·이용 제한)에 사유 필수·사용자 알림(경고 포함, 필수 운영 안내라 알림 설정과 무관하게 발송, Q295)·전후 상태 기록, 이용 제한은 `confirmed:true` 필요. 해제 추가 |
| GET | `/api/admin/services`, `/teams[/{id}]`, `/collections[/{id}]` | 검색·공개/운영 상태·날짜·카테고리 필터 목록. 서비스 운영 상태(제작자)와 공개 상태(제재)는 별도 필드. 팀 프로필 제재는 소유 자산에 전파되지 않음 |
| GET·POST | `/api/admin/reports?status=WAITING\|REVIEWING\|DONE\|ACTIVE\|ALL&type=`, `/reports/{type}/{id}`, `/review`, `/delete-impact`, `/actions` | 통합 신고(대상별 묶음·임시 비공개·미처리 우선, 신고자 정보 없음). 삭제는 영향 범위 조회 뒤 `confirmed:true` 필요 |
| GET | `/api/admin/community/posts[/{id}]`, `/posts/{id}/opinions`, `/posts/{id}/insights`, `/launches`, `/settings` | 게시판별 글·의견, 투표 집계(조회만)와 출시 알림 발송 결과(대리 발송 없음), 전체 의견 설정 |
| POST | `/api/admin/community/opinions/{id}/delete` | 의견 삭제(사유 필수, 작성자 알림) |
| GET | `/api/admin/taxonomy/categories`, `/tags?q`, `/tags/{id}/services` | 카테고리별 서비스 수, 실제 태그 빈도·관련 서비스(조회만. 순위 편집·카테고리 CRUD·태그 병합 없음) |
| GET·POST·PUT | `/api/admin/notices`, `/{id}`, `/{id}/pin`, `/{id}/delete` / 공개 `GET /api/notices[/{id}]` | 공지(일반·업데이트·점검, 상단 고정). 작성 시 `notifyMode`(NONE·GENERAL=선택형 공지 알림·OPERATION=필수 운영 안내)로 한 번만 알림, 수정·고정·삭제는 재발송 없음 |
| GET | `/api/admin/audit-log?targetType&actionType&actorId` | 조치 이력(운영진·대상·행위·사유·시각·변경 전후). 읽기 전용 |

조치 이력(`moderation_actions`)은 V33에서 `before_state`·`after_state`를 더했고 DB 트리거가 기록된 내용의 수정·삭제를 거절한다(운영진·계정 삭제 시 FK가 참조를 비우는 것만 허용). 시연 데이터 초기화처럼 의도적으로 지울 때만 트랜잭션 안에서 `webter.audit_maintenance=on`을 켠다. 신고 대상의 '검토 중' 표시는 `report_reviews`, 공지는 `notices`(V34)다.

## SEO 사이트맵 API (P1-11)

로그인 없이 호출하며(`SecurityConfig` GET 허용) 검색엔진용 사이트맵 생성에만 쓰는 경량 목록입니다. 새 테이블 없이 기존 테이블을 읽고 요청마다 공개 상태를 다시 확인합니다. 응답은 `id`와 실제 수정 시각(`updatedAt`)만 담고 이름·이메일 등 표시 정보는 담지 않습니다.

| 메서드 | 경로 | 용도 |
|---|---|---|
| GET | `/api/seo/sitemap/counts` | 종류별 공개 대상 수(`services`·`collections`·`teams`·`users`). 사이트맵 파일 분할 개수 계산용 |
| GET | `/api/seo/sitemap/{kind}?after=&size=` | `kind`는 `services`·`collections`·`teams`·`users`. `items`(`id`, `updatedAt`)와 `nextCursor`(없으면 끝) |

- **공개 기준**: 서비스는 `visibility_status = PUBLIC`이면 운영 중지(`UNAVAILABLE`)도 포함한다(추천·검색의 공개+이용 가능 조건과 다르다). 모음터는 공개이고 제재 상태가 정상인 것, 팀은 공개 상태, 회원은 공개 상태이고 정지(`SUSPENDED`)가 아닌 것(회원 검색과 같은 기준)이다. 비공개·임시 비공개·제재·삭제 대상은 제외한다.
- **수정 시각**: 행의 `updated_at`이다. 서비스는 가장 최근 버전 등록 시각, 모음터는 가장 최근 서비스 추가 시각과 비교해 더 늦은 값을 쓴다. 조회 시각이나 생성 시각으로 채우지 않는다.
- **순회**: id 오름차순 커서(keyset)다. `size`는 1~5000(기본 1000)이며 잘못된 `kind`·`size`·`after`는 400이다. 순회 중 등록·삭제·공개 전환이 있어도 이미 받은 항목이 중복되지 않는다.
- FE는 이 API를 서버에서 읽어 5분 데이터 캐시로 `/sitemap.xml`(인덱스)과 `/sitemaps/{종류}-{번호}.xml`(파일당 5,000건)을 만든다. 백엔드 장애 시 빈 사이트맵을 내지 않고 503을 응답한다.

## P1 API 구현 현황 — 2026-12-04

Q001~356 제품 정책은 종료됐고, 아래 API는 PR #103~#119로 develop에 병합됐다. #103~#114 범위는 PR #115로 운영(main)에 배포됐고(운영 DB Flyway V19~V34 적용, 공개 API·헬스 200 확인) P1-7·P1-11(#118·#119)은 병합 완료·배포 대기다. 분석 수집 활성화·실기기·운영 첨부 업로드는 검증하지 않았다. 시험 결과는 PR 본문과 CI 기준이며 병합된 develop에서 BE 679건이 통과했다. 마이그레이션은 V19~V36(기존 데이터 유지형, DROP·TRUNCATE 없음)이다.

| 묶음 | 구현 상태 | 주요 API |
|---|---|---|
| P1-1 탐색 (#103) | 구현 완료·병합·배포 완료 | `GET /api/services/random?category&mobile&exclude`(균등 랜덤, 최근 10개 제외, 후보 0·1개 처리), `GET /api/services/{id}/similar`(태그 우선 최대 6개), `GET /api/services/tags/popular?category&minServices&limit`(DISTINCT 서비스 빈도 상위 10), `GET /api/services?tag=`(정확 일치 태그 필터). 비회원의 탐색 조회는 IP별 분당 120회(`DISCOVERY_PER_MINUTE`)로 제한한다 |
| P1-5 저장 (#105) | 구현 완료·병합·배포 완료 | 위 "모음터 API"의 저장 폴더·폴더→모음터 복사·모음터 저장 |
| P1-3 팔로우·알림 (#104) | 구현 완료·병합·배포 완료 | `POST/DELETE /api/users/{id}/follow`, `/api/teams/{id}/follow`, `GET .../follow-summary`·`followers`·`following`(공개 목록). `GET/POST/DELETE /api/services/{id}/redeploy-requests`(재배포 요청, 공개·중지 서비스만, 자기·소속 팀 제외). `GET /api/notifications/settings`, `PUT /api/notifications/settings/{type}`(선택형 7종 기본 ON, 필수 알림은 설정 대상 아님) |
| 분석 기반 (#106) | 구현 완료·병합·배포 완료 | `POST /api/analytics/events`(분석 세션·이용 위치 연결, 서버 동의 검증), `PUT /api/users/me/analytics-consent`, `GET /api/analytics/services/metrics?serviceIds&from&to`(중복 제거 기간 UV, 수집 상태), 반응 이력·캠페인 귀속·공식 누적 보존 |
| P1-4 캠페인·단축 (#107) | 구현 완료·병합·배포 완료 | `POST/GET /api/campaigns`, `GET/PUT /api/campaigns/{id}`, `PUT .../active`, `POST .../end`, `PUT .../qr`, `GET /api/campaigns/{id}/metrics?from&to`(소유자 전용: 유입·유입 세션·UV·이용하기 클릭·반응·전환율, 링크/QR 구분, 모음터 캠페인은 이용하기·반응·전환율 `NOT_APPLICABLE`), `POST /api/short-links`(공개 내부 대상의 기본 단축 링크, 멱등), `GET /api/short-links/{code}/resolve`(서버가 만든 내부 경로만 반환), 운영진 `/api/admin/campaigns/**` |
| P1-4 대시보드 (#108) | 구현 완료·병합·배포 완료 | `GET /api/creator-analytics/targets`, `/dashboard?scope=services\|collection&serviceIds&collectionId&from&to`, `/services/{id}/versions?window=`, `/report?format=pdf\|csv`(대시보드와 같은 집계, 개인 소유 자산만, 수식 주입 방어·반복 제한) |
| P1-2 소통터 (#109) | 구현 완료·병합·배포 완료 | 위 "소통터·비공개 문의 API" |
| P1-6 운영진 (#110) | 구현 완료·병합·배포 완료 | 위 "운영진 페이지 API" |
| P1-7 기간 비교·출시 성과 (#119) | 구현 완료·병합 완료·배포 대기 | `GET /api/creator-analytics/compare`, `GET /api/creator-analytics/launch-performance`, `/report`의 `baseFrom`·`baseTo`·`equalDays`. V35 `community_launch_snapshots`, V36 유입 출처 CHECK. 상세는 위 "기간 비교"·"수요조사·출시 후 성과"·"검색 유입 분류" |
| P1-11 SEO (#118) | 구현 완료·병합 완료·배포 대기 | `GET /api/seo/sitemap/counts`, `GET /api/seo/sitemap/{kind}?after=&size=`(마이그레이션 없음). 위 "SEO 사이트맵 API" |

### 현재 API와 확정 정책의 차이

- 모음터 `POST /api/collections`는 서비스 없이 만들므로 PUBLIC 생성을 거부한다(최초 공개는 서비스 1개 이상). 구성과 공개 선택을 함께 완성하는 생성은 폴더 복사(`copy-to-collection`)가 제공하며 서비스가 담기면 공개로 만들 수 있다(AUD-07). 일반 생성에서의 공개 선택은 사용자 결정 전이다.
- 팀 소유 서비스·모음터와 팀 프로필의 상세 분석은 보류(P1-Q202)다. `GET /api/analytics/{SERVICE|COLLECTION|PROFILE|TEAM}/{id}/daily`와 `GET /api/analytics/services/metrics`는 개인 소유 서비스·모음터의 소유자만 허용하고, 팀 소유 자산·팀 프로필은 팀 역할과 관계없이 404다(개인 프로필은 본인만 허용. P0의 팀 열람 권한 기준은 팀 상세 분석 도입 때를 위해 코드에 보존). 팀 공개 기본 통계(조회·실행 수 등)는 영향이 없다.
- `daily`는 일별 집계이며 최대 366일 간격 검사다. 일별 visitors를 합쳐 기간·다서비스 UV로 표시하면 안 되고, 기간 UV는 `services/metrics`·대시보드의 중복 제거 값을 쓴다.
- 공식 VIEW/LAUNCH는 선택 동의한 세션에서만 분석 세션·이용 위치를 연결한다(AUD-01). 동의하지 않은 요청의 공식 카운트·인기는 그대로다.
- V16 최초 반응 시각은 취소·재등록으로 순위를 올리지 않기 위한 것이며, 전체 신규/취소 이력은 V25 `reaction_events`가 따로 보관한다.
- 비공개 문의 첨부는 공개 이미지 경로(`uploads/`)와 분리된 `private/inquiries/`에 저장하고 권한 있는 API로만 내려 준다(AUD-06).
- 관리자 API는 세션 ADMIN 검사 외 DB 현재 역할·상태를 검사한다. 조치 이력은 전후 상태를 함께 남기며 수정·삭제할 수 없다.
- 계정 정지(SUSPENDED) 회원의 쓰기는 `SuspendedWriteInterceptor`가 요청마다 DB의 현재 상태로 판정해 모두 403으로 막는다(읽기는 허용, 오류 코드는 기능별 기존 정지 코드가 있으면 그 코드, 없으면 `COMMON_403_01`). 예외는 `/api/me/sanction/**`, 로그아웃, `DELETE /api/users/me`, `PUT·DELETE /api/inquiries/{id}`(일반 문의는 서비스가 거절), `POST /api/analytics/events`, `POST /api/collections/{id}/service-clicks`, 본인 알림 읽음 처리(`PUT /api/notifications/{id}/read`, `PUT /api/notifications/read-all`, 다른 회원 알림은 404)에 더해 개인 식별 정보를 만들지 않는 동작(`POST /api/services/{id}/events/VIEW|LAUNCH`, `PUT·DELETE /api/services/{id}/reactions/{type}`, `PUT·DELETE /api/collections/{id}/like|save`, `/api/users/me/folders/**`(모음터로 복사 제외), `/api/users/me/reflections/**`, `PUT /api/users/me/analytics-consent`, 알림 삭제·`PUT /api/notifications/settings/{type}`)도 허용한다.
- Q353 공개 건의 의견 기본 ON, Q354 첨부 제거는 관계만, Q355 선택형 7종/필수 알림, Q356 제재 이용자의 본인 인증 기반 제한적 이의 제기를 반영했다.

공식 정책은 [정책서](../PM/docs/정책서.md) 18~27절, 기술 AUD·동시성·권한·원본 전달은 [개발 인계](../PM/docs/P1_개발인계.md). 현재 P1 전부 무료·결제 제외·팀 상세/팀 캠페인 보류·별도 상위 조직 없음. 이 문서는 API 호출 계약의 요약이며 분석 수집 활성화를 뜻하지 않는다. P1-7·P1-11의 운영 배포 결과는 배포 후 이 표에 반영한다.
