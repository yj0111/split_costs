# API 명세 (v0.1)

기본 주소 `/api`. 인증은 `Authorization: Bearer <jwt>`. SSE만 예외로 `?token=<SSE 티켓>` (access 토큰은 쿼리로 받지 않음). 오류 응답은 `{ "code": string, "message": string }` — code: `validation` `bad_request` `unauthorized` `forbidden` `not_found` `conflict`.

## 인증
| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/auth/anonymous` | `{existingToken?}` → `{token, userId}`. 토큰이 유효하거나 만료 180일 이내면 같은 userId로 재발급, 아니면 새 익명 사용자 |

## 그룹
| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/groups` | 내가 참여한 (보관 안 된) 그룹 요약 목록 `{id, name, currency, memberCount, expenseCount, total, role, …}` |
| POST | `/groups` | `{name, currency, startDate?, endDate?, memberNames[]}` → GroupDetail (201) |
| GET | `/groups/{id}?mode=MIN\|DIRECT` | 상세 + 정산 요약 `summary` |
| PATCH | `/groups/{id}` | `{name?, startDate?, endDate?, fundEnabled?, treasurerId?, archived?}` |
| DELETE | `/groups/{id}` | OWNER만 |
| POST | `/groups/{id}/invite/rotate` | 초대 코드 재발급 (OWNER) |
| POST | `/groups/{id}/events/ticket` | → `{ticket, expiresInSeconds: 60}`. SSE 연결용 그룹 전용 티켓 (멤버만) |
| GET | `/groups/{id}/events?token=<ticket>` | SSE: `connected` `group` `members` `expenses` `settlements`. 알림은 커밋 후 발송, 데이터 없음 → 받으면 다시 GET. 끊기면 새 티켓으로 재연결 |

## 멤버
| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/groups/{id}/members` | `{name}` |
| PATCH | `/groups/{id}/members/{mid}` | `{name}` |
| DELETE | `/groups/{id}/members/{mid}` | 지출에 포함되어 있거나 총무면 400. 링크로 이어받은 사용자가 있으면 그 사람의 그룹 접근 권한도 회수 (그룹 만든 사람이면 400) |

## 지출
| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/groups/{id}/expenses` | ExpenseRequest |
| POST | `/groups/{id}/expenses/bulk` | `{items: ExpenseRequest[]}` (1~200개, 항목마다 단건과 같은 검증) |
| PUT | `/groups/{id}/expenses/{eid}` | ExpenseRequest + `version`(보고 있던 지출 버전). 다르면 409 `conflict` |
| DELETE | `/groups/{id}/expenses/{eid}` | |

```json
{
  "title": "저녁", "amount": 90000, "currency": "KRW", "rate": 1,
  "kind": "EXPENSE | LOAN | DEPOSIT", "splitType": "EQUAL | RATIO | EXACT",
  "category": "식비", "date": "2026-09-15",
  "payers": [{ "memberId": "...", "amount": 90000 }],
  "participants": ["..."], "shares": { "memberId": 3 }
}
```
검증: 결제자 1명 이상·금액 0 이상, 합 = 총액 · EXACT면 shares 합 = 총액 · shares는 0 이상 · 외화면 rate 필수(0 초과) · DEPOSIT은 fundEnabled와 총무(treasurerId) 필요.

## 정산 완료
| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/groups/{id}/settlements` | `{fromMemberId, toMemberId, amount, date?}` |
| DELETE | `/groups/{id}/settlements/{sid}` | |

## 초대
| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/invites/{code}` | 미리보기 (인증 불필요) |
| POST | `/invites/{code}/join` | `{memberId?}`(이어받기) 또는 `{name?}`(새 멤버) → GroupDetail |

## GroupDetail.summary
```json
{
  "currency": "KRW", "total": 111000, "perPerson": 37000, "fundIn": 0,
  "paid": { "mid": 90000 }, "owed": { "mid": 38500 }, "net": { "mid": 51500 },
  "transfers": [{ "fromMemberId": "..", "toMemberId": "..", "amount": 34000 }],
  "mode": "MIN"
}
```
