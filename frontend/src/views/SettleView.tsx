import { api } from '../api/client'
import type { GroupCtx } from '../pages/GroupPage'
import { useLang } from '../i18n'
import { fmtDate, money, signed, today } from '../lib/format'
import { Avatar, I, Seg, useToast } from '../components/ui'

export default function SettleView({ ctx }: { ctx: GroupCtx }) {
  const { g, reload, mode, setMode, onError } = ctx
  const { lang, t } = useLang()
  const toast = useToast()
  const S = g.summary, cur = g.currency
  const idx = (id: string) => g.members.findIndex(m => m.id === id)
  const name = (id: string) => g.members.find(m => m.id === id)?.name ?? ''
  const max = Math.max(1, ...Object.values(S.net).map(Math.abs))

  const markDone = async (tr: { fromMemberId: string; toMemberId: string; amount: number }) => {
    try { await api.settlements.add(g.id, { ...tr, date: today() }); toast(t.done_toast(name(tr.fromMemberId), name(tr.toMemberId))); await reload() } catch (e) { onError(e) }
  }
  const undo = async (sid: string) => { try { await api.settlements.remove(g.id, sid); await reload() } catch (e) { onError(e) } }

  return (
    <>
      <div className="sec">
        <div className="sh"><span>{t.balance}</span><span>{t.bal_hint}</span></div>
        <div className="grp bal num">
          {g.members.map((m, i) => { const v = S.net[m.id] ?? 0; return (
            <div key={m.id} className="cell has-av"><Avatar member={m} index={i} />
              <div className="tx"><span className="p">{m.name}</span><div className="bar2"><i style={{ left: 0, width: `${Math.abs(v) / max * 100}%`, background: v >= 0 ? 'var(--blue)' : 'var(--red)' }} /></div></div>
              <div className="vl"><span className={`p ${v > 0 ? 'pos' : v < 0 ? 'neg' : ''}`}>{signed(v, cur, lang)}</span></div>
            </div>
          ) })}
        </div>
      </div>

      <div className="sec">
        <div className="sh"><span>{t.how}</span><Seg value={mode} options={[['MIN', t.min], ['DIRECT', t.direct]]} onChange={setMode} style={{ width: 190 }} /></div>
        <div className="grp">
          {S.transfers.length === 0 && <div className="empty"><b>{t.all_settled_t}</b>{t.all_settled_s}</div>}
          {S.transfers.map((tr, i) => (
            <div key={i} className="cell has-av"><Avatar member={g.members[idx(tr.fromMemberId)]} index={idx(tr.fromMemberId)} />
              <div className="tx"><span className="p">{name(tr.fromMemberId)} <span className="hint">{I.arrow}</span> {name(tr.toMemberId)}</span>
                <span className="s">{g.treasurerId === tr.fromMemberId && S.fundIn > 0 ? t.tr_fund : mode === 'MIN' ? t.tr_min : t.tr_direct}</span></div>
              <div className="vl num"><span className="p">{money(tr.amount, cur, lang)}</span></div>
              <button className="chk" onClick={() => markDone(tr)} aria-label="done">{I.check}</button>
            </div>
          ))}
        </div>
        <p className="footnote">{t.settle_note}</p>
      </div>

      {g.settlements.length > 0 && (
        <div className="sec">
          <div className="sh"><span>{t.done_head(g.settlements.length)}</span></div>
          <div className="grp">
            {g.settlements.map(s => (
              <div key={s.id} className="cell has-av done"><span className="av">{I.check}</span>
                <div className="tx"><span className="p">{name(s.fromMemberId)} <span className="hint">{I.arrow}</span> {name(s.toMemberId)}</span><span className="s">{fmtDate(s.date, lang)}</span></div>
                <div className="vl num"><span className="p">{money(s.amount, cur, lang)}</span></div>
                <button className="link" style={{ fontSize: 14 }} onClick={() => undo(s.id)}>{t.undo}</button>
              </div>
            ))}
          </div>
        </div>
      )}
    </>
  )
}
