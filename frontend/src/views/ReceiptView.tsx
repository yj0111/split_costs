import { useEffect, useRef, useState } from 'react'
import type { GroupCtx } from '../pages/GroupPage'
import { useLang } from '../i18n'
import { dotDate, money, today } from '../lib/format'
import { copyText, receiptImage, receiptText } from '../lib/receipt'
import { I, Modal, useToast } from '../components/ui'

export default function ReceiptView({ ctx }: { ctx: GroupCtx }) {
  const { g } = ctx
  const { lang, t } = useLang()
  const toast = useToast()
  const S = g.summary, cur = g.currency
  const name = (id: string) => g.members.find(m => m.id === id)?.name ?? t.fund_word
  const m = (v: number) => money(v, cur, lang)
  const ref = useRef<HTMLDivElement>(null)
  const [img, setImg] = useState<string | null>(null)
  const [txt, setTxt] = useState<string | null>(null)

  // 영수증이 슬롯에서 뽑혀 나오고 줄이 차례로 찍히는 연출
  useEffect(() => {
    const el = ref.current; if (!el) return
    const lines = [...el.querySelectorAll<HTMLElement>('.ln')]
    const reduce = matchMedia('(prefers-reduced-motion: reduce)').matches
    el.classList.remove('printing'); void el.offsetWidth; el.classList.add('printing')
    const timers = lines.map((l, i) => window.setTimeout(() => l.classList.add('show'), reduce ? 0 : 420 + i * 55))
    return () => timers.forEach(clearTimeout)
  }, [g.id])

  const saveImage = async () => {
    const c = receiptImage(g, t, lang)
    const fname = `${g.name.replace(/[\\/:*?"<>|]/g, '')}_${lang === 'ko' ? '정산결과' : 'receipt'}.png`
    const blob: Blob | null = await new Promise(r => c.toBlob(r, 'image/png'))
    if (blob && navigator.canShare) {
      const file = new File([blob], fname, { type: 'image/png' })
      if (navigator.canShare({ files: [file] })) { try { await navigator.share({ files: [file], title: t.rcp_title_of(g.name) }); return } catch (e) { if ((e as Error).name === 'AbortError') return } }
    }
    setImg(c.toDataURL('image/png'))
  }
  const copy = async () => { const text = receiptText(g, t, lang); if (await copyText(text)) toast(t.copied); else setTxt(text) }

  const L = (children: React.ReactNode, key: string | number) => <div className="ln" key={key}>{children}</div>
  const lines: React.ReactNode[] = []
  lines.push(L(<div className="t">{t.title_rcp}</div>, 'h'))
  lines.push(L(<div className="st">{g.name} · {dotDate(g.startDate)}{g.endDate ? ' – ' + dotDate(g.endDate) : ''} · {t.people(g.members.length)}</div>, 'st'))
  lines.push(L(<div className="dash" />, 'd1'))
  g.expenses.filter(e => e.kind === 'EXPENSE').forEach(e => lines.push(L(<>
    <div className="kv"><span>{e.title}</span><span className="num">{m(e.amount * e.rate)}</span></div>
    <div className="kv sub"><span>{t.paid_by(e.payers.map(p => name(p.memberId)).join(', '))} · {t.people(e.participants.length)}{e.splitType !== 'EQUAL' ? ' · ' + (e.splitType === 'RATIO' ? t.ratio : t.exact) : ''}</span><span /></div>
  </>, e.id)))
  const loans = g.expenses.filter(e => e.kind === 'LOAN')
  if (loans.length) { lines.push(L(<div className="dash" />, 'd2')); loans.forEach(e => lines.push(L(<div className="kv sub"><span>{name(e.payers[0].memberId)} → {e.participants.map(name).join(', ')} · {t.iou}</span><span className="num">{m(e.amount * e.rate)}</span></div>, e.id))) }
  lines.push(L(<div className="solid" />, 's1'))
  lines.push(L(<div className="kv tot"><span>{t.total}</span><span className="num">{m(S.total)}</span></div>, 'tot'))
  lines.push(L(<div className="kv sub"><span>{t.avg}</span><span className="num">{m(S.perPerson)}</span></div>, 'avg'))
  if (S.fundIn > 0) {
    lines.push(L(<div className="dash" />, 'd3'))
    lines.push(L(<div className="kv"><span>{t.fund_in}{g.treasurerId ? ` · ${t.treasurer} ${name(g.treasurerId)}` : ''}</span><span className="num">{m(S.fundIn)}</span></div>, 'fund'))
    g.expenses.filter(e => e.kind === 'DEPOSIT').forEach(e => lines.push(L(<div className="kv sub"><span>{e.payers.map(p => `${name(p.memberId)} ${m(p.amount * e.rate)}`).join(' · ')}</span><span /></div>, e.id)))
  }
  lines.push(L(<div className="dash" />, 'd4'))
  lines.push(L(<h4>{t.per_person}</h4>, 'pp'))
  g.members.forEach(mb => { const n = S.net[mb.id] ?? 0; lines.push(L(<>
    <div className="kv"><span>{mb.name}</span><span className={`num ${n > 0 ? 'pos' : n < 0 ? 'neg' : ''}`}>{n > 0 ? t.recv + ' ' : n < 0 ? t.send + ' ' : ''}{m(n)}</span></div>
    <div className="kv sub"><span>{t.paid_amt} {m(S.paid[mb.id] ?? 0)} · {t.spent_amt} {m(S.owed[mb.id] ?? 0)}</span><span /></div>
  </>, mb.id)) })
  lines.push(L(<div className="solid" />, 's2'))
  lines.push(L(<h4>{t.send_these}</h4>, 'st2'))
  if (S.transfers.length) S.transfers.forEach((tr, i) => lines.push(L(<div className="kv pay"><span>{name(tr.fromMemberId)}<span className="arr">→</span>{name(tr.toMemberId)}</span><span className="num">{m(tr.amount)}</span></div>, 'tr' + i)))
  else lines.push(L(<div className="kv" style={{ justifyContent: 'center', color: 'var(--green)', fontWeight: 600 }}>{t.all_settled}</div>, 'none'))
  if (g.settlements.length) lines.push(L(<div className="kv sub"><span>{t.done_applied(g.settlements.length)}</span><span /></div>, 'done'))
  lines.push(L(<div className="foot">{t.rcp_foot(dotDate(today()))}</div>, 'foot'))

  return (
    <>
      <div className="slot" />
      <div className="rwrap"><div className="sheetp" ref={ref}>{lines}</div></div>
      <div className="btnrow">
        <button className="btn" onClick={saveImage}>{I.image} {t.save_img}</button>
        <button className="btn sec" onClick={copy}>{t.copy_txt}</button>
      </div>
      <p className="footnote" style={{ textAlign: 'center' }}>{t.rcp_note}</p>

      {img && (
        <Modal title={t.img_title} onClose={() => setImg(null)}>
          <p className="footnote" style={{ padding: '0 4px 10px' }}>{t.img_hint}</p>
          <div style={{ background: 'var(--fill)', borderRadius: 22, padding: 14, display: 'flex', justifyContent: 'center' }}><img src={img} alt="" style={{ maxWidth: '100%', borderRadius: 4 }} /></div>
          <a className="btn" style={{ marginTop: 14, textDecoration: 'none' }} href={img} download={`${g.name}_receipt.png`}>{I.image} {t.download}</a>
        </Modal>
      )}
      {txt && (
        <Modal title={t.copy_title} onClose={() => setTxt(null)}>
          <p className="footnote" style={{ padding: '0 4px 10px' }}>{t.copy_hint}</p>
          <textarea className="ta" readOnly value={txt} style={{ minHeight: 320 }} onFocus={e => e.target.select()} autoFocus />
        </Modal>
      )}
    </>
  )
}
