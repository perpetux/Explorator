"""Prova «Scarica da link» su un emulatore, con siti veri: file diretto, galleria, video.
Uso: python3 prove/link.py APK CARTELLA_SCHERMATE"""
from aiuti import *

PKG = 'com.perpetux.explorator'
R = '/sdcard/Download/link'


def condividi(link):
    sh(f"am start -n {PKG}/.salva.SalvaActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '{link}' --es cartella {R}")


def aspetta(testo, attesa):
    """Vero se [testo] compare; la prima volta Python si estrae e i motori si aggiornano."""
    fine_ = time.time() + attesa
    while time.time() < fine_:
        if any(testo in x for x, _, _ in nodi()):
            return True
        time.sleep(1)
    print('Sullo schermo:', [(x or d) for x, d, _ in nodi() if x or d])
    print(adb('logcat', '-d', '-s', 'Motori:W').decode('utf8', 'replace')[-5000:])
    return False


print(adb('install', '-r', APK).decode())
sh(f'appops set {PKG} MANAGE_EXTERNAL_STORAGE allow; pm grant {PKG} android.permission.POST_NOTIFICATIONS')
sh(f'rm -rf {R}; mkdir -p {R}; wm user-rotation lock 0; cmd uimode night no; cmd locale set-app-locales {PKG} --locales en-US')
adb('logcat', '-c')

condividi('https://raw.githubusercontent.com/perpetux/Explorator/main/LICENSE')
time.sleep(5)
foto('70-link-diretto')
tocca('Save')
controlla('file diretto', f'ls {R} | grep -c LICENSE', '1', attesa=40)

condividi('https://commons.wikimedia.org/wiki/File:Example.jpg')
esiti.append(aspetta('4/4', 180))
print('OK ' if esiti[-1] else 'NO ', 'galleria letta (Python, yt-dlp e gallery-dl)', flush=True)
foto('71-link-galleria')
if esiti[-1]:
    tocca('Save')
    controlla('galleria scaricata', f'find {R} -name "*.jpg" | wc -l', '4', attesa=90)
sh('input keyevent 4; input keyevent 4')

# Video e audio separati: li scarica yt-dlp e li unisce Android
condividi('https://storage.googleapis.com/shaka-demo-assets/angel-one/dash.mpd')
esiti.append(aspetta('576p', 90))
print('OK ' if esiti[-1] else 'NO ', 'qualità di un video', flush=True)
foto('72-link-qualita')
if esiti[-1]:
    tocca('Save')
    controlla('video scaricato', f'find {R} -name "dash.mp4" | wc -l', '1', attesa=180)
    adb('pull', f'{R}/dash.mp4', f'{FOTO}/dash.mp4')
    p = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_type:format=duration', '-of', 'csv=p=0', f'{FOTO}/dash.mp4'], capture_output=True, text=True)
    tipi = p.stdout.split()
    esiti.append('video' in tipi and 'audio' in tipi and any(x[0].isdigit() and 50 < float(x) < 70 for x in tipi))
    print('OK ' if esiti[-1] else 'NO ', 'video e audio nello stesso file', tipi, p.stderr[:300], flush=True)
sh('input keyevent 4; input keyevent 4')

# Come i reel recenti: la qualità più alta è VP9 in un MP4, che Android non sa unire all'audio. Va scelta quella che si può unire.
import hashlib, http.server, json, re, tempfile, threading
sito = tempfile.mkdtemp()
def crea(nome, *video):
    os.makedirs(f'{sito}/{nome}')
    v = [x for i, (codec, alto) in enumerate(video) for x in ('-map', '0:v', f'-c:v:{i}', codec, f'-filter:v:{i}', f'scale=-2:{alto}')]
    subprocess.run(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'testsrc=s=640x480:d=6:r=24', '-f', 'lavfi', '-i', 'sine=d=6', *v, '-map', '1:a', '-c:a', 'aac',
                    '-pix_fmt', 'yuv420p', '-dash_segment_type', 'mp4', '-f', 'dash', f'{sito}/{nome}/{nome}.mpd'], check=True)

def server_lento(cartella):
    """Dà N.mp4 dal file lentoN.mp4 a circa 1 MB al secondo, anche a pezzi, e conta i byte mandati."""
    class G(http.server.BaseHTTPRequestHandler):
        def do_HEAD(self):
            self.do_GET()

        def do_GET(self):
            n = int(self.path.strip('/').split('.')[0])
            d = open(f'{cartella}/lento{n}.mp4', 'rb').read()
            m = re.match(r'bytes=(\d+)-(\d*)', self.headers.get('Range') or '')
            da, a = (int(m[1]), min(int(m[2] or len(d) - 1), len(d) - 1)) if m else (0, len(d) - 1)
            self.send_response(206 if m else 200)
            self.send_header('Content-Type', 'video/mp4')
            self.send_header('Accept-Ranges', 'bytes')
            self.send_header('ETag', f'"{n}"')
            self.send_header('Content-Length', str(a - da + 1))
            if m:
                self.send_header('Content-Range', f'bytes {da}-{a}/{len(d)}')
            self.end_headers()
            if self.command == 'HEAD':
                return
            try:
                for i in range(da, a + 1, 65536):
                    p = d[i:min(i + 65536, a + 1)]
                    self.wfile.write(p)
                    s.mandati[n] = s.mandati.get(n, 0) + len(p)
                    time.sleep(0.06)
            except OSError:
                pass

        def log_message(self, *a):
            pass
    s = http.server.ThreadingHTTPServer(('0.0.0.0', 8124), G)
    s.mandati = {}
    threading.Thread(target=s.serve_forever, daemon=True).start()
    return s


crea('misto', ('libvpx-vp9', 480), ('libx264', 240))
crea('soloVp9', ('libvpx-vp9', 480))
servizio = subprocess.Popen([sys.executable, '-m', 'http.server', '8123', '-d', sito], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
try:
    condividi('http://10.0.2.2:8123/misto/misto.mpd')
    esiti.append(aspetta('240p', 90))
    print('OK ' if esiti[-1] else 'NO ', 'qualità che Android sa unire', flush=True)
    if esiti[-1]:
        tocca('Save')
        controlla('video misto scaricato', f'find {R} -name "misto.mp4" -size +10k | wc -l', '1', attesa=90)
    sh('input keyevent 4; input keyevent 4')
    # MP3: un brano solo, poi un elenco intero nella sua cartella
    def tocca_menu(contiene, voce):
        # Il foglio può essere ancora quello di prima, che si sta chiudendo.
        for _ in range(20):
            x = next((t for t, _, _ in nodi() if contiene in t), None)
            if x:
                break
            time.sleep(1)
        else:
            raise SystemExit(f'NO  non trovo "{contiene}"')
        tocca(x)
        tocca(voce)
    def guarda_mp3(nome, file, secondi, titolo):
        adb('pull', file, f'{FOTO}/{nome}.mp3')
        p = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_name:format=duration:format_tags', '-of', 'json', f'{FOTO}/{nome}.mp3'], capture_output=True, text=True)
        d = json.loads(p.stdout or '{}')
        f = d.get('format', {})
        esiti.append(d.get('streams', [{}])[0].get('codec_name') == 'mp3' and abs(float(f.get('duration', 0)) - secondi) < 1 and f.get('tags', {}).get('title') == titolo)
        print('OK ' if esiti[-1] else 'NO ', nome, json.dumps(d)[:500], p.stderr[:300], flush=True)
    condividi('http://10.0.2.2:8123/misto/misto.mpd')
    if aspetta('240p', 90):
        tocca_menu('240p', 'Audio · MP3')
        foto('75-link-mp3')
        tocca('Save')
        controlla('mp3 scaricato', f'find {R} -name "misto.mp3" -size +10k | wc -l', '1', attesa=90)
        guarda_mp3('brano', f'{R}/misto.mp3', 6, 'misto')
    sh('input keyevent 4; input keyevent 4')
    for n in (1, 2):
        subprocess.run(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'testsrc=s=320x240:d=4', '-f', 'lavfi', '-i', f'sine=f={n * 400}:d=4', '-c:v', 'libx264', '-c:a', 'aac', '-pix_fmt', 'yuv420p', f'{sito}/{n}.mp4'], check=True)
    with open(f'{sito}/feed.xml', 'w') as f:
        f.write('<?xml version="1.0"?><rss version="2.0"><channel><title>Raccolta</title>' + ''.join(
            f'<item><title>Brano {n}</title><enclosure url="http://10.0.2.2:8123/{n}.mp4" type="video/mp4"/></item>' for n in (1, 2)) + '</channel></rss>')
    condividi('http://10.0.2.2:8123/feed.xml')
    esiti.append(aspetta('2/2', 90))
    print('OK ' if esiti[-1] else 'NO ', 'elenco letto', flush=True)
    if esiti[-1]:
        tocca_menu('Best quality', 'Audio · MP3')
        foto('76-elenco-mp3')
        tocca('Save')
        controlla('elenco in mp3', f'ls {R}/Raccolta', '1 Brano 1.mp3\n2 Brano 2.mp3', attesa=120)
        sh(f'cp "{R}/Raccolta/2 Brano 2.mp3" {R}/secondo.mp3')
        guarda_mp3('dall elenco', f'{R}/secondo.mp3', 4, 'Brano 2')
    sh('input keyevent 4; input keyevent 4')
    # L'app chiusa a metà di un elenco: riaperta, finisce senza rifare ciò che è arrivato e senza doppioni.
    with open(f'{sito}/lungo.xml', 'w') as f:
        f.write('<?xml version="1.0"?><rss version="2.0"><channel><title>Lungo</title>' + ''.join(
            f'<item><title>Parte {n}</title><enclosure url="http://10.0.2.2:8124/{n}.mp4" type="video/mp4"/></item>' for n in (1, 2, 3)) + '</channel></rss>')
    for n in (1, 2, 3):
        # Video veri, allungati con un blocco «free» per durare qualche secondo.
        d = open(f'{sito}/{min(n, 2)}.mp4', 'rb').read()
        d += (12_000_000).to_bytes(4, 'big') + b'free' + os.urandom(12_000_000 - 8)
        open(f'{sito}/lento{n}.mp4', 'wb').write(d)
    lento = server_lento(sito)
    condividi('http://10.0.2.2:8123/lungo.xml')
    esiti.append(aspetta('3/3', 90))
    print('OK ' if esiti[-1] else 'NO ', 'elenco lungo letto', flush=True)
    if esiti[-1]:
        tocca('Save')
        controlla('primo arrivato', f'ls {R}/Lungo', '1 Parte 1.mp4', attesa=120)
        # Il secondo è a metà.
        fine_ = time.time() + 60
        while lento.mandati.get(2, 0) < 8_000_000 and time.time() < fine_:
            time.sleep(0.2)
        sh(f'am force-stop {PKG}')
        time.sleep(3)
        prima = dict(lento.mandati)
        print('Mandati prima della chiusura:', prima, sh(f'ls -a {R}/Lungo'), flush=True)
        lento.mandati.clear()
        sh(f'am start -n {PKG}/.MainActivity')
        time.sleep(3)
        foto('77-ripreso')
        controlla('elenco ripreso dopo la chiusura', f'ls {R}/Lungo', '1 Parte 1.mp4\n2 Parte 2.mp4\n3 Parte 3.mp4', attesa=180)
        print('Mandati dopo:', lento.mandati, flush=True)
        # Il terzo è arrivato per intero: dice quanto costa un file intero, comprese le letture per riconoscerlo.
        esiti.append(1 not in lento.mandati and lento.mandati.get(2, 0) < lento.mandati.get(3, 0) - 4_000_000)
        print('OK ' if esiti[-1] else 'NO ', 'ripreso da dove era', flush=True)
        for n in (1, 2, 3):
            esiti.append(sh(f'md5sum "{R}/Lungo/{n} Parte {n}.mp4"').split()[0] == hashlib.md5(open(f'{sito}/lento{n}.mp4', 'rb').read()).hexdigest())
            print('OK ' if esiti[-1] else 'NO ', f'parte {n} intera', flush=True)
        # Finito: riaprire non deve rifare niente.
        time.sleep(3)
        lento.mandati.clear()
        sh(f'am force-stop {PKG}; am start -n {PKG}/.MainActivity')
        time.sleep(10)
        esiti.append(not lento.mandati and len(sh(f'ls {R}/Lungo').split('\n')) == 3)
        print('OK ' if esiti[-1] else 'NO ', 'finito, non riparte', lento.mandati, flush=True)
    lento.shutdown()
    sh('input keyevent 4; input keyevent 4')
    # Senza alternative non può riuscire: l'errore deve dire perché.
    condividi('http://10.0.2.2:8123/soloVp9/soloVp9.mpd')
    if aspetta('480p', 90):
        tocca('Save')
        time.sleep(15)
        sh(f'am start -n {PKG}/.MainActivity')
        time.sleep(3)
        foto('74-link-non-unibile')
        print('Solo VP9:', sh(f'ls {R}'), [x or d for x, d, _ in nodi() if x or d], flush=True)
        sh('input keyevent 4')
finally:
    servizio.terminate()

# YouTube spesso rifiuta le macchine di GitHub: se non risponde non è un difetto dell'app.
condividi('https://www.youtube.com/watch?v=jNQXAC9IVRw')
if aspetta('240p', 90):
    foto('73-link-video')
    tocca('Save')
    controlla('video con audio unito', f'find {R} -name "Me at*.mp4" -size +500k | wc -l', '1', attesa=120)
else:
    print('AVVISO YouTube non ha risposto', flush=True)
fine(PKG)
