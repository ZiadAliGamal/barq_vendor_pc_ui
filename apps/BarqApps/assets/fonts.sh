# Fonts for the programs of Ubuntu, Windows and Mac, in one place for all of them. ACTION is
#   microsoft   gets Microsoft's fonts for the web from where they have always been, in the packages that Microsoft made
#   windows     takes over those of the Windows on this computer, whose partition is among the drives
#   add         takes over FILES, a line each, as the person's own
#   remove      deletes FILES of KIND (microsoft, windows, own), or without FILES all of them
shares '
    andale32.exe  2 0
    arial32.exe   6 0
    arialb32.exe  2 0
    comic32.exe   3 0
    courie32.exe  7 0
    georgi32.exe  4 0
    impact32.exe  2 0
    times32.exe   7 0
    trebuc32.exe  4 0
    verdan32.exe  4 0
    webdin32.exe  2 0
    put           0 6
'
PLACE=/usr/local/share/fonts/barq
step fonts
# A font is what the system's own reader takes for one. Later ones of the same name replace earlier ones.
take() { # KIND FILE
    [ -n "$(fc-scan --format '%{family}' "$2" 2>/dev/null)" ] || return 1
    install -D -m 644 "$2" "$PLACE/$1/$(basename "$2" | tr '[:upper:]' '[:lower:]')"
}
case $ACTION in
microsoft)
    command -v cabextract || { packages update && packages install --no-install-recommends cabextract; } || fail offline
    WORK=$(mktemp -d /tmp/barq-fonts.XXXXXX) || fail fonts
    trap 'rm -rf "${WORK:?}"' EXIT
    while read -r file sum; do
        fetch "https://downloads.sourceforge.net/corefonts/$file" "$sum" "$file" && cabextract -q -d "$WORK" "$FETCHED/$file" || fail offline
        rm -f "${FETCHED:?}/${file:?}"
    done <<'FILES'
andale32.exe 0524fe42951adc3a7eb870e32f0920313c71f170c859b5f770d82b4ee111e970
arial32.exe 85297a4d146e9c87ac6f74822734bdee5f4b2a722d7eaa584b7f2cbf76f478f6
arialb32.exe a425f0ffb6a1a5ede5b979ed6177f4f4f4fdef6ae7c302a7b7720ef332fec0a8
comic32.exe 9c6df3feefde26d4e41d4a4fe5db2a89f9123a772594d7f59afd062625cd204e
courie32.exe bb511d861655dde879ae552eb86b134d6fae67cb58502e6ff73ec5d9151f3384
georgi32.exe 2c2c7dcda6606ea5cf08918fb7cd3f3359e9e84338dc690013f20cd42e930301
impact32.exe 6061ef3b7401d9642f5dfdb5f2b376aa14663f6275e60a51207ad4facf2fccfb
times32.exe db56595ec6ef5d3de5c24994f001f03b2a13e37cee27bc25c58f6f43e8f807ab
trebuc32.exe 5a690d9bb8510be1b8b4fe49f1f2319651fe51bbe54775ddddd8ef0bd07fdac9
verdan32.exe c1cb61255e363166794e47664e2f21af8e3a26cb6346eb8d2ae2fa85dd5aad96
webdin32.exe 64595b5abc1080fba8610c5c34fab5863408e806aafe84653ca8575bed17d75a
FILES
    share put
    for file in "$WORK"/*.[Tt][Tt][Ff]; do take microsoft "$file"; done
    # Its license has to come along with them.
    install -m 644 "$(find "$WORK" -iname 'licen*.txt' | head -1)" "$PLACE/microsoft/license.txt"
    ;;
add | windows)
    share put
    KIND=own
    if [ "$ACTION" = windows ]; then
        KIND=windows
        FILES=$(find /media/*/[Ww][Ii][Nn][Dd][Oo][Ww][Ss]/[Ff]onts -maxdepth 1 -type f \( -iname '*.ttf' -o -iname '*.ttc' -o -iname '*.otf' \))
    fi
    taken=0 number=0 all=$(printf '%s\n' "$FILES" | wc -l)
    while read -r file; do
        [ -n "$file" ] && take "$KIND" "$file" && taken=$((taken + 1))
        number=$((number + 1))
        echo "@part $(awk "BEGIN {print $number / $all}")" >&3
    done <<LIST
$FILES
LIST
    [ "$taken" -gt 0 ] || fail font
    ;;
remove)
    # Only plain files of this one folder, whatever the names say.
    if [ -n "${FILES:-}" ]; then
        while read -r file; do rm -f "$PLACE/${KIND:?}/$(basename "${file:?}")"; done <<LIST
$FILES
LIST
    else
        find "$PLACE/${KIND:?}" -maxdepth 1 -type f -delete
    fi
    ;;
esac
fc-cache
if [ -x /usr/local/bin/barq-windows ] && [ -d /var/lib/barq/windows/drive_c ]; then as_person barq-windows letters; fi
finish
