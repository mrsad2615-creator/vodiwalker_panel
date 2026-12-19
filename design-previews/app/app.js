/* HADAF preview — the app's own screens.
   Every label here is taken from the Compose sources; every colour from NexusPalette.
   Nothing is invented: where the preview cannot know something it says so in the panel. */
(function () {
  "use strict";

  /* ============================ data ============================ */

  var LABS = {
    VISION: {
      key: "VISION", fa: "بینایی", en: "Vision", file: "VisionLaboratoryScreen.kt",
      exercises: [
        ["VISION_VISUAL_SEARCH", "جستجوی دیداری ترکیبی", "Feature & Conjunction Search",
         "خط آبی مورب (╱) را بین خطوط پیدا کن؛ اگر بود «دارد» و اگر نبود «ندارد» را بزن."],
        ["VISION_MOT", "ردیابی چند شیء (MOT)", "Multiple Object Tracking (MOT)",
         "گوی‌های طلایی را به خاطر بسپار، در حین حرکت با چشم دنبال کن و در پایان انتخابشان کن."],
        ["VISION_DISCRIMINATION", "تمایز دقیق دیداری", "Psychophysical Discrimination",
         "ببین دایره سمت راست نسبت به دایره مرجع سمت چپ به کدام جهت چرخیده است."],
        ["VISION_PERIPHERAL_UFOV", "تشخیص پیرامونی (UFOV)", "Peripheral UFOV Detection",
         "به نقطه وسط نگاه کن و هر جهتی که در حاشیه روشن شد، مستقیم روی همان دایره بزن!"],
        ["VISION_PATTERN_RECOGNITION", "بازشناسی الگو و تقارن", "Spatial Matrix & Symmetry",
         "الگوی شکل‌ها را در جدول تشخیص بده و گزینه درست برای خانه «؟» را انتخاب کن."],
        ["VISION_ATTENTION_SWITCHING", "جابه‌جایی کانون توجه دیداری", "Posner Attentional Cuing",
         "فریب فلش راهنما را نخور؛ هر سمت که دایره آبی ظاهر شد همان سمت را سریع بزن."],
        ["VISION_SEQUENCE_RECALL", "بازآفرینی توالی فضایی (کورسی)", "Corsi Spatial-Temporal Recall",
         "ترتیب روشن شدن خانه‌ها را به خاطر بسپار و دقیقاً همان مسیر را تکرار کن."]
      ]
    },
    TYPE: {
      key: "TYPE", fa: "تایپ", en: "Type", file: "TypeLaboratoryScreen.kt",
      exercises: [
        ["TYPE_PRECISION_ACCURACY", "تمرین دقت مطلق (تحمل صفر خطا)", "Zero-Error Precision Drill",
         "بدون حتی یک اشتباه تایپ کن؛ با اولین خطا جمله از اول شروع می‌شود!"],
        ["TYPE_CHRONOMETRIC_SPRINT", "اسپرینت زمان‌سنجی استاندارد", "Chronometric Timed Sprint",
         "جمله را با بیشترین سرعت و دقت تایپ کن؛ زمان با اولین کلید شروع می‌شود."],
        ["TYPE_WEAK_DIGRAPH", "تمرین الگوریتمی دونگاره‌های ضعیف", "Algorithmic Weak-Digraph Synth",
         "تمرین هدفمند روی ترکیب حروفی که در جلسات قبل کندتر تایپ کرده‌ای."],
        ["TYPE_METRONOMIC_RHYTHM", "تمرین ریتم مترونومیک (کاهش واریانس IKI)", "Metronomic IKI Rhythm Control",
         "هماهنگ با نبض سبز بالای صفحه، با ریتم یکنواخت و بدون شتاب‌زدگی تایپ کن."],
        ["TYPE_BLIND_MASKED", "تایپ پوشیده (حس عمقی بدون بازخورد دیداری)", "Blind / Masked Proprioceptive Typing",
         "حروف تایپ‌شده پنهان می‌شوند؛ به حافظه حرکتی دست‌هایت تکیه کن!"],
        ["TYPE_LEXICAL_FLUENCY", "روانی واژگان پربسامد", "High-Frequency Lexical Bursts",
         "واژه‌های پرکاربرد پشت سر هم را روان و پیوسته تایپ کن."],
        ["TYPE_SYNTACTIC_ORTHOGRAPHY", "مهندسی نحو و نیم‌فاصله فارسی", "Syntactic & Persian ZWNJ Mastery",
         "تمرین تایپ استاندارد فارسی با رعایت دقیق «نیم‌فاصله» (دکمه نیم‌فاصله بالای کیبورد است)."],
        ["TYPE_ERROR_RECOVERY", "مکانیک تشخیص و بازیابی خطا", "Error-Correction & Recovery Mechanics",
         "اگر حرفی قرمز شد بلافاصله با Backspace اصلاحش کن و ادامه بده."],
        ["TYPE_CUSTOM_CORPUS", "موتور متن اختصاصی کاربر", "Custom Local Corpus Engine",
         "متن دلخواه خودت را وارد کن و سرعت تایپت را روی آن بسنج."]
      ]
    },
    READ: {
      key: "READ", fa: "تندخوانی", en: "Read", file: "ReadLaboratoryScreen.kt",
      exercises: [
        ["READ_PACED_CONTROLLED", "مطالعه هدایت‌شده خطی و کانونی", "Paced Spotlight & Mask Reading",
         "چشمت را همراه با هایلایت روشن حرکت بده و پس از پایان متن به پرسش‌ها پاسخ بده."],
        ["READ_DEEP_COMPREHENSION", "درک عمیق تحلیلی و استنباطی", "Deep Analytical Comprehension",
         "متن را با تمرکز عمیق بخوان و به پرسش‌های استنباطی و تحلیلی پاسخ بده."],
        ["READ_IMMEDIATE_DELAYED_RECALL", "بازیابی فوری و تاخیری متن", "Immediate & Delayed Active Recall",
         "متن را بخوان، چند ثانیه صبر کن، سپس کلیدواژه‌های اصلی را به خاطر بیاور."],
        ["READ_DISTRACTOR_RESILIENT", "مطالعه متمرکز مقاوم به مزاحمت", "Distractor-Resilient Semantic Reading",
         "بی‌توجه به نویزهای حاشیه‌ای، تمرکزت را روی متن اصلی حفظ کن."],
        ["READ_RSVP_ORP", "ارائه سریالی سریع واژگان (RSVP با ORP)", "RSVP with ORP Focal Anchoring",
         "تندخوانی تک‌واژه‌ای: نگاهت را روی نشانه وسط ثابت نگه دار؛ واژه‌ها یکی‌یکی نمایش داده می‌شوند!"],
        ["READ_ADAPTIVE_PACE", "کنترل سرعت تطبیقی زنده", "Real-Time Adaptive Pace Reading",
         "سرعت حرکت متن را در حین مطالعه با دکمه‌های + و − مطابق توانت تنظیم کن."],
        ["READ_LONG_TERM_RETENTION", "ماندگاری بلندمدت بین‌جلسه‌ای", "Spaced Long-Term Text Retention",
         "سنجش ماندگاری مطالب در حافظه پس از مطالعه متمرکز."]
      ]
    },
    BRAIN: {
      key: "BRAIN", fa: "تمرکز", en: "Brain", file: "BrainLaboratoryScreen.kt",
      exercises: [
        ["BRAIN_DUAL_N_BACK", "به‌روزرسانی حافظه کاری (Dual N-Back)", "Parametric Single & Dual N-Back",
         "مکان خانه روشن و نماد داخلش را با N گام قبل مقایسه کن؛ هر وقت یکسان بود دکمه مربوطه را بزن."],
        ["BRAIN_INHIBITORY_CONTROL", "مهار شناختی و حل تعارض (Flanker / Go-NoGo)", "Inhibitory Control & Conflict Resolution",
         "رنگ واقعی جوهر کلمه (نه متن آن!) یا جهت فلش میانی را انتخاب کن؛ روی مربع قرمز ■ دست نزن!"],
        ["BRAIN_TASK_SWITCHING", "انعطاف‌پذیری شناختی (تعویض قاعده)", "Task-Set Rule Switching",
         "به قانون بالای کارت دقت کن (زوج/فرد یا مقایسه با ۵) و سریع پاسخ درست را بزن."],
        ["BRAIN_SEQUENCE_SPAN", "فراخنای توالی و دستکاری ذهنی", "Forward & Backward Sequence Span",
         "دنباله نمایش‌داده‌شده را به خاطر بسپار و به ترتیب خواسته‌شده وارد کن."],
        ["BRAIN_DEDUCTIVE_RELATIONAL", "استدلال قیاسی و رابطه‌ای", "Deductive & Relational Reasoning",
         "دو گزاره را بخوان و مشخص کن آیا نتیجه‌گیری منطقاً درست است یا مغالطه دارد."],
        ["BRAIN_FLUID_PATTERN", "استدلال الگوی سیال (کشف قاعده)", "Fluid Rule-Induction Sequences",
         "رابطه بین عددها را کشف کن و عدد بعدی دنباله را انتخاب کن."],
        ["BRAIN_MENTAL_ARITHMETIC", "محاسبه ذهنی عملیاتی زنجیره‌ای", "Chained Operational Working Memory",
         "عبارت ریاضی داخل پرانتز را ذهنی حساب کن و پاسخ دقیق را بزن."],
        ["BRAIN_SUSTAINED_DIVIDED", "توجه پایدار و تقسیم‌شده دوگانه", "Dual-Task Sustained Vigilance",
         "فقط وقتی نماد «◈» همراه با یک عدد «زوج» ظاهر شد دکمه هدف را بزن!"]
      ]
    }
  };

  var DOCK = [
    ["home", "خانه", "NEXUS_HUB"],
    ["analytics", "پیشرفت", "ANALYTICS"],
    ["library", "برنامه", "LIBRARY"],
    ["settings", "تنظیمات", "SETTINGS"]
  ];

  var ICONS = {
    NEXUS_HUB: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><circle cx="12" cy="12" r="3.2"/><circle cx="12" cy="3.6" r="1.6"/><circle cx="20.2" cy="16.4" r="1.6"/><circle cx="3.8" cy="16.4" r="1.6"/><path d="M12 5.2v3.6M18.9 15.6 14.6 13.4M5.1 15.6l4.3-2.2"/></svg>',
    ANALYTICS: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><path d="M4 19V9M9.3 19V5M14.7 19v-6M20 19v-9"/></svg>',
    LIBRARY: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M5 4.5h9.5A2.5 2.5 0 0 1 17 7v13H7.5A2.5 2.5 0 0 1 5 17.5z"/><path d="M17 20h2V7.5"/><path d="M8.5 8.5h5M8.5 12h5"/></svg>',
    SETTINGS: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"><path d="M4 7h9M17 7h3M4 17h3M11 17h9"/><circle cx="15" cy="7" r="2.1"/><circle cx="9" cy="17" r="2.1"/></svg>',
    VISION: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M2.5 12S6 6.5 12 6.5 21.5 12 21.5 12 18 17.5 12 17.5 2.5 12 2.5 12Z"/><circle cx="12" cy="12" r="2.6"/></svg>',
    TYPE: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><rect x="3" y="6.5" width="18" height="11" rx="2.6"/><path d="M6.5 10h1.5M10.2 10h1.5M13.9 10h1.5M17.6 10h.5M7.5 14h9" stroke-linecap="round"/></svg>',
    READ: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><path d="M4.5 6.5h6.5M4.5 11h15M4.5 15.5h15M4.5 20h9"/></svg>',
    BRAIN: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><circle cx="12" cy="5.5" r="2"/><circle cx="5.5" cy="16" r="2"/><circle cx="18.5" cy="16" r="2"/><path d="M12 7.5v4M10.4 12.6 7 14.3M13.6 12.6 17 14.3"/></svg>',
    BACK: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M14.5 6 9 12l5.5 6"/></svg>',
    TARGET: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"><circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="3.2"/></svg>'
  };

  function svg(name, extra) {
    return '<span style="display:inline-flex;width:' + (extra && extra.size || 21) + 'px;height:' +
      (extra && extra.size || 21) + 'px">' + ICONS[name] + "</span>";
  }

  /* ============================ state ============================ */

  var state = {
    onboarded: false,
    name: "",
    focus: "VISION",
    theme: "light",
    scale: 1,
    review: false,
    view: "welcome",
    lab: "VISION",
    ex: null,
    arena: {},
    panel: false
  };

  function save() {
    try { localStorage.setItem("hadaf-preview", JSON.stringify(state)); } catch (e) {}
  }
  function load() {
    try {
      var raw = localStorage.getItem("hadaf-preview");
      if (raw) Object.assign(state, JSON.parse(raw));
    } catch (e) {}
    if (!LABS[state.lab]) state.lab = "VISION";
    var VIEWS = ["home", "lab", "brief", "arena", "report", "analytics", "assessment", "library", "settings"];
    if (state.onboarded) {
      if (VIEWS.indexOf(state.view) < 0) state.view = "home";
      if (["brief", "arena", "report"].indexOf(state.view) >= 0 && !state.ex) state.view = "lab";
    } else {
      state.view = "welcome";
    }
    state.panel = false;
  }

  function go(view, patch) {
    Object.assign(state, { view: view }, patch || {});
    save();
    render();
  }

  /* ============================ numbers ============================ */

  var FA = "۰۱۲۳۴۵۶۷۸۹";
  function fa(v) {
    return String(v).replace(/[0-9]/g, function (d) { return FA[+d]; });
  }
  function pct(v) { return fa(Math.round(v * 100)) + "٪"; }
  function hash(s) {
    var h = 2166136261;
    for (var i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); }
    return h >>> 0;
  }
  function seeded(seed) {
    var s = seed >>> 0;
    return function () { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; };
  }

  /* ============================ charts ============================ */

  function smoothPath(pts, closeTo) {
    if (pts.length < 2) return "";
    var d = "M" + pts[0][0].toFixed(2) + "," + pts[0][1].toFixed(2);
    for (var i = 0; i < pts.length - 1; i++) {
      var p0 = pts[i - 1] || pts[i], p1 = pts[i], p2 = pts[i + 1], p3 = pts[i + 2] || p2;
      d += "C" + (p1[0] + (p2[0] - p0[0]) / 6).toFixed(2) + "," + (p1[1] + (p2[1] - p0[1]) / 6).toFixed(2) +
        " " + (p2[0] - (p3[0] - p1[0]) / 6).toFixed(2) + "," + (p2[1] - (p3[1] - p1[1]) / 6).toFixed(2) +
        " " + p2[0].toFixed(2) + "," + p2[1].toFixed(2);
    }
    if (closeTo) d += "L" + closeTo[0].toFixed(2) + "," + closeTo[1].toFixed(2) + "Z";
    return d;
  }

  function scaled(vals, w, h, pad) {
    var mn = Math.min.apply(null, vals), mx = Math.max.apply(null, vals);
    if (mx - mn < 1e-6) mx = mn + 1;
    return vals.map(function (v, i) {
      return [pad + (i / Math.max(1, vals.length - 1)) * (w - pad * 2),
              pad + (1 - (v - mn) / (mx - mn)) * (h - pad * 2)];
    });
  }

  function chartTrend(vals, opt) {
    opt = opt || {};
    var w = 300, h = opt.h || 110, pad = 12;
    var accent = opt.accent || "var(--accent)";
    var pts = scaled(vals, w, h, pad);
    var area = smoothPath(pts, [pts[pts.length - 1][0], h - 3]) + "L" + pts[0][0].toFixed(1) + "," + (h - 3) + "Z";
    var uid = "t" + (opt.id || Math.floor(Math.random() * 1e6));
    var dots = pts.map(function (p, i) {
      return i === pts.length - 1
        ? '<circle cx="' + p[0].toFixed(1) + '" cy="' + p[1].toFixed(1) + '" r="3.4" fill="' + accent + '"/>'
        : "";
    }).join("");
    return '<svg class="chart" viewBox="0 0 ' + w + ' ' + h + '" style="width:100%;display:block">' +
      '<defs><linearGradient id="' + uid + '" x1="0" y1="0" x2="0" y2="1">' +
      '<stop offset="0" stop-color="' + accent + '" stop-opacity=".28"/>' +
      '<stop offset="1" stop-color="' + accent + '" stop-opacity="0"/></linearGradient></defs>' +
      '<path d="' + area + '" fill="url(#' + uid + ')"/>' +
      '<path d="' + smoothPath(pts) + '" fill="none" stroke="' + accent + '" stroke-width="2" stroke-linecap="round"/>' +
      dots + "</svg>";
  }

  function chartRadar(vals, names) {
    var size = 208, c = size / 2, r = size * 0.30, n = vals.length;
    function pt(i, v) {
      var a = -Math.PI / 2 + (i / n) * Math.PI * 2;
      return [c + Math.cos(a) * r * v, c + Math.sin(a) * r * v];
    }
    var rings = "", spokes = "";
    [0.25, 0.5, 0.75, 1].forEach(function (k) {
      var d = "";
      for (var i = 0; i < n; i++) { var p = pt(i, k); d += (i ? "L" : "M") + p[0].toFixed(1) + "," + p[1].toFixed(1); }
      rings += '<path d="' + d + 'Z" fill="none" stroke="currentColor" stroke-opacity="' +
        (k === 1 ? ".22" : ".1") + '" stroke-width="1"/>';
    });
    for (var i = 0; i < n; i++) {
      var p = pt(i, 1);
      spokes += '<line x1="' + c + '" y1="' + c + '" x2="' + p[0].toFixed(1) + '" y2="' + p[1].toFixed(1) + '" stroke="currentColor" stroke-opacity=".1"/>';
    }
    var poly = "";
    vals.forEach(function (v, i) { var p = pt(i, v); poly += (i ? "L" : "M") + p[0].toFixed(1) + "," + p[1].toFixed(1); });
    poly += "Z";
    var verts = "", labs = "";
    vals.forEach(function (v, i) {
      var p = pt(i, v), lp = pt(i, 1.30);
      var anchor = Math.abs(lp[0] - c) < 8 ? "middle" : (lp[0] > c ? "start" : "end");
      verts += '<circle cx="' + p[0].toFixed(1) + '" cy="' + p[1].toFixed(1) + '" r="3" fill="var(--ink)"/>';
      labs += '<text x="' + lp[0].toFixed(1) + '" y="' + (lp[1] + 1).toFixed(1) + '" fill="var(--ink-2)" font-size="9.5" text-anchor="' + anchor + '" direction="rtl">' + names[i] + "</text>" +
        '<text x="' + lp[0].toFixed(1) + '" y="' + (lp[1] + 12).toFixed(1) + '" fill="var(--accent)" font-size="9" text-anchor="' + anchor + '">' + pct(v) + "</text>";
    });
    return '<svg viewBox="0 0 ' + size + ' ' + size + '" width="' + size + '" height="' + size + '" style="margin:0 auto;display:block;color:var(--ink)">' +
      '<defs><radialGradient id="rg" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="var(--accent)" stop-opacity=".30"/><stop offset="1" stop-color="var(--accent)" stop-opacity=".08"/></radialGradient></defs>' +
      rings + spokes + '<path d="' + poly + '" fill="url(#rg)" stroke="var(--accent)" stroke-width="1.6" stroke-linejoin="round"/>' + verts + labs + "</svg>";
  }

  function chartHeatmap(days) {
    var cols = 7, cw = 32, ch = 26, gx = 5, gy = 5;
    var w = cols * cw + (cols - 1) * gx, h = Math.ceil(days.length / cols) * ch + Math.ceil(days.length / cols - 1) * gy;
    var cells = "";
    days.forEach(function (v, i) {
      var x = (i % cols) * (cw + gx), y = Math.floor(i / cols) * (ch + gy);
      if (v < 0) {
        cells += '<rect x="' + x + '" y="' + y + '" width="' + cw + '" height="' + ch + '" rx="5" fill="none" stroke="currentColor" stroke-opacity=".18" stroke-dasharray="2 3"/>';
      } else {
        cells += '<rect x="' + x + '" y="' + y + '" width="' + cw + '" height="' + ch + '" rx="5" fill="var(--accent)" fill-opacity="' + (0.08 + 0.8 * Math.pow(v, 0.75)).toFixed(2) + '"/>';
      }
    });
    return '<svg viewBox="-1 -1 ' + (w + 2) + ' ' + (h + 2) + '" style="width:100%;display:block;direction:ltr;color:var(--ink)">' + cells + "</svg>";
  }

  function chartHist(vals, opt) {
    opt = opt || {};
    var w = 300, h = opt.h || 96, pad = 10, peak = Math.max.apply(null, vals) || 1;
    var n = vals.length, gap = 3, bw = (w - pad * 2 - gap * (n - 1)) / n;
    var base = h - pad - 10, out = "";
    vals.forEach(function (v, i) {
      var bh = Math.max(1.5, (v / peak) * (base - pad));
      out += '<rect x="' + (pad + i * (bw + gap)).toFixed(1) + '" y="' + (base - bh).toFixed(1) + '" width="' + bw.toFixed(1) +
        '" height="' + bh.toFixed(1) + '" rx="1.5" fill="var(--accent)" fill-opacity="' + (0.4 + 0.55 * (v / peak)).toFixed(2) + '"/>';
    });
    var marker = "";
    if (opt.premature) {
      var px = pad + opt.premature * (w - pad * 2);
      marker = '<line x1="' + px + '" y1="' + (pad - 2) + '" x2="' + px + '" y2="' + (base + 3) +
        '" stroke="#c95b50" stroke-width="1.2" stroke-dasharray="3 4"/>' +
        '<text x="' + (px + 4) + '" y="' + (pad + 7) + '" fill="#c95b50" font-size="8">۲۰۰ms</text>';
    }
    return '<svg viewBox="0 0 ' + w + ' ' + h + '" style="width:100%;display:block">' + out +
      '<line x1="' + pad + '" y1="' + base + '" x2="' + (w - pad) + '" y2="' + base + '" stroke="var(--ink)" stroke-opacity=".14"/>' + marker + "</svg>";
  }

  function medallion(glyph, size, accent) {
    return '<div class="medallion" style="width:' + size + 'px;height:' + size + 'px;color:' + (accent || "var(--lab)") + '">' + ICONS[glyph] + "</div>";
  }

  /* ============================ shell ============================ */

  var IMMERSIVE = ["lab", "brief", "arena", "report", "assessment"];

  function appbar(title, subtitle, back) {
    return '<div class="appbar" data-src="LabTopAppBar">' +
      (back ? '<button class="back" data-act="back" aria-label="بازگشت">' + ICONS.BACK + "</button>" : "") +
      '<div class="titles stack"><span class="t-title">' + title + "</span>" +
      (subtitle ? '<span class="t-caption dim">' + subtitle + "</span>" : "") + "</div></div>";
  }

  function dock(active) {
    return '<div class="dock-wrap"><div class="dock" data-src="NexusFloatingNavigationBar">' +
      DOCK.map(function (d) {
        return '<button class="item' + (active === d[0] ? " on" : "") + '" data-act="nav" data-route="' + d[0] + '">' +
          ICONS[d[2]] + "<span>" + d[1] + "</span></button>";
      }).join("") + "</div></div>";
  }

  /* ============================ views ============================ */

  function viewWelcome() {
    return '<div class="scroll no-dock" style="display:flex;flex-direction:column;align-items:center;gap:16px;padding-top:18px">' +
      medallion("NEXUS_HUB", 78, "var(--accent)") +
      '<div class="t-display center" style="margin-top:6px">به «هدف» خوش آمدید</div>' +
      '<div class="t-body dim center">آتلیه ۱۰۰٪ آفلاین با طراحی آرام و چندلایه برای تقویت سرعت دید، تایپ هوشمند، تندخوانی و تمرکز ذهن</div>' +
      '<div class="row gap10" style="width:100%">' +
        '<button class="btn grow" data-act="noop" data-src="NexusActionButton">فارسی</button>' +
        '<button class="btn outlined grow" data-act="noop">English</button></div>' +
      '<div class="row gap10" style="width:100%">' +
        '<button class="btn outlined grow" style="--accent:var(--mint)" data-act="theme" data-value="light">کتان خام لطیف (روشن)</button>' +
        '<button class="btn outlined grow" style="--accent:var(--gold)" data-act="theme" data-value="dark">شب مخملی گرم</button></div>' +
      '<div class="card" style="width:100%" data-src="NexusSpecularCard">' +
        '<div class="t-caption dim">نام شما (اختیاری)</div>' +
        '<div class="mt6" style="border-radius:14px;background:var(--recessed);border:1px solid color-mix(in srgb,var(--muted) 28%,transparent);padding:12px">' +
          '<input id="nameInput" value="' + esc(state.name) + '" placeholder="مثلاً: سارا، امیر..." style="width:100%;border:none;background:transparent;outline:none;color:var(--ink);font:inherit" />' +
        "</div>" +
        '<div class="t-caption dim mt14">کدام بخش برایتان در اولویت است؟</div>' +
        '<div class="mt8 grid9" style="grid-template-columns:1fr 1fr;gap:8px;direction:rtl">' +
          Object.keys(LABS).map(function (k) {
            var lab = LABS[k], on = state.focus === k;
            return '<button class="chip" data-act="focus" data-lab="' + k + '" style="display:flex;align-items:center;gap:8px;padding:10px;border-radius:16px;background:' +
              (on ? "color-mix(in srgb,var(--lab-" + k + ") 14%,transparent)" : "var(--recessed)") +
              ';border:1px solid ' + (on ? "var(--lab-" + k + ")" : "var(--edge-bot)") + ';color:var(--ink)">' +
              '<span style="width:34px;height:34px;display:grid;place-items:center;border-radius:11px;background:color-mix(in srgb,var(--lab-' + k + ') 22%,transparent);color:var(--lab-' + k + ')">' +
              '<span style="display:block;width:18px;height:18px">' + ICONS[k] + "</span></span>" +
              '<span class="t-caption">' + lab.fa + "</span></button>";
          }).join("") +
        "</div></div>" +
      '<button class="btn block" data-act="enter">ورود به آتلیه هدف</button></div>';
  }

  function greetName() { return state.name.trim() || "دوست من"; }

  function viewHome() {
    var streak = 12, avg = 0.87, rounds = 128;
    return appbar("هدف") +
      '<div class="t-caption dim mb4" data-src="HomeNexusHubScreen">خوش آمدی، ' + esc(greetName()) + "</div>" +
      '<div class="row gap12 mb12">' + medallion("NEXUS_HUB", 74, "var(--accent)") +
        '<div class="stack"><span class="t-title-m">آتلیه آرام تمرین ذهن، تندخوانی و تایپ</span>' +
        '<span class="t-caption mute">۴ استودیو · ۳۱ تمرین</span></div></div>' +

      '<div class="card mb10" data-src="NexusSpecularCard · برنامه امروز">' +
        '<div class="t-title-m">برنامه آرام و هدفمند امروز</div>' +
        '<div class="t-body dim mt4">زمان و ریتم دلخواهت را انتخاب کن؛ موتور تطبیقی سطح هر تمرین را متناسب با دقت تو تنظیم می‌کند.</div>' +
        '<div class="row between mt12"><span class="t-caption dim">مدت جلسه تمرین</span><span class="chip soft">۲۰ دقیقه</span></div>' +
        '<div class="row gap6 mt10"><span class="chip">ملایم</span><span class="chip on">تطبیقی</span><span class="chip">متمرکز</span></div>' +
        '<div class="mt14"><button class="btn block" data-act="startSession">شروع جلسه امروز</button></div>' +
        '<div class="mt8"><button class="btn block outlined" data-act="nav" data-route="assessment">تعیین سطح</button></div>' +
      "</div>" +

      '<div class="row gap8 mb12" style="direction:rtl">' +
        '<div class="stat grow"><b>' + fa(rounds) + "</b><span>نوبت کامل</span></div>" +
        '<div class="stat grow"><b>' + fa(streak) + " روز</b><span>پیوستگی</span></div>" +
        '<div class="stat grow"><b>' + pct(avg) + "</b><span>میانگین دقت</span></div></div>" +

      '<div class="card mb10">' +
        '<div class="row between mb8"><span class="t-title-m">بخش‌های چهارگانه مهارت</span><span class="t-caption mute">انتخاب مستقیم از ۳۱ تمرین تخصصی</span></div>' +
        '<div class="row gap6 wrap mb10" style="direction:rtl">' +
          '<span class="chip on">همه (۳۱)</span><span class="chip">بینایی (۷)</span><span class="chip">تایپ (۹)</span>' +
          '<span class="chip">تندخوانی (۷)</span><span class="chip">تمرکز (۸)</span></div>' +
        Object.keys(LABS).map(function (k) {
          var lab = LABS[k];
          return '<div class="list-item" data-act="openLab" data-lab="' + k + '" style="--lab:' + "var(--lab-" + k + ')">' +
            '<span style="width:34px;height:34px;display:grid;place-items:center;border-radius:11px;background:color-mix(in srgb,var(--lab) 16%,transparent);color:var(--lab)">' +
            '<span style="display:block;width:19px;height:19px">' + ICONS[k] + "</span></span>" +
            '<div class="stack grow"><span class="t-title-m">' + lab.fa + "</span>" +
            '<span class="t-caption mute">' + lab.exercises.length + " تمرین</span></div>" +
            '<span class="t-caption" style="color:var(--lab)">ورود ›</span></div>';
        }).join("") +
      "</div>" +

      '<div class="card mb10">' +
        '<div class="row between mb8"><span class="t-title-m">گام‌های پیشنهادی امروز</span>' +
        '<span class="t-caption mute">برنامه کامل ۷ روزه</span></div>' +
        [["VISION", 0, 6, true], ["TYPE", 6, 5, true], ["BRAIN", 0, 9, false]].map(function (s) {
          var lab = LABS[s[0]], ex = lab.exercises[s[1]];
          return '<div class="list-item" data-act="openEx" data-lab="' + s[0] + '" data-ex="' + ex[0] + '" style="--lab:var(--lab-' + s[0] + ')">' +
            '<div class="stack grow"><span class="t-title-m">' + lab.fa + " • " + ex[1] + "</span>" +
            '<span class="t-caption mute">' + fa(s[2]) + " دقیقه</span></div>" +
            '<span class="chip ' + (s[3] ? "soft" : "") + '" style="opacity:' + (s[3] ? 1 : 0.55) + '">' + (s[3] ? "اجرا" : "تکمیل شد") + "</span></div>";
        }).join("") + "</div>";
  }

  function viewLab(labKey) {
    var lab = LABS[labKey];
    var seed = seeded(hash(labKey));
    var spark = [0, 1, 2, 3, 4, 5, 6].map(function (i) { return 52 + seed() * 30; });
    return appbar(lab.fa, "آزمایشگاه " + lab.fa + " · " + lab.exercises.length + " تمرین", true) +
      '<div class="card mb10" style="--lab:var(--lab-' + labKey + ')">' +
        '<div class="row between mb6"><span class="t-caption dim">نتایج اخیر شما</span><span class="chip">۷ روز</span></div>' +
        chartTrend(spark, { accent: "var(--lab)", id: labKey }) + "</div>" +
      '<div class="card mb10">' +
        '<div class="t-caption dim mb6">آماده‌سازی و تنظیم سطح</div>' +
        '<div class="t-body">سطح پیش‌فرض موتور تطبیقی بر اساس دقت ثبت‌شده‌ات انتخاب می‌شود؛ پیش از شروع می‌توانی دستی تغییرش بدهی.</div>' +
        '<div class="mt10 row gap6">' + [1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map(function (n) {
          return '<span class="chip' + (n === 4 ? " on" : "") + '" style="--lab:var(--lab-' + labKey + ')">' + fa(n) + "</span>";
        }).join("") + "</div></div>" +
      '<div class="stack gap10">' + lab.exercises.map(function (ex) {
        return '<div class="card" style="--lab:var(--lab-' + labKey + ');padding:14px" data-act="openEx" data-lab="' + labKey + '" data-ex="' + ex[0] + '">' +
          '<div class="t-title-m mb4">' + ex[1] + "</div>" +
          '<div class="t-caption dim">' + ex[3] + "</div>" +
          '<div class="row between mt8"><span class="t-caption mute">' + ex[2] + "</span>" +
          '<span class="t-caption" style="color:var(--lab)">شروع ›</span></div></div>';
      }).join("") + "</div>";
  }

  function viewBrief(labKey, exId) {
    var lab = LABS[labKey];
    var ex = lab.exercises.filter(function (e) { return e[0] === exId; })[0] || lab.exercises[0];
    return appbar(ex[1], lab.fa + " · روش انجام", true) +
      '<div class="card mb10 accent" style="--lab:var(--lab-' + labKey + ')">' +
        '<div class="t-caption dim mb4">روش انجام بازی</div>' +
        '<div class="t-body">' + ex[3] + "</div>" +
        '<div class="t-caption mute mt8" style="direction:ltr;text-align:left">' + ex[2] + "</div></div>" +
      '<div class="card mb10">' +
        '<div class="t-caption dim mb8">سطح دشواری</div>' +
        '<div class="row gap6 wrap">' + [1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map(function (n) {
          return '<span class="chip' + (n === 4 ? " on" : "") + '" style="--lab:var(--lab-' + labKey + ')">' + fa(n) + "</span>";
        }).join("") + "</div></div>" +
      '<div class="card mb10">' +
        '<div class="t-caption dim mb4">توضیحات علمی و مبنای سنجش</div>' +
        '<div class="t-body dim">این پروتکل از کاتالوگ علمی آفلاین اپ می‌آید؛ سطح شواهد و مرجع داوری‌شده در بخش کتابخانه قابل مشاهده است.</div></div>' +
      '<div class="card mb14 flat"><div class="row between"><span class="t-body">دست‌گرمی کوتاه</span>' +
        '<span class="chip soft" style="--lab:var(--lab-' + labKey + ')">۲۰ ثانیه</span></div></div>' +
      '<button class="btn block lab" data-act="startArena" data-lab="' + labKey + '" data-ex="' + ex[0] + '">شروع تمرین اصلی ◀</button>';
  }

  /* ---------- arenas ---------- */

  function arenaShell(labKey, exId, inner, hud) {
    return appbar(LABS[labKey].exercises.filter(function (e) { return e[0] === exId; })[0][1], LABS[labKey].fa, true) +
      (hud || "") + inner;
  }

  function arenaUfov() {
    var rnd = seeded(4242), dots = "", dirs = 8;
    for (var i = 0; i < dirs; i++) {
      var a = -Math.PI / 2 + (i / dirs) * Math.PI * 2;
      var ecc = 30 + rnd() * 12;
      var left = 50 + Math.cos(a) * ecc, top = 50 + Math.sin(a) * ecc * 0.9;
      var lit = i === 3;
      dots += '<span class="dot" data-tap="' + i + '" style="left:' + left.toFixed(1) + '%;top:' + top.toFixed(1) + '%;width:' +
        (lit ? 34 : 13) + "px;height:" + (lit ? 34 : 13) + "px;transform:translate(-50%,-50%);" +
        (lit ? "background:color-mix(in srgb,var(--gold) 30%,transparent);box-shadow:0 0 0 1px var(--gold),0 0 22px color-mix(in srgb,var(--gold) 45%,transparent)" : "background:color-mix(in srgb,var(--ink) 22%,transparent)") + '"></span>';
    }
    return arenaShell("VISION", "VISION_PERIPHERAL_UFOV",
      '<div class="arena" style="height:360px;--lab:var(--lab-VISION)"><span class="fixation"></span>' + dots + "</div>" +
      '<div class="t-body center mt12">روی دایره‌ای که چشمک زد مستقیم ضربه بزن!</div>' +
      '<div class="row gap8 mt12"><div class="stat grow"><b>۲۸۰ <span style="font-size:10px">م‌ث</span></b><span>زمان واکنش</span></div>' +
      '<div class="stat grow"><b>۹۴٪</b><span>دقت این نوبت</span></div></div>' +
      '<button class="btn block outlined mt12" data-act="finish">پایان نوبت</button>',
      '<div class="row between mb10"><span class="chip">نوبت ۴ / ۱۲</span><span class="chip soft" style="--lab:var(--lab-VISION)">۱۴°</span></div>');
  }

  function arenaMot() {
    var rnd = seeded(991), balls = "";
    for (var i = 0; i < 8; i++) {
      var x = 12 + rnd() * 74, y = 14 + rnd() * 66, target = i < 3;
      balls += '<span class="mot-ball' + (target ? " target" : "") + '" data-ball="' + i + '" data-target="' + target + '" style="left:' + x.toFixed(1) + '%;top:' + y.toFixed(1) + '%;transform:translate(-50%,-50%)"></span>';
    }
    return arenaShell("VISION", "VISION_MOT",
      '<div class="arena" id="motArena" style="height:340px;--lab:var(--lab-VISION)">' + balls + "</div>" +
      '<div class="t-body center mt12">۱. گوی‌های طلایی را به خاطر بسپار (۳ گوی)</div>' +
      '<div class="t-caption mute center">۲. با چشم دنبالشان کن...</div>' +
      '<div class="row gap8 mt12"><div class="stat grow"><b>۳/۳</b><span>هدف‌های انتخابی</span></div>' +
      '<div class="stat grow"><b>۸</b><span>گوی در میدان</span></div></div>' +
      '<button class="btn block mt12" data-act="finish">بررسی پاسخ...</button>',
      '<div class="row between mb10"><span class="chip">نوبت ۲ / ۱۰</span><span class="chip soft" style="--lab:var(--lab-VISION)">۳ هدف</span></div>');
  }

  function arenaDiscrimination() {
    function ring(rot) {
      return '<div style="width:104px;height:104px;border-radius:50%;border:1.5px solid color-mix(in srgb,var(--ink) 35%,transparent);position:relative;transform:rotate(' + rot + 'deg)">' +
        '<span style="position:absolute;top:3px;left:50%;width:2px;height:14px;background:var(--ink);transform:translateX(-50%)"></span>' +
        '<span style="position:absolute;bottom:3px;left:50%;width:2px;height:14px;background:var(--ink);transform:translateX(-50%)"></span></div>';
    }
    return arenaShell("VISION", "VISION_DISCRIMINATION",
      '<div class="arena" style="height:300px;--lab:var(--lab-VISION);display:flex;align-items:center;justify-content:center;gap:34px;direction:ltr">' +
        ring(0) + ring(14) + "</div>" +
      '<div class="t-body center mt12">خطوط دایره سمت راست نسبت به دایره سمت چپ به کدام طرف کج شده‌اند؟</div>' +
      '<div class="row gap8 mt12"><button class="btn grow outlined" data-act="answer">↺ چرخش به چپ</button>' +
      '<button class="btn grow outlined" data-act="answer">چرخش به راست ↻</button></div>',
      '<div class="row between mb10"><span class="chip">نوبت ۳ / ۲۰</span><span class="chip soft" style="--lab:var(--lab-VISION)">۱۴ درجه</span></div>');
  }

  function arenaMatrix() {
    var pattern = ["◆", "◇", "◆", "◇", "◆", "◇", "◆", "؟", ""];
    return arenaShell("VISION", "VISION_PATTERN_RECOGNITION",
      '<div class="arena" style="padding:18px;--lab:var(--lab-VISION)">' +
        '<div class="grid9">' + pattern.map(function (s) {
          return '<div class="cell" style="cursor:default' + (s === "؟" ? ";background:color-mix(in srgb,var(--lab) 16%,var(--recessed));box-shadow:inset 0 0 0 2px var(--lab)" : "") + '">' + (s || "") + "</div>";
        }).join("") + "</div></div>" +
      '<div class="t-body center mt12">کدام شکل جای «؟» را در جدول کامل می‌کند؟</div>' +
      '<div class="row gap8 mt12">' + ["◆", "◇", "◈"].map(function (s) {
        return '<button class="btn grow outlined" data-act="answer" style="font-size:18px">' + s + "</button>";
      }).join("") + "</div>",
      '<div class="row between mb10"><span class="chip">نوبت ۵ / ۱۵</span><span class="chip soft" style="--lab:var(--lab-VISION)">سه گزینه</span></div>');
  }

  function arenaCueing() {
    return arenaShell("VISION", "VISION_ATTENTION_SWITCHING",
      '<div class="arena" style="height:300px;--lab:var(--lab-VISION);display:grid;place-items:center">' +
        '<div style="text-align:center">' +
        '<div style="font-size:30px;color:var(--muted)">←</div>' +
        '<div style="width:56px;height:56px;border-radius:50%;background:#4E7D8E;margin:14px auto 0;box-shadow:0 0 24px rgba(78,125,142,.45)"></div>' +
        '<div class="t-caption mute mt8">دایره آبی سمت چپ</div></div></div>' +
      '<div class="t-body center mt12">هر سمت که دایره آبی ظاهر شد، همان سمت را سریع لمس کن!</div>' +
      '<div class="row gap8 mt12"><button class="btn grow outlined" data-act="answer">← چپ</button>' +
      '<button class="btn grow outlined" data-act="answer">راست →</button></div>',
      '<div class="row between mb10"><span class="chip">نوبت ۷ / ۱۶</span><span class="chip soft" style="--lab:var(--lab-VISION)">۸۰٪ معتبر</span></div>');
  }

  function arenaCorsi() {
    var seq = [0, 4, 7, 2];
    return arenaShell("VISION", "VISION_SEQUENCE_RECALL",
      '<div class="arena" style="padding:16px;--lab:var(--lab-VISION)"><div class="grid9" id="corsiGrid">' +
        [0, 1, 2, 3, 4, 5, 6, 7, 8].map(function (i) {
          return '<div class="cell' + (seq.indexOf(i) === 0 ? " on" : "") + '" data-corsi="' + i + '"></div>';
        }).join("") + "</div></div>" +
      '<div class="t-body center mt12">به همان ترتیب بزن (۱/۴)</div>' +
      '<div class="row gap8 mt12"><button class="btn grow outlined" data-act="answer">⌫ اصلاح</button>' +
      '<button class="btn grow" data-act="finish">ثبت توالی</button></div>',
      '<div class="row between mb10"><span class="chip">نوبت ۲ / ۱۰</span><span class="chip soft" style="--lab:var(--lab-VISION)">فراخنا ۴</span></div>');
  }

  function arenaType(labKey, exId) {
    var sentence = "کتاب‌خانه‌ی دانشگاه هر روز صبح زود باز می‌شود.";
    return arenaShell(labKey, exId,
      '<div class="row gap8 mb10">' +
        '<div class="stat grow"><b id="tSpeed">۰</b><span>سرعت (نویسه/دقیقه)</span></div>' +
        '<div class="stat grow"><b id="tAcc">۱۰۰٪</b><span>دقت</span></div>' +
        '<div class="stat grow"><b id="tTime">۰:۰۰</b><span>زمان</span></div></div>' +
      '<div class="card mb10"><div class="t-caption dim mb6">' + LABS.TYPE.exercises.filter(function (e) { return e[0] === exId; })[0][3] + "</div>" +
        '<div class="type-text" id="typeSource">' + sentence + "</div>" +
        '<div class="mt8" style="border-radius:14px;background:var(--recessed);padding:12px">' +
        '<textarea id="typeInput" rows="2" placeholder="اینجا تایپ کنید (زمان با اولین کلید آغاز می‌شود)..." style="width:100%;border:none;background:transparent;color:var(--ink);font:inherit;resize:none;outline:none"></textarea></div>' +
        '<div class="row between mt8"><span class="t-caption mute">اکنون کلید «نیم‌فاصله» را بزنید</span><span class="chip">نیم‌فاصله</span></div></div>' +
      '<button class="btn block lab" data-act="finish">ثبت و پایان ✓</button>');
  }

  function arenaRsvp() {
    return arenaShell("READ", "READ_RSVP_ORP",
      '<div class="card mb10" style="padding:0;overflow:hidden">' +
        '<div class="t-caption dim" style="padding:14px 16px 0">نگاهت را روی حرف طلایی در مرکز کادر ثابت نگه دار</div>' +
        '<div class="arena rsvp" style="margin:10px 12px;height:170px"><span class="pivot-line"></span>' +
          '<div class="word" id="rsvpWord"><span class="pivot">آ</span>رامش</div></div>' +
        '<div class="row between" style="padding:0 16px 8px"><span class="t-caption mute">واژه ۴۲ از ۱۲۰</span><span class="t-caption mute">Ψ ۱۹ Ω</span></div>' +
        '<div class="row gap6" style="padding:0 12px 14px">' +
          '<button class="btn ghost grow sm" data-act="rsvpSpeed" data-delta="-1">− سرعت</button>' +
          '<button class="btn ghost grow sm" data-act="rsvpToggle">مکث ⏸</button>' +
          '<button class="btn ghost grow sm" data-act="rsvpSpeed" data-delta="1">+ سرعت</button></div></div>' +
      '<div class="card mb10"><div class="row between"><span class="t-caption dim">سرعت مؤثر این جلسه</span><span class="chip soft" id="rsvpWpm">۳۰۵ wpm</span></div>' +
        chartTrend([240, 262, 255, 281, 298, 291, 305], { accent: "var(--lab)", id: "rsvp" }) + "</div>" +
      '<button class="btn block lab" data-act="finish">رفتن به پرسش‌های درک مطلب</button>');
  }

  function arenaRead() {
    return arenaShell("READ", "READ_PACED_CONTROLLED",
      '<div class="card mb10" style="--lab:var(--lab-READ)">' +
        '<div class="t-reading" style="direction:rtl">ذهن آرام، مانند سطح دریاچه‌ای بی‌باد، می‌تواند جزئیاتی را ببیند که در هیاهو هرگز دیده نمی‌شوند. <mark style="background:color-mix(in srgb,var(--gold) 35%,transparent);color:inherit;border-radius:4px">تمرین کوتاه روزانه</mark> این آرامش را به عادت تبدیل می‌کند.</div></div>' +
      '<div class="card mb10"><div class="row between"><span class="t-caption dim">پیشرفت مطالعه</span><span class="chip">۴۵٪</span></div>' +
        '<div class="bar-track mt8"><div class="bar-fill" style="width:45%;--lab:var(--lab-READ)"></div></div></div>' +
      '<button class="btn block lab" data-act="finish">پایان مطالعه و پاسخ به سؤالات ◀</button>');
  }

  function arenaNback() {
    var cells = ["", "✦", "", "", "", "◈", "Λ", "", ""];
    return arenaShell("BRAIN", "BRAIN_DUAL_N_BACK",
      '<div class="row between mb8"><span class="t-caption dim">مقایسه با ۲ گام قبل</span><span class="chip soft" style="--lab:var(--lab-BRAIN)">N = ۲</span></div>' +
      '<div class="card mb10"><div class="grid9">' + cells.map(function (s) {
        return '<div class="cell' + (s ? " on" : "") + '" style="cursor:default">' + s + "</div>";
      }).join("") + "</div></div>" +
      '<div class="t-body center mb8">آیا با ۲ گام قبل یکی است؟</div>' +
      '<div class="row gap8"><button class="btn grow lab" data-act="answer">◎ مکان یکسان</button>' +
      '<button class="btn grow lab" data-act="answer">✦ نماد یکسان</button></div>' +
      '<button class="btn block outlined mt8" data-act="finish">رد شدن</button>');
  }

  function arenaStroop() {
    return arenaShell("BRAIN", "BRAIN_INHIBITORY_CONTROL",
      '<div class="card mb10" style="--lab:var(--lab-BRAIN)">' +
        '<div class="t-caption dim center">«رنگ واقعی نوشته» را انتخاب کن، نه معنی کلمه را!</div>' +
        '<div class="center" style="font:700 34px/1.4 var(--font);color:#4E7D8E;padding:14px 0">قرمز</div>' +
        '<div class="row gap8 wrap">' +
        [["قرمز", "#D15249"], ["آبی", "#4E7D8E"], ["سبز", "#548C73"], ["زرد", "#D49B38"]].map(function (c) {
          return '<button class="btn grow sm" data-act="answer" style="background:' + c[1] + '">' + c[0] + "</button>";
        }).join("") + "</div>" +
        '<div class="row gap8 mt10"><button class="btn grow outlined" data-act="answer">■ ایست!</button></div></div>' +
      '<div class="card flat"><div class="row between"><span class="t-caption dim">دقت کل این نوبت</span><span class="chip soft" style="--lab:var(--lab-BRAIN)">۹۱٪</span></div></div>');
  }

  function viewArena() {
    var lab = state.lab, ex = state.ex;
    if (lab === "VISION") {
      if (ex === "VISION_PERIPHERAL_UFOV") return arenaUfov();
      if (ex === "VISION_MOT") return arenaMot();
      if (ex === "VISION_DISCRIMINATION") return arenaDiscrimination();
      if (ex === "VISION_PATTERN_RECOGNITION") return arenaMatrix();
      if (ex === "VISION_ATTENTION_SWITCHING") return arenaCueing();
      if (ex === "VISION_SEQUENCE_RECALL") return arenaCorsi();
      return arenaShell(lab, ex,
        '<div class="arena" style="height:300px;--lab:var(--lab-VISION);display:grid;place-items:center">' +
        '<div style="width:120px;height:120px;border:1.5px solid color-mix(in srgb,var(--ink) 30%,transparent);border-radius:8px;position:relative">' +
        '<span style="position:absolute;inset:10px;background:repeating-linear-gradient(45deg,transparent 0 12px,color-mix(in srgb,var(--ink) 22%,transparent) 12px 14px)"></span></div></div>' +
        '<div class="t-body center mt12">آیا این خط آبی مورب در صفحه زیر وجود دارد؟</div>' +
        '<div class="row gap8 mt12"><button class="btn grow outlined" data-act="answer">✓ بله، دارد</button>' +
        '<button class="btn grow outlined" data-act="answer">✕ خیر، ندارد</button></div>',
        '<div class="row between mb10"><span class="chip">نوبت ۱ / ۲۰</span><span class="chip soft" style="--lab:var(--lab-VISION)">E1</span></div>');
    }
    if (lab === "TYPE") return arenaType(lab, ex);
    if (lab === "READ") return ex === "READ_RSVP_ORP" ? arenaRsvp() : arenaRead();
    if (ex === "BRAIN_DUAL_N_BACK") return arenaNback();
    if (ex === "BRAIN_INHIBITORY_CONTROL") return arenaStroop();
    return arenaShell(lab, ex,
      '<div class="card mb10" style="--lab:var(--lab-BRAIN)">' +
      '<div class="t-caption dim mb6">عدد بعدی دنباله چیست؟</div>' +
      '<div class="t-readable" style="font:600 22px/1.8 var(--font);direction:ltr;text-align:center">2 · 6 · 12 · 20 · <span style="color:var(--lab)">؟</span></div>' +
      '<div class="row gap8 mt12 wrap">' + [26, 28, 30, 32].map(function (n) {
        return '<button class="btn grow sm outlined" data-act="answer">' + fa(n) + "</button>";
      }).join("") + "</div></div>" +
      '<div class="card flat"><div class="t-body dim center">رابطه بین عددها را کشف کن و عدد بعدی را انتخاب کن.</div></div>',
      '<div class="row between mb10"><span class="chip">نوبت ۳ / ۱۵</span><span class="chip soft" style="--lab:var(--lab-BRAIN)">بذر ایزوله</span></div>');
  }

  function viewReport() {
    var lab = LABS[state.lab];
    var ex = lab.exercises.filter(function (e) { return e[0] === state.ex; })[0] || lab.exercises[0];
    var rnd = seeded(hash(state.lab + state.ex));
    var hist = [], i;
    for (i = 0; i < 18; i++) hist.push(Math.max(0, Math.round(30 * Math.exp(-Math.pow((i - 8) / 4, 2)) + rnd() * 3)));
    var metrics = {
      VISION: [["دقت پاسخ", "۸۷٪"], ["سرعت واکنش", "۳۱۲ م‌ث"], ["شاخص تشخیص", "۱٫۹۴ d′"]],
      TYPE: [["سرعت خالص", "۳۴۲ نویسه/دقیقه"], ["دقت کلیدزنی", "۹۸٪"], ["فاصله کلیدها", "۹۸ ± ۱۴ م‌ث"]],
      READ: [["سرعت مؤثر", "۳۰۵ wpm"], ["درک مطلب", "۸۰٪"], ["سرعت خام", "۳۴۰ wpm"]],
      BRAIN: [["دقت کل", "۹۱٪"], ["سرعت واکنش", "۴۴۸ م‌ث"], ["شاخص کارایی", "۲٫۳"]]
    }[state.lab];

    return appbar("نتیجه " + lab.fa, ex[1], true) +
      '<div class="card mb10 accent" style="--lab:var(--lab-' + state.lab + ')">' +
        '<div class="row gap8" style="direction:rtl">' + metrics.map(function (m) {
          return '<div class="grow center"><div class="t-metric-s">' + m[1] + "</div>" +
            '<div class="t-caption mute">' + m[0] + "</div></div>";
        }).join("") + "</div></div>" +
      '<div class="card mb10"><div class="row between mb6"><span class="t-caption dim">' +
        (state.lab === "TYPE" ? "فاصله کلیدها" : "توزیع سرعت پاسخ‌ها") + "</span>" +
        '<span class="chip soft" style="--lab:var(--lab-' + state.lab + ')">این نوبت</span></div>' +
        chartHist(hist, { premature: state.lab === "BRAIN" || state.lab === "VISION" ? 0.16 : 0 }) + "</div>" +
      '<div class="card mb10"><div class="t-caption dim mb6">روند ۷ نوبت اخیر</div>' +
        chartTrend([52, 55, 58, 56, 63, 67, 71], { accent: "var(--lab)", id: "rep" }) + "</div>" +
      '<div class="row gap8"><button class="btn grow laid lab outlined" data-act="startArena" data-lab="' + state.lab + '" data-ex="' + state.ex + '">تکرار تمرین</button>' +
      '<button class="btn grow lab" data-act="openLab" data-lab="' + state.lab + '">بازگشت به فهرست</button></div>';
  }

  function viewAnalytics() {
    var rnd = seeded(77);
    var days = [];
    for (var i = 0; i < 35; i++) days.push((i % 7 === 6 || rnd() < 0.12) ? -1 : 0.2 + rnd() * 0.75);
    days[34] = 0.9;
    return appbar("آمار و نمودار پیشرفت شما", "روند دقت، سرعت واکنش و تعادل چهار مهارت", false) +
      '<div class="card mb10 accent"><div class="row between"><div class="stack"><span class="t-title-m">آزمون جامع تعیین سطح</span>' +
        '<span class="t-caption mute">باتری استاندارد · ۱۸ دقیقه</span></div>' +
        '<button class="btn sm" data-act="nav" data-route="assessment">شروع</button></div></div>' +
      '<div class="card mb10"><div class="t-caption dim center mb4">توازن چهار مهارت اصلی</div>' +
        chartRadar([0.82, 0.64, 0.71, 0.55], ["بینایی", "تایپ", "مطالعه", "تمرکز"]) + "</div>" +
      '<div class="card mb10"><div class="row between mb8"><span class="t-caption dim">پیوستگی تمرین</span><span class="chip">۷ روز</span></div>' +
        chartHeatmap(days) +
        '<div class="t-caption mute mt8">هر خانه یک روز است؛ روشن‌تر یعنی تمرین بیشتر. شکاف‌ها هم بخشی از تصویرند.</div></div>' +
      '<div class="card mb10"><div class="row between mb6"><span class="t-caption dim">روند پیشرفت امتیاز</span><span class="chip soft">۱۸ نوبت</span></div>' +
        chartTrend([48, 52, 50, 57, 61, 59, 66, 70, 68, 74, 79, 83], { accent: "var(--accent)", id: "an" }) + "</div>" +
      '<div class="card mb10"><div class="row between mb6"><span class="t-caption dim">توزیع سرعت واکنش</span>' +
        '<span class="t-caption" style="color:#c95b50">زیر ۲۰۰ م‌ث = شتاب‌زده</span></div>' +
        chartHist([2, 5, 9, 16, 24, 31, 36, 33, 27, 21, 15, 10, 6, 4, 2, 1, 1, 0, 0, 0], { premature: 0.2, h: 110 }) + "</div>" +
      '<div class="card mb10"><div class="t-caption dim mb6">تاریخچه تمرین‌های اخیر</div>' +
        [["بینایی", "ردیابی چند شیء (MOT)", "۸۷٪"], ["تایپ", "نیم‌فاصله", "۹۸٪"], ["تمرکز", "N-Back دوگانه", "۹۱٪"]].map(function (r, i) {
          return '<div class="list-item" style="cursor:default;padding:10px 0"><div class="stack grow"><span class="t-caption">' + r[1] + "</span>" +
            '<span class="t-caption mute">' + r[0] + " · امروز</span></div><span class=\"chip soft\">" + r[2] + "</span></div>";
        }).join("") + "</div>";
  }

  function viewAssessment() {
    return appbar("باتری استاندارد", "کالیبراسیون خط پایه · بازآزمون مستقل", true) +
      '<div class="card mb10"><div class="t-body dim">محرک‌های این باتری با بذر ایزوله (BASELINE_ASSESSMENT / INDEPENDENT_ASSESSMENT) تولید می‌شوند تا هرگز با تمرین‌های روزانه هم‌پوشانی نداشته باشند.</div></div>' +
      '<div class="card mb10"><div class="t-caption dim center mb4">اثر انگشت خط پایه</div>' +
        chartRadar([0.74, 0.61, 0.68, 0.58], ["بینایی", "تایپ", "مطالعه", "تمرکز"]) +
        '<div class="t-caption mute center mt6">شعاع هر محور دقت ثبت‌شده در آن آزمایشگاه است، نه یک نمرهٔ ساختگی.</div></div>' +
      '<div class="card mb10"><div class="t-caption dim mb6">رکوردهای خط پایه ثبت‌شده</div>' +
        [["B-014", "۱۴۰۴/۰۸/۲۲", "۷۲٫۴"], ["B-013", "۱۴۰۴/۰۷/۰۸", "۶۸٫۹"], ["B-012", "۱۴۰۴/۰۶/۲۴", "۶۵٫۱"]].map(function (r) {
          return '<div class="list-item" style="cursor:default;padding:10px 0"><span class="t-caption grow">' + r[0] + " · " + r[1] +
            "</span><span class=\"chip soft\">" + r[2] + "</span></div>";
        }).join("") + "</div>" +
      '<button class="btn block lab" data-act="finishAssessment">شروع باتری استاندارد</button>';
  }

  function viewLibrary() {
    return appbar("کتابخانه علمی، برنامه‌ساز و نقاط عطف", "شواهد علمی · برنامه‌ساز · نقاط عطف", false) +
      '<div class="row gap6 mb10"><span class="chip on">شواهد علمی</span><span class="chip">برنامه‌ساز</span><span class="chip">نقاط عطف</span></div>' +
      '<div class="row gap8 mb10"><div class="stat grow"><b>۲۰</b><span>مراجع داوری‌شده</span></div>' +
        '<div class="stat grow"><b>۳۱</b><span>پروتکل</span></div><div class="stat grow"><b>۶۲</b><span>رکورد شواهد</span></div></div>' +
      '<div class="card mb10"><div class="t-caption dim mb6">سطح شواهد (E1–E4)</div>' +
        '<div class="row gap8" style="direction:ltr">' + [["E1", 14, "#548C73"], ["E2", 22, "#C88B3E"], ["E3", 17, "#8B6A9F"], ["E4", 9, "#D4725C"]].map(function (b) {
          return '<div class="grow center"><div style="height:' + (b[1] * 4) + "px;background:" + b[2] +
            ';border-radius:6px 6px 2px 2px;opacity:.8"></div><div class="t-caption mute mt4">' + b[0] + " · " + b[1] + "</div></div>";
        }).join("") + "</div></div>" +
      '<div class="card mb10"><div class="t-title-m">سرعت پردازش بینایی و توجه</div>' +
        '<div class="t-caption mute mt4" style="direction:ltr;text-align:right">DOI: 10.1037/a0030705 · سطح شواهد E1</div>' +
        '<div class="row gap6 mt8"><span class="chip">UFOV</span><span class="chip">توجه</span><span class="chip">Gabor</span></div></div>' +
      '<div class="card mb10"><div class="t-title-m">حافظه کاری و N-Back</div>' +
        '<div class="t-caption mute mt4" style="direction:ltr;text-align:right">DOI: 10.1016/j.neuroimage.2004.08.027 · E2</div></div>' +
      '<div class="card mb10"><div class="t-caption dim mb8">برنامه‌ساز با چرخه استراحت الزامی (حداکثر ۶ روز فعال)</div>' +
        '<div class="row gap4" style="direction:ltr">' + [1, 1, 1, 0, 0, 0, ""].map(function (d, i) {
          return '<div style="flex:1;aspect-ratio:1;border-radius:8px;display:grid;place-items:center;font-size:11px;' +
            (d === 1 ? "background:color-mix(in srgb,var(--accent) 26%,transparent);color:var(--ink)" : "border:1px dashed var(--edge-bot);color:var(--muted)") + '">' +
            (i === 6 ? "–" : d === 1 ? "✓" : "◦") + "</div>";
        }).join("") + "</div></div>";
  }

  function viewSettings() {
    var dark = state.theme === "dark";
    return appbar("حاکمیت داده، دسترس‌پذیری و تنظیمات", "", false) +
      '<div class="card mb10" style="box-shadow:inset 0 0 0 1px color-mix(in srgb,var(--mint) 45%,transparent)">' +
        '<div class="row gap8"><span style="color:var(--mint)">◉</span><span class="t-title-m">تأیید قرنطینه آفلاین: بدون مجوز اینترنت (Air-Gapped)</span></div>' +
        '<div class="t-caption dim mt6">۱۰۰٪ داده‌ها به صورت محلی روی دستگاه شما ذخیره می‌شوند؛ هیچ سرور، ردیاب یا تله‌متری ابری وجود ندارد.</div></div>' +
      '<div class="card mb10"><div class="row between"><span class="t-caption dim">زبان و سیستم نوری NEXUS</span><span class="chip on">فارسی (RTL)</span></div>' +
        '<div class="row gap6 mt10"><span class="chip' + (!dark ? " on" : "") + '" data-act="theme" data-value="light">کتان خام لطیف</span>' +
        '<span class="chip' + (dark ? " on" : "") + '" data-act="theme" data-value="dark">شب مخملی گرم</span></div></div>' +
      '<div class="card mb10"><div class="row between"><span class="t-caption dim">مقیاس نوشتار و رده گرافیکی / کاهش حرکت</span>' +
        '<span class="chip">' + fa(Math.round(state.scale * 100)) + "٪</span></div>" +
        '<div class="row gap6 mt10"><span class="chip" data-act="scale" data-value="-1">−</span>' +
        '<span class="chip" data-act="scale" data-value="1">+</span><span class="chip">کاهش حرکت: خاموش</span></div></div>' +
      '<div class="card mb10"><div class="t-caption dim mb6">پشتیبان‌گیری و بازیابی رمزنگاری‌شده (AES-256-GCM)</div>' +
        '<div style="border-radius:14px;background:var(--recessed);border:1px solid var(--edge-bot);padding:11px 12px" class="t-body mute">••••••••••••</div>' +
        '<div class="t-caption mute mt6">گذرواژه رمزنگاری (حداقل ۸ نویسه):</div>' +
        '<div class="row gap8 mt10"><button class="btn grow outlined sm" data-act="noop">برون‌ریزی امن</button>' +
        '<button class="btn grow outlined sm" data-act="noop">بازبینی و بازیابی</button></div></div>' +
      '<div class="card mb10" style="box-shadow:inset 0 0 0 1px color-mix(in srgb,#c95b50 40%,transparent)">' +
        '<div class="t-caption" style="color:#c95b50">پاک‌سازی کامل و بازگشت به تنظیمات کارخانه</div>' +
        '<div class="t-body dim mt4">درخواست حذف کامل تمام داده‌های محلی</div>' +
        '<button class="btn block outlined mt10" style="--accent:#c95b50">تأیید قطعی و غیرقابل‌بازگشت پاک‌سازی</button></div>';
  }

  /* ============================ render ============================ */

  function esc(s) {
    return String(s).replace(/[&<>"]/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c];
    });
  }

  function currentHTML() {
    switch (state.view) {
      case "welcome": return viewWelcome();
      case "home": return viewHome();
      case "lab": return viewLab(state.lab);
      case "brief": return viewBrief(state.lab, state.ex);
      case "arena": return viewArena();
      case "report": return viewReport();
      case "analytics": return viewAnalytics();
      case "assessment": return viewAssessment();
      case "library": return viewLibrary();
      case "settings": return viewSettings();
      default: return viewHome();
    }
  }

  var dockKey = function () {
    if (state.view === "home") return "home";
    if (state.view === "analytics") return "analytics";
    if (state.view === "library") return "library";
    if (state.view === "settings") return "settings";
    return "";
  };

  function render() {
    var device = document.getElementById("device");
    device.dataset.theme = state.theme;
    device.dataset.lab = state.lab;
    device.style.setProperty("--scale", state.scale);
    device.classList.toggle("review", state.review);

    var immersive = IMMERSIVE.indexOf(state.view) >= 0;
    var html = currentHTML();
    document.getElementById("scroll").className = "scroll" + (immersive ? " no-dock" : "");
    document.getElementById("scroll").innerHTML = html;
    document.getElementById("dockSlot").innerHTML = immersive ? "" : dock(dockKey());
    document.getElementById("scroll").scrollTop = 0;

    // per-view behaviour
    if (state.view === "welcome") {
      var input = document.getElementById("nameInput");
      if (input) input.addEventListener("input", function () { state.name = this.value; save(); });
    }
    if (state.view === "arena" && state.lab === "TYPE") hookType();
    if (state.view === "arena" && state.lab === "READ" && state.ex === "READ_RSVP_ORP") hookRsvp();
    if (state.view === "arena" && state.ex === "VISION_MOT") hookMot();
    updatePanel();
  }

  /* ---------- arena behaviour ---------- */

  var typeState = null;
  function hookType() {
    var input = document.getElementById("typeInput");
    var speed = document.getElementById("tSpeed");
    var acc = document.getElementById("tAcc");
    var time = document.getElementById("tTime");
    var srcEl = document.getElementById("typeSource");
    if (!input || !speed || !acc || !time || !srcEl) return;
    var src = srcEl.textContent;
    var start = 0, timer = null, typed = 0, errors = 0;
    typeState = { input: input };
    input.addEventListener("input", function () {
      if (!start && input.value.length) {
        start = Date.now();
        timer = setInterval(function () {
          var s = Math.floor((Date.now() - start) / 1000);
          time.textContent = fa(Math.floor(s / 60)) + ":" + fa(("0" + (s % 60)).slice(-2));
        }, 500);
      }
      typed = input.value.length;
      var srcChars = input.value.split("").filter(function (c, i) { return c === src[i]; }).length;
      errors = typed - srcChars;
      acc.textContent = fa(typed ? Math.round((srcChars / typed) * 100) : 100) + "٪";
      if (start) {
        var mins = Math.max(1 / 60, (Date.now() - start) / 60000);
        speed.textContent = fa(Math.round(typed / mins));
      }
      // paint source
      var out = "", i;
      for (i = 0; i < src.length; i++) {
        if (i < typed) {
          out += '<span class="' + (input.value[i] === src[i] ? "done" : "miss") + '">' + src[i] + "</span>";
        } else if (i === typed) {
          out += '<span class="caret">' + src[i] + "</span>";
        } else {
          out += src[i];
        }
      }
      document.getElementById("typeSource").innerHTML = out;
    });
  }

  var rsvp = null;
  function hookRsvp() {
    var words = ["آرامش", "ذهن", "در", "سکوت", "پیرامون", "شکل", "می‌گیرد", "و", "تمرکز", "به", "عادت", "تبدیل", "می‌شود"];
    var idx = 0, playing = true, wpm = 305, timer = null;
    var wordEl = document.getElementById("rsvpWord");
    var wpmEl = document.getElementById("rsvpWpm");
    if (!wordEl || !wpmEl) return;
    function paint() {
      var w = words[idx % words.length];
      var pivot = Math.min(1, Math.max(0, Math.floor(w.length * 0.34)));
      wordEl.innerHTML = '<span class="pivot">' + w[pivot] + "</span>" + w.slice(pivot + 1);
      var line = wordEl.parentNode && wordEl.parentNode.querySelector(".pivot-line");
      if (line) line.style.display = "block";
    }
    function tick() {
      paint();
      idx++;
    }
    function start() {
      stop();
      timer = setInterval(tick, Math.max(60, Math.round(60000 / wpm)));
      playing = true;
    }
    function stop() { if (timer) clearInterval(timer); timer = null; }
    rsvp = { toggle: function () { playing ? (stop(), playing = false) : start(); }, speed: function (d) {
      wpm = Math.min(900, Math.max(120, wpm + d * 30));
      wpmEl.textContent = fa(wpm) + " wpm";
      if (playing) start();
    } };
    paint(); start();
  }

  function hookMot() {
    var arena = document.getElementById("motArena");
    if (!arena) return;
    arena.querySelectorAll("[data-ball]").forEach(function (b) {
      b.addEventListener("click", function () {
        b.classList.toggle("picked");
      });
    });
    var i = 0;
    setInterval(function () {
      arena.querySelectorAll("[data-ball]").forEach(function (b, k) {
        if (k === i % 8) return;
        var x = 10 + Math.random() * 78, y = 12 + Math.random() * 68;
        b.style.left = x + "%"; b.style.top = y + "%";
      });
      i++;
    }, 900);
  }

  /* ---------- events ---------- */

  document.addEventListener("click", function (e) {
    var t = e.target.closest("[data-act]");
    if (!t) return;
    var act = t.dataset.act;

    if (act === "noop") return;
    if (act === "back") { return go(BACK[state.view] ? BACK[state.view]() : "home"); }
    if (act === "nav") {
      var r = t.dataset.route;
      if (r === "assessment") return go("assessment");
      return go(r);
    }
    if (act === "openLab") { state.lab = t.dataset.lab; return go("lab"); }
    if (act === "openEx") {
      state.lab = t.dataset.lab; state.ex = t.dataset.ex;
      return go("brief");
    }
    if (act === "startArena") {
      state.lab = t.dataset.lab; state.ex = t.dataset.ex;
      return go("arena");
    }
    if (act === "startSession") {
      state.lab = "VISION"; state.ex = LABS.VISION.exercises[3][0];
      return go("brief");
    }
    if (act === "enter") {
      state.onboarded = true;
      state.name = (document.getElementById("nameInput") || {}).value || state.name;
      return go("home");
    }
    if (act === "focus") { state.focus = t.dataset.lab; save(); return render(); }
    if (act === "theme") { state.theme = t.dataset.value; save(); return render(); }
    if (act === "scale") {
      state.scale = Math.min(1.3, Math.max(0.9, state.scale + 0.05 * Number(t.dataset.value)));
      save(); return render();
    }
    if (act === "answer") {
      t.style.transform = "scale(.97)";
      setTimeout(function () { if (state.view === "arena") go("report"); }, 260);
      return;
    }
    if (act === "finish") return go("report");
    if (act === "finishAssessment") return go("analytics");
    if (act === "rsvpToggle") { if (rsvp) rsvp.toggle(); t.textContent = t.textContent.indexOf("ادامه") >= 0 ? "مکث ⏸" : "ادامه ◀"; return; }
    if (act === "rsvpSpeed") { if (rsvp) rsvp.speed(Number(t.dataset.delta)); return; }
  });

  var BACK = {
    lab: function () { return "home"; },
    brief: function () { return "lab"; },
    arena: function () { return "brief"; },
    report: function () { return "lab"; },
    assessment: function () { return "analytics"; }
  };

  /* ---------- preview tools ---------- */

  function updatePanel() {
    var p = document.getElementById("panel");
    p.classList.toggle("open", !!state.panel);
    var chip = document.getElementById("srcChip");
    document.querySelectorAll("[data-src]").forEach(function (el) {
      el.addEventListener("mouseenter", function (ev) {
        if (!state.review) return;
        chip.style.display = "block";
        chip.textContent = el.dataset.src;
        chip.style.left = Math.min(window.innerWidth - 280, ev.clientX + 12) + "px";
        chip.style.top = ev.clientY + 14 + "px";
      });
      el.addEventListener("mouseleave", function () { chip.style.display = "none"; });
    });
  }

  function buildPanel() {
    return '<h4>پیش‌نمایش · وضعیت</h4>' +
      '<div class="note">این صفحه بازسازی صفحه‌های اپ از روی کد Compose است. متن‌ها، رنگ‌ها و ترتیب اجزا از سورس گرفته شده؛ رندر، HTML است نه Compose. ارقام نمودارها شبیه‌سازی‌شده‌اند.</div>' +
      '<h4 style="margin-top:12px">پرش سریع</h4>' +
      [["خانه", "home"], ["بینایی", "lab:VISION"], ["تایپ", "lab:TYPE"], ["تندخوانی", "lab:READ"],
       ["تمرکز", "lab:BRAIN"], ["پیشرفت", "analytics"], ["تعیین سطح", "assessment"],
       ["کتابخانه", "library"], ["تنظیمات", "settings"], ["خوش‌آمد", "welcome"]].map(function (l) {
        return '<a data-jump="' + l[1] + '">' + l[0] + "</a>";
      }).join("") +
      '<h4 style="margin-top:12px">فایل‌های منبع</h4>' +
      '<div class="note"><code>MainActivity.kt</code><br><code>NexusTheme.kt</code><br><code>NexusComponentsAndCharts.kt</code><br>' +
      "<code>VisionLaboratoryScreen.kt</code><br><code>TypeLaboratoryScreen.kt</code><br><code>ReadLaboratoryScreen.kt</code><br>" +
      "<code>BrainLaboratoryScreen.kt</code><br><code>PerformanceCenterScreen.kt</code></div>";
  }

  function boot() {
    load();
    document.getElementById("panel").innerHTML = buildPanel();
    document.getElementById("panel").addEventListener("click", function (e) {
      var a = e.target.closest("[data-jump]");
      if (!a) return;
      var j = a.dataset.jump;
      if (j.indexOf("lab:") === 0) { state.lab = j.slice(4); go("lab"); }
      else if (j === "welcome") { state.onboarded = false; go("welcome"); }
      else go(j);
    });
    document.getElementById("tTheme").addEventListener("click", function () {
      state.theme = state.theme === "dark" ? "light" : "dark"; save(); render();
    });
    document.getElementById("tReview").addEventListener("click", function () {
      state.review = !state.review;
      this.classList.toggle("on", state.review);
      render();
    });
    document.getElementById("tPanel").addEventListener("click", function () {
      state.panel = !state.panel; updatePanel();
    });
    render();
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", boot);
  else boot();
})();
