# Regras R8 da aplicacao (Etapa 14, tarefa 14.2).
#
# As bibliotecas com codigo nativo ja trazem regras de consumidor
# (proguard.txt dentro do AAR), aplicadas automaticamente pelo R8.
# O AAR reempacotado do Organic Maps SDK expoe Java/Kotlin estavel —
# o nucleo nativo e acessado via JNI interno do proprio AAR.
#
# Metodos nativos em si sao preservados pelo proguard-android-optimize.txt
# (keep de classes com metodos <native>).

# Stack traces legiveis no crash-log.txt local (Etapa 12, 12.5).
-keepattributes LineNumberTable
-renamesourcefileattribute SourceFile

# Room e Hilt ja trazem suas proprias regras de consumidor; nao duplicar.

# sherpa-onnx: o JNI le os campos das configs (OfflineTtsConfig e
# afins) via GetObjectField pelo nome — sem keep o R8 renomeia e o
# app aborta com "JNI DETECTED ERROR fid == null" no newFromAsset.
-keep class com.k2fsa.sherpa.onnx.** { *; }
