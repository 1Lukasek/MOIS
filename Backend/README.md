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

Při prvním spuštění se stáhne katalog cviků (Wger) a potravin (Open Food Facts).
