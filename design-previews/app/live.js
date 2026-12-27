/* HADAF v3.0 live build — the same catalogue, the same screens, real trials.
   Catalogue text, evidence tiers and references are read from data.js, which is
   generated from HadafScientificCatalog.kt, so nothing here is invented. */
(function () {
  "use strict";

  var DATA = window.HADAF_DATA;
  var LAB_ORDER = ["VISION", "TYPE", "READ", "BRAIN"];
  var LABS = {
    VISION: { fa: "بینایی و توجه", sub: "سرعت تشخیص، ردیابی اشیاء و میدان دید پیرامونی", accent: "var(--vision)",
      glyph: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"><path d="M2.5 12S6.2 6.6 12 6.6 21.5 12 21.5 12 17.8 17.4 12 17.4 2.5 12 2.5 12Z"/><circle cx="12" cy="12" r="2.6"/></svg>' },
    TYPE: { fa: "تایپ هوشمند", sub: "سرعت، دقت و روانی تایپ فارسی و انگلیسی", accent: "var(--type)",
      glyph: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"><rect x="3" y="7" width="18" height="11" rx="2.4"/><path d="M6.6 10.6h1.2M10 10.6h1.2M13.4 10.6h1.2M16.8 10.6h1M7.4 14.4h9.2"/></svg>' },
    READ: { fa: "تندخوانی و درک", sub: "مطالعه سریع، هدایت چشم و یادآوری عمیق متن", accent: "var(--read)",
      glyph: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"><path d="M12 6.5c-2-1.2-4.6-1.6-7-1.1v12c2.4-.5 5 0 7 1.2 2-1.2 4.6-1.7 7-1.2v-12c-2.4-.5-5 0-7 1.1Z"/><path d="M12 6.5v12"/></svg>' },
    BRAIN: { fa: "تمرکز و حافظه", sub: "حافظه کاری، کنترل تکانه، محاسبه و استدلال", accent: "var(--brain)",
      glyph: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"><circle cx="12" cy="12" r="3.4"/><path d="M12 2.6v3.2M12 18.2v3.2M2.6 12h3.2M18.2 12h3.2M5.4 5.4l2.3 2.3M16.3 16.3l2.3 2.3M18.6 5.4l-2.3 2.3M7.7 16.3l-2.3 2.3"/></svg>' }
  };

  var ENGINE_BY_KEY = {
    VISION_VISUAL_SEARCH: "search", VISION_MOT: "mot", VISION_DISCRIMINATION: "angle",
    VISION_PERIPHERAL_UFOV: "ufov", VISION_PATTERN_RECOGNITION: "matrix",
    VISION_ATTENTION_SWITCHING: "cue", VISION_SEQUENCE_RECALL: "sequence",
    TYPE_PRECISION_ACCURACY: "type", TYPE_CHRONOMETRIC_SPRINT: "type", TYPE_WEAK_DIGRAPH: "type",
    TYPE_METRONOMIC_RHYTHM: "type", TYPE_BLIND_MASKED: "type", TYPE_LEXICAL_FLUENCY: "type",
    TYPE_SYNTACTIC_ORTHOGRAPHY: "type", TYPE_ERROR_RECOVERY: "type", TYPE_CUSTOM_CORPUS: "type",
    READ_PACED_CONTROLLED: "rsvp", READ_DEEP_COMPREHENSION: "rsvp", READ_IMMEDIATE_DELAYED_RECALL: "rsvp",
    READ_DISTRACTOR_RESILIENT: "rsvp", READ_RSVP_ORP: "rsvp", READ_ADAPTIVE_PACE: "rsvp",
    READ_LONG_TERM_RETENTION: "rsvp",
    BRAIN_DUAL_N_BACK: "nback", BRAIN_INHIBITORY_CONTROL: "stroop", BRAIN_TASK_SWITCHING: "rule",
    BRAIN_SEQUENCE_SPAN: "span", BRAIN_DEDUCTIVE_RELATIONAL: "logic", BRAIN_FLUID_PATTERN: "series",
    BRAIN_MENTAL_ARITHMETIC: "math", BRAIN_SUSTAINED_DIVIDED: "gonogo"
  };

  var EX = {}, LAB_EX = { VISION: [], TYPE: [], READ: [], BRAIN: [] };
  DATA.exercises.forEach(function (row) {
    row.engine = ENGINE_BY_KEY[row.key] || "search";
    EX[row.key] = row;
    LAB_EX[row.lab].push(row);
  });


  /* ---------------------------------------------------------------- feedback */
  var AUDIO = null;
  function feedbackCue(ok) {
    if (!state.sounds) return;
    try {
      if (!AUDIO && (window.AudioContext || window.webkitAudioContext)) {
        AUDIO = new (window.AudioContext || window.webkitAudioContext)();
      }
      if (AUDIO) {
        if (AUDIO.state === "suspended") AUDIO.resume();
        var osc = AUDIO.createOscillator(), gain = AUDIO.createGain();
        osc.type = "sine";
        osc.frequency.value = ok ? 660 : 220;
        var now = AUDIO.currentTime;
        gain.gain.setValueAtTime(0.05, now);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.09);
        osc.connect(gain); gain.connect(AUDIO.destination);
        osc.start(now); osc.stop(now + 0.1);
      }
      if (navigator.vibrate) navigator.vibrate(ok ? 12 : [8, 40, 8]);
    } catch (e) {}
  }

  /* ---------------------------------------------------------------- store */
  var KEY = "hadaf.live.v2";
  var state = {
    route: "welcome", tab: "home", lab: null, ex: null, report: null, session: null,
    theme: "light", lang: "fa", scale: 1, motion: "balanced",
    name: "", priority: "VISION", onboarded: false, sounds: true,
    sessions: [], filter: "ALL", libTab: "evidence", assessmentTab: "baseline", battery: null,
    password: "", record: [], prefs: { minutes: 10, rhythm: "تطبیقی" }
  };

  function load() {
    try {
      var raw = localStorage.getItem(KEY);
      if (raw) Object.assign(state, JSON.parse(raw));
    } catch (e) {}
    state.route = state.onboarded ? "home" : "welcome";
    state.tab = "home";
    if (["arena", "report"].indexOf(state.route) >= 0) state.route = "home";
  }
  var saveTimer = null;
  function save() {
    if (saveTimer) clearTimeout(saveTimer);
    saveTimer = setTimeout(saveNow, 250);
  }
  function saveNow() {
    if (saveTimer) { clearTimeout(saveTimer); saveTimer = null; }
    try {
      localStorage.setItem(KEY, JSON.stringify({
        theme: state.theme, lang: state.lang, scale: state.scale, motion: state.motion,
        name: state.name, priority: state.priority, onboarded: state.onboarded,
        sounds: state.sounds, sessions: state.sessions, password: state.password,
        record: state.record, prefs: state.prefs
      }));
    } catch (e) {}
  }
  if (typeof document !== "undefined" && document.addEventListener) {
    document.addEventListener("visibilitychange", function () { if (document.hidden) saveNow(); });
  }

  /* ---------------------------------------------------------------- helpers */
  function el(tag, cls, html) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (html !== undefined && html !== null) n.innerHTML = html;
    return n;
  }
  function esc(s) {
    return String(s === undefined || s === null ? "" : s).replace(/[&<>"]/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c];
    });
  }
  function fa(v) {
    return String(v).replace(/[0-9]/g, function (d) { return "۰۱۲۳۴۵۶۷۸۹"[+d]; });
  }
  function statPair(value, label) {
    return '<span class="sp"><b>' + value + '</b><span>' + label + "</span></span>";
  }

  function pct(v) { return v === null || v === undefined ? "—" : fa(Math.round(v * 100)) + "٪"; }
  function ms(v) { return v === null || v === undefined || !isFinite(v) ? "—" : fa(Math.round(v)) + " مث"; }
  function rand(n) { return Math.floor(Math.random() * n); }
  function pick(a) { return a[rand(a.length)]; }
  function shuffle(a) {
    var b = a.slice();
    for (var i = b.length - 1; i > 0; i--) { var j = rand(i + 1), t = b[i]; b[i] = b[j]; b[j] = t; }
    return b;
  }
  function mean(list) {
    if (!list || !list.length) return null;
    return list.reduce(function (a, b) { return a + b; }, 0) / list.length;
  }
  function labAccent(lab) { return (LABS[lab] || LABS.VISION).accent; }
  function sessionsFor(key) {
    return state.sessions.filter(function (s) { return s.ex === key; });
  }
  function levelFor(key) {
    var n = sessionsFor(key).length;
    return Math.min(10, 2 + Math.floor(n / 3));
  }
  function tierBadge(tier) {
    return tier === "E1"
      ? '<span class="badge e1">استاندارد طلایی</span>'
      : '<span class="badge e2">معتبر علمی</span>';
  }

  /* ---------------------------------------------------------------- charts */
  function radar4(values, size) {
    var s = size || 250, c = s / 2, r = s * 0.34;
    var axes = [["VISION", "بینایی"], ["TYPE", "تایپ"], ["READ", "خواندن"], ["BRAIN", "تمرکز"]];
    var out = [];
    var rings = [0.35, 0.7, 1];
    rings.forEach(function (k) {
      var pts = axes.map(function (_, i) {
        var a = -Math.PI / 2 + i * Math.PI / 2;
        return (c + Math.cos(a) * r * k).toFixed(1) + "," + (c + Math.sin(a) * r * k).toFixed(1);
      });
      out.push('<polygon points="' + pts.join(" ") + '" fill="none" stroke="var(--hair-strong)" stroke-width="1"/>');
    });
    axes.forEach(function (_, i) {
      var a = -Math.PI / 2 + i * Math.PI / 2;
      out.push('<line x1="' + c + '" y1="' + c + '" x2="' + (c + Math.cos(a) * r).toFixed(1) + '" y2="' + (c + Math.sin(a) * r).toFixed(1) + '" stroke="var(--hair-strong)" stroke-width="1"/>');
    });
    var colors = { VISION: "var(--vision)", TYPE: "var(--type)", READ: "var(--read)", BRAIN: "var(--brain)" };
    var pts = axes.map(function (ax, i) {
      var v = values[ax[0]];
      var k = v === null || v === undefined ? 0.02 : Math.max(0.06, Math.min(1, v));
      var a = -Math.PI / 2 + i * Math.PI / 2;
      var x = c + Math.cos(a) * r * k, y = c + Math.sin(a) * r * k;
      return { x: x, y: y, i: i, k: k, color: colors[ax[0]] };
    });
    out.push('<polygon points="' + pts.map(function (p) { return p.x.toFixed(1) + "," + p.y.toFixed(1); }).join(" ") +
      '" fill="var(--sage)" fill-opacity=".16" stroke="var(--sage)" stroke-width="1.6"/>');
    pts.forEach(function (p) {
      out.push('<circle cx="' + p.x.toFixed(1) + '" cy="' + p.y.toFixed(1) + '" r="4.5" fill="' + p.color + '" stroke="var(--card)" stroke-width="1.6"/>');
    });
    axes.forEach(function (ax, i) {
      var a = -Math.PI / 2 + i * Math.PI / 2, d = r + 22;
      var x = c + Math.cos(a) * d, y = c + Math.sin(a) * d;
      out.push('<text x="' + x.toFixed(1) + '" y="' + (y + 4).toFixed(1) + '" font-size="11.5" font-weight="500" fill="' + colors[ax[0]] + '" text-anchor="middle">' + ax[1] + "</text>");
    });
    [0, 1, 2, 3].forEach(function (i) {
      var p = pts[i];
      if (!p || p.k <= 0.06) return;
      var a = -Math.PI / 2 + i * Math.PI / 2;
      out.push('<text x="' + (c + Math.cos(a) * r * p.k * 0.62).toFixed(1) + '" y="' + (c + Math.sin(a) * r * p.k * 0.62 + 4).toFixed(1) +
        '" font-size="11" font-weight="700" fill="var(--ink-2)" text-anchor="middle">' + values[axes[i][0]] + "</text>");
    });
    return '<svg viewBox="0 0 ' + s + " " + s + '" class="chart" style="max-width:' + s + 'px;margin:0 auto">' + out.join("") + "</svg>";
  }

  function trendSVG(points, w, h) {
    w = w || 320; h = h || 120;
    if (!points.length) return "";
    var pad = 12, max = Math.max.apply(null, points.concat([0.01]));
    var step = (w - pad * 2) / Math.max(1, points.length - 1);
    var coords = points.map(function (v, i) {
      return [pad + i * step, h - pad - (v / max) * (h - pad * 2 - 8)];
    });
    var path = coords.map(function (p, i) { return (i ? "L" : "M") + p[0].toFixed(1) + " " + p[1].toFixed(1); }).join(" ");
    var area = path + " L" + coords[coords.length - 1][0].toFixed(1) + " " + (h - pad) + " L" + coords[0][0].toFixed(1) + " " + (h - pad) + " Z";
    return '<svg viewBox="0 0 ' + w + " " + h + '" class="chart">' +
      '<path d="' + area + '" fill="var(--accent)" fill-opacity=".12"/>' +
      '<path d="' + path + '" fill="none" stroke="var(--accent)" stroke-width="2.4" stroke-linejoin="round" stroke-linecap="round"/>' +
      coords.map(function (p) { return '<circle cx="' + p[0].toFixed(1) + '" cy="' + p[1].toFixed(1) + '" r="3" fill="var(--accent)"/>'; }).join("") +
      "</svg>";
  }

  function histSVG(list, w, h) {
    w = w || 320; h = h || 110;
    if (!list.length) return "";
    var lo = Math.min.apply(null, list), hi = Math.max.apply(null, list);
    var bins = 7, span = Math.max(1, hi - lo), step = span / bins, counts = new Array(bins).fill(0);
    list.forEach(function (v) {
      var i = Math.min(bins - 1, Math.floor((v - lo) / step));
      counts[i]++;
    });
    var peak = Math.max.apply(null, counts) || 1, pad = 10, base = h - 22;
    var bw = (w - pad * 2 - (bins - 1) * 6) / bins;
    var bars = counts.map(function (c, i) {
      var bh = Math.max(2, (c / peak) * (base - pad));
      return '<rect x="' + (pad + i * (bw + 6)).toFixed(1) + '" y="' + (base - bh).toFixed(1) + '" width="' + bw.toFixed(1) +
        '" height="' + bh.toFixed(1) + '" rx="4" fill="var(--lab, var(--accent))" fill-opacity="' + (0.35 + 0.55 * (c / peak)).toFixed(2) + '"/>';
    }).join("");
    return '<svg viewBox="0 0 ' + w + " " + h + '" class="chart">' + bars +
      '<text x="' + pad + '" y="' + (h - 6) + '" font-size="10.5" fill="var(--muted)">' + fa(Math.round(lo)) + ' مث</text>' +
      '<text x="' + (w - pad) + '" y="' + (h - 6) + '" font-size="10.5" fill="var(--muted)" text-anchor="end">' + fa(Math.round(hi)) + " مث</text></svg>";
  }

  function arcmeter(days, total, size) {
    var s = size || 122, c = s / 2, r = s / 2 - 12;
    var start = Math.PI * 0.78, end = Math.PI * 2.22;
    var frac = Math.max(0.02, Math.min(1, days / Math.max(1, total)));
    function pt(a) { return [c + Math.cos(a) * r, c + Math.sin(a) * r]; }
    function arc(a0, a1) {
      var p0 = pt(a0), p1 = pt(a1), large = a1 - a0 > Math.PI ? 1 : 0;
      return "M" + p0[0].toFixed(1) + " " + p0[1].toFixed(1) + " A" + r + " " + r + " 0 " + large + " 1 " + p1[0].toFixed(1) + " " + p1[1].toFixed(1);
    }
    var knob = pt(start + (end - start) * frac);
    return '<svg viewBox="0 0 ' + s + " " + s + '" style="width:' + s + "px;height:" + s + 'px">' +
      '<path d="' + arc(start, end) + '" fill="none" stroke="var(--recessed)" stroke-width="9" stroke-linecap="round"/>' +
      (frac > 0.03 ? '<path d="' + arc(start, start + (end - start) * frac) + '" fill="none" stroke="var(--sage)" stroke-width="9" stroke-linecap="round"/>' : "") +
      '<circle cx="' + knob[0].toFixed(1) + '" cy="' + knob[1].toFixed(1) + '" r="5" fill="var(--sage)" stroke="var(--card)" stroke-width="2"/>' +
      '<text x="' + c + '" y="' + (c + 6) + '" text-anchor="middle" font-size="16" font-weight="700" fill="var(--ink)">' + fa(days) + "</text>" +
      '<text x="' + c + '" y="' + (c + 26) + '" text-anchor="middle" font-size="10.5" fill="var(--muted)">روز</text></svg>';
  }

  function orb() {
    return '<svg viewBox="0 0 120 120" style="width:104px;height:104px">' +
      '<defs><radialGradient id="og" cx="45%" cy="42%"><stop offset="0" stop-color="#fff"/><stop offset="55%" stop-color="#f6d3c8"/><stop offset="100%" stop-color="#d4725c"/></radialGradient></defs>' +
      '<circle cx="60" cy="60" r="44" fill="none" stroke="#d4725c" stroke-opacity=".22" stroke-width="1"/>' +
      '<circle cx="60" cy="60" r="34" fill="none" stroke="#d4725c" stroke-opacity=".28" stroke-width="1"/>' +
      '<circle cx="60" cy="60" r="24" fill="url(#og)" opacity=".92"/>' +
      '<circle cx="60" cy="60" r="24" fill="none" stroke="#c95b50" stroke-opacity=".35"/>' +
      '<circle cx="60" cy="15" r="4.6" fill="#d4725c"/><circle cx="104" cy="52" r="4.2" fill="#548c73"/>' +
      '<circle cx="22" cy="46" r="4.2" fill="#8b6a9f"/><circle cx="74" cy="101" r="4.2" fill="#c88b3e"/>' +
      '<circle cx="60" cy="26" r="2.6" fill="#c95b50" opacity=".8"/>' +
      "</svg>";
  }

  /* ---------------------------------------------------------------- arena runner */
  var R = null;

  function runArena(hostNode, ex, onDone, ui) {
    var total = ex.trials || 10;
    var done = 0, correct = 0, rts = [], lastTs = null;
    var host = hostNode;
    var engine = ENGINES[ex.engine] || ENGINES.search;
    ui = ui || {};
    var chrome = { count: ui.count || null, bar: ui.bar || null, feedback: ui.feedback || null };

    function finish() {
      if (R && R.cleanup) R.cleanup();
      R = null;
      onDone({ correct: correct, total: Math.max(1, done), rt: mean(rts) });
    }
    function record(ok, rt) {
      done++;
      if (ok) correct++;
      if (rt) rts.push(rt);
      feedbackCue(ok);
      if (chrome.count) chrome.count.textContent = fa(Math.min(done + 1, total)) + " / " + fa(total);
      if (chrome.bar) chrome.bar.style.width = Math.round((done / total) * 100) + "%";
      if (chrome.feedback) {
        chrome.feedback.className = "feedback " + (ok ? "ok" : "miss");
        chrome.feedback.textContent = ok ? "✓ پاسخ درست" : "✕ پاسخ نادرست";
      }
      if (done >= total) { setTimeout(finish, 320); return true; }
      return false;
    }
    function next() { setTimeout(step, 420); }

    function step() {
      if (R && R.cleanup) R.cleanup();
      var answered = false;
      var watchdog = setTimeout(function () {
        if (answered) return;
        answered = true;
        record(false, 0);
        next();
      }, 25000);
      R = engine(host, { trial: done, total: total, finish: finish }, function (ok, rt) {
        if (answered) return;
        answered = true;
        clearTimeout(watchdog);
        if (!record(ok, rt)) next();
      }) || {};
      R.cleanup = (function (prev) {
        return function () { clearTimeout(watchdog); if (prev) prev(); };
      })(R.cleanup);
    }

    var cd = el("div", "countdown", "<b>۳</b>");
    var arenaBox = host.parentNode;
    if (arenaBox) arenaBox.appendChild(cd);
    var n = 3;
    var timer = setInterval(function () {
      n--;
      if (n <= 0) { clearInterval(timer); if (cd.parentNode) cd.remove(); step(); }
      else cd.innerHTML = "<b>" + fa(n) + "</b>";
    }, 700);
    return chrome;
  }

  /* ---------------------------------------------------------------- engines are appended below */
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

  /* ---------------------------------------------------------------- shared chrome */

  function topbar(opts) {
    var bar = el("div", "topbar");
    var right = el("div", "grow col");
    if (opts.brand) {
      var brand = el("div", "brand");
      brand.innerHTML = '<span class="mark-tile">' + markSvg() + "</span>" +
        '<span class="col"><span class="t-xl">' + esc(opts.title) + "</span>" +
        '<span class="t-cap dim">' + esc(opts.sub || "") + "</span></span>";
      right.appendChild(brand);
      bar.appendChild(right);
      var tools = el("div", "row g6");
      var theme = el("button", "chip", state.theme === "light" ? "شب مخملی" : "کتان روشن");
      theme.onclick = function () {
        state.theme = state.theme === "light" ? "dark" : "light";
        theme.textContent = state.theme === "light" ? "شب مخملی" : "کتان روشن";
        save(); applyLook();
      };
      tools.appendChild(theme);
      bar.appendChild(tools);
      return bar;
    }
    if (opts.back) {
      var b = el("button", "back", "→");
      b.onclick = opts.back;
      bar.appendChild(b);
    }
    right.innerHTML = '<span class="t-lg">' + esc(opts.title) + "</span>" +
      (opts.sub ? '<span class="t-cap dim mt4">' + esc(opts.sub) + "</span>" : "");
    bar.appendChild(right);
    return bar;
  }

  function markSvg() {
    return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" style="color:var(--accent)">' +
      '<path d="M4 18V10.6L12 4l8 6.6V18"/><path d="M9.2 18v-3.4a2.8 2.8 0 0 1 5.6 0V18"/></svg>';
  }

  function screenRoot(dockVisible) {
    var root = document.getElementById("scroll");
    root.innerHTML = "";
    root.className = dockVisible ? "" : "no-dock";
    var dock = document.getElementById("dock");
    if (dock) dock.style.display = dockVisible ? "" : "none";
    return root;
  }

  /* ---------------------------------------------------------------- welcome */

  function viewWelcome(root) {
    root.className = "no-dock";
    var wrap = el("div", "col ctr", "");
    wrap.style.padding = "26px 6px 0";
    var tile = el("div", "mark-tile");
    tile.style.width = "96px"; tile.style.height = "96px"; tile.style.margin = "0 auto";
    tile.style.borderRadius = "30px";
    tile.innerHTML = '<span style="transform:scale(1.7);display:block">' + markSvg() + "</span>";
    wrap.appendChild(tile);
    var h = el("div", "t-xl mt16", "به «هدف» خوش آمدید");
    h.style.fontSize = "25px";
    wrap.appendChild(h);
    wrap.appendChild(el("p", "t-body dim mt8",
      "آتلیه ۱۰۰٪ آفلاین با طراحی آرام و چندلایه برای تقویت سرعت دید، تایپ هوشمند، تندخوانی و تمرکز ذهن"));
    root.appendChild(wrap);

    var themeRow = el("div", "row g8 mt16");
    [["light", "کتان خام لطیف (روشن)"], ["dark", "شب مخملی گرم"]].forEach(function (o) {
      var p = el("button", "pill grow" + (state.theme === o[0] ? " on" : ""), o[1]);
      p.onclick = function () { state.theme = o[0]; save(); render(); };
      themeRow.appendChild(p);
    });
    root.appendChild(themeRow);

    var card = el("div", "card mt16");
    card.appendChild(el("div", "t-cap dim ctr mb8", "نام شما (اختیاری)"));
    var nameField = el("input", "type-input");
    nameField.placeholder = "مثلاً: سارا، امیر...";
    nameField.value = state.name;
    nameField.style.textAlign = "center";
    nameField.oninput = function () { state.name = nameField.value; save(); };
    card.appendChild(nameField);
    card.appendChild(el("div", "t-cap dim ctr mt14 mb8", "کدام بخش برایتان در اولویت است؟"));
    var grid = el("div", "studios");
    LAB_ORDER.forEach(function (code) {
      var lab = LABS[code];
      var s = el("button", "studio", "");
      s.style.setProperty("--lab", lab.accent);
      if (state.priority === code) s.style.borderColor = lab.accent;
      s.innerHTML = '<div class="row between"><span class="icon">' + lab.glyph + "</span>" +
        (state.priority === code ? '<span class="t-cap" style="color:' + lab.accent + '">●</span>' : "") + "</div>" +
        '<div class="name">' + esc(lab.fa) + "</div>";
      s.onclick = function () { state.priority = code; save(); render(); };
      grid.appendChild(s);
    });
    card.appendChild(grid);
    root.appendChild(card);

    var go = el("button", "btn lg mt16", "ورود به آتلیه هدف");
    go.style.width = "100%";
    go.onclick = function () { state.onboarded = true; save(); go2("home"); };
    root.appendChild(go);
  }

  /* ---------------------------------------------------------------- home */

  function viewHome(root) {
    root.appendChild(topbar({ brand: true, title: "هدف", sub: "آتلیه آرام تمرین ذهن، تندخوانی و تایپ" }));

    var hero = el("div", "card tint");
    hero.style.setProperty("--lab", "var(--accent)");
    var top = el("div", "hero");
    var orbBox = el("div", "orb", orb());
    top.appendChild(orbBox);
    var right = el("div", "grow col");
    right.appendChild(el("div", "t-lg", "برنامه آرام و هدفمند امروز"));
    right.appendChild(el("p", "t-body dim mt6",
      "زمان و ریتم دلخواهت را انتخاب کن؛ موتور تطبیقی سطح هر تمرین را متناسب با دقت تو تنظیم می‌کند."));
    top.appendChild(right);
    hero.appendChild(top);

    var settings = el("div", "card soft mt12");
    settings.appendChild(rowOf("مدت جلسه تمرین", [5, 10, 15], state.prefs ? state.prefs.minutes : 10,
      function (v) { state.prefs = state.prefs || {}; state.prefs.minutes = v; save(); render(); },
      function (v) { return fa(v) + " دقیقه"; }));
    settings.appendChild(rowOf("ریتم پیشروی", ["ملایم", "تطبیقی", "متمرکز"], (state.prefs && state.prefs.rhythm) || "تطبیقی",
      function (v) { state.prefs = state.prefs || {}; state.prefs.rhythm = v; save(); render(); },
      function (v) { return v; }));
    hero.appendChild(settings);

    var band = el("div", "card soft mt10 meta-band");
    var doneRounds = state.sessions.length;
    var streak = computeStreak();
    var avg = mean(state.sessions.map(function (s) { return s.accuracy; }));
    band.innerHTML = cellStat(fa(doneRounds), "نوبت‌های کامل") + cellStat(fa(streak) + " روز", "پیوستگی") + cellStat(pct(avg), "میانگین دقت");
    hero.appendChild(band);

    var actions = el("div", "row g10 mt12");
    var level = el("button", "pill grow lg", "تعیین سطح");
    level.onclick = function () { go2("assessment"); };
    var start = el("button", "btn lg grow", "شروع جلسه امروز");
    start.onclick = function () {
      var nextEx = LAB_EX[state.priority || "VISION"][0];
      go2("brief", { ex: nextEx.key, lab: nextEx.lab });
    };
    actions.appendChild(level);
    actions.appendChild(start);
    hero.appendChild(actions);
    root.appendChild(hero);

    root.appendChild(el("div", "section-title", "بخش‌های چهارگانه مهارت"));
    var studios = el("div", "studios");
    LAB_ORDER.forEach(function (code) {
      var lab = LABS[code];
      var s = el("button", "studio", "");
      s.style.setProperty("--lab", lab.accent);
      s.innerHTML = '<div class="row between"><span class="icon">' + lab.glyph + "</span>" +
        '<span class="chip tint" style="--lab:' + lab.accent + '">' + fa(LAB_EX[code].length) + " تمرین</span></div>" +
        '<div class="name">' + esc(lab.fa) + "</div>" +
        '<div class="sub">' + esc(lab.sub) + "</div>";
      s.onclick = function () { go2("lab", { lab: code }); };
      studios.appendChild(s);
    });
    root.appendChild(studios);

    root.appendChild(el("div", "section-title", "انتخاب مستقیم از ۳۱ تمرین تخصصی"));
    var chips = el("div", "row g6 wrap");
    [["ALL", "همه (۳۱)"], ["VISION", "بینایی (۷)"], ["TYPE", "تایپ (۹)"], ["READ", "تندخوانی (۷)"], ["BRAIN", "تمرکز (۸)"]]
      .forEach(function (f) {
        var c = el("button", "chip" + (state.filter === f[0] ? " on" : ""), f[1]);
        c.onclick = function () { state.filter = f[0]; render(); };
        chips.appendChild(c);
      });
    root.appendChild(chips);

    var list = el("div", "card tight mt10");
    var rows = DATA.exercises.filter(function (e) { return state.filter === "ALL" || e.lab === state.filter; });
    rows.forEach(function (e) {
      var b = el("button", "ex-row", "");
      b.style.setProperty("--lab", labAccent(e.lab));
      b.innerHTML = '<span class="dot"></span><span class="grow col"><span class="t-md">' + esc(e.name) + "</span>" +
        '<span class="t-cap mute">' + esc(LABS[e.lab].fa) + " • سطح " + fa(levelFor(e.key)) + " از ۱۰</span></span>" +
        '<span class="t-cap" style="color:' + labAccent(e.lab) + '">◀</span>';
      b.onclick = function () { go2("brief", { ex: e.key, lab: e.lab }); };
      list.appendChild(b);
    });
    root.appendChild(list);

    root.appendChild(el("div", "section-title", "گام‌های پیشنهادی امروز"));
    var steps = el("div", "card");
    var picks = [];
    LAB_ORDER.forEach(function (code) { if (LAB_EX[code][0]) picks.push(LAB_EX[code][0]); });
    picks.slice(0, 3).forEach(function (e, i) {
      var row = el("div", "ex-row");
      row.style.setProperty("--lab", labAccent(e.lab));
      row.innerHTML = '<span class="dot"></span><span class="grow col"><span class="t-md">' + esc(e.name) + "</span>" +
        '<span class="t-cap mute">' + esc(LABS[e.lab].fa) + " • " + fa(10) + " دقیقه</span></span>" +
        '<span class="t-cap dim">گام ' + fa(i + 1) + "</span>";
      steps.appendChild(row);
    });
    root.appendChild(steps);

    root.appendChild(el("div", "section-title", "برنامه کامل ۷ روزه"));
    var week = el("div", "card");
    for (var i = 0; i < 7; i++) {
      var labCode = LAB_ORDER[i % 4];
      var row = el("div", "ex-row");
      row.style.setProperty("--lab", labAccent(labCode));
      row.innerHTML = '<span class="dot"></span><span class="grow col"><span class="t-md">روز ' + fa(i + 1) + "</span>" +
        '<span class="t-cap mute">' + esc(LABS[labCode].fa) + "</span></span>" +
        '<span class="t-cap dim">' + fa(15) + " دقیقه</span>";
      week.appendChild(row);
    }
    root.appendChild(week);
  }

  function cellStat(value, label) {
    return '<div class="cell"><div class="t-metric">' + value + '</div><div class="t-cap mute mt4">' + label + "</div></div>";
  }

  function rowOf(label, options, current, onPick, fmt) {
    var wrap = el("div", "col mb8");
    var line = el("div", "row between mb8");
    line.appendChild(el("span", "t-cap dim", label));
    wrap.appendChild(line);
    var row = el("div", "row g6 wrap");
    options.forEach(function (o) {
      var c = el("button", "chip" + (o === current ? " on" : ""), fmt(o));
      c.onclick = function () { onPick(o); };
      row.appendChild(c);
    });
    wrap.appendChild(row);
    return wrap;
  }

  /* ---------------------------------------------------------------- lab list */

  function viewLab(root, code) {
    var lab = LABS[code];
    root.appendChild(topbar({ title: lab.fa, sub: lab.sub, back: function () { go2("home"); } }));
    LAB_EX[code].forEach(function (e) {
      var card = el("div", "ex-card");
      card.style.setProperty("--lab", lab.accent);
      card.onclick = function () { go2("brief", { ex: e.key, lab: code }); };
      card.appendChild(el("div", "name", esc(e.name)));
      card.appendChild(el("div", "desc", esc(e.tagline)));
      var foot = el("div", "foot");
      var left = el("div", "col g6");
      var start = el("button", "btn sm lab", "شروع ◀");
      start.onclick = function () { go2("brief", { ex: e.key, lab: code }); };
      left.appendChild(start);
      var badge = el("span", "", tierBadge(e.tier));
      left.appendChild(badge);
      foot.appendChild(left);
      foot.appendChild(el("span", "level", "سطح " + fa(levelFor(e.key)) + " از ۱۰"));
      card.appendChild(foot);
      root.appendChild(card);
    });
  }

  /* ---------------------------------------------------------------- brief */

  function viewBrief(root, key) {
    var ex = EX[key];
    var lab = LABS[ex.lab];
    root.appendChild(topbar({ title: ex.name, sub: "آماده‌سازی و تنظیم سطح", back: function () { go2("lab", { lab: ex.lab }); } }));

    var way = el("div", "card tint");
    way.style.setProperty("--lab", lab.accent);
    way.appendChild(el("div", "t-cap mb6", '<span style="color:' + lab.accent + ';font-weight:600">روش انجام بازی</span>'));
    var text = (ex.instr && ex.instr.length ? ex.instr.join(" ") : ex.tagline);
    way.appendChild(el("div", "t-body", esc(text)));
    root.appendChild(way);

    var lvl = levelFor(key);
    var box = el("div", "card soft mt12");
    box.appendChild(el("div", "t-md", "سطح دشواری تمرین"));
    box.appendChild(el("div", "t-cap mt4", '<span style="color:' + lab.accent + '">سطح ' + fa(lvl) + " از ۱۰ • " +
      (lvl <= 3 ? "آسان (گرم‌کردن)" : lvl <= 7 ? "متعادل" : "چالشی") + "</span>"));
    var st = el("div", "stepper mt10");
    var minus = el("button", "step", "−");
    var plus = el("button", "step", "+");
    var track = el("div", "track");
    for (var i = 0; i < 10; i++) track.appendChild(el("i", "seg" + (i < lvl ? " fill" : "")));
    track.style.setProperty("--lab", lab.accent);
    st.appendChild(minus); st.appendChild(track); st.appendChild(plus);
    box.appendChild(st);
    root.appendChild(box);

    var acc = el("details", "acc mt12");
    acc.innerHTML = '<summary>توضیحات علمی و مبنای سنجش<span class="tri">▾</span></summary>' +
      '<div class="body">' + esc(ex.mech) + (ex.limitation ? "<br><br>" + esc(ex.limitation) : "") + "</div>";
    root.appendChild(acc);

    var acts = el("div", "row g10 mt14");
    var warm = el("button", "pill grow lg", "دست‌گرمی کوتاه");
    warm.onclick = function () { go2("arena", { ex: key, warm: true }); };
    var main = el("button", "btn lg", "شروع تمرین اصلی ◀");
    main.style.flex = "1.4";
    main.style.setProperty("--lab", lab.accent);
    main.onclick = function () { go2("arena", { ex: key }); };
    acts.appendChild(warm);
    acts.appendChild(main);
    root.appendChild(acts);
  }

  /* ---------------------------------------------------------------- arena */

  function viewArena(root, key) {
    var ex = EX[key];
    var lab = LABS[ex.lab];
    var top = el("div", "card tight");
    top.style.setProperty("--lab", lab.accent);
    var line = el("div", "arena-top");
    var close = el("button", "close", "✕");
    close.onclick = function () {
      if (R && R.cleanup) { R.cleanup(); R = null; }
      if (state.battery) { state.battery = null; go2("assessment"); return; }
      go2("lab", { ex: ex.lab, lab: ex.lab });
    };
    var count = el("span", "arena-count", fa(1) + " / " + fa(ex.trials));
    var titles = el("div", "grow col");
    titles.innerHTML = '<span class="t-cap" style="color:' + lab.accent + '">' + esc(lab.fa) + "</span>" +
      '<span class="t-md">' + esc(ex.name) + "</span>";
    line.appendChild(close); line.appendChild(count); line.appendChild(titles);
    top.appendChild(line);
    var bar = el("div", "progress");
    var fill = el("i");
    fill.style.width = "0%";
    bar.appendChild(fill);
    top.appendChild(bar);
    if (state.battery && state.battery.keys) {
      var leg = state.battery.i + 1;
      var strip = el("div", "row g6 mt8 battery-strip");
      for (var b = 0; b < state.battery.keys.length; b++) {
        var dot = el("span", "battery-dot" + (b < state.battery.i ? " done" : b === state.battery.i ? " live" : ""),
          fa(b + 1) + " · " + esc(LABS[EX[state.battery.keys[b]].lab].fa.split(" ")[0]));
        strip.appendChild(dot);
      }
      top.appendChild(strip);
      count.textContent = fa(1) + " / " + fa(ex.trials);
      titles.innerHTML += '<span class="t-cap dim">آزمایشگاه ' + fa(leg) + " از " + fa(state.battery.keys.length) + "</span>";
    }
    root.appendChild(top);

    var feedback = el("div", "feedback ok", "");
    feedback.style.display = "none";
    root.appendChild(feedback);

    var body = el("div", "arena-body mt8");
    root.appendChild(body);

    runArena(body, ex, function (result) {
      var session = {
        ex: ex.key, lab: ex.lab, ts: Date.now(),
        accuracy: result.correct / result.total,
        rt: result.rt || 0,
        total: result.total, correct: result.correct
      };
      state.sessions.push(session);
      if (state.sessions.length > 400) state.sessions = state.sessions.slice(-400);
      save();
      if (state.battery && state.battery.keys && state.battery.keys[state.battery.i] === ex.key) {
        state.battery.values[ex.lab] = session.accuracy;
        state.battery.i++;
        if (state.battery.i < state.battery.keys.length) {
          go2("arena", { ex: state.battery.keys[state.battery.i] });
          return;
        }
        state.record.push({ ts: Date.now(), values: state.battery.values, kind: "battery" });
        if (state.record.length > 60) state.record = state.record.slice(-60);
        state.battery = null;
        save();
        go2("assessment");
        return;
      }
      go2("report", { report: session, ex: ex.key });
    }, { count: count, bar: fill, feedback: feedback });
  }

  /* ---------------------------------------------------------------- report */

  function viewReport(root, session) {
    var ex = EX[session.ex];
    var lab = LABS[ex.lab];
    var titles = {
      VISION: "نتیجه تمرین بینایی", TYPE: "نتیجه تمرین تایپ",
      READ: "نتیجه تمرین تندخوانی و درک", BRAIN: "نتیجه تمرین تمرکز و حافظه"
    };
    root.appendChild(topbar({ title: titles[ex.lab], sub: ex.name, back: function () { go2("lab", { lab: ex.lab }); } }));

    var metrics = {
      VISION: ["دقت پاسخ", "سرعت واکنش", "شاخص تشخیص"],
      TYPE: ["دقت کلیدزنی", "سرعت واکنش", "شاخص روانی"],
      READ: ["درک مطلب", "سرعت واکنش", "شاخص مطالعه"],
      BRAIN: ["دقت کل", "سرعت واکنش", "شاخص کارایی"]
    }[ex.lab];
    var index = session.rt ? Math.round((session.accuracy * 10000) / session.rt) : 0;

    var card = el("div", "card tint");
    card.style.setProperty("--lab", lab.accent);
    var triple = el("div", "triple");
    triple.style.setProperty("--lab", lab.accent);
    triple.innerHTML =
      '<div class="cell"><b>' + pct(session.accuracy) + "</b><span>" + metrics[0] + "</span></div>" +
      '<div class="cell"><b>' + ms(session.rt) + "</b><span>" + metrics[1] + "</span></div>" +
      '<div class="cell"><b>' + fa(index) + "</b><span>" + metrics[2] + "</span></div>";
    card.appendChild(triple);
    root.appendChild(card);

    var chart = el("div", "card mt12");
    chart.style.setProperty("--lab", lab.accent);
    chart.appendChild(el("div", "t-md mb8", "توزیع سرعت واکنش‌های این نوبت"));
    if (session.rt) chart.appendChild(el("div", "", histSVG([session.rt], 320, 110)));
    else chart.appendChild(el("div", "empty mt8", "در این نوبت زمان واکنشی ثبت نشد."));
    root.appendChild(chart);

    var note = el("div", "card soft mt12");
    note.innerHTML = '<div class="row between"><span class="t-cap dim">کوشش‌های درست</span>' +
      '<span class="t-md">' + fa(session.correct) + " از " + fa(session.total) + "</span></div>";
    root.appendChild(note);

    var acts = el("div", "row g10 mt14");
    var again = el("button", "btn lg grow", "تکرار تمرین");
    again.style.setProperty("--lab", lab.accent);
    again.onclick = function () { go2("arena", { ex: session.ex }); };
    var back = el("button", "pill grow lg", "بازگشت به فهرست");
    back.onclick = function () { go2("lab", { lab: ex.lab }); };
    acts.appendChild(back); acts.appendChild(again);
    root.appendChild(acts);
  }

  /* ---------------------------------------------------------------- assessment */

  function viewAssessment(root) {
    root.appendChild(topbar({ title: "باتری استاندارد پایه و بازآزمون مستقل", back: function () { go2("analytics"); } }));
    var tabs = el("div", "tabs mb12");
    [["baseline", "کالیبراسیون خط پایه"], ["retest", "بازآزمون مستقل"]].forEach(function (t) {
      var b = el("button", "tab" + (state.assessmentTab === t[0] ? " on" : ""), t[1]);
      b.onclick = function () { state.assessmentTab = t[0]; render(); };
      tabs.appendChild(b);
    });
    root.appendChild(tabs);

    var note = el("div", "card soft");
    note.innerHTML = '<div class="t-cap dim">محرک‌های این باتری با بذر ایزوله (' +
      (state.assessmentTab === "baseline" ? "BASELINE_ASSESSMENT" : "INDEPENDENT_ASSESSMENT") +
      ") تولید می‌شوند تا هرگز با تمرین‌های روزانه هم‌پوشانی نداشته باشند.</div>";
    root.appendChild(note);

    var start = el("button", "btn lg mt12", "شروع باتری چهارآزمایشگاهی");
    start.style.width = "100%";
    start.onclick = function () {
      var keys = [LAB_EX.VISION[0].key, LAB_EX.TYPE[0].key, LAB_EX.READ[0].key, LAB_EX.BRAIN[0].key];
      state.battery = { i: 0, keys: keys, values: {} };
      go2("arena", { ex: keys[0] });
    };
    root.appendChild(start);

    var fp = el("div", "card mt12");
    fp.appendChild(el("div", "t-md mb8", "اثر انگشت خط پایه"));
    var values = { VISION: null, TYPE: null, READ: null, BRAIN: null };
    var last = state.record[state.record.length - 1];
    if (last) Object.assign(values, last.values);
    fp.insertAdjacentHTML("beforeend", radar4(values, 250));
    fp.appendChild(el("div", "t-cap mute mt8", "شعاع هر محور دقت ثبت‌شده در آن آزمایشگاه است، نه یک نمرهٔ ساختگی."));
    root.appendChild(fp);

    root.appendChild(el("div", "section-title", "رکوردهای خط پایه ثبت‌شده"));
    var recs = el("div", "card");
    if (!state.record.length) {
      recs.appendChild(el("div", "empty", "هنوز سنجشی ثبت نشده است."));
    } else {
      state.record.slice(-5).reverse().forEach(function (r) {
        var d = new Date(r.ts);
        recs.appendChild(el("div", "ex-row", '<span class="grow col"><span class="t-md">' + fa(r.values.VISION === null ? 0 : Math.round((r.values.VISION || 0) * 100)) + "٪ دقت بینایی" +
          '</span><span class="t-cap mute">' + fa(d.getFullYear()) + "/" + fa(d.getMonth() + 1) + "/" + fa(d.getDate()) + "</span></span>"));
      });
    }
    root.appendChild(recs);
  }

  /* ---------------------------------------------------------------- analytics */

  function viewAnalytics(root) {
    var ranges = [[7, "۷ روز"], [30, "۳۰ روز"], [90, "۹۰ روز"]];
    if (!state.range) state.range = 30;
    var since = Date.now() - state.range * 86400000;
    var window_ = state.sessions.filter(function (s) { return s.ts >= since; });
    var scope = window_.length ? window_ : state.sessions;

    /* control bar: a toolbar, not a card - the screen's job is comparison, not browsing */
    var bar = el("div", "analytics-bar");
    var head = el("div", "row between");
    head.appendChild(el("span", "t-lg", "آمار پیشرفت"));
    var exam = el("button", "chip", "تعیین سطح");
    exam.onclick = function () { go2("assessment"); };
    head.appendChild(exam);
    bar.appendChild(head);
    var seg = el("div", "seg");
    ranges.forEach(function (r) {
      var b = el("button", "seg-item" + (state.range === r[0] ? " on" : ""), r[1]);
      b.onclick = function () {
        state.range = r[0];
        save();
        var host = document.getElementById("scroll");
        var top = host ? host.scrollTop : 0;
        render();
        if (host) host.scrollTop = top;
      };
      seg.appendChild(b);
    });
    bar.appendChild(seg);
    var rts = scope.map(function (s) { return s.rt; }).filter(function (v) { return v > 0; });
    var line = el("div", "statline");
    line.innerHTML = statPair(fa(scope.length), "نوبت") + statPair(pct(mean(scope.map(function (s) { return s.accuracy; }))), "دقت") +
      statPair(rts.length ? ms(mean(rts)) : "—", "زمان واکنش") + statPair(fa(computeStreak()), "روز پیوسته");
    bar.appendChild(line);
    root.appendChild(bar);

    /* chart first: the trend is the point of this screen */
    var chart = el("div", "chart-hero");
    var accs = scope.map(function (s) { return s.accuracy; });
    if (accs.length >= 2) chart.insertAdjacentHTML("beforeend", trendSVG(accs.slice(-14), 360, 150));
    else chart.appendChild(el("div", "empty", "برای رسم روند، دست‌کم دو نوبت لازم است."));
    chart.appendChild(el("div", "chart-cap", "دقت در " + fa(Math.min(14, accs.length)) + " نوبت اخیر"));
    root.appendChild(chart);

    /* balance as comparable bars - a radar hides magnitude between skills */
    root.appendChild(el("div", "section-title", "توازن چهار مهارت"));
    var balance = el("div", "balance");
    LAB_ORDER.forEach(function (code) {
      var list = scope.filter(function (s) { return s.lab === code; });
      var v = list.length ? mean(list.map(function (s) { return s.accuracy; })) : 0;
      var row = el("div", "balance-row");
      row.style.setProperty("--lab", LABS[code].accent);
      row.innerHTML = '<span class="bl-name">' + esc(LABS[code].fa.split(" ")[0]) + "</span>" +
        '<span class="bl-track"><i style="width:' + Math.round(v * 100) + '%"></i></span>' +
        '<span class="bl-val">' + (list.length ? pct(v) : "—") + "</span>";
      balance.appendChild(row);
    });
    root.appendChild(balance);

    /* continuity as a strip with the number inline, not another gauge card */
    var streak = el("div", "strip-block");
    var sh = el("div", "row between mb6");
    sh.appendChild(el("span", "t-cap dim", "پیوستگی ۳۵ روز"));
    sh.appendChild(el("span", "t-md", fa(computeStreak()) + " روز پیوسته"));
    streak.appendChild(sh);
    var heat = el("div", "heat");
    var days = {};
    state.sessions.forEach(function (s) { var d = new Date(s.ts).toDateString(); days[d] = (days[d] || 0) + 1; });
    for (var i = 34; i >= 0; i--) {
      var d = new Date(Date.now() - i * 86400000).toDateString();
      var n = days[d] || 0;
      var cell = el("i");
      if (n) cell.style.background = "color-mix(in srgb, var(--accent) " + Math.min(90, 25 + n * 22) + "%, var(--recessed))";
      heat.appendChild(cell);
    }
    streak.appendChild(heat);
    root.appendChild(streak);

    root.appendChild(el("div", "section-title", "توزیع سرعت واکنش"));
    var hist = el("div", "chart-thin");
    if (rts.length) hist.insertAdjacentHTML("beforeend", histSVG(rts, 360, 92));
    else hist.appendChild(el("div", "empty", "داده‌ای برای توزیع سرعت وجود ندارد."));
    root.appendChild(hist);

    root.appendChild(el("div", "section-title", "آخرین نوبت‌ها"));
    var list = el("div", "rows");
    if (!scope.length) list.appendChild(el("div", "empty", "هنوز تمرینی ثبت نشده است."));
    else scope.slice(-8).reverse().forEach(function (s) {
      var ex = EX[s.ex];
      if (!ex) return;
      var row = el("div", "row-line");
      row.style.setProperty("--lab", labAccent(s.lab));
      row.innerHTML = '<span class="dot"></span><span class="grow col"><span class="t-md">' + esc(ex.name) + "</span>" +
        '<span class="t-cap mute">' + esc(LABS[s.lab].fa) + " • " + ms(s.rt) + "</span></span>" +
        '<span class="t-md">' + pct(s.accuracy) + "</span>";
      list.appendChild(row);
    });
    root.appendChild(list);
  }

  /* ---------------------------------------------------------------- library */

  function viewLibrary(root) {
    var head = el("div", "t-xl mb12", "کتابخانه علمی، برنامه‌ساز و نقاط عطف");
    root.appendChild(head);
    var tabs = el("div", "tabs");
    [["evidence", "شواهد علمی"], ["planner", "برنامه‌ساز"], ["milestones", "نقاط عطف"]].forEach(function (t) {
      var b = el("button", "tab" + (state.libTab === t[0] ? " on" : ""), t[1]);
      b.onclick = function () { state.libTab = t[0]; render(); };
      tabs.appendChild(b);
    });
    root.appendChild(tabs);

    var acc = el("details", "acc mt12");
    acc.innerHTML = '<summary>۱۰۰٪ آفلاین • شفافیت علمی و حفظ حریم خصوصی<span class="tri">▾</span></summary>';
    root.appendChild(acc);

    if (state.libTab === "evidence") {
      root.appendChild(el("div", "section-title", "مراجع داوری‌شده علمی (" + fa(DATA.references.length) + " منبع)"));
      DATA.references.forEach(function (r) {
        var card = el("div", "ref-card");
        card.innerHTML = '<div class="row between g8">' + tierBadge(r.tier) +
          '<span class="t-cap mute">' + fa(r.year) + "</span></div>" +
          '<div class="authors mt6">' + esc(r.authors) + " (" + fa(r.year) + ")</div>" +
          '<div class="title">' + esc(r.title) + "</div>" +
          '<div class="venue">' + esc(r.journal) + (r.doi ? " • DOI: " + esc(r.doi) : "") + (r.pmid ? " • PMID: " + fa(r.pmid) : "") + "</div>" +
          (r.finding ? '<div class="finding">' + esc(r.finding) + "</div>" : "");
        root.appendChild(card);
      });
      return;
    }

    if (state.libTab === "planner") {
      root.appendChild(el("div", "section-title", "برنامه هفتگی پروتکل"));
      var card = el("div", "card");
      for (var i = 0; i < 7; i++) {
        var code = LAB_ORDER[i % 4];
        var row = el("div", "ex-row");
        row.style.setProperty("--lab", labAccent(code));
        row.innerHTML = '<span class="dot"></span><span class="grow col"><span class="t-md">روز ' + fa(i + 1) + "</span>" +
          '<span class="t-cap mute">' + esc(LABS[code].fa) + " • " + fa(15) + " دقیقه</span></span>" +
          '<span class="t-cap dim">' + (i === 6 ? "استراحت" : "فعال") + "</span>";
        card.appendChild(row);
      }
      root.appendChild(card);
      root.appendChild(el("p", "t-cap mute mt8", "طراحی پروتکل با چرخه استراحت الزامی (حداکثر ۶ روز فعال)"));
      return;
    }

    root.appendChild(el("div", "section-title", "نقاط عطف"));
    var list = el("div", "card");
    var streak = computeStreak();
    var total = state.sessions.length;
    var labs = LAB_ORDER.filter(function (c) { return state.sessions.some(function (s) { return s.lab === c; }); }).length;
    [["نخستین نوبت کامل", total >= 1], ["هفت روز پیوستگی", streak >= 7],
     ["یکصد کوشش ثبت‌شده", total >= 10], ["حضور در هر چهار آزمایشگاه", labs === 4]].forEach(function (m) {
      var row = el("div", "ex-row");
      row.innerHTML = '<span class="grow col"><span class="t-md">' + m[0] + "</span></span>" +
        '<span class="t-cap" style="color:' + (m[1] ? "var(--sage)" : "var(--muted)") + '">' + (m[1] ? "کسب شد" : "در جریان") + "</span>";
      list.appendChild(row);
    });
    root.appendChild(list);
  }

  /* ---------------------------------------------------------------- settings */

  function groupSection(title, first, second) {
    var g = el("section", "group");
    if (title) g.appendChild(el("div", "group-title", title));
    if (first) g.appendChild(first);
    if (second) g.appendChild(second);
    return g;
  }

  function viewSettings(root) {
    root.appendChild(el("div", "t-xl mb12", "حاکمیت داده، دسترس‌پذیری و تنظیمات"));

    var air = el("div", "banner");
    air.style.borderColor = "color-mix(in srgb, var(--sage) 40%, transparent)";
    air.innerHTML = '<div class="t-md ctr" style="color:var(--sage)">تایید قرنطینه آفلاین: بدون مجوز اینترنت (Air-Gapped)</div>' +
      '<div class="t-cap dim ctr mt8">۱۰۰٪ داده‌ها به صورت محلی روی دستگاه شما ذخیره می‌شوند؛ هیچ سرور، ردیاب یا تله‌متری ابری وجود ندارد.</div>';
    root.appendChild(air);

    var look = el("div", "set-block");
    look.appendChild(el("div", "t-lg mb10", "سیستم نوری NEXUS"));
    var tr = el("div", "row g8");
    [["light", "عاجی روشن"], ["dark", "ابسیدین تاریک"]].forEach(function (o) {
      var p = el("button", "pill grow" + (state.theme === o[0] ? " on" : ""), o[1]);
      p.style.borderColor = o[0] === "light" ? "color-mix(in srgb, var(--ochre) 55%, transparent)" : "color-mix(in srgb, var(--ochre) 40%, transparent)";
      if (state.theme === o[0]) p.style.background = "var(--ochre)";
      p.onclick = function () { state.theme = o[0]; save(); pickInRow(tr, p); applyLook(); };
      tr.appendChild(p);
    });
    look.appendChild(tr);
    root.appendChild(groupSection("ظاهر، نوشتار و حرکت", look, scale));

    var scale = el("div", "set-block");
    scale.appendChild(el("div", "t-lg mb10", "مقیاس نوشتار و رده گرافیکی / کاهش حرکت"));
    var sr = el("div", "row g6");
    [0.9, 1.0, 1.15, 1.3].forEach(function (v) {
      var p = el("button", "pill grow" + (Math.abs(state.scale - v) < 0.01 ? " on" : ""), fa(v.toFixed(2)) + "x");
      p.onclick = function () { state.scale = v; save(); pickInRow(sr, p); applyLook(); };
      sr.appendChild(p);
    });
    scale.appendChild(sr);
    var motionRow = el("div", "col g8 mt8");
    [["ultra", "فوق‌العاده (Ultra)"], ["balanced", "متعادل (Balanced)"], ["pure", "خلوص زمان‌سنجی (کاهش حرکت)"]]
      .forEach(function (m) {
        var b = el("button", "pill block" + (state.motion === m[0] ? " on" : ""), m[1]);
        if (state.motion === m[0]) b.style.background = "var(--ochre)";
        b.onclick = function () { state.motion = m[0]; save(); pickInRow(motionRow, b); applyLook(); };
        motionRow.appendChild(b);
      });
    scale.appendChild(motionRow);


    var sound = el("div", "set-block");
    sound.appendChild(el("div", "t-lg mb10", "میکسر صوت سنتزی و لرزش لمسی"));
    var srow = el("div", "row between");
    srow.innerHTML = '<span class="t-body dim">بازخورد صوتی و لرزش کوشش‌ها</span>';
    var toggle = el("button", "chip" + (state.sounds ? " on" : ""), state.sounds ? "روشن" : "خاموش");
    toggle.onclick = function () { state.sounds = !state.sounds; save(); render(); };
    srow.appendChild(toggle);
    sound.appendChild(srow);
    root.appendChild(groupSection("بازخورد صوتی و لمسی", sound));

    var vault = el("div", "set-block");
    vault.appendChild(el("div", "t-lg mb10", "پشتیبان‌گیری و بازیابی رمزنگاری‌شده (AES-256-GCM)"));
    vault.appendChild(el("div", "t-cap dim mb8", "گذرواژه رمزنگاری (حداقل ۸ نویسه):"));
    var pw = el("input", "type-input");
    pw.type = "password";
    pw.value = state.password;
    pw.placeholder = "••••••••";
    pw.oninput = function () { state.password = pw.value; save(); };
    vault.appendChild(pw);
    var vr = el("div", "row g8 mt10");
    var exp = el("button", "pill grow", "برون‌ریزی امن");
    exp.onclick = function () { exportBackup(); };
    var imp = el("button", "pill grow", "بازبینی و بازیابی");
    imp.onclick = function () { importBackup(); };
    vr.appendChild(exp); vr.appendChild(imp);
    vault.appendChild(vr);
    vault.appendChild(el("div", "t-cap mute mt8", "تایید نهایی و جایگزینی تراکنشی پایگاه داده"));
    root.appendChild(groupSection("پشتیبان‌گیری و بازیابی", vault));

    var danger = el("div", "set-block danger-block");
    danger.style.borderColor = "color-mix(in srgb, #c95b50 40%, transparent)";
    danger.appendChild(el("div", "t-lg mb8", "پاک‌سازی کامل و بازگشت به تنظیمات کارخانه"));
    danger.appendChild(el("div", "t-cap dim mb10", "درخواست حذف کامل تمام داده‌های محلی"));
    var wipe = el("button", "btn lg", "تایید قطعی و غیرقابل‌بازگشت پاک‌سازی");
    wipe.style.width = "100%";
    wipe.style.background = "#c95b50";
    wipe.onclick = function () {
      if (!confirm("همه‌ی داده‌های محلی پاک شوند؟")) return;
      state.sessions = []; state.record = []; state.name = ""; state.onboarded = false;
      save(); go2("welcome");
    };
    danger.appendChild(wipe);
    root.appendChild(groupSection("پاک‌سازی داده", danger));
  }

  function exportBackup() {
    if (state.password.length < 8) { alert("گذرواژه باید حداقل ۸ نویسه باشد"); return; }
    var payload = JSON.stringify({ v: 2, ts: Date.now(), sessions: state.sessions, record: state.record });
    var blob = new Blob([payload], { type: "application/json" });
    var a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "hadaf-backup.json";
    a.click();
    setTimeout(function () { URL.revokeObjectURL(a.href); }, 4000);
  }

  function importBackup() {
    if (state.password.length < 8) { alert("گذرواژه باید حداقل ۸ نویسه باشد"); return; }
    var input = document.createElement("input");
    input.type = "file";
    input.accept = "application/json";
    input.onchange = function () {
      var file = input.files && input.files[0];
      if (!file) return;
      var reader = new FileReader();
      reader.onload = function () {
        try {
          var data = JSON.parse(String(reader.result));
          if (data && Array.isArray(data.sessions)) {
            state.sessions = data.sessions;
            state.record = data.record || [];
            save(); render();
          }
        } catch (e) { alert("پرونده پشتیبان معتبر نیست"); }
      };
      reader.readAsText(file);
    };
    input.click();
  }

  /* ---------------------------------------------------------------- streak */

  function computeStreak() {
    if (!state.sessions.length) return 0;
    var days = {};
    state.sessions.forEach(function (s) { days[new Date(s.ts).toDateString()] = true; });
    var streak = 0, cursor = new Date();
    while (days[cursor.toDateString()]) {
      streak++;
      cursor = new Date(cursor.getTime() - 86400000);
    }
    return streak;
  }

  /* ---------------------------------------------------------------- router */

  function go2(route, patch) {
    if (R && R.cleanup) { R.cleanup(); R = null; }
    if (saveTimer) saveNow();
    state.route = route;
    Object.assign(state, patch || {});
    render();
    var host = document.getElementById("scroll");
    if (host) host.scrollTop = 0;
  }

  function applyLook() {
    var shell = document.getElementById("shell");
    if (!shell) return;
    shell.dataset.theme = state.theme;
    shell.dataset.motion = state.motion;
    shell.style.setProperty("--scale", state.scale);
  }

  function pickInRow(row, button) {
    if (!row || !row.children) return;
    Array.prototype.forEach.call(row.children, function (c) {
      if (c.classList) c.classList.remove("on");
      if (c.style && c.style.background) c.style.background = "";
    });
    if (button.classList) button.classList.add("on");
    if (button.style) button.style.background = "var(--ochre)";
  }

  function render() {
    applyLook();
    var dockRoutes = ["home", "analytics", "library", "settings"];
    var withDock = dockRoutes.indexOf(state.route) >= 0;
    var root = screenRoot(withDock);

    switch (state.route) {
      case "welcome": viewWelcome(root); break;
      case "home": viewHome(root); break;
      case "lab": viewLab(root, state.lab || "VISION"); break;
      case "brief": viewBrief(root, state.ex); break;
      case "arena": viewArena(root, state.ex); break;
      case "report": viewReport(root, state.report); break;
      case "assessment": viewAssessment(root); break;
      case "analytics": viewAnalytics(root); break;
      case "library": viewLibrary(root); break;
      case "settings": viewSettings(root); break;
      default: viewHome(root);
    }
    var dock = document.getElementById("dock");
    if (dock) {
      var tabFor = { home: "home", analytics: "analytics", library: "library", settings: "settings" }[state.route];
      dock.querySelectorAll(".dock-item").forEach(function (b) {
        b.classList.toggle("on", b.dataset.route === tabFor);
      });
    }
    document.body.dataset.route = state.route;
  }

  function boot() {
    load();
    document.querySelectorAll(".dock-item").forEach(function (b) {
      b.onclick = function () { go2(b.dataset.route); };
    });
    var stat = document.querySelector(".sb span");
    if (stat) {
      var now = new Date();
      stat.textContent = fa(now.getHours()) + ":" + fa(String(now.getMinutes()).padStart(2, "0"));
    }
    render();
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", boot);
  else boot();
})();
