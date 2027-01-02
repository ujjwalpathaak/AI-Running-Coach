import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { AuthProvider } from './AuthProvider'
import { useAuth } from './authContext'
import { GoogleSignIn } from './GoogleSignIn'
import { Dashboard } from './pages/Dashboard'
import { GarminRunDetailPage } from './pages/GarminRunDetail'
import { GarminRuns } from './pages/GarminRuns'
import { StrategySettings } from './pages/StrategySettings'
import { AiCoach } from './pages/AiCoach'

export default function App() {
  return (
    <AuthProvider>
      <AuthenticatedApp />
    </AuthProvider>
  )
}

function AuthenticatedApp() {
  const { signedIn, sessionChecking, sessionError } = useAuth()
  if (sessionChecking) {
    return (
      <main className="google-signin">
        <p className="dash__loading">Restoring your session…</p>
      </main>
    )
  }
  if (!signedIn) return <GoogleSignIn initialError={sessionError} />

  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<Dashboard />} />
        <Route path="/fitness" element={<Navigate to="/" replace />} />
        <Route path="/runs" element={<GarminRuns />} />
        <Route path="/runs/:id" element={<GarminRunDetailPage />} />
        <Route path="/settings" element={<StrategySettings />} />
        <Route path="/coach" element={<AiCoachRoute />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  )
}

function AiCoachRoute() {
  const { search } = useLocation()
  return <AiCoach key={search} />
}
