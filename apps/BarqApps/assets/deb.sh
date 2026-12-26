# Installs a .deb with what it needs: FILE is where the container sees it.
shares '
    lists   10  5
    program 45 40
'
step packages
share lists
copy=$(mktemp -d /tmp/barq-deb.XXXXXX) || fail packages
trap 'rm -rf "$copy"' EXIT
# apt downloads as a user who sees nothing of the person's files.
cp "$FILE" "$copy/package.deb" && chmod 755 "$copy" && chmod 644 "$copy/package.deb" || fail unreadable
dpkg-deb --field "$copy/package.deb" Package || fail unreadable
case $(dpkg-deb --field "$copy/package.deb" Architecture) in
    amd64 | all) ;;
    *) fail architecture ;;
esac
[ -n "$(find /var/lib/apt/lists -name '*Packages*' -mtime -1 | head -1)" ] || packages update || fail offline
share program
packages install "$copy/package.deb" || fail packages
finish
