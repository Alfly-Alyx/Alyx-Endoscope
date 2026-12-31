#!/bin/sh
# Essaie le paquet installé avec la caméra simulée : captures, puis interface sous Wayland.
set -eu
XDG_RUNTIME_DIR=$(mktemp -d)
HOME=$(mktemp -d)
export XDG_RUNTIME_DIR HOME
# Sans cela, le Qt d'openSUSE envoie ses messages au journal système.
export QT_FORCE_STDERR_LOGGING=1
chmod 700 "$XDG_RUNTIME_DIR"

QT_QPA_PLATFORM=offscreen alyx-endoscope --demo --diagnostic
for extension in jpg mkv; do
    test "$(cat "$HOME"/Pictures/Endoscope/Endoscope_*."$extension" | wc -c)" -gt 10000
done

# Weston dans Xvfb plutôt que son mode sans écran : Qt 6.4 plante sous Wayland quand
# la session n'a aucun périphérique de saisie, ce qui n'arrive pas sur un appareil réel.
Xvfb :77 -screen 0 800x900x24 > "$HOME/xvfb.log" 2>&1 &
xvfb=$!
trap 'kill $xvfb 2>/dev/null || true' EXIT
for _ in $(seq 50); do
    test -S /tmp/.X11-unix/X77 && break
    sleep 0.2
done
DISPLAY=:77 weston --backend=x11-backend.so --socket=wl-test --idle-time=0 > "$HOME/weston.log" 2>&1 &
weston=$!
trap 'kill $weston $xvfb 2>/dev/null || true' EXIT
for _ in $(seq 50); do
    test -S "$XDG_RUNTIME_DIR/wl-test" && break
    sleep 0.2
done
test -S "$XDG_RUNTIME_DIR/wl-test" || { cat "$HOME/weston.log"; exit 1; }

# L'interface doit rester ouverte sans erreur : timeout renvoie alors 124.
status=0
WAYLAND_DISPLAY=wl-test QT_QPA_PLATFORM=wayland QT_QUICK_BACKEND=software \
    timeout 8 alyx-endoscope --demo > "$HOME/app.log" 2>&1 || status=$?
cat "$HOME/app.log"
test "$status" -eq 124
if grep -E 'qrc:|is not installed|Could not' "$HOME/app.log"; then exit 1; fi
