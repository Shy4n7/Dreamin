#!/bin/bash
# keeps the newest results on a throwaway branch
cd out || exit; [ -d .git ] || git init -q -b r .
git add -A; git -c user.name="Shyan Paul" -c user.email="132336657+Shy4n7@users.noreply.github.com" commit -qm "Simulator results $1" || true
git push -qf "https://x-access-token:$GH_TOKEN@github.com/$GITHUB_REPOSITORY" r:refs/heads/tmp/ios-web-results-$1
