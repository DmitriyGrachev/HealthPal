import { useEffect, useRef } from 'react'
import { Link, NavLink, Route, Routes, useLocation } from 'react-router-dom'
import { Sprout, Settings } from 'lucide-react'
import { BootstrapGate } from './BootstrapGate'
import { useSession } from './SessionProvider'
import { TodayPage } from '../features/today/TodayPage'
import { ChatPage } from '../features/chat/ChatPage'
import { AboutMePage } from '../features/context/AboutMePage'
import { SettingsPage } from '../features/settings/SettingsPage'
import { QuestionsPage } from '../features/questions/QuestionsPage'
import { QuestionDetail } from '../features/questions/QuestionDetail'
import { WorkoutsPage } from '../features/workouts/WorkoutsPage'
import { NutritionPage } from '../features/nutrition/NutritionPage'
import { OverviewPage } from '../features/overview/OverviewPage'

export function App() {
  const { phase } = useSession()
  const location = useLocation()
  const main = useRef<HTMLElement>(null)
  useEffect(() => {
    document.title = 'HealthPal — личное пространство'
    main.current?.focus({ preventScroll: true })
  }, [location.pathname])
  return <div className="app"><a className="skip-link" href="#content">К содержимому</a>
    <header className="chrome"><div className="top"><Link className="brand" to="/today" aria-label="HealthPal — Мой день">
      <span className="brand-mark"><Sprout size={22} strokeWidth={1.8} aria-hidden="true" /></span>HealthPal</Link>
      <div className="top-right"><span className="local-label">На своём компьютере</span>{phase === 'ready' ?
        <Link className="settings-link" to="/settings" aria-label="Настройки"><Settings size={20} aria-hidden="true" /></Link> : null}</div></div>
      {phase === 'ready' ? <nav aria-label="Основные разделы" className="nav">
        <NavLink to="/today">Мой день</NavLink><NavLink to="/chat">Диалог</NavLink><NavLink to="/me">Обо мне</NavLink>
      </nav> : null}</header>
    <main id="content" ref={main} tabIndex={-1}><BootstrapGate><Routes>
      <Route path="/today" element={<TodayPage />} /><Route path="/chat" element={<ChatPage />} />
      <Route path="/me" element={<AboutMePage />} /><Route path="/settings" element={<SettingsPage />} />
      <Route path="/questions" element={<QuestionsPage />} /><Route path="/questions/:id" element={<QuestionDetail />} />
      <Route path="/workouts" element={<WorkoutsPage />} />
      <Route path="/nutrition" element={<NutritionPage />} />
      <Route path="/overview" element={<OverviewPage />} />
      <Route path="*" element={<section className="page"><h1>Страница не найдена</h1><Link className="text-button" to="/today">Вернуться к моему дню</Link></section>} />
    </Routes></BootstrapGate></main>
    <footer>HealthPal · личное пространство</footer>
  </div>
}
