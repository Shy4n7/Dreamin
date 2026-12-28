#!/bin/bash
# usage: run.sh <name> <case>; runs the page in the newest iPhone simulator of this Xcode
set -x; export OUT=$PWD/out/$1; mkdir -p "$OUT"; xcodebuild -version | tee $OUT/xcode.txt
UDID=$(xcrun simctl list devices available -j | python3 -c "
import json,sys,re
d=json.load(sys.stdin)['devices'];b=[]
for r,v in d.items():
  m=re.search(r'iOS-(\d+)-(\d+)',r)
  if m:b+=[((int(m[1]),int(m[2])),'Pro' in x['name'],x['name'],x['udid'],r) for x in v if x['name'].startswith('iPhone') and 'Max' not in x['name']]
b.sort();print(b[-1][3]);print(b[-1][2:],file=sys.stderr)" 2>>$OUT/xcode.txt)
python3 server.py & (cd ui && xcodegen generate)
(xcodebuild build-for-testing -project ui/Check.xcodeproj -scheme Check -destination "id=$UDID" -derivedDataPath dd > $OUT/build.log 2>&1) & B=$!
xcrun simctl boot $UDID; xcrun simctl bootstatus $UDID; wait $B
# warm Safari up, so its slow first start is over before the test
for k in 1 2 3; do xcrun simctl openurl $UDID http://localhost:8123/ && break; sleep 15; done
for k in $(seq 1 24); do grep -q '"ev": "sw-ok"' $OUT/events.jsonl 2>/dev/null && break; sleep 5; done; sleep 20
( n=0; while true; do
    s=$(xcrun simctl spawn $UDID notifyutil -g com.apple.springboard.lockstate 2>/dev/null | awk '{print $2}')
    b=$(xcrun simctl spawn $UDID notifyutil -g com.apple.springboard.hasBlankedScreen 2>/dev/null | awk '{print $2}')
    echo "$(python3 -c 'import time;print(int(time.time()*1000))') locked=$s blank=$b" >> $OUT/lock.txt
    m=$(grep '"src": "test"' $OUT/events.jsonl 2>/dev/null | tail -1 | sed 's/.*"ev": "\([^"]*\)".*/\1/')
    if [ "$m" != "$p" ]; then p=$m; n=$((n+1)); xcrun simctl io $UDID screenshot --type=jpeg $OUT/$(printf %02d $n)-$m.jpg >/dev/null 2>&1; fi
    sleep 1; done ) & W=$!
( while true; do sleep 45; ./push.sh $1; done ) & P=$!
TEST_RUNNER_CASE=$2 xcodebuild test-without-building -project ui/Check.xcodeproj -scheme Check -destination "id=$UDID" -derivedDataPath dd > $OUT/test.log 2>&1; echo "exit $?" | tee -a $OUT/xcode.txt
kill $W $P; tail -c 300000 $OUT/test.log > $OUT/t && mv $OUT/t $OUT/test.log; wc -l $OUT/events.jsonl
