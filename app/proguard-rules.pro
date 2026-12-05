# Regras R8 da aplicacao (Etapa 14, tarefa 14.2).
#
# As bibliotecas com codigo nativo/reflexao ja trazem regras de consumidor
# (proguard.txt dentro do AAR), aplicadas automaticamente pelo R8:
#
# - org.maplibre.gl:android-sdk 13.8.0  -> org.maplibre.**, Gson, enums JNI
# - io.github.rallista:valhalla-mobile 0.6.6 -> ValhallaHttpClient/Response
#   (acessados via JNI por nome), modelos Moshi config/api, kotlin.Metadata
# - com.stadiamaps.ferrostar:core 0.59.0 -> com.sun.jna.**, uniffi.ferrostar.**
#
# Metodos nativos em si sao preservados pelo proguard-android-optimize.txt
# (keep de classes com metodos <native>).

# Stack traces legiveis no crash-log.txt local (Etapa 12, 12.5).
-keepattributes LineNumberTable
-renamesourcefileattribute SourceFile

# Room e Hilt ja trazem suas proprias regras de consumidor; nao duplicar.
