/**
 * "Nhập thủ công" of a meal / hotel card on the itinerary page (UC044): the owner types the name or picks the point
 * on a small map without leaving the page. One panel and one map are shared by all cards and moved into the open card.
 * Leaflet is loaded on first use; tiles come through /map-tiles (the map key stays on the server), names through
 * /places/nearest, the same endpoint as the route page. Owner: Bắc.
 */
(function () {
  var LEAFLET = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet';
  var map, marker, stopsLayer, seq = 0, leaflet, pinState = 'none', formBound = false;

  function panel() { return document.getElementById('itManualPlace'); }
  function field(name) { return panel().querySelector('[name="' + name + '"]'); }
  function submitBtn() { return panel().querySelector('button[type="submit"]'); }
  function status(text, tone) {
    var el = panel().querySelector('.mp-status');
    el.textContent = text;
    el.classList.remove('mp-status--ok', 'mp-status--err', 'mp-status--warn');
    if (tone === 'warn') el.classList.add('mp-status--warn');
    if (tone === 'ok') el.classList.add('mp-status--ok');
    else if (tone === 'err') el.classList.add('mp-status--err');
  }

  function setPinState(state) {
    pinState = state;
    var btn = submitBtn();
    if (btn) btn.disabled = (state === 'checking' || state === 'invalid');
    if (marker && marker._icon) {
      marker._icon.classList.toggle('mp-pin--err', state === 'invalid');
    }
  }

  function loadLeaflet() {
    if (window.L) return Promise.resolve();
    if (leaflet) return leaflet;
    leaflet = new Promise(function (ok, fail) {
      var css = document.createElement('link');
      css.rel = 'stylesheet';
      css.href = LEAFLET + '.css';
      document.head.appendChild(css);
      var js = document.createElement('script');
      js.src = LEAFLET + '.js';
      js.onload = ok;
      js.onerror = function () { leaflet = null; fail(new Error('leaflet')); };
      document.head.appendChild(js);
    });
    return leaflet;
  }

  function clearAutoFields() {
    ['placeName', 'address'].forEach(function (n) {
      var f = field(n);
      if (f && f.dataset.auto && f.value === f.dataset.auto) {
        f.value = '';
        delete f.dataset.auto;
      }
    });
  }

  function clearPin() {
    seq++;
    if (marker) { marker.remove(); marker = null; }
    field('latitude').value = '';
    field('longitude').value = '';
    panel().querySelector('.mp-unpin').hidden = true;
    setPinState('none');
  }

  function pin(latlng) {
    var mine = ++seq;
    if (marker) marker.setLatLng(latlng);
    else {
      marker = L.marker(latlng, {
        icon: L.divIcon({ className: 'mp-pin', html: '<i></i>', iconSize: [28, 28], iconAnchor: [14, 28] })
      }).addTo(map);
    }
    field('latitude').value = latlng.lat.toFixed(6);
    field('longitude').value = latlng.lng.toFixed(6);
    panel().querySelector('.mp-unpin').hidden = false;
    setPinState('checking');
    var cat = field('category').value || 'MEAL';
    var isLodging = cat === 'LODGING';
    status(isLodging ? 'Đang kiểm tra chỗ nghỉ tại vị trí vừa ghim…' : 'Đang kiểm tra quán ăn tại vị trí vừa ghim…');
    fetch('/places/nearest?lat=' + latlng.lat.toFixed(6) + '&lon=' + latlng.lng.toFixed(6) + '&category=' + encodeURIComponent(cat),
      { headers: { Accept: 'application/json' } })
      .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
      .then(function (d) {
        if (mine !== seq) return;          // another point was picked meanwhile
        if (d.categoryMatched === false && !d.categoryBlocked) {
          // nothing known here: maybe a small place that is not on the map yet, so the owner names it and saves
          clearAutoFields();
          if (/^Điểm (trên|đã)/.test(d.name || '')) fill('address', d.address);
          setPinState('valid');
          status(d.categoryMessage, 'warn');
          if (!field('placeName').value) field('placeName').focus({ preventScroll: true });
          return;
        }
        if (d.categoryMatched === false) {
          clearAutoFields();
          setPinState('invalid');
          status(d.categoryMessage || (isLodging
            ? 'Vị trí vừa ghim không phải khách sạn / nhà nghỉ / homestay. Hãy chọn lại hoặc bấm "Bỏ ghim".'
            : 'Vị trí vừa ghim không phải quán ăn / nhà hàng. Hãy chọn lại hoặc bấm "Bỏ ghim".'), 'err');
          return;
        }
        var named = d.name && !/^Điểm (trên|đã)/.test(d.name);   // "Điểm trên <street>": no place there
        fill('placeName', named ? d.name : '');
        fill('address', d.address);
        setPinState('valid');
        status(named
          ? ('✓ Đã xác nhận ' + (isLodging ? 'chỗ nghỉ' : 'quán ăn') + ': ' + d.name + '. Bạn có thể sửa lại tên và địa chỉ.')
          : 'Đã ghim vị trí. Hãy nhập tên địa điểm.', 'ok');
        if (!field('placeName').value) field('placeName').focus({ preventScroll: true });
      })
      .catch(function () {
        if (mine !== seq) return;
        setPinState('valid');
        status('Chưa kiểm tra được địa điểm ở vị trí này. Bạn vẫn lưu được: hãy tự nhập tên và kiểm tra lại vị trí ghim.', 'warn');
      });
  }

  /** Text the user typed is kept; only empty fields and fields filled by an earlier click change. */
  function fill(name, value) {
    var f = field(name);
    if (f.value.trim() && f.dataset.auto !== f.value) return;
    f.value = value || '';
    f.dataset.auto = f.value;
  }

  function collectItineraryStops(activeDayId, activeAid) {
    var sameDay = [], otherDays = [];
    document.querySelectorAll('.it-act[data-lat][data-lng]').forEach(function (el) {
      var d = el.dataset;
      if (d.pending === 'true' || d.activity === String(activeAid)) return;
      var lat = parseFloat(d.lat), lng = parseFloat(d.lng);
      if (!isFinite(lat) || !isFinite(lng)) return;
      var item = {
        lat: lat,
        lng: lng,
        name: d.placeName || 'Điểm dừng',
        dayId: d.dayId || '',
        dayNum: d.dayNum || '',
        step: d.step || '',
        time: d.time || ''
      };
      if (item.dayId === String(activeDayId)) sameDay.push(item);
      else otherDays.push(item);
    });
    return { sameDay: sameDay, otherDays: otherDays };
  }

  function renderItineraryStops(activeDayId, activeAid, anchorLat, anchorLng) {
    if (!map || !window.L) return;
    if (stopsLayer) stopsLayer.clearLayers();
    else stopsLayer = L.layerGroup().addTo(map);

    var stops = collectItineraryStops(activeDayId, activeAid);
    var focusPoints = [];

    stops.otherDays.forEach(function (s) {
      var label = 'Ngày ' + s.dayNum + (s.time ? ' (' + s.time + ')' : '') + ': ' + s.name;
      L.marker([s.lat, s.lng], {
        icon: L.divIcon({ className: '', html: '<div class="mp-stop mp-stop--other"></div>', iconSize: [14, 14], iconAnchor: [7, 7] }),
        zIndexOffset: -100
      }).bindTooltip(label, { direction: 'top', offset: [0, -6] }).addTo(stopsLayer);
    });

    if (stops.sameDay.length >= 2) {
      L.polyline(stops.sameDay.map(function (s) { return [s.lat, s.lng]; }), {
        color: '#0d9488', weight: 2.5, opacity: 0.55, dashArray: '5, 6', interactive: false
      }).addTo(stopsLayer);
    }

    stops.sameDay.forEach(function (s) {
      var label = 'Ngày ' + s.dayNum + ' · Điểm ' + s.step + (s.time ? ' (' + s.time + ')' : '') + ': ' + s.name;
      L.marker([s.lat, s.lng], {
        icon: L.divIcon({ className: '', html: '<div class="mp-stop">' + s.step + '</div>', iconSize: [24, 24], iconAnchor: [12, 12] }),
        zIndexOffset: 100
      }).bindTooltip(label, { direction: 'top', offset: [0, -10] }).addTo(stopsLayer);
      focusPoints.push([s.lat, s.lng]);
    });

    if (isFinite(anchorLat) && isFinite(anchorLng)) {
      focusPoints.push([anchorLat, anchorLng]);
    } else if (!focusPoints.length && stops.otherDays.length) {
      stops.otherDays.forEach(function (s) { focusPoints.push([s.lat, s.lng]); });
    }

    if (focusPoints.length >= 2) {
      map.fitBounds(L.latLngBounds(focusPoints), { padding: [32, 32], maxZoom: 15 });
    } else if (focusPoints.length === 1) {
      map.setView(focusPoints[0], 15);
    }
  }

  function showMap(lat, lng, zoom, activeDayId, activeAid, hasAnchor) {
    var box = panel().querySelector('.mp-map');
    loadLeaflet().then(function () {
      if (!map) {
        map = L.map(box).setView([lat, lng], zoom);
        var tiles = L.tileLayer('/map-tiles/{z}/{x}/{y}.png', {
          maxZoom: 19, attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> · Geoapify'
        }).addTo(map);
        tiles.once('tileerror', function () {
          L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map);
        });
        map.on('click', function (e) { pin(e.latlng); });
      }
      map.invalidateSize();
      map.setView([lat, lng], zoom);
      renderItineraryStops(activeDayId, activeAid, hasAnchor ? lat : NaN, hasAnchor ? lng : NaN);
    }).catch(function () { status('Không tải được bản đồ. Bạn vẫn có thể nhập tên và địa chỉ.'); });
  }

  window.openManualPlace = function (btn) {
    var p = panel();
    var d = btn.dataset;
    var host = document.getElementById('place-picker-' + d.aid);
    if (!p || !host) return;
    if (p.parentNode === host && !p.hidden) { p.hidden = true; return; }
    host.insertBefore(p, document.getElementById('place-picker-list-' + d.aid));
    p.hidden = false;
    var form = p.querySelector('form');
    if (!formBound) {
      formBound = true;
      form.addEventListener('submit', function (e) {
        if (pinState === 'checking' || pinState === 'invalid') {
          e.preventDefault();
          var isLodging = field('category').value === 'LODGING';
          status(isLodging
            ? 'Vị trí đang ghim chưa phải khách sạn / nhà nghỉ / homestay. Hãy ghim đúng chỗ nghỉ hoặc bấm "Bỏ ghim".'
            : 'Vị trí đang ghim chưa phải quán ăn / nhà hàng. Hãy ghim đúng quán ăn hoặc bấm "Bỏ ghim".', 'err');
        }
      });
    }
    form.reset();
    ['placeName', 'address'].forEach(function (n) { delete field(n).dataset.auto; });
    clearPin();
    form.action = '/itineraries/' + d.trip + '/activities/' + d.aid + '/choose-place';
    field('dayId').value = d.day;
    field('category').value = d.lodging === 'true' ? 'LODGING' : 'MEAL';
    field('placeName').placeholder = d.lodging === 'true' ? 'Ví dụ: Homestay Phố Núi' : 'Ví dụ: Phở Thìn Lò Đúc';
    p.querySelector('.mp-name').textContent = d.lodging === 'true' ? 'Tên chỗ nghỉ *' : 'Tên quán *';
    p.querySelector('.mp-note').hidden = d.lodging !== 'true';
    p.querySelector('.mp-full').href = '/itineraries/' + d.trip + '/activities/' + d.aid + '/edit';
    status(d.lodging === 'true'
      ? 'Nhấn vào đúng vị trí khách sạn / homestay trên bản đồ để ghim và tự điền thông tin.'
      : 'Nhấn vào đúng vị trí quán ăn / nhà hàng trên bản đồ để ghim và tự điền thông tin.');
    var known = Boolean(d.lat && d.lng);
    showMap(known ? +d.lat : 16.05, known ? +d.lng : 107.6, known ? 15 : 5, d.day, d.aid, known);
    field('placeName').focus({ preventScroll: true });
    p.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
  };

  document.addEventListener('click', function (e) {
    if (e.target.closest('.mp-unpin')) { clearPin(); status('Đã bỏ ghim. Bạn có thể tự nhập tên và lưu mà không cần ghim bản đồ.'); }
    if (e.target.closest('.mp-cancel')) panel().hidden = true;
  });
})();
