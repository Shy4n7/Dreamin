set -x
D=/data/data/com.shyan.dreamin
adb root; adb wait-for-device; adb logcat -c
adb install -g v1.5.apk || exit 1; adb shell am start -W -n com.shyan.dreamin/.MainActivity; sleep 12; adb shell am force-stop com.shyan.dreamin
adb install -r -g current.apk || exit 1
adb shell am start -W -n com.shyan.dreamin/.MainActivity; sleep 20
adb shell am force-stop com.shyan.dreamin
adb shell "echo keep > $D/files/marker; ls -i $D/databases" | tee before.txt
adb install -r Dreamin-playlists-2.apk || exit 1
echo "## marker: $(adb shell cat $D/files/marker)"
adb shell "ls -i $D/databases" > after.txt; diff before.txt after.txt && echo "## DATA KEPT"
adb shell am start -W -n com.shyan.dreamin/.MainActivity; sleep 20
echo "## running pid: $(adb shell pidof com.shyan.dreamin)"
echo "## crash log lines: $(adb logcat -b crash -d | wc -l)"; adb logcat -b crash -d | head -40

adb logcat -d -s READOUT:I | tail -8 | sed "s/^/## /"
