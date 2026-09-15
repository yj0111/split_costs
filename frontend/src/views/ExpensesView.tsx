import type { GroupCtx } from '../pages/GroupPage'
import { useLang } from '../i18n'
import { colorOf, fmtDate, money } from '../lib/format'
import { Avatar, I } from '../components/ui'

export default function ExpensesView({ ctx }: { ctx: GroupCtx }) {
  const { g } = ctx
  const { lang, t } = useLang()
  const S = g.summary, cur = g.currency
  const idx = (id: string) => g.members.findIndex(m => m.id === id)
  const name = (id: string) => g.members.find(m => m.id === id)?.name ?? t.fund_word
  const catName = (c: string) => t.cats[c] ?? c

  const days = new Map<string, typeof g.expenses>()
  ;[...g.expenses].sort((a, b) => b.date.localeCompare(a.date)).forEach(e => days.set(e.date, [...(days.get(e.date) ?? []), e]))

  return (
    <>
      <section className="sum num">
        <div className="l">{t.total}</div>
        <div className="big">{money(S.total, cur, lang)}</div>
        <div className="row2">
          <div><div className="l">{t.avg}</div><div className="v">{money(S.perPerson, cur, lang)}</div></div>
          <div><div className="l">{t.settle}</div><div className={`v ${S.transfers.length ? '' : 'ok'}`}>{S.transfers.length ? t.left(S.transfers.length) : t.all_done}</div></div>
        </div>
        {g.fundEnabled && S.fundIn > 0 && (
          <div className="row2" style={{ marginTop: 12 }}>
            <div><div className="l">{t.fund_in}</div><div className="v">{money(S.fundIn, cur, lang)}</div></div>
            <div><div className="l">{t.treasurer}</div><div className="v">{g.treasurerId ? name(g.treasurerId) : t.tbd}</div></div>
          </div>
        )}
        <div style={{ display: 'flex', gap: 6, marginTop: 14, flexWrap: 'wrap' }}>
          {g.members.map((m, i) => { const [bg, fg] = colorOf(i); return (
            <span key={m.id} style={{ display: 'inline-flex', alignItems: 'center', gap: 6, background: bg, color: fg, borderRadius: 999, padding: '5px 10px 5px 6px', fontSize: 12, fontWeight: 600 }}><Avatar member={m} index={i} size={18} />{m.name}</span>
          ) })}
        </div>
      </section>

      <div className="sec">
        <div className="sh"><span>{t.list_head(g.expenses.length)}</span><button onClick={ctx.openBulk}>{t.bulk}</button></div>
        <div className="grp">
          {days.size === 0 && <div className="empty"><b>{t.empty_t}</b>{t.empty_s}</div>}
          {[...days.entries()].map(([d, arr]) => (
            <div key={d}>
              <div className="dayhead">{fmtDate(d, lang)}</div>
              {arr.map(e => {
                const base = e.amount * e.rate
                const payers = e.payers.map(p => name(p.memberId)).join(', ')
                const meta = e.kind === 'DEPOSIT'
                  ? [t.deposit, payers].join(' · ')
                  : [e.kind === 'LOAN' ? t.iou : catName(e.category), t.paid_by(payers), e.kind === 'LOAN' ? t.to_whom(name(e.participants[0])) : t.people(e.participants.length),
                    e.splitType === 'RATIO' ? t.ratio : e.splitType === 'EXACT' ? t.exact : null, e.currency !== cur ? money(e.amount, e.currency, lang) : null].filter(Boolean).join(' · ')
                return (
                  <button key={e.id} className="cell has-av" onClick={() => ctx.openExpense(e)}>
                    {e.kind === 'DEPOSIT' ? <Avatar index={0} fund /> : <Avatar member={g.members[idx(e.payers[0].memberId)]} index={idx(e.payers[0].memberId)} />}
                    <div className="tx"><span className="p">{e.title}</span><span className="s">{meta}</span></div>
                    <div className="vl num">
                      <span className={`p ${e.kind === 'DEPOSIT' ? 'pos' : ''}`}>{e.kind === 'DEPOSIT' ? '+' : ''}{money(base, cur, lang)}</span>
                      {e.kind === 'EXPENSE' && <span className="s">{t.per(money(base / (e.participants.length || 1), cur, lang))}</span>}
                    </div>
                    <span className="chev">{I.chev}</span>
                  </button>
                )
              })}
            </div>
          ))}
        </div>
      </div>
    </>
  )
}
