import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import type { Member } from '../api/types'
import { colorOf } from '../lib/format'

/* ---------- 아이콘 (단색 선 아이콘) ---------- */
const P = (d: string, extra?: ReactNode) => (
  <svg className="i" viewBox="0 0 24 24"><path d={d} />{extra}</svg>
)
export const I = {
  list: <svg className="i" viewBox="0 0 24 24"><path d="M8 6h12M8 12h12M8 18h12" /><circle cx="4" cy="6" r="1" fill="currentColor" /><circle cx="4" cy="12" r="1" fill="currentColor" /><circle cx="4" cy="18" r="1" fill="currentColor" /></svg>,
  people: <svg className="i" viewBox="0 0 24 24"><circle cx="9" cy="8" r="3.5" /><path d="M2.5 19.5c0-3.4 2.9-5.7 6.5-5.7s6.5 2.3 6.5 5.7" /><circle cx="17" cy="9" r="2.6" /><path d="M16.3 13.8c3 0 5.2 1.9 5.2 4.6" /></svg>,
  settle: P('M4 8h15M15 4l4 4-4 4M20 16H5M9 12l-4 4 4 4'),
  receipt: <svg className="i" viewBox="0 0 24 24"><path d="M6 3h12v18l-3-2-3 2-3-2-3 2z" /><path d="M9 8.5h6M9 12.5h6" /></svg>,
  chev: P('M9 6l6 6-6 6'), down: P('M6 9l6 6 6-6'), plus: P('M12 5v14M5 12h14'), check: P('M5 12.5l4.5 4.5L19 7'), arrow: P('M5 12h14M13 6l6 6-6 6'),
  fund: <svg className="i" viewBox="0 0 24 24" style={{ fontSize: 18 }}><rect x="3" y="7" width="18" height="12" rx="3" /><path d="M3 11h18M8 15h3" /></svg>,
  copy: <svg className="i" viewBox="0 0 24 24"><rect x="8" y="8" width="12" height="12" rx="2" /><path d="M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2" /></svg>,
  image: <svg className="i" viewBox="0 0 24 24"><rect x="3" y="5" width="18" height="14" rx="3" /><circle cx="9" cy="10" r="1.6" /><path d="M21 16l-5-5-8 8" /></svg>,
}

/* ---------- 아바타 ---------- */
export function Avatar({ member, index, size, fund }: { member?: Member; index: number; size?: number; fund?: boolean }) {
  const [bg, fg] = fund ? ['#EDEDE8', '#5C5D57'] : colorOf(index)
  const style: React.CSSProperties = { background: bg, color: fg, ...(size ? { width: size, height: size, fontSize: Math.round(size * 0.42) } : {}) }
  return <span className="av" style={style}>{fund ? I.fund : (member?.name[0] ?? '?')}</span>
}

/* ---------- 세그먼트 컨트롤 ---------- */
export function Seg<T extends string>({ value, options, onChange, style }: { value: T; options: [T, string][]; onChange: (v: T) => void; style?: React.CSSProperties }) {
  return (
    <div className="segc" style={style}>
      {options.map(([k, l]) => <button key={k} className={value === k ? 'on' : ''} onClick={() => onChange(k)}>{l}</button>)}
    </div>
  )
}

/* ---------- 알약 토글 ---------- */
export function Pill({ on, color, label, onClick }: { on: boolean; color: string; label: string; onClick: () => void }) {
  return (
    <button className={`pill ${on ? 'on' : ''}`} onClick={onClick}>
      <span className="dot" style={{ background: on ? 'rgba(255,255,255,.8)' : color }} />{label}
    </button>
  )
}

/* ---------- 바텀시트 모달 ---------- */
export function Modal({ children, onClose, title, left, right }: { children: ReactNode; onClose: () => void; title: string; left?: ReactNode; right?: ReactNode }) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKey); return () => window.removeEventListener('keydown', onKey)
  }, [onClose])
  return (
    <div className="mbg" onClick={e => { if (e.target === e.currentTarget) onClose() }}>
      <div className="modal">
        <div className="bar">
          {left ?? <span className="lt" style={{ width: 60 }} />}
          <span className="ct">{title}</span>
          {right ?? <button className="rt" onClick={onClose}><b>닫기</b></button>}
        </div>
        {children}
      </div>
    </div>
  )
}

/* ---------- 토스트 ---------- */
const ToastCtx = createContext<(msg: string) => void>(() => {})
export const useToast = () => useContext(ToastCtx)
export function ToastProvider({ children }: { children: ReactNode }) {
  const [msg, setMsg] = useState<string | null>(null)
  const timer = useRef<number | undefined>(undefined)
  const show = useCallback((m: string) => {
    setMsg(m); window.clearTimeout(timer.current); timer.current = window.setTimeout(() => setMsg(null), 1800)
  }, [])
  return (
    <ToastCtx.Provider value={show}>
      {children}
      {msg && <div className="toast">{msg}</div>}
    </ToastCtx.Provider>
  )
}
