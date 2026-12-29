W=$1; A=app/build/outputs/apk
case $W in cost|speed|scroll|headerreal|comeback) SZ=540x1200; DP=200;; *) SZ=1080x2400; DP=400;; esac
adb shell wm size $SZ; adb shell wm density $DP
S=1; [ $W = menu ] && S=0
[ $W = home ] && adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural
[ $W = pages ] && { adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; adb shell cmd overlay list | grep navbar | sed 's/^/## /'; }
sleep 5
[ $W = headerscroll ] || adb shell settings put global dreamin_quiet 1
adb shell settings put global hide_error_dialogs 1
for a in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $a $S; done
put() { adb install -r -g $1/$A/debug/app-debug.apk; adb install -r -g $1/$A/androidTest/debug/app-debug-androidTest.apk; adb shell dumpsys deviceidle whitelist +com.shyan.dreamin; }
put .
adb shell pm disable-user com.google.android.apps.nexuslauncher; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
timeout 20 adb logcat -G 16M; timeout 20 adb logcat -c; sleep 8
(adb logcat -s GLASS:I SHOT:I LightRenderer:W AndroidRuntime:E > /tmp/live.log 2>&1 &)
(for i in $(seq 1 60); do sleep 30; a=$(stat -c %Y /tmp/live.log); [ $(( $(date +%s) - a )) -gt 500 ] && { P=$(timeout 10 adb shell pidof com.shyan.dreamin); echo "## SILENT, pid $P"; timeout 20 adb shell top -b -n 1 | head -14 | sed 's/^/## /'; timeout 40 adb shell su root debuggerd -b $P | grep -A14 -E '"(.*yan.dreamin|main|DreaminLight|RenderThread|Instr.*)"' | head -70 | sed 's/^/## /'; timeout 20 adb shell am force-stop com.shyan.dreamin; break; }; done) &
t() { timeout -k 5 ${2:-900} adb shell am instrument --no-hidden-api-checks -w $3 -e class com.shyan.dreamin.$1 com.shyan.dreamin.test/androidx.test.runner.AndroidJUnitRunner | sed 's/^/## /'; }
C() { adb shell pm clear com.shyan.dreamin; adb shell settings put secure x 1; }
T() { echo "## == $1"; t $1 600; adb shell am force-stop com.shyan.dreamin; sleep 2; }
case $W in
  speed) for n in 1 2; do put base; t BarSpeed#pausecost 200 "-e label before"; put .; t BarSpeed#pausecost 200 "-e label after"; done;;
  scroll) put base; t BarSpeed#playlist 240 "-e label before"; put .; t BarSpeed#playlist 240 "-e label after";;
  menu) t ItemMenuTest 1200;;
  headerreal) t BarSpeed#header 400;;
  lyrics|ownlines|jump|sleep|rewind|cost) t NewScreens#$W 1500;;
  finder) t FinderReal#finder 900;;
  options) t FinderReal#options 1500;;
  sleeppage) t FinderReal#sleeppage 400;;
  over) t FinderReal#over 900;;
  sleep) T CatCardReal#e_sleep;;
  together) t FinderReal#together 900;;
  fresh) T FirstOpeningReal#i_colours; C; T FirstOpeningReal#h_english; C; T FirstOpeningReal#g_backup; C; T YourDreaminReal#a_newInstall; T YourDreaminReal#b_needs;;
  cat) T CatCardReal#f_favourites; C; adb shell cmd connectivity airplane-mode enable; sleep 5; T CatCardReal#a_offline; adb shell cmd connectivity airplane-mode disable; sleep 10; T CatCardReal#c_backOnline; T CatCardReal#e_sleep;;
  search) t SearchReal#pages 600;;
  lyricskip) t FinderReal#lyricskip 500;;
  drag) t FinderReal#dragging 500;;
  bar) t FinderReal#bar 900; timeout 20 adb shell am force-stop com.shyan.dreamin; sleep 3; t FinderReal#again 400;;
  phone) t FinderReal#phone 1500;;
  comeback) t BarSpeed#comeback 400 "-e label after";;
  leak) t SongSwitchLeakTest;;
  *) t BarPictures#$W 900;;
esac
sleep 3; grep -v SHOT /tmp/live.log | sed 's/^/## /'; grep SHOT /tmp/live.log
echo "## crash lines $(timeout 20 adb logcat -b crash -d | wc -l)"; timeout 20 adb logcat -b crash -d | head -40 | sed 's/^/## /'
kill $(jobs -p); pkill -9 -f 'adb logcat' ; true
