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

describe('local answer safeguards', () => {
  it('rejects obvious repetition, malformed UTF-8 and unexpected role tokens', () => {
    expect(localModel.looksBrokenModelReply('تمرکز راکت داروی مصرف راکت داروی مصرف راکت داروی مصرف')).toBe(true);
    expect(localModel.looksBrokenModelReply('این � پاسخ مخدوش است')).toBe(true);
    expect(localModel.looksBrokenModelReply('<|im_start|>assistant پاسخ')).toBe(true);
    expect(localModel.looksBrokenModelReply('برای شروع، یک کار کوچک انتخاب کن و ده دقیقه روی آن بمان.')).toBe(false);
  });
  it('routes writes and personal data requests away from the text generator', () => {
    expect(localModel.needsCommandCenter('همه کارهایم را حذف کن')).toBe(true);
    expect(localModel.needsCommandCenter('وظایف من چند تا هستند؟')).toBe(true);
    expect(localModel.needsCommandCenter('برای تمرکز چه کنم؟')).toBe(false);
  });
  it('shows a clearly identified authored fallback instead of a repeating model response', async () => {
    vi.spyOn(localModel, 'localModelAvailable').mockResolvedValue(true);
    vi.spyOn(localModel, 'generateLocalAdvice').mockResolvedValue('تمرکز تکرار تکرار تکرار');
    render(<LocalModelChat />);
    const input = await screen.findByLabelText('پرسش دربارهٔ برنامه‌ریزی، تمرکز یا عادت');
    fireEvent.change(input, { target: { value: 'برای تمرکز چه کنم؟' } });
    fireEvent.click(screen.getByText('پرسیدن از مدل'));
    expect(await screen.findByText(/راهنمای آماده/)).toBeInTheDocument();
    expect(screen.queryByText('تمرکز تکرار تکرار تکرار')).not.toBeInTheDocument();
  });
});

it('gives immediate labeled rule-based advice without calling the model', async () => {
  vi.spyOn(localModel, 'localModelAvailable').mockResolvedValue(true);
  const generate = vi.spyOn(localModel, 'generateLocalAdvice');
  render(<LocalModelChat />);
  const input = await screen.findByLabelText('پرسش دربارهٔ برنامه‌ریزی، تمرکز یا عادت');
  fireEvent.change(input, { target: { value: 'برای شروع تمرکز چه کنم؟' } });
  fireEvent.click(screen.getByText('راهنمای فوری'));
  expect(screen.getByText(/راهنمای آماده، بدون تولید مدل/)).toBeInTheDocument();
  expect(generate).not.toHaveBeenCalled();
});

it('releases the model on leaving the assistant and ignores a late reply while preserving the draft', async () => {
  vi.spyOn(localModel, 'localModelAvailable').mockResolvedValue(true);
  const release = vi.spyOn(localModel, 'releaseLocalModel').mockResolvedValue();
  let complete!: (text: string) => void;
  vi.spyOn(localModel, 'generateLocalAdvice').mockReturnValue(new Promise((resolve) => { complete = resolve; }));
  const { rerender } = render(<LocalModelChat active />);
  const input = await screen.findByLabelText('پرسش دربارهٔ برنامه‌ریزی، تمرکز یا عادت');
  fireEvent.change(input, { target: { value: 'برای تمرکز چه کنم؟' } });
  fireEvent.click(screen.getByText('پرسیدن از مدل'));
  rerender(<LocalModelChat active={false} />);
  expect(release).toHaveBeenCalledTimes(1);
  expect(screen.getByText('تولید پاسخ با خروج از دستیار متوقف شد.')).toBeInTheDocument();
  complete('این پاسخ دیرهنگام نباید نشان داده شود.');
  await waitFor(() => expect(screen.queryByText('در حال تولید…')).not.toBeInTheDocument());
  expect(screen.queryByText('این پاسخ دیرهنگام نباید نشان داده شود.')).not.toBeInTheDocument();
  expect(input).toHaveValue('برای تمرکز چه کنم؟');
});

describe('local model action claim safeguards', () => {
  it('normalizes Persian variants and directs personal requests to commands', () => {
    expect(localModel.needsCommandCenter('چند كار دارم؟')).toBe(true);
    expect(localModel.needsCommandCenter('کارهایم را پاک کن')).toBe(true);
    expect(localModel.needsCommandCenter('چطور تمرکز کنم؟')).toBe(false);
    expect(domainDecision('چطور عادت را شروع کنم؟')).toBe('allowed');
  });
  it('identifies narrow false action claims, not explicit denials', () => {
    expect(localModel.claimsCompletedAction('کارها را حذف کردم.')).toBe(true);
    expect(localModel.claimsCompletedAction('وظیفه ثبت شد.')).toBe(true);
    expect(localModel.claimsCompletedAction('من چیزی حذف نکردم.')).toBe(false);
    expect(localModel.claimsCompletedAction('حذف کردم، اما ثبت نشد.')).toBe(true);
  });
  it('does not display an unsupported claim that the model changed data', async () => {
    vi.spyOn(localModel, 'localModelAvailable').mockResolvedValue(true);
    vi.spyOn(localModel, 'generateLocalAdvice').mockResolvedValue('کارهای شما را حذف کردم.');
    render(<LocalModelChat />);
    const input = await screen.findByLabelText('پرسش دربارهٔ برنامه‌ریزی، تمرکز یا عادت');
    fireEvent.change(input, { target: { value: 'برای تمرکز چه کنم؟' } });
    fireEvent.click(screen.getByText('پرسیدن از مدل'));
    expect(await screen.findByText(/به‌اشتباه انجام تغییر را ادعا کرد/)).toBeInTheDocument();
    expect(screen.queryByText('کارهای شما را حذف کردم.')).not.toBeInTheDocument();
  });
});

it('offers a compact, clearly labeled model panel only when the model is available', async () => {
  vi.spyOn(localModel, 'localModelAvailable').mockResolvedValue(true);
  render(<LocalModelChat collapsible />);
  const summary = await screen.findByText('گفت‌وگوی محلی · آزمایشی');
  expect(summary.closest('details')).not.toHaveAttribute('open');
  fireEvent.click(summary);
  expect(screen.getByRole('region', { name: 'گفت‌وگوی مدل محلی' })).toBeVisible();
  fireEvent.change(screen.getByLabelText('پرسش دربارهٔ برنامه‌ریزی، تمرکز یا عادت'), { target: { value: 'وظایف من چند تا هستند؟' } });
  fireEvent.click(screen.getByText('پرسیدن از مدل'));
  expect(screen.getByText(/کادر «از برنامه‌ات بپرس»/)).toBeInTheDocument();
});
