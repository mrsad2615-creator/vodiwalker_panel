(() => {
  'use strict';

  const icons = {
    photos: '<path d="M5.5 5h13A2.5 2.5 0 0 1 21 7.5v9a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 16.5v-9A2.5 2.5 0 0 1 5.5 5Z"/><path d="m3.5 16.5 4.7-4.6a1.5 1.5 0 0 1 2.1 0l3.8 3.7 1.7-1.6a1.5 1.5 0 0 1 2.1 0l2.6 2.5"/><circle cx="15.6" cy="9" r="1.1"/>',
    albums: '<path d="M7 7V6a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-1"/><rect x="3" y="8" width="14" height="12" rx="2"/>',
    highlights: '<path d="M11 3.3c.5 4.2 2.4 6.1 6.6 6.6-4.2.5-6.1 2.4-6.6 6.6-.5-4.2-2.4-6.1-6.6-6.6 4.2-.5 6.1-2.4 6.6-6.6Z"/><path d="M18.7 15.1v5m-2.5-2.5h5"/>',
    discover: '<circle cx="12" cy="12" r="8.8"/><path d="m16.2 7.8-2.5 5.9-5.9 2.5 2.5-5.9z"/>',
    search: '<circle cx="10.5" cy="10.5" r="6.5"/><path d="m15.5 15.5 5 5"/>',
    back: '<path d="m15 5-7 7 7 7"/>',
    next: '<path d="m9 5 7 7-7 7"/>',
    close: '<path d="M5 5 19 19M19 5 5 19"/>',
    heart: '<path d="M20.8 9c0 4-8.8 10-8.8 10S3.2 13 3.2 9a4.7 4.7 0 0 1 8.8-2.2A4.7 4.7 0 0 1 20.8 9z"/>',
    info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 8h.01"/>',
    grid: '<rect x="4" y="4" width="16" height="16" rx="2"/><path d="M4 10h16M10 4v16M15 4v16"/>',
  };
  const svg = name => `<svg viewBox="0 0 24 24" aria-hidden="true">${icons[name]}</svg>`;
  const esc = value => String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const labels = { photos: 'تصاویر', albums: 'آلبوم‌ها', highlights: 'برجسته‌ها', discover: 'کشف' };
  const state = { tab: 'photos', media: [], filter: 'all', search: false, query: '', month: false, viewer: null, zoom: false, scale: 1, panX: 0, panY: 0, album: null };
  const app = document.querySelector('#app');
  const picker = document.querySelector('#files');
  const capture = document.querySelector('#capture-dialog');
  const button = (action, icon, label, extra = '') => `<button type="button" class="icon-button ${extra}" data-action="${action}" aria-label="${label}" title="${label}">${svg(icon)}</button>`;
  const tile = item => `<button type="button" class="tile" data-action="open" data-id="${item.id}" aria-label="باز کردن ${esc(item.file.name)}">${item.video ? `<video src="${item.url}" muted preload="metadata" playsinline></video><span class="play">▶</span>` : `<img src="${item.url}" alt="" loading="lazy">`}</button>`;
  const empty = (title, body = '') => `<div class="empty"><strong>${title}</strong>${body ? `<p>${body}</p>` : ''}</div>`;
  const grid = list => `<div class="grid ${state.month ? 'month' : ''}">${list.map(tile).join('')}</div>`;
  const dateName = (time, withYear = false) => new Intl.DateTimeFormat('fa-IR', { month: 'long', ...(withYear ? { year: 'numeric' } : { day: 'numeric' }) }).format(new Date(time));
  const favorites = () => state.media.filter(item => item.favorite);
  const displayResults = () => {
    if (state.filter === 'videos') return state.media.filter(item => item.video);
    if (state.filter === 'large') return state.media.filter(item => item.file.size >= 15 * 1024 * 1024);
    if (state.filter === 'favorites') return favorites();
    return state.media;
  };
  const nav = () => `<nav class="bottom-nav" aria-label="بخش‌های گالری">${Object.keys(labels).map(id => `<button type="button" class="tab ${state.tab === id ? 'active' : ''}" data-action="tab" data-tab="${id}" ${state.tab === id ? 'aria-current="page"' : ''}><span class="icon-indicator">${svg(id)}</span><span>${labels[id]}</span></button>`).join('')}</nav>`;
  const header = (title, subtitle = '', toolbar = '') => `<div class="app-header"><div class="toolbar">${toolbar}</div><h2 class="app-title">${title}</h2>${subtitle ? `<p class="app-subtitle">${subtitle}</p>` : ''}</div>`;
  const albums = () => {
    const groups = [
      { key: 'all', name: 'همه تصاویر', list: state.media },
      { key: 'videos', name: 'ویدیوها', list: state.media.filter(x => x.video) },
      { key: 'favorites', name: 'موردعلاقه‌ها', list: favorites() },
    ];
    return `<div class="album-list">${groups.map(group => `<button class="album" data-action="album" data-album="${group.key}" type="button"><div class="album-cover">${group.list.slice(0, 4).map(x => x.video ? `<video src="${x.url}" muted preload="metadata"></video>` : `<img src="${x.url}" alt="">`).join('')}</div><div class="album-name">${group.name}</div><div class="album-count">${group.list.length}</div></button>`).join('')}</div>`;
  };
  const byDay = list => {
    const groups = new Map();
    list.forEach(item => {
      const date = new Date(item.file.lastModified || Date.now());
      const key = `${date.getFullYear()}-${date.getMonth()}-${date.getDate()}`;
      if (!groups.has(key)) groups.set(key, { name: dateName(date, true) + '، ' + new Intl.DateTimeFormat('fa-IR', { day: 'numeric' }).format(date), items: [] });
      groups.get(key).items.push(item);
    });
    return [...groups.values()].map(group => `<div class="section-label">${esc(group.name)}</div>${grid(group.items)}`).join('');
  };
  const byMonth = list => {
    const groups = new Map();
    list.forEach(item => { const date = dateName(item.file.lastModified || Date.now(), true); if (!groups.has(date)) groups.set(date, []); groups.get(date).push(item); });
    return [...groups].map(([name, items]) => `<div class="section-label">${esc(name)}</div>${grid(items)}`).join('');
  };
  function body() {
    if (state.search) {
      const matches = state.media.filter(x => x.file.name.toLocaleLowerCase().includes(state.query.toLocaleLowerCase()));
      return `<div class="app-header"><div class="toolbar">${button('search-close', 'next', 'بستن جستجو')}<input class="search-box" id="search-input" type="search" placeholder="جستجوی عکس و ویدیو" value="${esc(state.query)}" aria-label="جستجو"></div></div><div class="app-scroll">${matches.length ? grid(matches) : empty('موردی پیدا نشد')}</div>`;
    }
    if (state.tab === 'photos') {
      const tools = button('search', 'search', 'جستجو') + button('month', 'grid', 'تغییر حالت نمایش');
      const count = state.media.length ? `${state.media.length} رسانه` : '';
      return `${header(labels.photos, count, tools)}<div class="app-scroll">${state.media.length ? byDay(state.media) : empty('هنوز تصویری نیست', 'تصاویر و ویدیوهای این دستگاه اینجا نمایش داده می‌شوند')}</div>${nav()}`;
    }
    if (state.tab === 'albums') {
      if (state.album) {
        const list = state.album === 'videos' ? state.media.filter(x => x.video) : state.album === 'favorites' ? favorites() : state.media;
        const name = state.album === 'videos' ? 'ویدیوها' : state.album === 'favorites' ? 'موردعلاقه‌ها' : 'همه تصاویر';
        return `${header(name, `${list.length} رسانه`, button('album-close', 'next', 'بازگشت'))}<div class="app-scroll">${list.length ? grid(list) : empty('رسانه‌ای در این مجموعه نیست')}</div>${nav()}`;
      }
      return `${header(labels.albums, '', button('search', 'search', 'جستجو'))}<div class="app-scroll">${albums()}</div>${nav()}`;
    }
    if (state.tab === 'highlights') return `${header(labels.highlights, 'کتابخانهٔ محلی شما، دسته‌بندی‌شده بر اساس ماه')}<div class="app-scroll">${state.media.length ? byMonth(state.media) : empty('رسانه‌ای در این مجموعه نیست')}</div>${nav()}`;
    const filters = [['all','همه'],['videos','ویدیوها'],['large','بزرگ'],['favorites','موردعلاقه‌ها']];
    const chips = `<div class="chips">${filters.map(([id, name]) => `<button type="button" class="chip ${state.filter === id ? 'active' : ''}" data-action="filter" data-filter="${id}" aria-pressed="${state.filter === id}">${name}</button>`).join('')}</div>`;
    const results = displayResults();
    return `${header(labels.discover, 'عکس‌ها و ویدیوهای محلی خود را بررسی کنید')}${chips}<div class="app-scroll">${results.length ? grid(results) : empty('رسانه‌ای در این مجموعه نیست')}</div>${nav()}`;
  }
  const viewerItems = () => {
    const current = state.media.find(item => item.id === state.viewer);
    return current?.video ? [current] : state.media.filter(item => !item.video);
  };
  const moveViewer = delta => {
    const items = viewerItems();
    const index = items.findIndex(item => item.id === state.viewer);
    const next = items[index + delta];
    if (!next) return false;
    state.viewer = next.id;
    state.zoom = false;
    state.scale = 1;
    state.panX = state.panY = 0;
    return true;
  };
  const viewer = () => {
    if (state.viewer === null) return '';
    const items = viewerItems();
    const index = items.findIndex(item => item.id === state.viewer);
    if (index < 0) return '';
    const item = items[index];
    const transform = state.zoom ? ` style="transform:translate(${state.panX}px,${state.panY}px) scale(${state.scale})"` : '';
    const media = item.video ? `<video src="${item.url}" controls playsinline></video>` : `<img src="${item.url}" class="${state.zoom ? 'zoomed' : ''}"${transform} alt="${esc(item.file.name)}" data-action="zoom" title="برای زوم دو بار کلیک کنید" draggable="false">`;
    return `<div class="viewer" role="dialog" aria-label="نمایشگر تصویر"><div class="viewer-bar">${button('close-viewer','close','بستن')}<span>${index + 1} / ${items.length}</span><span style="width:32px"></span></div><div class="viewer-name">${esc(item.file.name)}</div><div class="viewer-media ${item.video ? '' : 'photo-surface'} ${state.zoom ? 'is-zoomed' : ''}">${media}</div><div class="viewer-controls">${button('previous','next','قبلی')}${button('next','back','بعدی')}</div><div class="viewer-actions">${button('favorite','heart',item.favorite ? 'حذف از موردعلاقه‌ها' : 'افزودن به موردعلاقه‌ها',item.favorite ? 'favorite' : '')}${button('details','info','جزئیات')}</div></div>`;
  };
  function render(motion = false) {
    const focused = document.activeElement?.id === 'search-input';
    const position = focused ? document.activeElement.selectionStart : 0;
    app.classList.remove('changing');
    app.innerHTML = body() + viewer();
    if (motion) app.classList.add('changing');
    if (focused) { const input = document.querySelector('#search-input'); input?.focus(); input?.setSelectionRange(position, position); }
  }
  document.querySelector('#choose-files').addEventListener('click', () => picker.click());
  document.querySelector('#show-capture').addEventListener('click', () => capture.showModal());
  document.querySelector('.close-dialog').addEventListener('click', () => capture.close());
  capture.addEventListener('click', event => { if (event.target === capture) capture.close(); });
  picker.addEventListener('change', () => {
    for (const file of picker.files) {
      if (!file.type.startsWith('image/') && !file.type.startsWith('video/')) continue;
      state.media.push({ id: `${Date.now()}-${Math.random()}`, file, url: URL.createObjectURL(file), video: file.type.startsWith('video/'), favorite: false });
    }
    state.media.sort((a, b) => b.file.lastModified - a.file.lastModified);
    picker.value = '';
    state.tab = 'photos'; state.search = false; state.viewer = null; state.album = null;
    render();
  });
  app.addEventListener('input', event => {
    if (event.target.id === 'search-input') { state.query = event.target.value; render(); }
  });
  app.addEventListener('dblclick', event => {
    if (event.target.matches('[data-action="zoom"]')) {
      state.zoom = !state.zoom;
      state.scale = state.zoom ? 2 : 1;
      state.panX = state.panY = 0;
      render();
    }
  });
  // The browser must not claim a diagonal touch as page scrolling. The photo
  // surface owns gestures; video retains its native touch controls.
  let gesture = null;
  const pointers = new Map();
  const distance = (a, b) => Math.hypot(a.x - b.x, a.y - b.y);
  const updateTransform = () => {
    const area = app.querySelector('.photo-surface');
    const image = area?.querySelector('img');
    if (!image) return;
    if (state.scale <= 1.01) {
      state.scale = 1; state.zoom = false; state.panX = state.panY = 0;
    } else {
      state.zoom = true;
      const limitX = area.clientWidth * (state.scale - 1) / 2;
      const limitY = area.clientHeight * (state.scale - 1) / 2;
      state.panX = Math.max(-limitX, Math.min(limitX, state.panX));
      state.panY = Math.max(-limitY, Math.min(limitY, state.panY));
    }
    area.classList.toggle('is-zoomed', state.zoom);
    image.classList.toggle('zoomed', state.zoom);
    image.style.transform = `translate(${state.panX}px,${state.panY}px) scale(${state.scale})`;
  };
  app.addEventListener('pointerdown', event => {
    const area = event.target.closest('.photo-surface');
    if (!area || (event.pointerType === 'mouse' && event.button !== 0)) return;
    pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
    area.setPointerCapture?.(event.pointerId);
    if (pointers.size === 1) {
      gesture = { id: event.pointerId, x: event.clientX, y: event.clientY, panX: state.panX, panY: state.panY, multi: false };
    } else if (gesture) {
      gesture.multi = true;
      if (pointers.size === 2) {
        const [first, second] = [...pointers.values()];
        gesture.pinchDistance = Math.max(1, distance(first, second));
        gesture.pinchScale = state.scale;
      }
    }
  });
  app.addEventListener('pointermove', event => {
    if (!pointers.has(event.pointerId) || !gesture) return;
    pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
    if (gesture.multi && pointers.size === 2 && gesture.pinchDistance) {
      const [first, second] = [...pointers.values()];
      state.scale = Math.max(1, Math.min(4, gesture.pinchScale * distance(first, second) / gesture.pinchDistance));
      updateTransform();
    } else if (!gesture.multi && gesture.id === event.pointerId && state.zoom) {
      state.panX = gesture.panX + event.clientX - gesture.x;
      state.panY = gesture.panY + event.clientY - gesture.y;
      updateTransform();
    }
  });
  const finishPointer = (event, cancelled = false) => {
    if (!pointers.has(event.pointerId)) return;
    pointers.delete(event.pointerId);
    if (gesture && gesture.id === event.pointerId && !cancelled && !gesture.multi && !state.zoom) {
      const dx = event.clientX - gesture.x;
      const dy = event.clientY - gesture.y;
      if (Math.abs(dx) >= 32 && Math.abs(dx) > Math.abs(dy) * 1.25) {
        const next = app.dir === 'rtl' ? dx > 0 : dx < 0;
        if (moveViewer(next ? 1 : -1)) render();
      }
    }
    if (pointers.size === 0) gesture = null;
  };
  app.addEventListener('pointerup', event => finishPointer(event));
  app.addEventListener('pointercancel', event => finishPointer(event, true));
  app.addEventListener('lostpointercapture', event => finishPointer(event, true));
  app.addEventListener('click', event => {
    const target = event.target.closest('[data-action]'); if (!target) return;
    const action = target.dataset.action;
    if (action === 'tab') { state.tab = target.dataset.tab; state.album = null; state.search = false; }
    if (action === 'filter') state.filter = target.dataset.filter;
    if (action === 'album') state.album = target.dataset.album;
    if (action === 'album-close') state.album = null;
    if (action === 'search') { state.search = true; state.query = ''; }
    if (action === 'search-close') { state.search = false; state.query = ''; }
    if (action === 'month') state.month = !state.month;
    if (action === 'open') { state.viewer = target.dataset.id; state.zoom = false; state.scale = 1; state.panX = state.panY = 0; }
    if (action === 'close-viewer') { state.viewer = null; state.zoom = false; }
    if (action === 'previous' || action === 'next') {
      moveViewer(action === 'previous' ? -1 : 1);
    }
    if (action === 'favorite') { const item = state.media.find(x => x.id === state.viewer); if (item) item.favorite = !item.favorite; }
    if (action === 'details') { const item = state.media.find(x => x.id === state.viewer); if (item) alert(`${item.file.name}\n${item.file.type || '—'}\n${(item.file.size / 1024 / 1024).toFixed(2)} MB`); }
    if (action !== 'zoom') render(['tab', 'album', 'album-close', 'search', 'search-close'].includes(action));
    if (action === 'search') document.querySelector('#search-input')?.focus();
  });
  document.addEventListener('keydown', event => { if (event.key === 'Escape' && state.viewer !== null) { state.viewer = null; render(); } });
  window.addEventListener('beforeunload', () => state.media.forEach(item => URL.revokeObjectURL(item.url)));
  render();
})();
