# Consumer ProGuard rules for :core:speech
-dontwarn com.google.mlkit.genai.speechrecognition.**
-dontwarn com.google.mlkit.genai.texttospeech.**
-keepclasseswithmembernames class com.deutschpath.core.speech.TinyAsrJniBridge {
    native <methods>;
}
