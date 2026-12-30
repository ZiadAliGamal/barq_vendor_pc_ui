# What the programs for Windows, Ubuntu and Mac left, for the logs that Diagnostics saves. As the person's user.
export PATH=/usr/local/bin:/usr/bin:/bin
told() { echo "== $*"; timeout 20 "$@" 2>&1; echo; }
told date
told df -h / "$HOME"
told free -m
told ps -eo pid,etimes,time,rss,args --sort=-rss --cols=300
told dpkg-query -W -f='${Package} ${Version} ${Status}\n' 'wine*' 'mesa*' 'libva*' 'libgl*' 'google-chrome*' xwayland
told ls -la /var/lib/barq /usr/local/lib/barq /dev/dri
if [ -x /usr/local/bin/barq-windows ]; then for what in settings parts drives list programs; do told barq-windows $what; done; fi
if [ -x /usr/local/bin/barq-mac ]; then told barq-mac list; fi
for file in /var/log/barq-apps.log /var/tmp/pc-portal.log /tmp/pc-portal.log; do
    [ ! -r $file ] || { echo "== $file"; tail -c 400000 $file; echo; }
done
