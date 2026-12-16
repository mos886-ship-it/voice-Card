#!/system/bin/sh
# Push only after fresh user authorization for physical-device testing.
# Run with nohup so wireless adb can disconnect during the offline measurement.
set -eu
original_airplane="$1"
original_wifi="$2"
output="$3"
mkdir -p "$output"
restore() {
    am force-stop app.bluemagpie.voice.prototype
    if [ "$original_airplane" = 1 ]; then cmd connectivity airplane-mode enable; else cmd connectivity airplane-mode disable; fi
    if [ "$original_wifi" = 1 ]; then svc wifi enable; else svc wifi disable; fi
    echo RESTORED > "$output/restored"
}
trap restore EXIT INT TERM
# Independent failsafe survives a failed synthesis/helper. No user files removed.
nohup sh -c 'sleep 600; if [ ! -f "$1/restored" ]; then am force-stop app.bluemagpie.voice.prototype; if [ "$2" = 1 ]; then cmd connectivity airplane-mode enable; else cmd connectivity airplane-mode disable; fi; if [ "$3" = 1 ]; then svc wifi enable; else svc wifi disable; fi; fi' sh "$output" "$original_airplane" "$original_wifi" > "$output/watchdog.log" 2>&1 < /dev/null &
am force-stop app.bluemagpie.voice.prototype
cmd connectivity airplane-mode enable
svc wifi disable
sleep 3
test "$(settings get global airplane_mode_on)" = 1
test "$(settings get global wifi_on)" = 0
echo 'AIRPLANE=1 WIFI=0' > "$output/network.txt"
am start -n app.bluemagpie.voice.prototype/app.bluemagpie.voice.ProbeActivity --es language en --es operation full
sleep 2
process_id="$(pidof app.bluemagpie.voice.prototype)"
test -n "$process_id"
for language in en zh ko; do
    if [ "$language" != en ]; then
        am start --activity-single-top -n app.bluemagpie.voice.prototype/app.bluemagpie.voice.ProbeActivity --es language "$language" --es operation full
    fi
    count=0
    while :; do
        logcat -d --pid="$process_id" -s DylanOfflineVoice:V AndroidRuntime:E > "$output/raw.log"
        dumpsys meminfo app.bluemagpie.voice.prototype | grep 'TOTAL PSS:' >> "$output/memory-$language.log"
        if grep -q "CLIENT_DONE language=$language" "$output/raw.log"; then
            run-as app.bluemagpie.voice.prototype cat "files/result-$language.wav" > "$output/$language.wav"
            echo "$language PASS"
            break
        fi
        if grep -q 'synthesis failed\|FATAL EXCEPTION\|CLIENT_ERROR' "$output/raw.log"; then echo 'SYNTHESIS_FAILED'; exit 1; fi
        count=$((count+1))
        if [ "$count" -ge 70 ]; then echo "TIMEOUT $language"; exit 1; fi
        sleep 2
    done
done
run-as app.bluemagpie.voice.prototype du -ak . > "$output/data-space.txt"
package_path="$(pm path app.bluemagpie.voice.prototype)"
package_path="${package_path#package:}"
du -ak "${package_path%/*}" > "$output/code-space.txt"
am start --activity-single-top -n app.bluemagpie.voice.prototype/app.bluemagpie.voice.ProbeActivity --es operation list
sleep 1
logcat -d --pid="$process_id" -s DylanOfflineVoice:V > "$output/raw.log"
settings get secure tts_default_synth > "$output/tts-after.txt"
echo COMPLETE > "$output/finished"
