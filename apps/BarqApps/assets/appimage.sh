# Installs a program that comes as one file for every Linux, an AppImage: FILE is where the container sees it. It is unpacked, since
# a container cannot mount what is in it, and gets an entry in the start menu as others have.
shares '
    unpack 0 20
    entry  0  2
'
step unpack
share unpack
work=$(mktemp -d /tmp/barq-appimage.XXXXXX) || fail unreadable
trap 'rm -rf "${work:?}"' EXIT
[ "$(od -An -tx1 -N4 "$FILE" | tr -d ' ')" = 7f454c46 ] || fail unreadable
[ "$(od -An -tx1 -j18 -N2 "$FILE" | tr -d ' ')" = 3e00 ] || fail architecture
chmod 755 "$work" && cp "$FILE" "$work/program" && chmod 755 "$work/program" && chown -R 1000:1000 "$work" || fail space
# It runs once to unpack itself, as the person and not as root.
cd "$work" && as_person ./program --appimage-extract >/dev/null && [ -e squashfs-root/AppRun ] || fail unreadable

share entry
entry=$(find squashfs-root -maxdepth 1 -name '*.desktop' | head -1)
value() { sed -n "s/^$1=//p" "$entry" 2>/dev/null | head -1; }
name=$(value Name)
[ -n "$name" ] || name=$(basename "$FILE" | sed 's/\.[Aa]pp[Ii]mage$//')
id=$(printf %s "$name" | tr '[:upper:]' '[:lower:]' | tr -cs 'a-z0-9' '-' | sed 's/^-//; s/-$//')
[ -n "$id" ] || id=$(printf %s "$name" | sha256sum | cut -c1-12)
version=$(value X-AppImage-Version | tr -cd '0-9A-Za-z.+~')
case $version in [0-9]*) ;; *) version=1 ;; esac
place=/opt/appimages/$id
icon=squashfs-root/.DirIcon
for file in png svg xpm; do [ -e "squashfs-root/$(value Icon).$file" ] && icon="squashfs-root/$(value Icon).$file" && break; done
# Before the folder with it moves.
class=$(value StartupWMClass) categories=$(value Categories)
# As a package it is removed and replaced like every other program.
mkdir -p package/DEBIAN package/usr/share/applications package/opt/appimages && mv squashfs-root "package$place" || fail space
{
    printf '[Desktop Entry]\nType=Application\nName=%s\nExec=env APPDIR=%s %s/AppRun %%F\nIcon=%s/%s\nCategories=%s\n' \
        "$name" "$place" "$place" "$place" "$(basename "$icon")" "$categories"
    [ -z "$class" ] || printf 'StartupWMClass=%s\n' "$class"
} >"package/usr/share/applications/appimage-$id.desktop"
printf 'Package: appimage-%s\nVersion: %s\nArchitecture: amd64\nMaintainer: Barq OS\nDescription: %s\n' "$id" "$version" "$name" >package/DEBIAN/control
chown -R 0:0 package && chmod -R u+rwX,go-w,a+rX package && dpkg-deb -Znone --build package program.deb || fail space
dpkg --force-downgrade -i program.deb || fail packages
finish
