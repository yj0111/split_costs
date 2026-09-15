import { useCallback, useEffect, useMemo, useState } from 'react'
import { Navigate, Route, Routes, useNavigate } from 'react-router-dom'
import { api, ensureAuth } from './api/client'
import type { GroupSummary } from './api/types'
import { DICT, LangContext, type Lang } from './i18n'
import { ToastProvider } from './components/ui'
import Onboarding from './pages/Onboarding'
import GroupPage from './pages/GroupPage'
import JoinPage from './pages/JoinPage'
import GroupSheet from './sheets/GroupSheet'

const LANG_KEY = 'jsh.lang', ACTIVE_KEY = 'jsh.active', OB_KEY = 'jsh.onboarded'
const ls = { get: (k: string) => { try { return localStorage.getItem(k) } catch { return null } }, set: (k: string, v: string) => { try { localStorage.setItem(k, v) } catch { /* noop */ } } }

export default function App() {
  const [lang, setLangState] = useState<Lang>((ls.get(LANG_KEY) as Lang) || 'ko')
  const setLang = useCallback((l: Lang) => { setLangState(l); ls.set(LANG_KEY, l); document.documentElement.lang = l }, [])
  const langValue = useMemo(() => ({ lang, t: DICT[lang], setLang }), [lang, setLang])

  const [ready, setReady] = useState(false)
  const [offline, setOffline] = useState(false)
  const [groups, setGroups] = useState<GroupSummary[] | null>(null)
  const [creating, setCreating] = useState(false)
  const navigate = useNavigate()

  const refreshGroups = useCallback(async () => {
    try { setGroups(await api.groups.list()); setOffline(false) } catch { setOffline(true) }
  }, [])

  useEffect(() => {
    (async () => {
      try { await ensureAuth(); await refreshGroups() } catch { setOffline(true) } finally { setReady(true) }
    })()
  }, [refreshGroups])

  const t = DICT[lang]
  if (!ready) return <div className="center">{t.loading}</div>
  if (offline) return <div className="center"><b style={{ color: 'var(--label)', fontSize: 17 }}>{t.offline}</b><button className="btn" onClick={() => location.reload()}>{t.retry}</button></div>

  const active = ls.get(ACTIVE_KEY)
  const onboarded = ls.get(OB_KEY) === '1'
  const openCreate = () => setCreating(true)

  return (
    <LangContext.Provider value={langValue}>
      <ToastProvider>
        <Routes>
          <Route path="/" element={
            groups && groups.length
              ? <Navigate to={`/g/${groups.some(g => g.id === active) ? active : groups[0].id}`} replace />
              : <Onboarding skipIntro={onboarded} onCreate={openCreate} onJoin={code => navigate(`/join/${code}`)} />
          } />
          <Route path="/g/:id" element={
            <GroupPage groups={groups ?? []} onGroupsChanged={refreshGroups} onCreate={openCreate}
              onOpened={id => ls.set(ACTIVE_KEY, id)} />
          } />
          <Route path="/join/:code" element={<JoinPage onJoined={async id => { ls.set(OB_KEY, '1'); ls.set(ACTIVE_KEY, id); await refreshGroups(); navigate(`/g/${id}`) }} />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
        {creating && (
          <GroupSheet onClose={() => setCreating(false)} onCreated={async g => {
            setCreating(false); ls.set(OB_KEY, '1'); ls.set(ACTIVE_KEY, g.id); await refreshGroups(); navigate(`/g/${g.id}`)
          }} />
        )}
      </ToastProvider>
    </LangContext.Provider>
  )
}
