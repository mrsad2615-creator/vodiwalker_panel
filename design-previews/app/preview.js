/* HADAF preview — charts drawn from the same geometry the Compose layer uses.
   No libraries, no network: every mark is generated here, deterministically. */
(function () {
  "use strict";

  var PAL = {
    linen: "#F4EFE6",
    ink2: "#C6BCAC",
    ink3: "#8D8375",
    surface: "#221E1B",
    vision: "#D4725C", visionLit: "#E0826B",
    type: "#548C73", typeLit: "#6DA68C",
    read: "#C88B3E", readLit: "#DBA258",
    brain: "#8B6A9F", brainLit: "#A485B8"
  };

  var ACCENT = {
    vision: PAL.visionLit, type: PAL.typeLit,
    read: PAL.readLit, brain: PAL.brainLit
  };

  /* ---------- numbers ---------- */
  var FA = ["۰", "۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹"];
  function fa(v) {
    return String(v).replace(/[0-9]/g, function (d) { return FA[+d]; });
  }
  function nums(list) {
    return list.split(",").map(function (s) { return parseFloat(s); });
  }
  function labels(list) {
    return (list || "").split(",").filter(function (s) { return s.length; });
  }

  /* ---------- deterministic noise ---------- */
  function rng(seed) {
    var s = seed >>> 0;
    return function () {
      s = (s * 1664525 + 1013904223) >>> 0;
      return s / 4294967296;
    };
  }

  /* ---------- Catmull-Rom -> cubic (mirrors NexusGeometry.smoothPath) ---------- */
  function smoothPath(pts, closeTo) {
    if (pts.length < 2) return "";
    var d = "M" + pts[0][0].toFixed(2) + "," + pts[0][1].toFixed(2);
    for (var i = 0; i < pts.length - 1; i++) {
      var p0 = pts[i - 1] || pts[i];
      var p1 = pts[i];
      var p2 = pts[i + 1];
      var p3 = pts[i + 2] || p2;
      var c1x = p1[0] + (p2[0] - p0[0]) / 6;
      var c1y = p1[1] + (p2[1] - p0[1]) / 6;
      var c2x = p2[0] - (p3[0] - p1[0]) / 6;
      var c2y = p2[1] - (p3[1] - p1[1]) / 6;
      d += "C" + c1x.toFixed(2) + "," + c1y.toFixed(2) + " " +
           c2x.toFixed(2) + "," + c2y.toFixed(2) + " " +
           p2[0].toFixed(2) + "," + p2[1].toFixed(2);
    }
    if (closeTo) {
      d += "L" + closeTo[0].toFixed(2) + "," + closeTo[1].toFixed(2) + "Z";
    }
    return d;
  }

  function scale(vals, w, h, pad) {
    var min = Math.min.apply(null, vals), max = Math.max.apply(null, vals);
    if (max - min < 1e-6) { max = min + 1; }
    var span = max - min;
    return vals.map(function (v, i) {
      return [
        pad + (i / Math.max(1, vals.length - 1)) * (w - pad * 2),
        pad + (1 - (v - min) / span) * (h - pad * 2)
      ];
    });
  }

  /* ---------- 1. sparkline ---------- */
  function spark(el, ds) {
    var vals = nums(ds.values || "0,1");
    var accent = ACCENT[ds.accent] || PAL.readLit;
    var w = 268, h = 54, pad = 8;
    var pts = scale(vals, w, h, pad);
    var area = smoothPath(pts, [pts[pts.length - 1][0], h - 2]) +
               "L" + pts[0][0].toFixed(2) + "," + (h - 2).toFixed(2) + "Z";
    var id = "sp" + Math.random().toString(36).slice(2, 7);
    var last = pts[pts.length - 1];
    el.innerHTML =
      '<svg class="chart" viewBox="0 0 ' + w + ' ' + h + '" role="img">' +
      '<defs><linearGradient id="' + id + '" x1="0" y1="0" x2="0" y2="1">' +
      '<stop offset="0" stop-color="' + accent + '" stop-opacity=".28"/>' +
      '<stop offset="1" stop-color="' + accent + '" stop-opacity="0"/>' +
      "</linearGradient></defs>" +
      '<path d="' + area + '" fill="url(#' + id + ')"/>' +
      '<path d="' + smoothPath(pts) + '" fill="none" stroke="' + accent + '" stroke-width="2" stroke-linecap="round"/>' +
      '<circle cx="' + last[0].toFixed(2) + '" cy="' + last[1].toFixed(2) + '" r="3.2" fill="' + accent + '"/>' +
      '<circle cx="' + last[0].toFixed(2) + '" cy="' + last[1].toFixed(2) + '" r="6.5" fill="' + accent + '" fill-opacity=".22"/>' +
      "</svg>";
  }

  /* ---------- 2. trend ---------- */
  function trend(el, ds) {
    var vals = nums(ds.values);
    var w = 320, h = ds.height ? +ds.height : 120, pad = 16;
    var pts = scale(vals, w, h, pad);
    var id = "tr" + Math.random().toString(36).slice(2, 7);
    var g = "";
    for (var k = 1; k <= 3; k++) {
      var y = pad + (k / 4) * (h - pad * 2);
      g += '<line x1="' + pad + '" y1="' + y.toFixed(1) + '" x2="' + (w - pad) +
           '" y2="' + y.toFixed(1) + '" stroke="' + PAL.linen + '" stroke-opacity=".05"/>';
    }
    // pass bar: mean of the last third, drawn as a dashed reference
    var tail = vals.slice(-4);
    var mean = tail.reduce(function (a, b) { return a + b; }, 0) / tail.length;
    var all = scale([Math.min.apply(null, vals), Math.max.apply(null, vals)], w, h, pad);
    var yMean = pad + (1 - (mean - Math.min.apply(null, vals)) /
      Math.max(1e-6, Math.max.apply(null, vals) - Math.min.apply(null, vals))) * (h - pad * 2);

    var dots = pts.map(function (p, i) {
      var r = i === pts.length - 1 ? 3.4 : 2;
      var op = i === pts.length - 1 ? 1 : 0.45;
      return '<circle cx="' + p[0].toFixed(2) + '" cy="' + p[1].toFixed(2) +
             '" r="' + r + '" fill="' + PAL.linen + '" fill-opacity="' + op + '"/>';
    }).join("");

    var area = smoothPath(pts, [pts[pts.length - 1][0], h - pad / 2]) +
               "L" + pts[0][0].toFixed(2) + "," + (h - pad / 2).toFixed(2) + "Z";

    el.innerHTML =
      '<svg class="chart" viewBox="0 0 ' + w + ' ' + h + '" role="img">' +
      '<defs>' +
      '<linearGradient id="' + id + 'a" x1="0" y1="0" x2="0" y2="1">' +
      '<stop offset="0" stop-color="' + PAL.readLit + '" stop-opacity=".30"/>' +
      '<stop offset="1" stop-color="' + PAL.readLit + '" stop-opacity="0"/>' +
      "</linearGradient>" +
      '<filter id="' + id + 'f" x="-30%" y="-60%" width="160%" height="260%">' +
      '<feGaussianBlur stdDeviation="3.4"/></filter>' +
      "</defs>" +
      g +
      '<line x1="' + pad + '" y1="' + yMean.toFixed(1) + '" x2="' + (w - pad) + '" y2="' + yMean.toFixed(1) +
      '" stroke="' + PAL.linen + '" stroke-opacity=".28" stroke-dasharray="4 5"/>' +
      '<path d="' + area + '" fill="url(#' + id + 'a)"/>' +
      '<path d="' + smoothPath(pts) + '" fill="none" stroke="' + PAL.readLit +
      '" stroke-width="4" stroke-opacity=".35" stroke-linecap="round" filter="url(#' + id + 'f)"/>' +
      '<path d="' + smoothPath(pts) + '" fill="none" stroke="' + PAL.readLit +
      '" stroke-width="1.9" stroke-linecap="round"/>' +
      dots +
      "</svg>";
  }

  /* ---------- 3. histogram ---------- */
  function hist(el, ds) {
    var vals = nums(ds.values);
    var accent = ACCENT[ds.accent] || PAL.readLit;
    var w = 320, h = ds.height ? +ds.height : 118, pad = 14;
    var peak = Math.max.apply(null, vals) || 1;
    var n = vals.length;
    var gap = 2.5;
    var bw = (w - pad * 2 - gap * (n - 1)) / n;
    var bars = "", base = h - pad - 12;
    vals.forEach(function (v, i) {
      var bh = Math.max(1.5, (v / peak) * (base - pad - 8));
      var x = pad + i * (bw + gap);
      var hot = ds.threshold && (i + 1) / n <= parseFloat(ds.threshold);
      var col = hot ? PAL.visionLit : accent;
      var op = hot ? 0.85 : (0.45 + 0.55 * (v / peak));
      bars += '<rect x="' + x.toFixed(2) + '" y="' + (base - bh).toFixed(2) +
              '" width="' + bw.toFixed(2) + '" height="' + bh.toFixed(2) +
              '" rx="' + Math.min(2, bw / 3).toFixed(2) + '" fill="' + col +
              '" fill-opacity="' + op.toFixed(2) + '"/>';
    });
    var marker = "";
    if (ds.threshold) {
      var x = pad + parseFloat(ds.threshold) * (w - pad * 2);
      marker = '<line x1="' + x.toFixed(1) + '" y1="' + (pad - 2) + '" x2="' + x.toFixed(1) +
               '" y2="' + (base + 4) + '" stroke="' + PAL.visionLit + '" stroke-opacity=".65" ' +
               'stroke-width="1.2" stroke-dasharray="3 4"/>' +
               '<text x="' + (x + 5).toFixed(1) + '" y="' + (pad + 6) +
               '" fill="' + PAL.visionLit + '" fill-opacity=".9" font-size="8">۲۰۰ms</text>';
    }
    el.innerHTML =
      '<svg class="chart" viewBox="0 0 ' + w + ' ' + h + '" role="img">' +
      bars +
      '<line x1="' + pad + '" y1="' + base + '" x2="' + (w - pad) + '" y2="' + base +
      '" stroke="' + PAL.linen + '" stroke-opacity=".12"/>' +
      marker +
      "</svg>";
  }

  /* ---------- 4. radar ---------- */
  function radar(el, ds) {
    var vals = nums(ds.values);
    var names = labels(ds.labels);
    var size = ds.size ? +ds.size : 200;
    var c = size / 2;
    var r = size * (ds.big ? 0.31 : 0.33);
    var n = vals.length;
    var start = -Math.PI / 2;

    function pt(i, v) {
      var a = start + (i / n) * Math.PI * 2;
      return [c + Math.cos(a) * r * v, c + Math.sin(a) * r * v];
    }

    var rings = "";
    [0.25, 0.5, 0.75, 1].forEach(function (k) {
      var d = "";
      for (var i = 0; i < n; i++) {
        var p = pt(i, k);
        d += (i ? "L" : "M") + p[0].toFixed(2) + "," + p[1].toFixed(2);
      }
      rings += '<path d="' + d + 'Z" fill="none" stroke="' + PAL.linen +
               '" stroke-opacity="' + (k === 1 ? ".20" : ".09") + '" stroke-width="1"/>';
    });

    var spokes = "";
    for (var i = 0; i < n; i++) {
      var p = pt(i, 1);
      spokes += '<line x1="' + c + '" y1="' + c + '" x2="' + p[0].toFixed(2) + '" y2="' +
                p[1].toFixed(2) + '" stroke="' + PAL.linen + '" stroke-opacity=".10"/>';
    }

    var poly = "";
    vals.forEach(function (v, i) {
      var p = pt(i, v);
      poly += (i ? "L" : "M") + p[0].toFixed(2) + "," + p[1].toFixed(2);
    });
    poly += "Z";

    var verts = "", labs = "";
    vals.forEach(function (v, i) {
      var p = pt(i, v);
      verts += '<circle cx="' + p[0].toFixed(2) + '" cy="' + p[1].toFixed(2) +
               '" r="2.9" fill="' + PAL.linen + '"/>';
      var lp = pt(i, 1.24);
      var anchor = Math.abs(lp[0] - c) < 6 ? "middle" : (lp[0] > c ? "start" : "end");
      var pct = Math.round(v * 100);
      labs += '<text x="' + lp[0].toFixed(1) + '" y="' + (lp[1] + 2).toFixed(1) +
              '" fill="' + PAL.ink2 + '" font-size="8.5" text-anchor="' + anchor +
              '" direction="rtl">' + (names[i] || "") + "</text>" +
              '<text x="' + lp[0].toFixed(1) + '" y="' + (lp[1] + 12).toFixed(1) +
              '" fill="' + PAL.readLit + '" font-size="8" text-anchor="' + anchor +
              '" opacity=".95">' + fa(pct) + "٪</text>";
    });

    el.innerHTML =
      '<svg class="chart" viewBox="0 0 ' + size + ' ' + size + '" width="' + size +
      '" height="' + size + '" style="margin:0 auto" role="img">' +
      '<defs><radialGradient id="rf' + size + '" cx=".5" cy=".5" r=".5">' +
      '<stop offset="0" stop-color="' + PAL.readLit + '" stop-opacity=".34"/>' +
      '<stop offset="1" stop-color="' + PAL.readLit + '" stop-opacity=".10"/>' +
      "</radialGradient></defs>" +
      rings + spokes +
      '<path d="' + poly + '" fill="url(#rf' + size + ')" stroke="' + PAL.readLit +
      '" stroke-width="1.6" stroke-linejoin="round"/>' +
      verts + labs +
      "</svg>";
  }

  /* ---------- 5. consistency heatmap (35 days, 7 per week) ---------- */
  function heatmap(el, ds) {
    var seed = rng(20241201);
    var days = [];
    for (var i = 0; i < 35; i++) {
      var restDay = (i % 7 === 6) || seed() < 0.12;
      days.push(restDay ? -1 : Math.min(1, 0.18 + seed() * 0.82));
    }
    days[34] = 0.9;
    var cols = 7, rows = 5;
    var cw = 30, ch = 26, gapx = 5, gapy = 5;
    var w = cols * cw + (cols - 1) * gapx;
    var h = rows * ch + (rows - 1) * gapy;
    var cells = "";
    days.forEach(function (v, i) {
      var col = i % cols, row = Math.floor(i / cols);
      var x = col * (cw + gapx), y = row * (ch + gapy);
      if (v < 0) {
        cells += '<rect x="' + x + '" y="' + y + '" width="' + cw + '" height="' + ch +
                 '" rx="4" fill="none" stroke="' + PAL.linen + '" stroke-opacity=".10" ' +
                 'stroke-dasharray="2 3"/>';
      } else {
        var k = Math.pow(v, 0.75);
        cells += '<rect x="' + x + '" y="' + y + '" width="' + cw + '" height="' + ch +
                 '" rx="4" fill="' + PAL.readLit + '" fill-opacity="' + (0.08 + 0.84 * k).toFixed(2) + '"/>' +
                 '<rect x="' + x + '" y="' + y + '" width="' + cw + '" height="' + ch +
                 '" rx="4" fill="none" stroke="' + PAL.linen + '" stroke-opacity=".07"/>';
      }
    });
    el.innerHTML =
      '<svg class="chart" viewBox="-1 -1 ' + (w + 2) + ' ' + (h + 2) + '" ' +
      'style="direction:ltr" role="img">' + cells + "</svg>";
  }

  /* ---------- 6. labelled bars ---------- */
  function bars(el, ds) {
    var vals = nums(ds.values);
    var names = labels(ds.labels);
    var accent = ACCENT[ds.accent] || PAL.readLit;
    var w = 320, h = 96, pad = 10;
    var peak = Math.max.apply(null, vals) || 1;
    var n = vals.length, gap = 12;
    var bw = (w - pad * 2 - gap * (n - 1)) / n;
    var out = "", base = h - pad - 14;
    vals.forEach(function (v, i) {
      var bh = Math.max(3, (v / peak) * (base - pad));
      var x = pad + i * (bw + gap);
      out += '<rect x="' + x.toFixed(1) + '" y="' + (base - bh).toFixed(1) + '" width="' + bw.toFixed(1) +
             '" height="' + bh.toFixed(1) + '" rx="3" fill="' + accent + '" fill-opacity="' +
             (0.35 + 0.6 * (v / peak)).toFixed(2) + '"/>' +
             '<text x="' + (x + bw / 2).toFixed(1) + '" y="' + (h - 3) + '" fill="' + PAL.ink3 +
             '" font-size="8" text-anchor="middle">' + (names[i] || "") + "</text>" +
             '<text x="' + (x + bw / 2).toFixed(1) + '" y="' + (base - bh - 5).toFixed(1) +
             '" fill="' + PAL.linen + '" fill-opacity=".8" font-size="8" text-anchor="middle">' + fa(v) + "</text>";
    });
    el.innerHTML = '<svg class="chart" viewBox="0 0 ' + w + ' ' + h + '" role="img">' + out + "</svg>";
  }

  /* ---------- 7. holographic orb ---------- */
  function orb(el, ds) {
    var size = ds.size ? +ds.size : 140;
    var progress = ds.progress ? parseFloat(ds.progress) : 0.7;
    var c = size / 2;
    var R = size * 0.30;
    var uid = "o" + Math.random().toString(36).slice(2, 7);
    var parts = [];

    // body
    parts.push('<circle cx="' + c + '" cy="' + c + '" r="' + R.toFixed(2) +
      '" fill="url(#' + uid + 'body)"/>');

    // latitude rings, split at the horizon (front half is the bright one)
    [-62, -31, 0, 31, 62].forEach(function (lat) {
      var rad = lat * Math.PI / 180;
      var y0 = c + R * Math.sin(rad);
      var rx = R * Math.cos(rad);
      var ry = rx * 0.26;
      parts.push(arcRun(c, y0, rx, ry, true, 0.30 * (1 - Math.abs(lat) / 120)));
      parts.push(arcRun(c, y0, rx, ry, false, 0.12 * (1 - Math.abs(lat) / 120)));
    });

    // meridians
    [15, 75, 135].forEach(function (deg) {
      var a = deg * Math.PI / 180;
      var front = [], back = [];
      for (var i = 0; i <= 48; i++) {
        var phi = -Math.PI / 2 + (i / 48) * Math.PI;
        var x = c + R * Math.cos(phi) * Math.cos(a);
        var y = c + R * Math.sin(phi);
        var depth = Math.cos(phi) * Math.sin(a);
        (depth >= 0 ? front : back).push([x, y]);
      }
      parts.push(polyRun(front, 0.16));
      parts.push(polyRun(back, 0.07));
    });

    // particles on the surface
    var rnd = rng(7071);
    for (var i = 0; i < 26; i++) {
      var th = rnd() * Math.PI * 2, ph = Math.acos(2 * rnd() - 1);
      var x = c + R * Math.sin(ph) * Math.cos(th);
      var y = c + R * Math.cos(ph);
      var front = Math.sin(ph) * Math.cos(th) < 0; // rough depth cue
      var rr = front ? 1.25 : 0.8;
      parts.push('<circle cx="' + x.toFixed(2) + '" cy="' + y.toFixed(2) + '" r="' + rr +
        '" fill="' + PAL.linen + '" fill-opacity="' + (front ? 0.55 : 0.16) + '"/>');
    }

    // terminator: light from the upper left, so the far lower right goes dark
    parts.push('<circle cx="' + c + '" cy="' + c + '" r="' + R.toFixed(2) + '" fill="url(#' + uid + 'term)"/>');
    parts.push('<ellipse cx="' + (c - R * 0.34).toFixed(2) + '" cy="' + (c - R * 0.38).toFixed(2) +
      '" rx="' + (R * 0.30).toFixed(2) + '" ry="' + (R * 0.20).toFixed(2) +
      '" fill="' + PAL.linen + '" fill-opacity=".22" transform="rotate(-24 ' +
      (c - R * 0.34).toFixed(2) + ' ' + (c - R * 0.38).toFixed(2) + ')"/>');

    // outer measurement ring + progress arc
    var ringR = R * 1.22;
    var circ = 2 * Math.PI * ringR;
    parts.push('<circle cx="' + c + '" cy="' + c + '" r="' + ringR.toFixed(2) +
      '" fill="none" stroke="' + PAL.linen + '" stroke-opacity=".10" stroke-width="1"/>');
    parts.push('<circle cx="' + c + '" cy="' + c + '" r="' + ringR.toFixed(2) +
      '" fill="none" stroke="' + PAL.readLit + '" stroke-width="1.8" stroke-linecap="round" ' +
      'stroke-dasharray="' + (circ * progress).toFixed(2) + ' ' + circ.toFixed(2) +
      '" transform="rotate(-90 ' + c + ' ' + c + ')"/>');

    // the four studios, riding one orbit
    var orbit = R * 1.42;
    ["#D4725C", "#548C73", "#C88B3E", "#8B6A9F"].forEach(function (col, i) {
      var a0 = -Math.PI / 2 + i * Math.PI / 2 + 0.10;
      var a1 = -Math.PI / 2 + (i + 1) * Math.PI / 2 - 0.10;
      var x0 = c + Math.cos(a0) * orbit, y0 = c + Math.sin(a0) * orbit;
      var x1 = c + Math.cos(a1) * orbit, y1 = c + Math.sin(a1) * orbit;
      parts.push('<path d="M' + x0.toFixed(2) + ',' + y0.toFixed(2) + ' A' + orbit.toFixed(2) + ',' +
        orbit.toFixed(2) + ' 0 0,1 ' + x1.toFixed(2) + ',' + y1.toFixed(2) + '" fill="none" stroke="' +
        col + '" stroke-width="' + Math.max(1.6, size * 0.014).toFixed(2) + '" stroke-linecap="round" stroke-opacity=".92"/>');
    });

    el.innerHTML =
      '<svg class="chart" viewBox="0 0 ' + size + ' ' + size + '" width="' + size + '" height="' + size + '" role="img">' +
      "<defs>" +
      '<radialGradient id="' + uid + 'body" cx=".36" cy=".30" r=".82">' +
      '<stop offset="0" stop-color="#CFE6DC" stop-opacity=".55"/>' +
      '<stop offset=".45" stop-color="#8FB6A8" stop-opacity=".30"/>' +
      '<stop offset="1" stop-color="#10201C" stop-opacity=".75"/>' +
      "</radialGradient>" +
      '<radialGradient id="' + uid + 'term" cx=".74" cy=".80" r=".78">' +
      '<stop offset="0" stop-color="#070605" stop-opacity=".62"/>' +
      '<stop offset=".62" stop-color="#070605" stop-opacity=".16"/>' +
      '<stop offset="1" stop-color="#070605" stop-opacity="0"/>' +
      "</radialGradient>" +
      "</defs>" + parts.join("") + "</svg>";
  }

  function arcRun(cx, cy, rx, ry, front, op) {
    var pts = [];
    var a0 = front ? 0 : Math.PI;
    for (var i = 0; i <= 40; i++) {
      var t = a0 + (i / 40) * Math.PI;
      pts.push([cx + rx * Math.cos(t), cy + ry * Math.sin(t)]);
    }
    return polyRun(pts, op);
  }

  function polyRun(pts, op) {
    if (!pts.length) return "";
    var d = "M" + pts[0][0].toFixed(2) + "," + pts[0][1].toFixed(2);
    for (var i = 1; i < pts.length; i++) {
      d += "L" + pts[i][0].toFixed(2) + "," + pts[i][1].toFixed(2);
    }
    return '<path d="' + d + '" fill="none" stroke="' + PAL.linen + '" stroke-opacity="' +
      Math.max(0.04, op).toFixed(2) + '" stroke-width=".9"/>';
  }

  /* ---------- fabricated-but-fixed trial geometry ---------- */
  function ufov(arena) {
    var rnd = rng(4242);
    var dots = "";
    var directions = 8;
    for (var i = 0; i < directions; i++) {
      var a = -Math.PI / 2 + (i / directions) * Math.PI * 2;
      var ecc = 30 + rnd() * 14; // percent of the arena's short side
      var left = 50 + Math.cos(a) * ecc;
      var top = 50 + Math.sin(a) * ecc * 0.92;
      var lit = i === 3;
      var cue = i === 5;
      dots += '<span class="ufov-dot' + (lit ? " lit" : "") + (cue ? " cue" : "") +
        '" style="left:' + left.toFixed(2) + '%;top:' + top.toFixed(2) + '%"></span>';
      if (lit) {
        dots += '<span class="ufov-dot lit" style="left:' + left.toFixed(2) + '%;top:' + top.toFixed(2) +
          '%;width:34px;height:34px;margin:-17px 0 0 -17px;background:transparent;box-shadow:0 0 0 1px rgba(219,162,88,.55),0 0 22px rgba(219,162,88,.35)"></span>';
      }
    }
    arena.insertAdjacentHTML("beforeend", dots);
  }

  /* ---------- boot ---------- */
  var RENDERERS = {
    spark: spark, trend: trend, hist: hist, radar: radar,
    heatmap: heatmap, bars: bars, orb: orb
  };

  function boot() {
    var nodes = document.querySelectorAll("[data-chart]");
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      var kind = el.getAttribute("data-chart");
      var fn = RENDERERS[kind];
      if (!fn) continue;
      try { fn(el, el.dataset); } catch (e) { el.textContent = ""; }
    }
    var arenas = document.querySelectorAll("[data-arena]");
    for (var j = 0; j < arenas.length; j++) {
      if (arenas[j].getAttribute("data-arena") === "ufov") ufov(arenas[j]);
    }
  }

  if (typeof module !== "undefined" && module.exports) {
    module.exports = { RENDERERS: RENDERERS, fa: fa, smoothPath: smoothPath, nums: nums };
  } else if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", boot);
  } else {
    boot();
  }
})();
