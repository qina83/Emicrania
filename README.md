# Emicrania Diary

App Android personale per registrare episodi di emicrania e consultarne lo
storico. Funziona esclusivamente in locale: non si connette a server esterni e
non sincronizza i dati.

Gli episodi sono salvati sul dispositivo con Room e SQLCipher; la lista dei farmaci
e la bozza dell'episodio nelle preferenze cifrate. Non sono presenti server, servizi in background o
permessi di rete.
Il diario permette di annotare data e ora, aura, intensità, sintomi associati,
farmaci ed effetto. Non fornisce suggerimenti terapeutici.

## Protezione dei dati

- Database cifrato con SQLCipher e chiave casuale, conservata nelle preferenze
  cifrate protette da Android Keystore.
- Accesso dopo la splash con biometria forte compatibile o codice del telefono
  (PIN, sequenza o password). Su Android 8, 9 e 10 si usa il codice del telefono.
  Occorre configurare un blocco schermo sicuro.
- Il diario si blocca quando passa in background e richiede nuovamente
  l'autenticazione al rientro. L'autenticazione protegge l'accesso all'interfaccia;
  la chiave Keystore non richiede una nuova autenticazione a ogni operazione.
- Screenshot, registrazione dello schermo e anteprima nei recenti sono protetti
  tramite `FLAG_SECURE`.
- Nessun permesso di rete. Backup Android e trasferimento dati tra dispositivi
  esclusi esplicitamente.
- I precedenti archivi non cifrati vengono convertiti senza perdere gli episodi;
  i farmaci vengono migrati prima di rimuovere le vecchie preferenze.
  Non si garantisce la cancellazione forense dei precedenti dati dalla memoria flash.

La protezione non è assoluta su telefoni con root o sistema compromesso.
Tastiere e servizi di accessibilità autorizzati dall'utente possono accedere ai
contenuti durante l'uso. La disinstallazione dell'app, la cancellazione dei suoi
dati o la perdita delle chiavi rende l'archivio irrecuperabile: non esistono copie
remote. In caso di chiave mancante o errata, l'app non ricrea né svuota l'archivio.

## Compilazione e installazione

Requisiti: JDK 17, Android SDK Platform 35 e Build Tools. Android Studio non è
necessario.

Per uso quotidiano usare la build **release**, non quella di debug.

La firma release viene letta da
`~/.config/emicrania/release-signing.properties`, oppure dal percorso indicato
in `EMICRANIA_SIGNING_PROPERTIES`. Formato (valori di esempio, non credenziali reali):

```properties
storeFile=/percorso/privato/release.p12
storePassword=PASSWORD_DEL_KEYSTORE
keyAlias=emicrania-diary
keyPassword=PASSWORD_DELLA_CHIAVE
```

Non inserire questi file nel repository. Su questa macchina la chiave generata
si trova in `~/.config/emicrania/release.p12`: conservare una copia sicura e
separata della chiave e delle credenziali per poter firmare gli aggiornamenti.
La chiave di firma non permette di decifrare i dati del diario.

```sh
ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

La release è firmata e non debuggabile. Senza configurazione di firma Gradle
produce solo un APK release non firmato, non installabile direttamente.
La prima installazione con la nuova firma richiede la disinstallazione della
precedente build debug: **questa operazione elimina tutti i dati precedenti**.
Gli aggiornamenti successivi devono usare la stessa chiave release.

Solo per sviluppo:

```sh
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```
