import { describe, expect, it } from 'vitest'
import { parseAmount, parseBulk } from './bulk'

const members = [
  { id: 'm1', name: '철수', linked: false, isMe: false },
  { id: 'm2', name: '영희', linked: false, isMe: false },
  { id: 'm3', name: '민수', linked: false, isMe: false },
  { id: 'm4', name: '지우', linked: false, isMe: false },
]

describe('parseAmount', () => {
  it('여러 표기를 숫자로', () => {
    expect(parseAmount('38000')).toBe(38000)
    expect(parseAmount('38,000원')).toBe(38000)
    expect(parseAmount('3.1만')).toBe(31000)
    expect(parseAmount('12k')).toBe(12000)
    expect(parseAmount('택시')).toBeNull()
  })
})

describe('parseBulk', () => {
  it('구분줄·이름·괄호를 인식한다', () => {
    const text = '영희 결제\n택시 38000\n점심 45,000원\n\n민수:\n카페 3.1만 철수 지우\n민수가 낸 것\n편의점 12000\n지우 결제 -\n숙소 320000 (철수, 지우)\n그냥 메모'
    const { rows, skipped } = parseBulk(text, 'm1', members)
    expect(skipped).toBe(1)
    expect(rows.map(r => [r.title, r.amount, r.payer, r.participants.join(',')])).toEqual([
      ['택시', 38000, 'm2', 'm1,m2,m3,m4'],
      ['점심', 45000, 'm2', 'm1,m2,m3,m4'],
      ['카페', 31000, 'm3', 'm1,m4'],
      ['편의점', 12000, 'm3', 'm1,m2,m3,m4'],
      ['숙소', 320000, 'm4', 'm1,m4'],
    ])
  })
})
