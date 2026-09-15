import { useState } from 'react'
import { useLang } from '../i18n'
import { I } from '../components/ui'

const Icon = ({ size }: { size: number }) => (
  <svg viewBox="0 0 1024 1024" width={size} height={size} style={{ borderRadius: size * 0.23, boxShadow: '0 24px 48px -22px rgba(62,156,139,.6)' }}>
    <rect width="1024" height="1024" rx="230" fill="#3E9C8B" />
    <path d="M272,326 L752,326 L752,860 L725,886 L699,860 L672,886 L645,860 L619,886 L592,860 L565,886 L539,860 L512,886 L485,860 L459,886 L432,860 L405,886 L379,860 L352,886 L325,860 L299,886 L272,860 Z" fill="#FFFDF9" />
    <rect x="336" y="400" width="250" height="28" rx="14" fill="#1E1F1C" opacity=".18" /><rect x="336" y="470" width="190" height="28" rx="14" fill="#1E1F1C" opacity=".18" /><rect x="336" y="540" width="220" height="28" rx="14" fill="#1E1F1C" opacity=".18" />
    <rect x="336" y="640" width="352" height="3" fill="#1E1F1C" opacity=".35" /><rect x="336" y="672" width="150" height="34" rx="17" fill="#1E1F1C" opacity=".85" /><rect x="518" y="672" width="170" height="34" rx="17" fill="#3E9C8B" />
    <rect x="200" y="236" width="624" height="96" rx="48" fill="#1E1F1C" />
  </svg>
)

const TINTS: [string, string, string, string][] = [['철', '#DCEBFF', '#2F62B3', '철수'], ['영', '#DDF2E6', '#2E7D5B', '영희'], ['민', '#FFE9D9', '#B3602A', '민수'], ['지', '#EDE4FF', '#6A4BB8', '지우']]

export default function Onboarding({ skipIntro, onCreate, onJoin }: { skipIntro: boolean; onCreate: () => void; onJoin: (code: string) => void }) {
  const { lang, t, setLang } = useLang()
  const [idx, setIdx] = useState(skipIntro ? t.ob.length - 1 : 0)
  const [joinOpen, setJoinOpen] = useState(false)
  const [joinCode, setJoinCode] = useState('')
  const last = idx >= t.ob.length - 1
  const LangBtn = <button className="langbtn" onClick={() => setLang(lang === 'ko' ? 'en' : 'ko')}>{t.lang_btn}</button>

  const submitJoin = () => {
    const code = joinCode.trim().split('/').filter(Boolean).pop() ?? ''
    if (code) onJoin(code)
  }

  if (skipIntro) {
    return (
      <div className="ob">
        <div className="obtop">{LangBtn}<span /></div>
        <div className="obart"><div className="obicon"><Icon size={96} /></div></div>
        <div className="obtxt"><h1>{t.start_t}</h1><p>{t.start_s}</p></div>
        <div style={{ height: 22 }} />
        {joinOpen
          ? <div style={{ display: 'flex', gap: 8, marginBottom: 10 }}><input className="in" autoFocus placeholder={t.ob_join_ph} value={joinCode} onChange={e => setJoinCode(e.target.value)} onKeyDown={e => e.key === 'Enter' && submitJoin()} style={{ flex: 1, border: 0, borderRadius: 999, background: 'var(--card)', padding: '0 18px', height: 54, fontSize: 15 }} /><button className="btn" style={{ width: 'auto', padding: '0 20px' }} onClick={submitJoin}>{t.join_btn}</button></div>
          : <button className="btn sec" style={{ marginBottom: 10 }} onClick={() => setJoinOpen(true)}>{t.ob_join}</button>}
        <button className="btn" onClick={onCreate}>{t.ob_new}</button>
      </div>
    )
  }

  const [h, p] = t.ob[idx]
  const arts = [
    <div className="obicon"><Icon size={120} /><div className="obname">정산타임</div></div>,
    <div className="obpills">
      {TINTS.slice(0, 3).map(([c, bg, fg, n]) => <span key={n} className="obpill"><span style={{ background: bg, color: fg }}>{c}</span>{n}</span>)}
      <div className="obadd"><span className="av" style={{ background: 'var(--fill)', color: 'var(--label2)' }}>{I.plus}</span><span style={{ flex: 1 }}>지우<i className="caret" /></span><span className="link">{t.add}</span></div>
    </div>,
    <div className="obcard">
      <div className="hint">흑돼지 저녁</div>
      <div className="num" style={{ fontSize: 36, fontWeight: 700, letterSpacing: '-.03em', margin: '2px 0 14px' }}>128,000<span style={{ fontSize: 18, fontWeight: 600 }}>원</span></div>
      <div className="hint" style={{ marginBottom: 8 }}>{t.payer}</div>
      <div className="pills" style={{ marginBottom: 14 }}>{TINTS.map(([, , , n], i) => <span key={n} className={`pill ${i === 1 ? 'on' : ''}`} style={{ fontSize: 13, padding: '7px 11px' }}>{n}</span>)}</div>
      <div className="hint" style={{ marginBottom: 8 }}>{t.sharers}</div>
      <div className="pills">{TINTS.map(([, , , n]) => <span key={n} className="pill on" style={{ fontSize: 13, padding: '7px 11px' }}>{n}</span>)}</div>
    </div>,
    <div className="obrcp"><div className="slot" style={{ margin: '0 6px 6px' }} />
      <div className="sheetp" style={{ padding: '16px 20px 18px', marginTop: 0, fontSize: 13 }}>
        <div className="t" style={{ fontSize: 17 }}>{t.title_rcp}</div><div className="dash" />
        <div className="kv"><span>흑돼지 저녁</span><span className="num">128,000원</span></div><div className="kv"><span>숙소 2박</span><span className="num">320,000원</span></div><div className="kv"><span>렌터카</span><span className="num">150,000원</span></div>
        <div className="solid" /><div className="kv tot" style={{ fontSize: 16 }}><span>{t.total}</span><span className="num">691,500원</span></div><div className="dash" /><h4>{t.send_these}</h4>
        <div className="kv pay" style={{ fontSize: 15 }}><span>영희<span className="arr">→</span>철수</span><span className="num">38,167원</span></div>
        <div className="kv pay" style={{ fontSize: 15 }}><span>민수<span className="arr">→</span>철수</span><span className="num">18,666원</span></div>
        <div className="kv pay" style={{ fontSize: 15 }}><span>민수<span className="arr">→</span>지우</span><span className="num">8,000원</span></div>
      </div></div>,
    <div className="obicon"><div className="obavs">{TINTS.map(([c, bg, fg]) => <span key={c} style={{ background: bg, color: fg }}>{c}</span>)}</div>
      <div className="obadd" style={{ width: '100%' }}><span className="invitecode">jeongsantime.app/join/k7m2p9</span><span className="link">{t.copy_link}</span></div></div>,
  ]

  return (
    <div className="ob">
      <div className="obtop">{LangBtn}{idx > 0 && !last ? <button className="hint" onClick={() => setIdx(t.ob.length - 1)}>{t.ob_skip}</button> : <span />}</div>
      <div className="obart">{arts[idx]}</div>
      <div className="obtxt"><h1 dangerouslySetInnerHTML={{ __html: h }} /><p dangerouslySetInnerHTML={{ __html: p }} /></div>
      <div className="obdots">{t.ob.map((_, i) => <i key={i} className={i === idx ? 'on' : ''} />)}</div>
      {last ? <>
        {joinOpen
          ? <div style={{ display: 'flex', gap: 8, marginBottom: 10 }}><input autoFocus placeholder={t.ob_join_ph} value={joinCode} onChange={e => setJoinCode(e.target.value)} onKeyDown={e => e.key === 'Enter' && submitJoin()} style={{ flex: 1, border: 0, borderRadius: 999, background: 'var(--card)', padding: '0 18px', height: 54, fontSize: 15 }} /><button className="btn" style={{ width: 'auto', padding: '0 20px' }} onClick={submitJoin}>{t.join_btn}</button></div>
          : <button className="btn sec" style={{ marginBottom: 10 }} onClick={() => setJoinOpen(true)}>{t.ob_join}</button>}
        <button className="btn" onClick={onCreate}>{t.ob_new}</button>
      </> : <button className="btn" onClick={() => setIdx(idx + 1)}>{idx === 0 ? t.ob_start : t.ob_next}</button>}
    </div>
  )
}
