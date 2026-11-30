# OMCut – Android video editor (Kotlin, Compose, Media3 1.4.1)

Build: push to GitHub -> Actions -> "Build OMCut APK" -> download artifact `OMCut-debug-apk`.
The workflow generates the binary `gradle-wrapper.jar` automatically if it is missing
(it cannot be bundled in this ZIP). Locally: `gradle wrapper --gradle-version 8.7`, then `./gradlew assembleDebug`.

Notes
- Preview runs the same shader chain as the export, on frames resized to 540p short side.
- Frame rate 30 drops frames above 30 fps; 60 keeps up to 60 fps (a 30 fps source stays 30).
- Video overlays: still frame in preview, sampled at 10 fps in the export (slower export).
- Music offset = position inside the music file where playback starts.
