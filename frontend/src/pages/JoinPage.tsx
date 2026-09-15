import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { api, HttpError } from '../api/client'
import type { InvitePreview } from '../api/types'
import { useLang } from '../i18n'
import { Avatar, I } from '../components/ui'

/** 초대 링크 입장: 기존 이름 이어받기 또는 새 이름으로 참여 */
export default function JoinPage({ onJoined }: { onJoined: (groupId: string) => void }) {
  const { code = '' } = useParams()
  const { t } = useLang()
  const [preview, setPreview] = useState<InvitePreview | null>(null)
  const [err, setErr] = useState<string | null>(null)
  const [name, setName] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => { api.invites.preview(code).then(setPreview).catch(() => setErr(t.join_bad)) }, [code, t.join_bad])

  const join = async (body: { memberId?: string; name?: string }) => {
    setBusy(true); setErr(null)
    try { const g = await api.invites.join(code, body); onJoined(g.id) }
    catch (e) { setErr(e instanceof HttpError ? e.body.message : t.offline) }
    finally { setBusy(false) }
  }

  if (err && !preview) return <div className="center"><b style={{ color: 'var(--label)' }}>{err}</b></div>
  if (!preview) return <div className="center">{t.loading}</div>

  return (
    <div className="ob" style={{ minHeight: 'auto' }}>
      <div className="obtop"><span /><span /></div>
      <div className="obtxt" style={{ paddingTop: 20 }}><div className="hint" style={{ marginBottom: 6 }}>{t.join_title}</div><h1>{preview.name}</h1><p>{t.people(preview.memberCount)}</p></div>
      <div className="sh" style={{ marginTop: 28 }}>{t.join_pick}</div>
      <div className="grp">
        {preview.members.map((m, i) => (
          <button key={m.id} className="cell has-av" disabled={busy || (m.linked && !m.isMe)} onClick={() => join({ memberId: m.id })} style={{ opacity: m.linked && !m.isMe ? .45 : 1 }}>
            <Avatar member={m} index={i} /><div className="tx"><span className="p">{m.name}</span>{m.linked && <span className="s">{t.join_taken}</span>}</div><span className="chev">{I.chev}</span>
          </button>
        ))}
      </div>
      <div className="sh" style={{ marginTop: 24 }}>{t.join_new}</div>
      <div className="grp"><form className="cell" onSubmit={e => { e.preventDefault(); if (name.trim()) join({ name: name.trim() }) }}>
        <input className="v" placeholder={t.join_new_ph} value={name} onChange={e => setName(e.target.value)} style={{ textAlign: 'left', flex: 1 }} />
        <button className="link" type="submit" disabled={busy || !name.trim()}>{t.join_btn}</button>
      </form></div>
      {err && <div className="err">{err}</div>}
    </div>
  )
}
