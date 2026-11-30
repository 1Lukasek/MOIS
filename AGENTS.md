# FitPlanner project notes

## Structure

- `Backend/` is the Java 25 / Spring Boot REST API. Controllers expose endpoints under `/api/`; MySQL persistence uses Spring Data JPA.
- `front/` is the React 19 + TypeScript frontend built with Vite 8 and Tailwind CSS 4.
- The frontend is currently a UI prototype and does not yet call the backend API.

## Run the full stack

From the repository root, run `docker compose up --build`. This starts MySQL, the backend, and the static frontend served by Nginx:

- Frontend: `http://localhost:5173`
- Backend: `http://localhost:8080`
- MySQL from the host: `localhost:3307`

Nginx proxies frontend requests under `/api/` to the backend container. The backend connects to the `db` service on port `3306`; local non-Docker runs keep using `localhost:3307`.

Set `JWT_SECRET` (at least 32 bytes) and `MYSQL_ROOT_PASSWORD` in a root `.env` file before starting Compose. `.env` and `Backend/secrets.properties` must not be committed.

## Useful commands

- Frontend production build: `cd front && npm install && npm run build`
- Backend tests/build: `cd Backend && .\\mvnw.cmd test` (Windows) or `./mvnw test`
- Stop services without deleting data: `docker compose down`
- Remove services and their database volume: `docker compose down -v`

When editing the frontend, preserve its existing Vite/Figma Make configuration and Tailwind CSS v4 conventions. Backend authentication uses JWT; all API endpoints except `/api/auth/**` require a bearer token.
