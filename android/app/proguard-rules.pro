# The page calls these through the JavaScript bridge
-keepclassmembers class io.github.prince25stu.bephaedra.Bridge {
    @android.webkit.JavascriptInterface <methods>;
}

# ONNX Runtime (Block (Private) image check) is called through JNI
-keep class ai.onnxruntime.** { *; }
