"""Prova l'app su un emulatore: usa l'interfaccia come una persona e controlla i file con adb.
Uso: python3 prove/emulatore.py APK CARTELLA_SCHERMATE"""
import aiuti
from aiuti import *

PKG = 'com.perpetux.explorator'
R = '/sdcard/Download/prova'

# Preparazione
# Gli avvisi di blocco (di solito del launcher) coprirebbero l'app; i blocchi dell'app si cercano nel registro.
sh('settings put global hide_error_dialogs 1')
print(adb('install', '-r', APK).decode())
sh(f'appops set {PKG} MANAGE_EXTERNAL_STORAGE allow')
sh(f'pm grant {PKG} android.permission.POST_NOTIFICATIONS')
sh(f'rm -rf {R}; mkdir -p {R}/partenza/interna {R}/arrivo /sdcard/DCIM/Camera; cd {R}/partenza; '
   f'echo uno > uno.txt; echo due > due.txt; echo tre > interna/tre.txt; echo vecchio > {R}/arrivo/due.txt; '
   'dd if=/dev/urandom of=grande.bin bs=1048576 count=60')
for i in range(8):
    if os.path.exists(f'/tmp/foto{i}.png'):
        adb('push', f'/tmp/foto{i}.png', f'/sdcard/DCIM/Camera/IMG_2026122{i}_0932.png')
# L'app deve vedere proprio questi file: se la preparazione è incompleta lo si scopre subito.
print(sh(f'ls -lR {R}; df -h /sdcard'))
print(sh(f'appops get {PKG} MANAGE_EXTERNAL_STORAGE'))
sh('wm user-rotation lock 0; cmd uimode night no')
adb('logcat', '-c')
sh(f'am start -n {PKG}/.MainActivity')

# Guida: solo al primo avvio, in verticale e in orizzontale
for i, t in enumerate(('Two folders open at once', 'Hold to select', 'Telegram is a folder', 'Download from a link')):
    trova(t)
    foto(f'0{i}-guida')
    if i == 1:
        sh('wm user-rotation lock 1')
        time.sleep(2)
        trova(t)
        foto('04-guida-orizzontale')
        sh('wm user-rotation lock 0; cmd uimode night yes')
        time.sleep(2)
        foto('05-guida-scura')
        sh('cmd uimode night no')
        time.sleep(1)
    tocca('Start' if i == 3 else 'Next')
trova('Phone')
sh(f'am force-stop {PKG}; am start -n {PKG}/.MainActivity')
trova('Phone')
esiti.append(True)
print('OK  guida solo la prima volta', flush=True)

# Un pannello: copia con Incolla
trova('Phone')
foto('01-fonti-chiaro')
tocca('Downloads')
tocca('prova')
tocca('partenza')
# Raro: Android concede l'accesso ma mostra solo le cartelle. Si segnala, si guarda se passa da solo o riavviando l'app.
for prova in ('rientrando nella cartella', 'riavviando', None):
    time.sleep(2)
    if any('uno.txt' in (x, d) for x, d, _ in nodi()):
        break
    foto('00-senza-file')
    print('AVVISO file non visibili,', sh(f'appops get {PKG} MANAGE_EXTERNAL_STORAGE'), '- riprovo', prova, flush=True)
    if prova == 'riavviando':
        sh(f'am force-stop {PKG}; am start -n {PKG}/.MainActivity')
        trova('uno.txt')
    elif prova:
        tocca('Back')
        tocca('partenza')
lungo('uno.txt')
foto('02-selezione')
tocca('Copy')
tocca('Back')
tocca('arrivo')
tocca('Paste')
trova('1 item copied')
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
META = aiuti.META = max(b[2] for _, _, b in nodi()) // 2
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
nomi = ['1DM', 'AGC', 'AGC.9.6', 'Canva', 'downloaded_content', 'ApplicazioneBancaMobile', 'Movies',
        'PDF-Compressor', 'Telegram', 'Youtube', 'ZTELink']
sh(f'mkdir -p ' + ' '.join(f'{M}/{n}' for n in nomi))
sh(f"cd {M}; for f in Manuale_del_router_2026.pdf ContrattoDiAffittoFirmato.docx canzone.mp3 archivio-fotografie.zip app.apk note.txt; do echo x > $f; done; cp /sdcard/DCIM/Camera/*.png .")
# Un PDF valido (una pagina con un riquadro colorato) e uno rovinato
with open('/tmp/pagina.pdf', 'wb') as f:
    disegno = b'0.9 0.4 0.2 rg 60 560 300 200 re f 0.2 0.2 0.3 rg 60 500 420 14 re f 60 470 380 14 re f 60 440 400 14 re f'
    oggetti = [b'<</Type/Catalog/Pages 2 0 R>>', b'<</Type/Pages/Kids[3 0 R]/Count 1>>',
               b'<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]/Contents 4 0 R>>',
               b'<</Length %d>>stream\n%s\nendstream' % (len(disegno), disegno)]
    testo, posti = b'%PDF-1.4\n', []
    for i, o in enumerate(oggetti, 1):
        posti.append(len(testo))
        testo += b'%d 0 obj%s\nendobj\n' % (i, o)
    inizio = len(testo)
    testo += b'xref\n0 5\n0000000000 65535 f \n' + b''.join(b'%010d 00000 n \n' % x for x in posti)
    f.write(testo + b'trailer<</Size 5/Root 1 0 R>>\nstartxref\n%d\n%%%%EOF' % inizio)
adb('push', '/tmp/pagina.pdf', f'{M}/0001536869695774969855.pdf')
# Un video che comincia nero
if os.path.exists('/tmp/video.mp4'):
    adb('push', '/tmp/video.mp4', f'{M}/11_video_di_prova.mp4')
tocca('Back')
tocca('molti')
tocca('Grid')
trova('List')
tocca('Menu')
foto('16-foglio')
sh('input keyevent 4')
foto('17-griglia-mista')
sh('input swipe 540 1700 540 500 400')
foto('17b-griglia-mista')
esiti.append(True)
sh('wm user-rotation lock 1')
time.sleep(3)
tocca('Back', destra=False)
tocca('partenza', destra=False)

# Elimina una cartella piena
lungo('interna', destra=False)
tocca('Delete')
trova('Undo')
foto('10-elimina')
controlla('nel cestino', f'ls {R}/partenza', 'uno.txt')
tocca('Undo')
controlla('annulla', f'cat {R}/partenza/interna/tre.txt', 'tre')
lungo('interna', destra=False)
tocca('Delete')
controlla('elimina', f'ls {R}/partenza', 'uno.txt')

# Foto in griglia, tema scuro, due pannelli in verticale
lungo('uno.txt', destra=False)
sh('input keyevent 4')
tocca('Change source', destra=False)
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
tocca('arrivo')
trova('Change source')
foto('15-altra-linguetta')

# Impostazioni: le scelte devono avere effetto
sh('cmd uimode night no')
time.sleep(2)
tocca('Menu')
tocca('Settings')
foto('21-impostazioni')
tocca('Lists and grids')
tocca('Grid')
foto('22-elenchi')
tocca('Back')
tocca('Copy and move')
tocca('Keep both')
foto('23-copia')
tocca('Back')
tocca('Panels')
foto('24-pannelli')
tocca('Back')
tocca('About')
foto('25-informazioni')
tocca('Back')
tocca('Back')
tocca('Change source')
trova('Trash')
foto('30-foglio-fonti')
tocca('Downloads')
trova('List')
esiti.append(True)
print('OK  griglia predefinita')
tocca('prova')
sh(f'echo altro > {R}/arrivo/uno.txt')
tocca('partenza')
lungo('uno.txt')
tocca('Copy')
tocca('Back')
tocca('arrivo')
tocca('Paste')
controlla('tiene entrambi senza chiedere', f"cat {R}/arrivo/uno.txt '{R}/arrivo/uno (1).txt'", 'altro\nuno')

# Trascinare su una linguetta copia nell'altro pannello
a, b = trova('due.txt'), trova('Camera')
p = subprocess.Popen(['adb', 'shell', f'input draganddrop {a[0]} {a[1]} {b[0]} {b[1]} 5000'])
time.sleep(4.4)
foto('38-trascina-su-linguetta')
p.wait()
tocca('Copy')
controlla('trascina su una linguetta', f'cmp {R}/arrivo/due.txt /sdcard/DCIM/Camera/due.txt && echo uguali', 'uguali')
sh('rm /sdcard/DCIM/Camera/due.txt')

# Le stesse cose con le animazioni accese, filmate: cartelle, scelta, ritorno a vuoto e calamita
DP = int(re.findall(r'\d+', sh('wm density'))[-1]) / 160
sh('settings put global animator_duration_scale 1')
time.sleep(1)
film = subprocess.Popen(['adb', 'shell', 'screenrecord --size 540x1200 --bit-rate 6000000 --time-limit 30 /sdcard/film.mp4'])
time.sleep(1)
tocca('Back')
tocca('arrivo')
lungo('uno.txt')
a = trova('due.txt')
sh(f'input draganddrop {a[0]} {a[1]} {a[0] + 200} {a[1] + int(150 * DP)} 1200')
time.sleep(1)
# Si lascia sopra la linguetta senza toccarla: deve bastare. Piano: l'emulatore lento salta le ultime posizioni del dito
# Un evento alla volta: «draganddrop» a volte parte prima che la pressione lunga sia scattata.
fine_y = b[1] - int(38 * DP)
passi = [(a[0] + (b[0] - a[0]) * i // 12, a[1] + (fine_y - a[1]) * i // 12) for i in range(1, 13)]
sh(f'input motionevent DOWN {a[0]} {a[1]}; sleep 1.2; ' + ''.join(f'input motionevent MOVE {x} {y}; sleep .1; ' for x, y in passi)
   + f'sleep .6; input motionevent UP {b[0]} {fine_y}')
time.sleep(1)
tocca('Copy')
controlla('la linguetta attira', 'ls /sdcard/DCIM/Camera | grep -c txt', '2')
film.wait()
adb('pull', '/sdcard/film.mp4', f'{FOTO}/film-movimenti.mp4')
sh('rm /sdcard/film.mp4 /sdcard/DCIM/Camera/*.txt; settings put global animator_duration_scale 0')

# Preferiti, percorso, dettagli
tocca('Menu')
tocca('Add to favorites')
tocca('arrivo')
trova('Copy path')
foto('31-percorso')
tocca('prova')
trova('partenza')
# Downloads era stata aperta dalle fonti: da lì si torna alle fonti, non alla memoria del telefono
for _ in range(2):
    tocca('Back')
trova('Trash')
esiti.append(True)
print('OK  indietro torna alle fonti')
foto('32-fonti')
tocca('arrivo')
lungo('rinominato.txt')
tocca('Details')
trova('Modified')
foto('33-dettagli')
sh('input keyevent 4')
time.sleep(1)
tocca('Delete')
controlla('butta un file', f'ls {R}/arrivo/rinominato.txt 2>/dev/null | wc -l', '0')

# Spazio insufficiente: non si copia niente e si dice perché
sh(f'truncate -s 500G {R}/arrivo/enorme.bin')
tocca('Back')
tocca('arrivo')
lungo('enorme.bin')
tocca('Copy')
tocca('Back')
tocca('Downloads')
tocca('prova')
tocca('partenza')
tocca('Paste')
trova('Retry')
foto('34-falliti')
tocca('Close')
controlla('spazio insufficiente', f'ls -A {R}/partenza', 'uno.txt')
sh(f'rm {R}/arrivo/enorme.bin')

# Una cartella sparita mentre era aperta: si torna a quella sopra. L'app riaperta dall'icona è sempre la stessa.
tocca('Menu')
tocca('New folder')
sh('input text via')
tocca('Create')
tocca('via')
trova('Empty folder')
sh(f'input keyevent 3; rmdir {R}/partenza/via')
time.sleep(2)
sh(f'am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {PKG}/.MainActivity')
trova('uno.txt')
esiti.append(True)
print('OK  cartella sparita')

# «Salva in» dal menu Condividi
SALVA = f'am start -n {PKG}/.salva.SalvaActivity -a android.intent.action.SEND'
sh(f'{SALVA} -t text/plain --es android.intent.extra.TEXT https://example.com/pagina --es android.intent.extra.SUBJECT Esempio')
trova('Save to')
foto('40-salva-link')
tocca('Save')
controlla('salva un link', "tr -d '\\r' < /sdcard/Download/Esempio.url", '[InternetShortcut]\nURL=https://example.com/pagina')
numero = re.search(r'_id=(\d+)', sh('content query --uri content://media/external/images/media --projection _id'))
if numero:
    sh(f'{SALVA} -t image/png --grant-read-uri-permission --eu android.intent.extra.STREAM content://media/external/images/media/{numero[1]}')
    # Il foglio deve aprirsi tutto anche se il contenuto arriva durante l'animazione
    for _ in range(6):
        trova('Save')
        sh('input keyevent 4')
        time.sleep(1.5)
        sh(f'{SALVA} -t image/png --grant-read-uri-permission --eu android.intent.extra.STREAM content://media/external/images/media/{numero[1]}')
    trova('Save')
    esiti.append(True)
    print('OK  foglio aperto per intero')
    tocca('Other folder')
    trova('Alarms')
    foto('41-altra-cartella')
    for x in ('Download', 'prova', 'arrivo'):
        tocca(x)
    tocca('Save')
    controlla('salva una foto', f'ls {R}/arrivo | grep -c png', '1')
    sh(f'rm {R}/arrivo/*.png')
else:
    esiti.append(False)
    print('NO  nessuna foto da condividere')
# Un indirizzo che porta ai file privati di Explorator va rifiutato
sh(f'{SALVA} -t text/plain --eu android.intent.extra.STREAM content://{PKG}.file/interna/Download/Esempio.url')
trova('Nothing to save')
esiti.append(True)
print('OK  indirizzo proprio rifiutato')
sh('input keyevent 4')

# Un'altra app chiede dei file: prima dal selettore di Android, come WhatsApp, poi direttamente
CHI = 'com.perpetux.explorator.chiamante'
print(adb('install', '-r', 'prove/chiamante/build/outputs/apk/release/chiamante-release.apk').decode())


def chiedi(tipo, extra=''):
    adb('logcat', '-c', '-b', 'main')
    sh(f"am start -S -n {CHI}/.Chiama --es tipo '{tipo}' {extra}")


def arrivato(nome, atteso):
    controlla(nome, "logcat -d -v raw -s Chiamante:I | grep -v '^-'", atteso)


chiedi('text/plain')
tocca('Show roots')
for _ in range(4):
    if any(x == 'Explorator' for x, _, _ in nodi()):
        break
    sh('input swipe 300 1800 300 900 400')
    time.sleep(1)
foto('45-tra-le-app')
# Il nome c'è anche nella pagina coperta dal menu: si tocca quello più a sinistra.
x, y = min(centro(b) for t, _, b in nodi() if t == 'Explorator')
sh(f'input tap {x} {y}')
trova('Choose file')
foto('46-scegli-fonti')
for x in ('Downloads', 'prova', 'arrivo'):
    tocca(x)
trova('due.txt')
esiti.append(not any('grande.bin' in (x, d) for x, d, _ in nodi()))
print('OK  solo i file adatti' if esiti[-1] else 'NO  si vede un file del tipo sbagliato')
foto('47-scegli-file')
tocca('Back')
tocca('partenza')
tocca('uno.txt')
arrivato('file scelto da un\'altra app', '1 uno.txt text/plain 4')
chiedi('image/*', f'--ez piu true --es pacchetto {PKG}')
trova('Choose files')
tocca('Photos')
tocca('Camera')
time.sleep(2)
for x in [d for _, d, _ in nodi() if d.startswith('IMG_')][:2]:
    tocca(x)
trova('2 selected')
foto('48-scegli-foto')
tocca('Choose')
controlla('due foto insieme', "logcat -d -v raw -s Chiamante:I | grep -c ' IMG_.*image/png [1-9]'", '2')
chiedi('*/*', f'--es pacchetto {PKG}')
trova('Choose file')
sh('input keyevent 4')
arrivato('scelta annullata', 'niente')
sh(f'am force-stop {CHI}')

# Selezione a intervallo
sh(f'cd {R}/partenza; for i in 1 2 3 4 5; do echo $i > s$i.txt; done')
sh(f'input keyevent 3; am start -n {PKG}/.MainActivity')
lungo('s1.txt')
tocca('s4.txt')
tocca('Select range')
trova('4 selected')
foto('42-intervallo')
esiti.append(True)
print('OK  selezione a intervallo')
tocca('Close')
sh(f'rm {R}/partenza/s?.txt')

# Una scheda SD virtuale: deve comparire, e sparire se la si toglie mentre è aperta
sh('sm set-virtual-disk true')
time.sleep(5)
disco = sh('sm list-disks').split()
if disco:
    sh(f'sm partition {disco[0]} public')
    volume = None
    for _ in range(20):
        volume = re.search(r'(public:\S+) mounted (\S+)', sh('sm list-volumes public'))
        if volume:
            break
        time.sleep(1)
if not disco or not volume:
    esiti.append(False)
    print('NO  scheda virtuale non montata', disco, sh('sm list-volumes all'))
else:
    sh(f'echo scheda > /storage/{volume[2]}/scheda.txt')
    alle_fonti()
    time.sleep(2)
    foto('43-scheda')
    scheda = [x for x, _, _ in nodi() if re.search(r'SD|USB|Virtual|' + volume[2], x)]
    print('Volumi visti:', scheda)
    tocca(scheda[0] if scheda else 'SD card')
    trova('scheda.txt')
    sh(f'sm unmount {volume[1]}')
    trova('Phone')
    foto('44-scheda-tolta')
    esiti.append(True)
    print('OK  scheda vista e tolta')
    for x in ('Phone', 'Download', 'prova', 'partenza'):
        tocca(x)
    trova('uno.txt')
    print('Prima di scollegare: processo', sh(f'pidof {PKG}'), flush=True)
sh(f'input keyevent 3; sleep 1; sm set-virtual-disk false; for i in 1 2 3 4; do am start -n {PKG}/.MainActivity; input keyevent 3; done; am start -n {PKG}/.MainActivity')
for _ in range(4):
    time.sleep(1)
    print('Dopo aver scollegato: processo', sh(f'pidof {PKG}'), [x or d for x, d, _ in nodi() if x or d][:4], flush=True)
with open(f'{FOTO}/registro-scheda.txt', 'wb') as f:
    f.write(adb('logcat', '-d', '-t', '3000'))
# Togliere una scheda non deve spostare chi sta guardando un'altra cartella (la memoria può mancare per oltre 10 secondi)
trova('uno.txt', attesa=60)
esiti.append(True)
print('OK  la cartella aperta resta aperta', flush=True)

# Cestino
alle_fonti()
tocca('Trash')
trova('interna')
foto('35-cestino')
tocca('rinominato.txt')
tocca('Restore')
controlla('ripristina', f'ls {R}/arrivo/rinominato.txt', f'{R}/arrivo/rinominato.txt')
tocca('Empty trash')
# Un tocco breve non elimina: si tiene premuto
tocca('Delete')
foto('35b-tieni-premuto')
controlla('un tocco breve non elimina', 'ls -A /sdcard/.explorator-cestino | wc -l | grep -vx 1 | wc -l', '1')
lungo('Delete', tempo=1500)
controlla('svuota il cestino', 'ls -A /sdcard/.explorator-cestino', '.nomedia')
trova('Trash is empty')
tocca('Back')
tocca('Settings')
tocca('Trash')
foto('36-impostazioni-cestino')
tocca('Back')
tocca('About')
tocca('Check for updates')
time.sleep(6)
foto('37-aggiornamenti')
tocca('Back')
tocca('Appearance')
tocca('Dark')
foto('26-aspetto-scuro')
tocca('Italiano')
time.sleep(3)
trova('Lingua')
esiti.append(True)
print('OK  lingua')
foto('27-aspetto-italiano')
sh('wm user-rotation lock 1')
time.sleep(3)
tocca('Elenchi e griglie')
foto('28-impostazioni-largo')
sh('input keyevent 4')
time.sleep(1)
trova('Menu')
foto('29-due-pannelli-italiano')
tocca('Scambia pannelli')
foto('39-scambiati')
tocca('Scambia pannelli')
sh('wm user-rotation lock 0')
time.sleep(3)

# In italiano: le etichette devono starci
LUNGO = 'cartella-dal-nome-lungo-1.3.0'
sh(f'mkdir -p {R}/arrivo/{LUNGO}')
sh(f'cmd locale set-app-locales {PKG} --locales it-IT')
time.sleep(3)
sh(f'am start -n {PKG}/.MainActivity')
tocca('arrivo')
tocca('Menu')
tocca('Peso')
foto('18-italiano')
sh('input keyevent 4')
foto('19-ordine-dall-alto')

# Il resto dei movimenti, con le animazioni accese: lettere nel cestino, icone che cambiano, puntina, interruttore, giorno e notte
sh('settings put global animator_duration_scale 1')
time.sleep(1)
film = subprocess.Popen(['adb', 'shell', 'screenrecord --size 540x1200 --bit-rate 6000000 --time-limit 60 /sdcard/film2.mp4'])
time.sleep(1)
lungo('uno.txt')
tocca('Elimina')
controlla('le lettere e poi il cestino', f'ls {R}/arrivo/uno.txt 2>/dev/null | wc -l', '0')
vista = 'Griglia' if any(d == 'Griglia' for _, d, _ in nodi()) else 'Elenco'
tocca(vista)
tocca('Elenco' if vista == 'Griglia' else 'Griglia')
tocca('Menu')
tocca('Impostazioni')
tocca('Pannelli')
tocca('Riapri le ultime cartelle')
tocca('Riapri le ultime cartelle')
tocca('Indietro')
tocca('Aspetto')
tocca('Chiaro')
tocca('Scuro')
sh('pkill -INT screenrecord')
film.wait()
time.sleep(1)
adb('pull', '/sdcard/film2.mp4', f'{FOTO}/film-secondo-giro.mp4')
sh('rm /sdcard/film2.mp4; settings put global animator_duration_scale 0')

# Da un pannello all'altro con un nome lungo: le lettere non devono cambiare mentre la linguetta cresce
tocca('Indietro')
tocca('Indietro')
sh('settings put global animator_duration_scale 1')
time.sleep(1)
try:
    tocca(LUNGO)
    y = max(centro(b)[1] for x, d, b in nodi() if LUNGO in (x, d) or '…' in x)
    film = subprocess.Popen(['adb', 'shell', 'screenrecord --size 540x1200 --bit-rate 6000000 --time-limit 9 /sdcard/film3.mp4'])
    time.sleep(1)
    for x in (270, 810, 270, 810):
        sh(f'input tap {x} {y}')
        time.sleep(1.2)
    film.wait()
    adb('pull', '/sdcard/film3.mp4', f'{FOTO}/film-nomi.mp4')
except (Exception, SystemExit) as e:
    print('AVVISO nome lungo non filmato:', e)
sh('rm -f /sdcard/film3.mp4; settings put global animator_duration_scale 0')

# Icona nella schermata iniziale e nell'elenco delle app, chiaro e scuro
for tema in ('no', 'yes'):
    sh(f'cmd uimode night {tema}; input keyevent 3')
    time.sleep(2)
    sh('input swipe 540 1900 540 500 300')
    foto(f'20-icona-{tema}')

fine(PKG)
