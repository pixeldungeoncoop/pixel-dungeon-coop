#!/bin/bash
# Two desktop instances of SPD Koop (host and client) for testing online coop on one PC.
# Usage: tools/coop-test/coop-test.sh <command>, see README.md in this folder.
set -u
TOOLS=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$TOOLS/../.." && pwd)
DATA=$REPO/build/coop-test
mkdir -p "$DATA"
HOST_PORT=7101
CLIENT_PORT=7102
#visible on the own screen (phone view: host left, client right) or on an invisible Xvfb display
VISIBLE_DISPLAY=${VISIBLE_DISPLAY:-:0}
HIDDEN_DISPLAY=:99

#pgrep/pkill can hang on a stuck /proc entry, so processes are found by reading /proc with a timeout
pids_of(){
	for p in /proc/[0-9]*; do
		c=$(timeout 1 cat "$p/cmdline" 2>/dev/null | tr '\0' ' ')
		case "$c" in *"$1"*) echo "${p#/proc/}";; esac
	done 2>/dev/null
}

gradle(){
	#little memory in VMs: a small heap, and no daemon left behind while the games run
	(cd "$REPO" && ./gradlew -q -Dorg.gradle.jvmargs=-Xmx1024m "$@"; s=$?; ./gradlew -q --stop >/dev/null 2>&1; exit $s)
}

classpath(){
	gradle -I "$TOOLS/classpath.gradle" :desktop:printCoopTestClasspath | grep '^CP=' | sed 's/^CP=//' > "$DATA/classpath.txt"
	[ -s "$DATA/classpath.txt" ] || { echo "no classpath"; exit 1; }
}

display_of(){
	cat "$DATA/display" 2>/dev/null || echo "$HIDDEN_DISPLAY"
}

settings(){
	local f=$DATA/$1/.ceddie/spd-koop/settings.xml
	mkdir -p "$(dirname "$f")"
	#a fresh start, not "host again" / "join again" after an instance was stopped while online
	[ -f "$f" ] && { sed -i '/coop_host_slot\|coop_host_bot\|coop_rejoin/d' "$f"; return; }
	printf '%s\n' '<?xml version="1.0" encoding="UTF-8" standalone="no"?>' \
		'<!DOCTYPE properties SYSTEM "http://java.sun.com/dtd/properties.dtd">' '<properties>' \
		'<entry key="window_maximized">false</entry>' '<entry key="window_width">720</entry>' \
		'<entry key="window_height">960</entry>' '<entry key="full_ui">0</entry>' '<entry key="scale">4</entry>' '<entry key="intro">false</entry>' \
		'<entry key="language">de</entry>' '<entry key="fullscreen">false</entry>' '</properties>' > "$f"
}

launch(){
	local name=$1 port=$2; shift 2
	settings "$name"
	(cd "$DATA" && XDG_DATA_HOME=$DATA/$name DISPLAY=$(display_of) setsid nohup java -Xmx450m \
		-DSpecification-Title="Pixel Dungeon COOP" -DImplementation-Title=com.ceddie.pixeldungeoncoop \
		-DSpecification-Version=0.2.4-spd4.0.4-INDEV -DImplementation-Version=937 \
		-Dspd.coop.debugport=$port -Dspd.coop.speed=${SPEED:-5} "$@" -cp "$(cat "$DATA/classpath.txt")" \
		com.shatteredpixel.shatteredpixeldungeon.desktop.DesktopLauncher > "$DATA/$name.log" 2>&1 < /dev/null &)
}

case "${1:-}" in
	build)
		gradle :core:jar :SPD-classes:jar :services:jar :services:updates:debugUpdates:jar \
			:services:news:debugNews:jar :desktop:classes || exit 1
		classpath		# the names of the files change with every version
		echo "built";;
	classpath)
		classpath; echo "$DATA/classpath.txt";;
	start)
		[ -s "$DATA/classpath.txt" ] || { echo "run build first"; exit 1; }
		"$0" stop
		if [ "${2:-}" = "visible" ]; then
			echo "$VISIBLE_DISPLAY" > "$DATA/display"
		else
			echo "$HIDDEN_DISPLAY" > "$DATA/display"
			if ! DISPLAY=$HIDDEN_DISPLAY timeout 3 xdotool getdisplaygeometry >/dev/null 2>&1; then
				setsid nohup Xvfb $HIDDEN_DISPLAY -screen 0 1920x1080x24 -nolisten tcp >/dev/null 2>&1 < /dev/null &
				sleep 2
				DISPLAY=$HIDDEN_DISPLAY setsid nohup openbox >/dev/null 2>&1 < /dev/null &
				sleep 1
			fi
		fi
		shift; [ "${1:-}" = "visible" ] && shift
				#start without the runs of the last test
		[ "${KEEP_SAVES:-0}" = "1" ] || rm -rf "$DATA"/host/.ceddie/spd-koop/game* "$DATA"/client/.ceddie/spd-koop/game*
		launch host $HOST_PORT "$@"
		sleep 1
		launch client $CLIENT_PORT "$@"
		#ready once both answer on their debug port
		for i in $(seq 1 90); do
			python3 -I "$TOOLS/api.py" host state >/dev/null 2>&1 && python3 -I "$TOOLS/api.py" client state >/dev/null 2>&1 && break
			sleep 1
		done
		export DISPLAY=$(display_of)
		sleep 2
		for w in $(timeout 3 xdotool search --name "Pixel Dungeon COOP" 2>/dev/null); do
			#every xdotool call with a timeout: on the own screen one of them sometimes never returned
			pid=$(timeout 3 xdotool getwindowpid "$w" 2>/dev/null)
			if tr '\0' '\n' < "/proc/$pid/environ" 2>/dev/null | grep -q "XDG_DATA_HOME=.*/host$"; then
				timeout 3 xdotool windowmove "$w" 460 0
			else
				timeout 3 xdotool windowmove "$w" 1190 0
			fi
		done
		echo "started on $DISPLAY";;
	stop)
		for p in $(pids_of "-Dspd.coop.debugport=710"); do kill "$p"; done
		echo "stopped";;
	api)
		shift; python3 -I "$TOOLS/api.py" "$@";;
	newgame)
		#host and client from the title screen into a new online game: host warrior, client mage by default
		api(){ python3 -I "$TOOLS/api.py" "$@"; }
		wait_for(){ for i in $(seq 1 60); do api "$1" "$2" | grep -q -- "$3" && return 0; sleep 1; done; echo "timeout: $1 $3"; exit 1; }
		for w in host client; do
			if api $w state | grep -q "scene=WelcomeScene"; then
				#the first start goes straight to the title screen (no tutorial run)
				#(after an update it says "Weiter")
				api $w "click $(api $w buttons | grep -q Weiter && echo Weiter || echo Betritt)" >/dev/null; sleep 2
			fi
		done
		api host "click Betritt" "click hosten" >/dev/null; sleep 2
		api host "click Einladung teilen" >/dev/null; sleep 1
		api client "click Betritt" "click beitreten" >/dev/null; sleep 1
		api client "click Einladung einfügen" >/dev/null
		wait_for host buttons "Neues Spiel"
		api host "click Neues Spiel" >/dev/null
		wait_for host buttons HeroBtn
		wait_for client buttons HeroBtn
		#the phone view hides its buttons after a while, a tap on the picture brings them back
		wake(){ DISPLAY=$(display_of) timeout 3 xdotool mousemove "$1" 400 click 1; sleep 0.3; }
		wake 760; api host "click HeroBtn#${2:-0}" >/dev/null
		wake 1490; api client "click HeroBtn#${3:-1}" >/dev/null; sleep 0.5
		#the phone view shows the name of the hero on this button, always the first one
		api client "click $(api client buttons | sed 's/ |.*//;q')" >/dev/null
		wake 760; wait_for host buttons "Beginnen"
		api host "click Beginnen" >/dev/null
		wait_for client state "scene=GameScene"
		echo "in game";;
	shot)
		out=${2:-$DATA/shot.png}
		DISPLAY=$(display_of) python3 -I -c "import sys; from PIL import ImageGrab; ImageGrab.grab(xdisplay=sys.argv[1]).save(sys.argv[2])" "$(display_of)" "$out"
		echo "$out";;
	log)
		tail -n "${3:-30}" "$DATA/${2:-host}.log";;
	*)
		echo "usage: $0 build | classpath | start [visible] [java args] | stop | newgame [hostHero clientHero] | api host|client CMD... | shot [file] | log host|client [n]"
		exit 1;;
esac
