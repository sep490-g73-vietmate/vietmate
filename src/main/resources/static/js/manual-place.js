/**
 * "Nhập thủ công" of a meal / hotel card on the itinerary page (UC044): the owner types the name or picks the point
 * on a small map without leaving the page. One panel and one map are shared by all cards and moved into the open card.
 * Leaflet is loaded on first use; tiles come through /map-tiles (the map key stays on the server), names through
 * /places/nearest, the same endpoint as the route page. Owner: Bắc.
 */
(function () {
  var LEAFLET = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet';
  var map, marker, seq = 0, leaflet;

  function panel() { return document.getElementById('itManualPlace'); }
  function field(name) { return panel().querySelector('[name="' + name + '"]'); }
  function status(text) { panel().querySelector('.mp-status').textContent = text; }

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

  function clearPin() {
    seq++;
    if (marker) { marker.remove(); marker = null; }
    field('latitude').value = '';
    field('longitude').value = '';
    panel().querySelector('.mp-unpin').hidden = true;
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
    status('Đang tìm tên địa điểm…');
    fetch('/places/nearest?lat=' + latlng.lat.toFixed(6) + '&lon=' + latlng.lng.toFixed(6), { headers: { Accept: 'application/json' } })
      .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
      .then(function (d) {
        if (mine !== seq) return;          // another point was picked meanwhile
        var named = d.name && !/^Điểm (trên|đã)/.test(d.name);   // "Điểm trên <street>": no place there
        fill('placeName', named ? d.name : '');
        fill('address', d.address);
        status(named ? 'Đã ghim vị trí. Bạn có thể sửa lại tên và địa chỉ.' : 'Đã ghim vị trí. Hãy nhập tên địa điểm.');
        if (!field('placeName').value) field('placeName').focus({ preventScroll: true });
      })
      .catch(function () { if (mine === seq) status('Đã ghim vị trí. Hãy tự nhập tên địa điểm.'); });
  }

  /** Text the user typed is kept; only empty fields and fields filled by an earlier click change. */
  function fill(name, value) {
    var f = field(name);
    if (f.value.trim() && f.dataset.auto !== f.value) return;
    f.value = value || '';
    f.dataset.auto = f.value;
  }

  function showMap(lat, lng, zoom) {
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
    status('Nhấn vào bản đồ để ghim vị trí, hệ thống tự điền tên và địa chỉ.');
    var known = d.lat && d.lng;
    showMap(known ? +d.lat : 16.05, known ? +d.lng : 107.6, known ? 15 : 5);
    field('placeName').focus({ preventScroll: true });
    p.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
  };

  document.addEventListener('click', function (e) {
    if (e.target.closest('.mp-unpin')) { clearPin(); status('Đã bỏ ghim.'); }
    if (e.target.closest('.mp-cancel')) panel().hidden = true;
  });
})();
