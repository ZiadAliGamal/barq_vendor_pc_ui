# Put in front of every script that Barq Apps runs as root in the Ubuntu container. The app reads what they print:
#   @step NAME        a part begins that the person reads about (strings.xml: step_NAME)
#   @share NAME       the next of the shares begins that the script has in its table (core/Shares.kt makes one percentage of them)
#   @part 0.42        how much of the work of this share is done
#   @fail REASON      it ends here (strings.xml: failure_REASON)
#   @done             it ends well
#   dlstatus:… and pmstatus:…    apt's own progress, with a percentage
# Everything else goes to the log.
set -u
umask 022
export HOME=/root LC_ALL=C.UTF-8 DEBIAN_FRONTEND=noninteractive PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
LOG=/var/log/barq-apps.log
PERSON=$(getent passwd 1000 | cut -d: -f1)
FETCHED=/var/cache/barq
exec 3>&1 >>"$LOG" 2>&1 </dev/null
# Not in root's own folder, where the person's programs may not be.
cd /
echo "== $(date -u) $0"

step() { BEGAN=$(stat -c %s "$LOG"); echo "@step $1" >&3; }
share() { echo "@share $1" >&3; }
# The table is for the app, which reads it in the script's text.
shares() { :; }
finish() { echo "@done" >&3; exit 0; }

# What the log got since the last download or part of the work began: an older line is no reason for what fails now.
BEGAN=$(stat -c %s "$LOG")
recent() { tail -c "+$((BEGAN + 1))" "$LOG"; }

# Named after what the log shows, when it shows it.
fail() {
    if recent | tail -n 40 | grep -qiE 'temporary failure resolving|could not resolve|failed to fetch|unable to connect|connection (timed out|refused|failed)|network is unreachable'; then
        echo "@fail offline" >&3
    elif [ "$(df --output=avail -k / | tail -1)" -lt 102400 ] || recent | tail -n 40 | grep -qi 'no space left'; then
        echo "@fail space" >&3
    else
        echo "@fail $1" >&3
    fi
    exit 1
}

# The container's own setup may still be busy with apt: wait for it.
packages() {
    apt-get -o APT::Status-Fd=3 -o DPkg::Lock::Timeout=900 -o Dpkg::Options::=--force-confold -y "$@"
}

# A file from its maker, checked, kept until the setup ends: fetch URL SHA256 NAME. The name is that of its share.
fetch() {
    share "$3"
    mkdir -p "$FETCHED"
    BEGAN=$(stat -c %s "$LOG")
    echo "$2  $FETCHED/$3" | sha256sum -c --quiet && return 0
    /usr/lib/apt/apt-helper -o APT::Status-Fd=3 download-file "$1" "$FETCHED/$3" "SHA256:$2"
}

# Unpacks a .tar.xz and says how far it is: unpack FILE FOLDER
unpack() {
    size=$(xz --robot --list "$1" | awk '$1 == "totals" {print $5}')
    tar -C "$2" -xJf "$1" --checkpoint=400 --checkpoint-action="exec=awk 'BEGIN {print \"@part\", '\$TAR_CHECKPOINT' * 10240 / $size}' >&3"
}

as_person() { setpriv --reuid 1000 --regid 1000 --init-groups env HOME="/home/$PERSON" USER="$PERSON" PC_STORAGE="${PC_STORAGE:-/home/$PERSON}" "$@"; }

# Films keep the screen on in every program (barq-awake.py), and protected ones say where they play (barq-films.py). Needs python3-gi.
awake() {
    install -m 755 /usr/local/lib/barq/awake.py /usr/local/bin/barq-awake && install -m 755 /usr/local/lib/barq/films.py /usr/local/bin/barq-films && install -d /usr/share/dbus-1/services &&
        printf '[D-BUS Service]\nName=org.freedesktop.ScreenSaver\nExec=/usr/local/bin/barq-awake service\n' >/usr/share/dbus-1/services/org.freedesktop.ScreenSaver.service
}
