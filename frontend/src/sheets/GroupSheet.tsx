import { useState } from 'react'
import { api, HttpError } from '../api/client'
import type { GroupDetail } from '../api/types'
import { useLang } from '../i18n'
import { CURS, today } from '../lib/format'
import { Modal, useToast } from '../components/ui'

export default function GroupSheet({ onClose, onCreated }: { onClose: () => void; onCreated: (g: GroupDetail) => void }) {
  const { t } = useLang()
  const toast = useToast()
  const [name, setName] = useState('')
  const [currency, setCurrency] = useState('KRW')
  const [start, setStart] = useState(today())
  const [end, setEnd] = useState('')
  const [members, setMembers] = useState('')
  const [busy, setBusy] = useState(false)

  const save = async () => {
    if (!name.trim()) return toast(t.g_name_req)
    setBusy(true)
    try {
      const memberNames = [...new Set(members.split(/[\s,]+/).map(s => s.trim()).filter(Boolean))]
      onCreated(await api.groups.create({ name: name.trim(), currency, startDate: start || undefined, endDate: end || undefined, memberNames }))
    } catch (e) { toast(e instanceof HttpError ? e.body.message : t.offline) } finally { setBusy(false) }
  }

  return (
    <Modal title={t.g_new} onClose={onClose} left={<button className="lt" onClick={onClose}>{t.cancel}</button>} right={<button className="rt" disabled={busy} onClick={save}><b>{t.create}</b></button>}>
      <div className="frm">
        <div className="grp">
          <div className="cell"><label className="k" htmlFor="gname">{t.g_name}</label><input className="v" id="gname" autoFocus value={name} placeholder={t.g_name_ph} onChange={e => setName(e.target.value)} /></div>
          <div className="cell"><label className="k" htmlFor="gcur">{t.g_cur}</label><select className="v" id="gcur" value={currency} onChange={e => setCurrency(e.target.value)}>{Object.keys(CURS).map(k => <option key={k} value={k}>{k} {t.curs[k]}</option>)}</select></div>
          <div className="cell"><label className="k" htmlFor="gstart">{t.g_start}</label><input className="v" type="date" id="gstart" value={start} onChange={e => setStart(e.target.value)} /></div>
          <div className="cell"><label className="k" htmlFor="gend">{t.g_end}</label><input className="v" type="date" id="gend" value={end} onChange={e => setEnd(e.target.value)} /></div>
        </div>
        <div className="sh" style={{ marginTop: 24 }}>{t.g_members}</div>
        <div className="grp"><div className="cell"><input className="v" value={members} placeholder={t.g_mem_ph} onChange={e => setMembers(e.target.value)} onKeyDown={e => e.key === 'Enter' && save()} style={{ textAlign: 'left' }} /></div></div>
        <p className="footnote">{t.g_note}</p>
      </div>
    </Modal>
  )
}
