adb shell settings put global hide_error_dialogs 1
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell dumpsys deviceidle whitelist +com.shyan.dreamin
adb logcat -G 8M; adb logcat -c
adb shell am instrument -w -e class com.shyan.dreamin.GlassLightDeviceTest#c_wholeApp com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
adb logcat -d -s GLASS:I LightRenderer:V READOUT:I | sed 's/^/## /'
adb logcat -d -s SHOT:I
echo "## crash lines $(adb logcat -b crash -d | wc -l)"; adb logcat -b crash -d | head -40
