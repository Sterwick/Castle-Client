#!/usr/bin/env bash
# Finish the Castle Client folder build once the in-flight client link exits.
# One link at a time: client -> mesh -> server -> deploy.
set -uo pipefail

cd /Users/elisterbenz/Downloads/CastleClient262 || exit 1
LOG=/tmp/castle-chain.log
exec >>"$LOG" 2>&1

CLIENT_GEN=target_teavm_wasm_gc/build/generated/teavm/wasm-gc
LOCK=wasm-toolchain/generated/standalone-link-cache/operation.lock

stamp() { date '+[chain %H:%M:%S]'; }

# Remove the cache lock only when its owner is gone.
clear_stale_lock() {
	if [ -f "$LOCK" ]; then
		local owner_pid
		owner_pid=$(sed -n 's/.*"pid":\([0-9]*\).*/\1/p' "$LOCK" | head -1)
		if [ -n "$owner_pid" ] && kill -0 "$owner_pid" 2>/dev/null; then
			echo "$(stamp) lock still held by live PID $owner_pid; waiting"
			while kill -0 "$owner_pid" 2>/dev/null; do sleep 10; done
		fi
		rm -f "$LOCK"
	fi
}

echo "$(stamp) waiting for the client link (PID 341) to exit"

last_report=0
while kill -0 341 2>/dev/null; do
	now=$(date +%s)
	# The linker only logs at phase/progress milestones, so echo the latest one
	# periodically; otherwise a long phase looks like a hang.
	if [ $((now - last_report)) -ge 120 ]; then
		echo "$(stamp) client link still running: $(grep -E 'phase=|progress=' /tmp/castle-client-link2.log | tail -1)"
		last_report=$now
	fi
	sleep 10
done

echo "$(stamp) client link process gone"
echo "--- last client link lines ---"
tail -6 /tmp/castle-client-link2.log

if [ ! -s "$CLIENT_GEN/classes.wasm" ]; then
	echo "$(stamp) ERROR: client link produced no classes.wasm; stopping so nothing else runs against a broken tree"
	exit 1
fi
echo "$(stamp) client image: $(ls -la "$CLIENT_GEN/classes.wasm" | awk '{print $5" bytes"}')"

clear_stale_lock
echo "$(stamp) linking mesh worker"
npm run link:mesh || { echo "$(stamp) ERROR: mesh link failed"; exit 1; }

clear_stale_lock
echo "$(stamp) linking server worker"
npm run link:server || { echo "$(stamp) ERROR: server link failed"; exit 1; }

clear_stale_lock
echo "$(stamp) deploying the web folder"
npm run deploy:web || { echo "$(stamp) ERROR: deploy failed"; exit 1; }

echo "$(stamp) DONE - start the site with: npm run serve:web"
