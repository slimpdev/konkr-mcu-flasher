#!/system/bin/sh
# Runs only in the fresh, private per-call directory made by the APK bootstrap.
set -eu
umask 077
apk=$1 script=$2 sha=$3 verb=$4 key=$5 target=$6 elf=$7
dir=$(pwd)
[ "$(stat -c %u:%a "$dir")" = 0:700 ]
check() {
    [ -f "$1" ] && [ ! -L "$1" ] && [ "$(stat -c %u:%a:%h "$1")" = 0:600:1 ] || exit 21
    [ "$(sha256sum "$1" | cut -c1-64)" = "$2" ] || exit 22
}
unzip -p "$apk" "assets/$script" > task
check task "$sha"
case "$verb" in
    servicecheck) exit 24 ;;
    fixture|prepare|backup)
        src=/data/user/0/dev.slimp.konkrmcu/no_backup/stage-${dir##*/call-}
        [ -f "$src" ] && [ ! -L "$src" ] && [ "$(stat -c %u:%a:%h:%s "$src")" = "$8:600:1:58568" ] || exit 23
        dd if="$src" of=data bs=58568 count=1 2>/dev/null
        check data "$9" ;;
esac
case "$verb:$target" in
    receive:receive) [ "$script" = rehearsal.sh ] || exit 24 ;;
    receive:*|*:receive) exit 24 ;;
esac
if [ "$elf" != - ]; then
    unzip -p "$apk" "assets/$target" > helper
    check helper "$elf"
fi
exec /system/bin/sh "$dir/task" "$verb" "$key" "$target" "$dir" "$elf" "$sha"
