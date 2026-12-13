#!/usr/bin/env python3
"""
NeoPad Wi-Fi UDP Receiver & Virtual Xbox 360 Gamepad Server (Linux & Windows)
Transforme un ou plusieurs smartphones/tablettes (Android, Fire OS, iOS...)
en manettes Xbox 360 sans fil (< 1 ms de latence en réseau local).

Backends supportés :
  - Linux   : evdev / uinput (profil exact Microsoft X-Box 360 pad — compatible Steam, Lutris, Wine/Proton, SDL2)
  - Windows : vgamepad / ViGEmBus (vraie manette Xbox 360 XInput)
  - Autres  : mode moniteur (réception & affichage des paquets UDP)
"""

import argparse
import socket
import struct
import sys
import threading
import time
from typing import Callable, Dict, Optional, Tuple

DEFAULT_PORT = 8888
DEFAULT_MAX_PLAYERS = 4
MAGIC = b"NP"

# Identifiants USB officiels d'une manette Microsoft Xbox 360 filaire (driver xpad)
XBOX360_VENDOR = 0x045E
XBOX360_PRODUCT = 0x028E
XBOX360_VERSION = 0x0110

# Définition des bits de boutons conformes au protocole NeoPad UDP (16 bits)
BTN_A = 1 << 0
BTN_B = 1 << 1
BTN_X = 1 << 2
BTN_Y = 1 << 3
BTN_L1 = 1 << 4
BTN_R1 = 1 << 5
BTN_L2 = 1 << 6
BTN_R2 = 1 << 7
BTN_SELECT = 1 << 8
BTN_START = 1 << 9
BTN_L3 = 1 << 10
BTN_R3 = 1 << 11
BTN_UP = 1 << 12
BTN_DOWN = 1 << 13
BTN_LEFT = 1 << 14
BTN_RIGHT = 1 << 15

BTN_NAMES = [
    ("A", BTN_A),
    ("B", BTN_B),
    ("X", BTN_X),
    ("Y", BTN_Y),
    ("L1", BTN_L1),
    ("R1", BTN_R1),
    ("L2", BTN_L2),
    ("R2", BTN_R2),
    ("SELECT", BTN_SELECT),
    ("START", BTN_START),
    ("L3", BTN_L3),
    ("R3", BTN_R3),
    ("HAUT", BTN_UP),
    ("BAS", BTN_DOWN),
    ("GAUCHE", BTN_LEFT),
    ("DROITE", BTN_RIGHT),
]


def scale_axis_16(val: int) -> int:
    """Convertit un axe signé 8 bits (-128..127) vers 16 bits (-32768..32767)."""
    if val <= -127:
        return -32768
    if val >= 127:
        return 32767
    return max(-32768, min(32767, int(val * 258)))


class VirtualGamepad:
    """Interface abstraite pour une manette virtuelle (Linux uinput / Windows ViGEm)."""

    def update(self, buttons_mask: int, lx: int, ly: int, rx: int, ry: int) -> None:
        raise NotImplementedError

    def close(self) -> None:
        pass


class LinuxXbox360Gamepad(VirtualGamepad):
    """Émule une manette Microsoft Xbox 360 filaire via uinput (profil xpad exact)."""

    def __init__(self, player_index: int, profile: str = "xbox360") -> None:
        import evdev
        from evdev import ecodes

        self.ecodes = ecodes
        self.profile = profile

        if profile == "xbox360":
            # Profil identique au pilote noyau Linux xpad :
            # reconnu sans remapping par Steam, Proton, Wine, Lutris, SDL2, émulateurs.
            cap = {
                ecodes.EV_KEY: [
                    ecodes.BTN_A,
                    ecodes.BTN_B,
                    ecodes.BTN_X,
                    ecodes.BTN_Y,
                    ecodes.BTN_TL,
                    ecodes.BTN_TR,
                    ecodes.BTN_SELECT,
                    ecodes.BTN_START,
                    ecodes.BTN_MODE,
                    ecodes.BTN_THUMBL,
                    ecodes.BTN_THUMBR,
                ],
                ecodes.EV_ABS: [
                    (ecodes.ABS_X, evdev.AbsInfo(value=0, min=-32768, max=32767, fuzz=16, flat=128, resolution=0)),
                    (ecodes.ABS_Y, evdev.AbsInfo(value=0, min=-32768, max=32767, fuzz=16, flat=128, resolution=0)),
                    (ecodes.ABS_Z, evdev.AbsInfo(value=0, min=0, max=255, fuzz=0, flat=0, resolution=0)),
                    (ecodes.ABS_RX, evdev.AbsInfo(value=0, min=-32768, max=32767, fuzz=16, flat=128, resolution=0)),
                    (ecodes.ABS_RY, evdev.AbsInfo(value=0, min=-32768, max=32767, fuzz=16, flat=128, resolution=0)),
                    (ecodes.ABS_RZ, evdev.AbsInfo(value=0, min=0, max=255, fuzz=0, flat=0, resolution=0)),
                    (ecodes.ABS_HAT0X, evdev.AbsInfo(value=0, min=-1, max=1, fuzz=0, flat=0, resolution=0)),
                    (ecodes.ABS_HAT0Y, evdev.AbsInfo(value=0, min=-1, max=1, fuzz=0, flat=0, resolution=0)),
                ],
            }
            self.ui = evdev.UInput(
                cap,
                name="Microsoft X-Box 360 pad",
                vendor=XBOX360_VENDOR,
                product=XBOX360_PRODUCT,
                version=XBOX360_VERSION,
                bustype=ecodes.BUS_USB,
            )
        else:
            cap = {
                ecodes.EV_KEY: [
                    ecodes.BTN_A, ecodes.BTN_B, ecodes.BTN_X, ecodes.BTN_Y,
                    ecodes.BTN_TL, ecodes.BTN_TR, ecodes.BTN_TL2, ecodes.BTN_TR2,
                    ecodes.BTN_SELECT, ecodes.BTN_START, ecodes.BTN_THUMBL, ecodes.BTN_THUMBR,
                    ecodes.BTN_DPAD_UP, ecodes.BTN_DPAD_DOWN, ecodes.BTN_DPAD_LEFT, ecodes.BTN_DPAD_RIGHT,
                ],
                ecodes.EV_ABS: [
                    (ecodes.ABS_X, evdev.AbsInfo(value=0, min=-32768, max=32767, fuzz=128, flat=2048, resolution=0)),
                    (ecodes.ABS_Y, evdev.AbsInfo(value=0, min=-32768, max=32767, fuzz=128, flat=2048, resolution=0)),
                    (ecodes.ABS_RX, evdev.AbsInfo(value=0, min=-32768, max=32767, fuzz=128, flat=2048, resolution=0)),
                    (ecodes.ABS_RY, evdev.AbsInfo(value=0, min=-32768, max=32767, fuzz=128, flat=2048, resolution=0)),
                    (ecodes.ABS_HAT0X, evdev.AbsInfo(value=0, min=-1, max=1, fuzz=0, flat=0, resolution=0)),
                    (ecodes.ABS_HAT0Y, evdev.AbsInfo(value=0, min=-1, max=1, fuzz=0, flat=0, resolution=0)),
                ],
            }
            self.ui = evdev.UInput(cap, name=f"NeoPad Virtual Gamepad P{player_index}", version=0x1)

    def update(self, buttons_mask: int, lx: int, ly: int, rx: int, ry: int) -> None:
        ec = self.ecodes
        self.ui.write(ec.EV_ABS, ec.ABS_X, scale_axis_16(lx))
        self.ui.write(ec.EV_ABS, ec.ABS_Y, scale_axis_16(ly))
        self.ui.write(ec.EV_ABS, ec.ABS_RX, scale_axis_16(rx))
        self.ui.write(ec.EV_ABS, ec.ABS_RY, scale_axis_16(ry))

        dpad_up = 1 if (buttons_mask & BTN_UP) else 0
        dpad_down = 1 if (buttons_mask & BTN_DOWN) else 0
        dpad_left = 1 if (buttons_mask & BTN_LEFT) else 0
        dpad_right = 1 if (buttons_mask & BTN_RIGHT) else 0
        self.ui.write(ec.EV_ABS, ec.ABS_HAT0X, dpad_right - dpad_left)
        self.ui.write(ec.EV_ABS, ec.ABS_HAT0Y, dpad_down - dpad_up)

        self.ui.write(ec.EV_KEY, ec.BTN_A, 1 if (buttons_mask & BTN_A) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_B, 1 if (buttons_mask & BTN_B) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_X, 1 if (buttons_mask & BTN_X) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_Y, 1 if (buttons_mask & BTN_Y) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_TL, 1 if (buttons_mask & BTN_L1) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_TR, 1 if (buttons_mask & BTN_R1) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_SELECT, 1 if (buttons_mask & BTN_SELECT) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_START, 1 if (buttons_mask & BTN_START) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_THUMBL, 1 if (buttons_mask & BTN_L3) else 0)
        self.ui.write(ec.EV_KEY, ec.BTN_THUMBR, 1 if (buttons_mask & BTN_R3) else 0)

        l2 = 1 if (buttons_mask & BTN_L2) else 0
        r2 = 1 if (buttons_mask & BTN_R2) else 0

        if self.profile == "xbox360":
            # Sur Xbox 360 (xpad), L2/R2 sont les gâchettes analogiques ABS_Z / ABS_RZ (0..255)
            self.ui.write(ec.EV_ABS, ec.ABS_Z, 255 if l2 else 0)
            self.ui.write(ec.EV_ABS, ec.ABS_RZ, 255 if r2 else 0)
        else:
            self.ui.write(ec.EV_KEY, ec.BTN_TL2, l2)
            self.ui.write(ec.EV_KEY, ec.BTN_TR2, r2)
            self.ui.write(ec.EV_KEY, ec.BTN_DPAD_UP, dpad_up)
            self.ui.write(ec.EV_KEY, ec.BTN_DPAD_DOWN, dpad_down)
            self.ui.write(ec.EV_KEY, ec.BTN_DPAD_LEFT, dpad_left)
            self.ui.write(ec.EV_KEY, ec.BTN_DPAD_RIGHT, dpad_right)

        self.ui.syn()

    def close(self) -> None:
        try:
            self.ui.close()
        except Exception:
            pass


class WindowsXbox360Gamepad(VirtualGamepad):
    """Émule une vraie manette Xbox 360 XInput sur Windows via vgamepad (ViGEmBus)."""

    def __init__(self, player_index: int) -> None:
        import vgamepad as vg

        self.vg = vg
        self.pad = vg.VX360Gamepad()
        self.btn_map = [
            (BTN_A, vg.XUSB_BUTTON.XUSB_GAMEPAD_A),
            (BTN_B, vg.XUSB_BUTTON.XUSB_GAMEPAD_B),
            (BTN_X, vg.XUSB_BUTTON.XUSB_GAMEPAD_X),
            (BTN_Y, vg.XUSB_BUTTON.XUSB_GAMEPAD_Y),
            (BTN_L1, vg.XUSB_BUTTON.XUSB_GAMEPAD_LEFT_SHOULDER),
            (BTN_R1, vg.XUSB_BUTTON.XUSB_GAMEPAD_RIGHT_SHOULDER),
            (BTN_SELECT, vg.XUSB_BUTTON.XUSB_GAMEPAD_BACK),
            (BTN_START, vg.XUSB_BUTTON.XUSB_GAMEPAD_START),
            (BTN_L3, vg.XUSB_BUTTON.XUSB_GAMEPAD_LEFT_THUMB),
            (BTN_R3, vg.XUSB_BUTTON.XUSB_GAMEPAD_RIGHT_THUMB),
            (BTN_UP, vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_UP),
            (BTN_DOWN, vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_DOWN),
            (BTN_LEFT, vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_LEFT),
            (BTN_RIGHT, vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_RIGHT),
        ]

    def update(self, buttons_mask: int, lx: int, ly: int, rx: int, ry: int) -> None:
        for mask, xbtn in self.btn_map:
            if buttons_mask & mask:
                self.pad.press_button(button=xbtn)
            else:
                self.pad.release_button(button=xbtn)

        self.pad.left_trigger(value=255 if (buttons_mask & BTN_L2) else 0)
        self.pad.right_trigger(value=255 if (buttons_mask & BTN_R2) else 0)

        # En XInput, l'axe Y est positif vers le haut (inverse du protocole HID/evdev)
        self.pad.left_joystick(x_value=scale_axis_16(lx), y_value=scale_axis_16(-ly))
        self.pad.right_joystick(x_value=scale_axis_16(rx), y_value=scale_axis_16(-ry))
        self.pad.update()

    def close(self) -> None:
        try:
            self.pad.reset()
            self.pad.update()
        except Exception:
            pass


def create_virtual_gamepad(player_index: int, mode: str) -> Tuple[Optional[VirtualGamepad], Optional[str]]:
    """Instancie le meilleur backend manette virtuelle selon l'OS et le mode demandé."""
    if mode == "none":
        return None, "mode moniteur uniquement (--mode none)"

    if sys.platform.startswith("linux"):
        profile = "generic" if mode == "generic" else "xbox360"
        try:
            return LinuxXbox360Gamepad(player_index, profile=profile), None
        except Exception as e:
            return None, (
                f"{e} — vérifiez `pip install evdev` et la règle udev /dev/uinput "
                f"(ou lancez `sudo ./linux/install_udev.sh`)"
            )

    if sys.platform == "win32":
        try:
            return WindowsXbox360Gamepad(player_index), None
        except Exception as e:
            return None, f"{e} — installez ViGEmBus et `pip install vgamepad`"

    return None, f"OS '{sys.platform}' sans backend manette virtuelle (mode moniteur uniquement)"


class PlayerSlot:
    """Représente un joueur connecté (une IP = une manette virtuelle dédiée)."""

    def __init__(self, index: int, ip: str, gamepad: Optional[VirtualGamepad]) -> None:
        self.index = index
        self.ip = ip
        self.gamepad = gamepad
        self.last_seen = time.time()
        self.packet_count = 0


def get_local_ip() -> str:
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


class NeoPadServer:
    """Serveur UDP NeoPad réutilisable (mode CLI ou embarqué dans NeoPad Companion)."""

    def __init__(
        self,
        port: int = DEFAULT_PORT,
        max_players: int = DEFAULT_MAX_PLAYERS,
        mode: str = "auto",
        verbose: bool = True,
        on_status_change: Optional[Callable[[], None]] = None,
    ) -> None:
        self.port = port
        self.max_players = max_players
        self.effective_mode = "xbox360" if mode == "auto" else mode
        self.verbose = verbose
        self.on_status_change = on_status_change

        self.local_ip = get_local_ip()
        self.players: Dict[str, PlayerSlot] = {}
        self.backend_available = False
        self.backend_error: Optional[str] = None

        self._stop_event = threading.Event()
        self._thread: Optional[threading.Thread] = None
        self._sock: Optional[socket.socket] = None
        self._preallocated_p1: Optional[VirtualGamepad] = None
        self._lock = threading.Lock()

    def get_connected_players(self) -> Dict[int, str]:
        with self._lock:
            return {slot.index: slot.ip for slot in self.players.values()}

    def start(self, blocking: bool = False) -> None:
        self._stop_event.clear()
        self.local_ip = get_local_ip()

        self._preallocated_p1, self.backend_error = create_virtual_gamepad(1, self.effective_mode)
        self.backend_available = self._preallocated_p1 is not None

        self._sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        self._sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self._sock.settimeout(0.5)
        self._sock.bind(("0.0.0.0", self.port))

        if self.verbose:
            print("=" * 68)
            print("   🎮 NEOPAD WI-FI UDP SERVER (Xbox 360 Virtual Gamepad)")
            print("=" * 68)
            print(f"📡 Écoute UDP     : 0.0.0.0:{self.port}")
            print(f"📲 IP à saisir    : {self.local_ip}")
            print(f"🕹️  Profil         : {self.effective_mode} ({sys.platform}) | Max joueurs: {self.max_players}")
            print("=" * 68)
            if self.backend_available:
                print("✅ Manette virtuelle Joueur 1 prête (Microsoft Xbox 360) !")
            else:
                print(f"ℹ️  [Manette virtuelle inactive] {self.backend_error}")

        self._notify_status()

        if blocking:
            self._serve_loop()
        else:
            self._thread = threading.Thread(target=self._serve_loop, name="NeoPadUDP", daemon=True)
            self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        if self._thread is not None and self._thread.is_alive():
            self._thread.join(timeout=2.0)
        self._cleanup()

    def _notify_status(self) -> None:
        if self.on_status_change is not None:
            try:
                self.on_status_change()
            except Exception:
                pass

    def _cleanup(self) -> None:
        if self._sock is not None:
            try:
                self._sock.close()
            except Exception:
                pass
            self._sock = None
        if self._preallocated_p1 is not None:
            self._preallocated_p1.close()
            self._preallocated_p1 = None
        with self._lock:
            for slot in self.players.values():
                if slot.gamepad is not None:
                    slot.gamepad.close()
            self.players.clear()

    def _serve_loop(self) -> None:
        last_log_time = time.time()
        total_packets = 0

        try:
            while not self._stop_event.is_set() and self._sock is not None:
                try:
                    data, addr = self._sock.recvfrom(1024)
                except socket.timeout:
                    continue
                except OSError:
                    break

                client_ip = addr[0]

                # 0. Auto-Découverte depuis NeoPad (Broadcast)
                if data == b"NEOPAD_DISCOVER":
                    reply = f"NEOPAD_SERVER_HERE:{socket.gethostname()}".encode()
                    self._sock.sendto(reply, addr)
                    if self.verbose:
                        print(f"\n📡 Auto-découverte réussie pour {client_ip}")
                    continue

                # 1. PING de test depuis l'application
                if data == b"NEOPAD_PING":
                    self._sock.sendto(b"NEOPAD_PONG", addr)
                    if self.verbose:
                        print(f"\n🏓 Ping répondu à {client_ip}")
                    continue

                # 2. Paquets de jeu NeoPad (9 octets)
                if len(data) >= 9 and data[:2] == MAGIC:
                    new_player = False
                    with self._lock:
                        slot = self.players.get(client_ip)
                        if slot is None:
                            if len(self.players) >= self.max_players:
                                continue
                            player_idx = len(self.players) + 1
                            if player_idx == 1 and self._preallocated_p1 is not None:
                                pad = self._preallocated_p1
                                self._preallocated_p1 = None
                            elif self.backend_available:
                                pad, err = create_virtual_gamepad(player_idx, self.effective_mode)
                                if err and self.verbose:
                                    print(f"\n⚠️  Impossible de créer la manette J{player_idx}: {err}")
                            else:
                                pad = None

                            slot = PlayerSlot(player_idx, client_ip, pad)
                            self.players[client_ip] = slot
                            new_player = True

                    if new_player:
                        if self.verbose:
                            print(f"\n🎮 Joueur {slot.index} connecté ({client_ip})")
                        self._notify_status()

                    slot.last_seen = time.time()
                    slot.packet_count += 1

                    buttons_mask = data[3] | (data[4] << 8)
                    lx = struct.unpack("b", bytes([data[5]]))[0]
                    ly = struct.unpack("b", bytes([data[6]]))[0]
                    rx = struct.unpack("b", bytes([data[7]]))[0]
                    ry = struct.unpack("b", bytes([data[8]]))[0]

                    if slot.gamepad is not None:
                        slot.gamepad.update(buttons_mask, lx, ly, rx, ry)

                    if self.verbose:
                        total_packets += 1
                        now = time.time()
                        if now - last_log_time >= 0.5:
                            fps = int(total_packets / (now - last_log_time))
                            total_packets = 0
                            last_log_time = now
                            active_btns = [name for name, mask in BTN_NAMES if (buttons_mask & mask) != 0]
                            btn_str = "+".join(active_btns) if active_btns else "---"
                            print(
                                f"\r⚡ [J{slot.index} {client_ip}] G:({lx:+04d},{ly:+04d}) D:({rx:+04d},{ry:+04d}) "
                                f"| Touches: {btn_str:<16} | {fps} Hz | Joueurs: {len(self.players)}",
                                end="",
                                flush=True,
                            )
        finally:
            self._cleanup()


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="NeoPad Wi-Fi UDP Server — Manette virtuelle Xbox 360 (Linux & Windows)"
    )
    parser.add_argument("--port", type=int, default=DEFAULT_PORT, help=f"Port UDP d'écoute (défaut: {DEFAULT_PORT})")
    parser.add_argument(
        "--max-players",
        type=int,
        default=DEFAULT_MAX_PLAYERS,
        help=f"Nombre maximal de joueurs simultanés (défaut: {DEFAULT_MAX_PLAYERS})",
    )
    parser.add_argument(
        "--mode",
        choices=["auto", "xbox360", "generic", "none"],
        default="auto",
        help="Profil manette virtuelle : auto/xbox360 (recommandé), generic (Linux legacy), none (moniteur seul)",
    )
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    server = NeoPadServer(port=args.port, max_players=args.max_players, mode=args.mode, verbose=True)
    try:
        server.start(blocking=True)
    except KeyboardInterrupt:
        print("\nArrêt du serveur NeoPad.")
        server.stop()


if __name__ == "__main__":
    main()
