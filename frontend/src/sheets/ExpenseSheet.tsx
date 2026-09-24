import { useMemo, useState } from 'react'
import { api } from '../api/client'
import type { Expense, ExpenseKind, ExpenseRequest, SplitType, UUID } from '../api/types'
import type { GroupCtx } from '../pages/GroupPage'
import { useLang } from '../i18n'
import { CATS, CURS, colorOf, money, rnd, today } from '../lib/format'
import { I, Modal, Pill, Seg, useToast } from '../components/ui'

interface Draft {
  title: string; amount: string; currency: string; rate: string; kind: ExpenseKind; splitType: SplitType; category: string; date: string
  payers: { memberId: UUID; amount: string }[]; participants: UUID[]; shares: Record<UUID, string>; multi: boolean; fromTpl?: string
}

export default function ExpenseSheet({ ctx, expense, deposit, template, onClose, onSaved }: {
  ctx: GroupCtx; expense?: Expense; deposit?: boolean; template?: Expense; onClose: () => void; onSaved: () => void
}) {
  const { g, onError } = ctx
  const { lang, t } = useLang()
  const toast = useToast()
  const base = g.currency
  const all = g.members.map(m => m.id)

  const [d, setD] = useState<Draft>(() => {
    if (expense) return { title: expense.title, amount: String(expense.amount), currency: expense.currency, rate: String(expense.rate), kind: expense.kind, splitType: expense.splitType, category: expense.category, date: expense.date,
      payers: expense.payers.map(p => ({ memberId: p.memberId, amount: String(p.amount) })), participants: [...expense.participants], shares: Object.fromEntries(Object.entries(expense.shares).map(([k, v]) => [k, String(v)])), multi: expense.payers.length > 1 }
    const fresh: Draft = { title: '', amount: '', currency: base, rate: '1', kind: 'EXPENSE', splitType: 'EQUAL', category: '식비', date: today(), payers: [{ memberId: all[0], amount: '' }], participants: [...all], shares: {}, multi: false }
    if (template) return { ...fresh, payers: template.payers.map(p => ({ memberId: p.memberId, amount: '' })), participants: [...template.participants], splitType: template.splitType, shares: Object.fromEntries(Object.entries(template.shares).map(([k, v]) => [k, String(v)])), category: template.category, currency: template.currency, rate: String(template.rate), kind: template.kind, multi: template.payers.length > 1, fromTpl: template.title }
    if (deposit) return { ...fresh, kind: 'DEPOSIT', payers: all.map(id => ({ memberId: id, amount: '' })), participants: [], multi: true }
    return fresh
  })
  const up = (patch: Partial<Draft>) => setD(prev => ({ ...prev, ...patch }))

  const name = (id: string) => g.members.find(m => m.id === id)?.name ?? ''
  const color = (id: string) => colorOf(g.members.findIndex(m => m.id === id))[1]
  const amt = +d.amount || 0
  const foreign = d.currency !== base
  const payersSum = d.payers.reduce((a, p) => a + (+p.amount || 0), 0)
  const sharesSum = d.participants.reduce((a, id) => a + (+d.shares[id] || 0), 0)
  const okP = Math.abs(payersSum - amt) < 0.001, okS = Math.abs(sharesSum - amt) < 0.001
  const m = (v: number, c = d.currency) => money(v, c, lang)

  const setKind = (k: ExpenseKind) => {
    if (k === 'DEPOSIT') up({ kind: k, payers: d.payers.length ? d.payers : all.map(id => ({ memberId: id, amount: '' })), multi: true, participants: [], amount: String(d.payers.reduce((a, p) => a + (+p.amount || 0), 0) || '') })
    else if (k === 'LOAN') { const p0 = d.payers[0] ?? { memberId: all[0], amount: d.amount }; up({ kind: k, splitType: 'EQUAL', multi: false, payers: [{ ...p0, amount: d.amount }], participants: d.participants.filter(id => id !== p0.memberId).slice(0, 1) }) }
    else up({ kind: k, participants: d.participants.length ? d.participants : [...all], payers: d.payers.length ? d.payers : [{ memberId: all[0], amount: d.amount }] })
  }
  const setAmount = (v: string) => up({ amount: v, payers: !d.multi && d.payers.length === 1 ? [{ ...d.payers[0], amount: v }] : d.payers })
  const togglePayer = (id: UUID) => {
    const i = d.payers.findIndex(p => p.memberId === id)
    let payers = d.payers
    if (d.multi) { if (i >= 0) { if (payers.length > 1) payers = payers.filter(p => p.memberId !== id) } else payers = [...payers, { memberId: id, amount: '' }] }
    else payers = [{ memberId: id, amount: d.amount }]
    up({ payers, amount: d.kind === 'DEPOSIT' ? String(payers.reduce((a, p) => a + (+p.amount || 0), 0) || '') : d.amount })
  }
  const setPayerAmt = (id: UUID, v: string) => { const payers = d.payers.map(p => p.memberId === id ? { ...p, amount: v } : p); up({ payers, amount: d.kind === 'DEPOSIT' ? String(payers.reduce((a, p) => a + (+p.amount || 0), 0) || '') : d.amount }) }
  const toggleP = (id: UUID) => up({ participants: d.participants.includes(id) ? d.participants.filter(x => x !== id) : [...d.participants, id] })
  const fillRest = () => { const empty = d.participants.filter(id => !+d.shares[id]); const rest = amt - sharesSum; const tgt = empty.length ? empty : d.participants.slice(-1); const shares = { ...d.shares }; tgt.forEach(id => shares[id] = String(rnd((+shares[id] || 0) + rest / tgt.length, d.currency))); up({ shares }) }

  const save = async () => {
    if (!(amt > 0)) return toast(t.amt_req)
    if (foreign && !(+d.rate > 0)) return toast(t.rate_req)
    if (d.kind !== 'DEPOSIT' && !d.participants.length) return toast(d.kind === 'LOAN' ? t.borrower_req : t.sharers_req)
    let payers = d.payers
    if (d.kind === 'DEPOSIT') { payers = payers.filter(p => +p.amount > 0); if (!payers.length) return toast(t.dep_req) }
    else if (!d.multi && payers.length === 1) payers = [{ ...payers[0], amount: d.amount }]
    const psum = payers.reduce((a, p) => a + (+p.amount || 0), 0)
    if (Math.abs(psum - amt) > 0.001) return toast(d.kind === 'DEPOSIT' ? t.dep_sum_diff : t.pay_sum_diff)
    if (d.kind === 'EXPENSE' && d.splitType === 'EXACT' && !okS) return toast(t.share_sum_diff)
    const shares: Record<string, number> = {}
    if (d.splitType !== 'EQUAL') d.participants.forEach(id => shares[id] = d.splitType === 'RATIO' ? (+d.shares[id] || 1) : (+d.shares[id] || 0))
    const body: ExpenseRequest = {
      title: d.title.trim() || undefined, amount: amt, currency: d.currency, rate: foreign ? +d.rate : 1, kind: d.kind, splitType: d.kind === 'EXPENSE' ? d.splitType : 'EQUAL',
      category: d.category, date: d.date, payers: payers.map(p => ({ memberId: p.memberId, amount: +p.amount })), participants: d.kind === 'DEPOSIT' ? [] : d.participants, shares,
    }
    // 409 뒤에 ctx.g가 새로 읽히면 최신 버전으로 보낸다 → 충돌 안내를 본 사용자가 다시 저장하면 반영된다
    try { if (expense) await api.expenses.update(g.id, expense.id, { ...body, version: g.expenses.find(x => x.id === expense.id)?.version ?? expense.version }); else await api.expenses.add(g.id, body); onSaved() } catch (e) { onError(e) }
  }
  const remove = async () => { if (!expense) return; try { await api.expenses.remove(g.id, expense.id); onSaved() } catch (e) { onError(e) } }

  const kindOpts = useMemo<[ExpenseKind, string][]>(() => [['EXPENSE', t.k_exp], ['LOAN', t.k_iou], ...(g.fundEnabled && g.treasurerId ? [['DEPOSIT', t.k_dep] as [ExpenseKind, string]] : [])], [g.fundEnabled, t])

  return (
    <Modal title={expense ? t.e_edit : t.e_new} onClose={onClose}
      left={<button className="lt" onClick={onClose}>{t.cancel}</button>}
      right={<button className="rt" onClick={save}><b>{expense ? t.done : t.add}</b></button>}>
      <div className="frm">
        <Seg value={d.kind} options={kindOpts} onChange={setKind} />
        {d.fromTpl && <div className="suggest" style={{ marginTop: 12 }}><span>{t.from_tpl(d.fromTpl)}</span></div>}

        <div className="grp" style={{ marginTop: 16 }}>
          <div className="amt-cell num">
            <input type="number" inputMode="decimal" value={d.amount} placeholder="0" onChange={e => setAmount(e.target.value)} readOnly={d.kind === 'DEPOSIT'} autoFocus={!expense && d.kind !== 'DEPOSIT'} onWheel={e => (e.target as HTMLInputElement).blur()} />
            {d.kind === 'DEPOSIT' && <div className="hint" style={{ marginTop: 4 }}>{t.dep_auto}</div>}
            <label className="cursel">{I.down}<select value={d.currency} onChange={e => up({ currency: e.target.value, rate: e.target.value === base ? '1' : '' })}>
              {Object.keys(CURS).map(k => <option key={k} value={k}>{k} · {t.curs[k]}</option>)}</select></label>
            {!foreign && d.currency === 'KRW' && amt > 0 && amt < 1000 && <div className="hint warn" style={{ marginTop: 6 }}>{t.small_krw(amt)}</div>}
          </div>
          {foreign && <>
            <div className="cell"><label className="k">{t.rate}</label><span className="hint">1 {d.currency} =</span><input className="v num" type="number" step="any" value={d.rate} placeholder={t.rate_ph} onChange={e => up({ rate: e.target.value })} style={{ flex: 1 }} /><span className="hint">{base}</span></div>
            <div className="cell"><label className="k">{t.conv}</label><span className="v hint num" style={{ textAlign: 'right', flex: 1 }}>{+d.rate ? m(amt * +d.rate, base) : '—'}</span></div>
          </>}
          <div className="cell"><label className="k">{d.kind === 'LOAN' ? t.f_content : d.kind === 'DEPOSIT' ? t.f_memo : t.f_title}</label>
            <input className="v" value={d.title} placeholder={d.kind === 'LOAN' ? t.cash_lent : t.opt} onChange={e => up({ title: e.target.value })} /></div>
          {d.kind === 'EXPENSE' && <div className="cell"><label className="k">{t.cat}</label><select className="v" value={d.category} onChange={e => up({ category: e.target.value })}>{CATS.map(c => <option key={c} value={c}>{t.cats[c]}</option>)}</select></div>}
          <div className="cell"><label className="k">{t.date}</label><input className="v" type="date" value={d.date} onChange={e => up({ date: e.target.value })} /></div>
        </div>

        <div className="sh" style={{ marginTop: 24 }}>{d.kind === 'LOAN' ? t.lender : d.kind === 'DEPOSIT' ? t.who_paid_how : t.payer}</div>
        <div className="grp"><div className="stack">
          <div className="pills">{g.members.map(mb => <Pill key={mb.id} on={d.payers.some(p => p.memberId === mb.id)} color={color(mb.id)} label={mb.name} onClick={() => togglePayer(mb.id)} />)}</div>
          {d.multi ? <>
            {d.payers.map(p => <div key={p.memberId} className="mini"><span className="n">{name(p.memberId)}</span><input className="num" type="number" inputMode="decimal" value={p.amount} placeholder="0" onChange={e => setPayerAmt(p.memberId, e.target.value)} /></div>)}
            {d.kind !== 'DEPOSIT' && <div className={`hint ${okP ? 'good' : 'warn'} num`}>{okP ? t.sum_ok : t.sum_diff(m(payersSum), m(amt - payersSum))}</div>}
          </> : d.kind === 'EXPENSE' && <div className="suggest"><span>{t.multi_q}</span><button onClick={() => up({ multi: true })}>{t.multi}</button></div>}
        </div></div>

        {d.kind !== 'DEPOSIT' && <>
          <div className="sh" style={{ marginTop: 24 }}>{d.kind === 'LOAN' ? t.borrower : t.sharers}
            <button onClick={() => up({ participants: d.participants.length === all.length ? [] : [...all] })}>{d.participants.length === all.length ? t.desel_all : t.sel_all}</button></div>
          <div className="grp"><div className="stack">
            <div className="pills">{g.members.map(mb => <Pill key={mb.id} on={d.participants.includes(mb.id)} color={color(mb.id)} label={mb.name} onClick={() => toggleP(mb.id)} />)}</div>
            {d.kind === 'EXPENSE' && <>
              <Seg value={d.splitType} options={[['EQUAL', t.s_equal], ['RATIO', t.s_ratio], ['EXACT', t.s_exact]]} onChange={v => up({ splitType: v })} />
              {d.splitType === 'EQUAL' && <div className="hint num">{d.participants.length ? t.eq_hint(d.participants.length, m(amt / d.participants.length)) : t.pick_sharers}</div>}
              {d.splitType === 'RATIO' && <>{d.participants.map(id => <div key={id} className="mini"><span className="n">{name(id)} <small className="num">{sharesSum ? m(amt * (+d.shares[id] || 0) / sharesSum) : ''}</small></span><input className="num" type="number" inputMode="decimal" value={d.shares[id] ?? '1'} onChange={e => up({ shares: { ...d.shares, [id]: e.target.value } })} /></div>)}<div className="hint">{t.ratio_hint}</div></>}
              {d.splitType === 'EXACT' && <>{d.participants.map(id => <div key={id} className="mini"><span className="n">{name(id)}</span><input className="num" type="number" inputMode="decimal" value={d.shares[id] ?? ''} placeholder="0" onChange={e => up({ shares: { ...d.shares, [id]: e.target.value } })} /></div>)}
                <div className={`hint ${okS ? 'good' : 'warn'} num`}>{okS ? t.shares_ok : <>{t.shares_sum(m(sharesSum))}<button className="link" onClick={fillRest}>{t.fill_rest}</button></>}</div></>}
            </>}
          </div></div>
        </>}

        {expense && <div className="grp" style={{ marginTop: 24 }}>
          {expense.kind !== 'DEPOSIT' && <button className="cell" onClick={() => { onClose(); ctx.openExpense(undefined, { template: expense }) }}>
            <span className="av" style={{ background: 'var(--fill)', color: 'var(--label2)' }}>{I.copy}</span><div className="tx"><span className="p">{t.same_tpl}</span><span className="s">{t.same_tpl_s}</span></div><span className="chev">{I.chev}</span></button>}
          <button className="cell destr" style={{ justifyContent: 'center' }} onClick={remove}>{t.del_exp}</button>
        </div>}
      </div>
    </Modal>
  )
}
