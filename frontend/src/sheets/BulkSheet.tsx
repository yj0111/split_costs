import { useMemo, useState } from 'react'
import { api } from '../api/client'
import type { GroupCtx } from '../pages/GroupPage'
import { useLang } from '../i18n'
import { parseBulk } from '../lib/bulk'
import { colorOf, money, today } from '../lib/format'
import { Avatar, Modal, Pill, useToast } from '../components/ui'

/** 긴 글을 붓고 줄마다 지출로 쪼개 넣기 */
export default function BulkSheet({ ctx, onClose, onSaved }: { ctx: GroupCtx; onClose: () => void; onSaved: (n: number) => void }) {
  const { g, onError } = ctx
  const { lang, t } = useLang()
  const toast = useToast()
  const [payer, setPayer] = useState(g.members[0].id)
  const [text, setText] = useState('')
  const { rows, skipped } = useMemo(() => parseBulk(text, payer, g.members), [text, payer, g.members])
  const idx = (id: string) => g.members.findIndex(m => m.id === id)
  const name = (id: string) => g.members.find(m => m.id === id)?.name ?? ''

  const save = async () => {
    if (!rows.length) return toast(t.bulk_none)
    try {
      await api.expenses.addMany(g.id, rows.map(r => ({ title: r.title || undefined, amount: r.amount, currency: g.currency, rate: 1, kind: 'EXPENSE', splitType: 'EQUAL', category: '기타', date: today(), payers: [{ memberId: r.payer, amount: r.amount }], participants: r.participants, shares: {} })))
      onSaved(rows.length)
    } catch (e) { onError(e) }
  }

  return (
    <Modal title={t.bulk} onClose={onClose} left={<button className="lt" onClick={onClose}>{t.cancel}</button>} right={<button className="rt" style={{ opacity: rows.length ? 1 : .4 }} onClick={save}><b>{t.bulk_add(rows.length)}</b></button>}>
      <div className="frm">
        <div className="sh">{t.bulk_who}</div>
        <div className="grp"><div className="stack"><div className="pills">
          {g.members.map((m, i) => <Pill key={m.id} on={payer === m.id} color={colorOf(i)[1]} label={m.name} onClick={() => setPayer(m.id)} />)}
        </div></div></div>
        <div className="sh" style={{ marginTop: 20 }}>{t.bulk_hint}</div>
        <textarea className="ta" autoFocus placeholder={t.bulk_ph} value={text} onChange={e => setText(e.target.value)} />
        <p className="footnote" style={{ padding: '8px 4px 0' }}>{t.bulk_rules}</p>
        <div className="sh" style={{ marginTop: 20 }}><span>{rows.length ? t.bulk_preview(rows.length) : ''}</span>{skipped > 0 && <span className="hint warn">{t.bulk_skip(skipped)}</span>}</div>
        <div className="grp">
          {rows.length === 0 && <div className="empty">{t.bulk_none}</div>}
          {rows.map((r, i) => (
            <div key={i} className="cell has-av"><Avatar member={g.members[idx(r.payer)]} index={idx(r.payer)} />
              <div className="tx"><span className="p">{r.title || t.cats['기타']}</span><span className="s">{t.paid_by(name(r.payer))} · {r.participants.length === g.members.length ? t.people(r.participants.length) : r.participants.map(name).join(', ')}</span></div>
              <div className="vl num"><span className="p">{money(r.amount, g.currency, lang)}</span><span className="s">{t.per(money(r.amount / r.participants.length, g.currency, lang))}</span></div>
            </div>
          ))}
        </div>
      </div>
    </Modal>
  )
}
