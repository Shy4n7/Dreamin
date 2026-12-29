set -x
P=com.shyan.dreamin; D=/data/data/$P; N=Dreamin-v1.6.apk; FROM=$1; L=$2
pic() { local f=${L}_$1; set -- $f; adb exec-out screencap -p > $1.png; python3 -c "
from PIL import Image; import base64,io
i=Image.open('$1.png').convert('RGB'); i=i.resize((540,540*i.height//i.width)); b=io.BytesIO(); i.save(b,'JPEG',quality=86); s=base64.b64encode(b.getvalue()).decode()
[print('SHOT  : $1 %03d '%k+s[j:j+3000]) for k,j in enumerate(range(0,len(s),3000))]"; }
go() { adb shell am start -W -n $P/.MainActivity; sleep ${1:-15}; }
q() { adb shell "sqlite3 $D/databases/dreamin_db \"$1\""; }
adb root; adb wait-for-device; adb logcat -c; adb shell settings put global hide_error_dialogs 1
adb uninstall $P
if [ $L = v15 ]; then adb install -g $N || exit 1; go 12; pic fresh_install; adb uninstall $P; fi
echo "## ===== from $FROM"
adb install -g $FROM || exit 1; go 15; echo "## before: $(adb shell dumpsys package $P | grep versionName)"; adb shell am force-stop $P
adb shell "echo keep > $D/files/marker; ls -i $D/databases" | tee before.txt
T=1798500000000
q "insert into playlists(id,name,createdAt) values(7,'Old one',$T);"
for i in 1 2 3; do q "insert into favorites values('fav$i','Favourite $i','Someone','',$T); insert into playlist_songs(playlistId,songId,title,artist,artworkUrl,position) values(7,'p$i','Song $i','Someone','',$i); insert into downloaded_songs values('d$i','Download $i','Someone','',200000,'$D/files/downloads/d$i.m4a',3000000,$T);"; done
for i in 1 2 3 4 5 6 7 8; do q "insert into play_history(songId,title,artist,artworkUrl,durationMs,playedAt) values('h$i','Heard $i','Someone','',200000,$(( ($(date +%s) - 86400 - i * 300) * 1000 )));"; done
U=$(adb shell stat -c %u $D/files); adb shell "mkdir -p $D/files/downloads; for i in 1 2 3; do head -c 3000000 /dev/zero > $D/files/downloads/d\$i.m4a; done; chown -R $U:$U $D/files/downloads $D/databases; restorecon -R $D/files $D/databases"
c() { q "select (select count(*) from favorites)||' favourites, '||(select count(*) from playlists)||' playlists, '||(select count(*) from playlist_songs)||' songs in them, '||(select count(*) from downloaded_songs)||' downloads'"; }
echo "## before: $(c), files $(adb shell ls $D/files/downloads | wc -l)"; go 20; pic old_app; adb shell uiautomator dump /sdcard/u.xml >/dev/null; echo "## old app says: $(adb shell cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]*(1\.6|pdate)[^"]*"' | sort -u | tr '\n' ' ')"; adb shell am force-stop $P; echo "## in the old app: $(c)"
adb install -r $N || exit 1
echo "## marker: $(adb shell cat $D/files/marker)"
adb shell "ls -i $D/databases" > after.txt; diff before.txt after.txt && echo "## DATA KEPT"
go 25; pic after_update
echo "## after: $(c), files $(adb shell ls $D/files/downloads | wc -l)"
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); adb shell input tap $(( ${W%x*} * 77 / 100 )) $(( ${W#*x} * 94 / 100 )); sleep 5; pic after_library; echo "## after: $(adb shell dumpsys package $P | grep versionName)"
echo "## running pid: $(adb shell pidof $P)"
echo "## crash log lines: $(adb logcat -b crash -d | wc -l)"; adb logcat -b crash -d | head -40
