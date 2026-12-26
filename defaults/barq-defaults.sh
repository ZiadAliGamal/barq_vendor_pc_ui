#!/system/bin/sh
# Settings that have no default of their own to overlay. Each is written once: a value the person changed, or one that is
# there already, stays. Run by init as root when the system has started (barq-defaults.rc).
once() { # namespace key value
    [ "$(settings get "$1" "$2")" = null ] && settings put "$1" "$2" "$3"
}

# The app menu opens with every app in a grid (0), which shows more at a glance than the categories (2).
once global pc_app_library 0
