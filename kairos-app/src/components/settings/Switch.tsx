/**
 * The settings switch (role="switch"). Kept dependency-free on purpose: the
 * Dashboard's sample-data card renders it too, and anything imported here lands
 * in the chunk the home screen loads at startup.
 */
export interface SwitchProps {
  /** Exact accessible name. */
  label: string;
  checked: boolean;
  onChange: (next: boolean) => void;
  disabled?: boolean;
  busy?: boolean;
  describedBy?: string;
}

export function Switch({ label, checked, onChange, disabled = false, busy = false, describedBy }: SwitchProps) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      aria-describedby={describedBy}
      aria-busy={busy || undefined}
      disabled={disabled || busy}
      onClick={() => onChange(!checked)}
      className="kz-switch"
      data-checked={checked}
    >
      <span className="kz-switch__track" aria-hidden="true"><span className="kz-switch__thumb" /></span>
    </button>
  );
}
