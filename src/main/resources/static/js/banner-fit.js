/*
 * Banner image picker and preview for partner campaigns (UC136 / UC137, BR-29). Owner: Bắc.
 * The file input becomes a drop zone. When a partner picks a picture, the browser crops it to the banner shape (3:4, text
 * inside the picture), scales it to 600 x 800 px, turns it into a JPG of at most 2 MB and puts the fitted file back into the input, then
 * shows across the whole row how the banner will look in the side column and on a phone. The title typed in the same
 * row is the tooltip / alt text of the banner and updates the preview live. The server still checks the file.
 * Usage: <input type="file" name="images" data-banner-fit>
 */
(function () {
  'use strict';
  var W = 600, H = 800, MAX = 2 * 1024 * 1024, OK_TYPES = ['image/jpeg', 'image/png', 'image/webp'];

  function kb(n) { return n >= 1048576 ? (n / 1048576).toFixed(1).replace('.', ',') + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB'; }
  function ext(t) { return (t || '').replace('image/', '').toUpperCase().replace('JPEG', 'JPG') || 'không rõ'; }
  function esc(s) { return String(s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }

  function css() {
    if (document.getElementById('bfit-css')) return;
    var s = document.createElement('style');
    s.id = 'bfit-css';
    s.textContent =
      '.bfit-drop{position:relative;display:flex;align-items:center;gap:12px;min-height:64px;padding:10px 14px;border:2px dashed #cbd5e1;' +
      'border-radius:14px;background:#f8fafc;cursor:pointer;transition:border-color .15s,background .15s}' +
      '.bfit-drop:hover,.bfit-drop.is-over{border-color:#ec4899;background:#fdf2f8}' +
      '.bfit-drop.is-set{border-style:solid;border-color:#f9a8d4;background:#fff}' +
      '.bfit-drop input[type=file]{position:absolute;inset:0;width:100%;height:100%;opacity:0;cursor:pointer}' +
      '.bfit-drop__ic{flex:none;width:40px;height:40px;border-radius:10px;background:#fce7f3;color:#be185d;display:grid;place-items:center;font-size:20px}' +
      '.bfit-drop__th{flex:none;width:60px;height:40px;border-radius:8px;object-fit:cover;display:none}' +
      '.bfit-drop.is-set .bfit-drop__ic{display:none}.bfit-drop.is-set .bfit-drop__th{display:block}' +
      '.bfit-drop__t{font-size:14px;font-weight:600;color:#0f172a;line-height:1.3;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}' +
      '.bfit-drop__s{font-size:12px;color:#64748b;margin-top:2px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}' +
      '.bfit{grid-column:1/-1;margin-top:4px;padding:16px;border-radius:16px;background:linear-gradient(135deg,#fdf2f8,#f5f3ff);border:1px solid #fbcfe8}' +
      '.bfit__top{display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap;margin-bottom:12px}' +
      '.bfit__head{font-weight:700;color:#9d174d;font-size:14px}' +
      '.bfit__btns{display:flex;gap:8px}' +
      '.bfit__views{display:grid;grid-template-columns:minmax(0,1.25fr) minmax(0,1fr);gap:16px;align-items:start}' +
      '.bfit__lab{font-size:11px;letter-spacing:.05em;text-transform:uppercase;color:#64748b;font-weight:600;margin-bottom:6px}' +
      '.bfit__mk{display:flex;gap:12px;background:#fff;border-radius:14px;padding:12px;box-shadow:0 6px 20px rgba(15,23,42,.08);max-width:380px}' +
      '.bfit__col{flex:none;width:120px;display:flex;flex-direction:column;gap:8px}' +
      '.bfit__b{position:relative;border-radius:10px;overflow:hidden;box-shadow:0 3px 10px rgba(15,23,42,.15)}' +
      '.bfit__b img{display:block;width:100%;aspect-ratio:3/4;object-fit:cover}' +
      '.bfit__b i{position:absolute;top:4px;right:4px;font-style:normal;font-size:9px;font-weight:600;color:#fff;background:rgba(15,23,42,.55);border-radius:5px;padding:0 5px;line-height:14px}' +
      '.bfit__ghost{aspect-ratio:3/4;border-radius:10px;background:repeating-linear-gradient(45deg,#f1f5f9,#f1f5f9 8px,#e2e8f0 8px,#e2e8f0 16px)}' +
      '.bfit__page{flex:1;min-width:0}' +
      '.bfit__phone{width:210px;max-width:100%;border:8px solid #0f172a;border-radius:26px;background:#f8fafc;padding:14px 10px 16px}' +
      '.bfit__phone .bfit__bar{height:6px;width:60px;margin:0 auto 12px;border-radius:9px;background:#cbd5e1}' +
      '.bfit__two{display:grid;grid-template-columns:1fr 1fr;gap:8px}' +
      '.bfit__line{height:8px;border-radius:9px;background:#e2e8f0;margin-top:10px}.bfit__line.s{width:65%}.bfit__line.t{height:44px;border-radius:10px;margin-top:12px}' +
      '.bfit__info{font-size:12.5px;color:#475569;margin:12px 0 0;line-height:1.6}.bfit__info b{color:#0f172a}' +
      '.bfit__fix{display:inline-block;margin:2px 4px 0 0;padding:1px 8px;border-radius:999px;background:#fff;color:#be185d;font-size:11.5px;font-weight:600;border:1px solid #fbcfe8}' +
      '.bfit__err{color:#b91c1c;font-weight:600;font-size:13px}' +
      '@media(max-width:640px){.bfit__views{grid-template-columns:1fr}}';
    document.head.appendChild(s);
  }

  function rowOf(input) { return input.closest('.it-form') || input.closest('form') || document.body; }
  function titleOf(row) {
    var t = row.querySelector('input[name^="bannerTitles"], input[name="title"]');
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
    var row = rowOf(input);

    // Drop zone around the native input (kept in the page so "required" and the keyboard still work).
    var drop = document.createElement('label');
    drop.className = 'bfit-drop';
    input.parentNode.insertBefore(drop, input);
    drop.innerHTML = '<span class="bfit-drop__ic">🖼️</span><img class="bfit-drop__th" alt="">' +
      '<span style="min-width:0"><div class="bfit-drop__t">Chọn hoặc kéo ảnh vào</div>' +
      '<div class="bfit-drop__s">JPG, PNG, WEBP · ảnh dọc 600×800</div></span>';
    drop.appendChild(input);
    ['dragenter', 'dragover'].forEach(function (e) { drop.addEventListener(e, function () { drop.classList.add('is-over'); }); });
    ['dragleave', 'drop'].forEach(function (e) { drop.addEventListener(e, function () { drop.classList.remove('is-over'); }); });

    var panel = document.createElement('div');
    panel.className = 'bfit';
    panel.hidden = true;
    row.appendChild(panel);

    var state = null;          // {dataUrl, info}
    var applying = false;

    function reset() {
      state = null; panel.hidden = true; drop.classList.remove('is-set');
      drop.querySelector('.bfit-drop__t').textContent = 'Chọn hoặc kéo ảnh vào';
      drop.querySelector('.bfit-drop__s').textContent = 'JPG, PNG, WEBP · ảnh dọc 600×800';
    }

    function render() {
      if (!state) return;
      var t = esc(titleOf(row)), b = '<div class="bfit__b"><img alt="" src="' + state.dataUrl + '"><i>QC</i></div>';
      panel.innerHTML =
        '<div class="bfit__top"><div class="bfit__head">👀 Banner của bạn sẽ trông như thế này</div>' +
        '<div class="bfit__btns"><button type="button" class="vm-btn vm-btn--ghost vm-btn--sm" data-act="again">Đổi ảnh</button>' +
        '<button type="button" class="vm-btn vm-btn--ghost vm-btn--sm" data-act="clear">Bỏ ảnh</button></div></div>' +
        '<div class="bfit__views">' +
        '  <div><div class="bfit__lab">Trên máy tính · cột bên trang</div><div class="bfit__mk"><div class="bfit__col">' + b +
        '    <div class="bfit__ghost"></div></div><div class="bfit__page"><div class="bfit__line t"></div><div class="bfit__line"></div>' +
        '    <div class="bfit__line s"></div><div class="bfit__line t"></div><div class="bfit__line"></div><div class="bfit__line s"></div></div></div></div>' +
        '  <div><div class="bfit__lab">Trên điện thoại</div><div class="bfit__phone"><div class="bfit__bar"></div>' +
        '    <div class="bfit__two">' + b + '<div class="bfit__ghost"></div></div><div class="bfit__line"></div><div class="bfit__line s"></div></div></div>' +
        '</div>' + state.info +
        '<p class="bfit__info">Chữ, giá và lời mời nên nằm sẵn trong ảnh. Tiêu đề <b>“' + t + '”</b> hiện khi rê chuột vào banner.</p>';
      panel.querySelector('[data-act="again"]').onclick = function () { input.click(); };
      panel.querySelector('[data-act="clear"]').onclick = function () { input.value = ''; reset(); };
    }

    row.addEventListener('input', function (e) {
      if (state && e.target !== input && (/bannerTitles|^title$/.test(e.target.name || ''))) render();
    });

    input.addEventListener('change', function () {
      if (applying) { applying = false; return; }
      var f = input.files && input.files[0];
      if (!f) { reset(); return; }
      panel.hidden = false;
      panel.innerHTML = '<div class="bfit__head">⏳ Đang chuẩn bị bản xem trước…</div>';
      fit(f, function (blob, sw, sh, dataUrl) {
        var fixes = [];
        if (OK_TYPES.indexOf(f.type) < 0) fixes.push('đổi ' + ext(f.type) + ' → JPG');
        if (Math.abs(sw / sh - W / H) > 0.01) fixes.push('cắt giữa về tỉ lệ 3:4');
        if (sw !== W || sh !== H) fixes.push(sw + '×' + sh + ' → ' + W + '×' + H + ' px');
        if (f.size > MAX) fixes.push(kb(f.size) + ' → ' + kb(blob.size));
        var name = (f.name || 'banner').replace(/\.[^.]+$/, '') + '-600x800.jpg';
        var applied = false;
        try {
          var dt = new DataTransfer();
          dt.items.add(new File([blob], name, { type: 'image/jpeg' }));
          applying = true;
          input.files = dt.files;
          input.dispatchEvent(new Event('change', { bubbles: true }));
          applied = true;
        } catch (e) { applying = false; /* old browser: the original file is sent and checked by the server */ }
        state = {
          dataUrl: dataUrl,
          info: '<p class="bfit__info">Ảnh gốc: <b>' + esc(ext(f.type)) + ', ' + sw + '×' + sh + ' px, ' + kb(f.size) + '</b>. ' +
            (fixes.length ? 'VietMate đã chỉnh: ' + fixes.map(function (x) { return '<span class="bfit__fix">' + esc(x) + '</span>'; }).join('') :
              'Ảnh đã đúng chuẩn.') +
            (applied ? ' Ảnh gửi đi: <b>600×800 px, ' + kb(blob.size) + '</b>.' : '') + '</p>'
        };
        drop.classList.add('is-set');
        drop.querySelector('.bfit-drop__th').src = dataUrl;
        drop.querySelector('.bfit-drop__t').textContent = applied ? name : (f.name || 'Ảnh đã chọn');
        drop.querySelector('.bfit-drop__s').textContent = 'Bấm để đổi ảnh khác';
        render();
      }, function () {
        input.value = '';
        reset();
        panel.hidden = false;
        panel.innerHTML = '<div class="bfit__err">Không đọc được ảnh này. Hãy chọn một ảnh JPG, PNG hoặc WEBP.</div>';
      });
    });
  }

  function init() { css(); document.querySelectorAll('input[type=file][data-banner-fit]').forEach(attach); }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
