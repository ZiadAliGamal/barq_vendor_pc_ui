# Installs or removes programs of Ubuntu's own store: ACTION is install or remove, NAMES are packages. One of them is not in it: Chrome
# comes from the store of its maker, and only that one, with the key that Google signs it with.
shares '
    lists    10  5
    programs 45 40
    rest      0 10
'
google() {
    list=/etc/apt/sources.list.d/google-chrome.sources
    # The package looks after this file by itself later.
    if [ -e "$list" ]; then return 0; fi
    mkdir -p "$FETCHED" && /usr/lib/apt/apt-helper download-file https://dl.google.com/linux/linux_signing_key.pub "$FETCHED/google.asc" || return 1
    grep -q '^-----BEGIN PGP PUBLIC KEY BLOCK-----' "$FETCHED/google.asc" || return 1
    {
        printf 'Types: deb\nURIs: https://dl.google.com/linux/chrome-stable/deb/\nSuites: stable\nComponents: main\nArchitectures: amd64\nSigned-By:\n'
        sed 's/^[[:space:]]*$/./; s/^/ /' "$FETCHED/google.asc"
    } >"$list.new" && mv "$list.new" "$list" || return 1
    rm -f "$FETCHED/google.asc"
    packages update
}
step packages
share lists
if [ "$ACTION" = install ]; then
    case " $NAMES " in *' google-chrome-stable '*) google || fail offline ;; esac
    [ -n "$(find /var/lib/apt/lists -name '*Packages*' -mtime -1 | head -1)" ] || packages update || fail offline
fi
share programs
# shellcheck disable=SC2086 # several names
packages "$ACTION" $NAMES || fail packages
share rest
[ "$ACTION" = install ] || packages autoremove
finish
