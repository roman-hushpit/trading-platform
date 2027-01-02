import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { CancelControl } from './CancelControl';

function renderControl() {
  const onConfirm = vi.fn();
  render(<CancelControl orderName="buy 10 AAPL" disabled={false} onConfirm={onConfirm} />);
  fireEvent.click(screen.getByRole('button', { name: 'Cancel buy 10 AAPL' }));
  return onConfirm;
}

describe('CancelControl', () => {
  it('cancels only after a confirmation', () => {
    const onConfirm = renderControl();
    expect(onConfirm).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: 'Yes, cancel' }));

    expect(onConfirm).toHaveBeenCalledOnce();
    expect(screen.queryByText('Cancel order?')).not.toBeInTheDocument();
  });

  it.each([
    ['Keep', () => fireEvent.click(screen.getByRole('button', { name: 'Keep' }))],
    ['Escape', () => fireEvent.keyDown(screen.getByText('Cancel order?'), { key: 'Escape' })],
    ['leaving the question', () => fireEvent.blur(screen.getByRole('button', { name: 'Keep' }))],
  ])('changes nothing on %s', (_name, leave) => {
    const onConfirm = renderControl();

    leave();

    expect(onConfirm).not.toHaveBeenCalled();
    expect(screen.queryByText('Cancel order?')).not.toBeInTheDocument();
  });

  it('puts the focus on Keep, so a second Enter does not cancel', () => {
    renderControl();

    expect(screen.getByRole('button', { name: 'Keep' })).toHaveFocus();
  });

  it.each([
    ['Keep', () => fireEvent.click(screen.getByRole('button', { name: 'Keep' }))],
    ['Escape', () => fireEvent.keyDown(screen.getByText('Cancel order?'), { key: 'Escape' })],
  ])('returns the focus to the Cancel button on %s', (_name, leave) => {
    renderControl();

    leave();

    expect(screen.getByRole('button', { name: 'Cancel buy 10 AAPL' })).toHaveFocus();
  });
});
