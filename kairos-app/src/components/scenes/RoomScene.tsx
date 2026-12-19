import { useEffect, useRef, useState, useSyncExternalStore, type ReactNode, type RefObject } from 'react';
import type { NavTab } from '@/types/domain';
import { SCENE_H, SCENE_W } from './sceneMath';

export type SceneRoom = NavTab;
/** `active` = the room is doing something for the user right now (for example answering). */
export type SceneState = 'idle' | 'active';

function subscribeVisibility(onChange: () => void) {
  document.addEventListener('visibilitychange', onChange);
  return () => document.removeEventListener('visibilitychange', onChange);
}
const readPageVisible = () => document.visibilityState !== 'hidden';
const serverPageVisible = () => true;

/**
 * A scene only animates while someone can see it: on screen (IntersectionObserver,
 * which also reports `display:none` rooms such as the hidden assistant as out of
 * view) and while the app is in the foreground. Everything else stays paused, so
 * twelve mounted rooms never cost more than the one in front of the user.
 */
export function useSceneLive(target: RefObject<Element | null>): boolean {
  const [inView, setInView] = useState(true);
  const pageVisible = useSyncExternalStore(subscribeVisibility, readPageVisible, serverPageVisible);
  useEffect(() => {
    const node = target.current;
    if (!node || typeof IntersectionObserver === 'undefined') return undefined;
    const observer = new IntersectionObserver((entries) => {
      const entry = entries[entries.length - 1];
      if (entry) setInView(entry.isIntersecting);
    }, { rootMargin: '48px' });
    observer.observe(node);
    return () => observer.disconnect();
  }, [target]);
  return inView && pageVisible;
}

interface RoomSceneProps {
  room: SceneRoom;
  state?: SceneState;
  /** Extra data attributes for CSS (for example the time of day). */
  mood?: string;
  children: ReactNode;
}

/**
 * Decorative, data-driven artwork behind a flagship hero.
 *
 * Contract (enforced by tests and room-scenes.css):
 * - aria-hidden and text-free: it never adds names, roles or text to the room;
 * - no characters or figures: abstract geometry drawn from the room's own data;
 * - transform/opacity animation only, declared under prefers-reduced-motion:
 *   no-preference and the in-app motion level (STANDARD = still picture);
 * - theme colours only: inside a scene the accent tokens point at the room's
 *   decorative signature hue (signature.css), so the art carries the room colour.
 */
export function RoomScene({ room, state = 'idle', mood, children }: RoomSceneProps) {
  const ref = useRef<HTMLDivElement>(null);
  const live = useSceneLive(ref);
  return (
    <div ref={ref} className="room-scene" data-scene={room} data-state={state} data-mood={mood} data-live={live ? 'true' : 'false'} aria-hidden="true">
      <svg className="room-scene__svg" viewBox={`0 0 ${SCENE_W} ${SCENE_H}`} preserveAspectRatio="xMidYMid meet" focusable="false">
        {children}
      </svg>
    </div>
  );
}
