"""Usare l'app come una persona, con adb: funzioni comuni alle prove."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, FOTO = sys.argv[1], sys.argv[2]
esiti = []
# Metà dello schermo in orizzontale: separa i due pannelli.
META = 0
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


def lungo(t, destra=None, tempo=900):
    x, y = trova(t, destra=destra)
    sh(f'input swipe {x} {y} {x} {y} {tempo}')
    time.sleep(.8)


def alle_fonti(segno='Trash'):
    """Indietro finché non si vedono le fonti."""
    for _ in range(8):
        if any(segno in (x, d) for x, d, _ in nodi()):
            return
        tocca('Back')


def controlla(nome, comando, atteso, attesa=15):
    fine = time.time() + attesa
    while True:
        v = sh(comando)
        if v == atteso or time.time() > fine:
            break
        time.sleep(.5)
    esiti.append(v == atteso)
    print('OK ' if v == atteso else 'NO ', nome, '' if v == atteso else f'atteso {atteso!r}, trovato {v!r}', flush=True)


def salta_guida():
    """Al primo avvio c'è la guida."""
    tocca('Skip')


def fine(pkg):
    """Niente crash (Java o nativi) né blocchi, poi il conto delle prove."""
    log = adb('logcat', '-d', '-s', 'AndroidRuntime:E').decode('utf8', 'replace')
    # uiautomator a volte cade da solo: contano solo i processi dell'app, che hanno la riga «Process: nome»
    if f'Process: {pkg}' not in log:
        log = ''
    nativi = adb('logcat', '-d', '-b', 'crash').decode('utf8', 'replace')
    if f'>>> {pkg} <<<' in nativi:
        log += 'FATAL EXCEPTION nativa\n' + nativi[-4000:]
    blocchi = [r for r in adb('logcat', '-d', '-s', 'ActivityManager:E').decode('utf8', 'replace').splitlines() if f'ANR in {pkg}' in r]
    log += '\n'.join(blocchi)
    crash = 'FATAL EXCEPTION' in log or bool(blocchi)
    esiti.append(not crash)
    print('NO  crash\n' + log if crash else 'OK  nessun crash o blocco')
    print(f'{sum(esiti)}/{len(esiti)}')
    sys.exit(0 if all(esiti) else 1)
