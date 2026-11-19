#!/usr/bin/env bash
# Relink the client with the Castle Client "Mods" title-screen button, then
# redeploy the folder. Mesh and server are untouched, so they are not relinked.
set -uo pipefail

cd /Users/elisterbenz/Downloads/CastleClient262 || exit 1
LOG=/tmp/castle-relink.log
exec >>"$LOG" 2>&1

stamp() { date '+[relink %H:%M:%S]'; }

echo "$(stamp) client link start (precise, FULL)"
npm run link:client
status=$?
if [ "$status" -ne 0 ]; then
	echo "$(stamp) ERROR: client link failed with status $status"
	exit 1
fi

echo "$(stamp) client link finished: $(ls -la target_teavm_wasm_gc/build/generated/teavm/wasm-gc/classes.wasm | awk '{print $5" bytes"}')"
echo "$(stamp) deploying"
npm run deploy:web || { echo "$(stamp) ERROR: deploy failed"; exit 1; }
echo "$(stamp) DONE - reload http://127.0.0.1:8000/"
