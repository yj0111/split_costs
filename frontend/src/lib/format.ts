import type { Lang } from '../i18n'

export const CURS: Record<string, { sym: string; dec: number }> = {
  KRW: { sym: '₩', dec: 0 }, USD: { sym: '$', dec: 2 }, JPY: { sym: '¥', dec: 0 }, EUR: { sym: '€', dec: 2 },
  VND: { sym: '₫', dec: 0 }, THB: { sym: '฿', dec: 0 }, TWD: { sym: 'NT$', dec: 0 }, CNY: { sym: '¥', dec: 2 },
}
export const CATS = ['식비', '카페', '교통', '숙소', '놀거리', '쇼핑', '술', '기타'] as const

export function money(v: number, cur: string, lang: Lang): string {
  const c = CURS[cur] ?? CURS.KRW
  const n = Math.abs(v).toLocaleString(lang === 'ko' ? 'ko-KR' : 'en-US', { minimumFractionDigits: c.dec, maximumFractionDigits: c.dec })
  return cur === 'KRW' && lang === 'ko' ? `${n}원` : `${c.sym}${n}`
}
export const signed = (v: number, cur: string, lang: Lang) => (v > 0 ? '+' : v < 0 ? '−' : '') + money(v, cur, lang)
export const decimals = (cur: string) => (CURS[cur] ?? CURS.KRW).dec
export const rnd = (v: number, cur: string) => { const m = 10 ** decimals(cur); return Math.round(v * m) / m }

const MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
export function fmtDate(d: string, lang: Lang): string {
  const [, m, dd] = d.split('-')
  return lang === 'ko' ? `${+m}월 ${+dd}일` : `${MON[+m - 1]} ${+dd}`
}
export const dotDate = (d?: string | null) => (d ? d.replace(/-/g, '.') : '')
export const today = () => new Date().toISOString().slice(0, 10)

// 멤버 파스텔 틴트 (배경, 글자)
export const COLORS: [string, string][] = [
  ['#DCEBFF', '#2F62B3'], ['#DDF2E6', '#2E7D5B'], ['#FFE9D9', '#B3602A'], ['#EDE4FF', '#6A4BB8'], ['#FFE0E6', '#B8465E'],
  ['#E0F3F7', '#2E7C8C'], ['#FFF3C9', '#8A6A12'], ['#E9E7FF', '#5350A8'], ['#EFE7DD', '#7A5B3A'], ['#FFE3EC', '#B24A73'],
]
export const colorOf = (index: number) => COLORS[(index < 0 ? 0 : index) % COLORS.length]
