#!/usr/bin/env python3
"""
NeoPad Companion — Application System Tray (Windows & Linux)
Lance automatiquement le serveur UDP NeoPad (manette Xbox 360 virtuelle)
dans la barre des tâches sans terminal.
"""

import argparse
import sys
import time
from typing import Optional

from neopad_server import DEFAULT_MAX_PLAYERS, DEFAULT_PORT, NeoPadServer


def build_tray_icon_image(connected_count: int = 0, backend_ok: bool = True):
    """Génère une icône manette 64x64 en mémoire (aucun fichier image externe requis)."""
    from PIL import Image, ImageDraw

    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    # Fond arrondi sombre
    draw.rounded_rectangle((2, 2, 62, 62), radius=14, fill=(18, 22, 34, 255))

    # Couleur d'accentuation selon l'état
    if not backend_ok:
        accent = (239, 68, 68, 255)      # Rouge : pilote/uinput manquant
    elif connected_count > 0:
        accent = (34, 197, 94, 255)      # Vert : joueur(s) connecté(s)
    else:
        accent = (6, 182, 212, 255)      # Cyan : prêt / en attente

    # Silhouette manette stylisée
    draw.rounded_rectangle((10, 20, 54, 44), radius=10, fill=accent)
    draw.ellipse((8, 26, 28, 50), fill=accent)
    draw.ellipse((36, 26, 56, 50), fill=accent)

    # Croix D-Pad (gauche)
    draw.rectangle((16, 30, 26, 34), fill=(18, 22, 34, 255))
    draw.rectangle((19, 27, 23, 37), fill=(18, 22, 34, 255))

    # Boutons ABXY (droite)
    draw.ellipse((42, 26, 46, 30), fill=(18, 22, 34, 255))
    draw.ellipse((46, 30, 50, 34), fill=(18, 22, 34, 255))
    draw.ellipse((38, 30, 42, 34), fill=(18, 22, 34, 255))
    draw.ellipse((42, 34, 46, 38), fill=(18, 22, 34, 255))

    return img


def run_with_tray(server: NeoPadServer) -> bool:
    """Démarre l'icône System Tray. Retourne False si l'environnement graphique n'est pas disponible."""
    try:
        import pystray
        from pystray import Menu, MenuItem
    except Exception:
        return False

    icon_holder: dict = {"icon": None}

    def status_title() -> str:
        players = server.get_connected_players()
        if not server.backend_available:
            return "Statut : Pilote manette inactif"
        if not players:
            return "Statut : En attente de NeoPad..."
        return f"Statut : {len(players)} manette(s) connectée(s)"

    def players_summary() -> str:
        players = server.get_connected_players()
        if not players:
            return "Aucun joueur connecté"
        return ", ".join(f"J{idx}: {ip}" for idx, ip in sorted(players.items()))

    def refresh_tray() -> None:
        icon: Optional[pystray.Icon] = icon_holder.get("icon")
        if icon is None:
            return
        players = server.get_connected_players()
        icon.icon = build_tray_icon_image(len(players), server.backend_available)
        icon.title = f"NeoPad Companion ({server.local_ip}:{server.port}) — {len(players)} J"
        icon.update_menu()

    def on_quit(icon, item) -> None:
        server.stop()
        icon.stop()

    server.on_status_change = refresh_tray
    server.start(blocking=False)

    menu = Menu(
        MenuItem("NeoPad Companion (Xbox 360)", None, enabled=False),
        MenuItem(lambda item: f"IP : {server.local_ip}:{server.port}", None, enabled=False),
        MenuItem(lambda item: status_title(), None, enabled=False),
        MenuItem(lambda item: players_summary(), None, enabled=False),
        Menu.SEPARATOR,
        MenuItem("Quitter NeoPad Companion", on_quit),
    )

    try:
        icon = pystray.Icon(
            "NeoPadCompanion",
            build_tray_icon_image(0, server.backend_available),
            title=f"NeoPad Companion ({server.local_ip}:{server.port})",
            menu=menu,
        )
        icon_holder["icon"] = icon
        icon.run()
        return True
    except Exception as e:
        print(f"ℹ️  System Tray indisponible ({e}), bascule en mode terminal.")
        server.stop()
        return False


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="NeoPad Companion — Serveur Xbox 360 dans la barre des tâches (Windows & Linux)"
    )
    parser.add_argument("--port", type=int, default=DEFAULT_PORT, help=f"Port UDP (défaut: {DEFAULT_PORT})")
    parser.add_argument(
        "--max-players",
        type=int,
        default=DEFAULT_MAX_PLAYERS,
        help=f"Nombre maximal de joueurs (défaut: {DEFAULT_MAX_PLAYERS})",
    )
    parser.add_argument(
        "--mode",
        choices=["auto", "xbox360", "generic", "none"],
        default="auto",
        help="Profil manette virtuelle",
    )
    parser.add_argument(
        "--no-tray",
        action="store_true",
        help="Forcer le mode terminal sans icône dans la barre des tâches",
    )
    return parser.parse_args()


def main() -> None:
    args = parse_args()

    if not args.no_tray:
        tray_server = NeoPadServer(
            port=args.port,
            max_players=args.max_players,
            mode=args.mode,
            verbose=False,
        )
        if run_with_tray(tray_server):
            return

    cli_server = NeoPadServer(
        port=args.port,
        max_players=args.max_players,
        mode=args.mode,
        verbose=True,
    )
    try:
        cli_server.start(blocking=True)
    except KeyboardInterrupt:
        print("\nArrêt de NeoPad Companion.")
        cli_server.stop()


if __name__ == "__main__":
    main()
