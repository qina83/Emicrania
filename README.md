# Diario emicrania

App Android personale per registrare episodi offline e sincronizzarli, solo su
Wi-Fi, con un server HTTPS eseguito localmente in Docker.

## Compilazione e installazione

Requisiti: JDK 17, Android SDK Platform 35 e Build Tools. Android Studio non è
necessario.

```sh
./gradlew assembleDebug
```

L'APK di debug viene creato in
`app/build/outputs/apk/debug/app-debug.apk`. Con ADB e debug USB abilitato:

```sh
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Server e sincronizzazione

Segui [server/README.md](server/README.md) per generare il certificato e avviare
il server Docker. Nell'app apri il menu e seleziona **Comunicazione e
sincronizzazione**, inserisci l'URL HTTPS del PC,
la chiave API e importa il certificato pubblico `ca.crt`. Non trasferire al
telefono le chiavi private.

Gli episodi vengono salvati sul dispositivo e restano disponibili offline.
La sincronizzazione automatica e quella manuale inviano dati solo quando è
disponibile il Wi-Fi; WorkManager può ritardare i tentativi. I nomi dei farmaci
si configurano nella vista **Farmaci** e non sono suggerimenti terapeutici.
Nel diario puoi registrare un episodio, consultare i tre più recenti o aprire
la scheda **Storico**, con filtri e riepiloghi; tocca un episodio per modificarlo.
La rimozione di un farmaco dalla lista non modifica gli episodi già registrati.
In modifica, **Elimina episodio** richiede conferma e cancella solo la copia
sul telefono: le copie sul server restano invariate e un invio già in corso
potrebbe ancora completarsi.
Per un nuovo episodio sono selezionati **Adesso** e **Senza aura**; con
**Adesso** viene registrata l'ora del salvataggio. Scegli un farmaco per indicare
se ha fatto effetto, non ha fatto effetto oppure è ancora da valutare.
L'intensità ha tre livelli (**1 lieve**, **2 moderata**, **3 forte**) e parte da
**1** per i nuovi episodi. **Altri sintomi associati** è un campo facoltativo
fino a 1000 caratteri. Gli episodi precedenti mantengono l'intensità non
registrata finché non viene selezionata in modifica.

Prima di sincronizzare la nuova versione dell'app, aggiorna e ricostruisci
il server Docker (`docker compose up -d --build` dalla cartella `server`).
Il server aggiornato continua ad accettare gli episodi delle versioni precedenti.

Il database locale non è cifrato da Room/SQLite. Proteggi il dispositivo e
conserva in modo sicuro il token, i certificati privati e i backup del PC.
