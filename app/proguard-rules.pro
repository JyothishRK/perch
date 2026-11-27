# Readable stack traces (deobfuscate with app/build/outputs/mapping/release/mapping.txt).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# No app-specific keeps are needed today: JSON goes through the kotlinx JsonElement tree API, there are
# no @Serializable / Gson models and no @JavascriptInterface. Room, Hilt, OkHttp, Coil and Play services
# ship consumer rules. Add a rule here only with a comment naming the reflective call site.
