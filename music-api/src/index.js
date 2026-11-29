const APP_NAME = "ZORFLY";
const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "public, max-age=60",
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, OPTIONS",
  "access-control-allow-headers": "Content-Type"
};

function response(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}
function clean(value) {
  return String(value ?? "").replace(/<[^>]*>/g, "").trim();
}
function keyPart(value) {
  return clean(value).normalize("NFKD").replace(/[\u0300-\u036f]/g, "")
    .toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
}
function normalize(track) {
  const title = clean(track.title || track.name || "Unknown title");
  const artist = clean(track.artist || track.artistName || track.user?.name || "Unknown artist");
  const duration = Number(track.duration || track.trackTimeMillis / 1000 || 0);
  return {
    id: String(track.id || track.trackId || track.url || crypto.randomUUID()),
    title, artist,
    album: clean(track.album || track.collectionName || ""),
    artwork: track.artwork || track.artworkUrl100 || track.coverart || "",
    duration,
    isrc: clean(track.isrc || "").toUpperCase(),
    source: track.source || "unknown",
    streamUrl: track.streamUrl || track.previewUrl || "",
    streamType: track.streamType || (track.previewUrl ? "preview" : (track.streamUrl ? "stream" : "metadata")),
    externalUrl: track.externalUrl || track.trackViewUrl || "",
    explicit: Boolean(track.explicit)
  };
}
function dedupe(items) {
  const seen = new Map();
  for (const raw of items) {
    const t = normalize(raw);
    const identity = t.isrc
      ? "isrc:" + t.isrc
      : "name:" + keyPart(t.title) + "|" + keyPart(t.artist);
    const existing = seen.get(identity);
    if (!existing) { seen.set(identity, t); continue; }
    // Prefer a playable full track over a preview, then a result with artwork.
    const score = x => (x.streamType === "stream" ? 4 : x.streamUrl ? 2 : 0) + (x.artwork ? 1 : 0);
    if (score(t) > score(existing)) seen.set(identity, t);
  }
  return [...seen.values()];
}
async function json(url, init = {}) {
  const res = await fetch(url, { ...init, headers: { "user-agent": "ZORFLY/1.0 (music discovery)", ...(init.headers || {}) } });
  if (!res.ok) throw new Error("Provider HTTP " + res.status);
  return res.json();
}
async function audiusSearch(q) {
  const data = await json("https://api.audius.co/v1/tracks/search?query=" + encodeURIComponent(q) + "&limit=25&app_name=ZORFLY");
  return (data.data || []).map(x => ({
    id: "audius-" + x.id, title: x.title, artist: x.user?.name,
    artwork: x.artwork?.["480x480"] || x.artwork?.["150x150"],
    duration: x.duration, source: "Audius",
    streamUrl: "https://api.audius.co/v1/tracks/" + encodeURIComponent(x.id) + "/stream?app_name=ZORFLY",
    streamType: "stream", externalUrl: "https://audius.co"
  }));
}
async function itunesSearch(q, country) {
  const data = await json("https://itunes.apple.com/search?term=" + encodeURIComponent(q) + "&entity=song&limit=25&country=" + encodeURIComponent(country));
  return (data.results || []).map(x => ({
    id: "itunes-" + x.trackId, title: x.trackName, artist: x.artistName,
    album: x.collectionName, artwork: x.artworkUrl100?.replace("100x100", "600x600"),
    duration: (x.trackTimeMillis || 0) / 1000, source: "iTunes",
    isrc: x.isrc, previewUrl: x.previewUrl || "", streamType: "preview",
    externalUrl: x.trackViewUrl || "", explicit: x.trackExplicitness === "explicit"
  }));
}
async function deezerSearch(q) {
  try {
    const data = await json("https://api.deezer.com/search?q=" + encodeURIComponent(q) + "&limit=25");
    return (data.data || []).map(x => ({
      id: "deezer-" + x.id, title: x.title, artist: x.artist?.name,
      album: x.album?.title, artwork: x.album?.cover_xl || x.album?.cover_big,
      duration: x.duration, source: "Deezer", previewUrl: x.preview || "",
      streamType: "preview", externalUrl: x.link || ""
    }));
  } catch { return []; }
}
async function audiusTrending() {
  const data = await json("https://api.audius.co/v1/tracks/trending?limit=25&app_name=ZORFLY");
  return (data.data || []).map(x => ({
    id: "audius-" + x.id, title: x.title, artist: x.user?.name,
    artwork: x.artwork?.["480x480"] || x.artwork?.["150x150"],
    duration: x.duration, source: "Audius",
    streamUrl: "https://api.audius.co/v1/tracks/" + encodeURIComponent(x.id) + "/stream?app_name=ZORFLY",
    streamType: "stream", externalUrl: "https://audius.co"
  }));
}
async function itunesTrending(country) {
  const data = await json("https://rss.applemarketingtools.com/api/v2/" + encodeURIComponent(country) + "/music/most-played/50/songs.json");
  return (data.feed?.results || []).map(x => ({
    id: "itunes-" + x.id, title: x.name, artist: x.artistName,
    album: x.collectionName, artwork: x.artworkUrl100?.replace("100x100", "600x600"),
    source: "iTunes Charts", externalUrl: x.url
  }));
}
export default {
  async fetch(request) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, { headers: JSON_HEADERS });
    if (url.pathname === "/health") return response({ ok: true, service: "ZORFLY MUSIC API", version: "1.0.0" });
    const country = /^[a-z]{2}$/i.test(url.searchParams.get("country") || "") ? url.searchParams.get("country").toLowerCase() : "id";
    try {
      if (url.pathname === "/search") {
        const q = (url.searchParams.get("q") || "").trim();
        if (q.length < 2) return response({ error: "Masukkan minimal 2 karakter." }, 400);
        const results = await Promise.allSettled([audiusSearch(q), itunesSearch(q, country), deezerSearch(q)]);
        const tracks = results.flatMap(r => r.status === "fulfilled" ? r.value : []);
        return response({ ok: true, query: q, country, results: dedupe(tracks), providers: {
          audius: results[0].status === "fulfilled",
          itunes: results[1].status === "fulfilled",
          deezer: results[2].status === "fulfilled"
        }});
      }
      if (url.pathname === "/trending") {
        const results = await Promise.allSettled([audiusTrending(), itunesTrending(country)]);
        const tracks = results.flatMap(r => r.status === "fulfilled" ? r.value : []);
        return response({ ok: true, country, results: dedupe(tracks), providers: {
          audius: results[0].status === "fulfilled",
          itunesCharts: results[1].status === "fulfilled"
        }});
      }
      return response({ error: "Endpoint tidak ditemukan. Gunakan /health, /search, atau /trending." }, 404);
    } catch (error) {
      return response({ ok: false, error: "Semua sumber musik sedang tidak tersedia.", detail: String(error?.message || error) }, 502);
    }
  }
};