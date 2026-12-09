# FitPlanner project notes

## Structure

- `Backend/` is the Java 25 / Spring Boot REST API. Controllers expose endpoints under `/api/`; MySQL persistence uses Spring Data JPA.
- `front/` is the React 19 + TypeScript frontend built with Vite 8 and Tailwind CSS 4.
- The frontend uses the authenticated backend API for training plans, Open Food Facts search, locally translated Czech food names, cached product details, per-user meal entries, and the Gemini assistant. The assistant only proposes changes; they are stored after the user confirms them. Weekly plans and meal presets still come from CSV templates.

## Run the full stack

From the repository root, run `docker compose up --build`. This starts MySQL, the local LibreTranslate service, the backend, and the static frontend served by Nginx:

- Frontend: `http://localhost:5173`
- Backend: `http://localhost:8080`
- MySQL from the host: `localhost:3307`

Nginx proxies frontend requests under `/api/` to the backend container. The backend connects to the `db` service on port `3306` and uses the local LibreTranslate `translator` service for product names; local non-Docker runs keep using `localhost:3307` for MySQL and need to configure `FOOD_TRANSLATION_BASE_URL`.
Register or sign in through the frontend before using the protected food and meal APIs. Search Open Food Facts explicitly (not as-you-type, to respect its rate limit); full product details are cached on first use. Nutrition is stored per 100 g; meal portions are calculated from the selected gram amount and persisted per account and date. The Vite dev/preview servers proxy `/api` to `http://localhost:8080` (override with `BACKEND_URL` if needed).

Set `JWT_SECRET` (at least 32 bytes) and `MYSQL_ROOT_PASSWORD` in a root `.env` file before starting Compose. Add `GEMINI_API_KEY` for `/api/ai/chat`. Changing `MYSQL_ROOT_PASSWORD` without recreating the MySQL volume breaks the backend until you revert the password or run `docker compose down -v`. `.env` and `Backend/secrets.properties` must not be committed.

## Useful commands

- Frontend production build: `cd front && npm install && npm run build`
- Backend tests/build: `cd Backend && .\\mvnw.cmd test` (Windows) or `./mvnw test`
- Stop services without deleting data: `docker compose down`
- Remove services and their database volume: `docker compose down -v`

When editing the frontend, preserve its existing Vite/Figma Make configuration and Tailwind CSS v4 conventions. Backend authentication uses JWT; all API endpoints except `/api/auth/**` require a bearer token.
