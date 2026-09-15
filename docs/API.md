# API 명세 (v0.1)

기본 주소 `/api`. 인증은 `Authorization: Bearer <jwt>` (SSE는 `?token=`). 오류 응답은 `{ "code": string, "message": string }`.

## 인증
| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/auth/anonymous` | `{existingToken?}` → `{token, userId}`. 첫 실행 시 새 익명 사용자 발급 |

## 그룹
| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/groups` | 내가 참여한 그룹 요약 목록 |
| POST | `/groups` | `{name, currency, startDate?, endDate?, memberNames[]}` → GroupDetail (201) |
| GET | `/groups/{id}?mode=MIN\|DIRECT` | 상세 + 정산 요약 `summary` |
| PATCH | `/groups/{id}` | `{name?, startDate?, endDate?, fundEnabled?, treasurerId?, archived?}` |
| DELETE | `/groups/{id}` | OWNER만 |
| POST | `/groups/{id}/invite/rotate` | 초대 코드 재발급 (OWNER) |
| GET | `/groups/{id}/events` | SSE: `group` `members` `expenses` `settlements` |

## 멤버
| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/groups/{id}/members` | `{name}` |
| PATCH | `/groups/{id}/members/{mid}` | `{name}` |
| DELETE | `/groups/{id}/members/{mid}` | 지출에 포함되어 있거나 총무면 400 |

## 지출
| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/groups/{id}/expenses` | ExpenseRequest |
| POST | `/groups/{id}/expenses/bulk` | `{items: ExpenseRequest[]}` |
| PUT | `/groups/{id}/expenses/{eid}` | ExpenseRequest |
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
검증: 결제자 합 = 총액 · EXACT면 shares 합 = 총액 · 외화면 rate 필수 · DEPOSIT은 fundEnabled 필요.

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
