import { BrowserRouter as Router, Routes, Route, Navigate } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ReactQueryDevtools } from '@tanstack/react-query-devtools';
import { Layout } from './components/Layout';
import { TooltipProvider } from './components/ui/tooltip';
import { Dashboard } from './pages/Dashboard';
import { Vulnerabilities } from './pages/Vulnerabilities';
import { VulnerabilityDetail } from './pages/VulnerabilityDetail';
import { Triage } from './pages/Triage';
import { Inventory } from './pages/Inventory';
import { Policies } from './pages/Policies';
import { UserProvider } from './contexts/UserContext';
import { UserDirectoryProvider } from './contexts/UserDirectoryContext';
import { VulnerabilityListProvider } from './contexts/VulnerabilityListContext';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      refetchOnWindowFocus: false,
    },
  },
});

function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <ReactQueryDevtools initialIsOpen={false} />
      <TooltipProvider delayDuration={150} skipDelayDuration={300}>
      <UserProvider>
        <UserDirectoryProvider>
        <VulnerabilityListProvider>
          <Router>
            <Layout>
              <Routes>
                <Route path="/" element={<Dashboard />} />
                <Route path="/vulnerabilities" element={<Vulnerabilities />} />
                <Route path="/vulnerabilities/:id" element={<VulnerabilityDetail />} />
                <Route path="/triage" element={<Triage />} />
                <Route path="/inventory" element={<Inventory />} />
                <Route path="/policies" element={<Policies />} />
                <Route path="*" element={<Navigate to="/" replace />} />
              </Routes>
            </Layout>
          </Router>
        </VulnerabilityListProvider>
        </UserDirectoryProvider>
      </UserProvider>
      </TooltipProvider>
    </QueryClientProvider>
  );
}

export default App;