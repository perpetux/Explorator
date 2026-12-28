#include <jni.h>
#include <stdint.h>
#include "lame.h"

#define F(nome) Java_com_perpetux_explorator_link_Lame_##nome
#define G ((lame_global_flags *) (intptr_t) g)

JNIEXPORT jlong JNICALL F(apri)(JNIEnv *e, jclass c, jint frequenza, jint canali, jint kbps) {
    lame_global_flags *g = lame_init();
    if (!g) return 0;
    lame_set_in_samplerate(g, frequenza);
    lame_set_num_channels(g, canali);
    lame_set_brate(g, kbps);
    lame_set_quality(g, 4);
    /* Velocità costante: la durata si ricava senza un'intestazione da riscrivere alla fine. */
    lame_set_VBR(g, vbr_off);
    lame_set_bWriteVbrTag(g, 0);
    lame_set_write_id3tag_automatic(g, 0);
    if (lame_init_params(g) < 0) { lame_close(g); return 0; }
    return (jlong) (intptr_t) g;
}

/* [n]: campioni per canale; con due canali sono alternati. */
JNIEXPORT jint JNICALL F(codifica)(JNIEnv *e, jclass c, jlong g, jshortArray pcm, jint n, jbyteArray arrivo) {
    int canali = lame_get_num_channels(G);
    if (n < 0 || (*e)->GetArrayLength(e, pcm) < n * canali) return -1;
    jshort *p = (*e)->GetShortArrayElements(e, pcm, 0);
    jbyte *a = (*e)->GetByteArrayElements(e, arrivo, 0);
    int r = -1;
    if (p && a) r = canali == 2 ? lame_encode_buffer_interleaved(G, p, n, (unsigned char *) a, (*e)->GetArrayLength(e, arrivo))
                                : lame_encode_buffer(G, p, p, n, (unsigned char *) a, (*e)->GetArrayLength(e, arrivo));
    if (a) (*e)->ReleaseByteArrayElements(e, arrivo, a, 0);
    if (p) (*e)->ReleaseShortArrayElements(e, pcm, p, JNI_ABORT);
    return r;
}

JNIEXPORT jint JNICALL F(fine)(JNIEnv *e, jclass c, jlong g, jbyteArray arrivo) {
    jbyte *a = (*e)->GetByteArrayElements(e, arrivo, 0);
    if (!a) return -1;
    int r = lame_encode_flush(G, (unsigned char *) a, (*e)->GetArrayLength(e, arrivo));
    (*e)->ReleaseByteArrayElements(e, arrivo, a, 0);
    return r;
}

JNIEXPORT void JNICALL F(chiudi)(JNIEnv *e, jclass c, jlong g) { lame_close(G); }
