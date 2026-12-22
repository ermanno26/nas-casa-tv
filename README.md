# NAS Casa - app per Xiaomi TV (Android / Google TV)

Sfoglia le cartelle del NAS dalla TV e guarda foto e video in qualita' originale.
Niente server da installare: legge direttamente il NAS in rete locale (DLNA/UPnP, lo stesso
meccanismo del "Browser multimediale" di AirScreen).

- Cartelle in griglia con miniature, ordinamento per nome / data / ordine del NAS
- Foto a schermo intero, presentazione automatica, rotazione EXIF corretta
- Video e audio con ExoPlayer (decodifica hardware, 4K/HEVC dove la TV lo supporta), riprende da dove eri
- Nessuna pubblicita', nessun account

## 1. Cosa serve (una volta sola)

1. Un account su https://github.com (gratis).
2. Git per Windows. In PowerShell:
   `winget install --id Git.Git -e`
   Poi chiudi e riapri PowerShell.
3. Dire a Git chi sei (solo la prima volta):
   `git config --global user.name "Il Tuo Nome"`
   `git config --global user.email "tua@email.it"`

## 2. Compilare l'app (la fa GitHub, gratis)

1. Su github.com: **New repository** > nome `nas-casa-tv` > **Private** > Create repository
   (senza aggiungere README o altri file).
2. Estrai questo zip in `C:\nas-casa-tv` (deve contenere `app`, `.github`, `build.gradle`...).
3. In PowerShell:

```
cd C:\nas-casa-tv
git init
git add .
git commit -m "NAS Casa TV"
git branch -M main
git remote add origin https://github.com/TUO_UTENTE_GITHUB/nas-casa-tv.git
git push -u origin main
```

   (la prima volta si apre il browser per accedere a GitHub: accetta)
4. Sul repository apri la scheda **Actions**: parte da solo "Build APK" (5-8 minuti).
   Quando diventa verde, aprilo e in fondo, sotto **Artifacts**, scarica **nas-casa-apk**
   (e' uno zip: non serve estrarlo).

## 3. Installarla sulla TV

1. TV accesa, stessa rete, debug USB attivo (come per gli altri script).
2. Copia `nas_install.py` in `C:\platform-tools`.
3. In PowerShell:

```
cd C:\platform-tools
py nas_install.py 192.168.1.19
```

   Senza altri argomenti usa lo zip piu' recente in Downloads. Oppure indica il file:
   `py nas_install.py 192.168.1.19 "C:\Users\TUO_NOME\Downloads\nas-casa-apk.zip"`
4. Se la TV mostra un avviso di Google Play Protect, consenti l'installazione.
5. Sulla home leggera: **Aggiungi app** > **NAS Casa**.

## 4. Primo avvio e uso

- Si collega da sola al NAS (se ne trova uno solo apre subito le cartelle). Se non lo trova:
  **Inserisci IP** > `192.168.1.28`. L'app ricorda il NAS: dalla volta dopo si apre diretta.
- Nelle cartelle: frecce per muoversi, **OK** apre, **Indietro** risale.
  In alto: **Ordine**, **Aggiorna**, **Altro NAS** (si arriva con la freccia su).
- Foto: **destra/sinistra** = successiva/precedente, **OK** = avvia/ferma la presentazione,
  **su/giu** = nome del file.
- Video (barra nascosta): **sinistra** -10 s, **destra** +30 s, **OK** pausa/play,
  **su/giu** mostra la barra con la timeline.

## 5. Aggiornare l'app in futuro

Modifica i file, poi:

```
cd C:\nas-casa-tv
git add .
git commit -m "modifica"
git push
```

GitHub ricompila; riscarichi lo zip e rilanci `nas_install.py`: si installa sopra la versione
precedente (la chiave di firma e' nel progetto), senza perdere le impostazioni.

## 6. Se qualcosa non va

| Problema | Cosa fare |
|---|---|
| La build su GitHub diventa rossa | Apri l'esecuzione, clicca il passo rosso e copia le ultime righe del log |
| "Nessun NAS trovato" | Inserisci IP `192.168.1.28`. Controlla che nel NAS sia attivo il server multimediale / DLNA |
| Una foto non si apre e c'e' scritto HEIC | La TV non decodifica HEIC. Sull'iPhone: Impostazioni > Fotocamera > Formati > **Piu' compatibile** (nuove foto in JPEG). Le vecchie vanno convertite |
| Foto lente a comparire | La prima volta scarica dal NAS; poi resta in cache sulla TV |
| Un video non parte | Compare il codice dell'errore a schermo: mandamelo |
| Voglio cambiare NAS | In alto, **Altro NAS** |

## 7. Per sviluppatori

- Codice: `app/src/main/java/it/nascasa/tv` (Java, nessuna libreria oltre a Media3 per i video).
- Il client DLNA (`dlna/`) e' Java puro e si prova senza Android:
  `sh tests/run_tests.sh` (usa un finto NAS in `tests/mock_dlna.py`).
- AirPlay NON e' incluso in questa app: per ora si continua a usare AirScreen.

## 8. App "Pulizia TV" (seconda app, stesso progetto)

Piccola app con pochi pulsanti: **Pulizia completa**, **Libera RAM** (chiude le app rimaste aperte),
**Svuota cache**, **Chiudi app a scelta** (elenco delle app aperte, dalla piu' pesante).

- Si compila con la stessa build di GitHub: in **Actions** compare anche l'artifact **pulizia-apk**.
- Installazione: `py pulizia_install.py 192.168.1.30` (stessa cartella di `nas_install.py`).
- Come funziona: si collega al debug di rete della TV stessa (127.0.0.1:5555) ed esegue i comandi
  `am force-stop`, `am kill-all`, `pm trim-caches`. La prima volta la TV chiede
  "Consentire il debug USB?": spunta **Consenti sempre** e premi OK.
- Non chiude mai: la home, la tastiera, il sistema e se stessa. Nella pulizia automatica non tocca le app di sistema.

## 9. Home con sfondi dal NAS ("Home" di tv-detox + foto)

Versione della home leggera (tv-detox, licenza MIT: vedi `home/LICENSE-tv-detox-MIT`) con una funzione in piu':
lo sfondo puo' essere una foto presa da una cartella del NAS.

- Compilazione: artifact **home-apk** nella stessa build di GitHub.
- Installazione: `py home_install.py 192.168.1.30` (la home di prima resta installata; `--old` per tornarci).
  Alla prima apertura ricrea la fila di app di prima (cerca per nome: YouTube, Netflix, Prime Video, Infinity,
  RaiPlay, Stremio, Browser, AirPlay/AirScreen, NAS Casa, Pulizia TV).
- Uso: tile **Impostazioni** > **Sfondo** > **Foto dal NAS**: scegli la cartella (si naviga come in NAS Casa),
  poi **Quando cambiare**: foto fissa / a ogni apertura della home / ogni 5, 15, 30 minuti, 1 o 3 ore.
- Le foto vanno caricate in quella cartella dal telefono con l'app del NAS. Vengono ritagliate in 16:9 al centro
  (meglio foto orizzontali) e leggermente scurite. In memoria resta una sola immagine.
- `--tasti`: prova opzionale per riavere i tasti EPG/Impostazioni/YouTube del telecomando (vedi `home_install.py`).

### 9b. Sfondi con PNG: WebDAV
Il server DLNA di Ugreen mostra solo i JPG. Nel menu Wallpaper c'e' "Foto dal NAS con WebDAV (anche PNG)":
sul NAS Pannello di controllo > Servizio file > WebDAV (HTTP, porta 5005), utente di sola lettura sulla cartella.

## 10. Musica TV (Apple Music sulla TV)
Modulo `music`: involucro leggero attorno a music.apple.com, con login Apple (anche in finestra di accesso),
navigazione con le frecce, tasti multimediali, musica in sottofondo, menu (Menu / Indietro dalla home):
zoom, Libreria, esci dall'account. Niente account Apple Developer: usa il sito ufficiale.
Test della navigazione: `python3 tests/music/nav_test.py music/src/main/assets/tvnav.js $PWD/tests/music/mock.html`.
Installazione: `py music_install.py 192.168.1.30 music-apk.zip`.

## 11. Browser TV (browser senza pubblicita' + telecomando da telefono)
Modulo `browser`: WebView veloce con puntatore mosso dalle frecce (OK = clic), ricerca (Google di default),
blocco dei domini pubblicitari + popup + riquadri annuncio, lettore video integrato (ExoPlayer) per i link
mp4/m3u8/..., e un mini server sulla rete di casa: il telefono apre la pagina del telecomando (touchpad, frecce,
tastiera, controlli video) scansionando il QR (Menu > Telecomando dal telefono). Nessun servizio esterno.
Test: `python3 tests/browser/remote_test.py` (server + telecomando), `tests/browser/js_test.py` e `LogicTest.java`.
Installazione: `py browser_install.py 192.168.1.30 browser-apk.zip`.


### Browser TV v2 (grafica chiara)
Tema chiaro, icone tonde con etichetta: barra in alto (Indietro, Home, Ricarica, Telefono, Altro), menu "Cosa vuoi fare?" a cerchi,
schermata QR a 3 passi, pagina iniziale con scorciatoie tonde, telecomando telefono con 4 schede (Tocca, Frecce, Scrivi, Video).
Le icone sono disegnate dal codice (Ico.java): nessuna immagine, peso minimo. Installazione identica alla v1.

### Browser TV v3
Tasto Menu rotondo fisso in alto a destra sulla TV; telecomando: tastiera e trackpad nella stessa schermata (campo "Scrivi" che specchia
il campo della TV e si svuota quando tocchi un altro punto), barra "Scorri", il puntatore spinto contro il bordo fa scorrere la pagina;
con il telefono collegato la tastiera a schermo della TV viene nascosta.

### Browser TV v4 + Musica TV (nella stessa app)
- Installando `browser-apk` compaiono DUE icone sulla TV: "Browser TV" e "Musica TV" (Apple Music, processo e cookie separati).
- Menu e QR sono ora viste sotto il puntatore (si chiudono da sole quando il telefono si collega).
- Musica TV: pagina di Apple Music a larghezza virtuale 1280 (non piu' zoom CSS: il player resta visibile), sfocature "vetro" spente,
  puntatore + telecomando da telefono (login e ricerca scritti dal telefono), tasti multimediali, musica in sottofondo.
- Il vecchio modulo `music` e' stato rimosso (music_install.py non serve piu').

### Music TV (nuova, app separata) - da AMTV 1.0.9
Modulo `musictv`: codice di https://github.com/megarohas/apple-music-android-tv (MIT, vedi `musictv/LICENSE-AMTV` e `NOTICE-AMTV`),
ricompilato come `it.music.tv.personal.v2` (non tocca la Music TV gia' installata, `it.music.tv.personal`).
Interfaccia TV vera sopra il player ufficiale music.apple.com (Widevine/DRM di Apple, nessun aggiramento).
Installazione: artifact `musictv-apk`, poi `py musictv_install.py <IP-TV> musictv-apk.zip`.
Diagnostica: `py musictv_log.py <IP-TV>` crea sul Desktop musictv_log.txt e musictv_schermo.png.
Il vecchio tentativo "Musica TV" dentro Browser TV e' stato tolto (resta solo il browser).

### Browser TV v5
- Menu dei pallini: nuovi tasti "Ricarica la pagina" e "Indietro" (4 colonne x 3 righe).
- Ripresa automatica: se un video resta fermo ~12 s riprova da solo; se resta fermo ancora, ricarica la pagina (max 3 volte, 1 ogni 40 s). Se il motore della pagina si chiude, il WebView viene ricreato e la pagina ricaricata.
