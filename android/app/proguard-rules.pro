# The page calls these through the JavaScript bridge
-keepclassmembers class io.github.prince25stu.bephaedra.Bridge {
    @android.webkit.JavascriptInterface <methods>;
}

# ONNX Runtime (Block (Private) image check) is called through JNI
-keep class ai.onnxruntime.** { *; }

# block.html (the Atwood Lock screen) calls these
-keepclassmembers class io.github.prince25stu.bephaedra.FocusService$BlockJs {
    @android.webkit.JavascriptInterface <methods>;
}
