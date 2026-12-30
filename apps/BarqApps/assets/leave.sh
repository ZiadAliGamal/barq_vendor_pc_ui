# Takes what the App center put into a container out of it again, when the person made that one in the Terminal: the rest is theirs.
[ -x /usr/local/bin/barq-windows ] && as_person barq-windows erase
[ -x /usr/local/bin/barq-mac ] && as_person barq-mac erase
if dpkg-query -W wine-stable >/dev/null 2>&1; then packages purge winehq-stable 'wine-stable*' || fail packages; fi
rm -rf /opt/darling /opt/.barq-new /opt/.barq-old /opt/wine-stable /var/lib/barq /var/cache/barq /usr/local/lib/barq /usr/share/fonts/truetype/barq \
    /usr/local/bin/barq-windows /usr/local/bin/barq-mac /usr/local/bin/barq-films /etc/apt/keyrings/barq-windows.asc /etc/apt/sources.list.d/barq-windows.sources \
    /etc/apt/preferences.d/barq-windows /etc/apt/apt.conf.d/90barq-windows || fail other
finish
