adb shell wm size 540x1200; adb shell wm density 210; sleep 5
adb shell settings put global hide_error_dialogs 1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a 1; done
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 20 adb logcat -G 8M; timeout 20 adb logcat -c; sleep 15
case $1 in background) T=GlassLightDeviceTest#n_background;; *) T=CoverFramesTest;; esac
for t in $T; do
timeout 600 adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.$t com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
done
adb logcat -d -s GLASS:I LightRenderer:V SpotifyImport:W | sed 's/^/## /'
adb logcat -d -s SHOT:I
echo "## crash lines $(adb logcat -b crash -d | wc -l)"; adb logcat -b crash -d | head -40
