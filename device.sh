adb shell wm size 720x1600; adb shell wm density 280; sleep 5
adb shell settings put global hide_error_dialogs 1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a $1; done
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell dumpsys deviceidle whitelist +com.shyan.dreamin
timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 10
adb shell am force-stop com.google.android.apps.nexuslauncher; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
timeout 1500 adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.ItemMenuTest com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
adb logcat -d -s SHOT:I
echo "## crash lines $(adb logcat -b crash -d | wc -l)"; adb logcat -b crash -d | head -40
