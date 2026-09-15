# 정산타임 (Jeongsantime)

여행·모임 정산 앱. 누가 얼마 냈는지 적기만 하면 누가 누구에게 보낼지 영수증처럼 정리해준다.

```
jeongsantime/
├─ backend/    Kotlin · Spring Boot 3 · JPA · H2(기본) / PostgreSQL · JWT 익명 인증 · SSE
├─ frontend/   React 18 · TypeScript · Vite (PWA)
├─ docker-compose.yml   로컬 PostgreSQL (선택)
└─ docs/       API 명세
```

## 빠르게 실행하기

터미널 두 개가 필요하다.

**1. 백엔드** — JDK 21, Gradle 8.x (IntelliJ로 `backend/` 폴더를 열면 자동 인식)
```bash
cd backend
gradle wrapper          # 처음 한 번. 이후 ./gradlew 사용 가능
./gradlew test          # 정산 엔진 단위 테스트 + API 통합 테스트
./gradlew bootRun       # http://localhost:8080  (H2 파일 DB, 설치 없음)
```
- Swagger UI: http://localhost:8080/docs
- H2 콘솔: http://localhost:8080/h2  (JDBC URL `jdbc:h2:file:./data/jeongsantime`, 사용자 `sa`, 비밀번호 없음)

**2. 프론트엔드** — Node 20+
```bash
cd frontend
npm install
npm run dev             # http://localhost:5173  (/api 요청은 8080으로 프록시)
npm test                # 파서 단위 테스트
```

백엔드 없이 화면만 볼 때: `node mock/server.mjs` 가 같은 API를 메모리로 흉내낸다.

## 구조

### 백엔드 `backend/src/main/kotlin/com/jeongsantime`
| 패키지 | 역할 |
|---|---|
| `auth` | 익명 JWT 발급/검증 (`POST /api/auth/anonymous`), `AuthFilter` |
| `domain` | `Group` `Member` `Membership` `Expense` `Settlement` 엔티티 |
| `repository` | Spring Data JPA |
| `service/SettlementEngine` | **정산 엔진** — 프레임워크 무관 순수 함수. 잔액·반올림 잔차·최소 송금·회비 |
| `service/GroupService` | 유스케이스 + 권한 (전원 편집, 삭제·링크 재발급은 OWNER) |
| `service/GroupEventPublisher` | SSE (`GET /api/groups/{id}/events`) |
| `api` | 컨트롤러 + DTO, 예외 → `{code, message}` |

핵심 설계
- **회원 가입 없음.** 기기마다 익명 userId를 JWT로 발급. 소셜 로그인은 나중에 같은 userId에 연결(승격).
- **초대 링크.** `Group.inviteCode`(추측 불가 10자). 링크로 들어온 사람은 총무가 미리 적어둔 이름을 *이어받거나* 새 이름으로 참여. 한 이름은 한 사용자만.
- **회비(공동경비).** 총무를 지정하고 입금을 기록하면 걷은 총액을 총무가 돌려줄 의무로 잡는다. 총무가 결제한 지출은 그냥 총무가 낸 것 — 수학적으로 동일해서 별도 개념이 없다.
- **정산 엔진 일치성.** 웹 프로토타입·목 서버와 같은 예시 데이터로 결과가 같도록 테스트 (`SettlementEngineTest`).
- **동시 편집.** `@Version` 낙관적 락 + SSE 변경 알림 → 클라이언트가 다시 읽는다.

### 프론트엔드 `frontend/src`
| 경로 | 역할 |
|---|---|
| `api/` | DTO 타입 + fetch 클라이언트 + SSE 구독 |
| `i18n.ts` | 한/영 사전 |
| `lib/format.ts` | 통화·날짜 포맷, 멤버 색 |
| `lib/bulk.ts` | "한 번에 넣기" 텍스트 파서 (+ `bulk.test.ts`) |
| `lib/receipt.ts` | 영수증 텍스트 / Canvas PNG |
| `pages/` | 온보딩, 그룹 화면(탭), 초대 입장 |
| `views/` | 지출 · 멤버 · 정산 · 결과 탭 |
| `sheets/` | 지출 입력, 한 번에 넣기, 새 그룹 |

## 배포
- 프론트: `npm run build` → `dist/` 를 Netlify/Vercel 에. `.env` 의 `VITE_API_BASE` 에 백엔드 주소.
- 백엔드: `./gradlew bootJar` → `java -jar build/libs/*.jar --spring.profiles.active=postgres`
  환경변수 `DB_HOST DB_PORT DB_NAME DB_USER DB_PASSWORD JWT_SECRET CORS_ORIGINS INVITE_BASE_URL`.
- 컨테이너: `backend/Dockerfile`, DB는 `docker-compose.yml`.

## 백로그
- 카카오 로그인으로 익명 계정 승격
- 자동 환율 (수동 입력은 유지)
- 그룹 아카이브 UI, 통계, CSV 내보내기
- SSE 다중 인스턴스 대응 (Redis pub/sub)
