# ADR 0006 — Hosting on Clever Cloud, with on-demand deployment to recette

- Status: accepted
- Date: 2026-11-16
- Issue: #6

## Context

The scoping phase chose a French platform as a service: the association has no system administrator, data must
stay in France or the European Union, backups and scaling must be handled by the host, and the budget is small.
The platform is a single Spring Boot jar that serves the PWA (ADR 0002) and needs PostgreSQL 17 with PostGIS
(ADR 0005). Every merge on `develop` must reach the recette environment (ADR 0001) without manual steps.

## Decision

- **Host**: Clever Cloud, Paris region.
- **Application**: Java with Maven build, `XS` instance (1 GiB) at runtime since 26 December 2026, `nano` (512 MiB)
  before, with a dedicated `S` build instance for the Maven and Angular build. Its environment variables:

  | Variable | Value | Purpose |
  | --- | --- | --- |
  | `APP_FOLDER` | `backend` | Maven module of the monorepo |
  | `CC_JAVA_VERSION` | `25` | Java version of the project |
  | `CC_MAVEN_PROFILES` | `frontend` | builds the PWA into the jar (ADR 0002) |
  | `CC_MAVEN_BUILD_GOAL` | `package -DskipTests` | tests already ran in CI; they need Docker |
  | `CC_RUN_COMMAND` | `java -XX:MaxRAMPercentage=50 -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=48m -Xss512k -jar ${APP_HOME}/backend/target/avis-stades.jar` | starts the jar, not Maven, with a bounded memory |
  | `CC_HEALTH_CHECK_PATH` | `/avis-stades/actuator/health/readiness` | deployment succeeds only when the application is ready |
  | `SPRING_PROFILES_ACTIVE` | `recette` | reads the `POSTGRESQL_ADDON_*` variables |

- **Address**: `https://recette.alexandrepy.fr/avis-stades/`. The domain is registered at OVHcloud; the
  `recette` subdomain is a CNAME to `domain.par.clever-cloud.com.`, and Clever Cloud routes the `/avis-stades`
  path to the application without stripping it (ADR 0002). The apex domain stays at OVHcloud: serving
  `alexandrepy.fr/avis-stades` would require pointing the whole domain, and the site it hosts, to Clever Cloud.
  Production (T07) follows the same pattern at `https://app.alexandrepy.fr/avis-stades/`.
- **Database**: PostgreSQL 17 add-on, plan XXS Tiny, linked to the application, which injects the connection
  variables. PostGIS is one of the default extensions; the first Flyway migration enables it. The connection
  requires TLS (`sslmode=require`).
- **On-demand deployment** (`.github/workflows/deploy-recette.yml`): the workflow is started by hand on
  `develop`. It refuses a commit whose CI run on `develop` is not green, or that is no longer the tip of `develop`
  (re-running an old run would roll recette back), pushes the commit with Clever Tools,
  waits for the readiness probe, then runs the Playwright smoke test against the public recette URL. Until
  December 2026 every green merge on `develop` was deployed automatically; recette now changes only when someone
  chooses to deploy, so that a test campaign is not interrupted by a merge and fewer builds run.
- **Credentials**: `CLEVER_TOKEN` and `CLEVER_SECRET` are secrets of the GitHub environment `recette`, which only
  accepts deployments from `develop`; `CLEVER_APP_ID` and `RECETTE_URL` are variables of that environment. The
  secrets are given to the single step that calls Clever Tools, never to the steps that install or run npm
  packages. Clever Tools is pinned with a lockfile in `.github/deploy`, installed without install scripts, and
  updated by Dependabot. These tokens give access to the whole Clever Cloud account: production (T07) goes to a
  separate organisation, with its own deployment credentials.
- **Sobriety** (`.github/workflows/recette-power.yml`): recette is stopped every evening at 19:00 UTC and started
  again by a deployment or by running the workflow manually with `start`.

## Consequences

- No server to administer; deployment, restart and rollback go through Clever Cloud and GitHub.
- Clever Cloud rebuilds the jar from the deployed commit instead of reusing the CI artifact: same sources and
  pinned versions, not the same binary as the one tested and analysed in CI. The smoke test against recette, run
  after every deployment, is the compensating control.
- Estimated monthly cost of recette, excluding tax (application instances are billed per second; prices of the
  public Clever Cloud API, November 2026): about 4 € for the `XS` instance running about 10 hours on working
  days, twice the price of `nano`, a few cents per build on the `S` instance, plus the PostgreSQL plan (about 5 €,
  to be confirmed on the first invoice). Total: under 10 € per month.
- The JVM had to fit in the 512 MiB of the `nano` instance. With `MaxRAMPercentage=70`, the heap could reach 358 MiB
  on top of about 180 MiB of classes, compiled code and threads: since US01, the instance killed the application
  during start-up (#75). The heap was then capped at half of the memory (256 MiB), only the C1 compiler runs and the
  code cache and thread stacks are smaller, which kept the memory committed by the JVM around 415 MiB, measured
  with one CPU. Peak performance is slightly lower, which recette does not need. The application
  grew past this budget with the photos and the stories of v0.5.0: on 26 December 2026, it froze twice during start-up
  on `nano`, without any message, and the same commit started in 9 seconds on `XS`. The same options are kept.
- The add-on provides a single database role that owns the database, used both by Flyway and by the application.
  Separating a migration role from a role limited to data access is left to production (T07).
- TLS ends at the Clever Cloud proxy; the application reads the `X-Forwarded-*` headers so that HSTS and `Secure`
  cookies apply. The proxy appends the client address to the `X-Forwarded-For` sent by the client instead of
  replacing it (checked on recette, #73), so Tomcat's `RemoteIpValve` (`server.forward-headers-strategy=native`)
  reads that list from the right and trusts only the load balancers listed in `CC_REVERSE_PROXY_IPS`, loopback and
  private ranges (`server.tomcat.remoteip.internal-proxies`). Links sent by e-mail are built from a configured base
  URL, never from the request.
- Deployment logs are kept quiet in the public GitHub Actions logs; application logs must never contain personal
  data or secrets.
- Recette is public. Before accounts exist (US01), it gets a `noindex` header and a visible "test environment"
  banner, so that nobody enters real personal data there.
- When recette is stopped, its URL answers with an error page from Clever Cloud until it is started again.

## Alternatives considered

- **VPS in France with Docker Compose** (plan B of the scoping phase): cheaper at constant load, but the system,
  backups, TLS certificates and updates would be the association's responsibility.
- **Container deployment (Docker application)**: deploys the image built in CI, but requires a Dockerfile and an
  image registry, which ADR 0002 avoided.
- **Recette always on**: simpler, but runs for nothing outside working hours, against the scoping's sobriety
  requirement (recette switched off outside working hours).
