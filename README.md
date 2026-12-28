# MEMO_EVOLUTION

App Android per **appuntamenti, date e memo**, evoluzione di MyAnnualPlan.

- **Agenda**: i prossimi 2 mesi giorno per giorno, con i memo in ritardo in cima e la ricerca.
- **Mese**: calendario con un pallino per tipo (appuntamento, data, memo); tocchi un giorno e vedi cosa c'è.
- **Anno**: i 12 mesi con quanti impegni ha ognuno; tocchi un mese e si apre nel calendario.
- **Memo**: la lista to-do di MyAnnualPlan (settimana, mese, anno; Lavoro e Personale; categorie).
- **Appuntamenti** con inizio e fine, luogo, persona, note, ripetizione (ogni giorno, settimana, mese, anno).
- **Date** (scadenze, rinnovi, compleanni) che si ripetono ogni anno.
- **Promemoria** come notifiche vere anche ad app chiusa, rimessi da soli dopo un riavvio.
- **Database online** (Firebase): con l'accesso Google i dati si salvano online e si sincronizzano su ogni telefono dove accedi; una copia resta sul telefono e l'app funziona anche senza rete.
- **Backup**: esporta e importa un file; importa anche i backup di MyAnnualPlan.

## Installare l'APK

1. Apri https://github.com/utcutsrl01/memo-evolution/releases/latest dal telefono (con l'accesso a GitHub fatto).
2. Scarica `MEMO_EVOLUTION-x.y.z.apk` e aprilo. La prima volta Android chiede di consentire l'installazione da quella app (Chrome o File): consentila.
3. Apri l'app e consenti le notifiche quando le chiede.

## Aggiornare

Ogni nuova versione si installa **sopra** quella vecchia e i dati restano, perché ogni APK è firmato con la stessa chiave (`keystore/`).
Nell'app, **Cerca aggiornamenti** (in fondo alla pagina) apre la pagina dell'ultima release.

## Pubblicare una nuova release

1. Fai le modifiche e caricale su `main`. Ogni caricamento costruisce un APK di prova (scheda **Actions**, sezione Artifacts).
2. Crea un tag con il numero di versione, ad esempio `v1.1.0` e pubblica la release: su GitHub **Releases > Draft a new release > Choose a tag**, scrivi `v1.1.0`, poi **Publish release**.
3. In pochi minuti il workflow `Build APK` costruisce l'APK firmato e lo allega alla release. Il numero di versione Android si calcola dal tag (v1.1.0 → 10100), quindi ogni tag deve essere più alto del precedente.

## La chiave di firma

`keystore/release.jks` e `keystore/keystore.properties` firmano tutte le release. **Non cancellarli e non cambiarli**: senza la stessa chiave, Android non installa gli aggiornamenti sopra la versione vecchia (andrebbe disinstallata, perdendo i dati non salvati in backup).
Sono nel repository per comodità, che è privato. Per una protezione maggiore puoi spostarli nei *Secrets* del repository (`SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`): il workflow li usa al posto dei file quando ci sono.

## Dove sono i dati

Senza accesso: solo sul telefono. Con **Accedi con Google**: in Firestore, progetto Firebase `memo-evolution`, in `users/{il tuo id}/items`, uno per elemento. Le regole del database permettono a ogni account di leggere e scrivere solo i propri dati. Al primo accesso gli elementi già sul telefono vengono caricati online.

Il database si attiva solo se `app/google-services.json` (scaricato dalla console Firebase) è nel repository: senza, l'app si costruisce comunque e salva solo sul telefono.

## Struttura

- `app/src/main/assets/index.html`: tutta l'interfaccia.
- `MainActivity.kt`: apre l'interfaccia e collega notifiche, calendario, file e aggiornamenti.
- `Cloud.kt`: accesso e sincronizzazione con Firestore.
- `Reminders.kt`, `ReminderReceiver.kt`, `BootReceiver.kt`: promemoria con AlarmManager.
- `.github/workflows/release.yml`: costruzione e pubblicazione dell'APK.
