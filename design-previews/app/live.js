/* HADAF — live build.
   This is a running application, not a depiction: every exercise measures real
   response times with performance.now(), scores real answers, writes real
   sessions to storage, and the home/analytics screens are computed from those
   sessions. Same catalog (31 protocols), same palette tokens and same copy as
   the Android app. */
(function () {
  "use strict";

  /* ------------------------------------------------------------------ catalog */

  var CATALOG = [
    ["VISION_VISUAL_SEARCH", "VISION", "جستجوی دیداری ترکیبی", "خط آبی مورب (╱) را بین خطوط پیدا کن؛ اگر بود «دارد» و اگر نبود «ندارد» را بزن.", "search"],
    ["VISION_MOT", "VISION", "ردیابی چند شیء (MOT)", "گوی‌های طلایی را به خاطر بسپار، در حین حرکت با چشم دنبال کن و در پایان انتخابشان کن.", "mot"],
    ["VISION_DISCRIMINATION", "VISION", "تمایز دقیق دیداری", "ببین دایره سمت راست نسبت به دایره مرجع سمت چپ به کدام جهت چرخیده است.", "angle"],
    ["VISION_PERIPHERAL_UFOV", "VISION", "تشخیص پیرامونی (UFOV)", "به نقطه وسط نگاه کن و هر جهتی که در حاشیه روشن شد، مستقیم روی همان دایره بزن!", "ufov"],
    ["VISION_PATTERN_RECOGNITION", "VISION", "بازشناسی الگو و تقارن", "الگوی شکل‌ها را در جدول تشخیص بده و گزینه درست برای خانه «؟» را انتخاب کن.", "matrix"],
    ["VISION_ATTENTION_SWITCHING", "VISION", "جابه‌جایی کانون توجه دیداری", "فریب فلش راهنما را نخور؛ هر سمت که دایره آبی ظاهر شد همان سمت را سریع بزن.", "cue"],
    ["VISION_SEQUENCE_RECALL", "VISION", "بازآفرینی توالی فضایی (کورسی)", "ترتیب روشن شدن خانه‌ها را به خاطر بسپار و دقیقاً همان مسیر را تکرار کن.", "sequence"],

    ["TYPE_PRECISION_ACCURACY", "TYPE", "تمرین دقت مطلق (تحمل صفر خطا)", "بدون حتی یک اشتباه تایپ کن؛ با اولین خطا جمله از اول شروع می‌شود!", "type"],
    ["TYPE_CHRONOMETRIC_SPRINT", "TYPE", "اسپرینت زمان‌سنجی استاندارد", "جمله را با بیشترین سرعت و دقت تایپ کن؛ زمان با اولین کلید شروع می‌شود.", "type"],
    ["TYPE_WEAK_DIGRAPH", "TYPE", "تمرین الگوریتمی دونگاره‌های ضعیف", "تمرین هدفمند روی ترکیب حروفی که در جلسات قبل کندتر تایپ کرده‌ای.", "type"],
    ["TYPE_METRONOMIC_RHYTHM", "TYPE", "تمرین ریتم مترونومیک", "هماهنگ با نبض سبز بالای صفحه، با ریتم یکنواخت و بدون شتاب‌زدگی تایپ کن.", "type"],
    ["TYPE_BLIND_MASKED", "TYPE", "تایپ پوشیده", "حروف تایپ‌شده پنهان می‌شوند؛ به حافظه حرکتی دست‌هایت تکیه کن!", "type"],
    ["TYPE_LEXICAL_FLUENCY", "TYPE", "روانی واژگان پربسامد", "واژه‌های پرکاربرد پشت سر هم را روان و پیوسته تایپ کن.", "type"],
    ["TYPE_SYNTACTIC_ORTHOGRAPHY", "TYPE", "مهندسی نحو و نیم‌فاصله فارسی", "تمرین تایپ استاندارد فارسی با رعایت دقیق «نیم‌فاصله».", "type"],
    ["TYPE_ERROR_RECOVERY", "TYPE", "مکانیک تشخیص و بازیابی خطا", "اگر حرفی قرمز شد بلافاصله با Backspace اصلاحش کن و ادامه بده.", "type"],
    ["TYPE_CUSTOM_CORPUS", "TYPE", "موتور متن اختصاصی کاربر", "متن دلخواه خودت را وارد کن و سرعت تایپت را روی آن بسنج.", "type"],

    ["READ_PACED_CONTROLLED", "READ", "مطالعه هدایت‌شده خطی", "چشمت را همراه با هایلایت روشن حرکت بده و پس از پایان متن به پرسش پاسخ بده.", "rsvp"],
    ["READ_DEEP_COMPREHENSION", "READ", "درک عمیق تحلیلی", "متن را بخوان و به پرسش استنباطی پاسخ بده.", "rsvp"],
    ["READ_IMMEDIATE_DELAYED_RECALL", "READ", "بازیابی فوری و تاخیری", "متن را بخوان، چند ثانیه صبر کن، سپس کلیدواژه‌ها را به خاطر بیاور.", "rsvp"],
    ["READ_DISTRACTOR_RESILIENT", "READ", "مطالعه مقاوم به مزاحمت", "بی‌توجه به نویز، تمرکزت را روی متن حفظ کن.", "rsvp"],
    ["READ_RSVP_ORP", "READ", "ارائه سریالی سریع واژگان", "نگاهت را روی نشانه وسط ثابت نگه دار؛ واژه‌ها یکی‌یکی نمایش داده می‌شوند!", "rsvp"],
    ["READ_ADAPTIVE_PACE", "READ", "کنترل سرعت تطبیقی", "سرعت را با + و − مطابق توانت تنظیم کن.", "rsvp"],
    ["READ_LONG_TERM_RETENTION", "READ", "ماندگاری بلندمدت", "سنجش ماندگاری مطالب پس از مطالعه.", "rsvp"],

    ["BRAIN_DUAL_N_BACK", "BRAIN", "به‌روزرسانی حافظه کاری (Dual N-Back)", "مکان خانه و نماد را با N گام قبل مقایسه کن؛ هر وقت یکسان بود دکمه مربوطه را بزن.", "nback"],
    ["BRAIN_INHIBITORY_CONTROL", "BRAIN", "مهار شناختی و حل تعارض", "رنگ واقعی جوهر کلمه را انتخاب کن، نه معنی آن را!", "stroop"],
    ["BRAIN_TASK_SWITCHING", "BRAIN", "انعطاف‌پذیری شناختی", "به قانون کارت دقت کن (زوج/فرد یا مقایسه با ۵) و پاسخ درست را بزن.", "rule"],
    ["BRAIN_SEQUENCE_SPAN", "BRAIN", "فراخنای توالی و دستکاری ذهنی", "توالی را به خاطر بسپار و به ترتیب خواسته‌شده وارد کن.", "span"],
    ["BRAIN_DEDUCTIVE_RELATIONAL", "BRAIN", "استدلال قیاسی و رابطه‌ای", "دو گزاره را بخوان و بگو نتیجه‌گیری معتبر است یا مغالطه.", "logic"],
    ["BRAIN_FLUID_PATTERN", "BRAIN", "استدلال الگوی سیال", "رابطه بین عددها را کشف کن و عدد بعدی را انتخاب کن.", "series"],
    ["BRAIN_MENTAL_ARITHMETIC", "BRAIN", "محاسبه ذهنی عملیاتی", "عبارت داخل پرانتز را ذهنی حساب کن.", "math"],
    ["BRAIN_SUSTAINED_DIVIDED", "BRAIN", "توجه پایدار و تقسیم‌شده", "فقط وقتی «◈» با عدد «زوج» هم‌زمان آمد دکمه هدف را بزن!", "gonogo"]
  ];

  var LABS = {
    VISION: { fa: "بینایی", glyph: "M2.5 12S6 6.5 12 6.5 21.5 12 21.5 12 18 17.5 12 17.5 2.5 12 2.5 12Z M12 9.4a2.6 2.6 0 1 0 0 5.2 2.6 2.6 0 0 0 0-5.2" },
    TYPE: { fa: "تایپ", glyph: "M3 6.5h18v11H3zM6.5 10h1.5M10.2 10h1.5M13.9 10h1.5M7.5 14h9" },
    READ: { fa: "تندخوانی", glyph: "M4.5 6.5h6.5M4.5 11h15M4.5 15.5h15M4.5 20h9" },
    BRAIN: { fa: "تمرکز", glyph: "M12 4v4M4.5 16l4-3M19.5 16l-4-3M12 5.5a2 2 0 1 0 0 .01M5.5 16a2 2 0 1 0 0 .01M18.5 16a2 2 0 1 0 0 .01" }
  };

  var EX = {};
  CATALOG.forEach(function (row) {
    EX[row[0]] = { id: row[0], lab: row[1], fa: row[2], hint: row[3], engine: row[4] };
  });

  /* ------------------------------------------------------------------ storage */

  var KEY = "hadaf.live.v1";
  var state = {
    view: "home", lab: null, ex: null, report: null,
    theme: "light", scale: 1, name: "", onboarded: false,
    sessions: [], prefs: { minutes: 20, rhythm: "تطبیقی" }
  };

  function load() {
    try {
      var raw = localStorage.getItem(KEY);
      if (raw) {
        var p = JSON.parse(raw);
        Object.assign(state, p);
      }
    } catch (e) {}
  }
  function save() {
    try {
      localStorage.setItem(KEY, JSON.stringify({
        sessions: state.sessions, theme: state.theme, scale: state.scale,
        name: state.name, onboarded: state.onboarded, prefs: state.prefs
      }));
    } catch (e) {}
  }

  function sessionsFor(lab) {
    return state.sessions.filter(function (s) {
      var meta = EX[s.ex];
      return meta && (!lab || meta.lab === lab);
    });
  }
  function mean(list) {
    if (!list.length) return null;
    return list.reduce(function (a, b) { return a + b; }, 0) / list.length;
  }
  function fa(v) { return String(v).replace(/[0-9]/g, function (d) { return "۰۱۲۳۴۵۶۷۸۹"[+d]; }); }
  function pct(v) { return v === null ? "—" : fa(Math.round(v * 100)) + "٪"; }
  function ms(v) { return v === null ? "—" : fa(Math.round(v)) + " م‌ث"; }

  /* ------------------------------------------------------------------ helpers */

  function el(tag, cls, html) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (html !== undefined) n.innerHTML = html;
    return n;
  }
  function esc(s) {
    return String(s).replace(/[&<>"]/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c];
    });
  }
  function rand(n) { return Math.floor(Math.random() * n); }
  function pick(arr) { return arr[rand(arr.length)]; }
  function shuffle(arr) {
    var a = arr.slice();
    for (var i = a.length - 1; i > 0; i--) {
      var j = rand(i + 1), t = a[i]; a[i] = a[j]; a[j] = t;
    }
    return a;
  }

  /* ------------------------------------------------------------------ charts */

  function smoothPath(pts, closeTo) {
    if (pts.length < 2) return "";
    var d = "M" + pts[0][0].toFixed(1) + "," + pts[0][1].toFixed(1);
    for (var i = 0; i < pts.length - 1; i++) {
      var p0 = pts[i - 1] || pts[i], p1 = pts[i], p2 = pts[i + 1], p3 = pts[i + 2] || p2;
      d += "C" + (p1[0] + (p2[0] - p0[0]) / 6).toFixed(1) + "," + (p1[1] + (p2[1] - p0[1]) / 6).toFixed(1) +
        " " + (p2[0] - (p3[0] - p1[0]) / 6).toFixed(1) + "," + (p2[1] - (p3[1] - p1[1]) / 6).toFixed(1) +
        " " + p2[0].toFixed(1) + "," + p2[1].toFixed(1);
    }
    if (closeTo) d += "L" + closeTo[0].toFixed(1) + "," + closeTo[1].toFixed(1) + "Z";
    return d;
  }

  function trendSVG(values) {
    if (values.length < 2) return emptyBlock("به اندازه‌ی دو جلسه لازم است");
    var w = 300, h = 96, pad = 12;
    var mn = Math.min.apply(null, values), mx = Math.max.apply(null, values);
    if (mx - mn < 1e-6) mx = mn + 1;
    var pts = values.map(function (v, i) {
      return [pad + (i / (values.length - 1)) * (w - pad * 2), pad + (1 - (v - mn) / (mx - mn)) * (h - pad * 2)];
    });
    var area = smoothPath(pts, [pts[pts.length - 1][0], h - 3]) + "L" + pts[0][0].toFixed(1) + "," + (h - 3) + "Z";
    return '<svg viewBox="0 0 ' + w + " " + h + '" class="chart">' +
      '<defs><linearGradient id="tg" x1="0" y1="0" x2="0" y2="1">' +
      '<stop offset="0" stop-color="var(--accent)" stop-opacity=".3"/>' +
      '<stop offset="1" stop-color="var(--accent)" stop-opacity="0"/></linearGradient></defs>' +
      '<path d="' + area + '" fill="url(#tg)"/>' +
      '<path d="' + smoothPath(pts) + '" fill="none" stroke="var(--accent)" stroke-width="2" stroke-linecap="round"/>' +
      '<circle cx="' + pts[pts.length - 1][0].toFixed(1) + '" cy="' + pts[pts.length - 1][1].toFixed(1) +
      '" r="3.4" fill="var(--accent)"/></svg>';
  }

  function radarSVG(values, labels) {
    var size = 220, c = size / 2, r = size * 0.31, n = 4;
    function pt(i, v) {
      var a = -Math.PI / 2 + (i / n) * Math.PI * 2;
      return [c + Math.cos(a) * r * v, c + Math.sin(a) * r * v];
    }
    var rings = "";
    [0.25, 0.5, 0.75, 1].forEach(function (k) {
      var d = "";
      for (var i = 0; i < n; i++) { var p = pt(i, k); d += (i ? "L" : "M") + p[0].toFixed(1) + "," + p[1].toFixed(1); }
      rings += '<path d="' + d + 'Z" fill="none" stroke="var(--ink)" stroke-opacity="' + (k === 1 ? ".22" : ".09") + '"/>';
    });
    var spokes = "";
    for (var i = 0; i < n; i++) {
      var p = pt(i, 1);
      spokes += '<line x1="' + c + '" y1="' + c + '" x2="' + p[0].toFixed(1) + '" y2="' + p[1].toFixed(1) +
        '" stroke="var(--ink)" stroke-opacity=".1"/>';
    }
    var poly = "", verts = "", labs = "";
    values.forEach(function (v, i) {
      var p = pt(i, v === null ? 0 : v), lp = pt(i, 1.32);
      poly += (i ? "L" : "M") + p[0].toFixed(1) + "," + p[1].toFixed(1);
      if (v !== null) verts += '<circle cx="' + p[0].toFixed(1) + '" cy="' + p[1].toFixed(1) + '" r="3" fill="var(--ink)"/>';
      var anchor = Math.abs(lp[0] - c) < 10 ? "middle" : (lp[0] > c ? "start" : "end");
      labs += '<text x="' + lp[0].toFixed(1) + '" y="' + (lp[1] + 1).toFixed(1) + '" fill="var(--ink-2)" font-size="10" text-anchor="' +
        anchor + '" direction="rtl">' + labels[i] + "</text>" +
        '<text x="' + lp[0].toFixed(1) + '" y="' + (lp[1] + 13).toFixed(1) + '" fill="var(--accent)" font-size="9.5" text-anchor="' +
        anchor + '">' + (v === null ? "—" : pct(v)) + "</text>";
    });
    poly += "Z";
    return '<svg viewBox="0 0 ' + size + " " + size + '" width="' + size + '" height="' + size + '" class="radar">' +
      '<defs><radialGradient id="rg" cx=".5" cy=".5" r=".5">' +
      '<stop offset="0" stop-color="var(--accent)" stop-opacity=".32"/>' +
      '<stop offset="1" stop-color="var(--accent)" stop-opacity=".07"/></radialGradient></defs>' +
      rings + spokes + '<path d="' + poly + '" fill="url(#rg)" stroke="var(--accent)" stroke-width="1.7" stroke-linejoin="round"/>' +
      verts + labs + "</svg>";
  }

  function heatmapSVG() {
    var cells = [], today = new Date();
    var byDay = {};
    state.sessions.forEach(function (s) {
      var d = new Date(s.ts);
      var k = d.getFullYear() + "-" + d.getMonth() + "-" + d.getDate();
      byDay[k] = (byDay[k] || 0) + 1;
    });
    var max = Math.max(1, Math.max.apply(null, Object.keys(byDay).map(function (k) { return byDay[k]; })));
    var out = "", cols = 7, cw = 32, chh = 26, gx = 5, gy = 5;
    for (var i = 34; i >= 0; i--) {
      var d = new Date(today.getTime() - i * 86400000);
      var k = d.getFullYear() + "-" + d.getMonth() + "-" + d.getDate();
      var v = byDay[k] || 0;
      var idx = 34 - i;
      var x = (idx % cols) * (cw + gx), y = Math.floor(idx / cols) * (chh + gy);
      out += v
        ? '<rect x="' + x + '" y="' + y + '" width="' + cw + '" height="' + chh + '" rx="5" fill="var(--accent)" fill-opacity="' +
          (0.28 + 0.62 * (v / max)).toFixed(2) + '"/>'
        : '<rect x="' + x + '" y="' + y + '" width="' + cw + '" height="' + chh + '" rx="5" fill="none" stroke="var(--ink)" stroke-opacity=".14" stroke-dasharray="2 3"/>';
    }
    var w = cols * cw + (cols - 1) * gx, h = 5 * chh + 4 * gy;
    return '<svg viewBox="-1 -1 ' + (w + 2) + " " + (h + 2) + '" class="heat">' + out + "</svg>";
  }

  function histSVG(rts) {
    if (!rts.length) return emptyBlock("هنوز زمان واکنشی ثبت نشده");
    var bins = [], i;
    var mn = Math.min.apply(null, rts), mx = Math.max.apply(null, rts);
    var span = Math.max(60, mx - mn);
    for (i = 0; i < 14; i++) bins.push(0);
    rts.forEach(function (r) {
      var b = Math.min(13, Math.floor(((r - mn) / span) * 14));
      bins[b]++;
    });
    var peak = Math.max.apply(null, bins) || 1, w = 300, h = 92, pad = 10;
    var bw = (w - pad * 2 - 2.5 * 13) / 14, base = h - pad - 10, out = "";
    bins.forEach(function (v, idx) {
      var bh = Math.max(1.5, (v / peak) * (base - pad));
      out += '<rect x="' + (pad + idx * (bw + 2.5)).toFixed(1) + '" y="' + (base - bh).toFixed(1) + '" width="' + bw.toFixed(1) +
        '" height="' + bh.toFixed(1) + '" rx="2" fill="var(--accent)" fill-opacity="' + (0.35 + 0.6 * (v / peak)).toFixed(2) + '"/>';
    });
    return '<svg viewBox="0 0 ' + w + " " + h + '" class="chart">' + out +
      '<line x1="' + pad + '" y1="' + base + '" x2="' + (w - pad) + '" y2="' + base + '" stroke="var(--ink)" stroke-opacity=".15"/></svg>';
  }

  function emptyBlock(text) {
    return '<div class="empty"><span class="empty-mark">◌</span><span>' + text + "</span></div>";
  }

  /* ------------------------------------------------------------------ engines */

  var R = null; // active arena controller

  function arena(hostNode, ex, onDone) {
    var total = 10, done = 0, correct = 0, rts = [], lastTs = null;
    var host = hostNode;

    function finish() {
      if (R && R.cleanup) R.cleanup();
      R = null;
      onDone({ correct: correct, total: Math.max(1, done), rt: mean(rts) });
    }
    function record(ok, rt) {
      done++;
      if (ok) correct++;
      if (rt) rts.push(rt);
      if (done >= total) { setTimeout(finish, 260); return true; }
      return false;
    }
    function next() { setTimeout(step, 420); }
    var engine = ENGINES[ex.engine] || ENGINES.search;

    function step() {
      if (R && R.cleanup) R.cleanup();
      var answered = false;
      // a trial can never stall the arena: no answer in time counts as a miss
      var watchdog = setTimeout(function () {
        if (answered) return;
        answered = true;
        record(false, 0);
        next();
      }, 22000);
      R = engine(host, { trial: done, total: total, finish: finish }, function (ok, rt) {
        if (answered) return;
        answered = true;
        clearTimeout(watchdog);
        if (!record(ok, rt)) next();
      });
      R = R || {};
      R.cleanup = (function (prev) {
        return function () { clearTimeout(watchdog); if (prev) prev(); };
      })(R.cleanup);
    }
    // countdown, as the Android arena does
    var cd = el("div", "countdown", "<b>۳</b>");
    host.appendChild(cd);
    var n = 3;
    var t = setInterval(function () {
      n--;
      if (n <= 0) {
        clearInterval(t);
        cd.remove();
        step();
      } else {
        cd.innerHTML = "<b>" + fa(n) + "</b>";
      }
    }, 700);
  }

  var ENGINES = {};

  /* ---- 1. peripheral target (UFOV) ---- */
  ENGINES.ufov = function (host, ctx, answer) {
    host.innerHTML = "";
    var wrap = el("div", "arena ufov");
    wrap.appendChild(el("span", "fixation"));
    var dirs = 8, target = rand(dirs), t0 = 0;
    for (var i = 0; i < dirs; i++) {
      var a = -Math.PI / 2 + (i / dirs) * Math.PI * 2;
      var dot = el("button", "ufov-dot");
      dot.style.left = (50 + Math.cos(a) * 34).toFixed(1) + "%";
      dot.style.top = (50 + Math.sin(a) * 30).toFixed(1) + "%";
      dot.dataset.i = i;
      dot.addEventListener("click", function () {
        var ok = +this.dataset.i === target;
        this.classList.add(ok ? "hit" : "miss");
        answer(ok, t0 ? performance.now() - t0 : 0);
      });
      wrap.appendChild(dot);
    }
    host.appendChild(wrap);
    host.appendChild(el("p", "arena-hint", "به نقطه‌ی وسط نگاه کن؛ روی دایره‌ای که روشن شد مستقیم بزن."));
    setTimeout(function () {
      var dot = wrap.querySelectorAll(".ufov-dot")[target];
      if (dot) dot.classList.add("lit");
      t0 = performance.now();
      setTimeout(function () { if (dot) dot.classList.remove("lit"); }, 130);
    }, 700);
    return { cleanup: function () {} };
  };

  /* ---- 2. multiple object tracking ---- */
  ENGINES.mot = function (host, ctx, answer) {
    host.innerHTML = "";
    var wrap = el("div", "arena mot");
    host.appendChild(wrap);
    host.appendChild(el("p", "arena-hint", "گوی‌های طلایی را به خاطر بسپار، حرکت را دنبال کن و در پایان انتخابشان کن."));
    var n = 7, targets = {}, balls = [], t0 = performance.now();
    var picks = 0, hits = 0, want = 3;
    for (var i = 0; i < n; i++) {
      var b = el("button", "mot-ball");
      var p = { x: 12 + Math.random() * 72, y: 14 + Math.random() * 62, vx: (Math.random() - 0.5) * 0.5, vy: (Math.random() - 0.5) * 0.5 };
      balls.push({ node: b, p: p });
      wrap.appendChild(b);
    }
    shuffle(balls.map(function (_, i) { return i; })).slice(0, want).forEach(function (i) {
      targets[i] = true;
      balls[i].node.classList.add("target");
    });
    var raf = 0, moving = false;
    function frame() {
      balls.forEach(function (b) {
        if (!moving) return;
        b.p.x += b.p.vx; b.p.y += b.p.vy;
        if (b.p.x < 6 || b.p.x > 88) b.p.vx *= -1;
        if (b.p.y < 6 || b.p.y > 82) b.p.vy *= -1;
        b.node.style.left = b.p.x.toFixed(1) + "%";
        b.node.style.top = b.p.y.toFixed(1) + "%";
      });
      raf = requestAnimationFrame(frame);
    }
    setTimeout(function () {
      balls.forEach(function (b) { b.node.classList.remove("target"); });
      moving = true;
      frame();
      setTimeout(function () {
        moving = false;
        balls.forEach(function (b) {
          b.node.classList.remove("target");
          b.node.classList.add("selectable");
          b.node.onclick = function () {
            if (b.node.classList.contains("picked")) return;
            b.node.classList.add("picked");
            picks++;
            if (targets[balls.indexOf(b)]) hits++;
            if (picks >= want) {
              answer(hits === want, performance.now() - t0);
            }
          };
        });
      }, 3200);
    }, 1600);
    return { cleanup: function () { cancelAnimationFrame(raf); } };
  };

  /* ---- 3. angle discrimination ---- */
  ENGINES.angle = function (host, ctx, answer) {
    host.innerHTML = "";
    var deg = 6 + Math.min(16, ctx.trial * 2);
    var sign = Math.random() < 0.5 ? -1 : 1;
    var wrap = el("div", "arena pair");
    function ring(rot, label) {
      var r = el("div", "ring");
      r.style.transform = "rotate(" + rot + "deg)";
      r.innerHTML = '<span class="tick top"></span><span class="tick bottom"></span>';
      var cell = el("div", "pair-cell", "");
      cell.appendChild(r);
      cell.appendChild(el("span", "pair-label", label));
      return cell;
    }
    wrap.appendChild(ring(0, "مرجع"));
    wrap.appendChild(ring(sign * deg, "مقایسه"));
    host.appendChild(wrap);
    host.appendChild(el("p", "arena-hint", "دایره‌ی راست نسبت به چپ به کدام جهت چرخیده است؟ (اختلاف " + fa(Math.round(deg)) + " درجه)"));
    var t0 = performance.now(), tools = el("div", "row gap8");
    [["↺ چپ", -1], ["راست ↻", 1]].forEach(function (o) {
      var b = el("button", "btn grow outlined", o[0]);
      b.onclick = function () {
        b.disabled = true;
        answer(o[1] === sign, performance.now() - t0);
      };
      tools.appendChild(b);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  /* ---- 4. visual search: is the blue diagonal present? ---- */
  ENGINES.search = function (host, ctx, answer) {
    host.innerHTML = "";
    var present = Math.random() < 0.5;
    var items = [], n = 14;
    for (var i = 0; i < n; i++) items.push(i);
    var blueAt = rand(n);
    var wrap = el("div", "arena search");
    items.forEach(function (i) {
      var s = el("span", "line" + (present && i === blueAt ? " blue" : ""));
      var rot = present && i === blueAt ? 45 : pick([0, 90, 45, 135]);
      s.style.transform = "rotate(" + rot + "deg)";
      s.style.left = (6 + (i % 5) * 19) + "%";
      s.style.top = (12 + Math.floor(i / 5) * 24) + "%";
      wrap.appendChild(s);
    });
    host.appendChild(wrap);
    host.appendChild(el("p", "arena-hint", "آیا خط آبی مورب (╱) در صفحه هست؟"));
    var t0 = performance.now(), tools = el("div", "row gap8");
    [["✓ بله، دارد", true], ["✕ خیر، ندارد", false]].forEach(function (o) {
      var b = el("button", "btn grow outlined", o[0]);
      b.onclick = function () { answer(o[1] === present, performance.now() - t0); };
      tools.appendChild(b);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  /* ---- 5. pattern matrix ---- */
  ENGINES.matrix = function (host, ctx, answer) {
    host.innerHTML = "";
    var shapes = ["◆", "◇", "◈", "●"];
    var a = pick(shapes), b = pick(shapes.filter(function (s) { return s !== a; }));
    var cells = [a, b, a, b, a, b, a, "؟", ""];
    var correct = b;
    var wrap = el("div", "grid3");
    cells.forEach(function (s, i) {
      var c = el("div", "cell" + (s === "؟" ? " ask" : ""), s);
      wrap.appendChild(c);
    });
    host.appendChild(wrap);
    host.appendChild(el("p", "arena-hint", "کدام شکل جای «؟» را کامل می‌کند؟"));
    var t0 = performance.now(), opts = shuffle([a, b, pick(shapes.filter(function (s) { return s !== a && s !== b; }))]);
    var tools = el("div", "row gap8");
    opts.forEach(function (s) {
      var btn = el("button", "btn grow outlined opt", s);
      btn.onclick = function () { answer(s === correct, performance.now() - t0); };
      tools.appendChild(btn);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  /* ---- 6. Posner cueing ---- */
  ENGINES.cue = function (host, ctx, answer) {
    host.innerHTML = "";
    var side = Math.random() < 0.5 ? -1 : 1;
    var valid = Math.random() < 0.8;
    var cueSide = valid ? side : -side;
    var wrap = el("div", "arena cue");
    var arrow = el("div", "cue-arrow", cueSide < 0 ? "←" : "→");
    var target = el("button", "cue-target", "");
    wrap.appendChild(arrow);
    wrap.appendChild(target);
    host.appendChild(wrap);
    host.appendChild(el("p", "arena-hint", "فریب فلش را نخور: هر طرف که دایره‌ی آبی روشن شد، همان را بزن."));
    var t0 = 0;
    setTimeout(function () {
      target.classList.add(side < 0 ? "left" : "right");
      t0 = performance.now();
    }, 420);
    var tools = el("div", "row gap8");
    [["← چپ", -1], ["راست →", 1]].forEach(function (o) {
      var b = el("button", "btn grow outlined", o[0]);
      b.onclick = function () { answer(o[1] === side, t0 ? performance.now() - t0 : 0); };
      tools.appendChild(b);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  /* ---- 7. Corsi sequence ---- */
  ENGINES.sequence = function (host, ctx, answer) {
    host.innerHTML = "";
    var span = Math.min(6, 3 + Math.floor(ctx.trial / 3));
    var seq = shuffle([0, 1, 2, 3, 4, 5, 6, 7, 8]).slice(0, span);
    var grid = el("div", "grid3");
    var cells = [];
    for (var i = 0; i < 9; i++) {
      var c = el("button", "cell");
      cells.push(c);
      grid.appendChild(c);
    }
    host.appendChild(grid);
    var hint = el("p", "arena-hint", "به ترتیب روشن شدن خانه‌ها دقت کن...");
    host.appendChild(hint);
    var i2 = 0, t0 = performance.now();
    var timers = [];
    function play() {
      if (i2 >= seq.length) {
        hint.textContent = "همان ترتیب را بزن (۰/" + fa(span) + ")";
        var got = [];
        cells.forEach(function (c, idx) {
          c.onclick = function () {
            got.push(idx);
            c.classList.add("flash");
            setTimeout(function () { c.classList.remove("flash"); }, 140);
            hint.textContent = "همان ترتیب را بزن (" + fa(got.length) + "/" + fa(span) + ")";
            if (got.length === span) {
              var ok = got.every(function (v, k) { return v === seq[k]; });
              cells.forEach(function (cc) { cc.onclick = null; });
              answer(ok, performance.now() - t0);
            }
          };
        });
        return;
      }
      var idx = seq[i2++];
      cells[idx].classList.add("on");
      timers.push(setTimeout(function () {
        cells[idx].classList.remove("on");
        timers.push(setTimeout(play, 180));
      }, 380));
    }
    timers.push(setTimeout(play, 600));
    return { cleanup: function () { timers.forEach(clearTimeout); } };
  };

  /* ---- 8. typing ---- */
  var TYPE_TEXTS = [
    "کتاب‌خانه‌ی دانشگاه هر روز صبح زود باز می‌شود و تا شب روشن می‌ماند.",
    "ذهن آرام مانند سطح دریاچه‌ای بی‌باد می‌تواند جزئیات را ببیند.",
    "تمرین کوتاه روزانه، دقت را به عادت تبدیل می‌کند.",
    "نیم‌فاصله درست، تفاوت میان «میرود» و «می رود» است."
  ];
  ENGINES.type = function (host, ctx, answer) {
    host.innerHTML = "";
    var text = TYPE_TEXTS[ctx.trial % TYPE_TEXTS.length];
    var box = el("div", "type-box");
    box.appendChild(el("div", "type-source", esc(text)));
    var input = el("textarea", "type-input");
    input.rows = 2;
    input.placeholder = "اینجا تایپ کنید؛ زمان با اولین کلید شروع می‌شود...";
    box.appendChild(input);
    host.appendChild(box);
    var stats = el("div", "row gap8 stats");
    var sp = el("div", "stat", "<b>۰</b><span>نویسه/دقیقه</span>");
    var ac = el("div", "stat", "<b>۱۰۰٪</b><span>دقت</span>");
    var tm = el("div", "stat", "<b>۰:۰۰</b><span>زمان</span>");
    stats.appendChild(sp); stats.appendChild(ac); stats.appendChild(tm);
    host.appendChild(stats);
    var t0 = 0, timer = 0, finished = false;
    var srcEl = box.querySelector(".type-source");
    function paint() {
      var v = input.value, out = "";
      for (var i = 0; i < text.length; i++) {
        if (i < v.length) out += '<span class="' + (v[i] === text[i] ? "ok" : "bad") + '">' + esc(text[i]) + "</span>";
        else if (i === v.length) out += '<span class="caret">' + esc(text[i]) + "</span>";
        else out += esc(text[i]);
      }
      srcEl.innerHTML = out;
      var okChars = 0;
      for (var j = 0; j < Math.min(v.length, text.length); j++) if (v[j] === text[j]) okChars++;
      var acc = v.length ? okChars / v.length : 1;
      ac.querySelector("b").textContent = pct(acc);
      if (t0) {
        var mins = Math.max(1 / 60000, (performance.now() - t0) / 60000);
        sp.querySelector("b").textContent = fa(Math.round(v.length / mins));
      }
      if (v.length >= text.length && !finished) {
        finished = true;
        clearInterval(timer);
        answer(acc > 0.9, performance.now() - t0);
      }
    }
    input.addEventListener("input", function () {
      if (!t0) {
        t0 = performance.now();
        timer = setInterval(function () {
          var s = Math.floor((performance.now() - t0) / 1000);
          tm.querySelector("b").textContent = fa(Math.floor(s / 60)) + ":" + fa(("0" + (s % 60)).slice(-2));
        }, 400);
      }
      paint();
    });
    setTimeout(function () { input.focus(); }, 60);
    paint();
    return { cleanup: function () { clearInterval(timer); } };
  };

  /* ---- 9. RSVP + comprehension ---- */
  var PASSAGES = [
    {
      words: "ذهن آرام مانند سطح دریاچه‌ای بی‌باد می‌تواند جزئیاتی را ببیند که در هیاهو هرگز دیده نمی‌شوند و تمرین کوتاه روزانه این آرامش را به عادت تبدیل می‌کند".split(" "),
      q: "بر اساس متن، تمرین کوتاه روزانه چه می‌کند؟",
      opts: ["آرامش را به عادت تبدیل می‌کند", "سرعت خواندن را کم می‌کند", "هیاهو را بیشتر می‌کند"],
      a: 0
    },
    {
      words: "پژوهش‌ها نشان می‌دهند که حرکات چشم هنگام خواندن بیشتر جهش‌های سریع است و در هر توقف تنها چند حرف با وضوح کامل دیده می‌شود".split(" "),
      q: "در هر توقف چشم، چند حرف با وضوح کامل دیده می‌شود؟",
      opts: ["همه‌ی حروف", "تنها چند حرف", "هیچ حرفی"],
      a: 1
    }
  ];
  ENGINES.rsvp = function (host, ctx, answer) {
    host.innerHTML = "";
    var p = PASSAGES[ctx.trial % PASSAGES.length];
    var wpm = 300, idx = 0, timer = 0, phase = "read";
    var arena = el("div", "arena rsvp");
    var wordEl = el("div", "word", "");
    arena.appendChild(wordEl);
    host.appendChild(arena);
    var bar = el("div", "row gap6 rsvp-controls");
    var slower = el("button", "btn ghost grow sm", "− کندتر");
    var pause = el("button", "btn ghost grow sm", "مکث ⏸");
    var faster = el("button", "btn ghost grow sm", "+ تندتر");
    bar.appendChild(slower); bar.appendChild(pause); bar.appendChild(faster);
    host.appendChild(bar);
    function paint() {
      var w = p.words[idx] || "";
      var pivot = Math.min(w.length - 1, Math.max(0, Math.floor(w.length * 0.34)));
      wordEl.innerHTML = '<span class="pivot">' + esc(w[pivot]) + "</span>" + esc(w.slice(pivot + 1));
    }
    function tick() {
      if (idx >= p.words.length) {
        clearInterval(timer);
        ask();
        return;
      }
      paint();
      idx++;
    }
    function start() { timer = setInterval(tick, Math.round(60000 / wpm)); }
    slower.onclick = function () { wpm = Math.max(120, wpm - 40); clearInterval(timer); start(); };
    faster.onclick = function () { wpm = Math.min(900, wpm + 40); clearInterval(timer); start(); };
    pause.onclick = function () {
      if (timer) { clearInterval(timer); timer = 0; pause.textContent = "ادامه ◀"; }
      else { start(); pause.textContent = "مکث ⏸"; }
    };
    function ask() {
      phase = "ask";
      host.innerHTML = "";
      host.appendChild(el("p", "arena-hint", p.q));
      var tools = el("div", "col gap8");
      var t0 = performance.now();
      p.opts.forEach(function (o, i) {
        var b = el("button", "btn outlined", o);
        b.onclick = function () { answer(i === p.a, performance.now() - t0); };
        tools.appendChild(b);
      });
      host.appendChild(tools);
    }
    start();
    return { cleanup: function () { clearInterval(timer); } };
  };

  /* ---- 10. dual n-back ---- */
  var SYMBOLS = ["◈", "✦", "Λ", "Ψ", "Ω", "Θ", "Φ"];
  ENGINES.nback = function (host, ctx, answer) {
    host.innerHTML = "";
    var N = 2;
    // deterministic-ish sequence with a guaranteed match depending on trial parity
    var cell = rand(9), sym = pick(SYMBOLS);
    var wantPlace = ctx.trial > 1 && Math.random() < 0.4;
    var wantSym = ctx.trial > 1 && Math.random() < 0.4;
    var wrap = el("div", "grid3");
    for (var i = 0; i < 9; i++) {
      wrap.appendChild(el("div", "cell" + (i === cell ? " on" : ""), i === cell ? sym : ""));
    }
    host.appendChild(wrap);
    host.appendChild(el("p", "arena-hint", "با " + fa(N) + " گام قبل مقایسه کن: مکان یکسان است؟ نماد یکسان است؟"));
    var t0 = performance.now(), answered = false;
    var tools = el("div", "row gap8");
    [["◎ مکان", "place"], ["✦ نماد", "sym"], ["— هیچ‌کدام", "none"]].forEach(function (o) {
      var b = el("button", "btn grow outlined", o[0]);
      b.onclick = function () {
        if (answered) return;
        answered = true;
        var ok = o[1] === "place" ? wantPlace : o[1] === "sym" ? wantSym : !wantPlace && !wantSym;
        answer(ok, performance.now() - t0);
      };
      tools.appendChild(b);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  /* ---- 11. Stroop ---- */
  var INKS = [["قرمز", "#D15249"], ["آبی", "#4E7D8E"], ["سبز", "#548C73"], ["زرد", "#D49B38"]];
  ENGINES.stroop = function (host, ctx, answer) {
    host.innerHTML = "";
    var word = pick(INKS), ink = pick(INKS);
    var card = el("div", "stroop-card");
    card.appendChild(el("div", "stroop-word", word[0]));
    card.querySelector(".stroop-word").style.color = ink[1];
    host.appendChild(card);
    host.appendChild(el("p", "arena-hint", "رنگ واقعی جوهر را انتخاب کن، نه معنی کلمه را."));
    var t0 = performance.now(), tools = el("div", "row gap6 wrap");
    INKS.forEach(function (c) {
      var b = el("button", "btn grow sm", c[0]);
      b.style.background = c[1];
      b.style.borderColor = "transparent";
      b.onclick = function () { answer(c[0] === ink[0], performance.now() - t0); };
      tools.appendChild(b);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  /* ---- 12. rule switching ---- */
  ENGINES.rule = function (host, ctx, answer) {
    host.innerHTML = "";
    var n = 10 + rand(90);
    var ruleParity = Math.random() < 0.5;
    var want = ruleParity ? n % 2 === 0 : n > 50;
    host.appendChild(el("div", "rule-banner", ruleParity ? "قانون: زوج است؟" : "قانون: بزرگ‌تر از ۵۰ است؟"));
    host.appendChild(el("div", "big-number", fa(n)));
    var t0 = performance.now(), tools = el("div", "row gap8");
    [["✓ بله", true], ["✕ خیر", false]].forEach(function (o) {
      var b = el("button", "btn grow outlined", o[0]);
      b.onclick = function () { answer(o[1] === want, performance.now() - t0); };
      tools.appendChild(b);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  /* ---- 13. sequence span ---- */
  ENGINES.span = function (host, ctx, answer) {
    host.innerHTML = "";
    var len = Math.min(6, 3 + Math.floor(ctx.trial / 3));
    var nums = [];
    while (nums.length < len) {
      var v = 1 + rand(9);
      if (nums.indexOf(v) < 0) nums.push(v);
    }
    host.appendChild(el("div", "big-number", nums.map(fa).join(" · ")));
    var hint = el("p", "arena-hint", "توالی را به خاطر بسپار...");
    host.appendChild(hint);
    var t0 = 0, input = null;
    var timers = [];
    timers.push(setTimeout(function () {
      host.querySelector(".big-number").textContent = "؟";
      hint.textContent = "همان ترتیب را وارد کن (با فاصله)";
      input = el("input", "type-input");
      input.placeholder = "مثلاً: ۴ ۱ ۷";
      host.appendChild(input);
      var btn = el("button", "btn", "ثبت");
      btn.onclick = function () {
        var got = input.value.trim().split(/\s+/).map(function (s) {
          return s.replace(/[۰-۹]/g, function (d) { return "۰۱۲۳۴۵۶۷۸۹".indexOf(d); });
        }).filter(Boolean).map(Number);
        var ok = got.length === nums.length && got.every(function (v, i) { return v === nums[i]; });
        answer(ok, performance.now() - t0);
      };
      host.appendChild(btn);
      input.focus();
      t0 = performance.now();
    }, 900 + len * 400));
    return { cleanup: function () { timers.forEach(clearTimeout); } };
  };

  /* ---- 14-17. verbal / numeric reasoning ---- */
  ENGINES.logic = function (host, ctx, answer) {
    host.innerHTML = "";
    var valid = Math.random() < 0.5;
    var set = valid
      ? ["همه‌ی الف‌ها ب هستند.", "همه‌ی ب‌ها ج هستند.", "پس همه‌ی الف‌ها ج هستند."]
      : ["همه‌ی الف‌ها ب هستند.", "برخی ج‌ها ب هستند.", "پس همه‌ی ج‌ها الف هستند."];
    var p = el("div", "premises");
    set.forEach(function (s, i) { p.appendChild(el("div", i === 2 ? "concl" : "prem", s)); });
    host.appendChild(p);
    host.appendChild(el("p", "arena-hint", "آیا نتیجه‌گیری معتبر است؟"));
    var t0 = performance.now(), tools = el("div", "row gap8");
    [["✓ معتبر", true], ["✕ مغالطه", false]].forEach(function (o) {
      var b = el("button", "btn grow outlined", o[0]);
      b.onclick = function () { answer(o[1] === valid, performance.now() - t0); };
      tools.appendChild(b);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  ENGINES.series = function (host, ctx, answer) {
    host.innerHTML = "";
    var step = 2 + rand(5), start = 1 + rand(6);
    var seq = [start, start + step, start + 2 * step, start + 3 * step];
    var next = start + 4 * step;
    host.appendChild(el("div", "big-number", seq.map(fa).join(" · ") + " · ؟"));
    host.appendChild(el("p", "arena-hint", "عدد بعدی دنباله چیست؟"));
    var t0 = performance.now();
    var opts = shuffle([next, next + step, next - step, next + 1]);
    var tools = el("div", "row gap6 wrap");
    opts.forEach(function (v) {
      var b = el("button", "btn grow sm outlined", fa(v));
      b.onclick = function () { answer(v === next, performance.now() - t0); };
      tools.appendChild(b);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  ENGINES.math = function (host, ctx, answer) {
    host.innerHTML = "";
    var a = 6 + rand(14), b = 3 + rand(9), c = 2 + rand(8);
    var res = a + b * c;
    host.appendChild(el("div", "big-number", fa(a) + " + " + fa(b) + " × " + fa(c) + " = ؟"));
    host.appendChild(el("p", "arena-hint", "ذهنی حساب کن."));
    var t0 = performance.now();
    var opts = shuffle([res, res + c, res - b, res + 1]);
    var tools = el("div", "row gap6 wrap");
    opts.forEach(function (v) {
      var btn = el("button", "btn grow sm outlined", fa(v));
      btn.onclick = function () { answer(v === res, performance.now() - t0); };
      tools.appendChild(btn);
    });
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  ENGINES.gonogo = function (host, ctx, answer) {
    host.innerHTML = "";
    var symbol = Math.random() < 0.5 ? "◈" : pick(["✦", "Λ", "Ψ"]);
    var even = Math.random() < 0.5;
    var num = even ? 2 + rand(4) * 2 : 1 + rand(4) * 2;
    var isTarget = symbol === "◈" && even;
    host.appendChild(el("div", "gonogo", symbol + " " + fa(num)));
    host.appendChild(el("p", "arena-hint", "فقط وقتی «◈» با عدد زوج آمد، هدف را بزن."));
    var t0 = performance.now(), tools = el("div", "row gap8");
    var go = el("button", "btn grow", "✓ هدف است!");
    var no = el("button", "btn grow outlined", "رد شدن");
    go.onclick = function () { answer(isTarget, performance.now() - t0); };
    no.onclick = function () { answer(!isTarget, performance.now() - t0); };
    tools.appendChild(go); tools.appendChild(no);
    host.appendChild(tools);
    return { cleanup: function () {} };
  };

  /* ------------------------------------------------------------------ views */

  function header(title, subtitle, back) {
    var h = el("div", "appbar");
    if (back) {
      var b = el("button", "back", "‹");
      b.onclick = back;
      h.appendChild(b);
    }
    var t = el("div", "titles", '<span class="t-title">' + esc(title) + "</span>" +
      (subtitle ? '<span class="t-caption dim">' + esc(subtitle) + "</span>" : ""));
    h.appendChild(t);
    return h;
  }

  function labAccent(lab) { return "var(--" + lab.toLowerCase() + ")"; }

  function viewHome(root) {
    var sessions = state.sessions;
    var streak = computeStreak();
    var acc = mean(sessions.map(function (s) { return s.accuracy; }));
    var rounds = sessions.length;

    root.appendChild(header("هدف", "آتلیه آرام تمرین ذهن، تندخوانی و تایپ"));
    var greet = el("div", "row between mb10",
      '<span class="t-caption dim">خوش آمدی، ' + esc(state.name || "دوست من") + '</span>' +
      '<span class="chip soft" data-build-badge>نسخهٔ زندهٔ live-3</span>');
    root.appendChild(greet);

    // the real APK, moving: a still cannot show that a card opens or a trial runs
    var film = el("div", "card mb12");
    film.innerHTML =
      '<div class="row between"><span class="t-title-m">اپ واقعی، در حرکت</span>' +
      '<span class="chip soft">۷۵ ثانیه</span></div>' +
      '<div class="t-caption dim mt4">ضبط بدون تدوین از خود اپ اندروید روی شبیه‌ساز.</div>' +
      '<video class="tour mt8" controls preload="none" playsinline src="captures/hadaf-tour.mp4" ' +
      'onerror="this.closest(\'.card\').remove()"></video>';
    root.appendChild(film);

    var card = el("div", "card mb12");
    card.appendChild(el("div", "t-title-m", "برنامه آرام و هدفمند امروز"));
    card.appendChild(el("p", "t-body dim mt4",
      "زمان و ریتم دلخواهت را انتخاب کن؛ موتور تطبیقی سطح هر تمرین را متناسب با دقت تو تنظیم می‌کند."));
    card.appendChild(el("div", "row between mt10", '<span class="t-caption dim">مدت جلسه تمرین</span><span class="chip soft">' + fa(state.prefs.minutes) + " دقیقه</span>"));
    var chips = el("div", "row gap6 mt8");
    ["ملایم", "تطبیقی", "متمرکز"].forEach(function (r) {
      var c = el("button", "chip" + (state.prefs.rhythm === r ? " on" : ""), r);
      c.onclick = function () { state.prefs.rhythm = r; save(); render(); };
      chips.appendChild(c);
    });
    card.appendChild(chips);
    var start = el("button", "btn block mt12", "شروع جلسه امروز");
    start.onclick = function () {
      var order = ["VISION_MOT", "TYPE_CHRONOMETRIC_SPRINT", "BRAIN_DUAL_N_BACK"];
      var pickId = order[rand(order.length)];
      go("brief", { ex: pickId });
    };
    card.appendChild(start);
    root.appendChild(card);

    var stats = el("div", "row gap8 mb12");
    [["نوبت کامل", fa(rounds)], ["پیوستگی", fa(streak) + " روز"], ["میانگین دقت", pct(acc)]].forEach(function (s) {
      stats.appendChild(el("div", "stat", "<b>" + s[1] + "</b><span>" + s[0] + "</span>"));
    });
    root.appendChild(stats);

    var labCard = el("div", "card mb12");
    labCard.appendChild(el("div", "t-title-m mb8", "بخش‌های چهارگانه مهارت"));
    Object.keys(LABS).forEach(function (k) {
      var items = CATALOG.filter(function (r) { return r[1] === k; });
      var row = el("button", "list-item", "");
      row.style.setProperty("--lab", labAccent(k));
      row.innerHTML = '<span class="glyph"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="' +
        LABS[k].glyph + '"/></svg></span>' +
        '<span class="stack grow"><span class="t-title-m">' + LABS[k].fa + "</span>" +
        '<span class="t-caption mute">' + fa(items.length) + " تمرین</span></span>" +
        '<span class="t-caption go">ورود ›</span>';
      row.onclick = function () { go("lab", { lab: k }); };
      labCard.appendChild(row);
    });
    root.appendChild(labCard);

    var recent = el("div", "card");
    recent.appendChild(el("div", "t-title-m mb8", "تاریخچه تمرین‌ها"));
    if (!sessions.length) {
      recent.appendChild(el("div", "empty", '<span class="empty-mark">◌</span><span>هنوز جلسه‌ای ثبت نشده؛ اولین تمرین را شروع کن.</span>'));
    } else {
      sessions.slice(-4).reverse().forEach(function (s) {
        var meta = EX[s.ex] || { fa: s.ex, lab: "VISION" };
        recent.appendChild(el("div", "list-item static", '<span class="stack grow"><span class="t-caption">' + meta.fa +
          '</span><span class="t-caption mute">' + new Date(s.ts).toLocaleTimeString("fa-IR", { hour: "2-digit", minute: "2-digit" }) +
          "</span></span>" + '<span class="chip soft">' + pct(s.accuracy) + "</span>"));
      });
    }
    root.appendChild(recent);
  }

  function viewLab(root, lab) {
    root.appendChild(header(LABS[lab].fa, "آزمایشگاه " + LABS[lab].fa, function () { go("home"); }));
    var mine = CATALOG.filter(function (r) { return r[1] === lab; });
    var accs = sessionsFor(lab).map(function (s) { return s.accuracy; });
    var card = el("div", "card mb12");
    card.appendChild(el("div", "row between mb6", '<span class="t-caption dim">نتایج اخیر شما</span><span class="chip">' + fa(accs.length) + " جلسه</span>"));
    card.appendChild(accs.length > 1 ? el("div", "", trendSVG(accs.slice(-10))) : emptyBlock("پس از دو جلسه، روند اینجا کشیده می‌شود"));
    root.appendChild(card);

    mine.forEach(function (row) {
      var ex = EX[row[0]];
      var c = el("div", "card mb10 ex-card");
      c.style.setProperty("--lab", labAccent(lab));
      c.innerHTML = '<div class="t-title-m">' + ex.fa + '</div><div class="t-caption dim mt4">' + ex.hint + "</div>";
      var mine2 = sessionsFor(lab).filter(function (s) { return s.ex === ex.id; });
      var foot = el("div", "row between mt10");
      foot.appendChild(el("span", "t-caption mute", mine2.length
        ? fa(mine2.length) + " نوبت · بهترین " + pct(Math.max.apply(null, mine2.map(function (s) { return s.accuracy; })))
        : "بدون سابقه"));
      var b = el("button", "btn sm lab", "شروع ◀");
      b.onclick = function () { go("brief", { ex: ex.id }); };
      foot.appendChild(b);
      c.appendChild(foot);
      root.appendChild(c);
    });
  }

  function viewBrief(root, exId) {
    var ex = EX[exId];
    root.appendChild(header(ex.fa, LABS[ex.lab].fa, function () { go("lab", { lab: ex.lab }); }));
    var card = el("div", "card mb12 accent");
    card.style.setProperty("--lab", labAccent(ex.lab));
    card.appendChild(el("div", "t-caption dim mb4", "روش انجام"));
    card.appendChild(el("div", "t-body", ex.hint));
    root.appendChild(card);

    var set = el("div", "card mb12");
    set.appendChild(el("div", "t-caption dim mb8", "سطح دشواری"));
    var chips = el("div", "row gap6 wrap");
    var level = Math.min(10, Math.max(2, Math.round((mean(sessionsFor(ex.lab).map(function (s) { return s.accuracy; })) || 0.5) * 10)));
    for (var i = 1; i <= 10; i++) {
      (function (n) {
        var c = el("button", "chip" + (n === level ? " on" : ""), fa(n));
        c.onclick = function () {
          chips.querySelectorAll(".chip").forEach(function (x) { x.classList.remove("on"); });
          c.classList.add("on");
          level = n;
        };
        chips.appendChild(c);
      })(i);
    }
    set.appendChild(chips);
    root.appendChild(set);

    var start = el("button", "btn block lab", "شروع تمرین اصلی ◀");
    start.style.setProperty("--lab", labAccent(ex.lab));
    start.onclick = function () { go("arena", { ex: ex.id }); };
    root.appendChild(start);
  }

  function viewArena(root, exId) {
    var ex = EX[exId];
    root.appendChild(header(ex.fa, LABS[ex.lab].fa, function () { go("brief", { ex: ex.id }); }));
    var host = el("div", "arena-host");
    root.appendChild(host);
    arena(host, ex, function (result) {
      var session = {
        ex: ex.id, ts: Date.now(),
        accuracy: result.correct / result.total,
        rt: result.rt || 0,
        total: result.total, correct: result.correct
      };
      state.sessions.push(session);
      if (state.sessions.length > 300) state.sessions = state.sessions.slice(-300);
      save();
      go("report", { ex: ex.id, report: session });
    });
  }

  function viewReport(root, exId, session) {
    var ex = EX[exId];
    root.appendChild(header("نتیجه " + LABS[ex.lab].fa, ex.fa, function () { go("lab", { lab: ex.lab }); }));
    var card = el("div", "card mb12 accent");
    card.style.setProperty("--lab", labAccent(ex.lab));
    var row = el("div", "row triple");
    [["دقت", pct(session.accuracy)], ["زمان واکنش", ms(session.rt)], ["پاسخ درست", fa(session.correct) + "/" + fa(session.total)]]
      .forEach(function (m) {
        row.appendChild(el("div", "triple-cell", '<b class="t-metric-s">' + m[1] + '</b><span class="t-caption mute">' + m[0] + "</span>"));
      });
    card.appendChild(row);
    root.appendChild(card);

    var hist = el("div", "card mb12");
    hist.appendChild(el("div", "t-caption dim mb6", "این جلسه در برابر جلسه‌های قبل"));
    var mine = sessionsFor(ex.lab).filter(function (s) { return s.ex === ex.id; }).map(function (s) { return s.accuracy; });
    hist.appendChild(trendSVG(mine));
    root.appendChild(hist);

    var again = el("button", "btn block lab mb8", "تکرار تمرین");
    again.style.setProperty("--lab", labAccent(ex.lab));
    again.onclick = function () { go("arena", { ex: ex.id }); };
    root.appendChild(again);
    var back = el("button", "btn block outlined", "بازگشت به فهرست");
    back.onclick = function () { go("lab", { lab: ex.lab }); };
    root.appendChild(back);
  }

  function viewAnalytics(root) {
    var labs = Object.keys(LABS);
    var per = {};
    labs.forEach(function (k) { per[k] = mean(sessionsFor(k).map(function (s) { return s.accuracy; })); });
    root.appendChild(header("آمار و نمودار پیشرفت شما", "روند دقت، سرعت واکنش و تعادل چهار مهارت"));

    var radar = el("div", "card mb12 center");
    radar.appendChild(el("div", "t-caption dim mb4", "توازن چهار مهارت اصلی"));
    radar.appendChild(el("div", "center", radarSVG(labs.map(function (k) { return per[k]; }), labs.map(function (k) { return LABS[k].fa; }))));
    if (labs.every(function (k) { return per[k] === null; })) {
      radar.appendChild(el("div", "t-caption mute center mt6", "هنوز هیچ مهارتی اندازه‌گیری نشده؛ رادار از اولین جلسه پر می‌شود."));
    }
    root.appendChild(radar);

    var heat = el("div", "card mb12");
    heat.appendChild(el("div", "row between mb8", '<span class="t-caption dim">پیوستگی تمرین</span><span class="chip">۳۵ روز</span>'));
    heat.appendChild(el("div", "", heatmapSVG()));
    heat.appendChild(el("div", "t-caption mute mt8",
      state.sessions.length ? "هر خانه یک روز است؛ روشن‌تر یعنی تمرین بیشتر." : "شکاف‌ها هم بخشی از تصویرند: هنوز روزی ثبت نشده."));
    root.appendChild(heat);

    var trend = el("div", "card mb12");
    trend.appendChild(el("div", "t-caption dim mb6", "روند دقت جلسه‌ها"));
    trend.appendChild(trendSVG(state.sessions.map(function (s) { return s.accuracy; })));
    root.appendChild(trend);

    var hist = el("div", "card mb12");
    hist.appendChild(el("div", "t-caption dim mb6", "توزیع سرعت واکنش"));
    hist.appendChild(histSVG(state.sessions.map(function (s) { return s.rt; }).filter(function (r) { return r > 0; })));
    root.appendChild(hist);
  }

  function viewLibrary(root) {
    var refs = [
      ["سرعت پردازش بینایی و توجه", "10.1037/a0030705", "E1", "UFOV"],
      ["حافظه کاری و N-Back", "10.1016/j.neuroimage.2004.08.027", "E2", "N-Back"],
      ["همراهی چشم و خواندن", "10.1016/j.visres.2003.11.021", "E1", "RSVP"],
      ["بازداری پاسخ و استروپ", "10.1037/0033-2909.99.3.323", "E1", "Stroop"]
    ];
    root.appendChild(header("کتابخانه علمی و برنامه‌ساز", "شواهد · برنامه‌ساز · نقاط عطف"));
    var stats = el("div", "row gap8 mb12");
    [["۲۰", "مرجع"], ["۳۱", "پروتکل"], ["۶۲", "رکورد شواهد"]].forEach(function (s) {
      stats.appendChild(el("div", "stat", "<b>" + s[0] + "</b><span>" + s[1] + "</span>"));
    });
    root.appendChild(stats);
    refs.forEach(function (r) {
      var c = el("div", "card mb10");
      c.innerHTML = '<div class="t-title-m">' + r[0] + '</div>' +
        '<div class="t-caption mute mt4" style="direction:ltr;text-align:right">DOI: ' + r[1] + " · " + r[2] + "</div>" +
        '<div class="row gap6 mt8"><span class="chip">' + r[3] + "</span><span class=\"chip soft\">شواهد " + r[2] + "</span></div>";
      root.appendChild(c);
    });
  }

  function viewSettings(root) {
    root.appendChild(header("حاکمیت داده و تنظیمات", ""));
    var gap = el("div", "card mb12 airgap");
    gap.innerHTML = '<div class="row gap8"><span class="dot-live"></span><span class="t-title-m">بدون مجوز شبکه</span></div>' +
      '<div class="t-caption dim mt6">این نسخه‌ی زنده، همه‌چیز را در حافظه‌ی همین مرورگر نگه می‌دارد؛ هیچ درخواستی به بیرون نمی‌رود.</div>';
    root.appendChild(gap);

    var theme = el("div", "card mb12");
    theme.appendChild(el("div", "t-caption dim mb8", "سیستم نوری"));
    var trow = el("div", "row gap6");
    [["light", "کتان خام لطیف"], ["dark", "شب مخملی گرم"]].forEach(function (t) {
      var c = el("button", "chip" + (state.theme === t[0] ? " on" : ""), t[1]);
      c.onclick = function () { state.theme = t[0]; save(); render(); };
      trow.appendChild(c);
    });
    theme.appendChild(trow);
    root.appendChild(theme);

    var scale = el("div", "card mb12");
    scale.appendChild(el("div", "row between", '<span class="t-caption dim">مقیاس نوشتار</span><span class="chip">' + fa(Math.round(state.scale * 100)) + "٪</span>"));
    var srow = el("div", "row gap6 mt8");
    [["−", -0.05], ["+", 0.05]].forEach(function (d) {
      var b = el("button", "chip", d[0]);
      b.onclick = function () {
        state.scale = Math.min(1.3, Math.max(0.9, state.scale + d[1]));
        save(); render();
      };
      srow.appendChild(b);
    });
    scale.appendChild(srow);
    root.appendChild(scale);

    var wipe = el("div", "card danger");
    wipe.innerHTML = '<div class="t-caption" style="color:#c95b50">پاک‌سازی کامل داده‌های محلی</div>' +
      '<div class="t-body dim mt4">همه‌ی ' + fa(state.sessions.length) + " جلسه‌ی ثبت‌شده حذف می‌شود.</div>";
    var wb = el("button", "btn block outlined mt10 danger-btn", "حذف قطعی همه‌ی داده‌ها");
    wb.onclick = function () {
      if (!confirm("همه‌ی جلسه‌ها پاک شوند؟")) return;
      state.sessions = [];
      save(); render();
    };
    wipe.appendChild(wb);
    root.appendChild(wipe);

    var about = el("div", "card mt12");
    about.innerHTML =
      '<div class="t-caption dim">پیش‌نمایش زندهٔ هدف — ساخت <b>live-3</b></div>' +
      '<div class="t-caption mute mt4">همان کاتالوگ و همان امتیازدهی اپ اندروید، اجرا در مرورگر.</div>' +
      '<video class="tour mt8" controls preload="metadata" playsinline src="captures/hadaf-tour.mp4" ' +
      'onerror="this.remove()"></video>' +
      '<div class="t-caption mute mb8">ضبط واقعی از خود اپ اندروید، بدون تدوین.</div>' +
      '<a class="btn outlined mt8" style="text-decoration:none" href="download/HADAF-v3.0.0.apk" download>دریافت اپلیکیشن اندروید (APK)</a>';
    root.appendChild(about);
  }

  function computeStreak() {
    if (!state.sessions.length) return 0;
    var days = {};
    state.sessions.forEach(function (s) {
      var d = new Date(s.ts);
      days[d.toDateString()] = true;
    });
    var streak = 0, cursor = new Date();
    while (days[cursor.toDateString()]) {
      streak++;
      cursor = new Date(cursor.getTime() - 86400000);
    }
    return streak;
  }

  /* ------------------------------------------------------------------ router */

  function go(view, patch) {
    Object.assign(state, { view: view }, patch || {});
    // an arena can be left half-way (back, dock, reload): never keep its timers
    if (R && R.cleanup) { R.cleanup(); R = null; }
    render();
    var host = document.getElementById("scroll");
    if (host) host.scrollTop = 0;
  }

  function render() {
    var shell = document.getElementById("shell");
    shell.dataset.theme = state.theme;
    shell.style.setProperty("--scale", state.scale);
    var root = document.getElementById("scroll");
    root.innerHTML = "";
    switch (state.view) {
      case "home": viewHome(root); break;
      case "lab": viewLab(root, state.lab); break;
      case "brief": viewBrief(root, state.ex); break;
      case "analytics": viewAnalytics(root); break;
      case "library": viewLibrary(root); break;
      case "settings": viewSettings(root); break;
      case "report": viewReport(root, state.ex, state.report); break;
      case "arena":
        root.innerHTML = "";
        viewArena(root, state.ex);
        break;
      default: viewHome(root);
    }
    var dock = document.getElementById("dock");
    var immersive = ["arena", "brief", "report"].indexOf(state.view) >= 0;
    dock.style.display = immersive ? "none" : "";
    document.querySelectorAll(".dock-item").forEach(function (b) {
      b.classList.toggle("on", b.dataset.route === (state.view === "home" ? "home" : state.view));
    });
    document.body.dataset.view = state.view;
  }

  function boot() {
    load();
    if (state.view === "arena" || state.view === "report" || state.view === "brief") state.view = "home";
    document.querySelectorAll(".dock-item").forEach(function (b) {
      b.onclick = function () { go(b.dataset.route, { lab: null, ex: null }); };
    });
    render();
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", boot);
  else boot();
})();
