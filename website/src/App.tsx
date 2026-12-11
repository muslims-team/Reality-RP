import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { Footer } from './components/layout/Footer';
import { Navbar } from './components/layout/Navbar';
import { ProtectedRoute } from './components/layout/ProtectedRoute';
import { AuthProvider } from './context/AuthContext';
import { LiveStatusProvider } from './context/LiveStatusContext';
import { AdminPage } from './pages/AdminPage';
import { AuthCallbackPage } from './pages/AuthCallbackPage';
import { DashboardPage } from './pages/DashboardPage';
import { HomePage } from './pages/HomePage';
import { LeaderboardPage } from './pages/LeaderboardPage';
import { NewsPage } from './pages/NewsPage';
import { PlayerProfilePage } from './pages/PlayerProfilePage';
import { ServerPage } from './pages/ServerPage';

export function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <LiveStatusProvider>
          <div className="flex min-h-dvh flex-col bg-[#080A0F] text-slate-100">
            <Navbar />
            <main id="main-content" className="flex-1">
              <Routes>
                <Route path="/" element={<HomePage />} />
                <Route path="/server" element={<ServerPage />} />
                <Route path="/leaderboard" element={<LeaderboardPage />} />
                <Route path="/players/:identifier" element={<PlayerProfilePage />} />
                <Route path="/news" element={<NewsPage />} />
                <Route path="/news/:slug" element={<NewsPage />} />
                <Route path="/auth/callback" element={<AuthCallbackPage />} />
                <Route
                  path="/dashboard"
                  element={
                    <ProtectedRoute>
                      <DashboardPage />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/admin"
                  element={
                    <ProtectedRoute requireAdmin>
                      <AdminPage />
                    </ProtectedRoute>
                  }
                />
              </Routes>
            </main>
            <Footer />
          </div>
        </LiveStatusProvider>
      </AuthProvider>
    </BrowserRouter>
  );
}
export default App;
