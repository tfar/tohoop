# zstd-kmp (ADR-0033): its native code finds classes and fields by name
# (inputBytesProcessed, outputBytesProcessed). The library ships no R8 rules.
-keep class com.squareup.zstd.** { *; }
