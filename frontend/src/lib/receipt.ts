import type { GroupDetail, Member } from '../api/types'
import type { Dict, Lang } from '../i18n'
import { dotDate, money, today } from './format'

const nameOf = (members: Member[], id: string, t: Dict) => members.find(m => m.id === id)?.name ?? t.fund_word

/** 카톡용 플레인 텍스트 */
export function receiptText(g: GroupDetail, t: Dict, lang: Lang): string {
  const cur = g.currency, S = g.summary, n = (id: string) => nameOf(g.members, id, t)
  const o: string[] = [t.rcp_title_of(g.name)]
  if (g.startDate) o.push(`${g.startDate} ~ ${g.endDate ?? ''} · ${t.people(g.members.length)}`)
  o.push('──────────')
  g.expenses.filter(e => e.kind === 'EXPENSE').forEach(e => o.push(`${e.title}  ${money(e.amount * e.rate, cur, lang)}`))
  o.push('──────────', `${t.total} ${money(S.total, cur, lang)} · ${t.avg} ${money(S.perPerson, cur, lang)}`, '')
  S.transfers.forEach(tr => o.push(`${n(tr.fromMemberId)} → ${n(tr.toMemberId)}  ${money(tr.amount, cur, lang)}`))
  if (!S.transfers.length) o.push(t.all_settled)
  return o.join('\n')
}

type Row =
  | { type: 'h'; t: string; sz: number; bold?: boolean; al?: 'center' | 'left'; color?: string }
  | { type: 'kv'; l: string; r: string; sz?: number; bold?: boolean; sub?: boolean; color?: string; pad?: number }
  | { type: 'dash' } | { type: 'solid' } | { type: 'gap'; h: number }

/** 톱니 영수증 PNG를 Canvas로 직접 그린다 (외부 라이브러리 없음). */
export function receiptImage(g: GroupDetail, t: Dict, lang: Lang): HTMLCanvasElement {
  const cur = g.currency, S = g.summary, n = (id: string) => nameOf(g.members, id, t)
  const W = 720, P = 52, SC = 2
  const F = '-apple-system,BlinkMacSystemFont,"Apple SD Gothic Neo","Noto Sans KR","Malgun Gothic",sans-serif'
  const rows: Row[] = []
  const H = (tx: string, sz: number, bold = false, al: 'center' | 'left' = 'center', color?: string) => rows.push({ type: 'h', t: tx, sz, bold, al, color })
  const KV = (l: string, r: string, o: Partial<Extract<Row, { type: 'kv' }>> = {}) => rows.push({ type: 'kv', l, r, ...o })
  const m = (v: number) => money(v, cur, lang)

  H(t.title_rcp, 34, true); rows.push({ type: 'gap', h: 6 })
  H(`${g.name} · ${dotDate(g.startDate)}${g.endDate ? ' – ' + dotDate(g.endDate) : ''} · ${t.people(g.members.length)}`, 20)
  rows.push({ type: 'dash' })
  g.expenses.filter(e => e.kind === 'EXPENSE').forEach(e => {
    KV(e.title, m(e.amount * e.rate), { sz: 22 })
    KV(`${t.paid_by(e.payers.map(p => n(p.memberId)).join(', '))} · ${t.people(e.participants.length)}`, '', { sub: true })
  })
  const loans = g.expenses.filter(e => e.kind === 'LOAN')
  if (loans.length) { rows.push({ type: 'dash' }); loans.forEach(e => KV(`${n(e.payers[0].memberId)} → ${e.participants.map(n).join(', ')} · ${t.iou}`, m(e.amount * e.rate), { sub: true })) }
  rows.push({ type: 'solid' })
  KV(t.total, m(S.total), { sz: 28, bold: true }); KV(t.avg, m(S.perPerson), { sub: true })
  if (S.fundIn) {
    rows.push({ type: 'dash' })
    KV(t.fund_in + (g.treasurerId ? ` · ${t.treasurer} ${n(g.treasurerId)}` : ''), m(S.fundIn), { sz: 22 })
    g.expenses.filter(e => e.kind === 'DEPOSIT').forEach(e => KV(e.payers.map(p => `${n(p.memberId)} ${m(p.amount * e.rate)}`).join(' · '), '', { sub: true }))
  }
  rows.push({ type: 'dash' })
  H(t.per_person, 18, false, 'left', '#9A9B95'); rows.push({ type: 'gap', h: 4 })
  g.members.forEach(mb => {
    const v = S.net[mb.id] ?? 0
    KV(mb.name, (v > 0 ? t.recv + ' ' : v < 0 ? t.send + ' ' : '') + m(v), { sz: 22, color: v > 0 ? '#3E9C8B' : v < 0 ? '#E07A6A' : '#1E1F1C' })
    KV(`${t.paid_amt} ${m(S.paid[mb.id] ?? 0)} · ${t.spent_amt} ${m(S.owed[mb.id] ?? 0)}`, '', { sub: true })
  })
  rows.push({ type: 'solid' })
  H(t.send_these, 18, false, 'left', '#9A9B95'); rows.push({ type: 'gap', h: 6 })
  if (S.transfers.length) S.transfers.forEach(tr => KV(`${n(tr.fromMemberId)}  →  ${n(tr.toMemberId)}`, m(tr.amount), { sz: 26, bold: true, color: '#3E9C8B', pad: 10 }))
  else H(t.all_settled, 22, true, 'center', '#5FAE8C')
  rows.push({ type: 'gap', h: 16 }); H(t.img_foot(dotDate(today())), 15, false, 'center', '#B5B6B0')

  const hOf = (r: Row) => r.type === 'gap' ? r.h : r.type === 'dash' || r.type === 'solid' ? 34 : r.type === 'h' ? r.sz * 1.5 : r.sub ? 26 : (r.sz ?? 22) * 1.45 + (r.pad ?? 0) * 2
  const TOP = 64, BOT = 64, TEETH = 16
  const total = rows.reduce((a, r) => a + hOf(r), 0) + TOP + BOT
  const c = document.createElement('canvas'); c.width = W * SC; c.height = Math.ceil(total) * SC
  const x = c.getContext('2d')!; x.scale(SC, SC)
  x.fillStyle = '#FFFFFF'; x.beginPath(); const teeth = 36, st = W / teeth; x.moveTo(0, TEETH)
  for (let i = 0; i < teeth; i++) { x.lineTo((i + .5) * st, 0); x.lineTo((i + 1) * st, TEETH) }
  x.lineTo(W, total - TEETH); for (let i = teeth; i > 0; i--) { x.lineTo((i - .5) * st, total); x.lineTo((i - 1) * st, total - TEETH) }
  x.closePath(); x.fill()
  let y = TOP; x.textBaseline = 'middle'
  for (const r of rows) {
    const h = hOf(r), cy = y + h / 2
    if (r.type === 'dash' || r.type === 'solid') { x.strokeStyle = r.type === 'dash' ? '#E3E3DE' : '#1E1F1C'; x.lineWidth = 1.5; x.setLineDash(r.type === 'dash' ? [6, 6] : []); x.beginPath(); x.moveTo(P, cy); x.lineTo(W - P, cy); x.stroke(); x.setLineDash([]) }
    else if (r.type === 'h') { x.fillStyle = r.color ?? '#1E1F1C'; x.font = `${r.bold ? 700 : 500} ${r.sz}px ${F}`; x.textAlign = r.al === 'left' ? 'left' : 'center'; x.fillText(r.t, r.al === 'left' ? P : W / 2, cy) }
    else if (r.type === 'kv') {
      const sz = r.sub ? 15 : (r.sz ?? 22); x.textAlign = 'left'; x.fillStyle = r.sub ? '#9A9B95' : '#1E1F1C'; x.font = `${r.bold ? 700 : 500} ${sz}px ${F}`
      let l = r.l; const maxW = W - P * 2 - (r.r ? x.measureText(r.r).width + 24 : 0)
      while (x.measureText(l).width > maxW && l.length > 2) l = l.slice(0, -2) + '…'
      x.fillText(l, P, cy)
      if (r.r) { x.textAlign = 'right'; x.fillStyle = r.color ?? (r.sub ? '#9A9B95' : '#1E1F1C'); x.font = `${r.bold ? 700 : 600} ${sz}px ${F}`; x.fillText(r.r, W - P, cy) }
    }
    y += h
  }
  return c
}

export async function copyText(text: string): Promise<boolean> {
  try { if (navigator.clipboard && window.isSecureContext) { await navigator.clipboard.writeText(text); return true } } catch { /* fallthrough */ }
  try {
    const ta = document.createElement('textarea'); ta.value = text; ta.setAttribute('readonly', ''); ta.style.cssText = 'position:fixed;left:-9999px;top:0'
    document.body.appendChild(ta); ta.select(); const ok = document.execCommand('copy'); ta.remove(); return ok
  } catch { return false }
}
