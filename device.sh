adb shell settings put global hide_error_dialogs 1
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell dumpsys deviceidle whitelist +com.shyan.dreamin
adb logcat -G 8M; adb logcat -c
for t in g_switching; do
adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.GlassLightDeviceTest#$t com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
done
adb shell am instrument -w -e class com.shyan.dreamin.SongSwitchLeakTest com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed "s/^/## LEAK /"
adb logcat -d -s GLASS:I LightRenderer:V SpotifyImport:W | sed 's/^/## /'
adb logcat -d -s SHOT:I
echo "## crash lines $(adb logcat -b crash -d | wc -l)"; adb logcat -b crash -d | head -40
