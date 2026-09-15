import type { ApiError, ExpenseRequest, GroupDetail, GroupSummary, InvitePreview, Member, SettleMode, Settlement, Expense } from './types'

const BASE = (import.meta.env.VITE_API_BASE as string | undefined) ?? ''
const TOKEN_KEY = 'jsh.token'

export class HttpError extends Error {
  constructor(public status: number, public body: ApiError) { super(body.message) }
}

let token: string | null = (() => { try { return localStorage.getItem(TOKEN_KEY) } catch { return null } })()

/** 첫 실행 시 익명 사용자 토큰을 받아 둔다. 이미 있으면 서버에서 유효성만 확인. */
export async function ensureAuth(): Promise<void> {
  const res = await fetch(`${BASE}/api/auth/anonymous`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ existingToken: token }),
  })
  if (!res.ok) throw new Error('auth failed')
  const data = await res.json() as { token: string }
  token = data.token
  try { localStorage.setItem(TOKEN_KEY, token) } catch { /* 저장 불가 환경이면 메모리로만 */ }
}

export function getToken() { return token }

async function req<T>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (res.status === 204) return undefined as T
  const text = await res.text()
  const data = text ? JSON.parse(text) : null
  if (!res.ok) throw new HttpError(res.status, data ?? { code: 'error', message: `HTTP ${res.status}` })
  return data as T
}

export const api = {
  groups: {
    list: () => req<GroupSummary[]>('GET', '/api/groups'),
    create: (body: { name: string; currency: string; startDate?: string; endDate?: string; memberNames: string[] }) => req<GroupDetail>('POST', '/api/groups', body),
    get: (id: string, mode: SettleMode = 'MIN') => req<GroupDetail>('GET', `/api/groups/${id}?mode=${mode}`),
    update: (id: string, body: Partial<{ name: string; startDate: string; endDate: string; fundEnabled: boolean; treasurerId: string; archived: boolean }>) => req<GroupDetail>('PATCH', `/api/groups/${id}`, body),
    remove: (id: string) => req<void>('DELETE', `/api/groups/${id}`),
    rotateInvite: (id: string) => req<GroupDetail>('POST', `/api/groups/${id}/invite/rotate`),
  },
  members: {
    add: (gid: string, name: string) => req<Member>('POST', `/api/groups/${gid}/members`, { name }),
    rename: (gid: string, mid: string, name: string) => req<Member>('PATCH', `/api/groups/${gid}/members/${mid}`, { name }),
    remove: (gid: string, mid: string) => req<void>('DELETE', `/api/groups/${gid}/members/${mid}`),
  },
  expenses: {
    add: (gid: string, body: ExpenseRequest) => req<Expense>('POST', `/api/groups/${gid}/expenses`, body),
    addMany: (gid: string, items: ExpenseRequest[]) => req<Expense[]>('POST', `/api/groups/${gid}/expenses/bulk`, { items }),
    update: (gid: string, eid: string, body: ExpenseRequest) => req<Expense>('PUT', `/api/groups/${gid}/expenses/${eid}`, body),
    remove: (gid: string, eid: string) => req<void>('DELETE', `/api/groups/${gid}/expenses/${eid}`),
  },
  settlements: {
    add: (gid: string, body: { fromMemberId: string; toMemberId: string; amount: number; date?: string }) => req<Settlement>('POST', `/api/groups/${gid}/settlements`, body),
    remove: (gid: string, sid: string) => req<void>('DELETE', `/api/groups/${gid}/settlements/${sid}`),
  },
  invites: {
    preview: (code: string) => req<InvitePreview>('GET', `/api/invites/${code}`),
    join: (code: string, body: { memberId?: string; name?: string }) => req<GroupDetail>('POST', `/api/invites/${code}/join`, body),
  },
  /** 서버가 그룹 변경을 알려주는 SSE. 이벤트가 오면 onChange()로 다시 읽는다. */
  subscribe(gid: string, onChange: () => void): () => void {
    if (!token || typeof EventSource === 'undefined') return () => {}
    const es = new EventSource(`${BASE}/api/groups/${gid}/events?token=${encodeURIComponent(token)}`)
    for (const ev of ['group', 'members', 'expenses', 'settlements']) es.addEventListener(ev, onChange)
    return () => es.close()
  },
}
