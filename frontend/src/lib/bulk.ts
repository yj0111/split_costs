import type { Member, UUID } from '../api/types'

export interface BulkRow { title: string; amount: number; payer: UUID; participants: UUID[] }

/** "38000" "38,000원" "3.8만" "12k" 를 숫자로. 인식 못 하면 null. */
export function parseAmount(tok: string): number | null {
  let m = tok.replace(/[₩$,원]/g, '').trim()
  let mult = 1
  if (/만$/.test(m)) { mult = 10000; m = m.slice(0, -1) }
  else if (/천$/.test(m)) { mult = 1000; m = m.slice(0, -1) }
  else if (/k$/i.test(m)) { mult = 1000; m = m.slice(0, -1) }
  if (!/^\d+(\.\d+)?$/.test(m)) return null
  return Math.round(parseFloat(m) * mult)
}

/**
 * 자유 텍스트 → 지출 목록.
 *  - "예슬 결제" / "유정:" 처럼 이름만 있는 줄 → 그 아래 줄들의 결제자
 *  - 줄 안의 멤버 이름 → 그 사람들만 나눔 (괄호 선택)
 *  - 줄 앞 "이름:" → 그 줄만 결제자 변경
 */
export function parseBulk(text: string, defaultPayer: UUID, members: Member[]): { rows: BulkRow[]; skipped: number } {
  const findMember = (n: string) => members.find(m => m.name === n)
  const rows: BulkRow[] = []
  let skipped = 0
  let current = defaultPayer
  for (const raw of text.split(/\n+/)) {
    const line = raw.trim()
    if (!line) continue
    const hdr = line.replace(/[:：\-–—~]+$/, '').replace(/\s*(결제|결재|지불|계산|카드|낸\s*것|낸\s*거|냄|paid|payment)\s*$/i, '').replace(/(이|가|님)$/, '').trim()
    const hm = findMember(hdr)
    if (!/\d/.test(line) && hm) { current = hm.id; continue }

    let payer = current
    let parts: UUID[] | null = null
    let rest = line
    const pm = rest.match(/^([^:：]{1,12})[:：]\s*(.+)$/)
    if (pm) { const m = findMember(pm[1].trim()); if (m) { payer = m.id; rest = pm[2] } }
    const par = rest.match(/[(（]([^)）]+)[)）]/)
    if (par) {
      const ids = par[1].split(/[\s,·/]+/).map(x => findMember(x.replace(/만$/, ''))).filter(Boolean).map(m => m!.id)
      if (ids.length) parts = ids
      rest = rest.replace(par[0], ' ')
    }
    let toks = rest.replace(/(\d),(?=\d{3})/g, '$1').split(/[\s,·/]+/).filter(Boolean)
    let amt: number | null = null, ai = -1
    toks.forEach((tk, i) => { const v = parseAmount(tk); if (v != null && v > 0 && (amt == null || v > amt)) { amt = v; ai = i } })
    if (amt == null) { skipped++; continue }
    toks.splice(ai, 1)
    const loose: UUID[] = []
    toks = toks.filter(tk => {
      const m = findMember(tk) ?? findMember(tk.replace(/(이랑|하고|랑|와|과|만|이|가)$/, ''))
      if (m) { loose.push(m.id); return false }
      return true
    })
    if (!parts && loose.length) parts = [...new Set(loose)]
    rows.push({ title: toks.join(' ').replace(/\s+/g, ' ').trim(), amount: amt, payer, participants: parts ?? members.map(m => m.id) })
  }
  return { rows, skipped }
}
