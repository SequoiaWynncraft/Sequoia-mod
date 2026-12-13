#!/usr/bin/env bash
# Plays one bridge rig script in a headless dev client, once per ref, and collects the screenshots.
#
#   scripts/rig-run.sh [--res WxH] [--out DIR] [--base-port N] [--backend DIR] [--overlay DIR] SCRIPT [REF...]
#
# With no REF it runs this tree. Each REF runs from a detached worktree under
# ~/.cache/sequoia-rig/wt/<sha12>, made once and reused, with this tree's script runner
# (RigScript.java and RigSteps.java) copied in, so one script drives old and new refs alike.
# --backend DIR starts `./gradlew bridgeRig` in that sequoia-backend checkout on --base-port and
# stops it at the end; without it, a rig must already be running there. --overlay DIR copies every
# file under DIR into each launch's run folder, such as mods/ jars and Wynntils or WynnExtras config,
# and puts the run folder back afterwards.
# See docs/local-bridge-rig.md.
set -euo pipefail

usage() {
	sed -n '2,4p' "$0" | sed 's/^# \{0,1\}//' >&2
	exit 2
}

MOD=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
CACHE=${SEQUOIA_RIG_CACHE:-$HOME/.cache/sequoia-rig}
RES=1280x720
OUT=""
BASE=18440
BACKEND=""
OVERLAY=""
while [[ $# -gt 0 ]]; do
	case $1 in
	--res) RES=$2 && shift 2 ;;
	--out) OUT=$2 && shift 2 ;;
	--base-port) BASE=$2 && shift 2 ;;
	--backend)
		BACKEND=$(cd "$2" 2>/dev/null && pwd) || { echo "rig-run: no directory $2" >&2 && exit 2; }
		shift 2
		;;
	--overlay)
		OVERLAY=$(cd "$2" 2>/dev/null && pwd) || { echo "rig-run: no directory $2" >&2 && exit 2; }
		shift 2
		;;
	-h | --help) usage ;;
	-*) echo "rig-run: unknown option $1" >&2 && usage ;;
	*) break ;;
	esac
done
[[ $# -ge 1 ]] || usage
SCRIPT=$(realpath "$1")
shift
REFS=("$@")
[[ $RES =~ ^[0-9]+x[0-9]+$ ]] || { echo "rig-run: --res is WxH, such as 1280x720" >&2 && exit 2; }
WIDTH=${RES%x*}
HEIGHT=${RES#*x}
OUT=$(realpath -m "${OUT:-$CACHE/out/$(date +%Y%m%d-%H%M%S)}")
if [[ -n $BACKEND ]]; then
	RIG_DIR=$CACHE/rig-$BASE
else
	RIG_DIR=${BRIDGE_RIG_DIR:-$HOME/.cache/sequoia-bridge-rig}
fi
PACK=${SEQUOIA_WYNN_PACK:-$HOME/.cache/sequoia-bridge-rig/wynncraft.zip}
PACK_NAME=sequoia-rig-wynncraft.zip
EMOJIS=${SEQUOIA_RIG_EMOJIS:-$CACHE/emojis.json}
SLOTS=${SEQUOIA_HEAVY_SLOTS:-2}
MIN_FREE_KIB=$((${SEQUOIA_RIG_MIN_FREE_GIB:-6} * 1024 * 1024))
RUNTIME=${XDG_RUNTIME_DIR:-/run/user/$(id -u)}
WORK=$(mktemp -d "$CACHE/run.XXXXXX" 2>/dev/null || { mkdir -p "$CACHE" && mktemp -d "$CACHE/run.XXXXXX"; })
START=$SECONDS
FAILED=0

log() { echo "$(date +%T) rig-run: $*" >&2; }

# What this run started, and what it must put back; cleanup() handles each.
RIG_PID=""
SWAY_PID=""
CLIENT_PID=""
SLOT_FD=""
DIR_FD=""
RESTORE_DIR=""

stop_group() { # PID SIGNAL SECONDS: signal the process group PID leads, wait, then kill it
	local pid=$1 signal=$2 wait=$3
	[[ -n $pid ]] && kill -0 "$pid" 2>/dev/null || return 0
	kill "-$signal" -- "-$pid" 2>/dev/null || true
	for ((i = 0; i < wait * 2; i++)); do
		kill -0 "$pid" 2>/dev/null || return 0
		sleep 0.5
	done
	kill -KILL -- "-$pid" 2>/dev/null || true
}

# The run-folder files a launch changes: the ones every launch sets, and the overlay's.
run_files() {
	echo options.txt
	echo config/sequoia.json
	echo config/sequoia/cache/rank-profiles.json
	[[ -z $OVERLAY ]] || (cd "$OVERLAY" && find . -type f -printf '%P\n')
}

restore_run_dir() {
	[[ -n $RESTORE_DIR ]] || return 0
	local run=$RESTORE_DIR/run file
	for file in $(run_files); do
		if [[ -e $WORK/saved/$file ]]; then
			cp "$WORK/saved/$file" "$run/$file"
		else
			rm -f "$run/$file"
		fi
	done
	rm -f "$run/resourcepacks/$PACK_NAME"
	rm -rf "$WORK/saved"
	RESTORE_DIR=""
}

# Holds checkout DIR for this run until unlock_dir: two runs on one checkout would switch its commit
# and its run folder under each other.
lock_dir() {
	mkdir -p "$CACHE/locks"
	exec {DIR_FD}>"$CACHE/locks/$(echo -n "$1" | sha1sum | cut -c1-16).lock"
	if ! flock -n "$DIR_FD"; then
		log "waiting for another run on $1"
		flock "$DIR_FD"
	fi
}

unlock_dir() {
	[[ -n $DIR_FD ]] || return 0
	exec {DIR_FD}>&-
	DIR_FD=""
}

release_slot() {
	[[ -n $SLOT_FD ]] || return 0
	exec {SLOT_FD}>&-
	SLOT_FD=""
}

# shellcheck disable=SC2329 # trap runs it
cleanup() {
	stop_group "$CLIENT_PID" TERM 20
	CLIENT_PID=""
	stop_group "$SWAY_PID" TERM 10
	SWAY_PID=""
	restore_run_dir
	release_slot
	unlock_dir
	# Ctrl-C lets the rig stop its backend and remove its database container.
	stop_group "$RIG_PID" INT 60
	RIG_PID=""
	rm -rf "$WORK"
}
trap cleanup EXIT
trap 'exit 130' INT TERM

ports_free() {
	local port
	for port in $((BASE + 3)) $((BASE + 4)) $((BASE + 5)) $((BASE + 6)) $((BASE + 7)) $((BASE + 8)); do
		if ss -Hltn "sport = :$port" | grep -q .; then
			echo "$port"
			return 1
		fi
	done
}

start_backend() {
	local busy
	if ! busy=$(ports_free); then
		log "port $busy is taken: another rig runs on base $BASE; pick another --base-port"
		exit 1
	fi
	take_slot
	mkdir -p "$RIG_DIR"
	log "starting the backend rig in $BACKEND on base $BASE ($RIG_DIR)"
	(
		cd "$BACKEND"
		export BRIDGE_RIG_BASE_PORT=$BASE BRIDGE_RIG_DIR=$RIG_DIR
		# The guilds' emoji lists, so custom emotes resolve as players see them, not as :name: text.
		[[ -n ${BRIDGE_RIG_EMOJIS:-} || ! -f $EMOJIS ]] || export BRIDGE_RIG_EMOJIS=$EMOJIS
		exec setsid systemd-run --user --scope -q -p MemoryMax=3G -p MemorySwapMax=2G -- mise x -- ./gradlew --no-daemon bridgeRig
	) >"$OUT/backend-rig.log" 2>&1 &
	RIG_PID=$!
	for ((i = 0; i < 600; i++)); do
		grep -q "Sequoia bridge rig is running" "$OUT/backend-rig.log" && break
		kill -0 "$RIG_PID" 2>/dev/null || { log "the backend rig stopped; see $OUT/backend-rig.log" && exit 1; }
		sleep 1
	done
	grep -q "Sequoia bridge rig is running" "$OUT/backend-rig.log" || { log "the backend rig did not start in 10 minutes" && exit 1; }
	log "backend rig up after $((SECONDS - START)) s"
}

# The run's own worktree for REF, made once and reused.
worktree_for() {
	local sha=$1 dir=$CACHE/wt/${1:0:12}
	if [[ ! -e $dir/.git ]]; then
		mkdir -p "$CACHE/wt"
		git -C "$MOD" worktree add -q --detach "$dir" "$sha" >&2
		mise trust -q "$dir/mise.toml" >&2
	fi
	git -C "$dir" checkout -q --detach --force "$sha" >&2
	# This tree's script runner, so the script means the same on every ref; LocalBridgeRig and the
	# guild chat line it builds stay the ref's own.
	cp "$MOD/src/main/java/com/seqwawa/seq/dev/RigScript.java" "$MOD/src/main/java/com/seqwawa/seq/dev/RigSteps.java" \
		"$dir/src/main/java/com/seqwawa/seq/dev/"
	local samples=src/main/java/com/seqwawa/seq/ui/unlock/PartySamples.java
	cp "$MOD/$samples" "$dir/$samples"
	echo "$dir"
}

take_slot() {
	local k waited=0 free timeout=0
	mkdir -p "$RUNTIME/sequoia-heavy"
	while :; do
		for ((k = 1; k <= SLOTS; k++)); do
			exec {SLOT_FD}>"$RUNTIME/sequoia-heavy/slot-$k.lock"
			if flock -w "$timeout" "$SLOT_FD"; then
				free=$(awk '/^MemAvailable:/ {print $2}' /proc/meminfo)
				if ((free >= MIN_FREE_KIB)); then
					log "slot $k, $((free / 1024 / 1024)) GiB available"
					return 0
				fi
				release_slot
				break
			fi
			release_slot
		done
		((waited++ % 12 == 0)) && log "waiting for a heavy slot and ${MIN_FREE_KIB} KiB available ($(awk '/^MemAvailable:/ {print $2}' /proc/meminfo) KiB now)"
		if ((waited >= 12)); then timeout=180; fi
		sleep 5
	done
}

start_sway() {
	local cfg=$WORK/sway.cfg env=$WORK/sway.env
	rm -f "$env"
	cat >"$cfg" <<EOF
output HEADLESS-1 mode ${WIDTH}x${HEIGHT}
xwayland enable
default_border none
exec sh -c 'echo "WAYLAND_DISPLAY=\$WAYLAND_DISPLAY DISPLAY=\$DISPLAY SWAYSOCK=\$SWAYSOCK" > $env'
EOF
	env -u WAYLAND_DISPLAY -u DISPLAY -u SWAYSOCK XDG_RUNTIME_DIR="$RUNTIME" WLR_BACKENDS=headless WLR_RENDERER=gles2 \
		WLR_RENDER_DRM_DEVICE=/dev/dri/renderD128 WLR_LIBINPUT_NO_DEVICES=1 \
		setsid sway --unsupported-gpu -c "$cfg" >"$WORK/sway.log" 2>&1 &
	SWAY_PID=$!
	for ((i = 0; i < 60; i++)); do
		[[ -s $env ]] && break
		sleep 0.5
	done
	[[ -s $env ]] || { log "headless sway did not start; see $WORK/sway.log" && return 1; }
}

set_option() { # FILE KEY VALUE
	if grep -q "^$2:" "$1"; then
		sed -i "s|^$2:.*|$2:$3|" "$1"
	else
		echo "$2:$3" >>"$1"
	fi
}

# Readies DIR's run folder as a player's: Wynncraft's pack, Sequoia's rank roster, saved options.
prepare_run_dir() {
	local run=$1/run file
	mkdir -p "$run/resourcepacks" "$run/config/sequoia/cache" "$run/screenshots" "$run/logs" "$WORK/saved"
	for file in $(run_files); do
		if [[ -e $run/$file ]]; then
			mkdir -p "$(dirname "$WORK/saved/$file")"
			cp "$run/$file" "$WORK/saved/$file"
		fi
	done
	RESTORE_DIR=$1
	[[ -z $OVERLAY ]] || cp -R "$OVERLAY/." "$run/"
	cp "$MOD/scripts/bridge-rig-rank-profiles.json" "$run/config/sequoia/cache/rank-profiles.json"
	touch "$run/options.txt"
	set_option "$run/options.txt" onboardAccessibility false
	set_option "$run/options.txt" pauseOnLostFocus false
	set_option "$run/options.txt" soundCategory_master 0.0
	if [[ -f $PACK ]]; then
		cp "$PACK" "$run/resourcepacks/$PACK_NAME"
		set_option "$run/options.txt" resourcePacks "[\"vanilla\",\"fabric\",\"file/$PACK_NAME\"]"
	else
		set_option "$run/options.txt" resourcePacks '["vanilla","fabric"]'
	fi
}

# Plays SCRIPT in DIR's client and copies its screenshots to OUT/LABEL.
launch() {
	local dir=$1 label=$2 dest=$OUT/$2 marker=$WORK/started rc=0 extra=()
	mkdir -p "$dest"
	# Reuse a local guest only for the same recipe. Earlier refs fetch their own build artifacts.
	if [[ ! -f $dir/native/out/guest/decoder.wasm ]] &&
		{ [[ ! -d $dir/native/out/sandbox ]] || grep -q compileDecoder "$dir/build.gradle"; }; then
		if [[ -f $MOD/native/out/guest/decoder.wasm ]] &&
			cmp -s "$MOD/native/wasm/decoder.c" "$dir/native/wasm/decoder.c" &&
			cmp -s "$MOD/native/build-wasm.sh" "$dir/native/build-wasm.sh" &&
			cmp -s "$MOD/native/sources.json" "$dir/native/sources.json"; then
			mkdir -p "$dir/native/out/guest"
			cp "$MOD/native/out/guest/"{decoder.wasm,guest.json} "$dir/native/out/guest/"
		elif [[ -d $MOD/native/out/sandbox ]] && ! grep -q compileDecoder "$dir/build.gradle"; then
			mkdir -p "$dir/native/out"
			cp -R "$MOD/native/out/sandbox" "$dir/native/out/"
		else
			(cd "$dir" && mise run native:fetch >"$dest/native-fetch.log" 2>&1) ||
				{ log "decoder unavailable (see $dest/native-fetch.log)" && exit 1; }
		fi
	fi
	# A managed backend and its serial client launches share the slot for the whole run.
	if [[ -z $SLOT_FD ]]; then
		take_slot
	else
		while (($(awk '/^MemAvailable:/ {print $2}' /proc/meminfo) < MIN_FREE_KIB)); do sleep 5; done
	fi
	prepare_run_dir "$dir"
	start_sway
	touch "$marker"
	# Refs older than the control property get it from the launch's JVM options instead.
	grep -q 'seq.bridgeRig.control' "$dir/build.gradle" ||
		extra=(env "JAVA_TOOL_OPTIONS=-Dseq.bridgeRig.control=http://127.0.0.1:$((BASE + 4))")
	log "launch $label ($dir)"
	local t=$SECONDS
	(
		set -a
		# shellcheck disable=SC1090
		source <(tr ' ' '\n' <"$WORK/sway.env")
		set +a
		cd "$dir"
		exec setsid systemd-run --user --scope -q -p MemoryMax=5G -p MemorySwapMax=2G -- "${extra[@]}" \
			mise x -- timeout 900 ./gradlew runClient --no-daemon -q -Pbackend_environment=local \
			-Pbridge_rig_base_port="$BASE" -Pbridge_rig_dir="$RIG_DIR" -Pbridge_rig_script="$SCRIPT" \
			--args="--width $WIDTH --height $HEIGHT"
	) >"$dest/gradle.log" 2>&1 &
	CLIENT_PID=$!
	wait "$CLIENT_PID" || rc=$?
	CLIENT_PID=""
	stop_group "$SWAY_PID" TERM 10
	SWAY_PID=""
	cp "$dir/run/logs/latest.log" "$dest/latest.log" 2>/dev/null || true
	find "$dir/run/screenshots" -maxdepth 1 -name '*.png' -newer "$marker" -exec cp -t "$dest" {} +
	restore_run_dir
	[[ -n $BACKEND ]] || release_slot
	local shots
	shots=$(find "$dest" -maxdepth 1 -name '*.png' | wc -l)
	if ((rc != 0)) || grep -q '\[Bridge rig\] FAILED' "$dest/latest.log" 2>/dev/null; then
		log "$label FAILED (exit $rc): $(grep -o '\[Bridge rig\] FAILED.*' "$dest/latest.log" 2>/dev/null | head -1)"
		FAILED=1
	fi
	log "$label: $shots shots in $((SECONDS - t)) s"
}

if [[ -d $OUT ]] && [[ -n $(ls -A "$OUT") ]]; then
	echo "rig-run: $OUT is not empty; give --out a new directory, so old shots cannot pass as this run's" >&2
	exit 2
fi
mkdir -p "$OUT"
if [[ ! -f $PACK ]]; then
	log "WARNING: no Wynncraft resource pack at $PACK (set SEQUOIA_WYNN_PACK)."
	log "WARNING: Wynncraft's glyphs will draw as boxes; these shots are not evidence of what players see."
fi
[[ -n $BACKEND ]] && start_backend

LABELS=()
if [[ ${#REFS[@]} -eq 0 ]]; then
	LABELS=(tree)
	lock_dir "$MOD"
	launch "$MOD" tree
	unlock_dir
else
	for ref in "${REFS[@]}"; do
		sha=$(git -C "$MOD" rev-parse --verify "$ref^{commit}")
		lock_dir "$CACHE/wt/${sha:0:12}"
		dir=$(worktree_for "$sha")
		LABELS+=("${sha:0:12}")
		log "$ref is ${sha:0:12}"
		launch "$dir" "${sha:0:12}"
		unlock_dir
	done
fi

# One picture per shot name with every ref side by side, left to right in REF order, and one sheet
# of them all at full size.
if [[ ${#LABELS[@]} -ge 2 ]]; then
	mkdir -p "$OUT/side"
	for shot in "$OUT/${LABELS[0]}"/*.png; do
		[[ -e $shot ]] || continue
		name=$(basename "$shot")
		parts=()
		for label in "${LABELS[@]}"; do
			[[ -f $OUT/$label/$name ]] && parts+=("$OUT/$label/$name")
		done
		magick "${parts[@]}" +append "$OUT/side/$name"
	done
	sheet=("$OUT/side"/*.png)
	tile=1x
else
	sheet=("$OUT/${LABELS[0]}"/*.png)
	tile=2x
fi
if [[ -e ${sheet[0]} ]]; then
	magick montage -label '%t' "${sheet[@]}" -tile "$tile" -geometry +4+4 -background '#202020' -fill white \
		"$OUT/contact.png"
	log "contact sheet $OUT/contact.png"
fi
echo "rig-run: ${#LABELS[@]} launch(es) [${LABELS[*]}] in $((SECONDS - START)) s; shots in $OUT" >&2
exit "$FAILED"
