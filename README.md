<img src="docs/icona.png" width="96" alt="Icona di MLFoto">

# MLFoto

Gestore di foto e video per Android (da Android 12), con il tema delle MLapps.

- Galleria con timeline per data
- Raccolte come in Google Foto: cestino, mappa, server, doppioni, cartelle del dispositivo, video, screenshot e album personali (non spostano i file)
- Scelta delle cartelle (Home, backup, server) come in un file manager, con le spunte
- Ricerca per luogo, data e nome
- Editor: ritaglio, rotazione, specchio, luminosità, contrasto, colore, filtri, disegno e ridimensionamento (salva una copia in `DCIM/MLFoto`)
- Gesti come in Google Foto: zoom fluido della griglia (comoda, giorno, mese), tieni premuto e trascina per selezionare, maniglia per scorrere veloce, la foto si apre dalla miniatura e si chiude trascinandola o pizzicando, scorri su per le informazioni
- Mappa delle foto (OpenStreetMap)
- Doppioni e foto simili
- Foto a 360° e foto in movimento
- Presentazione a schermo intero
- Album automatici: salvi una ricerca e si riempie da solo
- Rinomina, sposta, copia, imposta come sfondo
- Copia del testo letto nella foto (serve il server)
- Server: si sfoglia il backup (FTP) a elenco o griglia, con anteprime e il segno delle foto sincronizzate con il telefono
- Apre foto e video da fotocamera e altre app (galleria predefinita)
- Cestino di Android
- Backup automatico di foto, video e album scelti sul server (PC o telefono con [MLFileManager](https://github.com/marco90-cyber/MLFileManager)), anche fuori casa con Tailscale; non sovrascrive nulla; cancella sul server solo se attivi "Cancella anche sul server" ed elimini per sempre da MLFoto

L'APK si scarica dalle Release.

## Firma

Nei Secrets del repository servono `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` e `KEY_PASSWORD`.
Senza, l'APK è firmato con una chiave di debug che cambia a ogni build.

## Grafica

Stile Google Foto: barra in basso flottante, stato del backup in alto, luogo sotto le date, foto aperta con dettagli dello scatto, Cerca con luoghi e categorie.

- Pile di foto simili, ricordi in alto nella galleria, anni e mesi sulla maniglia di scorrimento
- Coda dei caricamenti del backup con "Riprova"
- Ricerca del testo scritto nelle foto e di cose e scene (cane, mare, auto…): l'analisi la fa il server MLFileManager, senza server si cerca per luogo, data e nome
