A=app/build/outputs/apk
adb shell wm size 540x1200; adb shell wm density 200; adb shell settings put global hide_error_dialogs 1
adb install -r -g $A/debug/app-debug.apk; adb install -r -g $A/androidTest/debug/app-debug-androidTest.apk
adb shell dumpsys deviceidle whitelist +com.shyan.dreamin; adb shell pm disable-user com.google.android.apps.nexuslauncher; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS; timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 5
timeout -k 5 700 adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.LyricsSkipTest#$2 com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner > /tmp/i.txt; sed 's/^/## /' /tmp/i.txt
timeout 30 adb logcat -d -s GLASS:I SHOT:I | sed 's/^/## /'
timeout 20 adb logcat -b crash -d > /tmp/c.txt; echo "## crash lines $(wc -l < /tmp/c.txt)"; head -30 /tmp/c.txt | sed 's/^/## /'
if [ $1 = after ]; then grep -q "OK (1 test)" /tmp/i.txt; else true; fi
