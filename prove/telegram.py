"""Prova Telegram su un emulatore, con un Telegram finto dentro l'app (variante «prova»): accesso, chat, elenco, copia, uscita.
Uso: python3 prove/telegram.py APK CARTELLA_SCHERMATE"""
from aiuti import *

PKG = 'com.perpetux.explorator.prova'
APRI = f'am start -n {PKG}/com.perpetux.explorator.MainActivity'
R = '/sdcard/Download/telegram'


def scrivi(testo):
    """Sostituisce ciò che c'è nel campo."""
    sh('input keyevent 123; ' + 'input keyevent 67; ' * 14 + f"input text '{testo}'")


def alle_fonti():
    """Indietro finché non si vedono le chat tra le fonti."""
    for _ in range(8):
        if any('All chats' in (x, d) for x, d, _ in nodi()):
            return
        tocca('Back')


def vista(nome, *testi):
    for t in testi:
        trova(t)
    esiti.append(True)
    print('OK ', nome, flush=True)


print(adb('install', '-r', APK).decode())
sh(f'appops set {PKG} MANAGE_EXTERNAL_STORAGE allow; pm grant {PKG} android.permission.POST_NOTIFICATIONS')
sh(f'rm -rf {R}; mkdir -p {R}; wm user-rotation lock 0; cmd uimode night no')
adb('logcat', '-c')
sh(APRI)
salta_guida()

# Accesso: ogni errore si dice, e si può riprovare
tocca('Telegram')
tocca('Phone number')
scrivi('+39123')
tocca('Continue')
vista('numero sbagliato', 'Invalid number')
scrivi('+393331234567')
tocca('Continue')
tocca('Login code')
scrivi('11111')
tocca('Continue')
vista('codice sbagliato', 'Wrong code')
scrivi('12345')
tocca('Continue')
tocca('Two-step verification password')
scrivi('altra')
tocca('Continue')
vista('password sbagliata', 'Wrong password')
scrivi('prova')
tocca('Continue')
vista('accesso ed elenco delle chat', 'Fumetti', 'Gruppo di prova')
foto('50-chat')

# Un canale con 250 file, letti a pagine
tocca('Fumetti')
trova('Got it')
foto('50b-avviso')
tocca('Got it')
vista('elenco completo del canale', '250 items', 'Numero 003.cbz')
foto('51-canale')
# L'annuncio sta dopo l'ultimo file: conta come visto solo quando ci si arriva
VISTO = "logcat -d -v raw -s Finto:I | grep visto"
controlla('annuncio non ancora visto', VISTO, '', attesa=1)
for _ in range(40):
    sh('input swipe 540 1900 540 300 80')
    if any(x == 'Annuncio di prova' for x, _, _ in nodi()):
        break
vista('annuncio in fondo al canale', 'Sponsored', 'Annuncio di prova')
foto('51b-annuncio')
controlla('annuncio visto', VISTO, 'visto [77] messageSourceChatHistory')
tocca('Back')
tocca('All chats')
tocca('Fumetti')
time.sleep(2)
esiti.append(not any(x == 'Got it' for x, _, _ in nodi()))
print('OK  avviso una volta sola' if esiti[-1] else 'NO  avviso ripetuto')
for _ in range(40):
    if any(x == 'Numero 003.cbz' for x, _, _ in nodi()):
        break
    sh('input swipe 540 500 540 1900 80')
lungo('Numero 003.cbz')
foto('52-selezione')
tocca('Copy')
tocca('Back')
trova('Sources')
foto('53-fonti')
tocca('Downloads')
tocca('telegram')
tocca('Paste')
controlla('copia sul telefono', f"stat -c %s '{R}/Numero 003.cbz'", '200000', attesa=40)
controlla('nessun file parziale', f'ls -A {R}', 'Numero 003.cbz')

# Le foto si vedono in griglia, gli argomenti di un gruppo sono cartelle
alle_fonti()
tocca('All chats')
tocca('Fotografie')
trova('40 items')
time.sleep(4)
foto('54-foto')
tocca('Back')
tocca('All chats')
tocca('Gruppo di prova')
vista('argomenti come cartelle', 'Mappe', 'Ricette')
tocca('Mappe')
vista('file di un argomento', 'Numero 001.cbz', 'Numero 004.cbz')
foto('55-argomento')

# Un canale che vieta di salvare: si dice, e non resta niente
alle_fonti()
tocca('All chats')
tocca('Riservato')
lungo('Numero 003.cbz')
tocca('Copy')
tocca('Back')
tocca('Downloads')
sh(f'mkdir {R}/vietati')
tocca('telegram')
tocca('vietati')
tocca('Paste')
vista('contenuti protetti rifiutati', 'Access denied · Riservato')
foto('56-vietato')
tocca('Close')
controlla('niente di scritto', f'ls -A {R}/vietati', '')

# Riaperta, l'app è ancora collegata; poi si esce e Telegram torna da collegare
sh(f'am force-stop {PKG}; {APRI}')
time.sleep(3)
alle_fonti()
vista('ancora collegato', 'All chats')
tocca('Settings')
tocca('Telegram')
foto('57-impostazioni')
tocca('Log out of Telegram')
foto('58-esci')
tocca('Log out', -1)
time.sleep(3)
controlla('uscita senza crash', f'pidof {PKG} >/dev/null && echo vivo', 'vivo')
sh('input keyevent 4; input keyevent 4')
trova('Telegram')
esiti.append(not any(x == 'All chats' for x, _, _ in nodi()))
print('OK  uscito' if esiti[-1] else 'NO  dopo l\'uscita le chat si vedono ancora')
foto('59-uscito')
fine(PKG)
