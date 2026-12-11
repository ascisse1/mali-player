"""Faux serveur Xtream Codes pour les essais locaux d'Alpha Player (aucune donnée réelle).

Usage : python fake_xtream.py [port]   — identifiants : test / test
Sert un petit catalogue (chaînes, films, séries, guide) et renvoie les fichiers de testdata/audio.
"""
import base64, json, os, sys, time
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from urllib.parse import urlparse, parse_qs

ROOT = os.path.dirname(os.path.abspath(__file__))
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8899
NOW = int(time.time())
GENRES = ["Action", "Comédie", "Drame", "Animation", "Documentaire", "Thriller"]
LIVE = [("ac3", "Son AC3"), ("eac3", "Son EAC3"), ("mp2", "Son MP2"), ("aac", "Son AAC")]


def b64(s):
    return base64.b64encode(s.encode()).decode()


def poster(kind, n):
    return f"http://10.0.2.2:{PORT}/posters/{kind}{n % 12}.png"


def movies():
    out = []
    actors = ["Awa Diarra", "Moussa Traoré", "Omar Sy", "Aïssa Maïga"]
    for i in range(1, 73):
        year = 2000 + i % 25
        # Année dans le titre pour un film sur deux, dans un champ dédié pour les autres ; « VF » dans un titre sur neuf.
        name = f"Film {i:02d} — {GENRES[i % 6]}" + (f" ({year})" if i % 2 else "") + (" VF" if i % 9 == 0 else "")
        m = {"num": i, "name": name, "stream_type": "movie", "stream_id": 1000 + i,
             "stream_icon": poster("m", i), "rating": str(5 + i % 5), "added": str(NOW - i * 3600),
             "category_id": str(10 + i % 6), "container_extension": "mp4",
             "genre": f"{GENRES[i % 6]}, {GENRES[(i + 2) % 6]}", "cast": f"{actors[i % 4]}, {actors[(i + 1) % 4]}"}
        if i % 2 == 0:
            m["year"] = str(year)
        out.append(m)
    return out


def series():
    return [{"num": i, "name": f"Série {i:02d}", "series_id": 2000 + i, "cover": poster("s", i), "rating": "8",
             "last_modified": str(NOW - i * 7200), "category_id": str(20 + i % 3)} for i in range(1, 19)]


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *a, **k):
        super().__init__(*a, directory=ROOT, **k)

    def log_message(self, *a):
        pass

    def send_json(self, obj):
        body = json.dumps(obj).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        u = urlparse(self.path)
        q = {k: v[0] for k, v in parse_qs(u.query).items()}
        if u.path == "/player_api.php":
            if q.get("username") != "test" or q.get("password") != "test":
                return self.send_json({"user_info": {"auth": 0}})
            a = q.get("action")
            if a is None:
                return self.send_json({"user_info": {"auth": 1, "status": "Active", "exp_date": str(NOW + 90 * 86400),
                                                     "max_connections": "1", "allowed_output_formats": ["ts", "m3u8"]},
                                       "server_info": {"server_protocol": "http"}})
            if a == "get_live_categories":
                return self.send_json([{"category_id": "1", "category_name": "Tests audio"},
                                       {"category_id": "2", "category_name": "Vide"},
                                       {"category_id": "3", "category_name": "FR | SPORTS"}])
            if a == "get_live_streams":
                return self.send_json([{"num": i + 1, "name": n, "stream_id": i + 1, "stream_icon": "", "category_id": "1",
                                        "epg_channel_id": k} for i, (k, n) in enumerate(LIVE)] +
                                      [{"num": 5, "name": "Chaîne absente", "stream_id": 404, "category_id": "1"},
                                       # Chaînes de sport (mêmes fichiers d'essai) ; la première annonce 3 jours d'archives.
                                       {"num": 6, "name": "Stade 1", "stream_id": 3, "category_id": "3", "tv_archive": 1, "tv_archive_duration": "3"},
                                       {"num": 7, "name": "Stade 2", "stream_id": 4, "category_id": "3"}])
            if a == "get_vod_categories":
                return self.send_json([{"category_id": str(10 + i), "category_name": ("FR | " if i < 3 else "EN | ") + g}
                                       for i, g in enumerate(GENRES)])
            if a == "get_vod_streams":
                return self.send_json(movies())
            if a == "get_series_categories":
                return self.send_json([{"category_id": str(20 + i), "category_name": n} for i, n in enumerate(["Séries FR", "Séries US", "Mangas"])])
            if a == "get_series":
                return self.send_json(series())
            if a == "get_vod_info":
                i = int(q.get("vod_id", "0")) - 1000
                return self.send_json({"info": {"plot": f"Résumé du film {i} : une histoire de test assez longue pour occuper plusieurs lignes à l'écran de la fiche détaillée.",
                                                "genre": GENRES[i % 6], "cast": "Awa Diarra, Moussa Traoré", "director": "Fatou Keita",
                                                "releasedate": f"{2010 + i % 14}-03-01", "rating": str(5 + i % 5), "duration_secs": 600,
                                                "backdrop_path": [poster("m", i)],
                                                "youtube_trailer": "dQw4w9WgXcQ" if i % 2 else ""}, "movie_data": {"stream_id": 1000 + i}})
            if a == "get_series_info":
                sid = int(q.get("series_id", "0"))
                eps = {}
                for s in (1, 2):
                    eps[str(s)] = [{"id": str(sid * 100 + s * 10 + e), "episode_num": e, "title": f"Épisode {e}", "season": s,
                                    "container_extension": "mp4",
                                    "info": {"duration_secs": 600, "plot": f"Saison {s}, épisode {e}.", "movie_image": poster("s", e)}}
                                   for e in range(1, 5)]
                return self.send_json({"info": {"name": f"Série {sid - 2000:02d}", "plot": "Une série de test en deux saisons.", "cover": poster("s", sid),
                                                "genre": "Drame", "releaseDate": "2022-09-10", "rating": "8", "backdrop_path": [poster("s", sid)]},
                                       "episodes": eps})
            if a == "get_short_epg":
                start = NOW - 1200
                return self.send_json({"epg_listings": [
                    {"id": str(k), "title": b64(f"Émission {k + 1}"), "description": b64("Description de test"),
                     "start_timestamp": str(start + k * 3600), "stop_timestamp": str(start + (k + 1) * 3600)} for k in range(4)]})
            return self.send_json([])
        parts = u.path.strip("/").split("/")
        if len(parts) == 4 and parts[0] in ("live", "movie", "series"):
            name = parts[3].split(".")[0]
            if parts[0] == "live":
                idx = int(name) - 1
                if not 0 <= idx < len(LIVE):
                    return self.send_error(404)
                self.path = f"/audio/{LIVE[idx][0]}.ts"
            else:
                # Films d'essai de la stabilité : 1071 devient très lent après 3 Mo, 1072 se fige après 3 Mo.
                mode = {"1071": "slow", "1072": "frozen"}.get(name)
                return self.send_file_range(os.path.join(os.path.dirname(os.path.abspath(__file__)), "audio", "film.mp4"), mode)
        return super().do_GET()

    def send_file_range(self, path, mode=None):
        """Fichier vidéo avec prise en charge de l'en-tête Range (avance et retour rapides)."""
        size = os.path.getsize(path)
        start, end = 0, size - 1
        rng = self.headers.get("Range", "")
        partial = rng.startswith("bytes=")
        if partial:
            a, _, b = rng[6:].partition("-")
            start = int(a) if a else 0
            end = int(b) if b else size - 1
            if start >= size:
                self.send_response(416)
                self.send_header("Content-Range", f"bytes */{size}")
                self.end_headers()
                return
        self.send_response(206 if partial else 200)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(end - start + 1))
        if partial:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.end_headers()
        try:
            with open(path, "rb") as f:
                f.seek(start)
                left = end - start + 1
                while left > 0:
                    limited = mode is not None and f.tell() >= 3_000_000
                    if limited and mode == "frozen":
                        time.sleep(600)
                        break
                    # « slow » : 8 ko/s, bien en dessous du débit du film (environ 54 ko/s).
                    chunk = f.read(min(2048 if limited else 65536, left))
                    if not chunk:
                        break
                    if limited:
                        time.sleep(0.25)
                    self.wfile.write(chunk)
                    self.wfile.flush()
                    left -= len(chunk)
        except (ConnectionError, OSError):
            pass


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
