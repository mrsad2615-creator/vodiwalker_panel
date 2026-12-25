import type { NavTab } from '@/types/domain';

/**
 * Which rooms stay mounted (R24).
 *
 * A visited room is kept alive behind React's <Activity mode="hidden"> so that
 * coming back to it is instant and keeps everything the user left there: the
 * open view, filters, typed search, expanded cards and the scroll position.
 * Memory stays bounded: at most ROOM_KEEP_ALIVE rooms are kept and the least
 * recently visited room goes first. Never evicted: Home, and the assistant once
 * opened — it was always mounted before R24, so a half-typed question or an
 * unconfirmed change preview survived any navigation, and still does.
 *
 * `alive` keeps first-visit order on purpose — the rooms are rendered in that
 * order, so a visit never moves an existing room's DOM; `recency` is the LRU
 * order used only to choose what to evict.
 */
export const ROOM_KEEP_ALIVE = 6;
export const PINNED_ROOM: NavTab = 'dashboard';
export const PINNED_ROOMS: readonly NavTab[] = [PINNED_ROOM, 'assistant'];

const KNOWN_ROOMS: ReadonlySet<string> = new Set<NavTab>([
  'dashboard', 'planner', 'assistant', 'tasks', 'habits', 'projects',
  'calendar', 'focus', 'analytics', 'settings', 'motivation', 'knowledge',
]);

/** A room id from outside (a widget link, a notification, an old build's id) or Home. */
export function knownRoom(tab: string): NavTab {
  return KNOWN_ROOMS.has(tab) ? (tab as NavTab) : PINNED_ROOM;
}

export interface RoomCache {
  /** Mounted rooms, in first-visit order. */
  alive: readonly NavTab[];
  /** Least recently visited first; the current room is last. */
  recency: readonly NavTab[];
}

export interface NavState extends RoomCache {
  tab: NavTab;
}

export function initialNavState(tab: NavTab = PINNED_ROOM): NavState {
  return { tab, alive: [tab], recency: [tab] };
}

/** Pure: the cache after visiting `tab`. Returns the same object when nothing changes. */
export function visitRoom(cache: RoomCache, tab: NavTab, limit = ROOM_KEEP_ALIVE, pinned: readonly NavTab[] = PINNED_ROOMS): RoomCache {
  const safeLimit = Math.max(1, Math.floor(limit));
  if (cache.recency[cache.recency.length - 1] === tab && cache.alive.includes(tab) && cache.alive.length <= safeLimit) return cache;
  const recency = [...cache.recency.filter((room) => room !== tab), tab];
  let alive = cache.alive.includes(tab) ? [...cache.alive] : [...cache.alive, tab];
  const evictable = (room: NavTab) => !pinned.includes(room) && room !== tab;
  while (alive.length > safeLimit) {
    const victim = recency.find((room) => evictable(room) && alive.includes(room))
      ?? alive.find(evictable);
    if (!victim) break;
    alive = alive.filter((room) => room !== victim);
    const at = recency.indexOf(victim);
    if (at >= 0) recency.splice(at, 1);
  }
  return { alive, recency: recency.filter((room) => alive.includes(room)) };
}

export function navigate(state: NavState, requested: NavTab, limit = ROOM_KEEP_ALIVE): NavState {
  const tab = knownRoom(String(requested));
  if (state.tab === tab) return state;
  const cache = visitRoom(state, tab, limit);
  return { tab, alive: cache.alive, recency: cache.recency };
}

/**
 * Pure: mounts `room` in advance (R25 warm-up) without visiting it. A prepared
 * room is added only into a free slot — it never evicts a visited room — and
 * goes to the front of the recency order, so it is the first to leave if the
 * user never opens it.
 */
export function prepareRoom(state: NavState, requested: NavTab, limit = ROOM_KEEP_ALIVE): NavState {
  const room = knownRoom(String(requested));
  if (state.alive.includes(room) || state.alive.length >= Math.max(1, Math.floor(limit))) return state;
  return { tab: state.tab, alive: [...state.alive, room], recency: [room, ...state.recency] };
}

/** Pure: unmounts a room that was prepared but not opened (never the current room or a pinned one). */
export function dropRoom(state: NavState, room: NavTab, pinned: readonly NavTab[] = PINNED_ROOMS): NavState {
  if (room === state.tab || pinned.includes(room) || !state.alive.includes(room)) return state;
  return { tab: state.tab, alive: state.alive.filter((item) => item !== room), recency: state.recency.filter((item) => item !== room) };
}
