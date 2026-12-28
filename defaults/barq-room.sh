#!/system/bin/sh
# Linux, Windows and Mac programs get most of the memory, and never all of it. One of them that takes more and more is ended itself then;
# before, the system closed everything else to make room for it: the desktop, the taskbar and the apps that were open.
GROUP=/sys/fs/cgroup/pc-containers
mkdir -p "$GROUP"
[ -e "$GROUP/memory.max" ] || exit 0
while read -r name size _; do [ "$name" = MemTotal: ] && total=$((size / 1024)); done </proc/meminfo
# A third for the system and Android's apps: 2.5 to 6 GB, but no more than half.
kept=$((total * 35 / 100))
[ $kept -ge 2560 ] || kept=2560
[ $kept -le 6144 ] || kept=6144
[ $kept -le $((total / 2)) ] || kept=$((total / 2))
# In megabytes, because this shell counts with 32 bits.
echo "$((total - kept))M" >"$GROUP/memory.max"
# What is swapped goes into the memory as well, only smaller.
echo "$((total / 4))M" >"$GROUP/memory.swap.max"
