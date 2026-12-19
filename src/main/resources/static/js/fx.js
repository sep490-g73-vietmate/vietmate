/*
 * Shared page effects (W10-3.19 UI polish): count-up numbers, cards that appear while scrolling,
 * a ripple on buttons and a soft fade after a menu navigation.
 * Everything is an extra layer: the page already holds its final content, so nothing is lost when
 * this file does not run. Switched off for people who ask for reduced motion.
 */
(function () {
  'use strict';
  var reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  var REVEAL = '.dc-card, .db-trip, .db-saved, .it-day, .ld-trip, .ex-item, .pl-box, .cn-box, .vm-reveal';

  function format(n) { return Math.round(n).toLocaleString('vi-VN'); }

  /* Numbers marked data-count="1234567" run from 0 to the value the first time they are seen. */
  function countUp(el) {
    var end = Number(el.getAttribute('data-count'));
    if (!isFinite(end) || end <= 0 || el.dataset.fxDone) return;
    el.dataset.fxDone = '1';
    var t0 = null, ms = 800;
    function step(t) {
      if (t0 === null) t0 = t;
      var p = Math.min(1, (t - t0) / ms);
      el.textContent = format(end * (1 - Math.pow(1 - p, 3)));
      if (p < 1) requestAnimationFrame(step); else el.textContent = format(end);
    }
    requestAnimationFrame(step);
    // A hidden tab pauses the animation frames: make sure the real value is shown in the end.
    setTimeout(function () { el.textContent = format(end); }, ms + 600);
  }

  function init(root) {
    if (reduce || !('IntersectionObserver' in window)) return;
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) {
        var el = e.target;
        if (el.hasAttribute('data-count')) {
          if (e.isIntersecting) { countUp(el); io.unobserve(el); }
          return;
        }
        // Hide only once the observer really works, then show with the transition.
        if (!el.classList.contains('fx-armed')) {
          el.classList.add('fx-armed');
          if (!e.isIntersecting) { el.classList.add('fx-wait'); return; }
        }
        if (e.isIntersecting) { el.classList.remove('fx-wait'); el.classList.add('fx-in'); io.unobserve(el); }
      });
    }, { rootMargin: '0px 0px -6% 0px' });
    root.querySelectorAll('[data-count]').forEach(function (el) { io.observe(el); });
    root.querySelectorAll(REVEAL).forEach(function (el, i) {
      el.style.setProperty('--fx-delay', (i % 6) * 60 + 'ms');
      io.observe(el);
    });
  }

  /* Ripple on buttons. */
  document.addEventListener('pointerdown', function (e) {
    if (reduce || !e.target.closest) return;
    var b = e.target.closest('.vm-btn');
    if (!b) return;
    var r = b.getBoundingClientRect(), d = Math.max(r.width, r.height);
    var s = document.createElement('span');
    s.className = 'fx-ripple';
    s.style.cssText = 'width:' + d + 'px;height:' + d + 'px;left:' + (e.clientX - r.left - d / 2) + 'px;top:' + (e.clientY - r.top - d / 2) + 'px';
    b.classList.add('fx-ripple-host');
    b.appendChild(s);
    setTimeout(function () { s.remove(); }, 600);
  });

  function start() { init(document); }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();

  /* nav.js swapped the page body: fade the new content in and wire it again. */
  document.addEventListener('vm:swap', function () {
    if (!reduce) {
      var main = document.querySelector('.vm-main');
      if (main) { main.classList.remove('fx-page'); void main.offsetWidth; main.classList.add('fx-page'); }
    }
    init(document);
  });
})();
