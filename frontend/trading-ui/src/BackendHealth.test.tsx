import { render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { BackendHealth } from './BackendHealth';

describe('BackendHealth', () => {
  it('renders UP when /actuator/health succeeds', async () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
      ok: true,
      json: async () => ({ status: 'UP' }),
    } as Response);

    render(<BackendHealth />);

    expect(screen.getByText('Checking...')).toBeInTheDocument();
    expect(await screen.findByText('UP')).toBeInTheDocument();
    expect(fetchSpy).toHaveBeenCalledWith(
      '/actuator/health',
      expect.objectContaining({ signal: expect.any(AbortSignal) }),
    );
  });

  it('renders an error message when /actuator/health fails', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
      ok: false,
      status: 503,
    } as Response);

    render(<BackendHealth />);

    expect(screen.getByText('Checking...')).toBeInTheDocument();
    expect(await screen.findByText('Error: HTTP 503')).toBeInTheDocument();
  });
});
