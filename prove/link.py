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
import tempfile
sito = tempfile.mkdtemp()
def crea(nome, *video):
    os.makedirs(f'{sito}/{nome}')
    v = [x for i, (codec, alto) in enumerate(video) for x in ('-map', '0:v', f'-c:v:{i}', codec, f'-filter:v:{i}', f'scale=-2:{alto}')]
    subprocess.run(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'testsrc=s=640x480:d=6:r=24', '-f', 'lavfi', '-i', 'sine=d=6', *v, '-map', '1:a', '-c:a', 'aac',
                    '-pix_fmt', 'yuv420p', '-dash_segment_type', 'mp4', '-f', 'dash', f'{sito}/{nome}/{nome}.mpd'], check=True)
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
