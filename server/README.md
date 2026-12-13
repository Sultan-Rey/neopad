# NeoPad Companion (Windows & Linux)

Serveur Wi-Fi UDP qui transforme un ou plusieurs téléphones/tablettes (Android, Fire OS) en **manettes Xbox 360 virtuelles** (< 1 ms de latence, jusqu'à 4 joueurs simultanés).

> **Note macOS / iPadOS :** utilisez directement le mode **⚡ BLE HID** dans NeoPad (aucun logiciel requis côté Mac).

## Installation rapide (binaire autonome)

Téléchargez la dernière version depuis la page **Releases** du dépôt :
- **Windows** : `NeoPad-Companion-Windows.exe` *(nécessite le pilote gratuit [ViGEmBus](https://github.com/nefarius/ViGEmBus/releases))*
- **Linux** : `NeoPad-Companion-Linux.tar.gz`

### Linux sans `sudo` (une seule fois)
```bash
sudo ./linux/install_udev.sh
```
Puis lancez simplement `./NeoPad-Companion` (icône dans la barre des tâches) ou `./NeoPad-Companion --no-tray` en mode terminal.

## Lancer depuis les sources Python
```bash
pip install -r requirements.txt
python3 neopad_companion.py
```
Options disponibles : `--port 8888`, `--max-players 4`, `--mode auto|xbox360|generic|none`, `--no-tray`.
