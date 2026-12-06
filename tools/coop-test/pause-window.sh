#!/bin/bash
# A small window with a progress bar and a pause button for the test scripts (pause.py). The scripts write
# their progress to $2 ("percent|text"). While paused, the file $1 exists and the scripts wait before their
# next step. Closing the pause window ends pausing.
F=$1
P=$2
#GTK 4 (zenity 4) draws nothing with its GPU renderer in some VMs, the software renderer always works
export GSK_RENDERER=${GSK_RENDERER:-cairo}
rm -f "$F"

#the progress for zenity, again every half second: once the window is gone, writing ends this loop
feed(){
	while true; do
		l=$(cat "$P" 2>/dev/null)
		[ -n "$l" ] || l="0|Test läuft"
		printf '%s\n# %s\n' "${l%%|*}" "${l#*|}" || exit 0
		sleep 0.5
	done
}

while true; do
	feed | zenity --progress --title "Koop-Test" --text "Test läuft" --cancel-label "Pause" --width 320 2>/dev/null
	#OK once the bar is full: the test is over
	[ "${PIPESTATUS[1]}" -eq 0 ] && exit 0
	touch "$F"
	zenity --info --title "Koop-Test" --text "Pausiert" --ok-label "Weiter" --width 240 2>/dev/null
	s=$?
	rm -f "$F"
	[ $s -eq 0 ] || exit 0
done
