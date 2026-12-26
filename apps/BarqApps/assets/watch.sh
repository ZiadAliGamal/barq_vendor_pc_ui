# How far the Terminal's service is with the packages for sound and graphics. It says nothing itself until it is through, but apt writes
# into its log how much it will load and install, and then each thing. This ends when the app closes the terminal.
while sleep 1; do
    [ -r /var/log/pc-base-packages.log ] && awk '
        function bytes(number, unit) { gsub(/,/, "", number); return number * (unit ~ /^MB/ ? 1e6 : unit ~ /^kB/ ? 1e3 : 1) }
        /^\+ apt-get install/ { run++; all = need = got = changes = 0 }
        / newly installed,/ { all = $1 + $3 }
        /^Need to get / { need = bytes($4, $5) }
        /^Get:[0-9]+ / && match($0, /\[[0-9.,]+ [kM]?B\]$/) { split(substr($0, RSTART + 1), size, " "); got += bytes(size[1], size[2]) }
        /^(Unpacking|Setting up) / { changes++ }
        END {
            # The lists, then what sound needs, then the drivers and all else.
            split("0.15 0.30 1", ends, " ")
            begin = run ? ends[run] : 0
            end = ends[run + 1] ? ends[run + 1] : 1
            # The lists have 31 MB together; of the packages apt says how much they are.
            if (!run) need = 31e6
            loaded = need ? (got < need ? got / need : 1) : changes > 0
            part = run ? 0.67 * loaded + 0.33 * (all ? changes / (2 * all) : 0) : loaded
            printf "@part %.3f\n", begin + part * (end - begin)
        }' /var/log/pc-base-packages.log
done
