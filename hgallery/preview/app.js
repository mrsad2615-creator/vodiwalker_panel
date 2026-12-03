(() => {
  'use strict';

  /* ---------- Sample data so the preview is not empty ---------- */
  const sampleColors = ['#ffab91','#a1c4fd','#b2f2bb','#ffd3b6','#aaaaaa','#c2c2c2','#ffd1dc','#d1c4e9','#b2dfdb','#fff59d'];
  const names = [];
  for (let i = 1; i <= 40; i++) names.push(`DSC${String(i).padStart(3,'0')}.jpg`);
  for (let i = 1; i <= 6; i++) names.push(`VID${String(i).padStart(3,'0')}.mp4`);
  const now = Date.now();
  const sampleMedia = names.map((name, i) => {
    const color = sampleColors[i % sampleColors.length];
    const canvas = document.createElement('canvas');
    canvas.width = 400; canvas.height = 400;
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = color;
    ctx.fillRect(0, 0, 400, 400);
    ctx.fillStyle = '#ffffff';
    ctx.font = 'bold 20px Inter, sans-serif';
    ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
    ctx.fillText(name, 200, 200);
    const file = new File([canvas.toDataURL('image/png')], name, {
      type: name.endsWith('.mp4') ? 'video/mp4' : 'image/png',
      lastModified: now - (names.length - i) * 1000,
    });
    return {
      id: `sample-${i}`, file, url: canvas.toDataURL(),
      video: name.endsWith('.mp4'), favorite: i === 2,
    };
  });

  /* ---------- Design tokens (from hgallery/app/.../ui/theme/HgColors.kt) ---------- */
  const C = {
    page: '#FFFFFF', pageAlt: '#FCFCFC', surface: '#F4F4F5',
    textPrimary: '#1A1A1A', textSecondary: '#8C8C8C', textTertiary: '#B0B0B0',
    accent: '#0080FF', accentMuted: 'rgba(0,128,255,0.133)',
    divider: '#EDEDED', viewerBackground: '#000000',
    chipBackground: '#F0F1F2', danger: '#E64545',
  };

  const icons = {
    photos: '<rect x="3.25" y="3.75" width="17.5" height="16.5" rx="4"/><path d="m4 16 4.15-4.15a1.75 1.75 0 0 1 2.48 0L14.8 16l1.5-1.5a1.75 1.75 0 0 1 2.48 0L20 15.7"/><circle cx="15.7" cy="8.6" r="1.2"/>',
    albums: '<path d="M7.2 7V6a2.8 2.8 0 0 1 2.8-2.8h7.3a3.4 3.4 0 0 1 3.4 3.4v7.7a2.8 2.8 0 0 1-2.8 2.8h-.8"/><rect x="3.2" y="7.2" width="13.8" height="13.6" rx="3.3"/><path d="m5.5 17 2.5-2.6a1.3 1.3 0 0 1 1.9 0l2 2"/>',
    highlights: '<path d="M10.2 3.2c.65 4.05 2.55 5.95 6.6 6.6-4.05.65-5.95 2.55-6.6 6.6-.65-4.05-2.55-5.95-6.6-6.6 4.05-.65 5.95-2.55 6.6-6.6Z"/><path d="M18.5 14.3c.26 1.72 1.05 2.51 2.8 2.8-1.75.28-2.54 1.08-2.8 2.8-.28-1.72-1.08-2.52-2.8-2.8 1.72-.29 2.52-1.08 2.8-2.8Z"/>',
    discover: '<circle cx="12" cy="12" r="8.8"/><path d="m16.2 7.8-2.5 5.9-5.9 2.5 2.5-5.9z"/>',
    search: '<circle cx="10.5" cy="10.5" r="6.5"/><path d="m15.5 15.5 5 5"/>',
    close: '<path d="M5 5 19 19M19 5 5 19"/>',
    back: '<path d="m15 5-7 7 7 7"/>',
    next: '<path d="m9 5 7 7-7 7"/>',
    heart: '<path d="M20.8 9c0 4-8.8 10-8.8 10S3.2 13 3.2 9a4.7 4.7 0 0 1 8.8-2.2A4.7 4.7 0 0 1 20.8 9z"/>',
    info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 8h.01"/>',
    share: '<path d="M2 12c0-4 4-8 8-8s8 4 8 8-4 8-8 8-8-4-8-8ZM2 12l4.5-8L11 12l-4.5 8Z"/>',
    delete: '<path d="M3 6h18v2H3zM5 10v6h14v-6z"/>',
    edit: '<path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z"/>',
    grid: '<rect x="4" y="4" width="16" height="16" rx="2"/><path d="M4 10h16M10 4v16M15 4v16"/>',
  };
  const svg = name => `<svg viewBox="0 0 24 24" aria-hidden="true">${icons[name]}</svg>`;
  const esc = value => String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const labels = { photos: 'تصاویر', albums: 'آلبوم‌ها', highlights: 'برجسته‌ها', discover: 'کشف' };

  /* ---------- State ---------- */
  const state = {
    page: 0, tab: 'photos', media: [...sampleMedia],
    filter: 'all', search: false, query: '', month: false,
    viewer: null, zoom: false, scale: 1, panX: 0, panY: 0, album: null,
  };
  let refreshLibraryOnClose = false;
  const PAGE_SIZE = 120;

  const app = document.querySelector('#app');
  const picker = document.querySelector('#files');

  /* ---------- UI builders ---------- */
  const button = (action, icon, label, extra = '') =>
    `<button type="button" class="icon-button ${extra}" data-action="${action}" aria-label="${label}" title="${label}">${svg(icon)}</button>`;

  const tile = item => `<button type="button" class="tile" data-action="open" data-id="${item.id}" aria-label="باز کردن ${esc(item.file.name)}">${item.video ? `<span class="video-placeholder">${svg('photos')}</span><span class="play">▶</span>` : `<img src="${item.url}" alt="" loading="lazy" decoding="async">`}</button>`;

  const empty = (title, body = '', allowAdd = false) =>
    `<div class="empty"><strong>${title}</strong>${body ? `<p>${body}</p>` : ''}${allowAdd ? '<button type="button" class="add-photos" data-action="choose-files">انتخاب عکس و ویدیو</button><small>فایل‌ها فقط در مرورگر شما می‌مانند.</small>' : ''}</div>`;

  const grid = list => `<div class="grid ${state.month ? 'month' : ''}">${list.map(tile).join('')}</div>`;

  const monthFormatter = new Intl.DateTimeFormat('fa-IR', { month: 'long', year: 'numeric' });
  const dayFormatter = new Intl.DateTimeFormat('fa-IR', { day: 'numeric' });
  const dateName = time => monthFormatter.format(new Date(time));

  const favorites = () => state.media.filter(item => item.favorite);
  const displayResults = () => {
    if (state.filter === 'videos') return state.media.filter(item => item.video);
    if (state.filter === 'large') return state.media.filter(item => item.file.size >= 15 * 1024 * 1024);
    if (state.filter === 'favorites') return favorites();
    return state.media;
  };

  const header = (title, subtitle = '', toolbar = '') =>
    `<div class="app-header"><div class="toolbar">${toolbar}</div><h1 class="app-title">${title}</h1>${subtitle ? `<p class="app-subtitle">${subtitle}</p>` : ''}</div>`;

  const albums = () => {
    const groups = [
      { key: 'all', name: 'همه تصاویر', list: state.media },
      { key: 'videos', name: 'ویدیوها', list: state.media.filter(x => x.video) },
      { key: 'favorites', name: 'موردعلاقه‌ها', list: favorites() },
    ];
    return `<div class="album-list">${groups.map(group => `<button class="album" data-action="album" data-album="${group.key}" type="button"><div class="album-cover">${group.list.slice(0, 4).map(x => x.video ? `<span class="album-video">▶</span>` : `<img src="${x.url}" alt="" loading="lazy" decoding="async">`).join('')}</div><div class="album-name">${group.name}</div><div class="album-count">${group.list.length}</div></button>`).join('')}</div>`;
  };

  const byDay = list => {
    const groups = new Map();
    list.forEach(item => {
      const date = new Date(item.file.lastModified || Date.now());
      const key = `${date.getFullYear()}-${date.getMonth()}-${date.getDate()}`;
      if (!groups.has(key)) groups.set(key, { name: dateName(date) + '، ' + dayFormatter.format(date), items: [] });
      groups.get(key).items.push(item);
    });
    return [...groups.values()].map(group => `<div class="section-label">${esc(group.name)}</div>${grid(group.items)}`).join('');
  };

  const byMonth = list => {
    const groups = new Map();
    list.forEach(item => { const date = new Date(item.file.lastModified || Date.now()); const key = `${date.getFullYear()}-${date.getMonth()}`; if (!groups.has(key)) groups.set(key, { name: dateName(date), items: [] }); groups.get(key).items.push(item); });
    return [...groups.values()].map(group => `<div class="section-label">${esc(group.name)}</div>${grid(group.items)}`).join('');
  };

  const paged = (list, renderItems = grid) => {
    const pageCount = Math.max(1, Math.ceil(list.length / PAGE_SIZE));
    const page = Math.max(0, Math.min(state.page, pageCount - 1));
    const start = page * PAGE_SIZE;
    return `${renderItems(list.slice(start, start + PAGE_SIZE))}${pageCount > 1 ? `<div class="pagination"><button type="button" data-action="page-prev" ${page === 0 ? 'disabled' : ''}>قبلی</button><span>${page + 1} / ${pageCount}</span><button type="button" data-action="page-next" ${page >= pageCount - 1 ? 'disabled' : ''}>صفحه بعدی</button></div>` : ''}`;
  };

  function body() {
    if (state.search) {
      const matches = state.media.filter(x => x.file.name.toLocaleLowerCase().includes(state.query.toLocaleLowerCase()));
      return `<div class="app-header"><div class="toolbar">${button('search-close', 'close', 'بستن')}<input class="search-box" id="search-input" type="search" placeholder="جستجو" value="${esc(state.query)}" aria-label="جستجو"></div></div><div class="app-scroll">${matches.length ? paged(matches) : empty('موردی پیدا نشد')}</div>${nav()}`;
    }
    if (state.tab === 'photos') {
      const tools = button('choose-files', 'add', 'انتخاب') + button('search', 'search', 'جستجو') + button('month', 'grid', 'نمایش ماهانه');
      const count = state.media.length ? `${state.media.length} رسانه` : '';
      return `${header(labels.photos, count, tools)}<div class="app-scroll">${state.media.length ? paged(state.media, byDay) : empty('هنوز تصویری نیست', 'برای شروع، عکس‌ها و ویدیوهای خود را انتخاب کنید.', true)}</div>${nav()}`;
    }
    if (state.tab === 'albums') {
      if (state.album) {
        const list = state.album === 'videos' ? state.media.filter(x => x.video) : state.album === 'favorites' ? favorites() : state.media;
        const name = state.album === 'videos' ? 'ویدیوها' : state.album === 'favorites' ? 'موردعلاقه‌ها' : 'همه تصاویر';
        return `${header(name, `${list.length} رسانه`, button('album-close', 'close', 'بازگشت'))}<div class="app-scroll">${list.length ? paged(list) : empty('رسانه‌ای در این مجموعه نیست')}</div>${nav()}`;
      }
      return `${header(labels.albums, '', button('search', 'search', 'جستجو'))}<div class="app-scroll">${albums()}</div>${nav()}`;
    }
    if (state.tab === 'highlights') return `${header(labels.highlights, 'کتابخانهٔ محلی شما، دسته‌بندی‌شده بر اساس ماه')}<div class="app-scroll">${state.media.length ? paged(state.media, byMonth) : empty('رسانه‌ای در این مجموعه نیست')}</div>${nav()}`;
    const filters = [['all','همه'],['videos','ویدیوها'],['large','بزرگ'],['favorites','موردعلاقه‌ها']];
    const chips = `<div class="chips">${filters.map(([id, name]) => `<button type="button" class="chip ${state.filter === id ? 'active' : ''}" data-action="filter" data-filter="${id}" aria-pressed="${state.filter === id}">${name}</button>`).join('')}</div>`;
    const results = displayResults();
    return `${header(labels.discover, 'عکس‌ها و ویدیوهای محلی خود را بررسی کنید')}${chips}<div class="app-scroll">${results.length ? paged(results) : empty('رسانه‌ای در این مجموعه نیست')}</div>${nav()}`;
  }

  const nav = () => `<nav class="bottom-nav" aria-label="بخش‌های گالری">${Object.keys(labels).map(id => `<button type="button" class="tab ${state.tab === id ? 'active' : ''}" data-action="tab" data-tab="${id}" ${state.tab === id ? 'aria-current="page"' : ''}><div class="tab-bg"></div>${svg(id)}<span>${labels[id]}</span></button>`).join('')}</nav>`;

  const viewerItems = () => {
    const current = state.media.find(item => item.id === state.viewer);
    return current?.video ? [current] : state.media.filter(item => !item.video);
  };

  const moveViewer = delta => {
    const items = viewerItems();
    if (items.length === 0) return false;
    const index = items.findIndex(item => item.id === state.viewer);
    let nextIndex = index + delta;
    if (nextIndex >= items.length) nextIndex = 0;
    if (nextIndex < 0) nextIndex = items.length - 1;
    state.viewer = items[nextIndex].id;
    state.zoom = false; state.scale = 1; state.panX = 0; state.panY = 0;
    return true;
  };

  const viewer = () => {
    if (state.viewer === null) return '';
    const items = viewerItems();
    const index = items.findIndex(item => item.id === state.viewer);
    if (index < 0) return '';
    const item = items[index];
    const transform = state.zoom ? ` style="transform:translate(${state.panX}px,${state.panY}px) scale(${state.scale})"` : '';
    const media = item.video ? `<video src="${item.url}" controls playsinline></video>` : `<img src="${item.url}" class="${state.zoom ? 'zoomed' : ''}"${transform} alt="${esc(item.file.name)}" data-action="zoom" title="برای زوم دو بار بزنید" draggable="false">`;
    return `<div class="viewer" role="dialog" aria-label="نمایشگر تصویر"><div class="viewer-bar">${button('close-viewer','close','بستن')}<span>${index + 1} / ${items.length}</span><span style="width:32px"></span></div><div class="viewer-name">${esc(item.file.name)}</div><div class="viewer-media ${item.video ? '' : 'photo-surface'} ${state.zoom ? 'is-zoomed' : ''}">${media}</div><div class="viewer-controls">${button('previous','back','قبلی')}${button('next','next','بعدی')}</div><div class="viewer-actions">${button('favorite','heart',item.favorite ? 'حذف از موردعلاقه‌ها' : 'افزودن به موردعلاقه‌ها',item.favorite ? 'favorite' : '')}${button('details','info','جزئیات')}${button('delete','delete','حذف','danger')}</div></div>`;
  };

  function render(motion = false) {
    const scrollTop = app.querySelector('.app-scroll')?.scrollTop || 0;
    const focused = document.activeElement?.id === 'search-input';
    const position = focused ? document.activeElement.selectionStart : 0;
    app.classList.remove('changing');
    app.innerHTML = body() + viewer();
    if (!motion) {
      const scroll = app.querySelector('.app-scroll');
      if (scroll) scroll.scrollTop = scrollTop;
    }
    if (motion) app.classList.add('changing');
    if (focused) {
      const input = document.querySelector('#search-input');
      input?.focus();
      input?.setSelectionRange(position, position);
    }
  }

  function renderViewer() {
    const existing = app.querySelector('.viewer');
    if (existing) existing.remove();
    if (state.viewer !== null) app.insertAdjacentHTML('beforeend', viewer());
  }

  /* ---------- Events ---------- */
  picker.addEventListener('change', () => {
    for (const file of picker.files) {
      if (!file.type.startsWith('image/') && !file.type.startsWith('video/')) continue;
      state.media.push({ id: `${Date.now()}-${Math.random()}`, file, url: URL.createObjectURL(file), video: file.type.startsWith('video/'), favorite: false });
    }
    state.media.sort((a, b) => b.file.lastModified - a.file.lastModified);
    picker.value = '';
    state.tab = 'photos'; state.search = false; state.viewer = null; state.album = null; state.page = 0;
    render();
  });

  let searchTimer;
  app.addEventListener('input', event => {
    if (event.target.id === 'search-input') {
      state.query = event.target.value; state.page = 0;
      clearTimeout(searchTimer);
      searchTimer = setTimeout(() => { if (state.search) render(); }, 180);
    }
  });

  app.addEventListener('dblclick', event => {
    if (event.target.closest('.photo-surface')) {
      state.zoom = !state.zoom;
      state.scale = state.zoom ? 2.5 : 1;
      state.panX = state.panY = 0;
      renderViewer();
    }
  });

  /* Swipe left/right inside the photo surface changes photo. RTL: drag right = next. */
  let touchStartX = 0, touchStartY = 0, isSwipe = false;
  app.addEventListener('touchstart', event => {
    if (!event.target.closest('.photo-surface')) return;
    touchStartX = event.touches[0].clientX;
    touchStartY = event.touches[0].clientY;
    isSwipe = false;
  }, { passive: true });
  app.addEventListener('touchmove', event => {
    if (!event.target.closest('.photo-surface')) return;
    const dx = event.touches[0].clientX - touchStartX;
    const dy = event.touches[0].clientY - touchStartY;
    if (!isSwipe && Math.abs(dx) > 20 && Math.abs(dx) > Math.abs(dy) * 1.5) {
      isSwipe = true;
    }
    if (isSwipe && Math.abs(dx) > Math.abs(dy)) {
      event.preventDefault();
    }
  }, { passive: false });
  app.addEventListener('touchend', event => {
    if (!event.target.closest('.photo-surface')) return;
    if (isSwipe) {
      event.preventDefault();
      const dx = event.changedTouches[0].clientX - touchStartX;
      const next = app.dir === 'rtl' ? dx > 0 : dx < 0;
      if (moveViewer(next ? 1 : -1)) renderViewer();
    }
    touchStartX = 0; touchStartY = 0; isSwipe = false;
  }, { passive: false });

  app.addEventListener('click', event => {
    const target = event.target.closest('[data-action]');
    if (!target) return;
    const action = target.dataset.action;
    if (action === 'choose-files') { picker.click(); return; }
    if (action === 'zoom') return;
    if (action === 'open') {
      state.viewer = target.dataset.id; state.zoom = false; state.scale = 1; state.panX = 0; state.panY = 0;
      renderViewer(); return;
    }
    if (action === 'close-viewer') {
      state.viewer = null; state.zoom = false; renderViewer();
      if (refreshLibraryOnClose) { refreshLibraryOnClose = false; render(); }
      return;
    }
    if (action === 'previous' || action === 'next') {
      if (moveViewer(action === 'previous' ? -1 : 1)) renderViewer();
      return;
    }
    if (action === 'favorite') {
      const item = state.media.find(x => x.id === state.viewer);
      if (item) { item.favorite = !item.favorite; refreshLibraryOnClose = true; renderViewer(); }
      return;
    }
    if (action === 'details') {
      const item = state.media.find(x => x.id === state.viewer);
      if (item) alert(`${item.file.name}\n${item.file.type || '—'}\n${(item.file.size / 1024 / 1024).toFixed(2)} MB`);
      return;
    }
    if (action === 'delete') {
      if (confirm('این عکس حذف شود؟')) {
        state.media = state.media.filter(x => x.id !== state.viewer);
        state.viewer = null; state.zoom = false; render();
      }
      return;
    }
    if (action === 'page-prev' || action === 'page-next') {
      state.page = Math.max(0, state.page + (action === 'page-next' ? 1 : -1));
      render(true); return;
    }
    state.page = 0;
    if (action === 'tab') { state.tab = target.dataset.tab; state.album = null; state.search = false; }
    if (action === 'filter') state.filter = target.dataset.filter;
    if (action === 'album') state.album = target.dataset.album;
    if (action === 'album-close') state.album = null;
    if (action === 'search') { state.search = true; state.query = ''; }
    if (action === 'search-close') { state.search = false; state.query = ''; }
    if (action === 'month') state.month = !state.month;
    render(true);
    if (action === 'search') document.querySelector('#search-input')?.focus();
  });

  document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && state.viewer !== null) {
      state.viewer = null; renderViewer();
      if (refreshLibraryOnClose) { refreshLibraryOnClose = false; render(); }
    }
  });

  app.__state = state;
  window.__hgalleryRender = render;
  window.addEventListener('beforeunload', () => state.media.forEach(item => { try { URL.revokeObjectURL(item.url); } catch {} }));
  render();
})();
