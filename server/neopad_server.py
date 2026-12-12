#!/usr/bin/env python3
"""
NeoPad Wi-Fi UDP Receiver & Virtual Gamepad Server
Permet de transformer n'importe quel smartphone/tablette (y compris Amazon Fire OS, iOS, etc.)
en manette sans fil ultra-rapide (< 1 ms de latence) sur PC/Linux/Mac.
"""

import socket
import struct
import sys
import os
import time

PORT = 8888
MAGIC = b'NP'

# Définition des bits de boutons conformes au protocole NeoPad HID
BTN_NAMES = [
    ("A", 1 << 0),
    ("B", 1 << 1),
    ("X", 1 << 2),
    ("Y", 1 << 3),
    ("L1", 1 << 4),
    ("R1", 1 << 5),
    ("L2", 1 << 6),
    ("R2", 1 << 7),
    ("SELECT", 1 << 8),
    ("START", 1 << 9),
    ("L3", 1 << 10),
    ("R3", 1 << 11),
    ("HAUT", 1 << 12),
    ("BAS", 1 << 13),
    ("GAUCHE", 1 << 14),
    ("DROITE", 1 << 15),
]

def try_create_uinput_device():
    """Tente de créer un périphérique virtuel dans le noyau Linux via uinput si disponible"""
    try:
        import evdev
        from evdev import ecodes

        cap = {
            ecodes.EV_KEY: [
                ecodes.BTN_A, ecodes.BTN_B, ecodes.BTN_X, ecodes.BTN_Y,
                ecodes.BTN_TL, ecodes.BTN_TR, ecodes.BTN_TL2, ecodes.BTN_TR2,
                ecodes.BTN_SELECT, ecodes.BTN_START, ecodes.BTN_THUMBL, ecodes.BTN_THUMBR,
                ecodes.BTN_DPAD_UP, ecodes.BTN_DPAD_DOWN, ecodes.BTN_DPAD_LEFT, ecodes.BTN_DPAD_RIGHT
            ],
            ecodes.EV_ABS: [
                (ecodes.ABS_X, evdev.AbsInfo(value=0, min=-32767, max=32767, fuzz=128, flat=2048, resolution=0)),
                (ecodes.ABS_Y, evdev.AbsInfo(value=0, min=-32767, max=32767, fuzz=128, flat=2048, resolution=0)),
                (ecodes.ABS_RX, evdev.AbsInfo(value=0, min=-32767, max=32767, fuzz=128, flat=2048, resolution=0)),
                (ecodes.ABS_RY, evdev.AbsInfo(value=0, min=-32767, max=32767, fuzz=128, flat=2048, resolution=0)),
                (ecodes.ABS_HAT0X, evdev.AbsInfo(value=0, min=-1, max=1, fuzz=0, flat=0, resolution=0)),
                (ecodes.ABS_HAT0Y, evdev.AbsInfo(value=0, min=-1, max=1, fuzz=0, flat=0, resolution=0)),
            ]
        }
        ui = evdev.UInput(cap, name="NeoPad Virtual Gamepad", version=0x1)
        print("🎮 [uinput] Manette virtuelle créée avec succès dans /dev/input !")
        return ui
    except Exception as e:
        print(f"ℹ️  [uinput non actif] {e}")
        print("   (Pour créer un joystick virtuel système, exécutez avec: sudo python3 neopad_server.py)")
        return None

def get_local_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"

def main():
    local_ip = get_local_ip()
    print("=" * 65)
    print("   🎮 NEOPAD WI-FI UDP SERVER (Récepteur Manette Sans Fil)")
    print("=" * 65)
    print(f"📡 Serveur en écoute sur UDP 0.0.0.0:{PORT}")
    print(f"📲 Indiquez cette adresse IP dans NeoPad : {local_ip}")
    print("=" * 65)

    uinput_dev = try_create_uinput_device()

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.bind(("0.0.0.0", PORT))

    last_time = time.time()
    packet_count = 0

    while True:
        data, addr = sock.recvfrom(1024)

        # 0. Gestion de l'Auto-Découverte depuis NeoPad (Broadcast)
        if data == b"NEOPAD_DISCOVER":
            reply = f"NEOPAD_SERVER_HERE:{socket.gethostname()}".encode()
            sock.sendto(reply, addr)
            print(f"📡 Auto-découverte réussie pour {addr[0]}")
            continue

        # 1. Gestion du PING de test depuis l'application
        if data == b"NEOPAD_PING":
            sock.sendto(b"NEOPAD_PONG", addr)
            print(f"🏓 Ping répondu avec succès à {addr[0]}")
            continue

        # 2. Gestion des paquets de jeu NeoPad (9 octets)
        if len(data) >= 9 and data[:2] == MAGIC:
            seq = data[2]
            buttons_mask = data[3] | (data[4] << 8)
            lx = struct.unpack("b", bytes([data[5]]))[0]
            ly = struct.unpack("b", bytes([data[6]]))[0]
            rx = struct.unpack("b", bytes([data[7]]))[0]
            ry = struct.unpack("b", bytes([data[8]]))[0]

            active_btns = [name for name, mask in BTN_NAMES if (buttons_mask & mask) != 0]

            # Si uinput est actif, on émet les inputs physiques vers le système d'exploitation
            if uinput_dev:
                from evdev import ecodes
                # Mise à l'échelle standard 16 bits (-32767..32767) pour compatibilité PES / SDL2 / Steam
                uinput_dev.write(ecodes.EV_ABS, ecodes.ABS_X, int(lx * 258))
                uinput_dev.write(ecodes.EV_ABS, ecodes.ABS_Y, int(ly * 258))
                uinput_dev.write(ecodes.EV_ABS, ecodes.ABS_RX, int(rx * 258))
                uinput_dev.write(ecodes.EV_ABS, ecodes.ABS_RY, int(ry * 258))

                dpad_up = 1 if (buttons_mask & (1 << 12)) else 0
                dpad_down = 1 if (buttons_mask & (1 << 13)) else 0
                dpad_left = 1 if (buttons_mask & (1 << 14)) else 0
                dpad_right = 1 if (buttons_mask & (1 << 15)) else 0
                uinput_dev.write(ecodes.EV_ABS, ecodes.ABS_HAT0X, dpad_right - dpad_left)
                uinput_dev.write(ecodes.EV_ABS, ecodes.ABS_HAT0Y, dpad_down - dpad_up)

                # Boutons (tous les 16 bits inclus : L3, R3 et D-Pad)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_A, 1 if (buttons_mask & (1 << 0)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_B, 1 if (buttons_mask & (1 << 1)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_X, 1 if (buttons_mask & (1 << 2)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_Y, 1 if (buttons_mask & (1 << 3)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_TL, 1 if (buttons_mask & (1 << 4)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_TR, 1 if (buttons_mask & (1 << 5)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_TL2, 1 if (buttons_mask & (1 << 6)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_TR2, 1 if (buttons_mask & (1 << 7)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_SELECT, 1 if (buttons_mask & (1 << 8)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_START, 1 if (buttons_mask & (1 << 9)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_THUMBL, 1 if (buttons_mask & (1 << 10)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_THUMBR, 1 if (buttons_mask & (1 << 11)) else 0)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_DPAD_UP, dpad_up)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_DPAD_DOWN, dpad_down)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_DPAD_LEFT, dpad_left)
                uinput_dev.write(ecodes.EV_KEY, ecodes.BTN_DPAD_RIGHT, dpad_right)
                uinput_dev.syn()

            packet_count += 1
            now = time.time()
            if now - last_time >= 0.5:
                fps = int(packet_count / (now - last_time))
                packet_count = 0
                last_time = now
                btn_str = "+".join(active_btns) if active_btns else "---"
                print(f"\r⚡ [Wi-Fi] Stick G: ({lx:+04d},{ly:+04d}) | Stick D: ({rx:+04d},{ry:+04d}) | Touches: {btn_str:<16} | {fps} Hz", end="", flush=True)

if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("\nArrêt du serveur NeoPad.")
