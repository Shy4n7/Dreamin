W=$1; A=app/build/outputs/apk
case $W in typing) SZ=540x1200; DP=200;; *) SZ=1080x2400; DP=400;; esac
adb shell wm size $SZ; adb shell wm density $DP; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure show_ime_with_hard_keyboard 1
put() { adb install -r -g $1/$A/debug/app-debug.apk; adb install -r -g $1/$A/androidTest/debug/app-debug-androidTest.apk; adb shell dumpsys deviceidle whitelist +com.shyan.dreamin; }
put .
adb shell pm disable-user com.google.android.apps.nexuslauncher; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 5
(adb logcat -s GLASS:I SHOT:I LightRenderer:W AndroidRuntime:E > /tmp/live.log 2>&1 &)
t() { timeout -k 5 ${2:-900} adb shell am instrument --no-hidden-api-checks -w $3 -e class com.shyan.dreamin.$1 com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'; }
case $W in
  typing) for n in 1 2 3; do put base; t SearchReal#typing 240 "-e label before"; put .; t SearchReal#typing 240 "-e label after"; done;;
  *) t SearchReal#pages 500;;
esac
sleep 3; grep -v SHOT /tmp/live.log | sed 's/^/## /'; grep SHOT /tmp/live.log
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -40 | sed 's/^/## /'
pkill -9 -f 'adb logcat' ; true
