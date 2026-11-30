/*
 * Banner image preview for partner campaigns (UC136 / UC137, BR-29). Owner: Bắc.
 * When a partner picks a picture, the browser crops it to the banner shape (3:2), scales it to 1200 x 800 px and
 * turns it into a JPG of at most 2 MB, then shows how it will look in the side column and in the card on phones.
 * The partner keeps the fitted picture ("Dùng ảnh này") or picks another one. The server still checks the file.
 * Usage: <input type="file" name="images" data-banner-fit>
 */
(function () {
  'use strict';
  var W = 1200, H = 800, MAX = 2 * 1024 * 1024, OK_TYPES = ['image/jpeg', 'image/png', 'image/webp'];

  function kb(n) { return n >= 1048576 ? (n / 1048576).toFixed(1).replace('.', ',') + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB'; }
  function ext(t) { return (t || '').replace('image/', '').toUpperCase().replace('JPEG', 'JPG') || 'không rõ'; }

  function css() {
    if (document.getElementById('bfit-css')) return;
    var s = document.createElement('style');
    s.id = 'bfit-css';
    s.textContent =
      '.bfit{margin-top:10px;padding:14px;border-radius:16px;background:#fdf2f8;border:1px solid #fbcfe8}' +
      '.bfit__head{display:flex;gap:8px;align-items:center;font-weight:700;color:#9d174d;font-size:14px;margin-bottom:8px}' +
      '.bfit__info{font-size:13px;color:#475569;margin:0 0 10px}.bfit__info b{color:#0f172a}' +
      '.bfit__fix{display:inline-block;margin-left:4px;padding:2px 8px;border-radius:999px;background:#fff;color:#be185d;font-size:12px;font-weight:600}' +
      '.bfit__views{display:grid;grid-template-columns:150px 1fr;gap:14px;align-items:start}' +
      '.bfit__rail,.bfit__card{background:#fff;border:1px dashed #cbd5e1;border-radius:14px;padding:8px}' +
      '.bfit__rail img{width:100%;height:100px;object-fit:cover;border-radius:10px;display:block}' +
      '.bfit__card{display:flex;gap:12px;align-items:center}.bfit__card img{width:110px;height:73px;object-fit:cover;border-radius:10px}' +
      '.bfit__cap{font-size:10.5px;letter-spacing:.04em;text-transform:uppercase;color:#64748b;margin:6px 0 2px}' +
      '.bfit__t{font-size:13px;font-weight:700;color:#0f172a}' +
      '.bfit__btns{display:flex;gap:8px;flex-wrap:wrap;margin-top:12px}' +
      '.bfit__ok{color:#15803d;font-size:13px;font-weight:600;margin-top:10px}' +
      '@media(max-width:560px){.bfit__views{grid-template-columns:1fr}}';
    document.head.appendChild(s);
  }

  function titleFor(input) {
    var box = input.closest('.it-form, form') || document;
    var t = box.querySelector('input[name^="bannerTitles"], input[name="title"]');
    return (t && t.value.trim()) || 'Tiêu đề banner của bạn';
  }

  function fit(file, done, fail) {
    var url = URL.createObjectURL(file), img = new Image();
    img.onload = function () {
      var sw = img.naturalWidth, sh = img.naturalHeight, ratio = W / H, cw = sw, ch = sh, sx = 0, sy = 0;
      if (sw / sh > ratio) { cw = Math.round(sh * ratio); sx = Math.round((sw - cw) / 2); }
      else { ch = Math.round(sw / ratio); sy = Math.round((sh - ch) / 2); }
      var c = document.createElement('canvas');
      c.width = W; c.height = H;
      var g = c.getContext('2d');
      g.fillStyle = '#ffffff'; g.fillRect(0, 0, W, H);
      g.imageSmoothingQuality = 'high';
      g.drawImage(img, sx, sy, cw, ch, 0, 0, W, H);
      URL.revokeObjectURL(url);
      var q = 0.88;
      (function shot() {
        c.toBlob(function (blob) {
          if (blob && blob.size > MAX && q > 0.5) { q -= 0.1; shot(); return; }
          if (!blob) { fail(); return; }
          done(blob, sw, sh, c.toDataURL('image/jpeg', 0.8));
        }, 'image/jpeg', q);
      })();
    };
    img.onerror = function () { URL.revokeObjectURL(url); fail(); };
    img.src = url;
  }

  function attach(input) {
    var panel = document.createElement('div');
    panel.className = 'bfit';
    panel.hidden = true;
    input.insertAdjacentElement('afterend', panel);
    var picked = false;

    input.addEventListener('change', function () {
      if (picked) { picked = false; return; }
      var f = input.files && input.files[0];
      if (!f) { panel.hidden = true; return; }
      panel.hidden = false;
      panel.innerHTML = '<div class="bfit__head">⏳ Đang chuẩn bị bản xem trước…</div>';
      fit(f, function (blob, sw, sh, dataUrl) {
        var already = OK_TYPES.indexOf(f.type) >= 0 && f.size <= MAX && sw === W && sh === H;
        var fixes = [];
        if (OK_TYPES.indexOf(f.type) < 0) fixes.push('đổi định dạng ' + ext(f.type) + ' → JPG');
        if (Math.abs(sw / sh - W / H) > 0.01) fixes.push('cắt giữa về tỉ lệ 3:2');
        if (sw !== W || sh !== H) fixes.push('đổi cỡ ' + sw + '×' + sh + ' → ' + W + '×' + H + ' px');
        if (f.size > MAX) fixes.push('giảm dung lượng ' + kb(f.size) + ' → ' + kb(blob.size));
        var title = titleFor(input).replace(/[<>&"]/g, '');
        panel.innerHTML =
          '<div class="bfit__head">👀 Xem trước banner</div>' +
          '<p class="bfit__info">Ảnh bạn chọn: <b>' + ext(f.type) + ', ' + sw + '×' + sh + ' px, ' + kb(f.size) + '</b>. ' +
          (already ? 'Ảnh đã đúng chuẩn 1200×800 px.' :
            'Banner cần ảnh JPG / PNG / WEBP, tỉ lệ 3:2, tối đa 2 MB, nên VietMate đã chỉnh giúp:' +
            fixes.map(function (x) { return '<span class="bfit__fix">' + x + '</span>'; }).join('')) + '</p>' +
          '<div class="bfit__views">' +
          '  <div class="bfit__rail"><img alt="" src="' + dataUrl + '"><div class="bfit__cap">Quảng cáo · cột bên</div><div class="bfit__t">' + title + '</div></div>' +
          '  <div class="bfit__card"><img alt="" src="' + dataUrl + '"><div><div class="bfit__cap">Quảng cáo · trên điện thoại</div><div class="bfit__t">' + title + '</div></div></div>' +
          '</div>' +
          '<div class="bfit__btns"><button type="button" class="vm-btn vm-btn--primary vm-btn--sm" data-act="use">✓ Dùng ảnh này</button>' +
          '<button type="button" class="vm-btn vm-btn--ghost vm-btn--sm" data-act="again">Chọn ảnh khác</button></div>';
        panel.querySelector('[data-act="use"]').onclick = function () {
          try {
            var name = (f.name || 'banner').replace(/\.[^.]+$/, '') + '-1200x800.jpg';
            var dt = new DataTransfer();
            dt.items.add(new File([blob], name, { type: 'image/jpeg' }));
            picked = true;
            input.files = dt.files;
            input.dispatchEvent(new Event('change', { bubbles: true }));
          } catch (e) { /* old browser: the original file is sent and checked by the server */ }
          panel.querySelector('.bfit__btns').outerHTML = '<div class="bfit__ok">✓ Đã áp dụng ảnh 1200×800 px (' + kb(blob.size) + '). Bấm Lưu để gửi.</div>';
        };
        panel.querySelector('[data-act="again"]').onclick = function () { input.value = ''; panel.hidden = true; input.click(); };
      }, function () {
        panel.innerHTML = '<div class="bfit__head" style="color:#b91c1c">Không đọc được ảnh này</div><p class="bfit__info">Hãy chọn một ảnh JPG, PNG hoặc WEBP.</p>';
        input.value = '';
      });
    });
  }

  function init() { css(); document.querySelectorAll('input[type=file][data-banner-fit]').forEach(attach); }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
