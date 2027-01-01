# Rules for release-minified instrumentation tests (testBuildType = "release")
-keep class androidx.tracing.** { *; }
-keep class androidx.test.** { *; }
-keep class org.junit.** { *; }
-keep class junit.** { *; }
-keep class okhttp3.mockwebserver.** { *; }
-keep class app.nastavnik.**Test { *; }
-keep class app.nastavnik.**Test$* { *; }

-dontwarn androidx.tracing.**
-dontwarn androidx.test.**
-dontwarn org.junit.**
-dontwarn junit.**
-dontwarn org.hamcrest.**
