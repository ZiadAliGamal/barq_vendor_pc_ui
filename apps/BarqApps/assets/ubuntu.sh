# What a fresh Ubuntu needs to be at home on Barq OS, after the Terminal's service has given it sound and graphics.
shares '
    lists   1  4
    basics 27 12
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
# Arabic and every other script in every program, and the tools that programs call.
share basics
packages install --no-install-recommends fonts-noto-core fonts-noto-color-emoji fonts-liberation locales file xdg-utils shared-mime-info \
    desktop-file-utils hicolor-icon-theme adwaita-icon-theme || fail packages
packages clean
finish
