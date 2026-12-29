import { useEffect, useState } from 'react';
import { Numeric } from '@/components/ui/Numeric';
import { HardDrives, ShieldCheck } from '@/components/ui/icons';
import { formatBytes, readStorageHealth, requestPersistentStorage, type StorageHealth } from '@/lib/storageHealth';

const GAUGE_R = 22;
const GAUGE_C = 2 * Math.PI * GAUGE_R;

/**
 * Device storage at a glance: share of the quota in use and eviction
 * protection. Rendered only when the platform reports a storage estimate.
 */
export function StorageHealthPanel() {
  const [health, setHealth] = useState<StorageHealth | null>(null);
  const [asking, setAsking] = useState(false);
  const [refused, setRefused] = useState(false);

  useEffect(() => {
    let alive = true;
    void readStorageHealth().then((next) => { if (alive) setHealth(next); });
    return () => { alive = false; };
  }, []);

  if (!health || (health.usage === null && health.persisted === null)) return null;

  const share = health.usage !== null && health.quota ? Math.min(1, health.usage / health.quota) : null;
  const used = health.usage !== null ? formatBytes(health.usage) : null;
  const quota = health.quota ? formatBytes(health.quota) : null;
  const protectedState = health.persisted === true;

  const ask = async () => {
    setAsking(true);
    const granted = await requestPersistentStorage();
    const next = await readStorageHealth();
    setHealth(next);
    setRefused(!granted && next?.persisted !== true);
    setAsking(false);
  };

  return (
    <div className="storage-health" data-protected={protectedState}>
      <div className="storage-health__gauge" aria-hidden="true">
        <svg className="storage-health__ring" viewBox="0 0 56 56" focusable="false">
          <circle className="storage-health__track" cx="28" cy="28" r={GAUGE_R} />
          {share !== null && <circle className="storage-health__value" cx="28" cy="28" r={GAUGE_R} strokeDasharray={GAUGE_C} strokeDashoffset={GAUGE_C * (1 - Math.max(share, 0.015))} />}
        </svg>
        <HardDrives size={18} weight="duotone" />
      </div>
      <div className="storage-health__copy">
        <p className="storage-health__title">سلامت ذخیره‌سازی</p>
        {used && (
          <p className="storage-health__usage">
            <Numeric value={used.value} /> {used.unit}
            {quota && <> از <Numeric value={quota.value} /> {quota.unit}</>}
            {share !== null && <span className="storage-health__share"> · <Numeric value={share < 0.001 ? '<0.1' : (share * 100).toFixed(share < 0.1 ? 1 : 0)} suffix="%" /></span>}
          </p>
        )}
        <p className="storage-health__state">
          {protectedState
            ? <><ShieldCheck size={14} weight="fill" aria-hidden="true" />داده‌ها در برابر پاک‌سازی خودکار محافظت می‌شوند</>
            : health.persisted === false
              ? refused ? 'سیستم فعلاً اجازهٔ محافظت دائمی نداد؛ پشتیبان منظم را فراموش نکن.' : 'در کمبود فضا، سیستم ممکن است دادهٔ برنامه را پاک کند.'
              : 'وضعیت محافظت را این دستگاه گزارش نمی‌کند.'}
        </p>
      </div>
      {health.persisted === false && health.canPersist && (
        <button type="button" className="btn-ghost-luxury flagship-btn flagship-btn--tight storage-health__action" disabled={asking} onClick={() => void ask()}>
          {asking ? 'در حال درخواست' : 'محافظت دائمی'}
        </button>
      )}
    </div>
  );
}
