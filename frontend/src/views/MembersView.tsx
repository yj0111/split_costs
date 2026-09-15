import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../api/client'
import type { Member } from '../api/types'
import type { GroupCtx } from '../pages/GroupPage'
import { useLang } from '../i18n'
import { money, signed } from '../lib/format'
import { copyText } from '../lib/receipt'
import { Avatar, I, Modal, useToast } from '../components/ui'

export default function MembersView({ ctx, onGroupsChanged }: { ctx: GroupCtx; onGroupsChanged: () => Promise<void> }) {
  const { g, reload, onError } = ctx
  const { lang, t } = useLang()
  const toast = useToast()
  const navigate = useNavigate()
  const S = g.summary, cur = g.currency
  const [newName, setNewName] = useState('')
  const [menu, setMenu] = useState<Member | null>(null)
  const [pickKeeper, setPickKeeper] = useState(false)
  const name = (id: string) => g.members.find(m => m.id === id)?.name ?? ''

  const run = async (fn: () => Promise<unknown>) => { try { await fn(); await reload() } catch (e) { onError(e) } }

  const addMember = async (e: React.FormEvent) => { e.preventDefault(); const v = newName.trim(); if (!v) return; await run(() => api.members.add(g.id, v)); setNewName('') }
  const toggleFund = async () => {
    if (g.fundEnabled) { await run(() => api.groups.update(g.id, { fundEnabled: false })); return }
    await run(() => api.groups.update(g.id, { fundEnabled: true })); if (!g.treasurerId) setPickKeeper(true)
  }
  const rename = async (m: Member) => { const v = prompt(t.rename_p, m.name); if (v && v.trim()) await run(() => api.members.rename(g.id, m.id, v.trim())); setMenu(null) }
  const remove = async (m: Member) => { setMenu(null); await run(() => api.members.remove(g.id, m.id)) }
  const deleteGroup = async () => { if (!confirm(t.g_leave_confirm)) return; try { await api.groups.remove(g.id); await onGroupsChanged(); navigate('/') } catch (e) { onError(e) } }

  return (
    <>
      <div className="sec">
        <div className="sh"><span>{t.members(g.members.length)}</span></div>
        <div className="grp">
          {g.members.map((m, i) => { const n = S.net[m.id] ?? 0; return (
            <div key={m.id} className="cell has-av"><Avatar member={m} index={i} />
              <div className="tx">
                <span className="p">{m.name}{m.isMe && <span className="metag">{t.me}</span>}{m.linked && !m.isMe && <span className="hint"> · {t.linked}</span>}</span>
                <span className="s num wrap">{t.paid_amt} {money(S.paid[m.id] ?? 0, cur, lang)} · {t.spent_amt} {money(S.owed[m.id] ?? 0, cur, lang)}</span>
              </div>
              <div className="vl num"><span className={`p ${n > 0 ? 'pos' : n < 0 ? 'neg' : ''}`}>{signed(n, cur, lang)}</span><span className="s">{n > 0 ? t.recv : n < 0 ? t.send : t.settled}</span></div>
              <button className="more" onClick={() => setMenu(m)} aria-label="more">···</button>
            </div>
          ) })}
          <form className="cell has-av" onSubmit={addMember}>
            <span className="av" style={{ background: 'var(--fill)', color: 'var(--label2)' }}>{I.plus}</span>
            <input className="v" placeholder={t.name_ph} value={newName} onChange={e => setNewName(e.target.value)} style={{ textAlign: 'left', flex: 1 }} />
            <button className="link" type="submit">{t.add}</button>
          </form>
        </div>
        <p className="footnote">{t.mem_note}</p>
      </div>

      <div className="sec">
        <div className="sh"><span>{t.fund}</span><span>{t.fund_hint}</span></div>
        <div className="grp">
          <div className="cell"><div className="tx"><span className="p">{t.fund_use}</span></div><button className={`sw ${g.fundEnabled ? 'on' : ''}`} onClick={toggleFund} aria-label={t.fund_use}><i /></button></div>
          {g.fundEnabled && <>
            <button className="cell has-av" onClick={() => setPickKeeper(true)}>
              {g.treasurerId ? <Avatar member={g.members.find(m => m.id === g.treasurerId)} index={g.members.findIndex(m => m.id === g.treasurerId)} /> : <span className="av" style={{ background: 'var(--fill)', color: 'var(--label2)' }}>?</span>}
              <div className="tx"><span className="p">{t.treasurer} {g.treasurerId ? name(g.treasurerId) : t.treasurer_pick}</span><span className="s">{t.treasurer_s}</span></div><span className="chev">{I.chev}</span>
            </button>
            <div className="cell"><div className="tx"><span className="p">{t.fund_in}</span><span className="s num">{t.deposits(g.expenses.filter(e => e.kind === 'DEPOSIT').length)}</span></div><div className="vl num"><span className="p">{money(S.fundIn, cur, lang)}</span></div></div>
            <button className="cell" onClick={() => { if (!g.treasurerId) { toast(t.treasurer_first); setPickKeeper(true); return } ctx.openExpense(undefined, { kind: 'DEPOSIT' }) }}>
              <span className="av" style={{ background: 'var(--fill)', color: 'var(--label2)' }}>{I.plus}</span><div className="tx"><span className="p">{t.dep_add}</span><span className="s">{t.dep_add_s}</span></div><span className="chev">{I.chev}</span>
            </button>
          </>}
        </div>
        {g.fundEnabled && <p className="footnote">{t.fund_note}</p>}
      </div>

      <div className="sec">
        <div className="sh"><span>{t.invite}</span></div>
        <div className="grp">
          <div className="cell"><span className="invitecode">{g.inviteUrl.replace(/^https?:\/\//, '')}</span>
            <button className="link" onClick={async () => toast((await copyText(g.inviteUrl)) ? t.link_copied : t.cant_copy)}>{t.copy_link}</button></div>
          <div className="cell"><div className="tx"><span className="s wrap" style={{ marginTop: 0 }}>{t.invite_s}</span></div>
            {g.role === 'OWNER' && <button className="link" onClick={() => run(() => api.groups.rotateInvite(g.id))}>{t.rotate}</button>}</div>
        </div>
      </div>

      {g.role === 'OWNER' && <div className="sec"><div className="grp"><button className="cell destr" style={{ justifyContent: 'center' }} onClick={deleteGroup}>{t.g_leave}</button></div></div>}

      {menu && (
        <Modal title={menu.name} onClose={() => setMenu(null)}>
          <div className="grp" style={{ marginTop: 8 }}>
            <button className="cell" onClick={() => rename(menu)}><div className="tx"><span className="p">{t.rename}</span></div></button>
            <button className="cell destr" onClick={() => remove(menu)}><div className="tx"><span className="p">{t.del_member}</span></div></button>
          </div>
        </Modal>
      )}
      {pickKeeper && (
        <Modal title={t.who_treasurer} onClose={() => setPickKeeper(false)}>
          <p className="footnote" style={{ padding: '0 4px 10px' }}>{t.treasurer_note}</p>
          <div className="grp">
            {g.members.map((m, i) => (
              <button key={m.id} className="cell has-av" onClick={async () => { setPickKeeper(false); await run(() => api.groups.update(g.id, { treasurerId: m.id })) }}>
                <Avatar member={m} index={i} /><div className="tx"><span className="p">{m.name}</span></div>{g.treasurerId === m.id && <span className="pos">{I.check}</span>}
              </button>
            ))}
          </div>
        </Modal>
      )}
    </>
  )
}
