package com.example.data.lan

/**
 * Self-contained responsive live chord viewer served directly over local Wi-Fi/hotspot.
 * Allows any device with a browser (including iOS/iPad/laptop) to follow the Moderator in real time.
 */
object LanWebViewerHtml {
    fun build(): String = """
<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>Acordes Alabanza · En vivo</title>
<style>
  :root {
    --bg: #0f1419;
    --surface: #182029;
    --surface2: #222d39;
    --text: #eef2f6;
    --muted: #98a6b5;
    --accent: #4db6ac;
    --chord: #80cbc4;
    --border: #2c3947;
    --danger: #ef5350;
  }
  @media (prefers-color-scheme: light) {
    :root {
      --bg: #f6f8fa;
      --surface: #ffffff;
      --surface2: #edf2f6;
      --text: #151c24;
      --muted: #5a6875;
      --accent: #00796b;
      --chord: #00695c;
      --border: #d8e0e8;
      --danger: #c62828;
    }
  }
  * { box-sizing: border-box; }
  body {
    margin: 0;
    background: var(--bg);
    color: var(--text);
    font-family: system-ui, -apple-system, Roboto, sans-serif;
    padding: 12px 14px 48px;
  }
  header {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding: 12px 14px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 16px;
    margin-bottom: 12px;
  }
  .badge {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    font-weight: 700;
    padding: 4px 10px;
    border-radius: 999px;
    background: var(--surface2);
    color: var(--accent);
  }
  .dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    background: var(--accent);
  }
  .dot.off { background: var(--danger); }
  .card {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 16px;
    padding: 16px;
    margin-bottom: 12px;
  }
  h1 { font-size: 20px; margin: 0 0 4px; }
  .meta { color: var(--muted); font-size: 13px; margin-bottom: 10px; }
  .key-pill {
    display: inline-block;
    font-weight: 800;
    color: var(--bg);
    background: var(--accent);
    padding: 4px 12px;
    border-radius: 999px;
    font-size: 15px;
    margin-right: 8px;
  }
  .controls { display: flex; gap: 6px; align-items: center; }
  button {
    border: 1px solid var(--border);
    background: var(--surface2);
    color: var(--text);
    border-radius: 10px;
    padding: 8px 12px;
    font-size: 14px;
    font-weight: 600;
    cursor: pointer;
  }
  button.primary {
    background: var(--accent);
    color: #fff;
    border-color: var(--accent);
  }
  pre {
    margin: 0;
    font-family: ui-monospace, "JetBrains Mono", Menlo, monospace;
    font-size: 16px;
    line-height: 1.55;
    white-space: pre-wrap;
    word-break: break-word;
    color: var(--text);
  }
  .section { color: var(--accent); font-weight: 700; display: inline-block; margin-top: 8px; }
  .chord { color: var(--chord); font-weight: 700; }
  .song-item {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 12px 10px;
    border-bottom: 1px solid var(--border);
    cursor: pointer;
  }
  .song-item:last-child { border-bottom: none; }
  .song-title { font-weight: 600; }
  .hidden { display: none !important; }
  input {
    padding: 10px 12px;
    border-radius: 10px;
    border: 1px solid var(--border);
    background: var(--surface2);
    color: var(--text);
    font-size: 16px;
    width: 140px;
  }
</style>
</head>
<body>
<header>
  <div>
    <div id="roomName" style="font-weight:800;font-size:16px">Sala Wi-Fi</div>
    <div id="modName" style="font-size:12px;color:var(--muted)">Conectando...</div>
  </div>
  <div class="controls">
    <span class="badge"><span id="dot" class="dot off"></span><span id="status">Conectando</span></span>
    <button onclick="zoom(-1)" aria-label="Reducir letra">A-</button>
    <button onclick="zoom(1)" aria-label="Aumentar letra">A+</button>
    <button id="listBtn" onclick="toggleList()">Lista</button>
  </div>
</header>

<div id="pinBox" class="card hidden">
  <h1 style="font-size:17px">Ingresa el PIN de la sala</h1>
  <div class="meta">El moderador muestra este PIN en su pantalla.</div>
  <div style="display:flex;gap:8px;align-items:center">
    <input id="pinInput" inputmode="numeric" placeholder="Ej. 1234" maxlength="8">
    <button class="primary" onclick="applyPin()">Entrar</button>
  </div>
  <div id="pinErr" style="color:var(--danger);font-size:13px;margin-top:8px"></div>
</div>

<div id="songCard" class="card">
  <div id="liveTag" class="meta">Esperando canción del moderador…</div>
  <h1 id="songTitle">En espera</h1>
  <div id="songMeta" class="meta"></div>
  <div id="keyRow" style="margin-bottom:14px"></div>
  <pre id="chart"></pre>
</div>

<div id="listCard" class="card hidden">
  <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px">
    <strong id="listHeader">Repertorio del moderador</strong>
    <button id="followBtn" class="primary hidden" onclick="followLive()">Volver en vivo</button>
  </div>
  <div id="songsList"></div>
</div>

<script>
const params = new URLSearchParams(location.search);
let pin = params.get('pin') || localStorage.getItem('acordes_pin') || '';
let fontSize = parseInt(localStorage.getItem('acordes_font') || '16', 10);
let latestSnapshot = null;
let manualSong = null;
let es = null;

function esc(s) {
  return String(s || '').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');
}

function formatChart(text) {
  return esc(text).split('\n').map(line => {
    const t = line.trim();
    if (/^\*[^*].*\*$/.test(t) || /^\*\*.*\*\*$/.test(t)) {
      return '<span class="section">' + esc(t.replace(/\*/g,'')) + '</span>';
    }
    return line;
  }).join('\n');
}

function zoom(delta) {
  fontSize = Math.min(30, Math.max(12, fontSize + delta * 2));
  localStorage.setItem('acordes_font', String(fontSize));
  document.getElementById('chart').style.fontSize = fontSize + 'px';
}

function applyPin() {
  pin = document.getElementById('pinInput').value.trim();
  localStorage.setItem('acordes_pin', pin);
  document.getElementById('pinErr').textContent = '';
  connect();
}

function toggleList() {
  document.getElementById('listCard').classList.toggle('hidden');
}

function followLive() {
  manualSong = null;
  document.getElementById('followBtn').classList.add('hidden');
  render();
}

async function openSong(id) {
  const q = pin ? '?pin=' + encodeURIComponent(pin) : '';
  const res = await fetch('/api/song/' + encodeURIComponent(id) + q);
  if (!res.ok) return;
  manualSong = await res.json();
  document.getElementById('followBtn').classList.remove('hidden');
  document.getElementById('listCard').classList.add('hidden');
  render();
}

function render() {
  if (!latestSnapshot) return;
  document.getElementById('roomName').textContent = latestSnapshot.roomName || 'Sala Wi-Fi';
  document.getElementById('modName').textContent = 'Moderador: ' + (latestSnapshot.moderatorName || '');
  const listEl = document.getElementById('songsList');
  listEl.innerHTML = (latestSnapshot.songs || []).map(s =>
    '<div class="song-item" onclick="openSong(\'' + esc(s.id) + '\')">' +
      '<div><div class="song-title">' + esc(s.title) + '</div>' +
      '<div class="meta" style="margin:0">' + esc(s.artist || s.timeSignature) + '</div></div>' +
      '<span class="key-pill">' + esc(s.originalKey) + '</span>' +
    '</div>'
  ).join('') || '<div class="meta">Sin canciones compartidas.</div>';
  document.getElementById('listHeader').textContent = 'Repertorio (' + (latestSnapshot.songs || []).length + ')';

  const song = manualSong || latestSnapshot.activeSong;
  if (!song) {
    document.getElementById('liveTag').textContent = 'Conectado · Esperando que el moderador abra una canción…';
    document.getElementById('songTitle').textContent = 'En espera';
    document.getElementById('songMeta').textContent = 'También puedes pulsar «Lista» para leer el repertorio.';
    document.getElementById('keyRow').innerHTML = '';
    document.getElementById('chart').textContent = '';
    return;
  }
  document.getElementById('liveTag').textContent = manualSong ? 'Vista manual (solo lectura)' : '● EN VIVO · Siguiendo al moderador';
  document.getElementById('songTitle').textContent = song.title;
  document.getElementById('songMeta').textContent = [song.artist, song.timeSignature, song.tempoBpm > 0 ? song.tempoBpm + ' BPM' : ''].filter(Boolean).join(' · ');
  const key = manualSong ? song.originalKey : song.currentKey;
  document.getElementById('keyRow').innerHTML = '<span class="key-pill">Tono: ' + esc(key) + '</span>' +
    (!manualSong && song.semitones !== 0 ? '<span class="meta">(original: ' + esc(song.originalKey) + ')</span>' : '');
  const content = manualSong ? song.content : song.transposedContent;
  const chart = document.getElementById('chart');
  chart.style.fontSize = fontSize + 'px';
  chart.innerHTML = formatChart(content);
}

function setStatus(ok, text) {
  document.getElementById('dot').className = ok ? 'dot' : 'dot off';
  document.getElementById('status').textContent = text;
}

async function connect() {
  if (es) { es.close(); es = null; }
  const q = pin ? '?pin=' + encodeURIComponent(pin) : '';
  try {
    const res = await fetch('/api/state' + q);
    if (res.status === 401) {
      setStatus(false, 'PIN');
      document.getElementById('pinBox').classList.remove('hidden');
      document.getElementById('pinErr').textContent = pin ? 'PIN incorrecto.' : '';
      return;
    }
    if (!res.ok) throw new Error('HTTP ' + res.status);
    document.getElementById('pinBox').classList.add('hidden');
    latestSnapshot = await res.json();
    setStatus(true, 'En vivo');
    render();
  } catch (e) {
    setStatus(false, 'Reconectando');
    setTimeout(connect, 2500);
    return;
  }

  es = new EventSource('/api/events' + q);
  es.addEventListener('snapshot', ev => {
    try {
      latestSnapshot = JSON.parse(ev.data);
      setStatus(true, 'En vivo');
      render();
    } catch (_) {}
  });
  es.onerror = () => {
    setStatus(false, 'Reconectando');
  };
}

connect();
</script>
</body>
</html>
""".trimIndent()
}
