# MLFoto

Gestore di foto e video per Android (da Android 12), con il tema delle MLapps.

- Galleria con timeline per data
- Cartelle e album personali (non spostano i file)
- Ricerca per luogo, data e nome
- Editor: ritaglio, rotazione, specchio, luminosità, contrasto, colore, filtri, disegno e ridimensionamento (salva una copia in `DCIM/MLFoto`)
- Gesti come in Google Foto: zoom fluido della griglia (comoda, giorno, mese), tieni premuto e trascina per selezionare, maniglia per scorrere veloce, la foto si apre dalla miniatura e si chiude trascinandola o pizzicando, scorri su per le informazioni
- Mappa delle foto (OpenStreetMap)
- Doppioni e foto simili
- Foto a 360° e foto in movimento
- Server: con IP e password si sfoglia il backup (FTP) e si vede quali foto sono già copiate
- Apre foto e video da fotocamera e altre app (galleria predefinita)
- Cestino di Android
- Backup automatico di foto, video e album scelti sul server (PC o telefono con [MLFileManager](https://github.com/marco90-cyber/MLFileManager)), anche fuori casa con Tailscale; non cancella e non sovrascrive nulla

L'APK si scarica dalle Release.

## Firma

Nei Secrets del repository servono `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` e `KEY_PASSWORD`.
Senza, l'APK è firmato con una chiave di debug che cambia a ogni build.
