"""Collega Explorator all'estrattore di UniDown (android_extractor.py, usato senza modifiche).

ponte.py versioni | analizza LINK | instagram LINK FILE | scarica FILE
Ogni riga scritta sull'uscita è un oggetto JSON; tutto il resto va sull'uscita degli errori.
"""
import json
import os
import sys
import time

uscita = sys.stdout
sys.stdout = sys.stderr


def di(oggetto):
    uscita.write(json.dumps(oggetto) + "\n")
    uscita.flush()


def sistema(i):
    """Prepara i formati per l'estrattore, che scarta quelli senza codec dichiarati e propone unioni che Android non sa fare."""
    for e in i.get("entries") or []:
        if isinstance(e, dict):
            sistema(e)

    def c_e(x):
        return x and x != "none"

    formati = i.get("formats") or []
    for f in formati:
        # Codec non dichiarati in un MP4 intero (Instagram, X): sono H.264 e AAC. "none" vuol dire che manca davvero.
        if f.get("ext") == "mp4" and str(f.get("protocol") or "").startswith("http") and not f.get("vcodec") and not c_e(f.get("acodec")):
            f["vcodec"] = "h264"
            f["acodec"] = f.get("acodec") or "aac"
    if any(c_e(f.get("acodec")) for f in formati):
        # VP9 e AV1 da unire all'audio in un MP4: Android non lo fa.
        def difficile(f):
            return f.get("ext") == "mp4" and str(f.get("vcodec")).startswith(("vp", "av01")) and not c_e(f.get("acodec"))

        if any(c_e(f.get("vcodec")) and not difficile(f) for f in formati):
            i["formats"] = [f for f in formati if not difficile(f)]


def muti(dati):
    """Un video che non ha audio da nessuna parte è già completo."""
    for x in [dati, *(dati.get("items") or [])]:
        formati = x.get("formats") or []
        if formati and all(f["category"] == "video_only" for f in formati):
            for f in formati:
                f["category"] = "video_audio"


def prepara_ytdlp():
    """YouTube richiede un motore JavaScript: l'estrattore non lo sa, lo si aggiunge a ogni uso di yt-dlp."""
    import yt_dlp

    js = os.environ.get("EXPLORATOR_JS")
    originale = yt_dlp.YoutubeDL.__init__

    def nuovo(self, params=None, *a, **k):
        params = dict(params or {})
        params.setdefault("cachedir", False)
        if js:
            params.setdefault("js_runtimes", {"quickjs": {"path": js}})
        originale(self, params, *a, **k)

    yt_dlp.YoutubeDL.__init__ = nuovo
    estrai = yt_dlp.YoutubeDL.extract_info

    def estrai_e_sistema(self, url, download=True, *a, **k):
        i = estrai(self, url, download, *a, **k)
        if i and not download:
            sistema(i)
        return i

    yt_dlp.YoutubeDL.extract_info = estrai_e_sistema
    return yt_dlp


def scegli(formati, altezza, audio, mp3=False):
    """Il migliore entro [altezza]; i formati arrivano già ordinati dal migliore. Per un MP3 va bene anche l'audio di un video."""
    if audio:
        solo = [f for f in formati if f["category"] == "audio"]
        if solo or not mp3:
            return next((f for f in solo if f["ext"] == "m4a"), solo[0] if solo else None)
        interi = [f for f in formati if f["has_audio"]]
        return interi[-1] if interi else None
    video = [f for f in formati if f["category"] == "video_audio"]
    entro = [f for f in video if (f["height"] or 0) <= altezza] if altezza else video
    return entro[0] if entro else video[-1] if video else None


def analizza(link):
    import android_extractor

    yt_dlp = prepara_ytdlp()
    r = json.loads(android_extractor.analyze_url_json(link))
    dati = r.get("data") or {}
    muti(dati)
    if not r.get("ok") or dati.get("is_collection") or dati.get("formats"):
        return r
    # Riconosciuto ma senza formati: può essere un'immagine, o un sito che non dichiara i codec.
    try:
        altro = android_extractor._try_gallery_dl(link)
        if altro:
            return {"ok": True, "data": altro}
    except Exception as e:
        print("gallery-dl", repr(e))
    try:
        with yt_dlp.YoutubeDL({"quiet": True, "noplaylist": True, "format": "b/bv*/ba"}) as y:
            i = y.extract_info(link, download=False)
        if i and i.get("url"):
            dati["formats"] = [android_extractor._build_format_entry(
                format_id=i["format_id"], ext=i.get("ext") or "mp4", quality_label="", category="original",
                filesize_bytes=i.get("filesize"), media_url=i["url"],
            )]
            return r
    except Exception as e:
        print("yt-dlp", repr(e))
    return {"ok": False, "fallback_direct": True, "error": "nessun formato"}


def brano(i):
    """Per le etichette di un MP3."""
    def uno(*nomi):
        for n in nomi:
            v = i.get(n)
            if v:
                return ", ".join(map(str, v)) if isinstance(v, list) else str(v)
        return None

    # I canali automatici di YouTube Music si chiamano "Artista - Topic".
    artista = uno("artists", "artist", "creator", "uploader", "channel")
    return {
        # Senza un sito riconosciuto il titolo è il nome del file: quello dell'elenco è migliore.
        "titolo": None if i.get("extractor_key") == "Generic" else uno("track", "title"),
        "artista": artista.removesuffix(" - Topic") if artista else None,
        "album": uno("album"),
        "copertina": uno("thumbnail"),
    }


def scarica(r):
    yt_dlp = prepara_ytdlp()
    if r.get("formato"):
        try:
            return prendi(yt_dlp, r, r["formato"], r.get("unione"), r.get("estensione"))
        except yt_dlp.utils.DownloadError as e:
            if "Requested format is not available" not in str(e):
                raise
            # Tra la ricerca e lo scaricamento il sito ha cambiato i formati: si prende il più vicino.
    import android_extractor

    dati = android_extractor._try_ytdlp(r["link"], allow_generic=True) or {}
    muti(dati)
    formati = [f for f in dati.get("formats") or [] if not r.get("estensione") or f["ext"] == r["estensione"]]
    f = scegli(formati, r.get("altezza"), r.get("audio"), r.get("mp3"))
    if f is None:
        raise RuntimeError("nessun formato adatto")
    prendi(yt_dlp, r, f["format_id"], f["mux_format"], f["ext"])


def prendi(yt_dlp, r, formato, unione, estensione):
    # Separati da virgola: video e audio restano due file, li unisce Android.
    parti = formato.split("+") if unione else [formato]
    fatti, finiti, ultimo = {}, [], 0.0

    def avanza(d):
        nonlocal ultimo
        nome = d.get("filename") or ""
        fatti[nome] = d.get("downloaded_bytes") or d.get("total_bytes") or fatti.get(nome, 0)
        if d["status"] == "finished":
            finiti.append(nome)
        ora = time.monotonic()
        if ora - ultimo > 0.3 or d["status"] == "finished":
            ultimo = ora
            di({"fatti": sum(fatti.values())})

    opzioni = {
        "format": ",".join(parti),
        "outtmpl": {"default": os.path.join(r["cartella"], "%(format_id)s.%(ext)s")},
        "restrictfilenames": True,
        "noplaylist": True,
        "quiet": True,
        "noprogress": True,
        "continuedl": True,
        "concurrent_fragment_downloads": 4,
        "retries": 10,
        "fragment_retries": 10,
        "retry_sleep_functions": {"http": lambda n: min(2**n, 20), "fragment": lambda n: min(2**n, 20)},
        "socket_timeout": 20,
        "fixup": "never",
        "progress_hooks": [avanza],
    }
    with yt_dlp.YoutubeDL(opzioni) as y:
        i = y.extract_info(r["link"], download=True) or {}
    if len(set(finiti)) != len(parti):
        raise RuntimeError("file mancante")
    di({"file": list(dict.fromkeys(finiti)), "unione": unione, "estensione": estensione, "brano": brano(i)})


def versioni():
    r = {}
    for nome, modulo in (("yt-dlp", "yt_dlp.version"), ("gallery-dl", "gallery_dl.version")):
        try:
            r[nome] = str(__import__(modulo, fromlist=["__version__"]).__version__)
        except Exception as e:
            r[nome] = None
            print(nome, repr(e))
    return r


def main():
    comando, resto = sys.argv[1], sys.argv[2:]
    if comando == "versioni":
        # Un pacchetto rovinato può avere una versione e non partire.
        if "yt" in resto:
            prepara_ytdlp().YoutubeDL({"quiet": True}).close()
        if "gallery" in resto:
            import gallery_dl.extractor
            import gallery_dl.job  # noqa: F401

            gallery_dl.extractor.find("https://imgur.com/a/abcdefg")
        di(versioni())
    elif comando == "scarica":
        with open(resto[0], encoding="utf-8") as f:
            scarica(json.load(f))
    elif comando == "analizza":
        di(analizza(resto[0]))
    elif comando == "instagram":
        import android_extractor

        with open(resto[1], encoding="utf-8") as f:
            di(json.loads(android_extractor.parse_instagram_webview_payload_json(resto[0], f.read())))


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        di({"errore": str(e) or repr(e)})
        sys.exit(1)
