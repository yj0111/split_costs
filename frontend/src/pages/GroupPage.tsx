import { useCallback, useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { api, HttpError } from '../api/client'
import type { Expense, GroupDetail, GroupSummary, SettleMode } from '../api/types'
import { useLang } from '../i18n'
import { fmtDate } from '../lib/format'
import { I, useToast } from '../components/ui'
import ExpensesView from '../views/ExpensesView'
import MembersView from '../views/MembersView'
import SettleView from '../views/SettleView'
import ReceiptView from '../views/ReceiptView'
import ExpenseSheet from '../sheets/ExpenseSheet'
import BulkSheet from '../sheets/BulkSheet'

type Tab = 'exp' | 'mem' | 'set' | 'rcp'

export interface GroupCtx {
  g: GroupDetail
  reload: () => Promise<void>
  mode: SettleMode
  setMode: (m: SettleMode) => void
  openExpense: (e?: Expense, opts?: { kind?: 'DEPOSIT'; template?: Expense }) => void
  openBulk: () => void
  onError: (e: unknown) => void
}

export default function GroupPage({ groups, onGroupsChanged, onCreate, onOpened }: {
  groups: GroupSummary[]; onGroupsChanged: () => Promise<void>; onCreate: () => void; onOpened: (id: string) => void
}) {
  const { id = '' } = useParams()
  const navigate = useNavigate()
  const { lang, t, setLang } = useLang()
  const toast = useToast()
  const [g, setG] = useState<GroupDetail | null>(null)
  const [tab, setTab] = useState<Tab>('exp')
  const [mode, setMode] = useState<SettleMode>('MIN')
  const [sheet, setSheet] = useState<null | { kind: 'expense'; expense?: Expense; deposit?: boolean; template?: Expense } | { kind: 'bulk' }>(null)

  const toastError = useCallback((e: unknown) => toast(e instanceof HttpError ? e.body.message : t.offline), [toast, t.offline])

  const reload = useCallback(async () => {
    try { setG(await api.groups.get(id, mode)) } catch (e) { if (e instanceof HttpError && (e.status === 404 || e.status === 403)) navigate('/'); else toastError(e) }
  }, [id, mode, navigate, toastError])

  // 409(다른 사람이 먼저 수정)면 메시지를 보여주고 최신 내용을 다시 읽는다. 시트는 열어 둬서 입력한 값을 잃지 않게 한다.
  const onError = useCallback((e: unknown) => { toastError(e); if (e instanceof HttpError && e.status === 409) reload() }, [toastError, reload])

  useEffect(() => { onOpened(id); reload() }, [id, mode, reload, onOpened])
  useEffect(() => api.subscribe(id, reload), [id, reload])

  if (!g) return <div className="center">{t.loading}</div>

  const ctx: GroupCtx = {
    g, reload, mode, setMode, onError,
    openExpense: (e, opts) => { if (!g.members.length) { toast(t.add_member_first); setTab('mem'); return } setSheet({ kind: 'expense', expense: e, deposit: opts?.kind === 'DEPOSIT', template: opts?.template }) },
    openBulk: () => { if (!g.members.length) { toast(t.add_member_first); setTab('mem'); return } setSheet({ kind: 'bulk' }) },
  }
  const TITLES: Record<Tab, string> = { exp: t.tab_exp, mem: t.tab_mem, set: t.tab_set, rcp: t.title_rcp }
  const period = `${g.startDate ? fmtDate(g.startDate, lang) : ''}${g.endDate ? ' – ' + fmtDate(g.endDate, lang) : ''}`

  return (
    <div className="app">
      <header className="bar">
        <div className="lt">
          <label className="gswitch"><span className="gname">{g.name}</span>{I.down}
            <select value={g.id} onChange={e => e.target.value === '__new' ? onCreate() : navigate(`/g/${e.target.value}`)} aria-label="group">
              {groups.map(x => <option key={x.id} value={x.id}>{x.name}</option>)}
              <option value="__new">{t.new_group}</option>
            </select>
          </label>
        </div>
        <div className="rt">
          <button className="langbtn" onClick={() => setLang(lang === 'ko' ? 'en' : 'ko')}>{t.lang_btn}</button>
          {tab === 'exp' && <button className="circ" onClick={() => ctx.openExpense()} aria-label={t.add_expense}>{I.plus}</button>}
        </div>
      </header>
      <h1 className="ltitle">{TITLES[tab]}</h1>
      <div className="subtitle">{g.name} · {period} · {t.people(g.members.length)}</div>

      {tab === 'exp' && <ExpensesView ctx={ctx} />}
      {tab === 'mem' && <MembersView ctx={ctx} onGroupsChanged={onGroupsChanged} />}
      {tab === 'set' && <SettleView ctx={ctx} />}
      {tab === 'rcp' && <ReceiptView ctx={ctx} />}

      <nav className="tabs"><div className="tabs-in">
        {([['exp', I.list, t.tab_exp], ['mem', I.people, t.tab_mem], ['set', I.settle, t.tab_set], ['rcp', I.receipt, t.tab_rcp]] as [Tab, JSX.Element, string][]).map(([k, icon, l]) => (
          <button key={k} className={tab === k ? 'on' : ''} onClick={() => { setTab(k); window.scrollTo({ top: 0 }) }}>{icon}{l}</button>
        ))}
      </div></nav>

      {sheet?.kind === 'expense' && <ExpenseSheet ctx={ctx} expense={sheet.expense} deposit={sheet.deposit} template={sheet.template} onClose={() => setSheet(null)} onSaved={() => { setSheet(null); setTab('exp'); reload() }} />}
      {sheet?.kind === 'bulk' && <BulkSheet ctx={ctx} onClose={() => setSheet(null)} onSaved={n => { setSheet(null); toast(t.bulk_added(n)); reload() }} />}
    </div>
  )
}
