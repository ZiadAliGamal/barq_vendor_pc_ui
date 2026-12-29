# What a fresh Ubuntu needs to be at home on Barq OS, after the Terminal's service has given it sound and graphics.
shares '
    lists   1  4
    basics 37 15
'
step packages
# Ubuntu's Firefox, Chromium and Thunderbird are only stubs that install a snap, which needs a system of its own. Better to say
# that there is no such package than to install something that never starts.
cat > /etc/apt/preferences.d/barq-no-snap <<'PIN'
Package: snapd
Pin: release a=*
Pin-Priority: -10
PIN
share lists
packages update || fail offline
# Arabic and every other script in every program, the tools that programs call, and what makes the many programs with GTK 3 dark.
share basics
packages install --no-install-recommends fonts-ubuntu fonts-noto-core fonts-noto-ui-core fonts-noto-color-emoji fonts-liberation fonts-dejavu-core \
    fonts-droid-fallback fonts-inter fonts-crosextra-carlito fonts-crosextra-caladea locales file xdg-utils shared-mime-info desktop-file-utils \
    hicolor-icon-theme adwaita-icon-theme gsettings-desktop-schemas dconf-gsettings-backend gnome-themes-extra-data libglib2.0-bin python3-gi || fail packages
packages clean
awake

# Ubuntu's own letters for its programs. And the names that documents and programs of other systems use lead to the font that comes
# nearest, unless the real one was added (fonts.sh).
near() { # FONT NAME;NAME...
    echo "$2" | tr ';' '\n' | while read -r name; do
        echo "  <alias binding=\"same\"><family>$name</family><accept><family>$1</family></accept></alias>"
    done
}
{
    echo '<?xml version="1.0"?>'
    echo '<!DOCTYPE fontconfig SYSTEM "urn:fontconfig:fonts.dtd">'
    echo '<fontconfig>'
    near 'Inter' 'San Francisco;SF Pro;SF Pro Text;SF Pro Display;SF Pro Rounded;SF Compact;.SF NS;.SF NS Text;.SF NS Display;.AppleSystemUIFont;System Font;Helvetica Neue;Lucida Grande;Avenir;Avenir Next'
    near 'DejaVu Sans Mono' 'Menlo;Monaco;SF Mono;Andale Mono;Lucida Console;Consolas'
    near 'Liberation Sans' 'Geneva;Microsoft Sans Serif'
    near 'Noto Sans Arabic UI' 'Geeza Pro;SF Arabic;Al Nile;Al Tarikh;Damascus'
    near 'Noto Naskh Arabic' 'Baghdad;Al Bayan;Traditional Arabic;Simplified Arabic;Arabic Typesetting;Sakkal Majalla'
    near 'Droid Sans Fallback' 'PingFang SC;PingFang TC;PingFang HK;Hiragino Sans;Hiragino Kaku Gothic ProN;Apple SD Gothic Neo;Microsoft YaHei;SimSun;Yu Gothic;Meiryo;MS Gothic;Malgun Gothic'
    near 'Noto Color Emoji' 'Apple Color Emoji;Segoe UI Emoji'
    near 'Ubuntu Sans' 'Segoe UI;Tahoma;Cantarell;system-ui'
    near 'Ubuntu Sans Mono' 'ui-monospace;Cascadia Mono;Cascadia Code'
    echo '  <alias><family>sans-serif</family><prefer><family>Ubuntu Sans</family></prefer></alias>'
    echo '  <alias><family>monospace</family><prefer><family>Ubuntu Sans Mono</family></prefer></alias>'
    echo '</fontconfig>'
} >/etc/fonts/conf.d/56-barq.conf
# Programs that draw their own title bar show only the button that closes unless they are told of the others.
{
    printf '[org.gnome.desktop.interface]\nfont-name="Ubuntu Sans 11"\ndocument-font-name="Ubuntu Sans 11"\nmonospace-font-name="Ubuntu Sans Mono 13"\n'
    printf '[org.gnome.desktop.wm.preferences]\nbutton-layout="appmenu:minimize,maximize,close"\n'
} >/usr/share/glib-2.0/schemas/95_barq.gschema.override && glib-compile-schemas /usr/share/glib-2.0/schemas
for version in 3.0 4.0; do
    mkdir -p "/etc/xdg/gtk-$version" && printf '[Settings]\ngtk-font-name=Ubuntu Sans 11\ngtk-decoration-layout=appmenu:minimize,maximize,close\n' >"/etc/xdg/gtk-$version/settings.ini"
done
fc-cache
finish
