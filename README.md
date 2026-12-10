# MOIS
Skupinový projekt do předmětu MOIS

# Team
- Lukáš Janovský - Manažer týmu, frontend
- Lukáš Zábrodský - Tréning, statistiky
- Jan Jírek - Jídelníček, nastavení
- David Špringer - prezentování, AI

# Zadání
FitPlanner – Inteligentní plánovač tréninku a jídelníčku

FitPlanner je webová aplikace určená pro plánování a evidenci sportovních aktivit a stravování. Uživatelům umožní vytvářet a upravovat tréninkové plány, sestavovat jídelníčky, sledovat příjem kalorií a makroživin a vyhodnocovat dlouhodobý pokrok. Součástí aplikace bude AI asistent, který na základě požadavků zadaných přirozeným jazykem dokáže upravovat tréninkové plány a jídelníčky. Aplikace bude rovněž využívat externí službu pro získávání nutričních informací o potravinách. Cílem projektu je nabídnout uživatelům jednotné a přehledné prostředí, které jim usnadní plánování tréninku i stravování a přizpůsobování jejich individuálním potřebám.

# Lokální spuštění

Požadavky: Docker s Docker Compose.

Před prvním spuštěním vytvořte v kořenové složce soubor `.env` s proměnnými `MYSQL_ROOT_PASSWORD` a `JWT_SECRET`. JWT secret musí mít alespoň 32 bajtů; lze ho vygenerovat například příkazem `openssl rand -base64 48`. Pro AI asistenta doplňte `GEMINI_API_KEY` (bez něj je asistent vypnutý: stránka AI to napíše a `/api/ai/chat` vrátí chybu). Soubor `.env` je ignorovaný Gitem a nesdílejte ho. Změníte-li `MYSQL_ROOT_PASSWORD` u již existující databáze ve volume, backend se nepřipojí: buď heslo nechte, nebo smažte data příkazem `docker compose down -v` a spusťte stack znovu.

Z kořenové složky projektu spusťte celý stack:

```sh
docker compose up --build
```

- Frontend: http://localhost:5173
- Backend API: http://localhost:8080
- MySQL: `localhost:3307` (uživatel `root`, heslo z `MYSQL_ROOT_PASSWORD` v `.env`)

Compose spustí MySQL, lokální překladač LibreTranslate, Spring Boot backend a frontend obsluhovaný přes Nginx. Backend počká na healthcheck databáze i překladače. Cesty `/api/...` z frontendu Nginx předává backendu. Databázová data i stažené překladové modely zůstávají v pojmenovaných volumes i po `docker compose down`; jejich odstranění vyžaduje `docker compose down -v`.

Ve frontendu se lze zaregistrovat nebo přihlásit. Potraviny se vyhledávají přes Open Food Facts a zobrazují se s českým názvem, pokud je dostupný; jinak ho překládá lokální LibreTranslate. Nutriční detaily se při prvním použití uloží do databáze; jídla se ukládají k účtu a konkrétnímu dni. Nutriční hodnoty porce se počítají z údajů potraviny na 100 g.

# Linky
Git:
https://github.com/1Lukasek/MOIS
Figma návrh:
https://www.figma.com/make/EHEOMz447sJQMIj2ZNNPGU/Vocabulary-Learning-App?fullscreen=1&t=EHdvjBqzUAGSGKWv-1
Chat s botem co udělal zadání:
https://chatgpt.com/share/6abe6383-c28c-83ed-87b9-fdf66495e78c

# Výstupy projektu

## Funkční design

### High-level popis řešeného businessu

Člověk, který chce cvičit a jíst podle cíle, dnes skládá plán z několika míst: cviky hledá v katalogu, jídelníček v jiné aplikaci a váhu si zapisuje bokem. Čísla se nesčítají a plán se nepřizpůsobí tomu, co má doma za vybavení nebo jaké potraviny nesmí.

FitPlanner to dává do jednoho účtu. Uživatel si nastaví tělesné údaje, cíl (nabírání svalů, redukce, udržení váhy, kondice) a vybavení. Aplikace z toho sestaví týdenní trénink a denní jídelníček, spočítá kalorie a makroživiny a nechá ho zapisovat odcvičené série i snědená jídla. Postup v čase vidí na statistikách hmotnosti, objemu a osobních rekordech. Úpravu plánu nebo jídelníčku může napsat větou: asistent změnu navrhne a uloží ji až po potvrzení.

Řešený problém je tedy plánování a evidence tréninku a stravy pro jednoho uživatele, s daty vázanými na jeho účet.

### Big Picture modulu

Modul je webová aplikace s jedním přihlášeným uživatelem. Všechny obrazovky čtou a zapisují data přes REST API. Trénink, jídelníček, profil a statistiky sdílejí stejný účet.

```mermaid
flowchart LR
  uzivatel[Uživatel]
  fe[Frontend React]
  api[Backend Spring Boot]
  db[(MySQL)]
  off[Open Food Facts]
  wger[Wger katalog cviků]
  lt[LibreTranslate]
  gemini[Gemini]

  uzivatel --> fe
  fe -->|HTTPS /api| api
  api --> db
  api -->|vyhledání potravin| off
  api -->|stažení katalogu při startu| wger
  api -->|české názvy potravin| lt
  api -->|návrh změn| gemini
```

Co modul pokrývá:

| Oblast | Co uživatel dostane |
|---|---|
| Účet | Registrace, přihlášení, změna hesla, zrušení účtu |
| Profil | Osobní údaje, cíl, vybavení, stravovací omezení, historie váhy |
| Trénink | Vygenerovaný nebo vlastní týdenní plán, odškrtávání, zápis sérií, postupné zvyšování zátěže, knihovna a historie |
| Jídelníček | Denní cíl kcal a makroživin, návrh jídel podle předvoleb, ruční zápis porcí z katalogu potravin |
| Statistiky | Tréninky, silový progres, rekordy a vývoj hmotnosti |
| Asistent | Odpověď v češtině a návrh úprav plánu nebo jídelníčku. Zápis až po potvrzení |

### Návrh use casů a jejich design

Jediný aktér je přihlášený uživatel. Registrace a přihlášení aktéra teprve vytvoří. Každý další use case předpokládá platný účet a bearer token.

```mermaid
flowchart TB
  uzivatel((Uživatel))
  uc1[UC1 Registrace a přihlášení]
  uc2[UC2 Nastavení profilu]
  uc3[UC3 Tréninkový plán]
  uc4[UC4 Evidence tréninku]
  uc5[UC5 Jídelníček]
  uc6[UC6 Statistiky]
  uc7[UC7 Správa účtu]
  uc8[UC8 AI asistent]

  uzivatel --> uc1
  uzivatel --> uc2
  uzivatel --> uc3
  uzivatel --> uc4
  uzivatel --> uc5
  uzivatel --> uc6
  uzivatel --> uc7
  uzivatel --> uc8
  uc3 -.->|potřebuje cíl a vybavení| uc2
  uc4 -.->|potřebuje plán nebo dřívější záznam| uc3
  uc5 -.->|cíl kcal z profilu| uc2
  uc6 -.->|čte záznamy a váhu| uc4
  uc8 -.->|čte plán, jídla a profil| uc2
```

**UC1 Registrace a přihlášení.** Uživatel zadá e-mail, heslo a jméno. Backend heslo uloží jako hash a vrátí JWT. Přihlášení ověří heslo a vydá nový token. Po pěti špatných heslech za sebou se daný e-mail na 15 minut odmítá.

**UC2 Nastavení profilu.** Uživatel uloží osobní údaje (datum narození, pohlaví, výška, hmotnost), cíle (cíl, úroveň, tréninky týdně, délka tréninku, vybavení, přístup do posilovny) a stravu (typ diety, počet jídel, alergeny, vyhýbané potraviny, preferované bílkoviny). Z osobních údajů a cíle se počítá denní nutriční cíl: BMR podle Mifflin-St Jeor, krát faktor aktivity podle počtu tréninků, krát úprava podle cíle. Bílkoviny jdou z hmotnosti, tuk je 25 % energie, sacharidy zbytek. Chybí-li údaj, výpočet vrátí seznam toho, co doplnit. Změna hmotnosti v profilu založí i záznam do historie váhy.

**UC3 Tréninkový plán.** Uživatel má jeden aktuální plán. Může ho nechat vygenerovat z nastavení (cíl, úroveň, počet dnů, délka, vybavení), začít prázdným vlastním plánem, zkopírovat uložený nebo dokončený plán, nebo složit plán z odcvičeného týdne. Dosavadní plán přitom skončí v historii, uloží se jako šablona, nebo se označí jako smazaný. V plánu přidává, upravuje, řadí a odebírá tréninkové dny a cviky. Na jeden den připadá nejvýše jeden trénink. Generátor bere šablony ze CSV podle vybavení a splitu a délku tréninku dodrží počtem cviků a sérií. Cíle redukce a kondice přidávají na konec kardio.

**UC4 Evidence tréninku.** V daný den uživatel cvik odškrtne. První odškrtnutí zkopíruje trénink z plánu do záznamu, takže pozdější změna plánu už odcvičený den nemění. U cviků s opakováními zapíše série (váha a opakování) a hodnocení námahy. Z předchozích zápisů dostane návrh na příště: váha zůstává a rostou opakování, po dosažení horní hranice rozsahu se váha zvedne o krok. Časované cviky se hodnotí samotným odškrtnutím a posouvá se čas série. Dnešní trénink se po prvním odškrtnutí zamkne, aby se neměnil uprostřed cvičení. Odemkne se odebráním odškrtnutí. Historie ukazuje odcvičené dny, objem a rekordy (nejtěžší váha, odhad 1RM podle Epleyho, nebo opakování s vlastní vahou).

**UC5 Jídelníček.** Uživatel otevře den a vidí součet energie a makroživin proti dennímu cíli. Může nechat vygenerovat jídelníček z předvolby: recepty se vyberou podle cíle, diety, alergenů, vyhýbaných potravin a preferovaných bílkovin a porce se dopočítají k cíli. Vygenerovaný plán může do dne uložit. Ručně přidá porci vyhledáním potraviny v Open Food Facts. Název bez české lokalizace přeloží LibreTranslate, nutriční detail se uloží do databáze a energie porce se spočítá z hodnot na 100 g a zadaných gramů. Položku dne může smazat.

**UC6 Statistiky.** Uživatel zvolí období a vidí počet tréninků, objem, průběh zátěže u cviků se zapsanými sériemi, osobní rekordy a křivku hmotnosti. Hmotnost zapíše na dnešek. Hodnoty se počítají při čtení ze záznamů tréninků a z historie váhy.

**UC7 Správa účtu.** Změna hesla vydá nový token a zneplatní dřívější. Zrušení účtu chce současné heslo, e-mail uvolní k nové registraci a tréninky, jídla i profil v databázi ponechá pod původním id.

**UC8 AI asistent.** Uživatel napíše požadavek běžnou větou, třeba přesunout trénink nebo přidat jídlo. Backend sestaví pokyn z profilu, denního cíle, aktuálního plánu, jídel otevřeného dne a katalogu cviků a potravin a pošle ho modelu Gemini (`gemini-3.5-flash-lite`). Model odpoví česky a může navrhnout nejvýše deset změn: trénink přidat, přesunout nebo smazat, cvik přidat, upravit nebo odebrat, jídlo přidat, nahradit nebo smazat. Nic se neuloží, dokud uživatel návrh nepotvrdí. Potvrzené změny se zapíšou všechny najednou, nebo žádná. Rozhovor se na serveru neukládá. S další zprávou jdou znovu jen posledních osm zpráv z prohlížeče. Bez `GEMINI_API_KEY` je stránka asistenta vypnutá. Hodnoty mimo rozsah se nenavrhnou a uživatel dostane důvod: jídlo 5 až 1500 g a nejvýše 1500 kcal na položku, série nejvýše 10, opakování nejvýše 50, pauza 10 až 300 s, výdrž 10 až 300 s, kardio 5 až 120 minut. Zamčený dnešní trénink asistent nemění. Potravinu vybírá nejdřív podle českého názvu, základní potraviny z katalogu receptů mají přednost, a položku s nevěrohodnými živinami přeskočí.

## Technický design

### Popis architektury

Aplikace je rozdělená na statický frontend a REST backend. Frontend je jednostránková aplikace v Reactu 19 a TypeScriptu (Vite, Tailwind CSS 4). Po přihlášení drží JWT a posílá ho jako `Authorization: Bearer`. Stránky jsou Přehled, Tréninky, Jídelníček, Statistiky, AI asistent a Nastavení. Stav tréninku a jídelníčku se nenačítá dopředu pro celou aplikaci. Každá stránka si bere data, když je otevřená.

Backend je modulární monolit v Javě 25 / Spring Boot: jedna aplikace nad jednou databází MySQL, uvnitř rozdělená do balíčků podle domény (`cz.fitplanner.<modul>`). Všechny cesty kromě `/api/auth/**` vyžadují platný JWT. Kontrola tokenu porovnává claim `ver` s `users.token_version`, takže změna hesla odhlásí ostatní zařízení. Vstupní data validují controllery, obchodní pravidla jsou ve službách a persistence ve Spring Data JPA.

Moduly backendu a jejich hranice:

| Modul | Odpovědnost | Hlavní cesty |
|---|---|---|
| `auth` | Účet, heslo, JWT, zámek po opakovaném špatném hesle | `/api/auth`, `/api/account` |
| `profile` | Osobní údaje, cíle, dieta, historie váhy | `/api/profile` |
| `exercises` | Lokální katalog cviků stažený z Wgeru, české názvy a popisy | `/api/exercises` |
| `training` | Plán, knihovna, průběh dne, historie, statistiky, progrese zátěže | `/api/training/**` |
| `foods` | Vyhledání v Open Food Facts, překlad názvu, cache produktu | `/api/foods` |
| `meals` | Denní položky jídelníčku a generátor z CSV receptů | `/api/meals` |
| `nutrition` | Denní cíl kcal, bílkovin, sacharidů a tuků | `/api/nutrition/targets` |
| `ai` | Návrh změn přes Gemini a jejich provedení po potvrzení | `/api/ai/status`, `/api/ai/chat`, `/api/ai/apply` |

Moduly se na sebe odkazují identifikátorem účtu (`userId`), ne společnou entitou `User`. Výjimkou je položka jídla, která má vazbu na uživatele i na potravinu. Katalog cviků a plán sdílejí jen číselné id cviku, aby synchronizace katalogu mohla cvik odebrat, aniž by rozbila uložené plány.

```mermaid
flowchart LR
  fe[Frontend React]

  subgraph be [Backend Spring Boot, modulární monolit]
    auth[auth]
    ai[ai]
    subgraph domena [Doménové moduly]
      training[training]
      profile[profile]
      exercises[exercises]
      meals[meals]
      nutrition[nutrition]
      foods[foods]
    end
  end

  db[(MySQL)]
  wger[Wger API]
  off[Open Food Facts]
  lt[LibreTranslate]
  gemini[Gemini API]

  fe -->|REST /api, JWT| be
  be --> db
  ai --> domena
  training --> exercises
  training --> profile
  profile --> exercises
  profile --> foods
  meals --> profile
  meals --> nutrition
  nutrition --> profile
  meals <--> foods
  exercises --> wger
  foods --> off
  foods --> lt
  ai --> gemini
```

Šipka znamená, že modul používá třídy jiného modulu. Modul `ai` používá všechny doménové moduly. Moduly s daty uživatele berou z `auth` id přihlášeného uživatele a všechny používají `common` (jednotný tvar chyb API). Každou externí službu volá jen jeden modul.

Detail endpointů je v `Backend/README.md`.

### Datový model

**Doménový model.** Pojmy, se kterými aplikace pracuje, a jejich vztahy bez databázových detailů. Plné čáry jsou uložené vazby, přerušované jsou hodnoty, které se jen počítají.

```mermaid
flowchart LR
  ucet[Uživatel]
  profil[Profil]
  vazeni[Vážení]
  plan[Tréninkový plán]
  den[Trénink v týdnu]
  predpis[Cvik v plánu]
  cvik[Cvik z katalogu]
  zaznam[Odcvičený den]
  cvikDne[Cvik dne]
  serie[Série]
  porce[Porce v jídelníčku]
  potravina[Potravina]
  cil([Denní nutriční cíl])
  statistiky([Statistiky, rekordy, návrh zátěže])

  ucet -->|1 : 1| profil
  ucet -->|1 : N| vazeni
  ucet -->|1 : N| plan
  plan -->|1 : N| den
  den -->|1 : N| predpis
  predpis -->|N : 1| cvik
  ucet -->|1 : N| zaznam
  zaznam -->|1 : N| cvikDne
  cvikDne -->|1 : N| serie
  cvikDne -.->|kopie| predpis
  ucet -->|1 : N| porce
  porce -->|N : 1| potravina
  profil -.-> cil
  zaznam -.-> statistiky
  vazeni -.-> statistiky
```

| Pojem | Význam | Kde je uložený |
|---|---|---|
| Uživatel | Účet: e-mail, heslo, jméno | `users` |
| Profil | Osobní údaje, cíle, vybavení a stravovací omezení | `user_profile`, `profile_*` |
| Vážení | Hmotnost k datu, nejvýš jedno za den | `weight_entry` |
| Tréninkový plán | Týdenní rozpis, aktivní je vždy jen jeden | `training_plan` |
| Trénink v týdnu | Den v týdnu, název, zaměření | `plan_day` |
| Cvik v plánu | Série, opakování nebo čas, pauza | `plan_exercise` |
| Cvik z katalogu | Cvik z Wgeru se svaly a vybavením | `exercise` |
| Odcvičený den | Kopie tréninku z plánu, vzniká prvním odškrtnutím | `workout_session` |
| Cvik dne, Série | Odškrtnutí, námaha, opakování a váha | `session_exercise`, `session_set` |
| Porce v jídelníčku | Potravina v den: typ jídla, čas, gramy | `planned_meal` |
| Potravina | Živiny na 100 g a alergeny | `food` |
| Denní nutriční cíl | Kcal a makroživiny z profilu | počítá se při čtení |
| Statistiky, rekordy, návrh zátěže | Výsledky ze záznamů a vážení | počítají se při čtení |
| Šablony plánů a recepty | Data aplikace, uživatel je nemění | CSV v `Backend/src/main/resources` |
| Návrh AI asistenta | Změny čekající na potvrzení | jen v prohlížeči |

**Tabulky.** Schéma vytváří Hibernate (`ddl-auto=update`) při startu. Záznamy tréninků a plánů se při smazání v aplikaci fyzicky nemažou: plán dostane stav `ARCHIVED` a podle sloupců `ended_at`, `saved_at` a `deleted_at` se pozná, jestli skončil, je uložený jako šablona, nebo ho uživatel smazal. Stejný princip mají smazané tréninkové dny a cviky (`deleted_at`).

```mermaid
erDiagram
  users ||--o| user_profile : "user_id"
  users ||--o{ weight_entry : "user_id"
  users ||--o{ training_plan : "user_id"
  users ||--o{ workout_session : "user_id"
  users ||--o{ planned_meal : vlastní

  user_profile }o--o{ equipment : profile_equipment
  user_profile ||--o{ profile_allergy : alergeny
  user_profile ||--o{ profile_avoided_food : vyhýbané
  user_profile ||--o{ profile_preferred_protein : bílkoviny

  training_plan ||--|{ plan_day : dny
  plan_day ||--|{ plan_exercise : cviky
  plan_exercise }o--|| exercise : "exercise_id"

  workout_session ||--|{ session_exercise : cviky dne
  session_exercise ||--|{ session_set : série

  exercise }o--o{ muscle : exercise_muscle
  exercise }o--o{ muscle : exercise_muscle_secondary
  exercise }o--o{ equipment : exercise_equipment
  exercise }o--|| exercise_category : kategorie

  planned_meal }o--|| food : "food_code"
  food ||--o{ food_allergen : alergeny
```

Význam hlavních tabulek:

| Tabulka | Co drží |
|---|---|
| `users` | E-mail, hash hesla, jméno, `token_version`, `deleted_at` |
| `user_profile` | Údaje, cíl, úroveň, vybavení, dieta. Primární klíč je id účtu |
| `weight_entry` | Jedna hmotnost na uživatele a den |
| `exercise`, `muscle`, `equipment`, `exercise_category` | Katalog z Wgeru. Id cviku je id z Wgeru. Cvik má hlavní svaly (`exercise_muscle`) a vedlejší svaly (`exercise_muscle_secondary`) |
| `training_plan` | Týdenní plán, zdroj `GENERATED` nebo `MANUAL`, stav `ACTIVE` nebo `ARCHIVED` |
| `plan_day` | Trénink v den v týdnu (1 = pondělí), název, odhad minut |
| `plan_exercise` | Cvik v plánu: série, rozsah opakování nebo čas, pauza, role |
| `workout_session` | Odcvičený den, nejvýše jeden na uživatele a datum |
| `session_exercise`, `session_set` | Kopie cviků toho dne, odškrtnutí, hodnocení, zapsané série |
| `food` | Potravina v cache. Klíč je čárový kód nebo interní kód receptu. Živiny jsou na 100 g |
| `planned_meal` | Porce v konkrétní den: typ jídla, čas, gramy, odkaz na potravinu |

### Návrh infrastruktury

Celý stack běží v Docker Compose. Z hostitele jsou vidět tři porty. Backend, databáze a překladač spolu mluví po vnitřní síti Compose.

```mermaid
flowchart TB
  subgraph host [Host]
    browser[Prohlížeč localhost:5173]
    mysqlClient[MySQL klient localhost:3307]
    apiClient[API klient localhost:8080]
  end

  subgraph compose [Docker Compose]
    fe[frontend Nginx :80]
    be[backend Spring Boot :8080]
    db[(db MySQL :3306)]
    tr[translator LibreTranslate :5000]
    volDb[(volume db-data)]
    volLt[(volume libretranslate-models)]
  end

  subgraph internet [Externí služby]
    gemini[Gemini API]
    off[Open Food Facts API]
    wger[Wger API]
  end

  browser --> fe
  fe -->|/api| be
  apiClient --> be
  be --> db
  be --> tr
  be --> gemini
  be --> off
  be --> wger
  mysqlClient --> db
  db --> volDb
  tr --> volLt
```

| Služba | Image / build | Port na hostiteli | Účel |
|---|---|---|---|
| `frontend` | build z `front/`, Nginx | 5173 | Statický build a proxy `/api/` na backend |
| `backend` | build z `Backend/` | 8080 | REST API |
| `db` | `mysql:8`, databáze `fitplanner` | 3307 → 3306 | Persistence |
| `translator` | `libretranslate/libretranslate` | jen uvnitř sítě | Překlad názvů potravin, jazyky `en,cs,de,pl,sk,fr,es,it` |

Backend potřebuje odchozí přístup na internet: `https://wger.de/api/v2` (katalog cviků), `https://search.openfoodfacts.org` a `https://world.openfoodfacts.org` (vyhledání a detail potravin) a Gemini API (asistent). LibreTranslate si při prvním startu stáhne jazykové modely.

Backend startuje až po healthchecku databáze a překladače. Data MySQL zůstávají ve volume `db-data`, stažené překladové modely ve volume `libretranslate-models`. `docker compose down` je nesmaže. Smaže je `docker compose down -v`.

Tajné hodnoty jsou v kořenovém `.env`, který se necommituje:

| Proměnná | Kam jde | Pravidlo |
|---|---|---|
| `MYSQL_ROOT_PASSWORD` | MySQL a datasource backendu | povinná |
| `JWT_SECRET` | podpis JWT (HS256) | alespoň 32 bajtů |
| `FOOD_TRANSLATION_BASE_URL` | backend → překladač | v Compose `http://translator:5000` |
| `GEMINI_API_KEY` | AI asistent na backendu | volitelná; bez klíče AI nefunguje |

Katalog cviků se při prvním startu stáhne z Wgeru a uloží česky. Potraviny se z Open Food Facts berou až při vyhledání a detail se cacheuje při prvním otevření. Vyhledávání se odesílá až po potvrzení dotazu, aby se nepřekročil limit Open Food Facts.

## Implementovaný modul

Spuštěná aplikace pokrývá use casy UC1 až UC8. Obrazovky a to, co v nich jde udělat:

| Obrazovka | Chování |
|---|---|
| Přihlášení | Registrace a přihlášení, token se drží v prohlížeči |
| Přehled | Pozdrav se jménem, dnešní trénink, postup týdne, aktuální hmotnost a změna od minulého vážení, součet jídel proti dennímu cíli |
| Tréninky | Aktuální plán, úpravy dnů a cviků, odškrtávání, zápis sérií, zámek dne, knihovna plánů, historie |
| Jídelníček | Denní cíl, generátor z předvoleb, vyhledání potraviny, přidání a smazání porce |
| Statistiky | Tréninky, silový progres, rekordy, zápis a křivka hmotnosti |
| Nastavení | Osobní údaje, cíle a vybavení, dieta, změna hesla, zrušení účtu |
| AI asistent | Chat přes Gemini; navrhuje změny plánu a jídelníčku, provedou se až po potvrzení (vyžaduje `GEMINI_API_KEY`) |

Nový týdenní plán a recepty jídelníčku vznikají na backendu ze šablon v CSV. Gemini je negeneruje, jen navrhuje jejich úpravu. Nutriční hodnoty porce se počítají z údajů na 100 g. Návrh další zátěže se počítá při čtení z dřívějších sérií a neukládá se zvlášť.

## Prezentace pro business zadavatele

Slidy na hodinu jsou v souboru `prezentace.html`. Otevře se v prohlížeči, šipky posouvají slidy, klávesa F zapne celou obrazovku a klávesa N ukáže poznámky pro řečníka.

Samotná ukázka aplikace běží z vlastního notebooku na lokálním stacku. Předem v kořeni vytvořit `.env` s `MYSQL_ROOT_PASSWORD`, `JWT_SECRET` a `GEMINI_API_KEY` a spustit:

```sh
docker compose up --build
```

Aplikace je na http://localhost:5173. První start stahuje katalog cviků a překladové modely, takže má smysl stack jednou nahřát před prezentací.

Doporučený průběh ukázky:

1. Registrace nového účtu a přihlášení.
2. V nastavení vyplnit osobní údaje, cíl, vybavení a stravovací omezení. Na jídelníčku pak ukázat spočítaný denní cíl.
3. Na trénincích vygenerovat plán a otevřít jeden den. Cvik odškrtnout a zapsat sérii, aby bylo vidět zamčení dne a návrh zátěže.
4. Na jídelníčku vygenerovat den z předvolby a přidat jednu potravinu vyhledáním.
5. Asistentovi napsat úpravu, ukázat návrh a teprve potom ho potvrdit. Na statistikách zapsat dnešní hmotnost.

Zadavatel vidí jeden účet, ve kterém drží plán cvičení, jídelníček i postup. Technický detail endpointů zůstává v `Backend/README.md`.
