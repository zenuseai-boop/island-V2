#!/bin/bash
# Double-click (macOS) or run in Terminal: uploads this whole project to GitHub in one go.
cd "$(dirname "$0")" || exit 1
echo "GitHub repo URL (e.g. https://github.com/yourname/mochi-island.git):"
read -r URL
[ -z "$URL" ] && { echo "No URL given."; exit 1; }
[ -d .git ] || git init -b main
git add -A
git commit -m "AndroidIsland 2.0.0" 2>/dev/null || echo "(nothing new to commit)"
git branch -M main
git remote remove origin 2>/dev/null
git remote add origin "$URL"
git push -u origin main && echo "Done! Open the repo > Actions tab to watch the APK build."
read -rp "Press Enter to close"
