if [ "$1" != speed ]; then adb shell wm size 1080x2400; adb shell wm density 400; T="HomeLightPictures#$1"; S=1; else adb shell wm size 540x1200; adb shell wm density 200; T="HomeLightSpeed#speed"; S=1; fi
[ "$1" = leak ] && T=SongSwitchLeakTest
sleep 5
adb shell settings put global dreamin_quiet 1
adb shell settings put global hide_error_dialogs 1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a $S; done
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell dumpsys deviceidle whitelist +com.shyan.dreamin
adb shell pm disable-user com.google.android.apps.nexuslauncher; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 10
(adb logcat -s GLASS:I SHOT:I LightRenderer:W AndroidRuntime:E > /tmp/live.log 2>&1 &)
for t in $T; do echo "## start $t"; timeout -k 5 900 adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.$t com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'; done
sleep 3; grep -v SHOT /tmp/live.log | sed 's/^/## /'; grep SHOT /tmp/live.log
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -40 | sed 's/^/## /'
pkill -9 -f 'adb logcat' ; true
