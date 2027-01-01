import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { TradingPage } from '@/pages/TradingPage/TradingPage';

const queryClient = new QueryClient();

/** Global setup around the pages. Login and routes will be added here in Stage 3. */
function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <TradingPage />
    </QueryClientProvider>
  );
}

export default App;
