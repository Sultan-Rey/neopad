#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RULE_SRC="$SCRIPT_DIR/99-neopad-uinput.rules"
RULE_DST="/etc/udev/rules.d/99-neopad-uinput.rules"

if [[ $EUID -ne 0 ]]; then
    echo "Exécutez ce script avec sudo : sudo $0"
    exit 1
fi

echo "📦 Installation de la règle udev NeoPad (/dev/uinput sans sudo)..."
install -m 644 "$RULE_SRC" "$RULE_DST"

echo "🔌 Chargement du module noyau uinput..."
modprobe uinput || true
echo "uinput" > /etc/modules-load.d/neopad-uinput.conf

echo "🔄 Rechargement des règles udev..."
udevadm control --reload-rules
udevadm trigger --subsystem-match=misc --attr-match=name=uinput || udevadm trigger

echo "✅ Terminé ! Vous pouvez maintenant lancer NeoPad Companion sans sudo."
