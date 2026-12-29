A=app/build/outputs/apk
adb shell wm size 1080x2400; adb shell wm density 400; sleep 4
adb shell settings put global hide_error_dialogs 1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a 1; done
adb install -r -g $A/debug/app-debug.apk; adb install -r -g $A/androidTest/debug/app-debug-androidTest.apk; adb shell dumpsys deviceidle whitelist +com.shyan.dreamin
adb shell pm disable-user com.google.android.apps.nexuslauncher; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 6
(adb logcat -s GLASS:I SHOT:I AndroidRuntime:E > /tmp/live.log 2>&1 &)
timeout -k 5 1200 adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.NewLookReal com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
sleep 3; grep -v SHOT /tmp/live.log | sed 's/^/## /'; grep SHOT /tmp/live.log
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -40 | sed 's/^/## /'
pkill -9 -f 'adb logcat' ; true
