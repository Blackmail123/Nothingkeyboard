# Entry points instantiated by Android OS / Manifest
-keep public class com.example.nothingkeyboard.NothingIME {
    public <init>();
}
-keep public class com.example.nothingkeyboard.MainActivity {
    public <init>();
}

# Preserve line numbers so build/mapping.txt can decode crash traces
-keepattributes SourceFile,LineNumberTable
