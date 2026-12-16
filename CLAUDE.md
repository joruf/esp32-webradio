# ESP32-Webradio

## Wissen aus Cursor-Chats

Dieses Repository ist öffentlich: keine WLAN-Daten, IP-Adressen, MACs, Namen oder Servernamen in Dateien, Defaults oder Release-Bins.

### Arbeitsweise (Wünsche des Besitzers)
- WebUI-Texte immer auf Englisch. Changelog und Commit-Titel auch.
- Nach jeder Anpassung einen englischen GitHub-Titel nennen.
- Neues Release: Version in `src/config/firmware_config.h`, Eintrag in `ota/version.json`, `src/net/ota_version_embedded.h` nachziehen (nur die neuesten Einträge, Bin-Größe beachten), Bin nach `ota/releases/`. Jede neue Version braucht ihren Changelog-Eintrag. `ota/README.md` nennt noch einen alten Pfad der Header-Datei.
- "Deploy" heißt: auf alle gerade erreichbaren eigenen Radios (OTA, bei angestecktem Gerät auch USB), danach Version und Daten am Gerät prüfen.
- Stabiler, störungsfreier Stream hat Vorrang vor UI und Zusatzfunktionen.
- Ein Gerät ohne VS1053, Encoder oder Display muss trotzdem booten und ins Netz (bzw. SoftAP) kommen.

### Verhalten, das so bleiben muss
- Die Config darf nie von selbst durch Defaults ersetzt werden, nur wenn das Radio sonst nicht starten kann oder ein Update es zwingend braucht. Der Auto-Reset in `boot_validation.h` ist deshalb absichtlich auskommentiert.
- Ein Speichern ändert nur den geänderten Parameter. Neue Config-Felder müssen auch bei alten Configs speicherbar sein.
- Einstellungen in der WebUI wirken und speichern sofort, mit Erfolgs- oder Fehlermeldung (Toast).
- WLAN-Netze immer speichern, auch wenn sie nicht im Scan sind.
- Die WebUI setzt beim Laden nie selbst Werte (z. B. Lautstärke), erst vom Gerät lesen.
- Nach jedem Neustart, auch nach Stromtrennung, gilt die letzte Lautstärke.
- OTA: blockierender Dialog mit Fortschritt, Erfolg wird nach dem Neustart selbst erkannt. Zur Auswahl nur Versionen, deren Bin es wirklich gibt.

### Oberfläche
- Gestaltungsvorbild ist `sound.html`. Alle Seiten responsiv (auch Smartphone), Dark Mode ohne weißes Aufblitzen (serverseitig eingesetzt).
- Menü nur in `partials/nav_menu.html` pflegen. In den Seiten bleibt `@include_nav@` stehen, nie Menü-HTML einsetzen (mehrfach beanstandet).
- Schaltbilder: parallele Linien mit Abstand, nie zwei Leitungen aufeinander, keine Kästen über Leitungen.

### Entscheidungen
- HTTP statt HTTPS für die WebUI (nur Heimnetz), geprüft und nicht eingebaut.
- Hardware-Profil ist in der WebUI umschaltbar (nicht fest pro Binary). CAM und WROOM haben trotzdem getrennte Firmware-Images.
- Kein eigener Sender (Preset) pro Wecker, wurde eingebaut und wieder verworfen.

### Fallen
- NVS-Namespace ist fest (`NVS_NAMESPACE`), nie aus Hostname oder `NAME` ableiten. Sonst wirken Einstellungen verloren, Speichern schlägt fehl, Lautstärke ist nach dem Boot 0.
- Große JSON-Arrays beim Config-Merge oder Löschen und Neuschreiben von NVS-Keys haben WLAN-Speichern still scheitern lassen. Patches klein halten, `wifi_XX` in place schreiben.
- Ein Syntaxfehler in `app.js.h` legt die ganze WebUI lahm (Seiten ohne Daten). Nach Änderungen das JS mit `node --check` prüfen.
- Die meisten Seiten laufen als ISO-8859-1: Sonderzeichen in HTML/JS nur als ASCII oder HTML-Entity.
- Der Webserver ist synchron: `Content-Length` muss Menü- und Dark-Mode-Einschübe mitzählen (`servedHtmlLength`), sonst laden Seiten unvollständig. Zusätzliche Requests und Polling sparsam.
- `*.gz.h` und `nav_menu.h` werden beim Build erzeugt, nicht von Hand ändern.
- VS1053: Sinustest mit Soft-Reset legt den Stream still.
- Ein Wechsel der Partitionstabelle wirkt nur per USB-Flash, nicht per OTA.
- Nie zwei `pio`-Läufe parallel (kaputte `firmware.elf`, abgebrochene Flashes).
- `pio` liegt unter `~/.platformio/penv/bin/pio`. Scheitert `pio run -t upload` an esptool v5, mit `scripts/usb-flash-ui.sh` (direkt esptool) flashen.

### Hardware
- ST7735: RES fest an 3V3 (nicht an EN, BL oder einen GPIO), Backlight an GPIO33, nie an MOSI. Sonst Reset-Schleife oder nur weißes Bild.
- 1 px Versatz oder falsche Encoder-Richtung ist gerätespezifisch: über die Einstellungen (`display_colstart`, `display_rowstart`, Encoder invertieren) lösen, nicht global im Code.
- `esp32s3_touch28b` wird derzeit mit `RADIO_I2S_A2DP_TX` gebaut (Ton per I2S an einen WROOM als Bluetooth-Sender, kein VS1053). A2DP ist Bluetooth Classic, nicht BLE.
- Radio-Config auf weitere Geräte übertragen: `config/snapshots/` und `scripts/apply_radio_config.py` (WLAN-Passwort per Umgebungsvariable).
