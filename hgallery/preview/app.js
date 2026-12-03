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

  /* ---------- Professional SVG icons (gallery app style) ---------- */
  const icons = {
    photos: '<path d="M3 5a2 2 0 012-2h14a2 2 0 012 2v14a2 2 0 01-2 2H5a2 2 0 01-2-2V5zm18 0h2v14h-2V5zM9 13l-4 4-1.414-1.414L9 10.172l6.586-6.586 1.414 1.414L9 13zM21 12a9 9 0 11-18 0 9 9 0 0118 0z"/><circle cx="21" cy="12" r="1"/>',
    albums: '<path d="M20 6H4a2 2 0 00-2 2v12a2 2 0 002 2h16a2 2 0 002-2V8a2 2 0 00-2-2zM4 8h16v10H4V8z"/><path d="M5 8a1 1 0 011-1h10a1 1 0 110 2H6a1 1 0 01-1-1z"/><path d="M20 18v-2a1 1 0 10-2 0v2a1 1 0 102 0zM20 14v-2a1 1 0 10-2 0v2a1 1 0 102 0zM20 10v-2a1 1 0 10-2 0v2a1 1 0 102 0z"/><path d="M11 18a1 1 0 011-1h4a1 1 0 110 2h-4a1 1 0 01-1-1z"/><path d="M13 14a1 1 0 011-1h4a1 1 0 110 2h-4a1 1 0 01-1-1z"/><path d="M13 10a1 1 0 011-1h4a1 1 0 110 2h-4a1 1 0 01-1-1z"/><rect x="14" y="22" width="2" height="2"/><rect x="14" y="18" width="2" height="2"/><rect x="14" y="14" width="2" height="2"/><rect x="14" y="10" width="2" height="2"/>',
    highlights: '<path d="M20.59 13.41l-8.38 8.38a1 1 0 01-1.41 0l-2.83-2.83a1 1 0 011.41-1.41L15 15.59V7a1 1 0 112 0v8.59l3.29-3.29a1 1 0 011.41 1.41zM5 5a3 3 0 116 0 3 3 0 01-6 0zM18 1a2 2 0 110 4 2 2 0 010-4zM19 21a1 1 0 11-2 0 1 1 0 012 0z"/><path d="M3 21a1 1 0 100 2h18a1 1 0 100-2H3z"/><path d="M7 23a1 1 0 110-2 1 1 0 010 2zM11 23a1 1 0 110-2 1 1 0 010 2zM15 23a1 1 0 110-2 1 1 0 010 2zM19 23a1 1 0 110-2 1 1 0 010 2z"/><path d="M3 17a1 1 0 110-2 1 1 0 010 2zM13 17a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 17a1 1 0 110-2 1 1 0 010 2zM17 17a1 1 0 110-2 1 1 0 010 2z"/><path d="M11 21a1 1 0 110-2 1 1 0 010 2zM15 21a1 1 0 110-2 1 1 0 010 2z"/><path d="M17 21a1 1 0 110-2 1 1 0 010 2zM21 21a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 19a1 1 0 110-2 1 1 0 010 2zM11 19a1 1 0 110-2 1 1 0 010 2z"/><path d="M15 19a1 1 0 110-2 1 1 0 010 2zM19 19a1 1 0 110-2 1 1 0 010 2z"/><path d="M3 19a1 1 0 110-2 1 1 0 010 2zM13 19a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 21a1 1 0 110-2 1 1 0 010 2zM17 21a1 1 0 110-2 1 1 0 010 2z"/><path d="M3 15a1 1 0 110-2 1 1 0 010 2zM13 15a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 15a1 1 0 110-2 1 1 0 010 2zM17 15a1 1 0 110-2 1 1 0 010 2z"/><path d="M11 15a1 1 0 110-2 1 1 0 010 2zM19 15a1 1 0 110-2 1 1 0 010 2z"/><path d="M15 15a1 1 0 110-2 1 1 0 010 2z"/><path d="M19 15a1 1 0 110-2 1 1 0 010 2z"/><path d="M3 13a1 1 0 110-2 1 1 0 010 2zM13 13a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 13a1 1 0 110-2 1 1 0 010 2zM17 13a1 1 0 110-2 1 1 0 010 2z"/><path d="M11 13a1 1 0 110-2 1 1 0 010 2zM15 13a1 1 0 110-2 1 1 0 010 2z"/><path d="M19 13a1 1 0 110-2 1 1 0 010 2z"/><path d="M3 11a1 1 0 110-2 1 1 0 010 2zM13 11a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 11a1 1 0 110-2 1 1 0 010 2zM17 11a1 1 0 110-2 1 1 0 010 2z"/><path d="M11 11a1 1 0 110-2 1 1 0 010 2zM15 11a1 1 0 110-2 1 1 0 010 2z"/><path d="M19 11a1 1 0 110-2 1 1 0 010 2z"/><path d="M3 9a1 1 0 110-2 1 1 0 010 2zM13 9a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 9a1 1 0 110-2 1 1 0 010 2zM17 9a1 1 0 110-2 1 1 0 010 2z"/><path d="M11 9a1 1 0 110-2 1 1 0 010 2zM15 9a1 1 0 110-2 1 1 0 010 2z"/><path d="M19 9a1 1 0 110-2 1 1 0 010 2z"/><path d="M3 7a1 1 0 110-2 1 1 0 010 2zM13 7a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 7a1 1 0 110-2 1 1 0 010 2zM17 7a1 1 0 110-2 1 1 0 010 2z"/><path d="M11 7a1 1 0 110-2 1 1 0 010 2zM15 7a1 1 0 110-2 1 1 0 010 2z"/><path d="M19 7a1 1 0 110-2 1 1 0 010 2z"/><path d="M3 5a1 1 0 110-2 1 1 0 010 2zM13 5a1 1 0 110-2 1 1 0 010 2z"/><path d="M7 5a1 1 0 110-2 1 1 0 010 2zM17 5a1 1 0 110-2 1 1 0 010 2z"/><path d="M11 5a1 1 0 110-2 1 1 0 010 2zM15 5a1 1 0 110-2 1 1 0 010 2z"/><path d="M19 5a1 1 0 110-2 1 1 0 010 2z"/>',
    discover: '<path d="M10 2a8 8 0 110 16 8 8 0 010-16zM9.09 9.09l4 4a1 1 0 001.414 0l4-4a1 1 0 00-1.414-1.414L13 12.586l-2.293-2.293a1 1 0 00-1.414 1.414z"/><circle cx="11" cy="13" r="1"/>',
    search: '<path d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z"/><path d="M15 17l2 2M17 17l2-2M17 17l-2 2"/><path d="M21 15a6 6 0 11-12 0 6 6 0 0112 0z"/><circle cx="17" cy="17" r="1"/>',
    close: '<path d="M18 6L6 18M6 6l12 12"/><circle cx="12" cy="12" r="1"/>',
    back: '<path d="M15 18l-6-6 6-6"/><path d="M9 18H3m12 0h-6M21 6a3 3 0 11-6 0 3 3 0 016 0z"/><circle cx="12" cy="6" r="1"/>',
    next: '<path d="M9 18l6-6-6-6"/><path d="M15 18h6m-6 0h6M3 6a3 3 0 116 0 3 3 0 01-6 0z"/><circle cx="12" cy="6" r="1"/>',
    heart: '<path d="M19.14 12.94c0.74-0.74 1.23-1.76 1.23-2.86 0-2.46-1.88-4.39-4.22-4.88-1.77-0.38-3.57 0.54-4.22 1.84C8.69 6.47 7 8.81 7 11.5c0 1.1 0.49 2.12 1.23 2.86C4.57 15.84 2 19.24 2 22c0 1.1 0.89 2 2 2h12c1.11 0 2-0.89 2-2 0-2.76-2.57-6.16-4.86-9.06z"/><circle cx="10" cy="12" r="1"/><circle cx="14" cy="12" r="1"/>',
    info: '<path d="M9 12h2v2H9zM12 6a6 6 0 110 12 6 6 0 010-12zM12 8a4 4 0 100 8 4 4 0 000-8z"/><path d="M12 14h.01M12 20v-2"/><path d="M12 18h.01"/><circle cx="12" cy="14" r="1"/>',
    share: '<path d="M8.68 15.44a5 5 0 006.88 0L21 12l-5.44-3.44a5 5 0 00-6.88 0L3 12l5.44 3.44z"/><path d="M12 22c1.11 0 2-0.89 2-2v-6a2 2 0 10-4 0v6a2 2 0 002 2zM13 8v6a2 2 0 11-4 0V8a2 2 0 114 0z"/><circle cx="12" cy="8" r="1"/>',
    delete: '<path d="M19 7l-.867 12.142A2 2 0 0116.133 21H7.867A2 2 0 017 19.142L6.143 7z"/><path d="M19 7v2m-4-2v2m-4-2v2m-4-2v2m-4-2v2m-4-2v2m-4-2v2m16-4v2m-4-2v2m-4-2v2m-4-2v2m-4-2v2m-4-2v2m16-4v2m-4-2v2m-4-2v2m-4-2v2m-4-2v2m-4-2v2M7 15l-2 3m2-3l2 3m2-3l2 3m2-3l2 3m2-3l2 3"/><circle cx="12" cy="12" r="1"/>',
    edit: '<path d="M15.232 5.232l3.536 3.536m-2.036-5.036a2.5 2.5 0 113.536 3.536L6.5 21.036H3v-3.572L16.732 3.732z"/><path d="M18 13.5a1.5 1.5 0 10-3 0 1.5 1.5 0 003 0z"/><circle cx="12" cy="12" r="1"/>',
    grid: '<path d="M4 4h16v16H4V4zm10 0H8v10h6V4zM4 20h6v-6H4v6zm10-6h6V4h-6v10z"/><path d="M4 4h16v16H4V4zM8 14h10v-6H8v6zM4 20h10v-6H4v6z"/><circle cx="12" cy="12" r="1"/><path d="M4 4h16v16H4V4zM10 20H6v-6h4v6zM14 20h4v-6h-4v6zM10 14h4v-6h-4v6zM14 14h4v-6h-4v6z"/><path d="M4 4h16v16H4V4zM20 20h-6v-6h6v6zM10 20h6v-6h-6v6zM20 14h-6v-6h6v6zM14 14h6v-6h-6v6z"/><circle cx="12" cy="12" r="1"/>',
    selectAll: '<path d="M9 16h10a1 1 0 001-1V7a1 1 0 00-1-1H9a1 1 0 00-1 1v8a1 1 0 001 1zm-4 0h-4a1 1 0 01-1-1V7a1 1 0 011-1h4a1 1 0 011 1v8a1 1 0 01-1 1zM21 12a1 1 0 01-1 1H4a1 1 0 01-1-1V3a1 1 0 011-1h16a1 1 0 011 1v8a1 1 0 01-1 1z"/><path d="M13 3h4v4h-4V3zM9 3h4v4H9V3zM3 9h4v4H3V9zM13 9h4v4h-4V9zM3 13h4v4H3v-4zM9 13h4v4H9v-4zM9 9h4V9H9zM9 13h4v4H9v-4zM13 13h4v4h-4v-4z"/><path d="M9 9h4v4H9zM13 13h4v4h-4z"/><circle cx="12" cy="12" r="1"/>',
    viewMonth: '<path d="M3 13h18v-2H3v2zm0-4h18V7H3v6zM3 21h18v-2H3v2z"/><path d="M3 15h18v-2H3v2zM3 9h18v-2H3v2z"/><circle cx="12" cy="12" r="1"/>',
    viewDay: '<path d="M3 7h18v2H3V7zm0 4h18v2H3v-2zm0 4h18v2H3v-2z"/><path d="M3 11h18v2H3v-2zM3 19h18v2H3v-2z"/><circle cx="12" cy="12" r="1"/>',
  };

  const svg = name => `<svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">${icons[name]}</svg>`;
  const esc = value => String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const labels = { photos: 'تصاویر', albums: 'آلبوم‌ها', highlights: 'برجسته‌ها', discover: 'کشف' };

  const state = { page: 0, tab: 'photos', media: [...sampleMedia], filter: 'all', search: false, query: '', month: false, viewer: null, zoom: false, scale: 1, panX: 0, panY: 0, album: null };
  let refreshLibraryOnClose = false;
  const PAGE_SIZE = 120;
  const app = document.querySelector('#app');
  const picker = document.querySelector('#files');

  const button = (action, icon, label, extra = '') =>
    `<button type="button" class="icon-button ${extra}" data-action="${action}" aria-label="${label}" title="${label}">${svg(icon)}</button>`;

  const tile = item => `<button type="button" class="tile" data-action="open" data-id="${item.id}" aria-label="باز کردن ${esc(item.file.name)}">${item.video ? `<span class="video-placeholder">${svg('photos')}</span><span class="play">▶</span>` : `<img src="${item.url}" alt="" loading="lazy" decoding="async">`}</button>`;

  const empty = (title, body = '', allowAdd = false) =>
    `<div class="empty"><div class="empty-icon">${svg('photos')}</div><strong>${title}</strong>${body ? `<p>${body}</p>` : ''}${allowAdd ? '<button type="button" class="add-photos" data-action="choose-files">انتخاب عکس و ویدیو</button><small>فایل‌ها فقط در مرورگر شما می‌مانند.</small>' : ''}</div>`;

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
    return `<div class="album-list">${groups.map(group => `<button class="album" data-action="album" data-album="${group.key}" type="button"><div class="album-cover">${group.list.slice(0, 4).map(x => x.video ? `<span class="album-video">${svg('photos')}</span>` : `<img src="${x.url}" alt="" loading="lazy" decoding="async">`).join('')}</div><div class="album-name">${group.name}</div><div class="album-count">${group.list.length}</div></button>`).join('')}</div>`;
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
      const tools = button('choose-files', 'add', 'انتخاب') + button('search', 'search', 'جستجو') + button('month', state.month ? 'viewDay' : 'viewMonth', state.month ? 'نمایش روزانه' : 'نمایش ماهانه');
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
    state.viewer = items[nextIndex].id; state.zoom = false; state.scale = 1; state.panX = 0; state.panY = 0;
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
    return `<div class="viewer" role="dialog" aria-label="نمایشگر تصویر"><div class="viewer-bar">${button('close-viewer','close','بستن')}<span>${index + 1} / ${items.length}</span><span style="width:32px"></span></div><div class="viewer-name">${esc(item.file.name)}</div><div class="viewer-media ${item.video ? '' : 'photo-surface'} ${state.zoom ? 'is-zoomed' : ''}">${media}</div><div class="viewer-controls">${button('previous','back','قبلی')}${button('next','next','بعدی')}</div><div class="viewer-actions">${button('favorite','heart',item.favorite ? 'حذف از موردعلاقه‌ها' : 'افزودن به موردعلاقه‌ها',item.favorite ? 'favorite' : '')}${button('details','info','جزئیات')}${button('share','share','اشتراک‌گذاری')}${button('delete','delete','حذف','danger')}</div></div>`;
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
    if (!isSwipe && Math.abs(dx) > 20 && Math.abs(dx) > Math.abs(dy) * 1.5) isSwipe = true;
    if (isSwipe && Math.abs(dx) > Math.abs(dy)) event.preventDefault();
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
    if (action === 'open') { state.viewer = target.dataset.id; state.zoom = false; state.scale = 1; state.panX = 0; state.panY = 0; renderViewer(); return; }
    if (action === 'close-viewer') { state.viewer = null; state.zoom = false; renderViewer(); if (refreshLibraryOnClose) { refreshLibraryOnClose = false; render(); } return; }
    if (action === 'previous' || action === 'next') { if (moveViewer(action === 'previous' ? -1 : 1)) renderViewer(); return; }
    if (action === 'favorite') { const item = state.media.find(x => x.id === state.viewer); if (item) { item.favorite = !item.favorite; refreshLibraryOnClose = true; renderViewer(); } return; }
    if (action === 'details') { const item = state.media.find(x => x.id === state.viewer); if (item) alert(`${item.file.name}\n${item.file.type || '—'}\n${(item.file.size / 1024 / 1024).toFixed(2)} MB`); return; }
    if (action === 'share') { const item = state.media.find(x => x.id === state.viewer); if (item) alert('اشتراک‌گذاری: ' + item.file.name); return; }
    if (action === 'delete') { if (confirm('این عکس حذف شود؟')) { state.media = state.media.filter(x => x.id !== state.viewer); state.viewer = null; state.zoom = false; render(); } return; }
    if (action === 'page-prev' || action === 'page-next') { state.page = Math.max(0, state.page + (action === 'page-next' ? 1 : -1)); render(true); return; }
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
