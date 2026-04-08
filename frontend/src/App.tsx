import { Navigate, Route, Routes } from 'react-router-dom';
import Header from './components/Header';
import RequireAuth from './components/RequireAuth';
import AdminPage from './pages/AdminPage';
import BoardPage from './pages/BoardPage';
import InvitePage from './pages/InvitePage';
import LoginPage from './pages/LoginPage';
import RegisterPage from './pages/RegisterPage';
import WorkspaceDetailPage from './pages/WorkspaceDetailPage';
import WorkspacePickerPage from './pages/WorkspacePickerPage';
import { AuthProvider } from './state/AuthContext';
import { ToastProvider } from './state/Toast';

export default function App() {
  return (
    <AuthProvider>
      <ToastProvider>
        <div className="min-h-screen bg-slate-50 text-slate-900">
          <Header />
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/register" element={<RegisterPage />} />
            <Route
              path="/invite/:token"
              element={
                <RequireAuth>
                  <InvitePage />
                </RequireAuth>
              }
            />
            <Route
              path="/"
              element={
                <RequireAuth>
                  <WorkspacePickerPage />
                </RequireAuth>
              }
            />
            <Route
              path="/workspaces/:wsId"
              element={
                <RequireAuth>
                  <WorkspaceDetailPage />
                </RequireAuth>
              }
            />
            <Route
              path="/workspaces/:wsId/projects/:pid"
              element={
                <RequireAuth>
                  <BoardPage />
                </RequireAuth>
              }
            />
            <Route
              path="/admin"
              element={
                <RequireAuth>
                  <AdminPage />
                </RequireAuth>
              }
            />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </div>
      </ToastProvider>
    </AuthProvider>
  );
}
