/*
 * Shared UI helpers (supervisor 19/11: the app must feel like an app for young travellers, not management software).
 * 1. Every confirm() of the pages opens a styled dialog (bottom sheet on phones) instead of the browser box: the call is
 *    cancelled, and after "Đồng ý" the same submit / click is replayed and confirm() answers true once.
 * 2. Success messages (.vm-alert--success) become a toast that disappears by itself.
 * Owner: Bắc.
 */
(function () {
  'use strict';
  var nativeConfirm = window.confirm.bind(window);
  var bypass = false;
  var DANGER = /(xóa|xoá|hủy|huỷ|rời|khóa|khoá|gỡ|bỏ|vô hiệu|từ chối)/i;

  function el(tag, cls, text) { var e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; }

  function dialog(message, onOk) {
    var back = el('div', 'vm-dlg');
    var box = el('div', 'vm-dlg__box');
    box.setAttribute('role', 'dialog'); box.setAttribute('aria-modal', 'true');
    var danger = DANGER.test(message);
    var icon = el('div', 'vm-dlg__icon' + (danger ? ' is-danger' : ''), danger ? '!' : '?');
    var text = el('p', 'vm-dlg__text', message);
    var row = el('div', 'vm-dlg__row');
    var cancel = el('button', 'vm-dlg__btn', 'Để sau'); cancel.type = 'button';
    var ok = el('button', 'vm-dlg__btn vm-dlg__btn--ok' + (danger ? ' is-danger' : ''), 'Đồng ý'); ok.type = 'button';
    row.appendChild(cancel); row.appendChild(ok);
    box.appendChild(icon); box.appendChild(text); box.appendChild(row); back.appendChild(box);
    function close() { back.classList.remove('on'); document.removeEventListener('keydown', key); setTimeout(function () { back.remove(); }, 180); }
    function key(e) { if (e.key === 'Escape') close(); if (e.key === 'Enter') { close(); onOk(); } }
    cancel.addEventListener('click', close);
    ok.addEventListener('click', function () { close(); onOk(); });
    back.addEventListener('click', function (e) { if (e.target === back) close(); });
    document.addEventListener('keydown', key);
    document.body.appendChild(back);
    requestAnimationFrame(function () { back.classList.add('on'); ok.focus(); });
  }

  window.confirm = function (message) {
    if (bypass) { bypass = false; return true; }
    var ev = window.event;
    if (!ev || !document.body) return nativeConfirm(message);
    var type = ev.type, target = ev.target, submitter = ev.submitter;
    dialog(String(message == null ? '' : message), function () {
      bypass = true;
      try {
        if (type === 'submit' && target && target.requestSubmit) { submitter ? target.requestSubmit(submitter) : target.requestSubmit(); }
        else if (target && target.click) { target.click(); }
      } finally { setTimeout(function () { bypass = false; }, 0); }
    });
    return false;
  };

  function toast(message, kind) {
    var holder = document.querySelector('.vm-toasts');
    if (!holder) { holder = el('div', 'vm-toasts'); document.body.appendChild(holder); }
    var t = el('div', 'vm-toast' + (kind ? ' vm-toast--' + kind : ''));
    t.appendChild(el('span', 'vm-toast__icon', kind === 'error' ? '!' : '✓'));
    t.appendChild(el('span', 'vm-toast__text', message));
    holder.appendChild(t);
    requestAnimationFrame(function () { t.classList.add('on'); });
    setTimeout(function () { t.classList.remove('on'); setTimeout(function () { t.remove(); }, 300); }, 4500);
  }
  window.vmToast = toast;

  function toasts() {
    document.querySelectorAll('.vm-alert--success').forEach(function (a) {
      if (a.dataset.vmToasted || a.closest('form')) return;
      // Icon fonts (Material Symbols) write the icon as a word, e.g. "check_circle": leave them out of the toast.
      var copy = a.cloneNode(true);
      copy.querySelectorAll('.material-symbols-outlined, .material-icons, [aria-hidden="true"]').forEach(function (i) { i.remove(); });
      var text = (copy.textContent || '').replace(/\s+/g, ' ').trim();
      if (!text || text.length > 220) return;
      a.dataset.vmToasted = '1'; a.style.display = 'none'; toast(text);
    });
  }
  document.addEventListener('DOMContentLoaded', toasts);
  document.addEventListener('vm:swap', toasts);

  /* DEF-71: Preserve form textarea drafts across session expiration & re-login */
  var DRAFT_KEY = 'vm_form_draft:' + window.location.pathname;
  function restoreFormDraft() {
    try {
      var key = 'vm_form_draft:' + window.location.pathname;
      if (document.querySelector('.vm-alert--success, .vm-toast')) {
        sessionStorage.removeItem(key);
        return;
      }
      var raw = sessionStorage.getItem(key);
      if (!raw) return;
      var saved = JSON.parse(raw);
      if (!saved || (Date.now() - (saved.ts || 0)) > 15 * 60 * 1000) {
        sessionStorage.removeItem(key);
        return;
      }
      var restored = false;
      Object.keys(saved.fields || {}).forEach(function (name) {
        var el = document.querySelector('form textarea[name="' + name + '"]');
        if (el && !el.value) {
          el.value = saved.fields[name];
          restored = true;
        }
      });
      if (restored) {
        sessionStorage.removeItem(key);
        toast('Đã khôi phục nội dung bạn đang soạn trước khi hết phiên.');
      }
    } catch (_) {}
  }
  document.addEventListener('submit', function (ev) {
    var form = ev.target;
    if (!form || !form.method || form.method.toUpperCase() !== 'POST') return;
    try {
      var fields = {};
      var hasText = false;
      form.querySelectorAll('textarea[name]').forEach(function (ta) {
        if (ta.value && ta.value.trim().length > 0 && ta.value.length <= 20000) {
          fields[ta.name] = ta.value;
          hasText = true;
        }
      });
      if (hasText) {
        sessionStorage.setItem('vm_form_draft:' + window.location.pathname, JSON.stringify({ ts: Date.now(), fields: fields }));
      }
    } catch (_) {}
  }, true);
  document.addEventListener('DOMContentLoaded', restoreFormDraft);
  document.addEventListener('vm:swap', restoreFormDraft);
})();
