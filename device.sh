adb shell wm size 540x1200; adb shell wm density 210; sleep 5
adb shell settings put global hide_error_dialogs 1
S=0; [ "$1" = background ] && S=1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a $S; done
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 20 adb logcat -G 8M; timeout 20 adb logcat -c; sleep 15
case $1 in background) T=GlassLightDeviceTest#n_background; W=700;; *) W=120; T="CoverFramesTest#next CoverFramesTest#previous CoverFramesTest#ending CoverFramesTest#swipeNext CoverFramesTest#swipePrevious CoverFramesTest#half CoverFramesTest#reversed CoverFramesTest#quick CoverFramesTest#there";; esac
for t in $T; do
timeout -k 5 $W adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.$t com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
timeout -k 5 30 adb logcat -d -s GLASS:I LightRenderer:V SpotifyImport:W QueueController:W | sed 's/^/## /'
timeout -k 5 60 adb logcat -d -s SHOT:I
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -40
timeout 20 adb logcat -c
done
