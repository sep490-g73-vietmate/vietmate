/*
 * Client-side pagination for every list page (Bắc 17/12: "danh sách nào cũng phân trang").
 *
 * Mark the repeated element in a template:   <div class="x" th:each="..." data-pg-item="10">
 *   – items with the same parent form one list, the value is the page size;
 *   – table rows work the same way (their parent is the tbody).
 * Or mark a container whose children are the items: <div data-paginate="9">.
 *
 * A list with no more items than one page gets no pager. Items hidden by the page's own code
 * (hidden attribute or inline display:none, e.g. a filter) are skipped; such code calls
 * VmPager.refresh(element) after filtering. VmPager.reveal(item) opens the page of an item,
 * and a #hash that points inside a list opens the right page too.
 * The current page of each list is kept for the browser tab (sessionStorage), so a form post
 * that comes back to the same page stays on the same list page.
 */
(function () {
  'use strict';

  var lists = [];          // { parent, items(): [], size, pager, page, key }
  var HIDE = 'vm-pg-hidden';

  function addStyle() {
    if (document.getElementById('vm-pg-style')) return;
    var st = document.createElement('style');
    st.id = 'vm-pg-style';
    st.textContent =
      '.' + HIDE + '{display:none!important}' +
      '.vm-pager{display:flex;align-items:center;justify-content:center;flex-wrap:wrap;gap:6px;margin:14px 0 4px;' +
      'font-size:13px;color:#64748b;grid-column:1/-1;width:100%}' +
      '.vm-pager button{min-width:34px;height:34px;padding:0 10px;border-radius:999px;border:1px solid #e2e8f0;' +
      'background:#fff;color:#0f172a;font:inherit;font-weight:600;cursor:pointer;transition:background .15s,border-color .15s}' +
      '.vm-pager button:hover:not(:disabled):not(.is-on){border-color:var(--vm-primary,#2563eb);color:var(--vm-primary,#2563eb)}' +
      '.vm-pager button.is-on{background:var(--vm-primary,#2563eb);border-color:var(--vm-primary,#2563eb);color:#fff}' +
      '.vm-pager button:disabled{opacity:.45;cursor:default}' +
      '.vm-pager .vm-pager__gap{padding:0 2px}' +
      '.vm-pager .vm-pager__info{width:100%;text-align:center;font-size:12px;margin-top:2px}';
    document.head.appendChild(st);
  }

  function storeKey(i) { return 'vm-pg:' + location.pathname + location.search + ':' + i; }

  function externallyHidden(el) {
    return el.hidden || el.style.display === 'none';
  }

  function eligible(list) {
    var all = list.items();
    all.forEach(function (el) { el.classList.remove(HIDE); });
    return all.filter(function (el) { return !externallyHidden(el); });
  }

  function button(label, page, list, opts) {
    var b = document.createElement('button');
    b.type = 'button';
    b.textContent = label;
    if (opts && opts.on) { b.className = 'is-on'; b.setAttribute('aria-current', 'page'); }
    if (opts && opts.disabled) b.disabled = true;
    if (opts && opts.title) b.setAttribute('aria-label', opts.title);
    b.addEventListener('click', function () { go(list, page, true); });
    return b;
  }

  function pageNumbers(cur, total) {
    // 1 … cur-1 cur cur+1 … total
    var out = [], i;
    for (i = 1; i <= total; i++) {
      if (i === 1 || i === total || Math.abs(i - cur) <= 1) out.push(i);
      else if (out[out.length - 1] !== 0) out.push(0);
    }
    return out;
  }

  function render(list) {
    var items = eligible(list);
    var total = Math.max(1, Math.ceil(items.length / list.size));
    if (list.page > total) list.page = total;
    if (list.page < 1) list.page = 1;
    var from = (list.page - 1) * list.size, to = from + list.size;
    items.forEach(function (el, i) { if (i < from || i >= to) el.classList.add(HIDE); });

    var pager = list.pager;
    if (items.length <= list.size) { if (pager) pager.hidden = true; return; }
    if (!pager) {
      pager = document.createElement('nav');
      pager.className = 'vm-pager';
      pager.setAttribute('aria-label', 'Phân trang');
      list.pager = pager;
      placePager(list);
    }
    pager.hidden = false;
    pager.innerHTML = '';
    pager.appendChild(button('‹ Trước', list.page - 1, list, { disabled: list.page === 1, title: 'Trang trước' }));
    pageNumbers(list.page, total).forEach(function (n) {
      if (n === 0) {
        var gap = document.createElement('span');
        gap.className = 'vm-pager__gap';
        gap.textContent = '…';
        pager.appendChild(gap);
      } else {
        pager.appendChild(button(String(n), n, list, { on: n === list.page, title: 'Trang ' + n }));
      }
    });
    pager.appendChild(button('Sau ›', list.page + 1, list, { disabled: list.page === total, title: 'Trang sau' }));
    var info = document.createElement('span');
    info.className = 'vm-pager__info';
    info.textContent = 'Hiển thị ' + (from + 1) + '–' + Math.min(to, items.length) + ' / ' + items.length;
    pager.appendChild(info);
  }

  function placePager(list) {
    var p = list.parent, anchor;
    if (p.tagName === 'TBODY' || p.tagName === 'THEAD') {
      anchor = p.closest('table');
      // a table inside a scroll box: put the pager under the box
      if (anchor.parentElement && /auto|scroll/.test(getComputedStyle(anchor.parentElement).overflowX)
          && anchor.parentElement.children.length === 1) anchor = anchor.parentElement;
      anchor.insertAdjacentElement('afterend', list.pager);
    } else if (p.tagName === 'TABLE') {
      p.insertAdjacentElement('afterend', list.pager);
    } else if (list.container) {
      p.insertAdjacentElement('afterend', list.pager);
    } else {
      var items = list.items();
      items[items.length - 1].insertAdjacentElement('afterend', list.pager);
    }
  }

  function go(list, page, byUser) {
    list.page = page;
    try { sessionStorage.setItem(list.key, String(page)); } catch (e) { /* private mode */ }
    render(list);
    if (byUser) {
      var first = list.items().filter(function (el) {
        return !el.classList.contains(HIDE) && !externallyHidden(el);
      })[0];
      if (first && first.getBoundingClientRect().top < 70) {
        window.scrollTo({ top: window.scrollY + first.getBoundingClientRect().top - 90, behavior: 'smooth' });
      }
    }
  }

  function findList(el) {
    for (var i = 0; i < lists.length; i++) {
      if (lists[i].items().indexOf(el) >= 0) return lists[i];
    }
    return null;
  }

  function reveal(el) {
    if (!el) return;
    var node = el;
    while (node && node !== document.body) {
      var list = findList(node);
      if (list) {
        var items = eligible(list), idx = items.indexOf(node);
        if (idx >= 0) go(list, Math.floor(idx / list.size) + 1, false);
        else render(list);
      }
      node = node.parentElement;
    }
  }

  function revealHash() {
    if (!location.hash || location.hash.length < 2) return;
    var target;
    try { target = document.getElementById(decodeURIComponent(location.hash.slice(1))); } catch (e) { return; }
    if (target) { reveal(target); if (!target.classList.contains(HIDE)) target.scrollIntoView(); }
  }

  function setup() {
    addStyle();
    var groups = new Map();
    document.querySelectorAll('[data-pg-item]').forEach(function (el) {
      var p = el.parentElement;
      if (!p) return;
      var size = parseInt(el.getAttribute('data-pg-item'), 10) || 10;
      var k = groups.get(p);
      if (!k) { k = { parent: p, size: size }; groups.set(p, k); }
    });
    groups.forEach(function (g) {
      g.items = function () {
        return Array.prototype.filter.call(g.parent.children, function (c) { return c.hasAttribute('data-pg-item'); });
      };
      lists.push(g);
    });
    document.querySelectorAll('[data-paginate]').forEach(function (c) {
      var size = parseInt(c.getAttribute('data-paginate'), 10) || 10;
      lists.push({
        parent: c, size: size, container: true,
        items: function () {
          return Array.prototype.filter.call(c.children, function (x) {
            return !x.classList.contains('vm-pager') && !x.hasAttribute('data-pg-keep')
              && !/^(SCRIPT|STYLE|TEMPLATE)$/.test(x.tagName);
          });
        }
      });
    });
    lists.forEach(function (list, i) {
      list.key = storeKey(i);
      var saved = 1;
      try { saved = parseInt(sessionStorage.getItem(list.key), 10) || 1; } catch (e) { /* ignore */ }
      list.page = saved;
      render(list);
      // lists that page scripts change later (new item added, item removed)
      if ('MutationObserver' in window) {
        var t;
        new MutationObserver(function (recs) {
          var ours = recs.every(function (r) {
            return Array.prototype.every.call(r.addedNodes, function (n) { return n === list.pager; })
              && Array.prototype.every.call(r.removedNodes, function (n) { return n === list.pager; });
          });
          if (ours) return;
          clearTimeout(t); t = setTimeout(function () { render(list); }, 30);
        }).observe(list.parent, { childList: true });
      }
    });
    revealHash();
    titleCutText();
  }
  window.addEventListener('hashchange', revealHash);
  // nav.js swaps the page body in place: page the lists of the new page (the old ones are gone)
  document.addEventListener('vm:swap', function () { lists = []; setup(); });

  // Rows whose text ends with "…" (style.css "List rows"): the full text as a tooltip.
  var CUT = '.ac-task__row > :first-child > strong, .ac-task__row > :first-child > div, .it-row__main > b, '
    + '.it-row__main > small, .it-row__main > a, .ex-todo__text, .db2-draft b, .db2-draft small';
  function titleCutText() {
    document.querySelectorAll(CUT).forEach(function (el) {
      if (!el.title && el.scrollWidth > el.clientWidth + 1) el.title = el.textContent.replace(/\s+/g, ' ').trim();
    });
  }
  window.addEventListener('resize', function () { clearTimeout(titleCutText.t); titleCutText.t = setTimeout(titleCutText, 200); });

  window.VmPager = {
    refresh: function (el, toFirstPage) {
      lists.forEach(function (l) {
        if (el && l.parent !== el && !l.parent.contains(el) && !el.contains(l.parent)) return;
        if (toFirstPage) go(l, 1, false); else render(l);
      });
    },
    reveal: reveal
  };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', setup); else setup();
})();
