import { fireEvent, screen } from '@testing-library/react';

/**
 * Opens a settings category (closed by default since R19) and returns its
 * region. The toggle's name starts with the category title; an attention pill
 * («بدون پشتیبان», «مجوز اعلان لازم است») may follow it.
 */
export async function openSettingsCategory(title: string, timeout = 20000): Promise<HTMLElement> {
  const toggle = await screen.findByRole('button', { name: new RegExp(`^${title}(\\s|$)`) }, { timeout });
  if (toggle.getAttribute('aria-expanded') !== 'true') fireEvent.click(toggle);
  return screen.getByRole('region', { name: title });
}
