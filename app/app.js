/* العائد · GPrayer - mushaf reader (PWA) */
const PAGES = 604;
const BASE = '../mushaf/';
const $ = (id) => document.getElementById(id);

/* ---------- storage ---------- */
function openDb() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open('gprayer', 2);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains('pages')) db.createObjectStore('pages');
      if (!db.objectStoreNames.contains('parts')) db.createObjectStore('parts');
      if (!db.objectStoreNames.contains('meta')) db.createObjectStore('meta');
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}
function idbGet(db, store, key) {
  return new Promise((res, rej) => {
    const t = db.transaction(store, 'readonly').objectStore(store).get(key);
    t.onsuccess = () => res(t.result);
    t.onerror = () => rej(t.error);
  });
}
function idbPut(db, store, key, value) {
  return new Promise((res, rej) => {
    const tx = db.transaction(store, 'readwrite');
    tx.objectStore(store).put(value, key);
    tx.oncomplete = () => res();
    tx.onerror = () => rej(tx.error);
  });
}

/* ---------- download + unzip ---------- */
async function readManifest() {
  const r = await fetch(BASE + 'manifest.json', { cache: 'no-cache' });
  if (!r.ok) throw new Error('manifest ' + r.status);
  return r.json();
}

async function downloadAll(db, onProgress) {
  const manifest = await readManifest();
  const total = manifest.parts.reduce((s, p) => s + p.size, 0);
  let done = 0;
  const blobs = [];
  for (const part of manifest.parts) {
    let blob = await idbGet(db, 'parts', part.name);
    if (blob && blob.size === part.size) {
      done += part.size;
      onProgress(done, total);
      blobs.push(blob);
      continue;
    }
    blob = await fetchPart(part, (loaded) => onProgress(done + loaded, total));
    if (!blob || blob.size !== part.size) throw new Error('part ' + part.name);
    await idbPut(db, 'parts', part.name, blob);
    done += part.size;
    onProgress(done, total);
    blobs.push(blob);
  }
  return new Blob(blobs);
}

async function fetchPart(part, onBytes) {
  const res = await fetch(BASE + part.name);
  if (!res.ok) throw new Error('part ' + part.name + ' ' + res.status);
  const reader = res.body.getReader();
  const chunks = [];
  let loaded = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    chunks.push(value);
    loaded += value.length;
    onBytes(loaded);
  }
  return new Blob(chunks, { type: 'application/octet-stream' });
}

/* A stored (uncompressed) zip: read the central directory, then slice each page. */
async function unzipToStore(db, zip, onProgress) {
  const size = zip.size;
  const tail = new Uint8Array(await zip.slice(Math.max(0, size - 66000)).arrayBuffer());
  let eocd = -1;
  for (let i = tail.length - 22; i >= 0; i--) {
    if (tail[i] === 0x50 && tail[i + 1] === 0x4b && tail[i + 2] === 0x05 && tail[i + 3] === 0x06) { eocd = i; break; }
  }
  if (eocd < 0) throw new Error('zip');
  const view = new DataView(tail.buffer, tail.byteOffset);
  const count = view.getUint16(eocd + 10, true);
  const cdOffset = view.getUint32(eocd + 16, true);
  const cd = new DataView(await zip.slice(cdOffset, cdOffset + 200000).arrayBuffer());
  let p = 0, done = 0;
  for (let i = 0; i < count; i++) {
    if (cd.getUint32(p, true) !== 0x02014b50) break;
    const method = cd.getUint16(p + 10, true);
    const compSize = cd.getUint32(p + 20, true);
    const nameLen = cd.getUint16(p + 28, true);
    const extraLen = cd.getUint16(p + 30, true);
    const commentLen = cd.getUint16(p + 32, true);
    const localOffset = cd.getUint32(p + 42, true);
    const name = new TextDecoder().decode(new Uint8Array(cd.buffer, p + 46, nameLen));
    p += 46 + nameLen + extraLen + commentLen;
    const file = name.split('/').pop();
    const m = /^(\d{3})\.webp$/.exec(file);
    if (!m || method !== 0) continue;
    const local = new DataView(await zip.slice(localOffset, localOffset + 30).arrayBuffer());
    const nl = local.getUint16(26, true);
    const el = local.getUint16(28, true);
    const start = localOffset + 30 + nl + el;
    const page = parseInt(m[1], 10);
    await idbPut(db, 'pages', page, zip.slice(start, start + compSize, 'image/webp'));
    done++;
    if (done % 20 === 0) onProgress(done, PAGES);
  }
  onProgress(PAGES, PAGES);
  return done;
}

/* ---------- reader ---------- */
const state = { page: 1, zoom: false, urls: new Map(), surahs: [] };

async function pageUrl(db, page) {
  if (state.urls.has(page)) return state.urls.get(page);
  const blob = await idbGet(db, 'pages', page);
  if (!blob) return null;
  const url = URL.createObjectURL(blob);
  state.urls.set(page, url);
  if (state.urls.size > 12) {
    const first = state.urls.keys().next().value;
    if (first !== page) { URL.revokeObjectURL(state.urls.get(first)); state.urls.delete(first); }
  }
  return url;
}

async function showPage(db, page) {
  page = Math.min(PAGES, Math.max(1, page));
  const url = await pageUrl(db, page);
  if (!url) return;
  state.page = page;
  $('page').src = url;
  $('pageLabel').textContent = 'صفحة ' + page;
  $('status').textContent = 'صفحة ' + page + ' من ' + PAGES;
  localStorage.setItem('gprayer.page', String(page));
  /* warm the neighbours so a swipe lands on a ready page */
  for (const p of [page + 1, page - 1]) {
    if (p >= 1 && p <= PAGES) pageUrl(db, p);
  }
}

function wireGestures(db) {
  let x0 = 0, y0 = 0, t0 = 0;
  const stage = $('stage');
  stage.addEventListener('touchstart', (e) => {
    const t = e.touches[0];
    x0 = t.clientX; y0 = t.clientY; t0 = Date.now();
  }, { passive: true });
  stage.addEventListener('touchend', (e) => {
    const t = e.changedTouches[0];
    const dx = t.clientX - x0, dy = t.clientY - y0;
    if (Math.abs(dx) > 45 && Math.abs(dx) > Math.abs(dy)) {
      showPage(db, state.page + (dx < 0 ? 1 : -1));
    } else if (Math.abs(dx) < 12 && Math.abs(dy) < 12 && Date.now() - t0 < 400) {
      toggleBars();
    }
  }, { passive: true });
  $('page').addEventListener('dblclick', () => {
    state.zoom = !state.zoom;
    $('page').classList.toggle('zoomed', state.zoom);
  });
}

function toggleBars() {
  $('topbar').classList.toggle('hidden');
  $('actionbar').classList.toggle('hidden');
}

/* ---------- surah index ---------- */
async function loadSurahs() {
  const r = await fetch('data/surahs.json');
  state.surahs = await r.json();
  renderGrid(state.surahs);
}
function renderGrid(list) {
  const grid = $('surahGrid');
  grid.innerHTML = '';
  for (const s of list) {
    const b = document.createElement('button');
    b.innerHTML = `<span>${s.name}</span><span class="p">${s.page}</span>`;
    b.onclick = () => { $('sheet').classList.add('hidden'); showPage(db, s.page); };
    grid.appendChild(b);
  }
}

/* ---------- boot ---------- */
let db;
async function boot() {
  db = await openDb();
  wireGestures(db);
  await loadSurahs();

  $('btnIndex').onclick = () => $('sheet').classList.remove('hidden');
  $('actIndex').onclick = () => $('sheet').classList.remove('hidden');
  $('closeSheet').onclick = () => $('sheet').classList.add('hidden');
  $('search').oninput = (e) => {
    const q = e.target.value.trim();
    renderGrid(q ? state.surahs.filter((s) => s.name.includes(q)) : state.surahs);
  };
  $('btnZoom').onclick = () => {
    state.zoom = !state.zoom;
    $('page').classList.toggle('zoomed', state.zoom);
  };
  $('actMark').onclick = () => {
    const marks = JSON.parse(localStorage.getItem('gprayer.marks') || '[]');
    if (!marks.includes(state.page)) marks.push(state.page);
    localStorage.setItem('gprayer.marks', JSON.stringify(marks));
    $('actMark').textContent = 'تم';
    setTimeout(() => ($('actMark').textContent = 'علامة'), 1200);
  };
  $('actShare').onclick = async () => {
    const text = 'مصحف المدينة — صفحة ' + state.page;
    if (navigator.share) { try { await navigator.share({ text }); } catch (e) {} }
    else { await navigator.clipboard.writeText(text); }
  };
  $('btnDownload').onclick = startDownload;

  const stored = await idbGet(db, 'meta', 'ready');
  if (stored) {
    $('empty').classList.add('hidden');
    const last = parseInt(localStorage.getItem('gprayer.page') || '1', 10);
    showPage(db, last);
    $('actionbar').classList.remove('hidden');
  } else {
    $('page').style.display = 'none';
  }
}

async function startDownload() {
  const btn = $('btnDownload');
  btn.disabled = true;
  $('error').textContent = '';
  try {
    const zip = await downloadAll(db, (done, total) => {
      $('bar').style.width = (done / total * 100) + '%';
      $('progressText').textContent = mb(done) + ' من ' + mb(total);
    });
    $('progressText').textContent = 'جاري فك الصفحات…';
    await unzipToStore(db, zip, (done, total) => {
      $('bar').style.width = (done / total * 100) + '%';
      $('progressText').textContent = done + ' من ' + total + ' صفحة';
    });
    await idbPut(db, 'meta', 'ready', true);
    $('empty').classList.add('hidden');
    $('page').style.display = '';
    $('actionbar').classList.remove('hidden');
    await showPage(db, 1);
  } catch (e) {
    $('error').textContent = 'التنزيل وقف: ' + e.message + ' — اضغط تاني، بيتابع من حيث وقف.';
    btn.disabled = false;
  }
}
function mb(b) { return Math.round(b / 1048576) + ' ميجا'; }

boot();
