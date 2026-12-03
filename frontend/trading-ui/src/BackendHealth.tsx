import { useEffect, useState } from 'react';

interface HealthResponse {
  status: 'UP' | 'DOWN' | 'OUT_OF_SERVICE' | 'UNKNOWN';
}

export function BackendHealth() {
  const [status, setStatus] = useState<string>('Checking...');

  useEffect(() => {
    const controller = new AbortController();

    async function checkHealth() {
      try {
        const response = await fetch('/actuator/health', {
          signal: controller.signal,
        });

        if (!response.ok) {
          throw new Error(`HTTP ${response.status}`);
        }

        const data = (await response.json()) as HealthResponse;
        setStatus(data.status);
      } catch (err: unknown) {
        if (err instanceof DOMException && err.name === 'AbortError') return;
        setStatus(err instanceof Error ? `Error: ${err.message}` : 'Backend unreachable');
      }
    }

    void checkHealth();
    return () => controller.abort();
  }, []);

  return (
    <div>
      Backend status: <strong>{status}</strong>
    </div>
  );
}
