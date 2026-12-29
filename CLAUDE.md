# PillPronto — Aplicație Android (memorie de proiect pentru Claude Code CLI)

> Fișier citit automat la începutul fiecărei sesiuni Claude Code CLI din acest folder.
> Există și un `CLAUDE.md` la nivel de teză în folderul-părinte `Disertatie/` (context academic,
> decizii de cercetare, metrici de aderență) — Claude Code CLI îl citește și pe acela.
> Limba de lucru: **română**.

---

## 1. Context pe scurt

Aplicație-suport Android pentru administrarea medicamentelor. Este **intervenția** dintr-o
disertație al cărei scop academic este **analiza îmbunătățirii aderenței la tratament**.
De aceea prioritatea de implementare e **aderența** (logarea dozelor = sursa de date pentru studiu).
Nicio funcționalitate nu se implementează fără o nevoie justificată (sursă științifică / analiză de piață).

## 2. Stack & arhitectură

- **Kotlin + Jetpack Compose**, Material 3, Navigation-Compose.
- **Clean Architecture + MVVM**: `ui/` (Compose + ViewModels) ← `domain/` (modele, use-cases, interfețe repo) ← `data/` (Room, remindere, WorkManager, Supabase).
- **Hilt** (DI), **Coroutines + Flow**, **Room** (persistență locală, offline-first pentru GDPR).
- **AlarmManager** (alarme exacte) + **WorkManager** (întreținere periodică, sincronizare, notificări Aparținător).
- **Supabase** (Postgres + Auth + RLS) — strat opțional de conturi/partajare peste Room, vezi Faza 1.5.
- Viitor: CameraX, ML Kit (barcode+OCR), LiteRT/ONNX Runtime Mobile (viziune), ARCore.

Config: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36` (cerut de `androidx.browser`, tranzitiv
din `auth-kt`), JDK 17, Gradle KTS + version catalog (`gradle/libs.versions.toml`).
`namespace`/`applicationId` = `com.pillpronto`.

## 3. Structura de pachete (`app/src/main/java/com/pillpronto/`)

- `core/di/` — module Hilt (`DatabaseModule`, `RepositoryModule`, `SupabaseModule`).
- `core/ui/theme/` — temă + **culori status doză** (`DoseTaken` verde, `DoseDueNow` portocaliu, `DoseMissed` roșu, `DoseUnknown` gri) — reutilizabile la conturul AR (Faza 3–4).
- `core/ui/components/` — `DatePickerDialogBox`, `BackTopAppBar` (reutilizate pe mai multe ecrane).
- `core/permissions/` — `Permissions` (verificare/navigare setări alarme exacte).
- `domain/model/` — `Treatment`, `DoseLog`, `DoseStatus`, `DoseItem`, `AdherenceStats`, `AccountRole`, `AuthSessionState`, `Profile`, `PatientLink`, `LinkRole`, `LinkedTreatment`, `LinkedDoseLog`, `NomenclatureEntry`.
- `domain/gs1/` — `Gs1Parser`, `Gs1DecodedData` (parser GS1 DataMatrix, Faza 2b-i, fără dependențe Android).
- `domain/repository/` — interfețe (`TreatmentRepository`, `DoseRepository`, `AuthRepository`, `ProfileRepository`, `LinkRepository`, `LinkedPatientDataRepository`, `PatientProfileIdProvider`, `ReminderSync`, `NomenclatureRepository`, `GtinMappingRepository`).
- `domain/usecase/` — use-cases (vezi listele pe fază mai jos).
- `data/local/` — Room: `entity/`, `dao/`, `PillProntoDatabase`, `LocalPatientProfileProvider`.
- `data/mapper/` — `Mappers.kt` (entity ↔ domain).
- `data/repository/` — implementări repo (Room + Supabase).
- `data/reminder/` — `ReminderScheduler`, `ReminderReceiver`, `DoseActionReceiver`, `ReminderCoordinator`, `BootReceiver`.
- `data/sync/` — `SyncManager`, `SyncRemoteDataSource`/`SupabaseSyncDataSource` (Faza 1.5c).
- `data/notification/` — `CaregiverAlertNotifier`, `MissedDoseChecker` (Faza 1.5d).
- `data/work/` — `AdherenceMaintenanceWorker`, `SyncWorker`, `CaregiverAlertWorker`, `MaintenanceScheduler`.
- `ui/navigation/` — `PillProntoNavHost`, `Routes`.
- `ui/today/`, `ui/treatments/`, `ui/adherence/` — Faza 1.
- `ui/account/`, `ui/onboarding/` — Faza 1.5a/b.
- `ui/access/`, `ui/patients/` — Faza 1.5d/e.
- `ui/gtinmapping/` — Faza 2b-i (asociere coduri GTIN).
- `domain/vision/` — `Detection`, `YoloOutputDecoder`, `LetterboxMapper`, `NonMaxSuppression` — Faza 3a-ii (pur Kotlin, testabil).
- `ui/vision/` — `CameraPreview`, `VisionScanScreen`, `YoloSegModel`, `DetectionOverlay` — Faza 3a-i/3a-ii (feed cameră + detecție generică, doar cutii).

## 4. Convenții de cod

- Straturi stricte: `ui` depinde de `domain`; `data` implementează interfețele din `domain`. `domain` NU are dependențe Android. **Excepție documentată, intenționată**: câteva funcții Android-specifice (Credential Manager, scaner QR Play Services) stau direct în `ui/` ca funcții simple, nu trec prin Hilt/domain — cer `Context` de Activity, nu pot fi abstractizate curat fără cost real (vezi `GoogleSignInHelper.kt`, `scanInviteQrCode` în `MyPatientsScreen.kt`).
- Un use-case = o clasă cu `operator fun invoke(...)`, `@Inject constructor`.
- ViewModels `@HiltViewModel`, expun `StateFlow`; UI colectează cu `collectAsStateWithLifecycle`. Pentru evenimente „one-shot" (navigare declanșată de ViewModel, nu derivată din stare comparată în UI) — `Flow` dintr-un `Channel(CONFLATED)`, expus separat de `state`; vezi lecția din secțiunea 7 despre cursa onboarding→bounce-back.
- Reminderele sunt legate de **`doseId`** (nu de oră generică). Sursa de adevăr pentru aderență = `DoseLog` din Room (local) / `dose_logs` (remote, doar status final, vezi Faza 1.5c).
- Toate datele de sănătate rămân **on-device by default** (fără cloud pentru loguri) — cerință GDPR. Sincronizarea cu Supabase (Faza 1.5c+) e strict **opțională**, condiționată de autentificare, și trimite doar date proprii ale Pacientului cu statusuri finale de doză.
- **La orice modificare de schemă Room** (câmp nou într-o entitate etc.) **trebuie incrementat `version` din `@Database`** (`PillProntoDatabase.kt`, actual `version = 7`). `fallbackToDestructiveMigration()` gestionează diferența dintre versiuni (șterge și recreează local — acceptabil pre-release), dar Room aruncă `IllegalStateException` la pornire dacă schema s-a schimbat și versiunea a rămas aceeași.
- **La orice modificare de schemă Postgres**: fișier nou `supabase/migrations/000N_*.sql`, numerotat secvențial, **rulat manual de utilizator** în Supabase Dashboard (SQL Editor), în ordine — Claude Code CLI scrie migrarea, nu o execută.
- Teste: JUnit + `kotlinx-coroutines-test` + **Turbine** (testare `Flow`/evenimente). Domeniul e testabil pur (java.time). Fake-uri de repo/dao în `app/src/test/java/com/pillpronto/util/`.
  Instrumentate (`app/src/androidTest/`): Room DAO pe bază in-memory + un test Compose de fum
  (navigare bottom bar) via `@HiltAndroidTest`; rulează pe emulator/dispozitiv, nu din CLI fără device.
  `testInstrumentationRunner` = `com.pillpronto.HiltTestRunner` (instanțiază `HiltTestApplication`).
- **Stringuri:** toate textele afișate utilizatorului sunt în `res/values/strings.xml` (RO, fără
  calificator de limbă) — nu se hardcodează text în Compose. Erorile de validare din ViewModels
  sunt enum-uri tipizate, nu String — Composable-ul mapează la `stringResource(...)`, ca
  ViewModel-ul să rămână fără dependență de Context Android.
  `AndroidManifest.xml` are `android:localeConfig="@xml/locales_config"` (scaffolding pt. switch
  RO/EN viitor — vezi secțiunea 8a).
- **Credențiale/secrete**: niciodată în cod. `local.properties` (gitignored) → `BuildConfig`, prin
  `requiredLocalProperty(...)` în `app/build.gradle.kts` (aruncă la build dacă lipsește o cheie).

## 5. Comenzi build & test

```bash
./gradlew assembleDebug              # build APK debug
./gradlew testDebugUnitTest          # teste unitare
./gradlew connectedDebugAndroidTest  # teste instrumentate (Room DAO + smoke test Compose) — necesită device/emulator
./gradlew installDebug               # instalare pe dispozitiv/emulator conectat
./gradlew lint                       # lint
```

Wrapper-ul Gradle: dacă lipsește `gradlew`, deschide în Android Studio (îl generează) sau rulează `gradle wrapper`.

Instalare rapidă pe device conectat (fără Android Studio), din Claude Code CLI:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Diagnosticare erori pe device: `adb logcat -d | grep -i <Tag>`. **Notă**: pe telefonul de test al
utilizatorului (MIUI/HyperOS), `Log.d` nu ajunge în logcat by default — pentru logging temporar de
diagnostic pe acest device, folosește `Log.e`/`Log.w`.

## 6. Permisiuni & particularități Android

- `POST_NOTIFICATIONS` — cerută la runtime la pornire (Android 13+). Vezi `MainActivity`.
- `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` — pe Android 12+ se acordă din setări; ecranul „Azi" arată un **banner** cu buton către setări dacă nu e activă (`Permissions.openExactAlarmSettings`).
- `RECEIVE_BOOT_COMPLETED` — reprogramarea reminderelor după reboot (`BootReceiver`).
- Hilt + WorkManager: `PillProntoApp` implementează `Configuration.Provider`; inițializatorul WorkManager implicit e dezactivat în manifest.
- Credential Manager (Google Sign-In) nu cere permisiune de manifest; scanerul QR (Play Services Code Scanner) nici el nu cere `CAMERA` — gestionează propriul UI + permisiune intern.
- **De tratat în Faza 7:** battery optimization agresiv pe Xiaomi/Huawei/Samsung (poate întârzia alarmele).

---

## 7. STARE CURENTĂ — ce este IMPLEMENTAT ✅

### Faza 0 — Setup (complet)
Gradle KTS + version catalog, Compose, Hilt, Navigation, temă cu culori de status, structura de pachete.

### Faza 1 — MVP aderență (complet, inclusiv toate rafinările)
- **Introducere tratament** (manual): nume, dozaj, ore (chips), dată start/end — cu **TimePicker/DatePicker** și validare; tratamente **„la nevoie" (PRN)**, fără orar fix.
- **Editare & ștergere** tratament (tap pe card → editare; ștergere cu confirmare, **swipe-to-delete** în listă). Istoricul dozelor luate/ratate se păstrează la editare.
- **Ecran de detaliu tratament** (`TreatmentDetailScreen`) cu istoric de administrare per medicament.
- **Persistență** Room (offline-first): `treatments`, `dose_logs` (FK cascade).
- **Generarea dozelor** din orar (sare peste orele deja trecute).
- **Ecranul „Azi"**: strip de zile scopat pe **luna afișată** (derivată din `selectedDate`) + rând **lună/an** cu săgeți, eticheta lunii deschide picker-ul nativ M3 (`DatePickerDialogBox`) pentru salt direct pe orice an.
- **Remindere** ca alarme **exacte** per-doză (`AlarmManager`).
- **Notificări** cu: **tap → deschide app și navighează direct pe tab-ul „Azi"** (deep-link prin `MainActivity.onNewIntent` + `EXTRA_OPEN_TODAY`); butoane **„Confirmă" / „Omite"** (marchează doza direct, via `DoseActionReceiver`, fără a deschide app-ul).
- **WorkManager periodic (6h):** marchează dozele depășite ca `MISSED`, **extinde orizontul** de doze (fereastră rulantă), resincronizează alarmele.
- **Metrici de aderență:** `ComputeAdherenceUseCase` calculează **PDC** (zile acoperite / total) și **MPR** (doze luate / programate); ecran „Aderență" cu prag 0.80.
- **Permisiuni** runtime (notificări) + banner alarme exacte.
- **Icon launcher propriu** + `dataExtractionRules` (Android 12+, exclude `pillpronto.db` de la backup cloud).
- **Localizare:** toate stringurile în `strings.xml` (RO); `AddTreatmentError` enum tipizat; `locales_config.xml` — scaffolding pentru switch RO/EN (vezi backlog, secțiunea 8a).
- **Teste unitare:** `ComputeAdherenceUseCaseTest`, `MappersTest`, `FakeDoseRepository`.
- **Teste instrumentate:** `TreatmentDaoTest`, `DoseDaoTest` (Room in-memory, cascade delete), `NavigationSmokeTest` (Compose, navigare bottom bar).

Use-cases: `AddTreatmentUseCase`, `EditTreatmentUseCase`, `DeleteTreatmentUseCase`, `GetTreatmentUseCase`, `GenerateDosesUseCase`, `ObserveTreatmentsUseCase`, `ObserveTodayDosesUseCase`, `ObserveTreatmentHistoryUseCase`, `ObserveActiveAsNeededTreatmentsUseCase`, `LogDoseUseCase`, `LogAsNeededDoseUseCase`, `ComputeAdherenceUseCase`, `MarkOverdueDosesUseCase`, `ExtendDoseHorizonUseCase`.

### Faza 1.5 — Conturi & Roluri (complet, merge-uit pe `main` — PR #1-#8)

Toate sub-fazele (1.5a-1.5e) sunt implementate, merge-uite pe `main` și **testate live pe device
fizic** de utilizator — nu doar unitar. Toate branch-urile de feature au fost șterse (local +
`origin`); repo-ul are un singur branch, `main`. Vezi „Bug-uri semnificative" mai jos pentru
problemele reale găsite prin testarea pe device (RLS, curse de UI) care nu ar fi fost prinse de
code review singur.

**1.5a — Schema Postgres + RLS**
- `patient_profiles.id` = UUID generat client-side (`LocalPatientProfileProvider`, persistat în
  `SharedPreferences` — **un singur UUID per instalare de app**, vezi limitarea cunoscută din
  backlog, secțiunea 8a), devine `patient_profiles.id` în Supabase la onboarding, fără reconciliere.
  `TreatmentEntity`/`DoseLogEntity` au `patientProfileId: String`.
- Schema: `profiles`, `patient_profiles`, `links`, `treatments`, `dose_logs`, `audit_log` — RLS
  activat pe toate.

**1.5b — Autentificare (email/parolă + Google Sign-In)**
- SDK Supabase Kotlin (`core/di/SupabaseModule.kt`, BOM `3.5.0`, module `auth-kt`+`postgrest-kt`).
- Email/parolă: `AuthRepository`/`ProfileRepository` + use-cases (`SignUpUseCase`, `SignInUseCase`,
  `SignOutUseCase`, `ObserveAuthSessionUseCase`, `GetProfileUseCase`, `CompleteOnboardingUseCase`).
  `AuthSessionState` traduce `SessionStatus` din SDK — domeniul nu depinde de vendor.
- **Google Sign-In**: Credential Manager nativ (NU WebView/Custom Tabs OAuth) +
  `supabase.auth.signInWith(IDToken)`. `ui/account/GoogleSignInHelper.kt` (funcție Android-specifică
  în `ui/`, nu trece prin Hilt/domain) generează nonce + hash SHA-256, cere token-ul prin
  `GetGoogleIdOption`, întoarce `GoogleSignInOutcome` tipizat (`Success`/`Cancelled` tăcut/`Failed`).
  `SignInWithGoogleUseCase` + `AuthRepository.signInWithGoogleIdToken` — simetric cu `SignInUseCase`.
  Prerechizite externe (făcute de utilizator, o singură dată): 2 OAuth Client ID Google Cloud
  Console (Web = `serverClientId`, salvat în `GOOGLE_WEB_CLIENT_ID`; Android = package + SHA-1,
  verificat automat de Google, nu intră în cod) + provider Google activat explicit în Supabase
  Dashboard (Client ID+Secret Web, toggle „Enable" **și** „Save" — pas separat de completarea
  câmpurilor). Dependențe: `androidx.credentials`(-play-services-auth),
  `com.google.android.libraries.identity.googleid`.
- Tab „Cont" (al 4-lea, bottom bar) — `AccountScreen` (autentificare/înregistrare + Google) +
  `OnboardingScreen` (alegere rol, o singură dată după primul cont). **Cont opțional** — aplicația
  rămâne 100% funcțională fără login.

**1.5c — Sync layer Room↔Supabase**
- Sincronizare bidirecțională a **propriilor** date ale Pacientului (`treatments`+`dose_logs` cu
  status final) — Room rămâne sursa de adevăr locală, Supabase e strat opțional.
- Dozele PENDING nu se sincronizează (stare de programare locală, nu istoric de aderență) — doar
  `TAKEN`/`MISSED`/`SKIPPED`.
- Outbox pattern: `TreatmentEntity`/`DoseLogEntity` au `remoteId`/`updatedAt`/`dirty`; tabel
  `pending_remote_deletes` pentru ștergeri de propagat. Conflict resolution: last-write-wins pe
  `updatedAt`, un rând local `dirty` nu e niciodată suprascris de un pull.
- `data/sync/SyncManager.kt` — ordine obligatorie: delete-uri → push treatments → push dose_logs →
  pull treatments → pull dose_logs → regenerare doze PENDING → resincronizare alarme.
  `data/work/SyncWorker.kt` — periodic (30 min) + o dată la pornire. No-op dacă userul nu e
  autentificat ca Pacient.
- **Neverificat separat pe device fizic** (Supabase Dashboard) — feature de fundal fără UI propriu;
  posibil exercitat implicit prin testarea 1.5d/1.5e, dar nu confirmat explicit.

**1.5d — Flux Aparținător (viewer)**
- Aparținătorul se leagă de un Pacient **care are deja cont și telefon propriu** (nu „profil
  dependent" — pacient vârstnic fără cont propriu, amânat explicit, cere suport multi-profil local
  în Room, schimbare majoră separată — vezi secțiunea 8b) și îi vede tratamentele + aderența
  read-only, plus notificare la doză ratată (`CaregiverAlertWorker`, 30 min, no-op dacă rolul
  curent != CAREGIVER, deduplicare pe `remoteId` via `MissedDoseChecker`).
- Cod de invitație: 8 caractere alfanumerice (fără 0/O/1/I), generat client-side (`SecureRandom`).
  Distribuire: text prin Android share sheet + **cod QR ca imagine reală atașată**
  (`com.google.zxing:core`, doar generare, via `FileProvider`) — mecanismul „fără tastare"
  funcțional (link-ul cu schemă proprie `pillpronto://invite?code=...` **nu e clickabil în
  WhatsApp** — auto-linkify funcționează doar pe `http(s)://` — păstrat doar ca deep link intern,
  eliminat din textul distribuit). Scanare: `com.google.android.gms:play-services-code-scanner`
  (`GmsBarcodeScanning`) — NU CameraX/ML Kit (acela rămâne pt. Faza 2).
- Fetch date pacient legat: direct din Supabase (`LinkedPatientDataRepository`), niciodată din Room
  local. `AdherenceCalculator` extras din `ComputeAdherenceUseCase` (formulă PDC/MPR pură),
  reutilizat de `GetLinkedPatientAdherenceUseCase`.
- UI: fără tab nou — butoane „Gestionează accesul"/„Pacienții mei" în `AccountScreen`. Ecrane:
  `ManageAccessScreen` (Pacient), `MyPatientsScreen`+`PatientDetailScreen` (Aparținător, read-only).

**1.5e — Flux Medic/Farmacist (read-only)**
- Analog 1.5d — infrastructura de bază (RLS, `MyPatientsScreen`/`PatientDetailScreen`) era deja
  agnostică la rol, reutilizată integral. `CaregiverAlertWorker` rămâne strict pentru CAREGIVER.
- Pacientul alege rolul (Aparținător/Medic/Farmacist) la generarea codului
  (`CreateInviteUseCase(role: LinkRole = CAREGIVER_VIEWER)`); `claim_link` validează că rolul
  contului care revendică se potrivește cu rolul declarat al invitației.
- Ecran separat pentru Pacient (decizie explicită, nu unificat cu Aparținătorii):
  `ManageProfessionalAccessScreen` — selector de rol. Componente comune extrase în
  `ui/access/AccessLinkComponents.kt`.
- Flag „neverificat" (auto-declarare, fără validare CUIM) vizibil pe lista Pacientului **și** pe
  propriul cont al Medicului/Farmacistului.

**Navigare & UX** (cerut de utilizator după testare live pe device)
- Buton de back (`BackTopAppBar`, `core/ui/components/`) pe toate cele 7 ecrane secundare
  (Onboarding, Gestionează accesul ×2, Pacienții mei, Detaliu pacient, Adăugare/editare tratament,
  Detaliu tratament) — parametru `onBack: () -> Unit` legat la `popBackStack()`.
- Fix flash de reîncărcare la revenirea pe tab-uri (Cont, Gestionează accesul ×2, Pacienții mei):
  refresh-urile de fundal (`LifecycleEventEffect(ON_RESUME)`) resetau vizibil starea la spinner
  chiar și cu date deja cunoscute — condiția de randare devine „date cunoscute → le arăt oricum,
  chiar dacă refresh-ul rulează tăcut pe fundal", spinner doar la primul fetch real.

**Migrări Supabase** (`supabase/migrations/`, rulate manual de utilizator în Supabase Dashboard SQL
Editor, **strict în ordine**):

| Migrare | Ce face |
|---|---|
| `0001_init_schema.sql` | Schema inițială (1.5a) |
| `0002_rls_policies.sql` | Politici RLS inițiale (1.5a) |
| `0003_links_open_invite.sql` | `claim_link` SECURITY DEFINER + trigger guard pe update |
| `0004_fix_links_rls_recursion.sql` | Fix recursivitate RLS infinită (`links`↔`patient_profiles`) |
| `0005_profiles_visible_to_linked_grantee.sql` | Pacientul vede numele Aparținătorului legat |
| `0006_fix_links_reinvite_constraint.sql` | Permite reinvitarea unui Aparținător revocat anterior |
| `0007_professional_invite_role_check.sql` | Validare rol la revendicarea codului (1.5e) |

**Neconfirmat exhaustiv de utilizator** că toate cele 7 migrări sunt rulate — testarea funcțională
live a acoperit implicit fluxurile testate, dar nu verificat explicit migrare-cu-migrare.

**Teste unitare noi în Faza 1.5** (pe lângă cele din Faza 1): `AccountViewModelTest`,
`OnboardingViewModelTest`, `SyncManagerTest`, `AdherenceCalculatorTest`, `MissedDoseCheckerTest`,
`GetLinkedPatientAdherenceUseCaseTest`, `ManageAccessViewModelTest`, `MyPatientsViewModelTest`,
`PatientDetailViewModelTest`, `InviteLinkTest`, `ManageProfessionalAccessViewModelTest`. Fake-uri
noi în `util/`: `FakeAuthRepository`, `FakeProfileRepository`, `FakeTreatmentDao`, `FakeDoseDao`,
`FakePendingRemoteDeleteDao`, `FakeSyncRemoteDataSource`, `FakeReminderSync`,
`FakePatientProfileIdProvider`, `FakeLinkRepository`, `FakeLinkedPatientDataRepository`,
`MainDispatcherRule`. **Turbine** (testare `Flow`/evenimente) folosit prima dată la
`AccountViewModelTest`.

### Bug-uri semnificative găsite prin testare pe device (lecții de reținut)

Toate găsite prin **testare live pe device fizic**, nu prin code review — pattern de reținut pentru
acest proiect: recursivitatea RLS și cursele de UI din Compose nu se prind static.

1. **Recursivitate RLS infinită** (`links`↔`patient_profiles`, migrarea 0004): politici care se
   interoghează reciproc prin subquery-uri corelate declanșează reevaluare RLS la nesfârșit. Fix
   standard Postgres/Supabase: funcții `SECURITY DEFINER` care ocolesc RLS intern, în loc de
   subquery-uri corelate directe în politici.
2. **Constrângere unică prea largă** (migrarea 0006): `unique(patient_profile_id, grantee_user_id)`
   se aplica și rândurilor `revoked`, blocând reinvitarea unui Aparținător revocat anterior. Fix:
   index unic parțial (`where status <> 'revoked'`).
3. **Cursa onboarding→bounce-back** — bug găsit de 3 ori (1.5b, 1.5d/1.5e, Google Sign-In), primele
   două „fix-uri" fiind doar reordonări de efecte Compose, insuficiente. Cauza reală (găsită cu
   logcat live pe device): `state` din `AccountScreen` (`collectAsStateWithLifecycle()`) e un
   `State` Compose **derivat**, cu un hop de coroutine în urma lui `vm.state.value` (actualizat
   sincron) — un `LaunchedEffect` care compară stare Compose derivată imediat după un refresh
   sincron poate citi în continuare valoarea veche. **Fix definitiv**:
   `AccountViewModel.needsOnboardingEvents: Flow<Unit>` (`Channel(CONFLATED)`), emis direct din
   ViewModel, în aceeași coroutină care actualizează starea — UI doar colectează evenimentul, fără
   nicio comparație de stare derivată. **Lecție generală**: când un `LaunchedEffect` reacționează la
   stare Compose derivată dintr-un `StateFlow` al unui ViewModel actualizat sincron în altă parte,
   există risc de decalaj — preferabil un eveniment explicit emis de ViewModel.
4. **Link-uri cu schemă proprie (`pillpronto://...`) nu sunt clickabile în WhatsApp** —
   auto-linkify funcționează doar pe `http(s)://`. Pivot la cod QR ca imagine atașată (nu doar
   codat în text) ca mecanism principal „fără tastare".
5. **`provider_disabled` la Google Sign-In**: activarea providerului Google în Supabase Dashboard
   cere explicit toggle „Enable" **și** „Save" — separat de completarea câmpurilor Client
   ID/Secret; ratat prima dată, eroare clară în logcat a confirmat cauza.
6. **`LocalPatientProfileProvider` — un singur UUID local per instalare, nu per cont Supabase** —
   coliziune RLS (`42501`) la testarea cu mai multe conturi Google noi pe același telefon.
   Nereparat, notat în backlog (secțiunea 8a).
7. **Notă de debugging device**: pe telefonul de test al utilizatorului (MIUI/HyperOS), `Log.d` nu
   ajunge în logcat by default — doar `Log.e`/`Log.w`.

### Faza 2a — Identificare: import Nomenclator + căutare/asociere (implementat — 2026-09-09)

✅ **Mergeuit pe `main`** (PR #10, 2026-09-10) — testat unitar+instrumentat, testat live pe device
(notificări confirmate OK peste noapte), migrările `0008`/`0009` rulate manual de utilizator.

- **Import Nomenclator ANMDMR**: descărcat + parsat direct (`scripts/convert-nomenclator.ps1` —
  xlsx e zip, `sharedStrings.xml`+`sheet1.xml` parsate ca XML .NET, fără nicio librărie externă)
  → `app/src/main/assets/nomenclator.tsv.gz` (32.517 rânduri, 20 coloane). **Găsire confirmată, nu
  doar risc teoretic**: Nomenclatorul public NU are coloană GTIN — identifică prin `Cod CIM`, nu
  cod de bare. Decizie: identificarea se face prin **potrivire text** (nume/DCI/concentrație), nu
  lookup GTIN direct; scanarea de coduri (Faza 2b) va construi propria mapare GTIN→CIM local, pe
  măsură ce userii confirmă potriviri.
  - **Gotcha AGP găsit la testare**: un asset `.gz` e **decomprimat automat** de Android Gradle
    Plugin la împachetare, cu extensia scoasă (`nomenclator.tsv.gz` → `nomenclator.tsv` în APK) —
    codul citește direct, fără `GZIPInputStream` (altfel `FileNotFoundException`, cauza reală
    ascunsă până la inspectarea conținutului APK-ului cu `unzip -l`).
  - `NomenclatureDatabase` (Room, separată de `PillProntoDatabase` — date de referință statice, nu
    de sănătate) + tabel normal + **FTS4** (`remove_diacritics=2`) — import batched într-o singură
    tranzacție (`withTransaction`, altfel un import întrerupt la mijloc rămâne "aparent complet"
    pentru totdeauna). `@Insert(onConflict = IGNORE)` — **date reale ANMDMR conțin Cod CIM
    duplicat** (calitate discutabilă a sursei, găsit la primul import pe device:
    `UNIQUE constraint failed`).
  - Căutare integrată în `AddTreatmentScreen` (minim 3 caractere, listă derulabilă înălțime fixă
    nu top-5 tăiat) — **deduplicare pe produs** (nume+DCI+concentrație+formă): Nomenclatorul are un
    rând per **ambalaj**, nu per medicament — fără dedup, aceeași "AUGMENTIN 500mg/125mg" apărea de
    5 ori identic (cutii diferite), imposibil de diferențiat vizual, irelevant pentru scopul de aici.
- **4 câmpuri noi pe tratament** (inspirate din Medisafe/MyTherapy, cercetate live): `formaFarmaceutica`
  (pre-completată din Nomenclator), `cantitate` (separată de `dosage`/concentrație — "2 comprimate"
  vs. "500mg"), `indicatie` (motivul tratamentului — se leagă de decizia academică nerezolvată
  „boală cronică vs. polimedicație"), `instructiuni` (text liber). Toate opționale.
- **Bug-uri reale găsite la testarea pe device, fixate în aceeași sesiune**:
  1. Fereastra de acțiune lipsea — o doză se putea confirma/omite oricând, indiferent cât de departe
     de ora programată. Fix: `isDoseActionable` (±60 min), aplicat atât în `LogDoseUseCase`
     (protejează și acțiunile din notificare) cât și în UI (`TodayScreen` ascunde butoanele în
     afara ferestrei). `MarkOverdueDosesUseCase` declanșat acum și la fiecare intrare pe „Azi", nu
     doar din workerul periodic de 6h.
  2. Istoricul arăta mereu ora **programată**, niciodată ora **reală** la care a fost luată doza
     (`DoseLog.takenAt` exista deja, doar UI-ul nu-l folosea). Fix: `TreatmentDetailScreen`/
     `PatientDetailScreen` arată „programat HH:mm · Luat HH:mm" pentru dozele TAKEN.
  3. Cantitate unică per tratament — nu putea modela „Nolpaza dimineața 1 comprimat, seara 2
     comprimate, la amiază nimic". Verificat explicit înainte de a alege soluția: PDC/MPR
     (`AdherenceCalculator.compute`) se calculează agregat pe zi la nivel de doză, nu per
     tratament — alegerea de model nu afectează corectitudinea academică. Model ales (nu split în
     tratamente separate): `Treatment.times: List<LocalTime>` → `schedule: List<DoseSlot>`
     (oră + cantitate proprie opțională), `times` rămâne proprietate **derivată** (cod care doar
     citește orele nu s-a rupt — doar 5 situri reale de construcție `Treatment(...)` în tot codul).
     `DoseLog` capătă propriul `cantitate`, **snapshot la generare** (`GenerateDosesUseCase`) — NU
     legat live de tratament, spre deosebire de `medicationName`/`dosage` (inconsecvență
     preexistentă, notată în cod, nereparată acum). Stocare: `TreatmentEntity.slotCantitateCsv`
     (separator `;`, nu `,` — cantitate poate conține virgulă zecimală), aliniat pozițional cu
     `timesCsv`.
- **Schema**: `PillProntoDatabase` v4→v5 (cele 4 câmpuri) →v6 (`slotCantitateCsv`+`DoseLog.cantitate`).
  `supabase/migrations/0008_treatment_extra_fields.sql` + `0009_dose_slot_cantitate.sql` (noi, de
  rulat manual de utilizator, după 0001-0007).
- **Teste noi**: `NomenclatureImporterTest`, `NomenclatureDaoTest` (instrumentat, FTS diacritic-insensitive
  confirmat pe SQLite real), `SearchNomenclatureUseCaseTest`, `DoseActionWindowTest`,
  `LogDoseUseCaseTest`, `GenerateDosesUseCaseTest`, `MappersTest` extins — toate trec.
- **Testare notificări confirmată**: reminder cu buton Confirmă din notificare testat peste noapte,
  funcțional (inclusiv fereastra de acțiune).

### Faza 2b-i — Scanare GS1 DataMatrix + catalog `gtin_mappings` (implementat — 2026-09-10)

**⚠️ Necomis încă** — pe branch `feature/faza2b-i-gs1-scan` (mai multe commit-uri locale), compilat
+ toate testele unitare trec local (`testDebugUnitTest` + `assembleDebug`), instalat repetat pe
device. Testele instrumentate rămân de rulat de utilizator. Migrările `0010`/`0011` **ne-rulate**.

- **Scanare**: reutilizat 100% mecanismul de `GmsBarcodeScanning` (Play Services Code Scanner) deja
  folosit pt. codul QR de invitație (1.5d) — `ui/treatments/ScanBarcode.kt::scanMedicationBarcode`,
  suportă `FORMAT_DATA_MATRIX` (cutii UE, mandatat FMD) + formate liniare EAN-13/EAN-8/UPC-A
  (fallback). **Nicio dependență Gradle nouă, niciun `CAMERA` nou în manifest, fără CameraX**
  (rezervat Fazei 3 — feed continuu, caz de utilizare diferit de un scan single-shot).
- **`domain/gs1/Gs1Parser.kt`** (domain pur, fără dependențe Android): parsează payload-ul GS1
  DataMatrix după Application Identifiers — AI `01` GTIN (14 cifre fix), `17` expirare YYMMDD
  (fix), `10` lot (variabil ≤20), `21` serial (variabil ≤20), cele 4 mandatate FMD. **Documentat cu
  surse oficiale** (Regulamentul Delegat (UE) 2016/161 + ghidul GS1 Healthcare de implementare
  FMD — vezi `eu2016161`/`gs1fmd2016` în `Lucrare_Disertatie/thesis.bib`, secțiunea "Partea III"):
  codul GS1 DataMatrix (serializare/trasabilitate) e obligatoriu **doar** pe medicamentele Rx
  (+ excepții Anexa I/II), spre deosebire de codul de bare comercial (EAN-13), obligatoriu pe toate
  — confirmă că `extractGtin`/`ScanBarcode.kt` (formate liniare ca fallback) modelează corect
  ambele cazuri reale. Confirmă și decizia deja stabilă: EMVS rămâne restricționat la actori
  autorizați din lanțul de distribuție, aplicația NU îl interoghează.
  - **Bug real găsit + fixat la testarea pe device**: primul test a eșuat — codul era corect
    DataMatrix (`format=16`), dar payload-ul are un caracter FNC1/GS literal (`0x1D`) **înaintea**
    primului AI (Play Services Code Scanner nu-l elimină el însuși), pe care parserul nu-l
    anticipa. Fix: `Gs1Parser.parse()` elimină un eventual prefix GS înainte de a parsa. Confirmat
    cu 2 payload-uri reale capturate prin logging temporar (`adb logcat`) de pe cutii fizice,
    păstrate ca teste de regresie în `Gs1ParserTest` (GTIN e dată de produs public, nu personală).
    Retestat pe device după fix — **confirmat funcțional** de utilizator (scan → recunoaștere OK).
- **`ui/gtinmapping/AssociateGtinScreen`+`ViewModel`** — ecran dedicat (buton „Asociere coduri
  (GTIN)" în tab-ul Cont, **vizibil DOAR pt. contribuitori de încredere** —
  `state.profile?.isTrustedContributor == true`, gating adăugat după ce userul a semnalat că
  butonul apărea și pe un cont netrusted): scan → caută în Nomenclator → alege → salvat → gata pt.
  următorul, **fără să creeze un tratament** (spre deosebire de fluxul din `AddTreatmentScreen`,
  disponibil tuturor). `NomenclatureSuggestions` extras din `AddTreatmentScreen.kt` în
  `core/ui/components/NomenclatureSuggestionsList.kt` (acum reutilizat din 2 ecrane).
- **Tabel local `gtin_mappings`** (`PillProntoDatabase`, NU `NomenclatureDatabase` — acolo s-ar
  pierde la orice reimport al Nomenclatorului): GTIN scanat → Cod CIM, construit progresiv — la un
  scan cu GTIN necunoscut, userul alege manual din sugestii, iar acea alegere „învață" maparea.
  **Seed static livrat în APK** (`assets/gtin_mappings_seed.tsv`, gol deocamdată) +
  `GtinMappingSeedImporter`: flag VERSIONAT în SharedPreferences (nu `count()>0` — tabelul mai
  crește organic din confirmările userilor) + insert cu `IGNORE` (nu suprascrie niciodată).
- **Extindere — catalog partajat în Supabase** (decizie luată după ce userul a întrebat despre un
  rol de „admin"/contribuitor, discuție despre PHARMACIST auto-declarat vs. încredere reală):
  `gtin_mappings` **nu mai e strict local** — există acum și un tabel Supabase omonim, **primul
  tabel cu adevărat public din schema proiectului** (toate celelalte sunt scopate pe rând propriu
  sau lanț `patient_profile_id`/`links`). SELECT deschis `anon`+`authenticated` (date de produs
  public, nu de sănătate — păstrează „aplicația funcționează fără login"). Scriere **doar** prin
  funcția `SECURITY DEFINER` `contribute_gtin_mapping` (pattern identic `claim_link`, migrarea
  0007) — verifică `profiles.is_trusted_contributor` (coloană nouă, **NU** un rol nou, un
  capability-flag ortogonal la `AccountRole`, setat manual de dezvoltator direct în Supabase, NU
  prin auto-declarare — evită exact problema PHARMACIST-ului neverificat). `GtinCatalogSyncManager`
  trage (`pull`) tot tabelul, necondiționat, pt. toți userii (spre deosebire de `SyncManager`
  existent, strict `AccountRole.PATIENT`) — `REPLACE` peste o ghicire locală neconfirmată.
  `ContributeGtinMappingUseCase` (folosit acum de `AssociateGtinViewModel` în loc de
  `ConfirmGtinMappingUseCase` direct) confirmă local **întotdeauna** + propagă la catalogul comun
  **doar** dacă userul e contribuitor de încredere — best-effort, eșec de rețea nu anulează local.
  Migrarea `supabase/migrations/0011_gtin_mappings_catalog.sql` (nouă, de rulat manual, după 0010).
- **`Treatment.codCim`** (câmp nou, opțional, separat de `gtin_mappings`): trasabilitate la
  intrarea Nomenclator exactă aleasă — **acesta se sincronizează** (tratamentele deja se
  sincronizează) → migrarea `0010_treatment_cod_cim.sql`.
- **Schema Room**: `PillProntoDatabase` v6→v7 (`GtinMappingEntity` + `TreatmentEntity.codCim`).
- **Teste noi**: `Gs1ParserTest` (inclusiv 2 payload-uri reale de pe device), `ScanBarcodeTest`,
  `LookupTreatmentByGtinUseCaseTest`, `ConfirmGtinMappingUseCaseTest`, `ContributeGtinMappingUseCaseTest`,
  `GtinCatalogSyncManagerTest`, `GtinMappingSeedImporterTest`, `AssociateGtinViewModelTest`,
  `MappersTest` extins, `GtinMappingDaoTest` (instrumentat, extins: `upsertAll`/`insertSeedBatch`)
  — toate unitare trec local; instrumentat de rulat pe device.
  **Nu există `AddTreatmentViewModelTest`** — blocaj arhitectural preexistent, nu introdus acum:
  `AddTreatmentViewModel` depinde de `ReminderCoordinator` (clasă concretă, nu interfață), care la
  rândul lui construiește `ReminderScheduler` cu un `Context` Android real (`AlarmManager`) chiar în
  constructor — imposibil de instanțiat într-un test JVM pur fără Robolectric/Mockito (niciuna
  configurată în proiect, convenția fiind fake-uri scrise de mână pe interfețe).
- **Extindere — dată expirare la scanare + alerte** (cercetare GS1/FMD → `Treatment.expiryDate`
  nou, din AI `17` al codului DataMatrix, `ScanBarcode.kt::extractGtin` → `extractScannedBarcode`
  (întoarce `ScannedBarcode(gtin, expiryDate)`, ambele ecrane de scanare actualizate)): afișare
  colorată (`DoseDueNow`/`DoseMissed`, prag `NEAR_EXPIRY_DAYS_THRESHOLD = 14` zile, definit în
  `domain/model/Treatment.kt`, reutilizat identic de UI și de alertă — o singură sursă de adevăr)
  în `AddTreatmentScreen` + `TreatmentDetailScreen`. **Alertă locală periodică** (nu doar afișare
  pasivă): `ExpiryAlertWorker` (12h) + `ExpiryAlertChecker` (logică pură, deduplicare pe cheie
  compusă `treatmentId:expiryDate:stage` — o rescanare cu altă expirare capătă automat propriile
  alerte, fără reset explicit) + `ExpiryAlertNotifier` (canal propriu) — toate mirror 1:1 pe
  `CaregiverAlertWorker`/`MissedDoseChecker`/`CaregiverAlertNotifier` deja existente. Se
  sincronizează (`expiryDate`, ca `codCim`) → migrarea `0012_treatment_expiry_date.sql`. Schema
  Room v7→v8.
- **De făcut sesiunea viitoare**: userul rulează manual migrările `0010`, `0011`, `0012` (în
  ordine), se marchează contribuitor de încredere (SQL direct: `update profiles set
  is_trusted_contributor = true where id = '<uid>'`), testează pe device: confirmarea unei mapări
  + verificare apariție rând în `gtin_mappings` (Supabase Table Editor) + pull pe alt cont/device;
  scanarea unei cutii cu dată de expirare (culoare corectă în `AddTreatmentScreen`/
  `TreatmentDetailScreen`). Fallback fuzzy la căutare deja testat live (vezi mai jos; OCR a fost
  eliminat). De investigat separat: crash-ul `NavigationSmokeTest`. Apoi commit + push + PR + merge.

### Faza 2b-ii — OCR fallback: implementat, testat, ELIMINAT (2026-09-10)

Implementat complet (poză via `ACTION_IMAGE_CAPTURE`, fără CameraX + `com.google.mlkit:text-recognition`,
rezultatul alimenta căutarea Nomenclator existentă — vezi istoricul git, commit `eb92ceb`, pentru
detaliile tehnice complete) și **testat live pe device de user** — funcțional ca mecanism (a dus
direct la găsirea bug-ului de căutare fuzzy de mai jos), dar cu **rată de succes prea scăzută în
practică** la identificarea corectă a medicamentului din poză, la aprecierea userului după
testare reală. Decizie: **eliminat complet** la această etapă — rămân doar cele două metode de
identificare cu fiabilitate confirmată: scanare cod (Faza 2b-i) + introducere manuală de text
(căutare Nomenclator, acum cu fallback fuzzy, vezi mai jos). Cod șters: `ui/treatments/OcrCapture.kt`
+ testul lui, `AddTreatmentViewModel.onOcrTextRecognized`/`ocrFailed`, butonul din
`AddTreatmentScreen`, dependența `com.google.mlkit:text-recognition`, cache-path-ul `ocr_captures`
din `FileProvider`. **Notă pt. teză**: un rezultat negativ documentat (OCR simplu, fără
crop/enhance, insuficient de fiabil pe text de cutie de medicament) — motivează concret de ce
arhitectura stabilă a proiectului prevede oricum OCR doar ca element dintr-o cascadă mai largă
(Viziune→OCR→cod 2D, Faza 3+), nu ca mecanism de sine stătător. Nu exclude o reîncercare ulterioară
cu o abordare mai robustă (ex. `GmsDocumentScanning` cu crop/enhance, sau OCR ca *narrowing* în
cascada Fazei 3, nu ca sursă unică de decizie).

### Căutare Nomenclator — fallback fuzzy (Levenshtein) (implementat — 2026-09-10)

- **Bug real găsit prin testarea OCR-ului pe device**: OCR a citit "Algocalnin" în loc de
  "Algocalmin" (o literă confundată, tipic OCR: m/n, l/1, O/0) — căutarea Nomenclator (FTS4,
  potrivire de **prefix exact**) nu găsea NIMIC, pentru că "algocalmin" nu începe literal cu
  "algocalnin" (diverg la caracterul 8). Aceeași căutare deservește și tastarea manuală din
  `AddTreatmentScreen`, deci fix-ul ajută ambele fluxuri, nu doar OCR-ul.
- **`domain/util/Levenshtein.kt`** (pur, fără dependențe Android) — distanța Levenshtein clasică
  (DP, 2 rânduri).
- **`NomenclatureRepositoryImpl.search()`** — fallback în 2 pași, STRICT când căutarea exactă
  întoarce 0 rezultate (comportamentul existent, cu rezultate, rămâne neschimbat): (1) adună
  candidați printr-un prefix SCURT (~4 caractere din primul token, mai tolerant decât prefixul
  complet) — tot prin FTS4 existent, nu scanare completă a celor 32.500+ rânduri; (2) rangă
  candidații după distanța Levenshtein față de **primul cuvânt** din query, comparat cu **primul
  cuvânt** din `denumireComerciala` (nu șirul întreg, care conține și dozajul, ex. "500mg" — bug
  găsit și fixat chiar în timpul implementării: comparat cu șirul întreg, un query scurt de un
  cuvânt avea mereu distanță mare, doar din diferența de lungime). Prag proporțional cu lungimea
  (~30%, minim 1).
- **Limitare cunoscută, acceptată**: dacă OCR greșește chiar în primele caractere, fallback-ul tot
  nu găsește nimic (prefixul scurt de candidați cere primele caractere corecte) — acoperă cazul
  realist raportat (greșeală la mijlocul/sfârșitul cuvântului), nu orice greșeală posibilă. O
  scanare completă a Nomenclatorului ar elimina și limitarea asta, dar cu cost de performanță
  nejustificat pt. cazul comun.
- **Bug de tooling găsit + fixat separat, la rularea testelor instrumentate**: testele noi
  (`GtinMappingDaoTest` extins, `NomenclatureRepositoryImplTest` nou) foloseau nume de test în
  backtick cu spații (convenția din testele unitare) — la împachetarea DEX (`minSdk=26`), D8
  respinge clasele lambda generate de `runTest {}` care conțin spații în nume ("Space characters
  in SimpleName... not allowed prior to DEX version 040"). Afectează DOAR testele instrumentate
  (`androidTest`, DEX-compilate), nu cele unitare (JVM pur, niciodată DEX-compilate) — fix:
  redenumite fără spații (camelCase/underscore, ca `NomenclatureDaoTest` deja existent). Găsit prin
  rulare reală `connectedDebugAndroidTest` de pe acest device — toate cele 10 teste
  (`GtinMappingDaoTest` + `NomenclatureRepositoryImplTest`) trec acum, inclusiv scenariul exact
  raportat ("Algocalnin" → găsește "Algocalmin").
- **Notă separată, nelegată de munca curentă**: `connectedDebugAndroidTest` pe TOATĂ suita a
  crăpat la `NavigationSmokeTest` (`MainActivity`, eroare Hilt — "component was not created,
  check HiltAndroidRule") — **neinvestigat, posibil preexistent** (nu s-a atins acest fișier azi).
  De verificat separat, altă sesiune.
- **Teste noi**: `LevenshteinDistanceTest` (unitar), `NomenclatureRepositoryImplTest` (instrumentat,
  Room+FTS4 reale — singurul mod de a testa fallback-ul, nu poate fi simulat cu un fake) — toate
  trec, verificate live pe device.

### Faza 3a-i — CameraX: feed live + permisiune, fără ML încă (implementat, testat — 2026-09-10)

Primul pas din Faza 3 (Viziune). Decizie luată cu utilizatorul: nu se așteaptă dataset-ul propriu
de cutii RO/UE (nu există încă) — se validează întâi pipeline-ul tehnic (CameraX → inferență
on-device → overlay) cu un model generic preantrenat (clase COCO), împărțit pe bucăți testabile
separat, ca la Faza 2: **3a-i** (acest pas, doar feed cameră) / **3a-ii** (viitor, model LiteRT
YOLO11n-seg + decodare ieșire + overlay contururi gri).

- **CameraX Compose-nativ**, `androidx.camera:camera-core`/`camera-camera2`/`camera-lifecycle`/
  `camera-compose`, versiune **1.6.2** (confirmată exact prin `maven-metadata.xml`, nu prin căutare
  indirectă — 1.7.0 e doar alpha). `CameraXViewfinder` (pachet `androidx.camera.compose`) +
  `ImplementationMode` (pachet **`androidx.camera.viewfinder.core`**, nu `...viewfinder.surface`
  cum ar sugera unele exemple vechi/AI-generate — verificat direct din `.aar`-ul real din cache-ul
  Gradle local la primul build eșuat cu „Unresolved reference"). `SurfaceRequest` din
  `androidx.camera.core`.
- **`ui/vision/CameraPreview.kt`** — Composable reutilizabil: `Preview.Builder()` +
  `ProcessCameraProvider.getInstance(context)` + `bindToLifecycle(lifecycleOwner,
  CameraSelector.DEFAULT_BACK_CAMERA, previewUseCase)`, bind/unbind automat via `DisposableEffect`
  scopat pe `LocalLifecycleOwner` — fără nicio analiză de frame-uri sau model de inferență (acelea
  intră în 3a-ii).
- **`ui/vision/VisionScanScreen.kt`** — ecran nou, punct de intrare necondiționat (fără gating pe
  rol — doar preview, fără scriere de date) din `AccountScreen`, lângă „Asociere coduri (GTIN)",
  marcat explicit „(experimental)". Cere `CAMERA` runtime **la intrarea pe ecran**, nu la pornirea
  aplicației (spre deosebire de `POST_NOTIFICATIONS` din `MainActivity`) — prima permisiune de
  cameră din proiect (scanarea de coduri/OCR-ul eliminat delegau mereu la componente
  self-permisionate: `GmsBarcodeScanning`, `ACTION_IMAGE_CAPTURE`). Fallback „permisiune refuzată"
  → text + buton spre setările aplicației (`Permissions.openAppSettings`, funcție nouă, pattern
  generic reutilizabil pt. orice permisiune refuzată definitiv „nu mai întreba").
- **Manifest**: `android.permission.CAMERA` + `<uses-feature android:name="android.hardware.camera"
  android:required="false" />` (nu blochează instalarea pe device-uri fără cameră spate).
- **Fără teste automate** — plumbing pur de cameră, netestabil semnificativ în JVM fără Robolectric
  (neconfigurat în proiect); verificare **doar manuală, pe device fizic**: feed live confirmat OK
  (fără lag/crash), refuz permisiune confirmat OK (fallback fără crash), intrare/ieșire repetată pe
  ecran confirmată OK (fără resursă de cameră blocată).
- **`scripts/export-yolo-seg-model.py`** — script Python separat (rulat local de utilizator, NU
  parte din build-ul Gradle, cere `pip install ultralytics`): descarcă `yolo11n-seg.pt` preantrenat
  și îl exportă la LiteRT (`.tflite`, `model.export(format="tflite")`). Pregătit acum pt. Faza
  3a-ii, **neconsumat încă** de aplicație în acest stadiu.
### Faza 3a-ii — model LiteRT (YOLO-seg) + decodare (doar cutii) + overlay (implementat — 2026-09-11)

**Decizie de scop, luată cu utilizatorul**: în acest pas se decodează DOAR tensorul de detecție
(cutii + clase + scor), FĂRĂ măștile de segmentare (protos 160×160×32 + coeficienți + resize) —
acelea rămân pt. **Faza 3a-iii** (viitor), după ce se confirmă că restul pipeline-ului
(CameraX→LiteRT→overlay) funcționează corect. Contur gri = dreptunghi (bounding box), nu formă
exactă de segmentare, la această etapă.

- **LiteRT**: `com.google.ai.edge.litert:litert:2.2.0` (confirmat "Latest" direct din
  `maven-metadata.xml`, nu din research indirect). API `CompiledModel` (clasa veche `Interpreter`
  a fost **eliminată**, nu doar deprecată, în LiteRT 2.0+). Semnătura fără parametru `env` explicit
  (`CompiledModel.create(context.assets, "model.tflite", CompiledModel.Options(Accelerator.CPU))`)
  — confirmată printr-un exemplu real de cod dintr-un issue GitHub oficial (documentația arăta și
  o variantă cu `env` suplimentar, dar fără detalii complete despre construcția lui) — **compilează
  corect**, confirmă alegerea. AGP-ul proiectului (9.3.2) adaugă automat `.tflite` la
  `noCompress` — fără config manuală.
- **`domain/vision/`** (pur Kotlin, testabil JVM, ca `domain/gs1`/`domain/util`): `Detection.kt`
  (`RectF01` cx/cy/w/h normalizate), `CocoLabels.kt` (cele 80 clase COCO), `NonMaxSuppression.kt`
  (greedy, IoU), `YoloOutputDecoder.kt` (decodează layout-ul **channel-first** al tensorului de
  detecție `[1, 4+numClasses, numAnchors]` — pt. ancora `a`, canalul `c` e la indexul
  `c*numAnchors+a`), `LetterboxMapper.kt` (inversează letterbox-ul din preprocesare, mapează
  cutiile din spațiul 640×640 al modelului înapoi în spațiul normalizat al imaginii originale).
  **8 teste unitare noi** (`YoloOutputDecoderTest`, `LetterboxMapperTest`) — verifică matematica
  (extragere layout, filtrare prag, NMS, cele 3 cazuri de padding letterbox) **înainte** de a
  scrie partea Android — toate trec.
- **`ui/vision/YoloSegModel.kt`** — glue Android (Context/Bitmap/LiteRT), documentat ca excepție
  de la separarea strictă ui/domain (precedent `ScanBarcode.kt`/`GoogleSignInHelper.kt`, secțiunea
  4): încarcă modelul din assets (`yolo11n_seg.tflite`, nume fix, **comis în repo** — 11.8MB, la
  fel ca `nomenclator.tsv.gz`/`gtin_mappings_seed.tsv`, altfel o clonă curată n-ar avea feature-ul
  funcțional fără pasul manual de export), letterbox-resize la 640×640, `model.run()`, decodare.
- **`ui/vision/DetectionOverlay.kt`** — `Canvas` Compose, dreptunghiuri gri (culoarea `DoseUnknown`
  din temă — exact reutilizarea anticipată în secțiunea 3 pt. AR) + etichetă (clasă COCO +
  confidence, util pt. validare vizuală pe un ecran oricum "experimental"). Mapare cu formulă
  **crop-to-fill** (`scale = max(...)`) — **confirmată corectă empiric pe device** (dreptunghiurile
  se aliniază corect cu obiectele reale).
- **`ui/vision/CameraPreview.kt`** — extins cu un al doilea use case `ImageAnalysis` opțional
  (`RGBA_8888` + `imageProxy.toBitmap()`, evită conversia manuală YUV; `STRATEGY_KEEP_ONLY_LATEST`
  = backpressure automat, fără throttling manual), legat alături de `Preview` în același
  `bindToLifecycle(...)`.
- **`ui/vision/VisionScanScreen.kt`** — instanțiază `YoloSegModel` o singură dată (`DisposableEffect`,
  închis la dispose, `runCatching` — degradare grațioasă cu banner „Model AI lipsă" dacă `.tflite`-ul
  nu există încă în assets) + `Executor` dedicat pt. analiza de frame-uri (NU main thread —
  `CompiledModel.run()` e blocant). Rotește bitmap-ul cu `imageInfo.rotationDegrees` înainte de
  inferență (`ImageAnalysis` nu pre-rotește bufferul).
- **Limitare reală de mediu, găsită live (2026-09-11)**: exportul Ultralytics la LiteRT **nu
  rulează pe Windows nativ** — `AssertionError: LiteRT export only supported on Linux x86 and
  macOS`, restricție hard-codată în unealta de export (fișierul `.tflite` rezultat rulează normal
  pe orice platformă, inclusiv Android — doar procesul de export cere Linux/macOS). Utilizatorul a
  folosit **Google Colab** (zero instalare locală) — funcțional, `.tflite` exportat cu succes.
  `scripts/export-yolo-seg-model.py` documentează ambele alternative (Colab + WSL2, dacă cineva
  preferă local pe viitor).
- **Bug real găsit + fixat prin testare live pe device (2026-09-11) — cel mai semnificativ din
  această fază**: prima rulare pe device arăta feed-ul de cameră, dar NICIO detecție, niciodată,
  indiferent de obiect. Diagnosticat prin logging temporar iterativ direct pe device (scor maxim
  brut per frame, min/max global pe tensor, max per canal din cele 116, salvare pe disk +
  inspecție vizuală a imaginii preprocesate) — toate arătau o imagine de intrare vizual perfect
  corectă (letterbox, rotație, culori), dar scoruri de clasă mereu aproape de zero (niciodată
  peste prag). **Root cause găsit prin comparație directă cu Ultralytics** (rulat în Colab pe
  ACEEAȘI imagine extrasă de pe device, `adb pull` + `SendUserFile`): Ultralytics obținea
  încredere >0.85 pe acea imagine, deci modelul + imaginea erau amândouă corecte — bug-ul era
  exclusiv în codul de preprocesare Kotlin. Confirmat citind direct din codul sursă Ultralytics
  (`nn/modules/head.py`, `Segment._inference`) că ordinea canalelor tensorului de ieșire e
  `[cutie(4), scoruri clasă(80, sigmoid deja aplicat la export), coeficienți mască(32)]` — exact ce
  implementasem — deci decodarea (`YoloOutputDecoder`) era corectă de la bun început. Bug-ul real:
  `interpreter.get_input_details()` (rulat de user în Colab, pe fișierul `.tflite` real) a arătat
  `shape=[1, 3, 640, 640]` — **input NCHW (planuri R/G/B separate), NU NHWC (`[1,640,640,3]`,
  RGB interleaved per pixel) cum presupusese `bitmapToNormalizedFloatArray`** — quirk al
  exportului `onnx2tf` folosit de Ultralytics pt. TFLite, care poate păstra layout-ul nativ
  PyTorch (NCHW) în loc de convenția TF "standard" (NHWC). Array-ul avea dimensiunea corectă
  (1228800 floats), deci nu arunca nicio eroare — doar conținutul era complet amestecat spațial
  pentru rețea. Fix: `bitmapToNchwFloatArray` (redenumită), scrie 3 planuri separate (tot R, apoi
  tot G, apoi tot B) în loc de interleaved per pixel. **Retestat pe device — confirmat funcțional**:
  dreptunghiuri gri + etichetă corectă pe obiecte uzuale (COCO). Pe cutia de medicamente NU apare
  nimic — **comportament AȘTEPTAT, nu bug**: COCO (clasele acestui model generic) nu are o clasă
  „cutie de medicamente" — exact motivul pt. care Faza 4 (embeddings + enrollment) există, acest
  model preantrenat era doar pt. validarea pipeline-ului tehnic, nu pt. recunoaștere reală.
  **Lecție reținută, adăugată la convenția de debugging a proiectului**: la un model ML "care
  rulează dar nu produce rezultate corecte" (nu crapă, doar iese greșit), comparația directă cu
  rularea de referință a bibliotecii originale (Ultralytics/PyTorch) pe EXACT aceeași imagine
  extrasă din pipeline e mult mai eficientă decât ghicitul succesiv de ipoteze — a confirmat rapid
  că problema era 100% în preprocesarea Kotlin, nu în model/imagine, înainte de a găsi bug-ul exact.
- **PR #13 mergeuit pe `main`** (2026-09-11), branch `feature/faza3a-ii-litert-detect` șters
  (local + `origin`). Faza 3a-ii e considerată închisă; Faza 3a-iii (măști de segmentare) pornește
  pe branch nou.

### Faza 3a-iii — măști de segmentare (contur real, nu doar bounding box) (implementat, testat live pe device — 2026-09-11)

**Decizie de scop, luată cu utilizatorul**: fără niciun contur poligonal calculat explicit
(marching squares etc.) — masca se desenează ca bitmap semi-transparent colorat (tenta
`DoseUnknown`) exact peste dreptunghiul deja mapat pe ecran; marginea vizuală a zonei translucide
E conturul, mult mai simplu decât extragerea unui `Path` și suficient pt. validarea vizuală cerută
la această etapă. Dreptunghiul gri + eticheta rămân desenate ca ghidaj.

- **Model matematic** (convenția YOLOv8/11-seg, standard Ultralytics): tensorul de detecție
  (output 0) are de fapt `4+numClasses+maskDim` canale (`maskDim=32`), nu doar `4+numClasses` —
  codul din Faza 3a-ii deja "tolera" asta din greșeală (verifica doar un bound minim, ignora tacit
  canalele finale). Al 2-lea tensor de ieșire (output 1) = "proto-măști", `[1,32,160,160]`
  **channel-first**. Masca finală per detecție = `sigmoid(coeficienți(32) · proto(32,y,x))` per
  pixel, threshold 0.5 → boolean, calculată DOAR pe regiunea proto-pixelilor corespunzătoare cutiei
  (crop, nu tot grid-ul 160×160) — cutia (0..1 normalizată relativ la modelul 640×640) indexează
  direct în proto (160×160 e aceeași imagine, doar rezoluție mai mică), fără transformare
  suplimentară. Crop-ul se face cât timp cutia e încă în spațiul modelului (imediat după
  `YoloOutputDecoder.decode`, ÎNAINTE de `LetterboxMapper.mapToOriginalImage`) — grid-ul mic
  rezultat e cărat neschimbat prin `.copy(box=...)` (care păstrează câmpurile nespecificate), apoi
  întins direct peste dreptunghiul FINAL la randare, fără nicio transformare inversă de letterbox.
- **`domain/vision/Detection.kt`**: `SegMask(width, height, values: List<Boolean>)` (List, nu
  BooleanArray, pt. `equals` structural gratuit — cost de autoboxing neglijabil la dimensiunile
  astea, crop nu grid întreg). `Detection` capătă `maskCoeffs: List<Float>? = null` (tranzitoriu,
  cei 32 coeficienți bruți) + `mask: SegMask? = null` (final) — ambele opționale, fără breaking
  change pe testele existente din 3a-ii.
- **`domain/vision/YoloOutputDecoder.kt`**: `decode(...)` capătă `maskDim: Int = 0` (default =
  comportament identic 3a-ii); extrage `maskCoeffs` din canalele finale când `maskDim > 0`.
- **`domain/vision/MaskDecoder.kt`** (nou, pur, testabil): `decode(...)` (dot-product+sigmoid+
  threshold pe crop, clamped la limitele grid-ului, minim 1×1 chiar pt. obiecte foarte mici/
  departate) + `attach(...)` (populează `mask` pe lista de detecții, golește `maskCoeffs` odată
  consumați). **6 teste noi** (`MaskDecoderTest`) + 2 teste noi în `YoloOutputDecoderTest` — toate
  trec.
- **`ui/vision/YoloSegModel.kt`**: constante noi `MASK_DIM=32`, `PROTO_SIZE=160`; citește și
  `outputBuffers[1]` (protos) — degradare grațioasă (fallback la `maskDim=0`, doar cutii, ca în
  3a-ii) dacă modelul n-are al 2-lea output.
- **`ui/vision/DetectionOverlay.kt`**: pt. fiecare `detection.mask != null`, construiește un
  `Bitmap` mic din grid-ul boolean (gri translucid ~40% alpha unde `true`, transparent unde
  `false`) și îl întinde (`drawBitmap`) exact peste dreptunghiul deja calculat pe ecran.
- **Verificare empirică pe device (2026-09-11), confirmată din prima încercare** (spre deosebire de
  bug-ul NCHW din 3a-ii): logging temporar (`Log.e`, șters după confirmare) a arătat
  `outputBuffers.size=2`, `output0.size=974400` (=116×8400 exact) și `output1.size=819200`
  (=32×160×160 exact) — presupunerile de layout confirmate la nivel de dimensiuni. Verificare
  vizuală pe ecranul "Scanare vizuală (experimental)": masca (zonă translucidă gri) urmărește
  vizibil forma reală a obiectului, nu doar dreptunghiul — **confirmat funcțional de utilizator,
  fără nevoie de debugging suplimentar** (channel-first-ul presupus pt. proto s-a dovedit corect
  din prima, spre deosebire de input-ul NCHW din 3a-ii care a cerut o sesiune întreagă de debugging).
- **PR #14 mergeuit pe `main`** (2026-09-11), branch `feature/faza3a-iii-litert-masks` șters
  (local + `origin`).

### Optimizare — accelerator GPU pt. inferență LiteRT (implementat, testat live pe device — 2026-09-11)

**Context**: utilizatorul a semnalat overlay (contur+mască) sacadat/cu întârziere față de obiectul
real — NU feed-ul de cameră (`Preview` rulează deja fluid, independent de rata de analiză, vezi
`STRATEGY_KEEP_ONLY_LATEST` în `CameraPreview.kt`), ci strict rata la care se termină
`YoloSegModel.detect()` per cadru analizat.

- **`YoloSegModel.kt` forța `CompiledModel.Options(Accelerator.CPU)`** — inspectând direct
  bytecode-ul `.aar`-ului LiteRT 2.2.0 din cache-ul Gradle local (nu presupunere), enum-ul
  `Accelerator` are de fapt `NONE, CPU, GPU, NPU`, iar runtime-ul deja bundle-uiește
  `libLiteRtClGlAccelerator.so` (OpenCL/OpenGL) pt. `arm64-v8a`/`armeabi-v7a`/`x86_64` — GPU
  delegate era deja disponibil în dependința existentă, doar nefolosit. **Nicio schimbare de
  dependențe Gradle.**
- **Măsurat pe device, înainte/după** (instrumentare temporară de timp în `detect()`, ștearsă după
  confirmare — convenția proiectului): **CPU: ~450-500ms/cadru (~2-2.3 fps)** →
  **GPU: ~85-120ms/cadru (~9-12 fps)** — **~5x mai rapid**, confirmă exact cauza lag-ului semnalat.
- **`createModel(context)`** (nou, în `YoloSegModel`): încearcă întâi `Accelerator.GPU`, `catch
  (e: Throwable)` (la fel de larg ca `runCatching` deja folosit în `VisionScanScreen` pt.
  încărcarea modelului) → fallback grațios la `Accelerator.CPU` dacă delegate-ul eșuează la
  compilare pe un anumit device (nu toate GPU-urile mobile suportă la fel de bine OpenCL/OpenGL).
  Pe acest device: GPU a reușit direct, fără fallback. 2 loguri `Log.w` permanente (create model)
  arată ce accelerator rulează efectiv.
- **Fără teste noi** — cod glue Android/LiteRT (alegere accelerator), netestabil semnificativ în
  JVM, ca restul Fazei 3a; nimic din `domain/vision/` (pur, testat) s-a atins.
- **Alternative discutate, nu implementate acum** (dacă GPU nu ar fi fost suficient): cuantizare
  INT8 la export (reduce costul real per cadru, nu doar mută treaba pe alt silicon) și/sau
  rezoluție de input mai mică (640→416/320, trade-off real de calitate pe obiecte mici).
- **Pe același branch/PR** (`feature/faza3a-iii-litert-masks`, PR #14, mergeuit pe `main`
  împreună cu măștile de segmentare).
- **Decizie luată cu utilizatorul (2026-09-11)**: rămânem pe YOLO11n-seg deocamdată, NU trecem la
  YOLO26 (succesorul Ultralytics, lansat ianuarie 2026, +3.7 mask AP și ~35% mai rapid pe CPU față
  de YOLO11n pe hârtie) — cercetare (nu presupunere) a găsit riscuri reale nerezolvate specifice
  combinației noastre (segmentare + TFLite/LiteRT + Android + GPU delegate): delegate-ul GPU
  eșuează pe Android cu modele YOLO26 exportate la TFLite (operatori nesuportați la LiteRT ~2.1,
  issue închis "not planned" de Ultralytics/LiteRT — ar pune în pericol exact accelerarea GPU de
  mai sus), modulul de proto-măști (`Proto26`) e arhitectural diferit (nu un swap simplu de
  fișier `.tflite`, ar cere reverificare empirică de la zero ca la bug-ul NCHW), plus bug-uri de
  export recente specifice segmentării (INT8, rezoluție mască). Motivare suplimentară: modelul
  COCO generic e oricum temporar (doar validare pipeline, Faza 4 îl înlocuiește cu modelul propriu
  antrenat pe cutii) — alegerea de arhitectură de bază are sens făcută atunci, nu acum pe un model
  ce va fi oricum aruncat.

### Faza 4a — pipeline de embeddings, validare tehnică (implementat, testat live pe device — 2026-09-11)

**Context**: Faza 4 (Recunoaștere & enrollment) e mare — utilizatorul lucrează prima dată cu
embeddings/metric learning, discuție educațională purtată înainte de plan (ce e un embedding, de
ce metric learning nu clasificator, cum se antrenează — ArcFace/triplet loss, transfer learning de
la un backbone pretrained, fezabil pe GPU propriu în ore nu zile — și de unde vin datele: seed
colectat manual vs. acumulare organică din enrollment-ul userilor). **Decizie comună**: NU
antrenăm nimic acum (nu există încă dataset propriu de cutii, ca la Faza 3a) — Faza 4a validează
DOAR pipeline-ul tehnic (crop → embedding → comparare) cu un model generic pretrained, exact
disciplina de scop de la 3a-ii. **Fără galerie Room, fără enrollment, fără legătură Nomenclator/
Treatment** — vin în Faza 4b, când persistarea unor embeddings etichetate chiar are sens.

- **Model: MediaPipe `ImageEmbedder`** (`com.google.mediapipe:tasks-vision:1.0.0`, versiune
  stabilă, NU LiteRT brut ca la YOLO) — API de nivel înalt (ca ML Kit) care gestionează singur
  preprocesarea, evită o repetare a saga-i NCHW/proto-layout de la Faza 3a-ii/iii. Model implicit
  `mobilenet_v3_small.tflite` (MobileNetV3-Small, ImageNet, generic — NU antrenat pe cutii),
  **comis în repo** (`app/src/main/assets/mobilenet_v3_small_embedder.tflite`, ~3.9MB, descărcat
  de la URL-ul oficial Google Storage, confirmat prin `curl -I`).
- **API confirmat cu `javap` real** (nu doar grep pe bytecode ca la explorarea inițială — lecție
  nouă de tehnică: `javap` era deja instalat local, cale completă
  `C:\Program Files\Java\jdk-17\bin\javap.exe`, mult mai fiabil decât grep pe stringuri din
  `.class` pt. semnături exacte de metode): `ImageEmbedder.createFromOptions` →
  `embed(MPImage): ImageEmbedderResult` → `.embeddingResult().embeddings()[0].floatEmbedding()`
  întoarce direct `float[]` (NU `Optional<FloatEmbedding>` cum presupusese prima variantă de cod —
  bug de compilare prins imediat de compilator, nu unul silențios de runtime ca la NCHW, categorie
  de risc mult mai mică).
- **`domain/recognition/CosineSimilarity.kt`** (nou pachet — mirror `domain/vision`/`domain/gs1`):
  `cosineSimilarity(FloatArray, FloatArray): Float`, pur, gestionează vector-zero (evită NaN). **6
  teste noi**, toate trec. MediaPipe are propriul `ImageEmbedder.cosineSimilarity(Embedding,
  Embedding)` static, dar NU folosit — ar aduce tipul vendor `Embedding` în domain, încalcă
  regula de puritate a stratului `domain` (ca `AuthSessionState` pt. Supabase).
- **`ui/vision/ImageEmbedderModel.kt`** (nou, glue Android): încearcă GPU, fallback grațios la
  CPU — mirror EXACT `YoloSegModel.createModel()` (Faza 3a-iii), pattern deja confirmat. Pe acest
  device: GPU a reușit direct.
- **`ui/vision/VisionScanScreen.kt`** (extins, UI de validare temporară — va fi înlocuită de
  fluxul real de enrollment în Faza 4b): apasă lung pe ecran = îngheață embedding-ul celei mai
  mari detecții curente ca "referință" (`State` local, NU persistat); banner sus arată
  similaritatea live față de referință. Embedding calculat o singură dată per cadru (doar pt. cea
  mai mare detecție, nu toate) — cost redus.
- **Bug real găsit + fixat prin testare live pe device**: prima încercare a dat similaritate doar
  ~60% între două obiecte similare (2 banane) — utilizatorul a semnalat, corect, că pare scăzut.
  **Nu era un bug de implementare** — explicat utilizatorului: un backbone ImageNet antrenat prin
  clasificare (nu metric learning) nu e optimizat explicit ca aceeași categorie să dea cosine
  similarity mare, doar să distingă categorii — 60% e tipic, nu o eroare. **Îmbunătățire aplicată,
  la cererea utilizatorului**: crop-ul trimis la embedding folosește acum masca de segmentare
  reală (Faza 3a-iii, `Detection.mask`) ca să elimine fundalul (pixeli din afara măștii → negru
  opac), nu doar dreptunghiul brut de încadrare — reutilizare directă a investiției din 3a-iii.
  `cropToBox`/`applyMask` (funcții private noi în `VisionScanScreen.kt`, aceeași tehnică de
  "întinde grid-ul mic al măștii peste dreptunghiul final" ca în `DetectionOverlay.maskBitmap`,
  dar pt. selecție de pixeli, nu tentă vizuală translucidă). **Confirmat pe device**: similaritate
  vizibil mai mare la obiecte similare, discriminarea (obiecte diferite → similaritate mică) s-a
  păstrat.
- **Fără teste instrumentate noi** — glue Android/MediaPipe, netestabil semnificativ în JVM, ca
  restul Fazei 3a/4a.
- **PR #15 mergeuit pe `main`** (2026-09-11), branch `feature/faza4a-embeddings-pipeline` șters
  (local + `origin`).

### Faza 4b — galerie locală + enrollment multi-view (implementat, testat live pe device — 2026-09-11)

**Scop**: userul poate înrola un medicament nou — capturează mai multe unghiuri ale cutiei, alege
manual produsul corect din Nomenclator (human-in-the-loop), embeddings-urile capturate se
salvează local, legate de acel Cod CIM. **Strict scriere** — nearest-neighbor la runtime
(recunoaștere efectivă + colorare contur) rămâne Faza 4c.

- **Decizii de design**: **un rând per captură, NU un vector mediat** (practică standard la
  galerii de embeddings — media poate estompa trăsături discriminative cu puține capturi;
  strategia de comparare la query rămâne decizie de Faza 4c). Captură **manuală** (buton explicit
  "Adaugă captură", userul rotește cutia între apăsări) — NU automat/temporizat. **Date STRICT
  locale, FĂRĂ sincronizare Supabase** — spre deosebire de `gtin_mappings` (fapt public de
  produs), embeddings-urile propriei cutii sunt informație health-adjacent. Fără galerie/listă de
  administrare în acest pas.
- **Bug real găsit + fixat prin testare live pe device — schimbare de design, nu doar cod**:
  prima variantă lega captura de o `Detection` (ca `VisionScanScreen`) — dar userul a semnalat că
  "acest model nu-mi selectează nicio cutie de medicament", confirmând empiric limitarea deja
  documentată din Faza 3a-ii (COCO n-are o clasă "cutie de medicamente") — butonul "Adaugă
  captură" rămânea permanent dezactivat pt. cazul de utilizare REAL al acestui ecran, nu un caz
  marginal. **Fix arhitectural**: `EnrollMedicationScreen` NU mai depinde deloc de `YoloSegModel`/
  `Detection` — ghidaj vizual static (dreptunghi alb centrat, 70%×50% din cadru) + crop central
  fix la captură (`centerCrop`, nou, fără nicio detecție), pattern comun la fluxuri "aliniază
  obiectul în cadru" (ca la scanere de coduri). Retestat, confirmat funcțional.
- **Domain (pur, testabil)**: `domain/recognition/EmbeddingSerialization.kt`
  (`FloatArray↔ByteArray`, `java.nio.ByteBuffer`), `domain/repository/
  EnrolledMedicationRepository.kt`, `domain/usecase/EnrollMedicationUseCase.kt` — pattern identic
  `ConfirmGtinMappingUseCase`. 7 teste noi (serializare + use-case), toate trec.
- **Data (Room)**: `EnrolledMedicationEntity` (`id, codCim, embedding: ByteArray, capturedAt`) —
  `ByteArray` mapează nativ la BLOB, fără TypeConverter. `PillProntoDatabase` v8→v9, **fără
  migrare Supabase** (deliberat — date health-adjacent). `EnrolledMedicationDaoTest` (instrumentat,
  3 teste, rulate pe device fizic din această sesiune) — toate trec.
- **UI**: `ui/vision/DetectionCrop.kt` (nou — `cropToBox`/`applyMask` promovate din
  `VisionScanScreen`, unde erau temporare din Faza 4a; nefolosite momentan, pregătite pt. Faza 4c
  când recunoașterea reală va lucra pe `Detection`-uri reale). `VisionScanScreen.kt` curățat —
  elimină UI-ul temporar de validare din 4a, revine strict la scopul 3a-iii. `ui/recognition/
  EnrollMedicationViewModel.kt` (Hilt, DOAR căutare Nomenclator + salvare — pattern
  `AssociateGtinViewModel`, 4 teste noi). `ui/recognition/EnrollMedicationScreen.kt` (2 pași:
  captură fără ViewModel — aceeași excepție documentată ca `VisionScanScreen`, apoi confirmare cu
  `EnrollMedicationViewModel`). Buton nou "Înrolare medicament (experimental)" în `AccountScreen`,
  necondiționat (date strict locale, fără concept de încredere).
- **Verificat direct în baza de date de pe device** (nu doar presupus din UI): `adb exec-out run-as
  com.pillpronto cat .../pillpronto.db` + `sqlite3` local (`platform-tools/sqlite3.exe`, găsit deja
  instalat) — confirmă 15 rânduri reale din 3 sesiuni de înrolare (2 pt. un produs, 1 pt. altul),
  embedding 4096 bytes (=1024 floats) per rând. Fără buton explicit "Salvează" — alegerea unei
  sugestii din listă E acțiunea de salvare (pattern identic `AssociateGtinScreen`) — confirmat
  clar de utilizator (textul de confirmare vizibil pe ecran).
- **PR #17 mergeuit pe `main`** (2026-09-11), branch `feature/faza4b-enrollment-gallery` șters
  (local + `origin`). **Notă**: `main` are acum o regulă de protecție GitHub (push direct
  respins) — orice actualizare, inclusiv doc-only, trece prin branch+PR.
- **`README.md` rescris ca document public** (PR #18, mergeuit) — fusese suprascris accidental cu
  textul lui `CLAUDE.md` într-o sesiune anterioară (necomis, descoperit + semnalat de utilizator).
  Conținut nou: ce face aplicația / cum / de ce (decizii cheie) + status condensat pe faze +
  build&rulare + roadmap — vezi `README.md` la rădăcina repo-ului.

### Faza 4c-i — recunoaștere runtime pe un singur obiect (implementat, mergeuit — 2026-09-18)

Model propriu de embeddings antrenat (MobileNetV3-Small + ArcFace, `scripts/train_medication_embedder.py`,
inițial 59 poze/8 medicamente, fundal unic) — înlocuiește complet modelul generic MediaPipe din
Faza 4a. `ui/vision/MedicationEmbedderModel.kt` (LiteRT brut), `domain/usecase/RecognizeMedicationUseCase.kt`
(nearest-neighbor + prag + marjă), `ui/recognition/RecognizeMedicationScreen`. **PR #21 mergeuit**
pe `main`. **FINDING critic, confirmat empiric**: modelul s-a "prins" de fundal, nu doar de
identitatea produsului (o cutie neînrolată dădea 81% similaritate falsă pe fundalul de antrenare,
doar ~40% pe fundal diferit) — cauza: antrenare pe un SINGUR fundal (decizie inițială greșită,
corectată ulterior). Reantrenat cu 115 poze/2 sesiuni foto (fundaluri diferite) — **background-
invarianța NU s-a rezolvat complet** (pe fundalul de înrolare >85%, pe fundal diferit <70%) — a dus
direct la decizia Fazei 4c-ii (detector propriu, nu doar augmentare de date).

### Faza 4c-ii — detector propriu de cutii de medicamente (clasă unică) + fix leak memorie +
lock orientare portret (implementat, testat live pe device — 2026-09-25, **NECOMIS**)

**Context**: augmentarea de fundal la reantrenarea embedder-ului n-a rezolvat background-invarianța.
Userul a cerut o metodă de detecție cu acuratețe reală, nu un hack (inspirat de un reel AI —
segmentare geotehnică, concluzie: pattern-ul UI "contur colorat + etichete ancorate" era deja
planul PillPronto, tehnica de segmentare pe sine nu se transferă). Decizie (plan mode, aprobat):
detector propriu, **o SINGURĂ clasă** ("cutie_medicament") — identitatea rămâne treaba
embeddings-urilor (Faza 4c-i), acesta face doar localizare. Rezolvă simultan background-invarianța
(mască reală elimină fundalul din crop, ca la Faza 4a) ȘI deblochează detecția multi-obiect reală
(COCO nu detecta deloc cutii de medicamente ca obiect).

- **`scripts/auto_annotate_boxes.py`** (nou) — adnotare AUTOMATĂ cu SAM (`ultralytics.SAM`,
  `mobile_sam.pt`), NU manuală, pe cele 115 poze existente (`Poze Antrenare Model/`, poze normale
  din galerie, FĂRĂ poziție cunoscută a unui dreptunghi-ghidaj). Prompt = **cutie centrală
  generoasă** (70%×70%), NU punct central — prompt de punct a păstrat doar 79/115 (SAM prindea des
  un detaliu, nu cutia întreagă); prompt de cutie: 114/115. Vizualizare de verificare reparată
  (contur LIME gros + fill cyan — fill roșu translucid era aproape invizibil pe cutii roz/roșii,
  majoritatea medicamentelor din set). Userul a verificat manual, șters 34 poze cu mască greșită →
  **80 poze finale**. Output YOLO-seg (`scripts/artifacts/box_dataset/`, 68 train/12 val).
- **`scripts/train_box_detector.py`** (nou) — fine-tune `yolo11n-seg.pt`, early-stop la 74/100
  epoci, **mAP50=0.995** pe val (umflat — val din aceleași 2 sesiuni foto ca train, aceeași lecție
  ca la embedder, nu o garanție de generalizare reală).
- **`scripts/convert_box_detector_tflite.py`** — **2 încercări de conversie**: (1) ONNX+`onnx2tf`
  local → `.tflite` rula perfect în Python dar **crăpa nativ (SIGSEGV) pe device** prin
  `CompiledModel` — cauză reală (găsită citind sursa Ultralytics instalată local, nu ghicit):
  Ultralytics 8.4+ NU mai folosește `onnx2tf` pt. `format="tflite"`, a trecut la `litert_torch`
  (fix-uri compatibilitate GPU delegate: int32 în loc de int64, evită GATHER_ND); (2) `litert_torch`
  însuși nu are build Windows (`litert-converter`, dependința reală de conversie — confirmat "No
  matching distribution" pe orice Python local) → **Colab** (`model.export(format="tflite")` pe
  `best.pt`, ~6MB), ca la modelul YOLO original. Layout de input DIFERIT față de încercarea onnx2tf:
  NCHW `[1,3,640,640]` (ca modelul COCO), NU NHWC — verificat programatic, nu presupus.
- **Integrare** (`YoloSegModel.kt`): `MODEL_ASSET_NAME`→`medication_box_detector.tflite`,
  `numClasses=1`, label nou `"cutie_medicament"` (înlocuiește `COCO_LABELS`/`CocoLabels.kt`, șters).
  `YoloOutputDecoder`/`MaskDecoder`/`DetectionOverlay` — neschimbate, deja generice. Model vechi
  `yolo11n_seg.tflite` (COCO, 11.8MB) șters din assets — înlocuit complet.
- **Bug real găsit + fixat, separat de model — scurgere de memorie nativă**: cameră deschisă
  continuu pe `VisionScanScreen` → aplicația devine tot mai lentă, crapă după câteva zeci de
  secunde/minute. Cauză: `com.google.ai.edge.litert.TensorBuffer` e `AutoCloseable` FĂRĂ finalizer
  (verificat cu `javap`) — `YoloSegModel.detect()` crea buffere noi la fiecare cadru, niciodată
  închise. Fix: `try/finally` cu `.close()` pe toate buffer-ele, în `YoloSegModel.detect()` ȘI
  `MedicationEmbedderModel.embed()` (același bug, mai puțin vizibil acolo). Retestat 2 minute
  cameră deschisă — confirmat, nu mai crapă.
- **Lock orientare portret** (cerut de user, ca Instagram): `android:screenOrientation="portrait"`
  pe `MainActivity` (`AndroidManifest.xml`) — o singură activitate, acoperă toată aplicația.
- **Acuratețe reală a detectorului — imperfectă, cauză cunoscută**: rateuri pe fundaluri noi,
  bounding box oscilează (2 laturi corecte, 2 întinse până la marginea ecranului) pe cutii bine
  încadrate, fals-pozitive pe fundal complex (linii de grid) — 80 poze din doar 2 sesiuni foto,
  fără exemple negative, exact tiparul deja cunoscut de la background-invarianța embedder-ului.
  OCR **nu** ajută (ar interveni după localizare, nu o rezolvă; deja eliminat la Faza 2b-ii pt.
  rată de succes prea mică). Userul a decis să amâne o nouă sesiune foto (fundaluri variate +
  poze FĂRĂ nicio cutie, exemple negative) pt. mai târziu — revizuiește modelul atunci.
- **Pipeline local nou, 2 venv-uri Python separate** (`scripts/.venv-train` Python 3.14,
  `scripts/.venv-tflite` Python 3.12 — vezi motivul detaliat în memoria de sesiune) — antrenare +
  export ONNX + SAM rulează pe 3.14; conversia `.tflite` a embedder-ului (`onnx2tf`, backbone
  simplu, fără problema de mai sus) rulează pe 3.12; conversia detectorului (cap YOLO) necesită
  Colab. Scripturi noi: `scripts/convert_medication_embedder_tflite.py` (conversie locală
  embedder), `scripts/auto_annotate_boxes.py`, `scripts/train_box_detector.py`,
  `scripts/convert_box_detector_tflite.py`.
- **PR #22 mergeuit pe `main`** (2026-09-25), branch `feature/faza4c-ii-box-detector` șters
  (local + `origin`).

### Faza 5 (parțial) — tracker multi-obiect Kalman + asociere stil ByteTrack (implementat, testat live — 2026-09-28)

**Context**: cutia detectată de Faza 4c-ii oscila cadru-cu-cadru pe device (contur corect vs.
contur cu 2 laturi întinse până la marginea ecranului). Propunerea inițială (netezire minimală,
EMA simplu) a fost respinsă explicit de user: din moment ce forma completă era deja în roadmap
("Faza 5: ByteTrack + netezire Kalman/low-pass"), a cerut implementarea COMPLETĂ de la această
bifurcație arhitecturală, nu un fix parțial care oricum ar fi fost înlocuit ulterior — decizie de
scop reținută ca preferință generală a userului pt. sesiuni viitoare (vezi memoria de proiect).

- `domain/vision/tracking/KalmanFilter1D.kt` (filtru Kalman 1D, viteză constantă) + `BoxTrack.kt`
  (4 filtre independente per track — cx/cy/width/height, NU model SORT 7D corelat, simplificare
  bloc-diagonală deliberată, evită inversare de matrici generale) + `MultiObjectTracker.kt`
  (asociere în 2 etape: detecții de prag înalt ≥0.5 întâi, prag jos 0.1-0.5 doar recuperează
  track-uri existente apropiate de poziția prezisă Kalman — ideea ByteTrack). Track tentativ →
  confirmat după `DEFAULT_MIN_HITS_TO_CONFIRM` potriviri, șters după `DEFAULT_MAX_MISSED_FRAMES`
  (5) rateuri. Masca nu se netezește explicit — `DetectionOverlay` oricum întinde grid-ul măștii
  peste `box` la randare, un box Kalman-netezit dă automat un overlay stabil.
- `Detection.trackId: Int?` (nou), `iou()` din `NonMaxSuppression.kt` devenit `internal`
  (reutilizat de tracker), `YoloSegModel.kt` trimite prag de încredere 0.1 (nu 0.4) la decodor —
  filtrarea vizibilă e acum treaba tracker-ului (doar track-uri confirmate), nu a decodorului.
  `VisionScanScreen.kt` — un `MultiObjectTracker` per intrare pe ecran. 15 teste noi, toate trec.
- **FINDING real, cu screenshot de pe device**: pe fundal complex (hartă cu linii de grid/contur
  de țară) + cutie rotită puternic (~30-40°), detectorul a produs 2 track-uri confirmate simultan
  — unul cu box corect orizontal dar mult prea înalt (regresie confuzată de liniile hărții), unul
  fals-pozitiv pe altă zonă a hărții. Confirmă diagnosticul deja cunoscut (dataset mic/omogen, doar
  mese simple, rotații limitate) — dovadă concretă pt. ghidajul viitoarei sesiuni foto (trebuie și
  fundaluri complexe/cu model, nu doar variate generic, plus rotații mai pronunțate).
- **Mitigare rapidă aplicată** (fără reantrenare): `DEFAULT_MIN_HITS_TO_CONFIRM` crescut de la 2 la
  **5** — un fals-pozitiv trebuie re-propus de model 5 cadre consecutive, nu doar 2, ca să apară
  vizual. Testele actualizate să folosească constanta dinamic, nu numere hardcodate.
- **PR #23 mergeuit pe `main`** (2026-09-29, confirmat la începutul sesiunii următoare).
  **Retestare 2026-09-29 pe scena cu harta**: pragul=5 NU a rezolvat problema de fond — userul a
  retestat inclusiv pe fundal NETED (cearșaf), nu doar hartă, și bounding box-ul tot iese imprecis
  (extins mult peste marginile reale ale cutiei). Confirmă diagnosticul: **nu e problemă de fundal
  complex specific, e dataset-ul mic (80 poze/2 sesiuni foto)** — orice tuning suplimentar de prag e
  inutil până la o sesiune foto nouă (userul nu a obținut-o încă la finalul acestei sesiuni).

### Faza 5-0/5a/5b — rezoluție analiză + colorare contur după status doză + panou AR 2D (implementat, testat live, mergeuit — 2026-09-29)

**Context**: userul a cerut planul complet pentru restul Fazei 5 (plan mode, agent Explore de
research înainte de plan). Confirmat cu userul: **5c (ancore ARCore) rămâne DOAR proiectată**
(risc real necunoscut — integrare CameraX+ARCore netrivială, suport device neconfirmat),
implementare separată într-o sesiune viitoare dedicată. **PR #28 mergeuit.**

- **5-0**: `ImageAnalysis` (`ui/vision/CameraPreview.kt`) primește acum `ResolutionSelector`
  explicit (1280×960, `FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER`) — înainte CameraX alegea un
  implicit intern nedeliberat (API confirmat cu `javap` pe `camera-core-1.6.2-api.jar` înainte de
  scris cod, fără dependență nouă).
- **5a — prima legătură reală recunoaștere↔tracker**: `Detection.trackId` (exista deja din Faza 5
  partial, niciodată folosit până acum) + crop mascat (`cropToBox`/`applyMask`, scrise în Faza 4b,
  **zero apelanți până acum**) → `MedicationEmbedderModel.embed` → `RecognizeMedicationUseCase` →
  `codCim` → use-case nou `domain/usecase/ResolveDoseStatusForCodCimUseCase.kt` (codCim →
  tratament activ → doza cea mai apropiată de-acum din azi → `DoseStatus` + `isDoseActionable`) →
  `ui/vision/DoseStatusColor.kt` (TAKEN→verde, MISSED/SKIPPED→roșu — SKIPPED n-are culoare proprie
  în spec, PENDING+actionabil→portocaliu, orice altceva→gri). `DetectionOverlay` colorează acum
  masca+conturul per `trackId` (`colorByTrackId: Map<Int, Color>`), nu mai e gri fix. Recunoaștere
  rulată O SINGURĂ DATĂ per track confirmat nou (nu la fiecare cadru — cost de inferență).
- **5b — panou AR 2D**: `ui/vision/DoseInfoPanel.kt` (nume medicament + status) — **NU ARCore**,
  doar poziția 2D curentă a track-ului pe ecran (`mapBoxToScreen`, extrasă din `DetectionOverlay`
  în `ui/vision/DetectionBoxMapper.kt`, reutilizată de ambele). Buton show/hide global.
  - **Bug real găsit + fixat la testarea pe device**: textul ieșea trunchiat/complet în afara
    ecranului când cutia era aproape de margine (ancoră fixă = colț sus-dreapta al cutiei, fără
    clamp). Fix: `onSizeChanged` măsoară panoul real, flip la stânga cutiei dacă ancora dreapta ar
    ieși din ecran, apoi `coerceIn` final pe ambele axe — panoul rămâne ÎNTOTDEAUNA complet vizibil.
- **`VisionScanViewModel`** (nou, Hilt) — primul ViewModel al acestui ecran (înainte Composable
  simplu), doar punte spre use-case-urile de recunoaștere+status.
- **Confirmat de user la testare live**: recunoașterea funcționează (limitată de nivelul de
  antrenare al modelului, așteptat), verde și portocaliu confirmate corect corelate cu statusul
  din „Azi" (roșu neconfirmat, nicio doză ratată în timpul testării), panoul cu ancoră dinamică
  confirmat că nu mai iese trunchiat, show/hide funcțional.
- **Design 5c (ARCore) complet, doar proiectat, NU implementat** — vezi memoria de proiect
  (fișierul de plan din sesiune a fost suprascris ulterior de planul 1.5f/1.5g, rezumatul complet
  al design-ului 5c a fost mutat în memorie înainte de suprascriere).

### Switch limbă RO/EN (implementat, testat live, mergeuit — 2026-09-29)

Backlog 8a rezolvat. `app/src/main/res/values-en/strings.xml` (216 chei, paritate 1:1 verificată
prin `diff` pe numele cheilor — verificare repetată la fiecare string nou adăugat de-atunci).
`core/localization/AppLocale.kt` (nou) — **decizie cheie**: NU `AppCompatDelegate` (ar cere fie
`AppCompatActivity`, risc de conflict de temă cu Material3 Compose, fie o dependență nouă
nefolosită altundeva) — implementare manuală pe 2 căi: API nativ `LocaleManager` pe Android 13+
(sincronizat cu Setări sistem, sistemul recreează Activity automat); `SharedPreferences` +
`Configuration` override prin `attachBaseContext` (Application + MainActivity) pe API 26-32, cu
`recreate()` explicit din UI. Selector Sistem/Română/English în ecranul „Cont", vizibil
necondiționat. `PillProntoApp.attachBaseContext` acoperă și notificările din Workers/
BroadcastReceivers (`applicationContext`, nu doar Activity). **PR #24 mergeuit**, testat live de
user.

### Verificare migrări Supabase — toate 0001-0012 confirmate rulate (2026-09-29)

`supabase/migrations/0013_verify_migrations.sql` (nou, read-only, doar `SELECT`, sigur de rulat
oricând) — inspectează catalogul Postgres (tabele/coloane/funcții/indecși/politici) pt. semnătura
exactă a fiecărei migrări, raportează true/false per migrare. Userul l-a rulat — **toate 12
rânduri au ieșit `true`**. **PR #25 mergeuit.** Închide definitiv itemul de backlog „confirmare
migrări 0003-0007" din 8b (mai jos).

### Bugfix critic — sincronizarea 1.5c nu funcționase NICIODATĂ pe niciun cont (găsit + fixat — 2026-09-29)

Descoperit prin testarea explicită a sync-ului 1.5c (cerută după verificarea migrărilor, niciodată
făcută separat până acum, deja notată ca "neverificat" în backlog). Userul a adăugat un tratament,
confirmat o doză — local funcționa perfect, dar `treatments`/`dose_logs`/`audit_log` erau complet
GOALE în Supabase, pe orice cont de test din tot istoricul proiectului.

**Root cause confirmat empiric** (nu doar teoretic): `patient_profiles.id` (UUID local,
`LocalPatientProfileProvider`) se leagă de contul Supabase O SINGURĂ DATĂ, la
`ProfileRepositoryImpl.completeOnboarding` — niciodată re-verificat după aceea. UUID-ul local
curent al device-ului (extras cu `adb shell run-as com.pillpronto cat
shared_prefs/pillpronto_identity.xml`, tehnică nouă reutilizabilă — necesită
`MSYS_NO_PATHCONV=1` în Git Bash) nu avea niciun rând în `patient_profiles` — deși existau 4
rânduri legate de conturi de test ANTERIOARE (UUID-uri locale diferite). Orice push de
tratament/doză cădea silențios pe RLS (`is_patient_profile_owner`), `runCatching` din
`SyncManager` înghițea eroarea fără urmă.

**Fix** (`domain/repository/ProfileRepository.kt` + `data/repository/ProfileRepositoryImpl.kt` +
`data/sync/SyncManager.kt`): `ensurePatientProfileLinked(userId, patientProfileId, displayName)` —
`INSERT ... ON CONFLICT (id) DO NOTHING` (`ignoreDuplicates=true` pe `UpsertRequestBuilder` din
postgrest-kt, verificat cu `javap`, NU presupus), apelat la ÎNCEPUTUL fiecărui `SyncManager.sync()`,
nu doar la onboarding — se auto-repară dacă legătura lipsește. Deliberat NU upsert normal (ar
suprascrie) — dacă UUID-ul local ar coincide vreodată cu al altui cont (scenariul SEPARAT deja din
backlog 8a, schimbare de cont pe același telefon), fix-ul NU îl rezolvă și NU îl agravează. **PR
#26 mergeuit, confirmat funcțional live** (patient_profiles + treatments + dose_logs au început să
primească rânduri reale).

**Rămâne un item SEPARAT, încă deschis**: dacă UUID-ul local ar coincide cu al unui cont Supabase
DIFERIT deja existent (schimbare de cont pe același telefon), `ensurePatientProfileLinked` corect
NU face nimic (design defensiv) — dar userul tot ar vedea o eroare de sincronizare fără mesaj clar
în acel caz specific (vezi backlog 8a).

### 2 fix-uri UX găsite prin testare live (implementate, mergeuite — 2026-09-29, PR #27)

1. **Card de tratament** (tab Tratamente) avea DOAR swipe-to-delete, fără niciun indiciu vizual pe
   starea de repaus — `IconButton(Delete)` adăugat pe dreapta cardului, lângă swipe (ambele deschid
   același dialog de confirmare).
2. **Bug real separat**: confirmarea/omiterea unei doze din „Azi" ÎNAINTE de ora programată nu anula
   alarma exactă — reminder-ul tot suna la ora respectivă deși userul răspunsese deja. Fix:
   `LogDoseUseCase` apelează acum `ReminderSync.cancelDose(doseId)` (metodă nouă în interfață,
   `ReminderCoordinator` o implementează ca passthrough la `ReminderScheduler.cancelDose`, deja
   existent) după orice status final — centralizat în use-case, acoperă toate căile de apel.

### Faza 1.5f (trail de audit) + 1.5g (teste RLS adversariale) — implementate, NECONFIRMATE (PR #29 draft, 2026-09-29)

Plan complet (plan mode, agent Explore de research înainte). Scop confirmat cu userul: **1.5f =
doar trail-ul de audit** — consimțământ explicit la creare cont + flux de ștergere cont/date rămân
backlog separat.

- **Bug real de securitate găsit prin research, nu testare** — `audit_log_insert` (0002) nu
  verifica deloc că `patient_profile_id` corespunde unei legături reale a actorului: orice user
  autentificat putea insera un rând de audit FABRICAT pentru orice pacient. Fix:
  `supabase/migrations/0014_audit_log_insert_requires_link.sql` — strânge politica, refolosind
  `has_accepted_link` (funcție SECURITY DEFINER deja existentă din 0004, nicio funcție nouă).
- **Scriere**: `AuditLogRepository`/`Impl` (pattern `LinkRepositoryImpl`) +
  `RecordDataAccessUseCase` (fire-and-forget, `runCatching`) — apelat explicit DOAR din
  `PatientDetailViewModel.load()` și `MyPatientsViewModel.refresh()` (deschidere umană de ecran),
  NU din `LinkedPatientDataRepositoryImpl` (repository comun cu `CaregiverAlertWorker`, polling de
  fundal la 30 min — NU o "vizualizare" GDPR/UX, ar inunda audit log-ul).
- **Citire + ecran nou**: `GetAuditLogUseCase`, `ui/audit/AuditLogScreen.kt`+`AuditLogViewModel.kt`
  (schelet identic `ManageAccessScreen.kt`), buton nou „Cine îmi vede datele" în `AccountScreen`
  (ramura `AccountRole.PATIENT`).
- **1.5g**: `supabase/tests/rls_adversarial_test.sql` (pgTAP, NU migrare — fișier separat,
  re-rulabil oricând, NU în `supabase/migrations/`). 8 teste (4 control pozitiv + 4 adversariale:
  legătură revocată/pending nu vede tratamentele, revocat nu poate scrie, insert de audit fabricat
  respins — verifică direct 0014, Pacient nu vede audit-ul altui pacient). Tot scriptul într-o
  singură tranzacție cu `ROLLBACK` explicit — nu lasă nimic în DB. UUID-uri sintetice verificate
  manual ca hex valide (am prins + corectat o greșeală de format înainte de commit — `p`/`t` nu
  sunt cifre hex valide).
- **Teste noi**: `RecordDataAccessUseCaseTest`, `GetAuditLogUseCaseTest`, `FakeAuditLogRepository`
  + assertions noi în `PatientDetailViewModelTest`/`MyPatientsViewModelTest` — toate trec local.
- **NECONFIRMAT** — PR #29 rămâne DRAFT, nemergeuit. Nimic din testarea live (app + rularea
  scriptului pgTAP în SQL Editor) nu s-a făcut încă. **Sesiunea viitoare începe aici.**

### Faza 4e — fix crop enrolment/recunoaștere + self-healing la update de model + capturi ghidate (implementat, testat live pe device — 2026-12-22, NECOMIS)

**Context**: după retrenarea detectorului (Faza 4d), un medicament REAL deja înrolat apărea
gri/neidentificat la recunoaștere, deși detectorul însuși funcționa corect (cutia de ciocolată,
testată tot atunci, arăta corect gri = neidentificat). **Diagnostic confirmat prin citire directă
de cod** (nu presupunere): `EnrollMedicationScreen.kt`/`RecognizeMedicationScreen.kt` foloseau
amândouă un `centerCrop` static (dreptunghi fix, fundal inclus) — motivarea de atunci era corectă
("COCO generic n-are clasă cutie de medicamente"), dar devenise stale din Faza 4c-ii încoace
(`YoloSegModel` folosește detectorul PROPRIU). `VisionScanScreen` (Faza 5a) folosea deja
`detect()→cropToBox()` (crop strâns, fundal mascat) — crop larg la înrolare + crop strâns la
recunoaștere = embeddings prea diferite ca să treacă pragul de similaritate (embedder-ul e deja
documentat sensibil la fundal, Faza 4c-i).

Userul a cerut, pe lângă fix-ul de crop, ca arhitectura să evite reînrolarea manuală la orice
actualizare viitoare de model (detector ȘI/SAU embedder) — atât pt. useri obișnuiți cât și pt.
contribuitori de încredere cu zeci de medicamente înrolate.

- **Self-healing la actualizări de model**: `EnrolledMedicationEntity` capătă `sourceImage:
  ByteArray` (cadrul BRUT JPEG, pre-detecție — același bitmap trimis la `detect()`) +
  `pipelineVersion: Int` (`PillProntoDatabase` v10→v11). `domain/recognition/
  RecognitionPipelineVersion.CURRENT` — constantă bump-uită de developer la fiecare model nou.
  `ReembedStaleEnrollmentsWorker` (`data/work/`, pattern `GtinMappingSeedImportWorker`, dar
  `ExistingWorkPolicy.REPLACE` nu `KEEP` — trebuie să reușească garantat) rulează la fiecare
  pornire, găsește rândurile cu versiune veche, re-rulează pipeline-ul COMPLET (detect→alege cea
  mai bună detecție→crop+mască→embed) pe cadrul brut stocat, suprascrie embedding-ul+versiunea —
  FĂRĂ nicio acțiune a userului. Stocarea cadrului BRUT (nu doar crop-ul) înseamnă adaptare
  automată și la viitoare îmbunătățiri ale DETECTORULUI, nu doar ale embedder-ului.
- **Mutare pachet** (mecanică, fără schimbare de logică): `YoloSegModel.kt`/
  `MedicationEmbedderModel.kt`/`DetectionCrop.kt` din `ui/vision/` → `data/vision/` — noul Worker
  (`data/`) nu putea importa din `ui/` fără a inversa regula arhitecturală documentată (secțiunea
  4). Noi: `domain/vision/DetectionSelection.kt` (`pickBestDetection`, alege scorul maxim —
  `EnrollMedicationScreen`/`RecognizeMedicationScreen`/`ReembedStaleEnrollmentsProcessor` nu
  aveau niciun helper pt. "alege UN obiect dintr-o listă de detecții", spre deosebire de
  `VisionScanScreen` care procesează toate detecțiile urmărite).
- **Redesign capturi la înrolare, inspirat de fluxuri KYC bancare** (cerut explicit de user,
  fundamentat cu cercetare nouă înainte de implementare — `note_studiu_lucrari.md` #92-94,
  consolidat în `plan_consolidare_research.md` secțiunea A.1 și `bibliografie_research.md`
  Partea II secțiunea K): `EnrollMedicationScreen` trece de la "un buton apăsat liber de N ori,
  la orice unghi" la o secvență GHIDATĂ de 4 pași (aliniere + 3 rotații), cu AUTO-CAPTURE
  declanșat de un "stability gate" (`domain/vision/DetectionStability.kt` — `updateStability`/
  `isHeldFor`, prag de mișcare susținut 500ms) adaptat de la un ghidaj mobil de capturi din
  literatură (#92, Zhang et al. — acolo telefonul se mișcă în jurul unui obiect static, aici
  CUTIA se mișcă în mână, deci gate-ul urmărește stabilitatea cutiei DETECTATE, nu IMU). Prag
  ieftin de claritate (`data/vision/ImageQuality.kt::isSharpEnough`, varianta gradientului
  orizontal pe o grilă mică, fără dependență nouă) respinge cadre vizibil neclare. Buton manual de
  rezervă per pas, pt. robustețe dacă detectorul nu prinde cutia pe un fundal/lumină dificilă.
  Deliberat FĂRĂ nicio normalizare de unghi post-captură — a doua lucrare citită (#93, Norman &
  Farid) a confirmat din direcție independentă că o corecție algoritmică de unghi DUPĂ captură
  înrăutățește recunoașterea biometrică, nu o îmbunătățește — corectitudinea vine din ghidaj, nu
  din reparare ulterioară. A treia lucrare investigată (#94) a fost RESPINSĂ explicit (răspunde
  la o întrebare diferită — potrivire shot-count la meta-learning, nu la galerie pe embedder
  deja antrenat/înghețat) — practica existentă (3-5 capturi) rămâne nemodificată.
- **Bug real găsit + fixat în aceeași sesiune, separat de fix-ul de crop**: `MedicationEmbedderModel`
  eșua CONSISTENT la compilare GPU (`LiteRtException: Failed to compile model`, reprodus de 2 ori,
  fallback grațios la CPU deja funcțional — nu un crash), în timp ce `YoloSegModel` compila GPU
  fără probleme imediat alături. Cauză confirmată: `EmbeddingNet.forward()`
  (`scripts/train_medication_embedder.py`) se termină cu `nn.functional.normalize(x, p=2, dim=1)`
  — acel L2-normalize bagă în graful ONNX/TFLite un pattern (reduce-sum→rsqrt→div) pe care
  delegate-ul GPU LiteRT nu-l compilează, spre deosebire de graful detectorului (fără acest op).
  **Fix fără reantrenare**: `domain/recognition/CosineSimilarity.kt` împarte deja explicit la
  `sqrt(normA)*sqrt(normB)` pt. ambii vectori — e invariant la scară, deci rezultatul de
  similaritate e identic indiferent dacă embedding-ul e normalizat în model sau nu. `EmbeddingNetRawExport`
  (wrapper NOU, DOAR pt. export — `EmbeddingNet.forward()` folosit la antrenare rămâne neschimbat)
  omite normalize-ul final; `export_medication_embedder_onnx.py` exportă prin acest wrapper;
  reconversie locală `.venv-tflite`/`onnx2tf` (confirmată, NU Colab pt. acest model) → dimensiune
  embedding neschimbată (128), doar nenormalizat. `medication_embedder_float32.tflite` înlocuit în
  assets.
- **Validare REALĂ (nu simulată) a arhitecturii self-healing**: bump `RecognitionPipelineVersion.CURRENT`
  1→2 (exact scenariul "embedder nou livrat"), reinstalare FĂRĂ a șterge datele aplicației. La
  următoarea pornire, `ReembedStaleEnrollmentsWorker` a găsit și re-procesat toate cele 8 capturi
  deja înrolate (din 2 sesiuni anterioare de testare) — confirmat prin inspecție directă SQLite pe
  device (`adb exec-out run-as com.pillpronto cat databases/pillpronto.db` + `sqlite3` local,
  tehnica deja stabilă în proiect): toate 8 rânduri `pipelineVersion = 2`, `embedding` 512 bytes
  (=128 floats, dimensiune neschimbată), `sourceImage` 175-225KB (cadre reale, nu goale) — **FĂRĂ
  nicio acțiune a userului, fără „Șterge galeria locală", fără reînrolare**. Recunoaștere retestată
  după re-embedding automat — confirmă match corect (82% similaritate) pe medicamentul înrolat.
- **FINDING nou, separat — confirmă empiric un risc deja documentat (Faza 4d, "Pas 0")**: aceeași
  sesiune de retestare a arătat cutia de ciocolată (neînrolată) oscilând 66% ("necunoscut",
  corect) / 70% ("recunoscut" ca medicamentul înrolat, GREȘIT) — exact pe muchia
  `SIMILARITY_THRESHOLD = 0.7f`. Cu un singur medicament înrolat, `SIMILARITY_MARGIN` nu oferă
  nicio protecție reală (fără al 2-lea candidat de comparat). **Userul a decis explicit să NU
  abordeze asta azi** — rămâne backlog „Faza 4d, Pas 0", sesiune dedicată viitoare (vezi secțiunea
  8b, deja prioritate maximă acolo).
- **Verificare**: `./gradlew testDebugUnitTest` + `./gradlew assembleDebug` — ambele trec curat.
  Teste noi: `DetectionSelectionTest`, `DetectionStabilityTest` (pure, domain/vision),
  `EnrolledMedicationDaoTest` extins (instrumentat, `updateEmbedding` round-trip). Teste
  existente actualizate pt. noile semnături (`EnrollMedicationUseCaseTest`,
  `EnrollMedicationViewModelTest`, `FakeEnrolledMedicationRepository` — `savedSourceImages`
  separat de `saved`, ca `RecognizeMedicationUseCaseTest`/`ClearEnrolledMedicationsUseCaseTest`
  să nu fie atinse, scriu direct în `saved` ocolind `save()`).
- **MERGEUIT pe `main`** (PR #35, commit `2e6cd51`, 2026-12-22, branch
  `feature/faza4e-reenrollment-self-healing` șters local+origin) — bundle-uit împreună cu Faza 4d
  (detectorul retrenat pe dataset extins, deja gata necomis din sesiunea anterioară). Cercetarea
  nouă (#92-94) e deja scrisă în
  `note_studiu_lucrari.md`/`plan_consolidare_research.md`/`bibliografie_research.md`/`thesis.bib`.

### Faza 4d, Pas 0 — hardening recunoaștere împotriva fals-pozitivelor (implementat, testat live pe device — 2026-12-22)

**Context**: fix-ul de crop din Faza 4e a reparat o cauză reală, dar testarea live a scos la
iveală riscul deja flagat teoretic în backlog — un obiect NEÎNROLAT (cutie de ciocolată) a dat
66%/70% pe rând, exact pe muchia `SIMILARITY_THRESHOLD=0.7f`. Cu un singur medicament înrolat,
`SIMILARITY_MARGIN` nu oferea nicio protecție reală (fără al 2-lea candidat de comparat).

- **CL2N (centrare înainte de similaritate cosine)** — `domain/recognition/EmbeddingCentering.kt`
  (`FloatArray.centered(mean: FloatArray?)`, no-op pe `null`) + `domain/recognition/
  EmbeddingCentroid.kt` (`MEAN`, centroid FIX calculat O SINGURĂ DATĂ offline din setul de
  antrenare al embedder-ului — NU din galeria de înrolare, care ar fi aproape degenerată cu
  1-10 clase, vezi `plan_consolidare_research.md` secțiunea C pt. motivare). `scripts/
  compute_embedding_mean.py` (nou) rulează `EmbeddingNetRawExport` (graful fără L2-normalize,
  Faza 4e) peste `Poze Antrenare Model/`, 143 poze — rezultat lipit direct în `EmbeddingCentroid.MEAN`.
- **Prag adaptiv per-medicament** (Swiss DINO #5, reconfirmat independent de ANCHOR #95) —
  `RecognizeMedicationUseCase.kt` rescris: `RankedCandidate(codCim, similarity, threshold)`,
  `adaptiveThreshold()` calculează percentila 5 pe similaritățile PERECHE dintre capturile proprii
  ale unui medicament, `threshold = max(SIMILARITY_THRESHOLD, percentila5)` — niciodată mai slab
  decât pragul fix. Cu <2 capturi, cade pe fallback-ul 0.7 (identic cu azi, verificat că toate
  cele 5 teste EXISTENTE trec neschimbate).
- **Agregare pe multiple cadre** (VeriMedi #49) la punctul REAL de recunoaștere live
  (`VisionScanScreen`/`VisionScanViewModel`, Faza 5a) — `dispatchedTrackIds` (o singură inferență
  per track, niciodată reverificată) înlocuit cu `trackSampleCount`/`trackLastSampleAtMs`/
  `trackSamplesCache`: până la 3 eșantioane independente (spațiate 400ms) per track confirmat,
  `VisionScanViewModel.finalizeResults()` (pur, testabil) cere vot-majoritar 2/3 pe codCim înainte
  de a coloriza definitiv un contur.
- **Scoase explicit din scop**: calibrare pe crop-uri de fundal gol (#10 — cere date care nu
  există încă) și re-rank contextual cu `isDoseActionable` (#7 — ajută doar la ambiguitate ÎNTRE
  medicamente înrolate, nu la cazul "un medicament vs. obiect neînrolat").
- **Bug real de tip găsit + fixat la compilare** (nu la testare live): `maxOf(SIMILARITY_THRESHOLD,
  percentile5)` nu compila — `percentile5` ieșea `Double` (interpolare cu `SELF_CONSISTENCY_PERCENTILE`,
  o constantă `Double`), nu `Float`; fix: conversie explicită la `Float` înainte de `maxOf`.
- **Decizie de design găsită necesară abia la compilare**: un parametru `centroid` injectat prin
  Hilt în constructorul `RecognizeMedicationUseCase` (ca testele să poată trece `null`) a EȘUAT la
  compilare — Dagger/Hilt NU folosește valoarea implicită Kotlin pt. un parametru fără binding
  explicit (`[Dagger/MissingBinding] float[] cannot be provided`), contrar presupunerii inițiale.
  Fix: `EmbeddingCentroid.MEAN` rămâne citit direct (fără parametru de constructor, zero risc
  Hilt) — testele folosesc în schimb un helper `vec(vararg values)` care construiește
  `EmbeddingCentroid.MEAN + values` (padat): după centrare, rezultatul e matematic IDENTIC cu
  vectorii mici originali (`floatArrayOf(1f, 0f)` etc.), independent de valorile reale ale
  centroidului — testele rămân robuste la o viitoare retrenare a embedder-ului.
- **Testare live pe device, 2026-12-22**:
  - Cutia de ciocolată (neînrolată): similaritate acum **44-56%** pe mai multe scanări — clar sub
    orice prag posibil (înainte: 66-70%, chiar deasupra pragului fix o dată din câteva). Direcție
    confirmată: riscul de fals-pozitiv s-a redus semnificativ.
  - Primul medicament înrolat (4 capturi dintr-o singură sesiune ghidată): similaritate
    **64-86%**, uneori SUB propriul prag adaptiv (fals-negativ ocazional — contur gri în loc de
    colorat). Cauză probabilă: cele 4 capturi au ieșit prea asemănătoare între ele (puțină rotație
    reală în timpul sesiunii de înrolare), deci percentila 5 (statistică din doar 6 perechi) a
    ieșit artificial de strictă.
  - Al doilea medicament înrolat (sesiune separată): similaritate **91-96%**, consistent peste
    prag — recunoaștere fiabilă.
  - **Decizie explicită a userului**: tradeoff-ul acceptat ca atare (gri ocazional pe medicamentul
    1 < culoare greșită pe un obiect necunoscut) — NU s-a ajustat formula pragului acum. Userul a
    întrebat dacă o a doua sesiune de înrolare (capturi suplimentare, condiții diferite) ar
    îmbunătăți situația — răspuns: DA, probabil (mai multe perechi = percentilă mai robustă, mai
    puțin sensibilă la o sesiune unică prea omogenă) — recomandat ca prim pas, înainte de orice
    ajustare de cod. Nereîncercat încă în această sesiune.
- **Verificare**: `./gradlew testDebugUnitTest` + `./gradlew assembleDebug` — ambele trec curat.
  Teste noi: `EmbeddingCenteringTest`, `VisionScanViewModelTest` (`finalizeResults`), 4 teste noi
  în `RecognizeMedicationUseCaseTest` (fallback n<2, prag ridicat de capturi strânse, query
  adevărat tot trece, floor păstrat la capturi răspândite) — toate verificate manual matematic
  înainte de rulare (nu doar presupuse).

---

## 8. CE URMEAZĂ — TODO

### 8a. Backlog (mic, neplanificat pe fază)
- **Switch limbă RO/EN** — ✅ **implementat, testat live, mergeuit (PR #24)**, vezi secțiunea 7.
- **`LocalPatientProfileProvider` — un singur UUID local per instalare, nu per cont Supabase**
  (vezi „Bug-uri semnificative", punctul 6, secțiunea 7). **Parțial atins** de bugfix-ul sync din
  2026-09-29 (`ensurePatientProfileLinked`, secțiunea 7) — acela rezolvă cazul "legătura lipsește
  complet" (UUID regenerat, nicio legătură niciodată creată), dar NU cazul "owner mismatch" (UUID
  local ar coincide cu al altui cont deja existent) — acela rămâne exact ca înainte: RLS blochează
  corect (`42501`), dar userul vede o eroare brută, nu un mesaj clar. Fix posibil neschimbat: la
  conflict de tip owner mismatch, regenerează UUID-ul local și reîncearcă automat.

### 8b. Roadmap faze următoare
- **Faza 1.5 — Conturi & Roluri:** ✅ **complet implementată, merge-uită pe `main` (PR #1-#8),
  testată live pe device fizic** — vezi secțiunea 7 pentru detalii complete pe sub-fază.
  - **Migrări 0001-0012**: ✅ **toate confirmate rulate** (script `0013_verify_migrations.sql`,
    2026-09-29) — nu mai e item deschis.
  - **1.5c (sync propriu-zis al Pacientului)**: ✅ **confirmat funcțional** — dar abia după ce
    testarea a găsit un bug critic (sync-ul nu funcționase NICIODATĂ pe niciun cont), fixat PR #26
    (2026-09-29) — vezi secțiunea 7.
  - **1.5f (trail de audit) + 1.5g (teste RLS adversariale)**: ⏳ **implementate, PR #29 DRAFT,
    NECONFIRMAT** (2026-09-29) — testare live (app + script pgTAP în SQL Editor) rămasă pentru
    sesiunea următoare, vezi secțiunea 7. Consimțământ explicit + ștergere cont/date rămân
    backlog separat (decizie de scop, nu parte din 1.5f).
  - **Profil dependent** (pacient vârstnic fără cont propriu) — amânat explicit din 1.5d, cere
    suport multi-profil local în Room (schimbare majoră de arhitectură). Rămâne neatins.
  - **Sau trecem la Faza 6** (Chatbot RAG) — Faza 1.5 e considerată suficient de matură funcțional
    odată ce PR #29 e confirmat+mergeuit; profilul dependent rămâne backlog opțional, nu blocant.
- **Faza 2a — Import Nomenclator + căutare/asociere:** ✅ **complet implementată, mergeuită pe
  `main` (PR #10)**, migrările `0008`/`0009` rulate — vezi secțiunea 7.
- **Faza 2b-i — Scanare GS1 DataMatrix + catalog `gtin_mappings`:** ✅ **complet implementată,
  mergeuită pe `main` (PR #11), migrările `0010`/`0011`/`0012` rulate, cont marcat contribuitor de
  încredere, push+pull pe catalogul comun + afișare expirare testate live pe device** — vezi
  secțiunea 7.
- **Faza 2b-ii — OCR fallback:** ❌ **implementată, testată live, apoi ELIMINATĂ** — rată de succes
  prea scăzută în practică (vezi secțiunea 7). Rămân doar scanare cod + introducere manuală
  (cu fallback fuzzy) ca metode de identificare la această etapă.
- **Faza 3a-i — CameraX feed live + permisiune:** ✅ **complet implementată, mergeuită pe `main`**
  (PR #12) — vezi secțiunea 7.
- **Faza 3a-ii — model LiteRT (YOLO-seg) + decodare cutii + overlay:** ✅ **implementată, testată
  live pe device, confirmată funcțională, mergeuită pe `main` (PR #13)** (bug real NCHW vs. NHWC
  găsit + fixat — vezi secțiunea 7).
- **Faza 3a-iii — măști de segmentare (contur real) + accelerator GPU:** ✅ **implementată, testată
  live pe device, confirmată funcțională, mergeuită pe `main` (PR #14)** — măștile funcționale din
  prima încercare + accelerare GPU ~5x (rezolvă lag-ul de overlay semnalat) — vezi secțiunea 7.
- **Faza 3 (restul) — Viziune:** tracking multi-obiect pe cadru de ansamblu cu modelul de
  recunoaștere propriu (după Faza 4 — embeddings), nu doar model generic COCO.
- **Faza 4a — pipeline de embeddings (validare tehnică):** ✅ **implementată, testată live pe
  device, confirmată funcțională, mergeuită pe `main` (PR #15)** (MediaPipe ImageEmbedder + crop
  mascat cu segmentarea din 3a-iii, semnal confirmat pe ambele direcții) — vezi secțiunea 7.
- **Faza 4b — galerie locală + enrollment multi-view:** ✅ **implementată, testată live pe device,
  confirmată funcțională, mergeuită pe `main` (PR #17)** (verificat direct în baza de date de pe
  device — 15 rânduri reale din 3 sesiuni) — vezi secțiunea 7.
- **Faza 4c-i — recunoaștere runtime pe un singur obiect:** ✅ **implementată, mergeuită pe `main`
  (PR #21)** — vezi secțiunea 7. FINDING: background-invarianța nu s-a rezolvat complet nici după
  reantrenare cu fundaluri variate (>85% pe fundalul de înrolare, <70% pe fundal diferit) — a dus
  la decizia Fazei 4c-ii.
- **Faza 4c-ii — detector propriu de cutii (clasă unică):** ✅ **implementată, testată live pe
  device, mergeuită pe `main` (PR #22)** (2026-09-25) — vezi secțiunea 7 pt. detalii complete
  (pipeline SAM+YOLO local, saga conversie onnx2tf vs. litert_torch, fix leak memorie
  TensorBuffer, lock portret). Acuratețe reală a detectorului imperfectă (dataset mic/omogen, 80
  poze/2 sesiuni foto) — userul a decis să amâne o nouă sesiune foto pt. mai târziu.
- **Faza 5 — tracking & AR:** ✅ **tracker Kalman+ByteTrack (PR #23) + 5-0/5a/5b (rezoluție
  analiză, colorare contur după status doză, panou AR 2D — PR #28) implementate, testate live,
  mergeuite** — vezi secțiunea 7. **5c (ancore ARCore pt. persistență la ieșire/reintrare din
  cadru)**: doar proiectată (design complet în memoria de proiect), implementare separată, nu
  începută.
  - **Retestare 2026-09-29, cu pragul=5**: problema de acuratețe a detectorului NU e specifică
    fundalurilor complexe (hartă) — eșuează la fel de mult pe fundal neted (cearșaf). Confirmă
    definitiv: cauza e dataset-ul mic (80 poze/2 sesiuni foto), nu ceva specific unui tip de fundal.
  - **Sesiunea foto nouă rămâne blocantă pt. acuratețea reală a detectorului** — userul nu a
    obținut-o încă la finalul acestei sesiuni, nu a fost uitată, doar amânată. Ghidaj concret dat
    userului: minim 200-300 poze, 15-20 medicamente, 5-6 fundaluri real diferite (inclusiv
    complexe/cu model, nu doar variate generic), rotații 0°/45°/90° în colțurile cadrului nu doar
    central, 15-20 poze FĂRĂ nicio cutie (exemple negative). Când sunt gata: rulează din nou
    `scripts/auto_annotate_boxes.py`→`train_box_detector.py`→`convert_box_detector_tflite.py`
    (Colab pt. pasul final, `litert-converter` n-are build Windows) pe setul extins; apoi
    folosește masca reală ca crop pt. embedding în loc de dreptunghiul static din
    `EnrollMedicationScreen`/`RecognizeMedicationScreen` (`cropToBox`/`applyMask` deja scrise în
    `ui/vision/DetectionCrop.kt`, acum FOLOSITE de Faza 5a în `VisionScanScreen`, dar tot
    neintegrate în ecranele de înrolare/recunoaștere) — asta ar rezolva practic
    background-invarianța rămasă de la Faza 4c-i.
  - **Sesiunea viitoare începe DE FAPT la Faza 1.5f/1.5g** (PR #29, vezi mai sus) — testare live
    (app + script pgTAP), apoi merge. Faza 5 (sesiune foto + 5c) rămâne independentă, de reluat
    când userul are pozele sau vrea să înceapă spike-ul ARCore.
- **Faza 4d (propusă, derivată din cercetare amplă 2026-12-18/19) — hardening recunoaștere +
  extindere date detector, NEÎNCEPUTĂ:**
  - *Siguranță (prioritate maximă)*: Pas 0 — **✅ IMPLEMENTAT, testat live pe device
    (2026-12-22)** — vezi secțiunea 7, "Faza 4d, Pas 0" pt. detalii complete (CL2N + prag adaptiv
    per-medicament + agregare multi-cadru). Calibrare pe crop-uri de fundal gol și re-rank
    contextual rămân EXPLICIT scoase din scop (motivate acolo), de reluat doar dacă (a) apare o
    sesiune foto nouă cu exemple negative, sau (b) combinația curentă se dovedește insuficientă.
    **Rezultat live**: fals-pozitiv pe obiect neînrolat redus de la 66-70% la 44-56% (direcție
    confirmată, nu verdict statistic definitiv). Tradeoff acceptat explicit de user: recunoaștere
    pe primul medicament înrolat a devenit ocazional mai strictă (gri în loc de colorat, 64-86%
    cu prag uneori peste acel interval) — probabil din cauza unei singure sesiuni de înrolare cu
    prea puțină variație reală între cele 4 capturi. **Următorul pas sugerat, netestat încă**:
    reînrolează medicamentul 1 cu o a doua sesiune (condiții diferite — lumină/fundal/unghiuri
    real distincte), înainte de orice ajustare de cod a formulei de prag.
  - **Extindere date pt. detectorul de cutii — IMPLEMENTATĂ, testată, 2026-12-20**: 3 scripturi
    noi (`download_background_textures.py`, `copy_paste_augment.py`,
    `import_roboflow_box_dataset.py`, `import_kaggle_box_dataset.py`) au extins
    `scripts/artifacts/box_dataset/` de la 80 la **13.070 imagini train** (val rămas STRICT pe
    cele 12 poze reale originale, niciodată extins): 68 reale + 400 copy-paste (măști SAM
    proprii peste texturi DTD CC BY 4.0) + 12.207 Roboflow Universe + 395 Kaggle.
    - **Lecție critică găsită prin verificare vizuală** (nu doar metadate API/titlu): din 13
      dataset-uri candidate (10 Roboflow + 3 Kaggle), **5 au fost excluse DUPĂ inspecție**, nu
      doar din precauție teoretică — 3 respinse preventiv din metadate (clase goale, amestec
      cutie+fiolă, pastile individuale), dar 2 ALTELE (Roboflow "medicine-images", 5710 poze +
      Kaggle "Drug Name Detection", 1823 poze) PĂREAU curate din titlu/clase, dar la verificare
      vizuală (suprapunere poligon pe imagine) s-a descoperit că bounding box-ul era pus STRICT
      pe textul/logo-ul de produs (0.7%-23.3% din imagine), NU pe cutia întreagă — ar fi învățat
      modelul greșit. Al 3-lea Kaggle (vencerlanz09, 20k+ poze) nu avea deloc etichete de poziție
      (dataset de clasificare, nu detecție) — posibil util pt. o viitoare reantrenare a
      EMBEDDER-ULUI (structură pe foldere), nu pt. detector acum.
    - **Convenție nouă de reținut**: orice dataset extern nou se verifică vizual (suprapunere
      poligon, câteva zeci de exemple) ÎNAINTE de a fi lăsat în `box_dataset`, nu doar din
      metadate — metodă stabilită, reutilizabilă.
    - Sesiunea foto proprie nouă rămâne în backlog, complementară — dataset-ul extern nu o
      înlocuiește, doar reduce presiunea imediată.
    - **Antrenare + conversie — FINALIZATĂ (2026-12-22)**: antrenare locală pe CPU (AMD Ryzen 7
      9800X3D, fără GPU NVIDIA disponibil — AMD/ROCm nesuportat de Ultralytics pe Windows,
      doar Linux) — ~29 ore, oprit automat prin early-stopping la epoca 74 (`patience=20`,
      ultimul record la epoca 54). Prima încercare Colab s-a întrerupt la epoca 59/100 din
      cauza limitei de utilizare GPU gratuită Colab ("Cannot connect to GPU backend") —
      checkpoint-ul nu fusese salvat pe Drive, reluat de la zero local. Metrici finale (pe cele
      12 poze de validare reale — probabil umflate de un val set mic, vezi mai jos):
      Box mAP50=0.995/mAP50-95=0.972, Mask mAP50=0.995/mAP50-95=0.961. Export la `.tflite` tot
      prin Colab (CPU, fără limită de GPU — `model.export(format="tflite", imgsz=640)`, notă:
      Ultralytics 8.4.83+ a redenumit formatul la `"litert"`, `"tflite"` ramane alias
      deprecated dar functional identic — fișierul rezultat e tot `.tflite`, nicio schimbare
      de format binar). Layout verificat identic cu modelul anterior (channel-first,
      NCHW `[1,3,640,640]` input, detecție `[1,37,8400]`, proto `[1,32,160,160]`) — ZERO
      schimbări necesare în `YoloSegModel.kt`/`YoloOutputDecoder.kt`/`MaskDecoder.kt`. Copiat
      la `app/src/main/assets/medication_box_detector.tflite`, suprapunând modelul vechi
      (antrenat pe doar 80 poze). **De testat live pe device** — pas următor, neexecutat încă.
    - **Reantrenare viitoare cu split de validare mai mare**: 12 poze val e statistic slab;
      split-ul corect (10% din Roboflow+Kaggle, stratificat pe sursă, STRICT exclus din train)
      trebuie stabilit ÎNAINTE de antrenare, nu adăugat după (altfel validare pe date deja
      văzute de model = leakage). Amânat pentru următoarea reantrenare (sesiune foto nouă SAU
      acces la placă video NVIDIA — userul a amânat explicit reantrenarea până atunci).
  - *Benchmark arhitectură detector* (la extinderea dataset-ului): YOLOv8n-seg vs YOLO11n-seg
    (deja planificat) + **RF-DETR** (Apache 2.0, transformer, exportă TFLite nativ) ca al
    treilea candidat — posibil mai robust pe scene dense (mai multe cutii simultan) și rezolvă
    problema de licență de mai jos. OBB (bounding box orientat) dacă rotația cutiilor rămâne
    problemă — alternative non-Ultralytics: OrientedDet, OBBDetection (Apache 2.0).
  - *Îmbunătățiri embedder* (la viitoarea reantrenare): BAS (Background Activation Suppression,
    de investigat tehnic hook în MobileNetV3/TFLite); CBP (bilinear pooling) pt. diferențiere
    dozaj/text; DINOv2 (Apache 2.0, Meta) ca backbone alternativ, de testat A/B contra
    MobileNetV3+ArcFace; coarse-to-fine (crop pe eticheta mică pt. grupuri confundabile); CRML
    (Channel-Rectifier online adaptation) — candidat serios dacă background-invarianța nu se
    rezolvă suficient altfel, efort mare (meta-antrenare) acceptat explicit; verificare de
    calitate a capturii la enrollment (respinge cadre întunecate/blur) înainte de salvare.
  - *Licențiere* (decizie 2026-12-19): YOLO11n-seg actual e AGPL-3.0 (poziția Ultralytics
    acoperă și greutățile exportate) — acceptabil acum (proiectul poate rămâne open-source), de
    reconsiderat (Enterprise Ultralytics sau migrare la RF-DETR) dacă aplicația devine
    comercială/closed-source. EdgeSAM = licență necomercială, de evitat dacă devine vreodată
    relevant (nu e cazul acum — SAM rămâne strict offline, MobileSAM e Apache-2.0, fără
    problemă).
  - *Date de antrenare — proces*: fișier `folder_to_codcim.csv` lângă `Poze Antrenare Model/`,
    mapând fiecare folder la exact un `codCim` din Nomenclator — elimină ambiguitatea și
    pregătește un eventual import automat al galeriei de enrollment din foldere.
  - *Nuanță reconsiderată (clustering k-means pt. rafinare mască)*: respins pt. recunoaștere
    LIVE (190-250ms, prea costisitor pe cadru), DAR la ENROLLMENT (userul așteaptă explicit o
    captură, buget de latență mult mai larg) ar putea fi fezabil — candidat de prioritate
    foarte joasă, DOAR dacă masca brută SAM/YOLO-seg se dovedește insuficient de precisă la
    enrollment.
  - *Feature flags pt. un eventual studiu factorial viitor* (prioritate joasă): posibilitate
    de a activa/dezactiva independent remindere și alertă Aparținător per instalare/cont, ca
    să se poată izola contribuția fiecărui feature la aderență într-un studiu pilot mai
    riguros — nu urgent, dar arhitectural ieftin de pregătit din timp.
  - *Adherence journaling* (prioritate medie-mare): câmp opțional "motiv" la marcarea unei
    doze SKIPPED/MISSED (din notificare și din „Azi"), bazat pe taxonomia validată Voils
    (uitare/alte medicamente/nu m-am simțit rău/teamă efecte termen lung/efect secundar/cost).
    Extensie mică `DoseLog`/`LogDoseUseCase`, similar precedentului `cantitate` (Faza 2a).
  - *Stopgap instalare pe telefonul Aparținătorului* (prioritate joasă): alternativă ieftină,
    DIFERITĂ de soluția majoră deja planificată (profil dependent, multi-profil local Room) —
    doar dacă se dorește ceva provizoriu pt. pacient fără smartphone propriu.
  - *Aparținător cu interacțiune ACTIVĂ* (idee UX deferată, prioritate joasă): confirmă el
    însuși o doză asistată, nu doar vizualizare read-only — relevant DOAR dacă se extinde
    vreodată suportul pt. pacienți dependenți de îngrijire activă (backlog "profil dependent").
- **Faza 6 — Chatbot RAG + interacțiuni:** RAG peste tratament activ + prospecte, guardrails +
  disclaimere, verificare interacțiuni medicamentoase. **Blueprint de design derivat din
  cercetare amplă (2026-12), NEÎNCEPUT:**
  - *Prompt de sistem*: adaptează șabloanele publicate COMPLETE găsite în literatură (engleză +
    german — confirmă generalizarea peste limbi) — persona + grounding strict la documente,
    ton empatic obligatoriu (interzice formulări care sugerează vina pacientului, interzice
    "Da"/"Sigur" la început ca falsă certitudine), redirecționare politicoasă la off-topic,
    anti-halucinație explicit, citare OBLIGATORIE a sursei (document+secțiune) la finalul
    răspunsului, formulare EXACTĂ de avertisment pt. răspunsuri din cunoștințe generale. Prompt
    FIX, server-side, needitabil de user — validat empiric în literatură ca rezistent la
    jailbreak/prompt injection.
  - *Verificare interacțiuni — delimitare arhitecturală CRITICĂ*: STRICT strat determinist
    separat (bază de date structurată de interacțiuni), NICIODATĂ "întreabă LLM-ul despre toate
    interacțiunile" — dovadă alarmantă din literatură: ChatGPT brut a ratat ~71% din
    interacțiunile clinic relevante și ~90% din cele cu risc de prelungire QTc (potențial
    fatale), plus 90% inconsistență la repetarea aceleiași întrebări. RAG/grounding ajută
    conversația, NU verificarea exhaustivă/sistematică. De investigat surse deschise fezabile
    pt. piața RO/UE (echivalent DrugBank) — curatare manuală tip panel-experți nefezabilă la
    scară de teză, dar principiul arhitectural (strat separat determinist) rămâne obligatoriu.
  - *Corpus RAG*: strat intermediar de conținut PATIENT-FRIENDLY curat, NU RAG direct pe
    prospecte/RCP brute (dense/ambigue) — risc demonstrat empiric de interpretare clinică
    greșită venind din formularea tehnică a sursei, nu din model. De validat explicit calitatea
    RAG pe terminologie medicală ÎN ROMÂNĂ (risc semnalat: degradare cunoscută a LLM-urilor pe
    limbi non-engleze).
  - *QA/evaluare*: adoptă RAGAS (3 metrici: relevanță răspuns, precizie context, fidelitate
    sursă) cu set de întrebări sintetice generate din corpusul propriu; test de consecvență
    SBERT (aceeași întrebare repetată, similaritate semantică); logare (anonimizată, cu
    consimțământ) a cazurilor de fallback pe cunoștințe generale ca semnal pt. completarea
    corpusului; monitorizare pe CATEGORIE de întrebare, nu doar scor agregat (performanță
    puternic inegală pe sub-domenii e un tipar confirmat, nu o excepție).
  - *UX conversațional*: afișează explicit sursa (document/secțiune) direct în interfață, nu
    doar citare internă în prompt (mecanism de încredere, validat empiric ca insuficient
    acoperit doar de acuratețe); "explicații funcționale clare" (ce poate/nu poate face
    chatbot-ul, ex. "nu pot înlocui sfatul medical") ca cerință de PRIM RANG de la proiectare,
    nu adăugată ulterior — cea mai mare pondere găsită într-un studiu dedicat de prioritizare;
    cadru de proiectare în 4 straturi progresive (uzabilitate de bază → înțelegere funcțională →
    interacțiune generativă → control și încredere/corectare erori); NU investi disproporționat
    în navigare clasică (meniuri) pt. componenta de chat — găsit indiferent la satisfacție în
    context conversațional, spre deosebire de UI static; testează explicit latența percepută
    (streaming de răspuns), nu doar corectitudinea.
  - *Feature nou — mesagerie proactivă pe convingeri specifice*: chestionar scurt de
    bariere/convingeri (posibil chiar MMAS-8) identifică bariera SPECIFICĂ a pacientului →
    motor de reguli simplu direcționează conținut din chatbot EXACT către acea barieră,
    proactiv, nu doar reactiv la întrebare.
  - *Feature nou — constrângeri de administrare RELATIVE*: gol real identificat — PillPronto
    modelează reminderele STRICT pe oră absolută (`Treatment.times`/`DoseSlot`), fără suport
    pt. "cu 30 min înainte de masă"/"cu mâncare" — relevant clinic (exemplu citat: medicație
    tiroidă ineficientă dacă orarul relativ nu e respectat). De evaluat complexitatea
    (schimbare de model de date) separat.
  - *Principiu pt. input vocal, dacă se adaugă vreodată*: "voice-first, NU voice-only" —
    păstrează întotdeauna alternativă vizuală/tactilă alături de voce.
  - *Idee notată, în afara scopului curent*: STOPP/START (criterii clinice pt. medicamente
    nepotrivite vârstei) — concept DISTINCT de verificarea interacțiunilor, posibilă extensie
    viitoare.
  - *Motivație de siguranță de reținut*: incident real citat în literatură (pacient cu idei
    suicidare după o doză mare de Gabapentin, fără să știe că era efect secundar posibil) —
    accesul clar la informații despre efecte secundare trebuie să fie parte centrală a Fazei 6,
    nu opțională/secundară reminderelor.
- **Confidențialitate socială & escaladare notificări** (propus, din cercetare amplă 2026-12),
  NEÎNCEPUT:
  - **Notificare discretă** (prioritate medie, cost mic): opțiune ca textul de pe ecranul de
    blocare să fie generic ("ai un memento"), fără numele medicamentului — motivat de stigmă
    socială documentată (pacienți care evită administrarea vizibilă în public).
  - **Granularitate de consimțământ Aparținător** (prioritate joasă-medie): opțiune "doar
    alertă la doză ratată, FĂRĂ vizibilitate completă a listei de tratamente" — nivel mai
    restrâns decât read-only complet actual, separă explicit "notificare" de "vizibilitate".
  - **Protocol de escaladare multi-canal** (prioritate medie, de proiectat ca unitate): vizual→
    sonor→SMS/apel→alertă umană (Aparținător/coordonator), mai gradual decât o simplă repetare
    — de verificat întâi dacă `ReminderReceiver`/`DoseActionReceiver` escaladează deja ceva, cu
    atenție la riscul de "oboseală de alertă".
  - **Scor de aderență GRADUAL** (prioritate joasă, opțiune arhitecturală de reținut): ±3h de
    la ora programată = scor complet, ±6h = jumătate, altfel 0 — alternativă/completare la
    binarul TAKEN/MISSED din `AdherenceCalculator.compute` azi; de evaluat dacă merită
    complexitatea suplimentară pt. precizia academică a PDC/MPR.
- **Faza 7 — Hardening & studiu:** GDPR (consimțământ, ștergere), battery optimization, teste, instrumentare pentru studiul pilot de aderență.
- **Accesibilitate & uzabilitate vârstnici** (propus, derivat din cercetare amplă 2026-12 — 25
  surse dedicate, inclusiv 2 review-uri mari + surse cu praguri numerice/date empirice), cross-
  cutting (afectează ecrane existente, nu o fază nouă izolată), NEÎNCEPUT:
  - **CANDIDAT ACȚIONABIL, prioritate RIDICATĂ — audit UI dedicat (checklist + praguri
    cuantificate)**: parcurge ecranele existente (`TodayScreen`, `AddTreatmentScreen`,
    `AccountScreen`, `SettingsScreen` etc.) contra: font ≥20pt bază, greutate ≥700, interlinie
    ≥1.5x, contrast țintă 21:1 (minim 7:1 text mic, 4.5:1 text mare — mai strict ca WCAG
    standard), ținte de atingere ≥7-10mm + spațiere minimă 8dp între controale adiacente
    (confirmat independent de 2 surse). Verifică explicit: orice iconiță STRICT fără etichetă
    textuală; mărimea VIZUALĂ a iconițelor mici (ex. gear/setări `TopAppBar`) — nu doar
    hit-box-ul tehnic; feedback vizual CLAR la confirmarea unei doze din `TodayScreen` (nu doar
    schimbare subtilă de culoare); liste de selecție (sugestii Nomenclator, liste cu stare)
    evidențiază ÎNTREG rândul la selecție, nu doar un control mic; ecranele cu selecție
    dintr-o listă folosesc butoane RADIO explicite, nu carduri clickabile fără indicator;
    toate dialogurile/pop-up-urile au element explicit de închidere (probabil deja OK —
    Material3 `AlertDialog` are butoane explicite by design, dar de confirmat, nu presupus).
  - **CANDIDAT ACȚIONABIL, prioritate medie — design de setări**: panou de configurare
    STRATIFICAT (simplu: doar contrast/lizibilitate/temă/modalitate; avansat: separat) pe
    ecranul "Setări" existent (PR #33) + mecanism de UNDO pt. setările de accesibilitate recent
    schimbate + reset/ieșire de urgență la implicit.
  - **CANDIDAT ACȚIONABIL, prioritate RIDICATĂ — audit de conținut/ton** (DIFERIT și
    complementar de auditul vizual de mai sus): parcurge `strings.xml` pt. limbaj infantilizant,
    mesaje bazate pe frică/presiune (ex. verifică explicit tonul `CaregiverAlertNotifier`/
    `ExpiryAlertNotifier` — NU trebuie să sune alarmist/culpabilizant), reprezentare stereotipă;
    feedback la acțiuni reușite NEUTRU, nu entuziast fals (ex. "Task complete" nu "Great job!");
    terminologie consistentă ÎN INTERIORUL aplicației (nu "Next" în unele locuri, "Done" în
    altele pt. aceeași acțiune); "Cancel" poate fi interpretat ca finalitate (anulare
    abonament), nu "undo" — de verificat termenul folosit; copywriting anti-ageist la
    reformulări (evită conotație de declin cognitiv, ex. stil "am avut o zi bună" nu formulare
    clinică/negativă, dacă se adaugă vreun ecran de self-report).
  - **CANDIDAT ACȚIONABIL, prioritate RIDICATĂ, verificare de SIGURANȚĂ**: confirmă explicit
    că autocorrectul telefonului e dezactivat pe câmpurile de dozaj/unitate din
    `AddTreatmentScreen` — risc documentat real (alt studiu): autocorrectul poate schimba
    silențios unitatea introdusă (ex. "mcg"→"mg", eroare de 1000x), netesizată de utilizator.
  - **CANDIDAT de verificare, prioritate medie**: risc de cuvinte aproape-omofone/omografe
    confundate la traducerea RO/EN (deja implementată) — de verificat atent, risc necunoscut
    fără testare reală; validare flexibilă a formatului la intrare numerică (ex. dozaj) —
    tolerează variații de format rezonabile.
  - **CANDIDAT ACȚIONABIL, prioritate medie — onboarding**: tutorial VIDEO/demonstrație (nu
    doar text) la prima utilizare — gol confirmat de 2 surse independente (PillPronto nu are
    azi niciun tutorial dincolo de alegerea rolului, Faza 1.5b); ecran de onboarding care
    explică explicit CE rezolvă PillPronto (nu doar CUM se folosește) — utilitatea percepută
    s-a dovedit predictorul CEL MAI PUTERNIC al adopției, peste ușurința de utilizare; manual
    PE HÂRTIE opțional pt. userii cu confort scăzut în fața ecranelor (idee netestată,
    prioritate joasă-medie).
  - **CANDIDAT ACȚIONABIL, prioritate medie — feature nou**: funcție de export/trimitere
    (email/PDF) a listei complete de tratamente, utilă pt. vizite la medic — gol real,
    neimplementat.
  - **CANDIDAT ACȚIONABIL, prioritate medie**: secțiune Help/FAQ accesibilă din ecranele
    principale — gol real, confirmat explicit (nu există azi).
  - **CANDIDAT ACȚIONABIL, prioritate mare, de inclus DE LA PROIECTARE Fazei 6**: opțiune
    explicită de dezactivare a funcțiilor AI (chatbot) — cerință de inclus din start, nu
    adăugată ulterior.
  - **CANDIDAT ACȚIONABIL, prioritate joasă, de verificat**: acceptă AMBELE tipuri de input
    (apăsare scurtă ȘI lungă) ca răspuns valid pe butoanele critice — unii useri țin apăsat
    în loc să atingă scurt.
  - **CANDIDAT ACȚIONABIL, prioritate medie**: text-to-speech pt. conținut educațional ȘI pt.
    interacțiune (chestionare citite cu voce tare, nu doar conținut pasiv) — extensie a
    accesibilității; interfață VOCALĂ de INTRARE (recunoaștere vorbire), nu doar TTS de ieșire
    — confirmat de multiple surse independente ca direcție de cercetat; principiu obligatoriu
    dacă se adaugă vreodată input vocal: "voice-first, NU voice-only" — păstrează mereu
    alternativă vizuală/tactilă.
  - **Notă de personalizare, de reținut ca principiu**: vârstnicii NU sunt grup omogen —
    diversitate mare de nevoi (vedere/cogniție/motricitate) ȘI preferințe uneori
    CONTRADICTORII — nevoie reală de personalizare (panoul stratificat de mai sus), nu un
    singur "design corect universal"; de tratat "vârsta cognitivă", nu vârsta cronologică, ca
    reper de proiectare.
  - **Notă pt. autentificare viitoare** (2FA/magic link, dacă se adaugă vreodată): să NU se
    bazeze exclusiv pe coduri cu timp limitat/text mic/CAPTCHA.
  - **Conexiune cu backlog existent**: limitarea "UUID local per instalare"
    (`LocalPatientProfileProvider`, secțiunea 8a) capătă o justificare suplimentară de
    incluziune pt. dispozitive PARTAJATE (scenariul "pacient vârstnic + telefon al familiei"),
    nu doar o chestiune tehnică de arhitectură.
  - **Gol onest de recunoscut pt. un eventual studiu pilot**: PillPronto a fost testat intens
    pe device fizic, dar DE DEZVOLTATOR, nu într-un studiu formal cu participanți vârstnici —
    de luat în calcul dacă studiul pilot de aderență (CLAUDE.md teză secțiunea 5) include și o
    componentă de uzabilitate cu vârstnici reali, nu doar PDC/MPR; instrumentul MASS (Mobile
    Adherence Satisfaction Scale, validat specific pe aplicații de aderență) ca alternativă
    candidat la SUS generic pt. acel studiu.
  - **CANDIDAT ACȚIONABIL, prioritate medie — grafic de traiectorie a aderenței**: pe ecranul
    "Aderență" existent (Pacient) și pe `PatientDetailScreen` (Aparținător), adaugă un grafic
    de aderență pe săptămână/lună, NU doar un PDC/MPR agregat final — `DoseLog` (deja
    timestamped) conține deja datele necesare, FĂRĂ nicio schimbare de arhitectură. Util atât
    ca feature real pt. Pacient/Aparținător (vede tendința, nu doar un număr static) cât și ca
    prezentare mai bogată a rezultatelor pt. un eventual studiu pilot — conectat direct cu
    cerința deja notată "dashboard/grafice Aparținător" (cerințe 2026-10-26).

---

## 9. Decizii de arhitectură stabile (pe termen lung)

- **Identificare medicament:** cod 2D **GS1 DataMatrix** (GTIN) = sursa fiabilă; viziunea = localizare/AR. Cascadă Etapă 2: **Viziune → OCR → cod 2D**. Fallback: UX ghidat (apropiere cutie). Contur gri când neidentificat.
- **Recunoaștere pe embeddings (metric learning), NU clasificator închis.** Backbone antrenat offline, livrat înghețat; userul înrolează medicamente noi filmând multi-view → embedding + nearest-neighbor, **fără reantrenare**.
- **Chatbot:** RAG obligatoriu peste tratament activ + prospecte; guardrails + disclaimere (informare, nu sfat medical).
- **Metrica academică:** PDC (prag ≥0.80) și/sau MPR; chestionar MMAS-8 (licențiat). Sursa de date = logurile aplicației.

## 10. Workflow de dezvoltare (Claude Code CLI)

- **Plan mode** înainte de fiecare modul/feature nou.
- **Hooks** recomandate: `ktlint`/`detekt` + `testDebugUnitTest` la commit.
- **Git de pe mașina locală** (Windows): repo privat `github.com/bolosandrei/PillPronto`, branch `main`. Commit pe feature + push, PR + merge, șterge branch-ul (local + `origin`) după merge.
  - Notă: NU rula git din medii care nu-și pot curăța fișierele `.lock` (ex. sandbox Cowork) — lasă `.git/index.lock` blocant.
- **Testare pe device fizic**: workflow standard pentru orice feature UI/backend nou — `adb install -r` + testare manuală ghidată de utilizator, `adb logcat` pentru diagnosticare la eșec. Pattern confirmat repetat în acest proiect: testarea pe device găsește constant bug-uri reale (RLS, curse UI) pe care code review-ul singur nu le prinde — vezi secțiunea 7, „Bug-uri semnificative".
- Subagenți utili: research (surse), verificare (citări/teste), code-review la PR.
