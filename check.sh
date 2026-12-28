adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -G 8M; adb logcat -c
adb shell am instrument -w -e class com.shyan.dreamin.GlassLightDeviceTest com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -d -s SHOT:I LightRenderer:V | sed 's/^/@@/'
echo "=== release over debug"; adb install -r -g app/build/outputs/apk/release/app-release.apk
adb shell am start -W -n com.shyan.dreamin/.MainActivity; sleep 25; echo "release pid: $(adb shell pidof com.shyan.dreamin)"
echo "=== CRASH"; adb logcat -b crash -d | head -60
