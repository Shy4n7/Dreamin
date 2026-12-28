A=app/build/outputs/apk
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure show_ime_with_hard_keyboard 1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a 0; done
adb install -r -g $A/debug/app-debug.apk; adb install -r -g $A/androidTest/debug/app-debug-androidTest.apk; adb shell dumpsys deviceidle whitelist +com.shyan.dreamin
timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 8
(adb logcat -s GLASS:I SHOT:I AndroidRuntime:E UpdateCheck:D Backup:D > /tmp/live.log 2>&1 &)
timeout 900 adb shell am instrument -w -e class com.shyan.dreamin.SmallFixes com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/ins.log | sed 's/^/## /'
sleep 3; grep -v SHOT /tmp/live.log | sed 's/^/## /'; grep SHOT /tmp/live.log
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -40 | sed 's/^/## /'
pkill -9 -f 'adb logcat'; grep -q '^OK' /tmp/ins.log
