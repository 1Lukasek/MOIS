# MOIS
Skupinový projekt do předmětu MOIS

# Zadání
FitPlanner – Inteligentní plánovač tréninku a jídelníčku

FitPlanner je webová aplikace určená pro plánování a evidenci sportovních aktivit a stravování. Uživatelům umožní vytvářet a upravovat tréninkové plány, sestavovat jídelníčky, sledovat příjem kalorií a makroživin a vyhodnocovat dlouhodobý pokrok. Součástí aplikace bude AI asistent, který na základě požadavků zadaných přirozeným jazykem dokáže upravovat tréninkové plány a jídelníčky. Aplikace bude rovněž využívat externí službu pro získávání nutričních informací o potravinách. Cílem projektu je nabídnout uživatelům jednotné a přehledné prostředí, které jim usnadní plánování tréninku i stravování a přizpůsobování jejich individuálním potřebám.

# Lokální spuštění

Požadavky: Docker s Docker Compose.

Před prvním spuštěním vytvořte v kořenové složce soubor `.env` s proměnnými `MYSQL_ROOT_PASSWORD` a `JWT_SECRET`. JWT secret musí mít alespoň 32 bajtů; lze ho vygenerovat například příkazem `openssl rand -base64 48`. Soubor `.env` je ignorovaný Gitem a nesdílejte ho.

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
Figma návrh:
https://www.figma.com/make/EHEOMz447sJQMIj2ZNNPGU/Vocabulary-Learning-App?fullscreen=1&t=EHdvjBqzUAGSGKWv-1
Chat s botem co udělal zadání:
https://chatgpt.com/share/6abe6383-c28c-83ed-87b9-fdf66495e78c
