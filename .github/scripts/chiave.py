# Scrive app/src/main/cpp/chiave.c con api_id e api_hash di Telegram (dai segreti di Actions) non in
# chiaro: byte mescolati in un ordine casuale e coperti da una maschera casuale, diversi a ogni build. Non è una cifratura
# vera (l'app deve poterli leggere), rende solo scomodo trovarli nell'APK. Senza segreti non scrive niente.
import os, random, sys
i, h = os.environ.get('TG_API_ID', '').strip(), os.environ.get('TG_API_HASH', '').strip()
if not i or not h:
    print('senza chiave di Telegram'); sys.exit(0)
r = random.SystemRandom()
def pezzo(nome, s):
    b = s.encode(); n = len(b); ordine = list(range(n)); r.shuffle(ordine)
    m = [r.randrange(256) for _ in range(n)]
    dati = [b[ordine[k]] ^ m[k] for k in range(n)]
    f = lambda a: ','.join(str(x) for x in a)
    return ('static const unsigned char %s_d[] = {%s};\nstatic const unsigned char %s_m[] = {%s};\nstatic const unsigned char %s_o[] = {%s};\n'
            % (nome, f(dati), nome, f(m), nome, f(ordine)), n)
a, na = pezzo('a', i); b, nb = pezzo('b', h)
c = '''#include <jni.h>
%s%s
static jstring metti(JNIEnv *e, const unsigned char *d, const unsigned char *m, const unsigned char *o, int n) {
    char s[96]; int k; if (n > 95) n = 95;
    for (k = 0; k < n; k++) s[o[k]] = (char) (d[k] ^ m[k]);
    s[n] = 0;
    jstring r = (*e)->NewStringUTF(e, s);
    for (k = 0; k < n; k++) s[k] = 0;
    return r;
}
JNIEXPORT jstring JNICALL Java_com_perpetux_explorator_telegram_Chiave_k(JNIEnv *e, jclass c, jint q) {
    return q ? metti(e, b_d, b_m, b_o, %d) : metti(e, a_d, a_m, a_o, %d);
}
''' % (a, b, nb, na)
open('app/src/main/cpp/chiave.c', 'w').write(c)
print('chiave di Telegram scritta')
