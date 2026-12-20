# Rules for the release build (R8).
#
# kotlinx.serialization (used by the :domain module to save machines) ships its own consumer rules,
# so none are repeated here. If a release build ever fails to read or write a machine file, check the
# kotlinx.serialization rules first, then add a -keep for the class named in the error.

# The on-device model runtime (LiteRT-LM) is called from native code through JNI. The library ships no consumer
# rules, so without these R8 renames or removes the methods the native side looks up by name and the model fails
# to load at run time (the build itself still succeeds). The narrator catches that failure and falls back to the
# fixed template text, but the feature would silently never work in a release build.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn com.google.ai.edge.litert.**
