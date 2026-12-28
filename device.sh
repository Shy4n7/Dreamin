A=$1; shift
adb shell wm size 720x1600; adb shell wm density 280; sleep 5
adb shell settings put global hide_error_dialogs 1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a $A; done
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell dumpsys deviceidle whitelist +com.shyan.dreamin
timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 10
adb shell am force-stop com.google.android.apps.nexuslauncher
for t in "$@"; do
echo "## TEST $t animations $A"
timeout 200 adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.ItemMenuTest#$t com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
timeout 40 adb logcat -d -s SHOT:I; timeout 20 adb logcat -c
done
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -40
true
