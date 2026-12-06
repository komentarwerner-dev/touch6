# Touch6

Ein Android-Homescreen im Stil des iPod touch mit iOS 6 – gedacht für ein entgoogeltes Galaxy A23 5G mit LineageOS-GSI.

## Installieren

Neueste APK direkt auf dem Handy laden:
**https://github.com/komentarwerner-dev/touch6/releases/latest/download/touch6.apk**

Danach in den Android-Einstellungen *SpringBoard* als Standard-Startbildschirm wählen.

## Bedienung

- **Icon tippen** → App öffnen
- **Icon lange drücken** → Ins Dock legen / App-Info / Löschen
- **Leere Stelle lange drücken** → Theme-Ordner und Icon-Pack wählen
- **Home-Taste** → zurück zur ersten Seite

## Eigenes Theme

Lege auf dem Gerät einen Ordner an, z. B. `Theme`, und wähle ihn über langes Drücken aus:

```
Theme/
  wallpaper.png      Hintergrund
  dock.png           (optional) eigenes Dock-Bild
  icons/
    org.lineageos.etar.png   ← nach Paketname
    Kalender.png             ← oder nach App-Name
```

Alternativ werden installierte Icon-Packs im ADW/Nova-Format erkannt.
Apps ohne passendes Icon bekommen automatisch eine abgerundete Version mit Glanzlicht.

Das Repo enthält keine fremden Grafiken – Icons und Hintergründe bringst du selbst mit.
