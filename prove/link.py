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

# YouTube spesso rifiuta le macchine di GitHub: se non risponde non è un difetto dell'app.
condividi('https://www.youtube.com/watch?v=jNQXAC9IVRw')
if aspetta('240p', 90):
    foto('73-link-video')
    tocca('Save')
    controlla('video con audio unito', f'find {R} -name "Me at*.mp4" -size +500k | wc -l', '1', attesa=120)
else:
    print('AVVISO YouTube non ha risposto', flush=True)
fine(PKG)
