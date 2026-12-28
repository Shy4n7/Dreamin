case $1 in half*) adb shell wm size 1080x2400; adb shell wm density 420;; *) adb shell wm size 540x1200; adb shell wm density 210;; esac; sleep 5
adb shell settings put global hide_error_dialogs 1
S=0
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a $S; done
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 20 adb logcat -G 8M; timeout 20 adb logcat -c; sleep 15
(adb logcat -s GLASS:I SHOT:I SpotifyImport:W QueueController:W AndroidRuntime:E > /tmp/live.log 2>&1 &)
case $1 in half-layer) T=GlassLightDeviceTest#r_layer; W=120;; half*) T=GlassLightDeviceTest#p_comeback; W=330;; button*) T=GlassLightDeviceTest#q_button; W=200;; net*) T=GlassLightDeviceTest#o_network; W=620;; background*) T=GlassLightDeviceTest#n_background; W=560;; *) W=100; T="CoverFramesTest#next CoverFramesTest#previous CoverFramesTest#ending CoverFramesTest#swipeNext CoverFramesTest#swipePrevious CoverFramesTest#half CoverFramesTest#reversed CoverFramesTest#quick CoverFramesTest#there";; esac
for t in $T; do
echo "## start $t"
timeout -k 5 $W adb shell am instrument --no-hidden-api-checks -w -e class com.shyan.dreamin.$t com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'
done
sleep 3; grep -v SHOT /tmp/live.log | sed 's/^/## /'; grep SHOT /tmp/live.log
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -40
pkill -9 -f 'adb logcat' ; true
