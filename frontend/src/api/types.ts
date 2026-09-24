// 백엔드 DTO와 1:1로 맞춘 타입 (backend/src/main/kotlin/com/jeongsantime/api/Dtos.kt)

export type UUID = string
export type ExpenseKind = 'EXPENSE' | 'LOAN' | 'DEPOSIT'
export type SplitType = 'EQUAL' | 'RATIO' | 'EXACT'
export type Role = 'OWNER' | 'MEMBER'
export type SettleMode = 'MIN' | 'DIRECT'

export interface Member { id: UUID; name: string; linked: boolean; isMe: boolean }
export interface Payer { memberId: UUID; amount: number }

export interface Expense {
  id: UUID; title: string; amount: number; currency: string; rate: number
  kind: ExpenseKind; splitType: SplitType; category: string; date: string
  payers: Payer[]; participants: UUID[]; shares: Record<UUID, number>; version: number
}
export interface Settlement { id: UUID; fromMemberId: UUID; toMemberId: UUID; amount: number; date: string }
export interface Transfer { fromMemberId: UUID; toMemberId: UUID; amount: number }

export interface Summary {
  currency: string; total: number; perPerson: number; fundIn: number
  paid: Record<UUID, number>; owed: Record<UUID, number>; net: Record<UUID, number>
  transfers: Transfer[]; mode: SettleMode
}

export interface GroupSummary {
  id: UUID; name: string; currency: string; startDate: string | null; endDate: string | null
  memberCount: number; expenseCount: number; total: number; role: Role
}

export interface GroupDetail {
  id: UUID; name: string; currency: string; startDate: string | null; endDate: string | null
  fundEnabled: boolean; treasurerId: UUID | null; archived: boolean; role: Role
  inviteCode: string; inviteUrl: string; version: number
  members: Member[]; expenses: Expense[]; settlements: Settlement[]; summary: Summary
}

export interface InvitePreview { groupId: UUID; name: string; memberCount: number; members: Member[] }

export interface ExpenseRequest {
  title?: string; amount: number; currency?: string; rate?: number
  kind: ExpenseKind; splitType: SplitType; category: string; date: string
  payers: Payer[]; participants: UUID[]; shares: Record<UUID, number>
  /** 수정할 때 보고 있던 지출 버전. 서버 버전과 다르면 409 (다른 사람이 먼저 고침) */
  version?: number
}

export interface ApiError { code: string; message: string }
