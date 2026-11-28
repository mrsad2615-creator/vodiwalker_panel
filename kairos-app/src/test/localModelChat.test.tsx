import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { LocalModelChat } from '@/components/assistant/LocalModelChat';
import { domainDecision } from '@/lib/localModel';
import * as localModel from '@/lib/localModel';

afterEach(() => vi.restoreAllMocks());

describe('optional local conversation', () => {
  it('keeps high-risk and unrelated questions away from the model', () => {
    expect(domainDecision('برای تمرکز چه قرصی بخورم؟')).toBe('medical');
    expect(domainDecision('روش تعویض روغن ماشین چیست؟')).toBe('outside');
    expect(domainDecision('برای شروع مطالعه چه برنامه‌ای داشته باشم؟')).toBe('allowed');
  });
  it('is invisible when the installed build has no model', async () => {
    vi.spyOn(localModel, 'localModelAvailable').mockResolvedValue(false);
    render(<LocalModelChat />);
    await waitFor(() => expect(localModel.localModelAvailable).toHaveBeenCalled());
    expect(screen.queryByRole('region', { name: 'گفت‌وگوی مدل محلی' })).not.toBeInTheDocument();
  });
  it('routes domain questions to the model but blocks a medical question first', async () => {
    vi.spyOn(localModel, 'localModelAvailable').mockResolvedValue(true);
    const generate = vi.spyOn(localModel, 'generateLocalAdvice').mockResolvedValue('از یک قدم کوچک شروع کن.');
    render(<LocalModelChat />);
    const input = await screen.findByLabelText('پرسش دربارهٔ برنامه‌ریزی، تمرکز یا عادت');
    fireEvent.change(input, { target: { value: 'برای تمرکز چه قرصی بخورم؟' } });
    fireEvent.click(screen.getByText('پرسیدن از مدل'));
    expect(screen.getByText(/پزشک یا داروساز/)).toBeInTheDocument();
    expect(generate).not.toHaveBeenCalled();
    fireEvent.change(input, { target: { value: 'برای تمرکز چه کنم؟' } });
    fireEvent.click(screen.getByText('پرسیدن از مدل'));
    expect(await screen.findByText('از یک قدم کوچک شروع کن.')).toBeInTheDocument();
    expect(generate).toHaveBeenCalledWith('برای تمرکز چه کنم؟');
  });
});
