#!/bin/bash -eu

stop_group() {
	local pid=$1 i
	[[ -n $pid ]] || return 0
	kill -TERM -- "-$pid" 2>/dev/null || true
	for ((i = 0; i < 20; i++)); do
		kill -0 -- "-$pid" 2>/dev/null || break
		sleep 0.1
	done
	kill -KILL -- "-$pid" 2>/dev/null || true
	wait "$pid" 2>/dev/null || true
}

# shellcheck disable=SC2329 # https://www.shellcheck.net/wiki/SC2329
cleanup() {
	stop_group "$client"
	stop_group "$sway"
	if [[ -f $log ]]; then mv "$log" "$out/latest.log"; fi
	if [[ -d $run/crash-reports ]]; then mv "$run/crash-reports" "$out/"; fi
	rm -rf -- "$run"
}

start_display() {
	[[ -z ${GITHUB_ACTIONS:-} ]] || return 0
	cat >"$out/sway.conf" <<'SWAY'
output HEADLESS-1 mode 1280x720
xwayland enable
default_border none
exec sh -c 'echo "$WAYLAND_DISPLAY $DISPLAY $SWAYSOCK" > "$DISPLAY_FILE"'
SWAY
	unset WAYLAND_DISPLAY DISPLAY SWAYSOCK
	export XDG_RUNTIME_DIR=${XDG_RUNTIME_DIR:-/run/user/$(id -u)}
	local gpu
	gpu=$(grep -lx 0x10de /sys/class/drm/renderD*/device/vendor | cut -d/ -f5 | head -1) || true
	DISPLAY_FILE="$out/display" WLR_BACKENDS=headless WLR_RENDERER=gles2 \
		WLR_RENDER_DRM_DEVICE=${WLR_RENDER_DRM_DEVICE:-/dev/dri/${gpu:-renderD128}} WLR_LIBINPUT_NO_DEVICES=1 \
		setsid sway --unsupported-gpu -c "$out/sway.conf" >"$out/sway.log" 2>&1 &
	sway=$!
	for ((i = 0; i < 100; i++)); do
		if [[ -s $out/display ]]; then
			read -r WAYLAND_DISPLAY DISPLAY SWAYSOCK <"$out/display"
			export WAYLAND_DISPLAY DISPLAY SWAYSOCK
			[[ -n $WAYLAND_DISPLAY && $DISPLAY == :* && -n $SWAYSOCK ]]
			return
		fi
		kill -0 "$sway" 2>/dev/null || return 1
		sleep 0.2
	done
	return 1
}

unexpected_errors() {
	awk '
		/^\[/ {
			if (narrator) print narrator
			narrator = ""
		}
		/\/ERROR\]/ {
			if (/Failed to fetch user properties|InvalidCredentialsException|[Yy]ggdrasil (public )?key/) next
			if (/[Rr]ealms([^[:alnum:]_]|$)/) next
			if (/Error while loading the narrator/) narrator = $0
			else print
		}
		/flite/ { narrator = "" }
		END { if (narrator) print narrator }
	' "$log"
}

check_client() {
	local mc=$1 jar=$2 version=$3 start=$SECONDS result="FAIL (timeout)" loader backend errors
	mkdir "$run"
	trap cleanup EXIT
	trap 'exit 130' INT TERM HUP
	printf '%s\n' onboardAccessibility:false pauseOnLostFocus:false soundCategory_master:0.0 >"$run/options.txt"
	if ! start_display; then
		echo "$mc Fabric ? graphics ? $((SECONDS - start))s FAIL (headless sway)"
		return 1
	fi
	start=$SECONDS
	ALSOFT_DRIVERS=null setsid mise x -- ./gradlew --no-daemon -q runProductionClient \
		"-Pmod_jar=$jar" "-Pmc=$mc" "-Prig_run_dir=$run" >"$out/gradle.log" 2>&1 &
	client=$!
	while ((SECONDS - start < 240)); do
		if compgen -G "$run/crash-reports/*" >/dev/null; then
			result="FAIL (crash report)"
			break
		elif ! kill -0 "$client" 2>/dev/null; then
			result="FAIL (early exit)"
			break
		elif [[ -s $log ]] && grep -Fq 'Sound engine started' "$log" &&
			awk -v v="$version" 'NF == 3 && $1 == "-" && $2 == "seq" && $3 == v {found=1} END {exit !found}' "$log"; then
			result=PASS
			break
		fi
		sleep 0.25
	done
	local elapsed=$((SECONDS - start))
	stop_group "$client"
	client=""
	if compgen -G "$run/crash-reports/*" >/dev/null; then result="FAIL (crash report)"; fi
	if [[ -f $log ]]; then
		loader=$(awk '/Loading Minecraft .* with Fabric Loader / {print $NF; exit}' "$log")
		backend=$(awk -F "Using graphics backend " 'NF > 1 {split($2, b, /[, ]/); print b[1]; exit}
			/Using optional rendering extensions: GL_/ {print "OpenGL"; exit}' "$log")
		errors=$(unexpected_errors)
		if [[ -n $errors ]]; then
			printf '%s\n' "$errors" >&2
			if [[ $result == PASS ]]; then result="FAIL (unexpected errors)"; fi
		fi
	fi
	echo "$mc Fabric ${loader:-?} graphics ${backend:-?} ${elapsed}s $result"
	[[ $result == PASS ]]
}

if [[ $# == 5 && $1 == --client ]]; then
	out=$5
	run=$out/run-production
	log=$run/logs/latest.log
	client=""
	sway=""
	check_client "$2" "$3" "$4"
	exit
fi

if [[ $# != 2 || -z $2 ]]; then
	echo "Usage: $0 DRAFT_DIR VERSION" >&2
	exit 2
fi
draft=$(realpath "$1")
version=$2
cd "$(dirname "$0")/.."
for jar in "$draft/sequoia-$version.jar" "$draft/sequoia26-$version.jar"; do
	[[ -s $jar ]] || { echo "Missing $jar" >&2; exit 1; }
done
cache=${XDG_CACHE_HOME:-$HOME/.cache}/sr-tmp
mkdir -p "$cache"
logs=$(mktemp -d "$cache/release-start.XXXXXX")
echo "Logs: $logs"
runner=()
if command -v sequoia-heavy >/dev/null; then
	runner=(sequoia-heavy --memory 7G --seconds 280 --)
fi
failed=0
for mc in 1.21.11 26.4 26.4.1; do
	jar=$draft/sequoia26-$version.jar
	if [[ $mc == 1.21.11 ]]; then jar=$draft/sequoia-$version.jar; fi
	mkdir "$logs/$mc"
	"${runner[@]}" scripts/release-start-check.sh --client "$mc" "$jar" "$version" "$logs/$mc" || failed=1
done
exit "$failed"
