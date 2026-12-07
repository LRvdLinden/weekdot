// Android download page: shows version, size, date, release notes and checksum from /download/android.json.
// Without that file (or offline) the page keeps its fallback text; the download button always links to the APK.
(function () {
  "use strict";
  var I18N = window.WEEKDOT_I18N || { en: {} };
  var lang = (window.WeekdotLang && window.WeekdotLang.lang) || "en";
  function t(k) { var d = I18N[lang] || {}; return d[k] || (I18N.en || {})[k] || ""; }
  function el(id) { return document.getElementById(id); }
  function show(id, text) { var n = el(id); if (n && text) { n.textContent = text; var li = el(id + "-li"); if (li) li.hidden = false; } }

  function size(bytes) {
    var mb = bytes / 1048576;
    try { return new Intl.NumberFormat(lang, { maximumFractionDigits: 1 }).format(mb) + " MB"; } catch (e) { return mb.toFixed(1) + " MB"; }
  }
  function date(iso) {
    var d = new Date(iso);
    if (isNaN(d.getTime())) return "";
    try { return new Intl.DateTimeFormat(lang, { day: "numeric", month: "long", year: "numeric" }).format(d); } catch (e) { return iso.slice(0, 10); }
  }

  function fill(j) {
    if (!j || typeof j !== "object" || !j.versionName) return;
    var v = String(j.versionName) + (j.versionCode ? " (build " + j.versionCode + ")" : "");
    var ver = el("ad-ver");
    if (ver) { ver.removeAttribute("data-i18n"); ver.textContent = v; }
    if (typeof j.size === "number" && j.size > 0) show("ad-size", size(j.size));
    if (j.published) show("ad-date", date(j.published));
    var notes = j.notes && (j.notes[lang] || j.notes.en);
    if (notes) { el("ad-notes-t").textContent = notes; el("ad-notes").hidden = false; }
    if (j.sha256 && /^[0-9a-f]{64}$/i.test(j.sha256)) { el("ad-sha").textContent = j.sha256.toLowerCase(); el("ad-sha-p").hidden = false; }
  }

  function load() {
    if (!window.fetch) return;
    fetch("/download/android.json", { cache: "no-store" })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(fill)
      .catch(function () { /* keep the fallback text */ });
  }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", load); else load();
  window.WeekdotAndroid = { fill: fill };
})();
