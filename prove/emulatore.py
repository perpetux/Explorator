"""Prova l'app su un emulatore: usa l'interfaccia come una persona e controlla i file con adb.
Uso: python3 prove/emulatore.py APK CARTELLA_SCHERMATE"""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, FOTO = sys.argv[1], sys.argv[2]
PKG = 'com.perpetux.explorator'
R = '/sdcard/Download/prova'
esiti = []
os.makedirs(FOTO, exist_ok=True)


def adb(*a):
    return subprocess.run(['adb', *a], capture_output=True, timeout=120).stdout


def sh(c):
    return adb('shell', c).decode('utf8', 'replace').strip()


def foto(nome):
    time.sleep(1.2)
    with open(f'{FOTO}/{nome}.png', 'wb') as f:
        f.write(adb('exec-out', 'screencap', '-p'))


def nodi():
    """(testo, descrizione, [x1, y1, x2, y2]) di tutto ciò che è sullo schermo."""
    for _ in range(6):
        sh('uiautomator dump /sdcard/ui.xml')
        x = sh('cat /sdcard/ui.xml')
        if x.startswith('<?xml'):
            r = []
            for n in ET.fromstring(x.encode()).iter('node'):
                b = list(map(int, re.findall(r'-?\d+', n.get('bounds'))))
                r.append((n.get('text') or '', n.get('content-desc') or '', b))
            return r
        time.sleep(1)
    return []


def centro(b):
    return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2


def trova(t, quale=0, attesa=12, destra=None):
    """Punto da toccare per il testo o la descrizione [t]; [destra] limita la ricerca a un pannello."""
    fine = time.time() + attesa
    while True:
        r = [centro(b) for x, d, b in nodi() if t in (x, d) and b[2] > b[0]]
        if destra is not None:
            # La barra delle fonti, al centro, non appartiene a nessun pannello.
            r = [p for p in r if (p[0] > META) == destra and abs(p[0] - META) > 180]
        if len(r) > max(quale, 0):
            return r[quale]
        if time.time() > fine:
            foto('ERRORE')
            print('Sullo schermo:', [(x or d) for x, d, _ in nodi() if x or d])
            print(adb('logcat', '-d', '-s', 'AndroidRuntime:E').decode('utf8', 'replace')[-3000:])
            raise SystemExit(f'NO  non trovo "{t}"')
        time.sleep(.7)


def tocca(t, quale=0, destra=None):
    x, y = trova(t, quale, destra=destra)
    sh(f'input tap {x} {y}')
    time.sleep(.8)


def lungo(t, destra=None):
    x, y = trova(t, destra=destra)
    sh(f'input swipe {x} {y} {x} {y} 900')
    time.sleep(.8)


def controlla(nome, comando, atteso, attesa=15):
    fine = time.time() + attesa
    while True:
        v = sh(comando)
        if v == atteso or time.time() > fine:
            break
        time.sleep(.5)
    esiti.append(v == atteso)
    print('OK ' if v == atteso else 'NO ', nome, '' if v == atteso else f'atteso {atteso!r}, trovato {v!r}', flush=True)


# Preparazione
print(adb('install', '-r', APK).decode())
sh(f'appops set {PKG} MANAGE_EXTERNAL_STORAGE allow')
sh(f'pm grant {PKG} android.permission.POST_NOTIFICATIONS')
sh(f'rm -rf {R}; mkdir -p {R}/partenza/interna {R}/arrivo /sdcard/DCIM/Camera; cd {R}/partenza; '
   f'echo uno > uno.txt; echo due > due.txt; echo tre > interna/tre.txt; echo vecchio > {R}/arrivo/due.txt; '
   'dd if=/dev/urandom of=grande.bin bs=1048576 count=60')
for i in range(8):
    if os.path.exists(f'/tmp/foto{i}.png'):
        adb('push', f'/tmp/foto{i}.png', f'/sdcard/DCIM/Camera/IMG_2026122{i}_0932.png')
sh('wm user-rotation lock 0; cmd uimode night no')
adb('logcat', '-c')
sh(f'am start -n {PKG}/.MainActivity')

# Un pannello: copia con Incolla
trova('Phone')
foto('01-fonti-chiaro')
tocca('Downloads')
tocca('prova')
tocca('partenza')
lungo('uno.txt')
foto('02-selezione')
tocca('Copy')
tocca('Back')
tocca('arrivo')
tocca('Paste')
controlla('copia', f'cat {R}/arrivo/uno.txt {R}/partenza/uno.txt', 'uno\nuno')

# Conflitto: tieni entrambi
tocca('Back')
tocca('partenza')
lungo('due.txt')
tocca('Move')
tocca('Back')
tocca('arrivo')
tocca('Paste')
trova('Keep both')
foto('03-conflitto')
tocca('Keep both')
controlla('sposta con conflitto', f"cat {R}/arrivo/due.txt '{R}/arrivo/due (1).txt'; ls {R}/partenza", 'vecchio\ndue\ngrande.bin\ninterna\nuno.txt')

# Nuova cartella e rinomina
tocca('Menu')
foto('04-menu')
tocca('New folder')
sh('input text nuova')
tocca('Create')
controlla('nuova cartella', f'ls -d {R}/arrivo/nuova', f'{R}/arrivo/nuova')
lungo('uno.txt')
tocca('Rename')
sh('input text rinominato')
tocca('Rename', -1)
controlla('rinomina', f'ls {R}/arrivo/rinominato.txt', f'{R}/arrivo/rinominato.txt')

# Ricerca nelle sottocartelle
tocca('Back')
tocca('Search')
sh('input text tre')
trova('tre.txt')
foto('05-ricerca')
esiti.append(True)
print('OK  ricerca')
tocca('Close')

# Orizzontale: due pannelli e trascinamento
sh('wm user-rotation lock 1')
time.sleep(3)
META = max(b[2] for _, _, b in nodi()) // 2
foto('06-orizzontale')
tocca('partenza', destra=False)
tocca('Downloads', destra=True)
tocca('prova', destra=True)
tocca('arrivo', destra=True)
foto('07-due-pannelli')
x, y = trova('grande.bin', destra=False)
p = subprocess.Popen(['adb', 'shell', f'input draganddrop {x} {y} {META * 8 // 5} {y} 5000'])
time.sleep(2.5)
foto('08-trascinamento')
p.wait()
trova('Move')
foto('09-rilascio')
tocca('Move')
controlla('trascina e sposta', f'ls {R}/partenza; stat -c %s {R}/arrivo/grande.bin', 'interna\nuno.txt\n62914560')
controlla('nessun file parziale', f'ls -a {R}/arrivo | grep -c parziale', '0')

# Griglia con molte cartelle e nomi lunghi
sh('wm user-rotation lock 0')
time.sleep(3)
M = f'{R}/molti'
nomi = ['1DM', 'AGC', 'AGC.9.6', 'Canva', 'downloaded_content', 'ApplicazioneBancaMobile', 'line-awesome-1.3.0', 'Movies',
        'PDF-Compressor', 'Telegram', 'Youtube', 'ZTELink']
sh(f'mkdir -p ' + ' '.join(f'{M}/{n}' for n in nomi))
sh(f"cd {M}; for f in Manuale_del_router_2026.pdf ContrattoDiAffittoFirmato.docx canzone.mp3 archivio-fotografie.zip app.apk note.txt; do echo x > $f; done; cp /sdcard/DCIM/Camera/*.png .")
tocca('Back')
tocca('molti')
tocca('Menu')
tocca('Grid')
foto('16-foglio')
sh('input keyevent 4')
foto('17-griglia-mista')
esiti.append(True)
sh('wm user-rotation lock 1')
time.sleep(3)
tocca('Back', destra=False)
tocca('partenza', destra=False)

# Elimina una cartella piena
lungo('interna', destra=False)
tocca('Delete')
foto('10-elimina')
tocca('Delete', -1)
controlla('elimina', f'ls {R}/partenza', 'uno.txt')

# Foto in griglia, tema scuro, due pannelli in verticale
lungo('uno.txt', destra=False)
sh('input keyevent 4')
tocca('Photos')
tocca('Camera', destra=False)
foto('11-foto-chiaro')
sh('cmd uimode night yes')
time.sleep(2)
foto('12-foto-scuro')
sh('wm user-rotation lock 0')
time.sleep(3)
foto('13-verticale-scuro')
nomi = [d for _, d, _ in nodi() if d.startswith('IMG_')]
if nomi:
    lungo(nomi[0])
    foto('14-foto-scelta')
    sh('input keyevent 4')
tocca('Two panels')
foto('15-due-in-verticale')

# In italiano: le etichette devono starci
sh(f'cmd locale set-app-locales {PKG} --locales it-IT')
time.sleep(3)
sh(f'am start -n {PKG}/.MainActivity')
tocca('Menu')
tocca('Peso')
foto('18-italiano')
sh('input keyevent 4')
foto('19-ordine-dall-alto')

log = adb('logcat', '-d', '-s', 'AndroidRuntime:E').decode('utf8', 'replace')
crash = 'FATAL EXCEPTION' in log
esiti.append(not crash)
print('NO  crash\n' + log if crash else 'OK  nessun crash')
print(f'{sum(esiti)}/{len(esiti)}')
sys.exit(0 if all(esiti) else 1)
