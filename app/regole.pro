# Li cerca per nome il codice nativo.
-keep class org.drinkless.tdlib.** { *; }
-keep class com.perpetux.explorator.telegram.Chiave { *; }
# Formati di archivio facoltativi di commons-compress, mai usati.
-dontwarn org.tukaani.xz.**
-dontwarn org.apache.commons.compress.**
# Le crea per nome: ottimizzate non partono più.
-keep class org.apache.commons.compress.archivers.zip.** { *; }
