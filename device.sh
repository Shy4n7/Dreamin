adb shell settings put global hide_error_dialogs 1
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell dumpsys deviceidle whitelist +com.shyan.dreamin
adb logcat -G 8M; adb logcat -c
(for i in 1 2 3 4 5 6 7 8 9; do sleep 50; echo "## $(date +%T) $(adb shell dumpsys meminfo com.shyan.dreamin | grep -E 'Native Heap  |Graphics:|GL mtrack|EGL mtrack|Gfx dev|TOTAL PSS|Private Other|Unknown' | tr -s ' ' | tr '\n' ';')"; done) &
adb shell am instrument -w -e class com.shyan.dreamin.GlassLightDeviceTest#d_memory com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
adb logcat -d -s GLASS:I LightRenderer:V READOUT:I | sed 's/^/## /'
adb logcat -d -s SHOT:I
echo "## crash lines $(adb logcat -b crash -d | wc -l)"; adb logcat -b crash -d | head -40
