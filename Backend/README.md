# FitPlanner – Backend

## Požadavky
- Java 25
- MySQL na portu `3307` (uživatel `root`, heslo `root`)
- Vlastní JWT secret (v repozitáři není)

## Spuštění

### 1. Databáze
Pro spuštění celého projektu použijte Compose z kořenové složky repozitáře:

```sh
docker compose up --build
```

Tím se spustí databáze, backend i frontend. Pokud chcete spustit pouze databázi pro lokální běh backendu, použijte Compose v této složce:

| Možnost | Postup |
|---|---|
| Docker | `docker compose up -d` |
| Vlastní MySQL | Server na portu `3307`, uživatel `root`, heslo `root` |

### 2. JWT secret
Min. 32 bajtů, bez něj aplikace nenastartuje. Při spuštění celého stacku přes kořenový Compose nastavte `JWT_SECRET` společně s `MYSQL_ROOT_PASSWORD` v kořenovém `.env` souboru. Při samostatném běhu backendu stačí jedna z možností:

| Možnost | Postup |
|---|---|
| Soubor (doporučeno) | Vytvořit `Backend/secrets.properties` s řádkem `app.jwt.secret=...` |
| Proměnná prostředí | Nastavit `JWT_SECRET` (IntelliJ: Run configuration → Environment variables) |

`secrets.properties` je v `.gitignore`, nikdy ho necommitovat.
Soubor se čte ze složky, odkud se aplikace spouští (v IntelliJ musí být working directory `Backend`).

Náhodný secret:
- `openssl rand -base64 48`
- PowerShell: `$b = New-Object byte[] 48; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)`

### 3. Aplikace
- spustit `FitPlannerApplication`

Při prvním spuštění se stáhne katalog cviků (Wger, anglicky) a uloží se česky: názvy cviků z `exercise-names-cs.csv` (česko-anglicky, jak je říkají české weby), svaly, vybavení a kategorie z `CzechNames`. Popisy cviků jsou česky z `exercise-descriptions-cs.csv` (prostý text, cviky bez překladu zůstávají anglicky). Katalog se stáhne znovu, pokud je prázdný nebo se změnily názvy, popisy či popisky (otisk `catalog_version`). Potraviny se hledají přes Open Food Facts a detail se uloží do místní databáze při prvním použití. LibreTranslate v Compose překládá názvy potravin do češtiny; modely se po prvním stažení uchovají v Docker volume.

### Účet
- `PUT /api/account/password` s `{"currentPassword", "newPassword"}` změní heslo (8 až 64 znaků) a vrátí nový token. Všechny dřívější tokeny přestanou platit (claim `ver` proti sloupci `users.token_version`), takže ostatní zařízení se musí přihlásit znovu. Špatné současné heslo je 400, ne 401, aby uživatele neodhlásilo.
- `DELETE /api/account` s `{"password"}` účet zruší: e-mail se přepíše na `deleted-<id>`, jméno na „Smazaný účet", heslo se smaže, vyplní se `deleted_at` a tokeny přestanou platit. E-mail se dá zaregistrovat znovu. Profil, tréninky, jídla a váhy v databázi zůstávají pod id účtu, nic se nemaže.
- Po 5 špatných heslech za sebou se e-mail na 15 minut odmítá (429), platí pro přihlášení i pro potvrzení heslem při obou operacích výše. Počítá se po e-mailu a jen v paměti (restart počítadlo vynuluje); kdokoli tak může cizí e-mail na 15 minut zablokovat.

### Jídelníček a potraviny
- `GET /api/foods?q=...` hledá přes Open Food Facts Search API s preferencí češtiny a angličtiny; názvy bez české lokalizace překládá lokální LibreTranslate. Kvůli limitu Open Food Facts se hledání odesílá až po potvrzení dotazu.
- `GET /api/foods/{code}` načte nutriční detail z produktového API Open Food Facts, použije český název, pokud existuje, jinak ho přeloží lokální LibreTranslate a uloží do databáze. Nutriční hodnoty potraviny jsou na 100 g.
- `GET /api/meals?date=YYYY-MM-DD`, `POST /api/meals` a `DELETE /api/meals/{id}` spravují porce přihlášeného uživatele. Starší uložené názvy se překládají při prvním načtení jídelníčku. API vyžaduje bearer token z registrace nebo přihlášení.
- Každá položka jídelníčku odkazuje na potravinu z katalogu; backend počítá energii a makroživiny podle zadaného množství v gramech.

### Tréninkový plán
- Uživatel má jeden aktuální plán. `GET /api/training/plan` ho vrátí (404, pokud žádný nemá), `POST /api/training/plan` vytvoří nový a nahradí jím současný, `DELETE /api/training/plan` ho smaže, takže ho už nepůjde znovu vybrat. Nic se nemaže z databáze: každý jiný než aktuální plán má stav `ARCHIVED` a podle sloupců se pozná, co se s ním stalo: `ended_at` = přestal být aktuální (nahrazen nebo smazán), `saved_at` = kopie uložená na později, `deleted_at` = smazaný. Smazaný trénink nebo cvik má vyplněné `deleted_at`. Stavy jsou záměrně jen `ACTIVE` a `ARCHIVED`: `ddl-auto=update` nerozšíří check constraint existujícího sloupce `status`, proto nové druhy plánů nesou nullable sloupce.
- Tělo `POST /api/training/plan` je `{"empty": false, "settings": {...}}`: plán se vygeneruje z poslaných nastavení (cíl, úroveň, počet tréninků týdně, délka tréninku, vybavení, `gymAccess`), nebo z profilu, když `settings` chybí; chybí-li v něm údaje, vrátí 422 s výčtem a současný plán zůstane. S `"empty": true` vznikne prázdný vlastní plán. Další zdroje mají přednost v tomto pořadí: `"fromPlanId"` zkopíruje uložený nebo dokončený plán (původní zůstane, jak byl), `"fromWeek"` (libovolné datum v týdnu) složí vlastní plán z tréninků zaznamenaných v tom týdnu. `"previous"` říká, co se stane s nahrazeným plánem: `FINISH` (výchozí, skončí a jde do historie), `SAVE` (skončí a jeho kopie se uloží, název v `"savedName"`), `DELETE` (smaže se).
- Knihovna plánů, `/api/training/library`: `GET` vrátí uložené plány (`saved`), dokončené plány (`finished`, posledních 10) a odcvičené týdny (`weeks`, 12 týdnů zpět). Dokončený je plán, který byl nahrazen a byl podle něj odcvičený aspoň jeden trénink (existuje záznam z jeho tréninku), takže pokusy z generování historii nezaplevelí. Uložený plán je šablona: `POST` s `{"name": ...}` uloží kopii aktuálního plánu (název je nepovinný), použití uloženého nebo dokončeného plánu vždy vytvoří novou kopii a původní zůstane. Plán z historie se mezi uložené sám nepřidá. `DELETE /{planId}` uložený nebo dokončený plán odebere ze seznamů, smazaný už nejde znovu vybrat.
- Historie tréninků, `/api/training/history`: `GET ?page=&size=` vrátí odcvičené tréninky (záznamy) od nejnovějšího, stejným stránkováním jako cviky a potraviny (velikost stránky nejvýše 50): den, název, kolik cviků je odškrtnutých z kolika, součet plánovaných sérií odškrtnutých cviků (kardio sérii nemá) a objem ze zapsaných sérií (0, když žádné nejsou). Trvání ani hodnocení se zatím neukládají, proto je historie neukazuje. `GET /{id}` vrátí záznam tak, jak byl trénink v ten den naplánovaný, s odškrtnutými cviky, zapsanými sériemi a rekordy; pozdější změny plánu se ho netýkají. `DELETE /{id}` záznam smaže, stejné jako vzít zpět všechna jeho odškrtnutí (smazáním dnešního se trénink odemkne). Cizí záznam vrátí 404.
- Plán se upravuje stejně, ať je vygenerovaný, nebo vlastní: `POST/PUT/DELETE /api/training/plan/days[/{dayId}]` přidá, upraví a smaže trénink (název, den 1 až 7, zaměření; na jeden den nejvýše jeden trénink, jinak 409, plán je vrací seřazené podle dne), `POST/PUT/DELETE .../days/{dayId}/exercises[/{itemId}]` přidá cvik z katalogu (série × opakování, série × sekundy, nebo kardio v minutách), změní jeho parametry nebo ho odebere a `POST .../exercises/{itemId}/move` ho posune o místo nahoru či dolů. Každá úprava vrací celý plán a přepočítá odhad délky tréninku. Plán nese jen id cviků, popis cviku je na `GET /api/exercises/{id}`.
- Odškrtávání cviků a záznamy tréninků: první odškrtnutí cviku v daný den zkopíruje trénink z plánu do záznamu (`workout_session` s cviky v `session_exercise`) a od té chvíle den ukazuje a počítá tento záznam, ať se s plánem stane cokoli, takže ani změna, nahrazení či smazání plánu nic z odcvičeného nemění. Na jeden den je nejvýše jeden záznam; zanikne, když se odebere poslední odškrtnutí. `GET /api/training/progress?date=YYYY-MM-DD` vrátí id odškrtnutých cviků, záznam toho dne (nebo `null`) a průběh týdne (Po–Ne): `weekPlanned` = dny se záznamem nebo ty, které plán ještě plánuje (od dne svého vzniku, tréninky bez cviků se nepočítají), `weekCompleted` = záznamy s odškrtnutými všemi cviky; bez plánu se počítají jen záznamy. `PUT /api/training/progress/{itemId}?date=...` s tělem `{"done": true}` cvik odškrtne, s `false` odškrtnutí zruší (id je id cviku v plánu). Bez záznamu musí cvik patřit tréninku aktuálního plánu v den, který je v `date` (jinak 400), a den nesmí být v budoucnosti; den se záznamem přijímá jen cviky z něj (jinak 409). `DELETE /api/training/progress?date=...` odebere všechna odškrtnutí dne i se záznamem.
- Série (váha a opakování): `PUT /api/training/progress/{itemId}/sets?date=` s tělem `{"sets": [{"reps": 8, "weightKg": 60}, ...], "effort": "OK"}` zapíše série cviku a nahradí dřívější (prázdný seznam je smaže, odškrtnutí zůstane). Zápis cvik i odškrtne a založí záznam dne, když ještě není. `effort` říká, jak těžké to bylo (`EASY`, `OK`, `HARD`, `TOO_HARD`; nepovinné, bez odpovědi platí jako `OK`). Série mají jen cviky s opakováními (ne časované a kardio), nejvýše 20, opakování 1 až 100, váha 0 až 1000 kg nebo prázdná (vlastní váha). Vzít zpět odškrtnutí znamená smazat i série cviku. Objem tréninku je součet opakování × váha zapsaných sérií. `GET /api/training/progress/last-sets?exerciseId=&before=` vrátí, co uživatel v cviku udělal naposledy před daným dnem; s `&sets=&repsMin=&repsMax=` (co je teď v plánu) i `suggestion`, série na tentokrát, které zápis ukazuje šedě jako cíl (ukládá se jen to, co uživatel vyplní). Cviky záznamu nesou série (`sets`), hodnocení (`effort`), cíl na příště (`next`, jen dokud cvik nebyl zapsán v pozdější den) a rekordy (`bests`): cvik má rekord, když série překonají všechno, co uživatel v něm udělal v dřívějších dnech, a to nejtěžší váhu, odhad jednorepého maxima (Epley, váha × (1 + opakování / 30)) nebo u sérií bez váhy počet opakování. První zápis cviku je jen základ, rekord to není. Rekordy se počítají při čtení záznamu a neukládají se.
- Postupné zvyšování zátěže (dvojitá progrese): váha zůstává a přibývají opakování, dokud všechny série nedosáhnou horní hranice rozsahu z plánu (`INCREASE`: o krok víc, opakování zase od spodní hranice; krok je 2,5 kg, u jednoruček 2 kg). Jinak `MORE_REPS` (o opakování víc), `ALL_SETS` (horní hranice ano, ale chyběly série), `RETRY` (minule pod minimem toho dne) a `DECREASE` (dvakrát po sobě pod minimem: o krok méně). Posuzují a mění se jen série s nejvyšší váhou, lehčí (rozcvičovací) se přebírají. Hodnocení to přebíjí: `EASY` přidá krok hned (opakování od spodní hranice), `HARD` zopakuje stejnou váhu i opakování (`REPEAT`), `TOO_HARD` krok ubere i po splněných opakováních. Nesplněné minimum má přednost před `EASY` i `HARD`. U vlastní váhy se mění jen opakování (`EASY` o 2 víc, `TOO_HARD` o 2 méně). Cíl na příště se neukládá: počítá se ze zapsaných sérií a hodnocení cviku napříč všemi plány.
- Zámek dnešního dne: jakmile je dnes cokoli odškrtnuté (existuje dnešní záznam), je zamčený trénink plánu na dnešní den v týdnu, aby se nezměnil pod rukama. Nejde upravit, přesunout ani smazat, nejde do něj přidat, v něm změnit, odebrat ani posunout cvik a na dnešní den nejde přidat ani přesunout jiný trénink; vrátí 409 s vysvětlením. Zamyká se den, ne trénink, ze kterého záznam vznikl, takže ho neotevře ani nahrazení plánu po prvním odškrtnutí. Dřívější dny zámek nepotřebují, jsou uložené jako záznamy, a budoucí nemají nic odškrtnuté. Plán jde nahradit i smazat kdykoli. Zámek se neukládá, vyplývá z dnešního záznamu a odemkne se odebráním odškrtnutí (nebo `DELETE .../progress`). Zamčený trénink nese v odpovědi s plánem `locked: true`.
- Plán se skládá z ručně sestavených šablon (id cviků z Wgeru): `training-setups.csv` (sestavy vybavení: posilovna, velká činka + jednoručky + kladky, velká činka + jednoručky, jednoručky + kladky, jednoručky, vlastní váha; bez lavice, protože ta není mezi volbami vybavení), `training-splits.csv` (dny týdne podle počtu tréninků a cíle) a `training-templates.csv` (cviky v pořadí důležitosti). Požadavky na vybavení jsou u sestav, ne u cviků, protože Wger u strojů vybavení neuvádí. Posilovnu se stroji říká příznak `gymAccess` v profilu (`PUT /api/profile/goals`), jednoručky, velká činka a kladky odpovídají Wger vybavení 3, 1 a 12. Kdo má velkou činku nebo kladky bez jednoručků, dostane plán pro vlastní váhu. Přidání sestavy nebo úpravy šablon jsou jen změny v těchto souborech.
- Úroveň a cíl určují série, opakování a pauzy, délka tréninku počet cviků: hlavní cviky se nevypouštějí (nejdřív se ubírají série), časované cviky na core mají vyhrazený čas, ostatní cviky se přidávají, dokud se vejdou. Cíle redukce a kondice přidávají 10 minut kardia na konec tréninku. Test ověřuje, že se v týdnu procvičí všechny hlavní svalové skupiny, pokud uživatel týdně trénuje aspoň 180 minut.

### Statistiky
- `GET /api/training/statistics` vrátí vše pro stránku Statistiky, spočítané při čtení ze záznamů tréninků (nic se neukládá navíc): `workouts` (den, zda je odškrtnuté všechno, objem), `exercises` (cviky se zapsanými sériemi, po dnech nejtěžší váha, odhad 1RM, nejvíc opakování s vlastní vahou, objem) a `records` (osobní rekordy se stejným pravidlem jako v historii). Vše od nejstaršího; období filtruje frontend. Smazaný záznam ze statistik zmizí.
- Hmotnost: `GET /api/profile/weight` vrátí `currentKg` (váha z profilu), `targetKg` (cílová váha z cílů) a `entries` (zapsané váhy po dnech od nejstarší). `PUT /api/profile/weight` s `{"date": "YYYY-MM-DD", "weightKg": 79.4}` zapíše dnešní váhu (jeden záznam na den, další ho přepíše) a nastaví ji v profilu, takže ji použije i výpočet nutričního cíle. Záznam vznikne i při uložení osobních údajů, pokud se v nich váha změnila. Historie se zapisuje od zavedení této funkce, starší váhy se nedoplňují.
