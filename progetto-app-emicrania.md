# Progetto: diario dell'emicrania Android

## 1. Obiettivo

Realizzare un'app Android personale che registri gli episodi di emicrania sul telefono e ne invii una copia a un server eseguito su un PC nella rete domestica.

Vincoli:

- nessun abbonamento, costo di attivazione o servizio a pagamento;
- nessun account o login;
- nessuna pubblicazione su store: l'APK viene installato manualmente;
- nessun Android Studio: sviluppo e compilazione da riga di comando, usando un editor a scelta;
- dati mantenuti sul telefono e, dopo la sincronizzazione, anche sul PC.

Gli strumenti proposti sono gratuiti. Servono un PC, un telefono Android e una rete domestica già disponibili; eventuali costi di dispositivi, rete ed energia non sono inclusi. È necessaria una connessione a Internet per scaricare strumenti e dipendenze; l'app e la sincronizzazione non richiedono Internet.

> Il diario non formula diagnosi né fornisce consigli medici.

## 2. Funzionalità

### Inserimento e modifica

Ogni episodio contiene:

| Campo | Valori e comportamento |
|---|---|
| Data e ora | Obbligatorie, inizialmente impostate al momento corrente, modificabili. |
| Aura | Obbligatorio: con aura / senza aura. |
| Farmaco | Scelto da una lista predefinita oppure «Nessuno». |
| Effetto | Sì / no / non ancora valutato. Se il farmaco è «Nessuno», indicare «Non applicabile». |

La data è necessaria oltre all'ora, per distinguere gli episodi avvenuti in giorni diversi. Memorizzare l'istante in UTC e visualizzarlo nel fuso orario corrente del telefono.

La lista dei farmaci è configurabile nelle impostazioni dell'app; inizialmente contiene solo «Nessuno» e l'utente può aggiungere i propri nomi. Non viene suggerita una terapia. Conservare un identificativo stabile e il nome visualizzato al momento della registrazione, così che un eventuale cambio della lista non alteri lo storico.

L'utente può modificare un episodio, in particolare per aggiornare l'effetto quando diventa noto. La prima versione non prevede la cancellazione: evitandola non servono regole di propagazione delle eliminazioni.

### Storico e stato

- Mostrare gli episodi dal più recente, anche senza rete.
- Consentire l'apertura e la modifica di un episodio.
- Mostrare quanti episodi hanno modifiche ancora da inviare e segnalare l'ultimo errore di sincronizzazione senza cancellare i dati.
- Offrire un pulsante «Sincronizza ora», oltre ai tentativi automatici.

## 3. Architettura proposta

```text
Telefono Android                                  PC domestico
┌────────────────────────────┐                    ┌────────────────────────────┐
│ Schermate e logica Kotlin  │                    │ Docker Compose sul PC      │
│ Database locale Room/SQLite│  HTTPS sulla LAN   │ Server API + SQLite       │
│ WorkManager: tentativi     │ ─────────────────> │ Volume persistente        │
└────────────────────────────┘                    └────────────────────────────┘
```

| Componente | Scelta | Motivo |
|---|---|---|
| App | Kotlin e Android SDK, interfaccia Android nativa | APK installabile senza store. |
| Dati sul telefono | SQLite tramite Room | Persistenza locale e accesso offline. |
| Lavoro in background | WorkManager | Tentativi differiti e ripetuti compatibili con le limitazioni Android. |
| Server sul PC | Server HTTPS e database SQLite in un container Docker gestito con Docker Compose | Ambiente isolato e avviabile localmente, senza database separato. |
| Comunicazione | HTTPS nella rete locale, certificato verificato e chiave condivisa | Protezione dei dati e accesso senza account o login. |

L'app funziona indipendentemente dal server. Il server riceve copie degli episodi, non comandi terapeutici, e non rende necessario alcun servizio cloud.

## 4. Dati e sincronizzazione

### Modello locale

Per ogni episodio salvare in un'unica transazione:

- `id`: UUID generato sul telefono e immutabile;
- `occurred_at`: data e ora dell'episodio, in UTC;
- `aura`: booleano;
- `medication_id` e `medication_name`: identificativo stabile e nome registrato, oppure l'opzione «Nessuno»;
- `effect`: `yes`, `no`, `pending` o `not_applicable`, coerente con il farmaco;
- `revision`: intero positivo, inizialmente 1, incrementato a ogni modifica;
- `synced_revision`: ultima revisione confermata dal PC, inizialmente 0.

Un episodio è da sincronizzare quando `revision > synced_revision`. Definire vincoli di validazione sia nell'app sia sul server. Questa progettazione assume **un solo telefono che scrive i dati**: non prevede modifiche dal PC o conflitti tra più dispositivi.

### Invio affidabile

1. Dopo un salvataggio, accodare un lavoro di sincronizzazione unico; prevedere anche un controllo periodico e il pulsante manuale.
2. Tentare solo con una connessione Wi-Fi attiva e dopo la configurazione dell'indirizzo del PC. Usare i vincoli di rete di WorkManager e verificare esplicitamente il trasporto Wi-Fi: «rete non a consumo» da sola non significa necessariamente Wi-Fi.
3. Prendere un'istantanea degli episodi da inviare, ognuno con il suo `id` e `revision`, e inviarli in un lotto limitato. Continuare con altri lotti se necessario.
4. Il server valida i dati e salva il lotto in una transazione. Per ogni `id`, inserisce l'episodio nuovo o sostituisce una revisione precedente con una più recente; una revisione identica deve poter essere reinviata senza creare duplicati. Una revisione inferiore non deve sovrascrivere quella già presente.
5. **Solo dopo il commit**, il server risponde con gli identificativi e le revisioni effettivamente riconosciuti. L'app aggiorna `synced_revision` solo per tali coppie e mai oltre la revisione inviata. Se nel frattempo l'utente ha modificato un episodio, la nuova revisione rimane da inviare.
6. In caso di timeout, PC spento, errore di certificato, chiave errata o risposta non valida, mantenere i dati in attesa, registrare uno stato di errore comprensibile e riprovare con backoff. Non considerare riuscita una richiesta priva di conferma valida.

L'invio è idempotente: se il server salva i dati ma la risposta si perde, il telefono può inviare di nuovo lo stesso lotto senza duplicarlo. Il pulsante manuale rispetta anch'esso la verifica Wi-Fi e mostra l'esito.

**Limite Android:** WorkManager non garantisce l'esecuzione immediata al rientro a casa. Il sistema può rimandare i lavori per batteria, restrizioni o riavvio; dopo l'arresto forzato dell'app può essere necessario riaprirla. La sincronizzazione avverrà al successivo tentativo consentito, con PC e rete raggiungibili.

Non è necessario leggere l'SSID o richiedere la posizione: l'app tenta di raggiungere solo l'indirizzo domestico configurato. La presenza di Wi-Fi non dimostra però che la rete sia quella di casa; la verifica crittografica del server è quindi obbligatoria anche su altre reti Wi-Fi.

### Contratto API

- `POST /api/v1/sync`: riceve un oggetto JSON con `records`, una lista limitata di episodi completi con identificativo e revisione.
- In caso di successo risponde con `accepted`, lista di coppie `{ "id": "...", "revision": 1 }` riconosciute dal server.
- Se un lotto è malformato, rifiutarlo senza confermare dati non salvati; ritornare un errore HTTP esplicito. Autenticazione errata: `401` o `403`.
- Se una revisione ricevuta è precedente a quella sul server, non sovrascrivere: restituire un errore di conflitto esplicito, senza falsa conferma. Una stessa revisione con contenuto diverso è anch'essa un conflitto.
- Non esporre endpoint per consultare i dati in rete nella prima versione: lo storico è consultabile sul telefono e il database sul PC resta un archivio locale.

## 5. Sicurezza e privacy

I dati sull'emicrania sono dati sanitari. La rete domestica non è necessariamente affidabile.

- Il server ascolta sulla rete locale, su una porta dedicata, senza inoltro porte sul router e senza esposizione a Internet. Limitare l'accesso anche con il firewall del PC.
- Il container deve pubblicare solo la porta HTTPS necessaria verso il PC. Il server nel container ascolta sull'interfaccia del container; Docker inoltra la porta, mentre il firewall del PC limita le connessioni alla rete domestica. Non configurare port forwarding sul router.
- Usare HTTPS con una piccola CA locale dedicata: il certificato del server è firmato da tale CA e contiene l'indirizzo configurato dal telefono nel `subjectAltName`. L'app riconosce **solo** la CA prevista per questo server e verifica normalmente anche nome/indirizzo e validità del certificato. Non disabilitare la verifica TLS.
- Generare una chiave casuale lunga per autorizzare il telefono; configurarla sul server e inserirla nell'app una sola volta tramite impostazioni locali. Inviarla solo tramite HTTPS, per esempio come bearer token. Non è un account né richiede login a ogni utilizzo. Non includere la chiave nel codice sorgente, nell'APK o nei log.
- Conservare la chiave dell'app cifrata con una chiave protetta da Android Keystore. Proteggere chiave del server, chiave privata TLS e database con i permessi del sistema operativo; non esportare la chiave privata della CA o del server sul telefono.
- Non registrare nei log contenuti sanitari, token o corpi completi delle richieste. Limitare i messaggi di errore a informazioni operative.
- Attivare blocco schermo e cifratura del dispositivo e del disco del PC, se disponibili. Room/SQLite da soli non cifrano il database dell'app. Le copie e i backup non sono automaticamente cifrati.
- L'app disabilita il backup Android e l'esportazione da dispositivo a dispositivo per non copiare automaticamente dati sanitari o credenziali; il database locale non viene ripristinato dal backup di sistema.

La CA pubblica può essere incorporata nell'app o fornita con un passaggio di configurazione verificato; le chiavi private restano sul PC. Cambiando CA, indirizzo o certificato sarà necessario aggiornare la configurazione e, se la CA è incorporata, ricompilare l'app. Il certificato del server deve essere rinnovato prima della scadenza.

Queste misure riducono i rischi ma non proteggono da un telefono o PC compromesso, né da chi abbia accesso ai dispositivi già sbloccati.

## 6. Preparazione dell'ambiente senza Android Studio

1. Installare un JDK compatibile con le versioni scelte di Gradle e Android Gradle Plugin, un editor a scelta, Docker Engine con il plugin Docker Compose (oppure Docker Desktop) e Git sul PC. Python serve solo nell'immagine del server, non va installato sul PC per avviarlo.
2. Scaricare gli **Android SDK Command-Line Tools** ufficiali e configurare `ANDROID_HOME` e `PATH`.
3. Con `sdkmanager`, installare platform tools, una piattaforma Android e i build tools compatibili con il progetto; accettare le licenze richieste. L'installazione richiede Internet.
4. Creare il progetto Kotlin con un Gradle Wrapper e fissare versioni compatibili di Gradle, plugin Android, Kotlin, Room e WorkManager nei file del progetto. Il wrapper richiede una distribuzione Gradle iniziale per essere generato; successivamente si usa `./gradlew` oppure `gradlew.bat`.
5. Definire `minSdk` in base alla versione Android effettivamente presente sul telefono. Usare `compileSdk` e librerie supportati e compatibili fra loro.
6. Creare il progetto server con un `Dockerfile` e un file `compose.yaml`. L'immagine contiene Python e le dipendenze del server; sul PC serve solo Docker. Salvare il database SQLite in un volume persistente montato fuori dal filesystem effimero del container.

Riferimenti ufficiali:

- [Android SDK Command-Line Tools e sdkmanager](https://developer.android.com/tools/sdkmanager)
- [Compilazione dalla riga di comando](https://developer.android.com/build/building-cmdline)
- [Installazione APK con adb](https://developer.android.com/tools/adb)
- [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager)
- [Configurazione della sicurezza di rete Android](https://developer.android.com/privacy-and-security/security-config)

## 7. Configurazione e utilizzo

1. Assegnare al PC un indirizzo IP locale stabile, preferibilmente con una prenotazione DHCP sul router; generare CA e certificato del server con tale indirizzo nel SAN.
2. Generare la chiave condivisa e configurare il server con percorso dei certificati, database, porta e chiave. Fornire certificati e segreti al container tramite file/secret montati in sola lettura o variabili d'ambiente protette; non inserirli nell'immagine, nel repository o nel file Compose versionato. Configurare nell'app l'indirizzo HTTPS del PC, la CA fidata e la stessa chiave.
3. Dalla cartella del server, avviare lo stack con `docker compose up -d --build` e controllare lo stato con `docker compose ps` e i log essenziali con `docker compose logs`. Configurare il Compose per riavviare il servizio dopo un riavvio del PC, se desiderato. Il volume del database deve essere persistente; arrestare con `docker compose down` senza rimuovere i volumi. Deve restare acceso e raggiungibile per ricevere i dati.
4. Compilare l'APK. Per una prova usare `./gradlew assembleDebug` su macOS/Linux oppure `gradlew.bat assembleDebug` su Windows: il risultato è normalmente in `app/build/outputs/apk/debug/`.
5. Installare manualmente l'APK tramite USB con `adb install percorso/app-debug.apk`, dopo aver abilitato il debug USB, oppure trasferirlo al telefono e autorizzare l'installazione da quella specifica fonte. Rimuovere tale autorizzazione dopo l'installazione se non serve più.
6. Registrare un episodio offline; poi collegare il telefono al Wi-Fi, avviare il container e usare «Sincronizza ora» per verificare l'invio. I successivi tentativi automatici sono soggetti ai tempi di Android.

L'APK di debug è utile per prove personali, non per una distribuzione sicura: per un uso continuativo è preferibile un APK release firmato con una chiave privata conservata e protetta dall'utente. Conservare la chiave di firma e la relativa configurazione **fuori dal repository**: gli aggiornamenti devono essere firmati con la stessa chiave. Senza di essa può essere necessario disinstallare l'app, perdendo i dati locali se non sono stati salvati altrove. Anche la chiave di firma debug può variare cambiando PC o ambiente.

## 8. Backup e ripristino

- Il database sul PC costituisce una seconda copia, non sostituisce un backup. Fare periodicamente una copia cifrata del database e delle configurazioni necessarie, conservandola in un luogo sicuro.
- Copiare SQLite dal volume Docker con una procedura coerente, ad esempio tramite l'API di backup SQLite oppure a container fermo; non copiare semplicemente il solo file principale mentre il database è in uso.
- Conservare separatamente e in sicurezza anche i segreti e la chiave di firma; non includerli in un backup non cifrato.
- La sincronizzazione prevista è **a senso unico**, dal telefono al PC. Il ripristino sul telefono non è incluso nella prima versione: se il telefono viene perso, i dati sincronizzati restano nel database del PC ma non vengono automaticamente reimportati nell'app.
- Disinstallazione dell'app o reset del telefono possono eliminare i dati non sincronizzati. Verificare regolarmente lo stato di invio e provare il ripristino dei backup sul PC.

## 9. Piano di realizzazione

1. Definire lista farmaci, versione minima Android, sistema operativo del PC e porta/indirizzo locali.
2. Predisporre progetto Android, strumenti CLI e progetto server containerizzato con Docker Compose.
3. Implementare database locale, validazione, inserimento, modifica e storico.
4. Implementare server HTTPS, autenticazione con chiave e database SQLite persistente in un volume Docker.
5. Implementare API, revisioni, conferme e lavoro di sincronizzazione.
6. Configurare firma, installazione manuale, avvio Docker del server e backup del volume.
7. Eseguire i test di accettazione e documentare i comandi effettivi e le versioni usate nel progetto.

## 10. Criteri di accettazione

- Creare episodi con e senza aura, con ogni stato dell'effetto e con «Nessuno»; impedire combinazioni incoerenti.
- Riavviare l'app senza rete e ritrovare episodi e modifiche nello storico.
- Con il PC spento, salvare più episodi: rimangono in attesa e l'app segnala l'errore senza perdere dati.
- Riaccendere il PC e sincronizzare: verificare sul server campi, identificativi e revisioni, e che la coda si svuoti.
- Riavviare il container: il server torna disponibile e i dati restano presenti nel volume Docker persistente.
- Interrompere la rete dopo il commit del server ma prima della risposta: al nuovo tentativo non si creano duplicati.
- Modificare un episodio durante l'invio: la modifica successiva rimane in attesa e arriva al server.
- Reinviare revisioni vecchie o con lo stesso numero ma contenuto diverso: il server non sovrascrive i dati e segnala il conflitto.
- Certificato non valido, indirizzo non corrispondente e chiave errata: nessun dato è accettato, nessuna revisione è confermata, l'errore è visibile.
- Verificare che non partano invii su rete cellulare e che, su un Wi-Fi diverso, un server non riconosciuto non riceva dati sanitari o chiavi.
- Verificare installazione manuale, aggiornamento con la stessa firma e ripristino di un backup del database sul PC.
