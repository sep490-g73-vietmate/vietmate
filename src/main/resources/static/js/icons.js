/*
 * VietMate line icons (Bắc 17/12: emoji icons looked plain and "too mobile").
 * Every emoji on a page – written in a template, built by Java or added later by page scripts – is replaced by an
 * SVG line icon of the same meaning (24 × 24 grid, 2 px stroke, round caps, colour = text colour).
 * In places that cannot hold an SVG (title, placeholder, <option>, <title>) a known emoji is removed.
 * Emoji with no icon of their own stay as they are, and text a user wrote (marked data-ico-keep:
 * chat, posts, comments, notes, captions, descriptions …) is never touched.
 * Typographic signs stay as text: ★ ☆ → ← ↗ ✓ ✕ ✎.
 */
(function () {
  'use strict';

  var P = {
    pin: '<path d="M12 21s-7-6.1-7-11.4a7 7 0 0 1 14 0C19 14.9 12 21 12 21z"/><circle cx="12" cy="9.6" r="2.6"/>',
    pin2: '<path d="M9 4h6l-1 5 3 3H7l3-3z"/><path d="M12 12v8"/>',
    calendar: '<rect x="3.5" y="5" width="17" height="15.5" rx="2.5"/><path d="M3.5 10h17M8 3v4M16 3v4"/>',
    clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
    hourglass: '<path d="M7 3.5h10M7 20.5h10M8 3.5c0 4 8 5.5 8 8.5s-8 4.5-8 8.5M16 3.5c0 4-8 5.5-8 8.5s8 4.5 8 8.5"/>',
    user: '<circle cx="12" cy="8" r="3.8"/><path d="M4.5 20.5c.8-4 3.8-6 7.5-6s6.7 2 7.5 6"/>',
    users: '<circle cx="9" cy="8.5" r="3.4"/><path d="M2.8 20c.6-3.6 3.1-5.6 6.2-5.6s5.6 2 6.2 5.6"/><path d="M15.5 5.3a3.3 3.3 0 0 1 0 6.4M17.6 14.6c2 .7 3.3 2.5 3.7 5.1"/>',
    lock: '<rect x="4.5" y="10.5" width="15" height="10" rx="2.5"/><path d="M8 10.5V7.5a4 4 0 0 1 8 0v3"/>',
    unlock: '<rect x="4.5" y="10.5" width="15" height="10" rx="2.5"/><path d="M8 10.5V7.5a4 4 0 0 1 7.7-1.5"/>',
    alert: '<path d="M10.3 4.2 2.9 17.3A2 2 0 0 0 4.6 20.3h14.8a2 2 0 0 0 1.7-3L13.7 4.2a2 2 0 0 0-3.4 0z"/><path d="M12 9.5v4M12 16.8v.2"/>',
    sparkles: '<path d="M10 3.5l1.6 4.4 4.4 1.6-4.4 1.6L10 15.5l-1.6-4.4L4 9.5l4.4-1.6z"/><path d="M18 14l.8 2.2 2.2.8-2.2.8L18 20l-.8-2.2-2.2-.8 2.2-.8z"/>',
    plane: '<path d="M21 4.5 3.5 11l6.5 2.5L12.5 20z"/><path d="M10 13.5 21 4.5"/>',
    utensils: '<path d="M6 3v7a2 2 0 0 0 2 2v9M10 3v7a2 2 0 0 1-2 2M8 3v6"/><path d="M17 21V3c-2 1.5-3 4-3 7v3h3"/>',
    bed: '<path d="M3 18V6M3 13h18v5M21 18v-3a3 3 0 0 0-3-3h-8v1"/><circle cx="7" cy="10" r="2"/>',
    hotel: '<rect x="4.5" y="3.5" width="15" height="17" rx="1.5"/><path d="M9 7.5h1.5M13.5 7.5H15M9 11h1.5M13.5 11H15M10 20.5v-4h4v4"/>',
    car: '<path d="M5 16.5V12l1.8-4.6A2 2 0 0 1 8.7 6h6.6a2 2 0 0 1 1.9 1.4L19 12v4.5"/><rect x="3.5" y="12" width="17" height="5" rx="1.5"/><path d="M6.5 17v2M17.5 17v2"/><circle cx="7.5" cy="14.5" r=".6"/><circle cx="16.5" cy="14.5" r=".6"/>',
    bus: '<rect x="5" y="3.5" width="14" height="14" rx="2.5"/><path d="M5 11h14M8.5 17.5v2.5M15.5 17.5v2.5"/><circle cx="8.5" cy="14.3" r=".6"/><circle cx="15.5" cy="14.3" r=".6"/>',
    boat: '<path d="M3 15.5h18l-2 4.5H5z"/><path d="M12 3.5v12M12 4.5l6 8h-6"/>',
    map: '<path d="M9 4.5 3.5 6.5v13l5.5-2 6 2 5.5-2v-13l-5.5 2z"/><path d="M9 4.5v13M15 6.5v13"/>',
    route: '<circle cx="6" cy="18" r="2.2"/><circle cx="18" cy="6" r="2.2"/><path d="M8.2 18H15a3 3 0 0 0 0-6H9a3 3 0 0 1 0-6h6.8"/>',
    compass: '<circle cx="12" cy="12" r="8.5"/><path d="m15.5 8.5-2 5-5 2 2-5z"/>',
    search: '<circle cx="11" cy="11" r="6.5"/><path d="m20 20-4.3-4.3"/>',
    pencil: '<path d="M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16z"/><path d="m13.5 6.5 4 4"/>',
    trash: '<path d="M4 6.5h16M9.5 6.5V4.5h5v2M6.5 6.5l1 13.5h9l1-13.5M10 10.5v6M14 10.5v6"/>',
    link: '<path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1"/><path d="M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"/>',
    file: '<path d="M14 3.5H7a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-10z"/><path d="M14 3.5v5h5M9 13h6M9 16.5h4"/>',
    folder: '<path d="M3.5 7.5v10a2 2 0 0 0 2 2h13a2 2 0 0 0 2-2v-8a2 2 0 0 0-2-2h-6.5l-2-2.5H5.5a2 2 0 0 0-2 2z"/>',
    camera: '<path d="M4 8.5a2 2 0 0 1 2-2h2l1.5-2h5L16 6.5h2a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z"/><circle cx="12" cy="13" r="3.5"/>',
    image: '<rect x="3.5" y="4.5" width="17" height="15" rx="2.5"/><circle cx="9" cy="9.5" r="1.6"/><path d="m20.5 16-4.5-4.5L7 20"/>',
    wallet: '<path d="M4 7.5V18a2 2 0 0 0 2 2h13.5v-4.5"/><path d="M19.5 11.5V8H6a2 2 0 0 1 0-4h12v4"/><path d="M15.5 11.5h5v4h-5a2 2 0 0 1 0-4z"/>',
    coin: '<circle cx="12" cy="12" r="8.5"/><path d="M14.8 9.2c-.5-.9-1.6-1.4-2.8-1.4-1.7 0-2.8.9-2.8 2.1 0 2.8 5.8 1.4 5.8 4.2 0 1.2-1.2 2.1-3 2.1-1.3 0-2.4-.5-2.9-1.4M12 6v1.8M12 16.2V18"/>',
    card: '<rect x="3" y="5.5" width="18" height="13" rx="2.5"/><path d="M3 10h18M7 14.5h3"/>',
    receipt: '<path d="M6 3.5h12v17l-2.5-1.5-2 1.5-1.5-1.5-1.5 1.5-2-1.5L6 20.5z"/><path d="M9 8h6M9 11.5h6M9 15h4"/>',
    shield: '<path d="M12 3.5l7 2.8V11c0 4.4-2.9 8.1-7 9.5-4.1-1.4-7-5.1-7-9.5V6.3z"/><path d="m9 12 2 2 4-4"/>',
    star: '<path d="m12 3.8 2.5 5.1 5.6.8-4 4 1 5.5-5.1-2.6-5 2.6.9-5.5-4-4 5.6-.8z"/>',
    heart: '<path d="M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20z"/>',
    checkCircle: '<circle cx="12" cy="12" r="8.5"/><path d="m8.5 12.2 2.4 2.3 4.6-4.8"/>',
    xCircle: '<circle cx="12" cy="12" r="8.5"/><path d="m9.2 9.2 5.6 5.6M14.8 9.2l-5.6 5.6"/>',
    ban: '<circle cx="12" cy="12" r="8.5"/><path d="m6 6 12 12"/>',
    bell: '<path d="M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15z"/><path d="M10 20.5a2 2 0 0 0 4 0"/>',
    chat: '<path d="M20.5 11.5a7.5 7.5 0 0 1-11 6.6l-5 1.4 1.4-4.6A7.5 7.5 0 1 1 20.5 11.5z"/>',
    chart: '<path d="M4 20.5h16"/><rect x="5.5" y="11" width="3" height="7" rx="1"/><rect x="10.5" y="6" width="3" height="12" rx="1"/><rect x="15.5" y="13.5" width="3" height="4.5" rx="1"/>',
    trend: '<path d="M3.5 17 9 11.5l4 4L20.5 8"/><path d="M15 8h5.5v5.5"/>',
    clipboard: '<rect x="5" y="4.5" width="14" height="16" rx="2"/><path d="M9 4.5V3.5h6v1M9 10h6M9 13.5h6M9 17h3"/>',
    checklist: '<path d="m4 6.5 1.5 1.5L8.5 5M4 12.5 5.5 14l3-3M4 18.5 5.5 20l3-3"/><path d="M11.5 6.5h8.5M11.5 12.5h8.5M11.5 18.5h8.5"/>',
    note: '<path d="M5 4.5h14v10l-5 5H5z"/><path d="M14 19.5v-5h5M8.5 9h7M8.5 12.5h4"/>',
    flag: '<path d="M5.5 21V4M5.5 4.5h11l-2 4 2 4h-11"/>',
    landmark: '<path d="m3.5 9 8.5-5 8.5 5M5 9v9M9.5 9v9M14.5 9v9M19 9v9M3.5 20.5h17"/>',
    mountain: '<path d="m2.5 19.5 6.5-11 4 6.5 2.5-3.5 6 8z"/><path d="m7.6 11 1.4 1.6L10.5 11"/>',
    tree: '<path d="M12 3 6 11h3l-4 6h14l-4-6h3z"/><path d="M12 17v4"/>',
    leaf: '<path d="M5 19c0-8 5-13.5 15-14-.5 10-6 15-14 15"/><path d="M5 19c3-4 6-6.5 9-8"/>',
    palm: '<path d="M12 21c0-5 .5-8.5 1.5-11"/><path d="M13.5 10C12 6.5 8.5 5.5 5 6.5c2.5.8 4.5 2 5.5 4M13.5 10c1.5-3.5 5-4.5 8-3.5-2.5.8-4.5 2-5.5 4M13.5 10c-.5-3-2.5-5.5-5.5-6.5"/><path d="M7 21h10"/>',
    beach: '<path d="M3 20.5h18M6.5 17c2-1 4-1 5.5 0s3.5 1 5.5 0"/><path d="M12 20.5 15.5 9"/><path d="M9 9a7 7 0 0 1 13 2z"/>',
    sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"/>',
    sunrise: '<path d="M7 17a5 5 0 0 1 10 0M3 20.5h18M12 3.5v4M9.5 6 12 3.5 14.5 6M4.6 11.6l1.4 1.4M19.4 11.6 18 13M2.5 17h2M19.5 17h2"/>',
    sunset: '<path d="M7 17a5 5 0 0 1 10 0M3 20.5h18M12 3.5v4M9.5 5 12 7.5 14.5 5M4.6 11.6l1.4 1.4M19.4 11.6 18 13M2.5 17h2M19.5 17h2"/>',
    moon: '<path d="M20 14.5A8 8 0 0 1 9.5 4 8 8 0 1 0 20 14.5z"/>',
    rain: '<path d="M7 15.5a4.5 4.5 0 0 1-.6-9A6 6 0 0 1 18 8a3.8 3.8 0 0 1-.5 7.5z"/><path d="m8 18.5-1 2M12.5 18.5l-1 2M17 18.5l-1 2"/>',
    umbrella: '<path d="M3 12a9 9 0 0 1 18 0z"/><path d="M12 12v6.5a2 2 0 0 0 4 0M12 3v-.5"/>',
    coffee: '<path d="M5 8.5h11v5.5a5 5 0 0 1-5 5h-1a5 5 0 0 1-5-5z"/><path d="M16 10h1.5a2.5 2.5 0 0 1 0 5H16M8 3.5v2M11 3.5v2M14 3.5v2"/>',
    drink: '<path d="M5 4.5h14l-6.5 8v6"/><path d="M8.5 20.5h7M8.5 8.5h7"/>',
    gift: '<rect x="3.5" y="8.5" width="17" height="4" rx="1"/><path d="M5 12.5v8h14v-8M12 8.5v12M12 8.5c-1.5-3-5.5-4-5.5-1.5 0 1.5 3 1.5 5.5 1.5zM12 8.5c1.5-3 5.5-4 5.5-1.5 0 1.5-3 1.5-5.5 1.5z"/>',
    party: '<path d="M4 20.5 8.5 8l7.5 7.5z"/><path d="M13.5 4.5c.5 1.5 0 3-1.5 3.5M19.5 10.5c-1.5-.5-3 0-3.5 1.5M16 3.5v1.5M20.5 7.5H19M18 5.5l1-1"/>',
    trophy: '<path d="M7.5 4.5h9v4a4.5 4.5 0 0 1-9 0z"/><path d="M7.5 6H4.5a3 3 0 0 0 3 4M16.5 6h3a3 3 0 0 1-3 4M12 13v3.5M8.5 20.5h7M9.5 20.5c0-2 1-3.5 2.5-4 1.5.5 2.5 2 2.5 4"/>',
    target: '<circle cx="12" cy="12" r="8.5"/><circle cx="12" cy="12" r="5"/><circle cx="12" cy="12" r="1.5"/>',
    bulb: '<path d="M9 17.5h6M10 20.5h4M8.5 14.5A6 6 0 1 1 15.5 14.5c-.6.6-1 1.4-1 2.3V17.5h-5v-.7c0-.9-.4-1.7-1-2.3z"/>',
    thumb: '<path d="M7.5 10.5v10H4.5v-10z"/><path d="M7.5 10.5 11 3.5a2.5 2.5 0 0 1 2.5 2.5v3.5h5a2 2 0 0 1 2 2.3l-1.2 6.8a2 2 0 0 1-2 1.7H7.5"/>',
    hand: '<path d="M8 13V5.5a1.5 1.5 0 0 1 3 0V11M11 11V4a1.5 1.5 0 0 1 3 0v7M14 11V5.5a1.5 1.5 0 0 1 3 0V14a7 7 0 0 1-7 7c-2.4 0-4-1.2-5.4-3.2L3 15a1.5 1.5 0 0 1 2.4-1.8L8 15.5"/>',
    crown: '<path d="M3.5 8 7.5 12l4.5-6.5 4.5 6.5 4-4-1.5 10.5h-14z"/><path d="M5 20.5h14"/>',
    rocket: '<path d="M14.5 4.5c3-1 5-1 5-1s0 2-1 5L13 14l-3-3z"/><path d="M10 11 6.5 10 4 12.5l4 .5M13 14l1 3.5-2.5 2.5-.5-4M7.5 16.5c-1.5.5-2.5 2-3 3.5 1.5-.5 3-1.5 3.5-3"/>',
    refresh: '<path d="M19.5 12a7.5 7.5 0 0 1-13.2 4.9M4.5 12a7.5 7.5 0 0 1 13.2-4.9"/><path d="M18 3.5v4h-4M6 20.5v-4h4"/>',
    undo: '<path d="M9 14 4.5 9.5 9 5"/><path d="M4.5 9.5H14a5.5 5.5 0 0 1 0 11h-3"/>',
    settings: '<circle cx="12" cy="12" r="3"/><path d="M19 12a7 7 0 0 0-.1-1.2l2-1.6-2-3.4-2.4 1a7 7 0 0 0-2-1.2l-.4-2.6h-4l-.4 2.6a7 7 0 0 0-2 1.2l-2.4-1-2 3.4 2 1.6a7 7 0 0 0 0 2.4l-2 1.6 2 3.4 2.4-1a7 7 0 0 0 2 1.2l.4 2.6h4l.4-2.6a7 7 0 0 0 2-1.2l2.4 1 2-3.4-2-1.6A7 7 0 0 0 19 12z"/>',
    tool: '<path d="M14.5 6.5a4 4 0 0 0 4.9 4.9l1.1 1.1-8 8a2.1 2.1 0 0 1-3-3l8-8-1.1-1.1a4 4 0 0 1-1.9-1.9z"/><path d="M14.5 6.5 17 4l3 3-2.5 2.5"/>',
    key: '<circle cx="8" cy="15" r="4.5"/><path d="m11.2 11.8 8.3-8.3M16.5 6.5l2.5 2.5M14.5 8.5 16 10"/>',
    globe: '<circle cx="12" cy="12" r="8.5"/><path d="M3.5 12h17M12 3.5c2.4 2.4 3.5 5.3 3.5 8.5S14.4 18.1 12 20.5C9.6 18.1 8.5 15.2 8.5 12S9.6 5.9 12 3.5z"/>',
    phone: '<path d="M5 4.5h3.5l1.5 4-2 1.5a10 10 0 0 0 6 6l1.5-2 4 1.5V19a1.5 1.5 0 0 1-1.6 1.5A15.5 15.5 0 0 1 3.5 6.1 1.5 1.5 0 0 1 5 4.5z"/>',
    mail: '<rect x="3" y="5.5" width="18" height="13" rx="2"/><path d="m3.5 7 8.5 6 8.5-6"/>',
    send: '<path d="M20.5 3.5 10 14M20.5 3.5l-6.5 17-4-6.5-6.5-4z"/>',
    upload: '<path d="M12 15.5V4M7.5 8.5 12 4l4.5 4.5M4.5 15v3.5a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2V15"/>',
    door: '<path d="M14 3.5H6.5v17H14M10 12h10.5M17 8.5l3.5 3.5-3.5 3.5"/>',
    ticket: '<path d="M3.5 8.5a2 2 0 0 0 0 4v-.1 3.6a2 2 0 0 0 2 2h13a2 2 0 0 0 2-2v-3.5a2 2 0 0 1 0-4V7a2 2 0 0 0-2-2h-13a2 2 0 0 0-2 2z"/><path d="M14 5v2M14 10.5v2.5M14 16.5v1.5"/>',
    bag: '<path d="M5 8h14l-1 12.5H6z"/><path d="M9 10V6.5a3 3 0 0 1 6 0V10"/>',
    backpack: '<path d="M6 10a6 6 0 0 1 12 0v10.5H6z"/><path d="M9.5 4.5V4a2.5 2.5 0 0 1 5 0v.5M9 14h6v3H9z"/>',
    idCard: '<rect x="3" y="5" width="18" height="14" rx="2.5"/><circle cx="8.5" cy="11" r="2"/><path d="M5.5 16c.4-1.5 1.6-2.4 3-2.4s2.6.9 3 2.4M14 9.5h4M14 13h4"/>',
    bot: '<rect x="4.5" y="8" width="15" height="11" rx="3"/><path d="M12 4.5V8M9.5 13v1M14.5 13v1M2.5 13v2M21.5 13v2"/><circle cx="12" cy="4" r="1"/>',
    pulse: '<path d="M3 12h4l2.5-6 4 12 2.5-6h5"/>',
    megaphone: '<path d="M3.5 10v4h3l9 5V5l-9 5z"/><path d="M6.5 14 8 19.5h2.5L9.5 15M19 9.5a3.5 3.5 0 0 1 0 5"/>',
    zap: '<path d="M13.5 3 5 13.5h6l-1 7.5 8.5-10.5h-6z"/>',
    pause: '<rect x="6.5" y="5" width="3.5" height="14" rx="1"/><rect x="14" y="5" width="3.5" height="14" rx="1"/>',
    skip: '<path d="M5 5.5v13l9-6.5zM18.5 5.5v13"/>',
    smile: '<circle cx="12" cy="12" r="8.5"/><path d="M8.5 14a4 4 0 0 0 7 0M9 9.5v.5M15 9.5v.5"/>',
    eyeOff: '<path d="M3 3.5l18 17M10.6 6.1A9.8 9.8 0 0 1 12 6c5 0 8.5 4.5 9 6-.3.9-1.2 2.3-2.6 3.6M6.5 7.6C4.5 8.9 3.3 10.8 3 12c.5 1.5 4 6 9 6 1.6 0 3-.4 4.2-1.1M9.9 9.9a3 3 0 0 0 4.2 4.2"/>',
    dot: '<circle cx="12" cy="12" r="4.5" fill="currentColor" stroke="none"/>',
    tag: '<path d="M3.5 12.5V4.5h8l9 9-8 8z"/><circle cx="8" cy="9" r="1.4"/>'
  };

  // emoji -> icon name (several emoji share one icon)
  var MAP = {
    '📍': 'pin', '📌': 'pin2', '🗺': 'map', '🛣': 'route', '🧭': 'compass', '🌉': 'map', '🌏': 'globe', '🌐': 'globe',
    '📅': 'calendar', '🗓': 'calendar', '⏱': 'clock', '🕒': 'clock', '🕓': 'clock', '🕚': 'clock', '⏰': 'clock', '⌚': 'clock',
    '⏳': 'hourglass', '⌛': 'hourglass',
    '👤': 'user', '👦': 'user', '👧': 'user', '👨': 'user', '👩': 'user', '♂': '', '♀': '', '🤳': 'camera',
    '👥': 'users', '👪': 'users', '🙋': 'hand', '👋': 'hand', '✋': 'hand', '🤚': 'hand',
    '🔒': 'lock', '🔐': 'lock', '🔓': 'unlock', '🔑': 'key',
    '⚠': 'alert', '⛔': 'ban', '🚫': 'ban', '❌': 'xCircle', '✗': 'xCircle', '❗': 'alert',
    '✨': 'sparkles', '🌟': 'star', '⭐': 'star', '💫': 'sparkles',
    '✈': 'plane', '🚀': 'rocket', '🚗': 'car', '🚙': 'car', '🚕': 'car', '🏍': 'car', '🛵': 'car', '🚍': 'bus', '🚌': 'bus', '🚆': 'bus', '🚄': 'bus', '🛶': 'boat', '⛴': 'boat', '🚢': 'boat',
    '🍜': 'utensils', '🍽': 'utensils', '🍲': 'utensils', '🦀': 'utensils', '🍤': 'utensils', '🍱': 'utensils', '🥘': 'utensils', '🍴': 'utensils', '🥢': 'utensils',
    '☕': 'coffee', '🍹': 'drink', '🍸': 'drink', '🍺': 'drink', '🥤': 'drink',
    '🏨': 'hotel', '🏢': 'hotel', '🛏': 'bed', '🏠': 'hotel', '🏡': 'hotel', '⛺': 'mountain',
    '🏛': 'landmark', '🏯': 'landmark', '🏮': 'landmark', '⛩': 'landmark', '🕌': 'landmark', '🛕': 'landmark',
    '⛰': 'mountain', '🏔': 'mountain', '🧗': 'mountain', '🌋': 'mountain',
    '🌲': 'tree', '🌳': 'tree', '🌿': 'leaf', '🍂': 'leaf', '🍃': 'leaf', '🌸': 'leaf', '🌺': 'leaf', '🌼': 'leaf',
    '🌴': 'palm', '🏖': 'beach', '🏝': 'beach', '🌊': 'beach',
    '☀': 'sun', '🌞': 'sun', '🌅': 'sunrise', '🌄': 'sunrise', '🌇': 'sunset', '🌆': 'sunset', '🌙': 'moon', '🌛': 'moon',
    '🌧': 'rain', '☔': 'umbrella', '☂': 'umbrella', '⛅': 'sun',
    '🔎': 'search', '🔍': 'search', '👀': 'search',
    '✏': 'pencil', '✍': 'pencil', '📝': 'note', '🖊': 'pencil',
    '🗑': 'trash', '🔗': 'link', '📄': 'file', '📜': 'file', '📃': 'file', '📁': 'folder', '📂': 'folder', '🗂': 'folder',
    '📸': 'camera', '📷': 'camera', '🖼': 'image',
    '💰': 'wallet', '💵': 'wallet', '💸': 'wallet', '👛': 'wallet', '🪙': 'coin', '💳': 'card', '🧾': 'receipt',
    '🛡': 'shield', '❤': 'heart', '♥': 'heart', '♡': 'heart', '💖': 'heart', '💌': 'mail',
    '✅': 'checkCircle', '☑': 'checklist', '✔': 'checkCircle',
    '🔔': 'bell', '💬': 'chat', '🗨': 'chat',
    '📊': 'chart', '📈': 'trend', '📋': 'clipboard', '📒': 'note', '📓': 'note',
    '⚑': 'flag', '🏁': 'flag', '🚩': 'flag', '🗳': 'checklist',
    '🎁': 'gift', '🎉': 'party', '🎊': 'party', '🎂': 'party', '🏆': 'trophy', '🥇': 'trophy',
    '🎯': 'target', '💡': 'bulb', '👍': 'thumb', '👌': 'thumb', '👑': 'crown',
    '🔄': 'refresh', '↻': 'refresh', '🔁': 'refresh', '↶': 'undo', '↩': 'undo',
    '⚙': 'settings', '🛠': 'tool', '🔧': 'tool',
    '📞': 'phone', '☎': 'phone', '✉': 'mail', '📧': 'mail', '📨': 'send', '📤': 'upload', '📩': 'mail',
    '🚪': 'door', '🎟': 'ticket', '🎫': 'ticket', '🛍': 'bag', '🎒': 'backpack', '🧳': 'backpack',
    '🪪': 'idCard', '🤖': 'bot', '🩺': 'pulse', '📣': 'megaphone', '📢': 'megaphone',
    '⚡': 'zap', '⏸': 'pause', '⏭': 'skip',
    '🙂': 'smile', '😊': 'smile', '😀': 'smile', '🙈': 'eyeOff', '🟢': 'dot', '🔴': 'dot', '🟡': 'dot',
    '🏷': 'tag'
  };

  var RE = /(?:[⌀-⏿☀-➿⭐↻↶↩]|\uD83C[\uDC00-\uDFFF]|\uD83D[\uDC00-\uDFFF]|\uD83E[\uDC00-\uDFFF])(?:️|\uD83C[\uDFFB-\uDFFF])?(?:‍(?:[☀-➿]|\uD83C[\uDC00-\uDFFF]|\uD83D[\uDC00-\uDFFF]|\uD83E[\uDC00-\uDFFF])️?)*/g;
  var KEEP = { '★': 1, '☆': 1, '✓': 1, '✕': 1, '✎': 1, '✖': 1, '➔': 1, '⏎': 1 };
  var SKIP_TAGS = { SCRIPT: 1, STYLE: 1, TEXTAREA: 1, CODE: 1, PRE: 1, svg: 1, SVG: 1 };
  var STRIP_TAGS = { OPTION: 1, TITLE: 1, OPTGROUP: 1 };

  function baseOf(match) {
    var first = String.fromCodePoint(match.codePointAt(0));
    return first;
  }

  // Icons next to dark text get the brand blue (like the coloured emoji did); on coloured or white text they keep
  // the text colour (danger links, white buttons).
  var pending = [];
  function tintAll() {
    var list = pending; pending = [];
    list.forEach(function (el) {
      if (!el.isConnected || el.closest('[data-ico-keep]')) return;
      var m = /rgba?\((\d+),\s*(\d+),\s*(\d+)/.exec(getComputedStyle(el).color);
      if (!m) return;
      var r = +m[1], g = +m[2], b = +m[3];
      var lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255, spread = Math.max(r, g, b) - Math.min(r, g, b);
      if (lum < 0.55 && spread < 40) el.classList.add('vm-ico--tint');
    });
  }
  function queueTint() { if (pending.length === 1) (window.requestAnimationFrame || setTimeout)(tintAll); }

  function svg(name, doc) {
    var el = doc.createElementNS('http://www.w3.org/2000/svg', 'svg');
    pending.push(el); queueTint();
    el.setAttribute('class', 'vm-ico vm-ico--' + name);
    el.setAttribute('viewBox', '0 0 24 24');
    el.setAttribute('aria-hidden', 'true');
    el.setAttribute('focusable', 'false');
    el.innerHTML = P[name];
    return el;
  }

  function nameFor(match) {
    var base = baseOf(match);
    if (KEEP[base]) return null;            // keep as text
    if (Object.prototype.hasOwnProperty.call(MAP, base)) return MAP[base];
    return null;                             // unknown symbol in the BMP (arrows, maths …): keep
  }

  function stripText(s) {
    return s.replace(RE, function (m) { var n = nameFor(m); return n === null ? m : ''; }).replace(/^\s+/, function (sp) { return sp.length > 1 ? ' ' : sp; });
  }

  function fixTextNode(node) {
    var text = node.nodeValue;
    RE.lastIndex = 0;
    if (!RE.test(text)) return;
    var parent = node.parentNode;
    if (!parent || SKIP_TAGS[parent.nodeName] || (parent.closest && parent.closest('[data-ico-keep]'))) return;
    if (STRIP_TAGS[parent.nodeName]) {
      // write only when the text really changes: every write is a new mutation record, and writing the same
      // text again ("3.0 ★" keeps its star) made the observer loop for ever (DEF-90)
      var stripped = stripText(text).trim();
      if (stripped !== text) node.nodeValue = stripped;
      return;
    }
    var doc = node.ownerDocument, frag = doc.createDocumentFragment(), last = 0, m, changed = false;
    RE.lastIndex = 0;
    while ((m = RE.exec(text)) !== null) {
      var n = nameFor(m[0]);
      if (n === null) continue;
      changed = true;
      if (m.index > last) frag.appendChild(doc.createTextNode(text.slice(last, m.index)));
      if (n) frag.appendChild(svg(n, doc));
      last = m.index + m[0].length;
      if (!n && text.charAt(last) === ' ') last++;   // dropped emoji: drop its space too
    }
    if (!changed) return;
    if (last < text.length) frag.appendChild(doc.createTextNode(text.slice(last)));
    parent.replaceChild(frag, node);
  }

  function fixAttrs(el) {
    ['title', 'placeholder', 'aria-label', 'alt'].forEach(function (a) {
      var v = el.getAttribute && el.getAttribute(a);
      if (v) { RE.lastIndex = 0; if (RE.test(v)) el.setAttribute(a, stripText(v).trim()); }
    });
  }

  function walk(root) {
    if (!root) return;
    if (root.nodeType === 3) { fixTextNode(root); return; }
    if (root.nodeType !== 1 && root.nodeType !== 9 && root.nodeType !== 11) return;
    if (root.nodeType === 1) { if (SKIP_TAGS[root.nodeName]) return; fixAttrs(root); }
    var tw = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT, {
      acceptNode: function (n) {
        if (n.nodeType === 1) return SKIP_TAGS[n.nodeName] ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT;
        return NodeFilter.FILTER_ACCEPT;
      }
    });
    var texts = [], n;
    while ((n = tw.nextNode())) { if (n.nodeType === 3) texts.push(n); else fixAttrs(n); }
    texts.forEach(fixTextNode);
  }

  function addStyle() {
    if (document.getElementById('vm-ico-style')) return;
    var st = document.createElement('style');
    st.id = 'vm-ico-style';
    st.textContent =
      '.vm-ico{display:inline-block;width:1.15em;height:1.15em;vertical-align:-.21em;flex-shrink:0;fill:none;' +
      'stroke:currentColor;stroke-width:1.9;stroke-linecap:round;stroke-linejoin:round;overflow:visible}' +
      '.vm-ico--tint{color:var(--vm-primary,#2563eb)}' +
      'button .vm-ico,a .vm-ico,summary .vm-ico{margin-right:.08em}';
    document.head.appendChild(st);
  }

  function run() {
    addStyle();
    walk(document.body);
    if (document.title) document.title = stripText(document.title).trim();
    if ('MutationObserver' in window) {
      new MutationObserver(function (list) {
        list.forEach(function (rec) {
          if (rec.type === 'characterData') { fixTextNode(rec.target); return; }
          rec.addedNodes.forEach(walk);
        });
      }).observe(document.body, { childList: true, subtree: true, characterData: true });
    }
    document.documentElement.classList.add('vm-icons-ready');
  }

  window.VmIcons = { svg: function (name) { return P[name] ? svg(name, document).outerHTML : ''; }, apply: walk };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', run); else run();
})();
