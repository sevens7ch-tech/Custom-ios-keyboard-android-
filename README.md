<p align="center">
  <img src="docs/logo.png" width="112" alt="iOS Keyboard logo">
</p>

<h1 align="center">German-iOS Keyboard for Android</h1>

<p align="center">
  <a href="https://github.com/sevens7ch-tech/Custom-ios-keyboard-android-/actions/workflows/build-apk.yml"><img src="https://github.com/sevens7ch-tech/Custom-ios-keyboard-android-/actions/workflows/build-apk.yml/badge.svg" alt="Build"></a>
</p>

Credits / Danksagung

Dieses Projekt ist ein Fork von [ios-keyboard-android](https://github.com/qxmcu/ios-keyboard-android), ursprünglich entwickelt von [@qxmcu](https://github.com/qxmcu) (Originalautor).

An Android keyboard that looks and behaves like the iOS 26 keyboard: Liquid Glass, the new key shapes, the accent bar, the space-bar trackpad, iOS dictation commands and the rest. Works on phones, foldables and tablets (Android 8+). No root, no account, no tracking.

It was a one-person fan project that gets better with every update and now with performance optimization and new features

**Download:** die neueste Version unter [Releases](https://github.com/sevens7ch-tech/Custom-ios-keyboard-android-/releases/latest), die Datei mit **arm64**. Jeder Build auf main wird automatisch veröffentlicht, und die App findet neue Versionen selbst.

## Änderungen gegenüber dem Original

Alle Änderungen dieses Forks (sevens7ch-tech) im Vergleich zu [qxmcu/ios-keyboard-android](https://github.com/qxmcu/ios-keyboard-android).

### Wortvorschläge und Worterkennung

- **Eigene Wortfolgen für jede Sprache:** Die Tastatur lernt, welche Wörter du nacheinander schreibst, und behält das auch nach einem Neustart. Im Original galt das nur für Englisch.
- **Deutsche Großschreibung:** Substantive werden groß vorgeschlagen („haus“ → „Haus“). Grundlage sind eindeutige Endungen wie -ung, -heit, -keit, -schaft und -tion und wie du selbst Wörter schreibst. Eindeutige Fälle korrigiert die Tastatur beim Leerzeichen selbst.
- **Deutsche Satzanfänge:** Am Anfang einer Nachricht kommen typische Wörter wie „Ich“, „Hallo“, „Danke“ oder „Moin“.
- **Nie mehr leere Vorschlagsleiste:** Nach einem unbekannten Wort, etwa einem Namen, zeigt sie die häufigsten Wörter.
- **3, 4 oder 5 Vorschläge:** einstellbar, das wahrscheinlichste Wort bleibt in der Mitte.
- **Mehrsprachigkeit:** Die Sprache eines Satzes wird daran erkannt, in welcher Sprache seine Wörter deutlich häufiger sind. Die Vorschläge für das nächste Wort folgen dieser Sprache, etwa bei einem englischen Satz auf der deutschen Tastatur. Das funktioniert auch bei ausgeschalteter Autokorrektur.
- **Vorschläge für ein Wort mitten im Text:** Setzt du den Cursor auf ein Wort, bietet die Leiste Alternativen an, bewertet nach den Wörtern davor und danach:
  - Tippfehler-Korrekturen
  - passendere Wörter, z. B. das/dass, seit/seid, by/buy, their/there
  - Großschreibung und andere Formen desselben Worts

  Ein Tippen ersetzt das ganze Wort.
- **Flüssigeres Tippen:** Die Vorschläge werden im Hintergrund berechnet, ein Tastendruck wartet nicht mehr darauf.

### Tasten und Layout

- **Punkt und Komma neben der Leertaste sind leichter zu treffen:**
  - breiter als bisher
  - die Leertaste beansprucht nur noch 25 % statt 45 % ihrer Fläche
  - Punkt halten: ? ! … : ;
  - Komma halten: ' " - ; :
- **„!“ und „?“ in der unteren Buchstabenreihe:** auf der deutschen und den nordischen Tastaturen links vom Y und rechts vom M, wo vorher Lücken waren. Halten gibt ¡ bzw. ¿. Abschaltbar.
- **Werkzeuge auf 123:** Langes Drücken auf 123 öffnet die Werkzeugleiste mit Globus, Emoji, Mikrofon usw. Kurzes Tippen wechselt wie gewohnt zu den Zahlen.
- **Brüche in der Zahlenreihe:** Langes Drücken auf eine Ziffer gibt Brüche und hochgestellte Zahlen (1: ½ ⅓ ¼ …, 3: ¾ …, 0: ° ‰).
- **Deutlichere Hinweiszeichen auf den Tasten:** größer, dicker und dunkler, weiter weg von der abgerundeten Ecke. Ihre Größe lässt sich einstellen (70–160 %).
- **Ö, Ä, Ü belegbar:** Unter „Tasten anpassen“ wird die eigene Tastatur angezeigt, so bekommen auch die Umlaute eigene Hinweis- und Halte-Zeichen.

### Übersetzer

- **Bessere Grammatik offline:** Getippter Text wird vor der Übersetzung auf dem Handy aufbereitet (Satzanfänge, deutsche Substantive, Satzzeichen).
- **Bessere Übersetzung mit KI:** Ist ein KI-Dienst eingerichtet (Schreibwerkzeuge), übersetzt er den Text noch einmal mit natürlicher Grammatik, für alle Sprachen. Abschaltbar.

### Zwischenablage

- **Nichts wird mehr automatisch gelöscht:** Einträge bleiben, bis du sie selbst löschst. Im Original wurden nur die neuesten 50 behalten.

### Version und Updates

- **Build-Nummer:** Unter Einstellungen › Version steht die Build-Nummer (z. B. 1.6.3.16), Build-Datum und Commit.
- **Updates nur aus diesem Repository:** Der eingebaute Updater sucht nicht mehr im Original-Projekt.
- **Eigener Signaturschlüssel:** Builds werden mit dem Schlüssel dieses Forks signiert, so lassen sich neue Versionen als Update installieren.
- **Automatische Releases:** Jeder Build auf main erscheint als Release mit APK und Änderungsliste.

Alle neuen Einstellungstexte sind in alle 20 Sprachen der App übersetzt.

## Disclaimer
Dieses Projekt ist ein Fork von [ios-keyboard-android](https://github.com/qxmcu/ios-keyboard-android), ursprünglich entwickelt von [@qxmcu](https://github.com/qxmcu) (Originalautor).
This is an independent, unofficial fan project. It is **not affiliated with, endorsed or sponsored by Apple Inc.** Apple, iOS, iPhone, Siri, Apple Intelligence and Liquid Glass are trademarks of Apple Inc., used here only to describe the look the keyboard is styled after. All code, icons and the round Writing Tools glyph are original work, not Apple assets. Full text, including how rights holders can reach us: [DISCLAIMER.md](DISCLAIMER.md).

Apache 2.0 — see [LICENSE](LICENSE).

Copyright (c) 2026 [qxmcu](https://github.com/qxmcu)
Copyright (c) 2026 [sevens7ch-tech](https://github.com/sevens7ch-tech)
