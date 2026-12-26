# Installs or removes programs of Ubuntu's own store: ACTION is install or remove, NAMES are packages.
shares '
    lists    10  5
    programs 45 40
    rest      0 10
'
step packages
share lists
if [ "$ACTION" = install ]; then
    [ -n "$(find /var/lib/apt/lists -name '*Packages*' -mtime -1 | head -1)" ] || packages update || fail offline
fi
share programs
# shellcheck disable=SC2086 # several names
packages "$ACTION" $NAMES || fail packages
share rest
[ "$ACTION" = install ] || packages autoremove
finish
