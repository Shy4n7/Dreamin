mkdir -p out
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -G 8M; adb logcat -c
for t in a_smoothness b_stress; do
  adb shell am instrument -w -e class com.shyan.dreamin.GlassLightDeviceTest#$t com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | tee out/$t.txt
done
adb logcat -d > out/logcat.txt
adb logcat -b crash -d > out/crash.txt
adb pull /sdcard/Android/data/com.shyan.dreamin/files out/files || true
echo "=== RESULT"; grep -E "GLASS|LightRenderer" out/logcat.txt; echo "=== CRASH"; head -80 out/crash.txt
