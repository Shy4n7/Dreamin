A=app/build/outputs/apk; P=com.shyan.dreamin
adb shell settings put global hide_error_dialogs 1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a 0; done
adb install $A/debug/app-debug.apk; adb install -r -g $A/androidTest/debug/app-debug-androidTest.apk
timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 8
(adb logcat -s GLASS:I SHOT:I AndroidRuntime:E SpotifyImport:W MusicVM:D YtFallback:D AudioStreamResolver:D StreamResolver:D MusicService:W YouTubeTrackResolver:W > /tmp/live.log 2>&1 &)
: > /tmp/ins.log; bad=0
run() { echo "## == $1"; timeout 600 adb shell am instrument -w -e class com.shyan.dreamin.FirstOpeningReal#$1 $P.test/androidx.test.runner.AndroidJUnitRunner > /tmp/one.log; sed 's/^/## /' /tmp/one.log | cut -c1-600; grep -q '^OK' /tmp/one.log || bad=1; adb shell am force-stop $P; sleep 2; }
clean() { adb shell pm clear $P; adb shell settings put secure x 1; }
run i_colours; clean; run g_backup; clean; run h_english
sleep 3; grep -v SHOT /tmp/live.log | sed 's/^/## /'; grep SHOT /tmp/live.log
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -60 | sed 's/^/## /'
pkill -9 -f 'adb logcat'; exit $bad
