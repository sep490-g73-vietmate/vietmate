/*
 * Smooth navigation (W10-3.19, supervisor 08/11): links of the header menu and of the left menus
 * ([data-swap-nav]: Admin and trip space) load the next page with fetch and swap the page body in place,
 * so the menu stays, the clicked item is highlighted at once and the page does not flash.
 * Falls back to a normal page load when anything is unusual (error, non-HTML answer, a page that needs
 * a script this page has not loaded yet, e.g. the Leaflet map). Forms are untouched.
 */
(function () {
  'use strict';
  if (!window.fetch || !window.history || !window.history.pushState || !window.DOMParser) return;

  var LINKS = '[data-swap-nav] a, .vm-nav a';
  var busy = false;

  var bar = document.createElement('div');
  bar.style.cssText = 'position:fixed;top:0;left:0;height:3px;width:0;background:#2563eb;z-index:9999;' +
    'transition:width .3s ease, opacity .3s ease;opacity:0;pointer-events:none';
  function progress(on) {
    if (!bar.isConnected) document.documentElement.appendChild(bar);
    if (on) { bar.style.opacity = '1'; bar.style.width = '70%'; }
    else { bar.style.width = '100%'; setTimeout(function () { bar.style.opacity = '0'; bar.style.width = '0'; }, 250); }
  }

  function absolute(src, base) { return new URL(src, base).href; }

  function swap(doc, url) {
    var loaded = {};
    document.querySelectorAll('script[src]').forEach(function (s) { loaded[s.src] = true; });
    var needsNewScript = Array.prototype.some.call(doc.querySelectorAll('script[src]'), function (s) {
      return !loaded[absolute(s.getAttribute('src'), url)];
    });
    if (needsNewScript) return false;

    var sheets = {};
    document.querySelectorAll('link[rel="stylesheet"]').forEach(function (l) { sheets[l.href] = true; });
    doc.querySelectorAll('head link[rel="stylesheet"]').forEach(function (l) {
      var href = absolute(l.getAttribute('href'), url);
      if (!sheets[href]) { var c = document.createElement('link'); c.rel = 'stylesheet'; c.href = href; document.head.appendChild(c); }
    });

    document.title = doc.title;
    document.body.className = doc.body.className;
    document.body.innerHTML = doc.body.innerHTML;
    document.body.querySelectorAll('script').forEach(function (old) {
      var s = document.createElement('script');
      Array.prototype.forEach.call(old.attributes, function (a) { s.setAttribute(a.name, a.value); });
      s.textContent = old.textContent;
      old.parentNode.replaceChild(s, old);
    });
    return true;
  }

  function go(url, push) {
    if (busy) return;
    busy = true;
    progress(true);
    fetch(url, { credentials: 'same-origin', headers: { 'X-Requested-With': 'vm-nav' } })
      .then(function (res) {
        var type = res.headers.get('content-type') || '';
        if (!res.ok || type.indexOf('text/html') < 0) throw new Error('fallback');
        return res.text().then(function (html) { return { html: html, url: res.url || url }; });
      })
      .then(function (r) {
        var doc = new DOMParser().parseFromString(r.html, 'text/html');
        if (!swap(doc, r.url)) throw new Error('fallback');
        if (push) history.pushState({ vmNav: true }, '', r.url);
        var hash = new URL(r.url).hash;
        var target = hash && document.getElementById(hash.slice(1));
        if (target) target.scrollIntoView(); else window.scrollTo(0, 0);
        busy = false;
        progress(false);
        document.dispatchEvent(new CustomEvent('vm:swap'));
      })
      .catch(function () { window.location.href = url; });
  }

  document.addEventListener('click', function (e) {
    var a = e.target.closest ? e.target.closest(LINKS) : null;
    if (!a || e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
    if (a.target || a.hasAttribute('download') || a.origin !== window.location.origin) return;
    if (a.pathname === window.location.pathname && a.search === window.location.search && a.hash) return;
    e.preventDefault();
    // Highlight the clicked item at once, before the next page arrives.
    var menu = a.closest('[data-swap-nav], .vm-nav');
    if (menu) menu.querySelectorAll('a').forEach(function (x) { x.classList.toggle('active', x === a); });
    go(a.href, true);
  });

  window.addEventListener('popstate', function () { go(window.location.href, false); });
})();
