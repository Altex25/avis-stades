# ADR 0012 — A catalogue of stadiums that only grows, searched on the server

- Status: accepted
- Date: 2026-12-24
- Issue: #13 (first item of #16)

## Context

US05 lets a supporter find a stadium by its name, city or club. Until now the `stadium` table was empty everywhere, and
it knew a single resident club for each stadium. The members of the association travel in France and in Europe, and
reviews (US07), averages (US06) and drafts (US11) will all point to a stadium: its model is costly to change later. The
catalogue will be completed over time, by migration at first, then by administrators from the application (US17, #112).

## Decision

- **A stadium is in the catalogue because members travel to it.** The clubs of the first division of the five main
  leagues for the 2026-2027 season (England, Spain, France, Germany, Italy) and five stadiums of Hauts-de-France
  (Valenciennes, Amiens, Boulogne, Dunkerque, Beauvais) are only its starting point: 99 stadiums and 101 clubs. The sixteen
  missing stadiums of the French second division of 2026-2027 followed on 26 December 2026 (#125).
- **A stadium is never deleted.** A relegation changes nothing; when a club moves, its row in `club` points to the other
  stadium. A stadium may have no club, one or several (San Siro, Stadio Olimpico), and keeps its reviews. The league is
  not recorded, since it changes every season.
- **One displayed name, every other name searchable.** Cities are written in French, stadiums under the name in common
  use, clubs under their usual French name. Former names, sponsors and local city names go to `stadium.other_names`,
  abbreviations to `club.short_names`. Countries have their French name in `country`; England has the code `GB-ENG`, so
  that it does not read « Royaume-Uni ».
- **Each stadium has a `slug`**, unique and readable, used in the address of its page. It does not change once
  delivered, even if the stadium is renamed.
- **The data come from Wikidata** (CC0), extracted on 24 December 2026 from the clubs whose current league (`P118`) is
  one of the five, with their venue (`P115`), its city, coordinates and capacity, then corrected by hand: stadiums a club
  has left (Griffin Park, Sarrià, Dreisamstadion, Charléty), the temporary home of Real Betis (La Cartuja), districts
  given as cities, names in use and some capacities. A stadium a club has left for a while is not another name of its
  temporary home: Benito Villamarín will be a stadium of its own. Capacities are indicative.
- **One migration per country** delivers them (`V8` to `V12`), in every environment: they are real data. A correction or
  an addition is a new migration, whose template is in the README.
- **The search runs on the server**, in PostgreSQL. `search_text` lowers the case, removes accents with the `unaccent`
  extension and turns everything but letters and digits into spaces, for the catalogue and for the typed text alike.
  Every typed word must start a word of the names, city, country, clubs or abbreviations of the stadium. The typed text is
  always a bound parameter. Each text is normalised once and repeated words are dropped, so that a search of fifty words
  costs about as much as a search of one.
- **The `stadiums` module reads its tables with `JdbcClient`**, without a JPA entity: the application never writes them
  today (since ADR 0018 it writes their photos), and the other modules refer to a stadium by its identifier.

## Consequences

- « om » finds the Vélodrome without bringing back every « Rome » or « Côme », but « drome » finds nothing and a typing
  mistake is not corrected; the message then says to check the spelling, or that the stadium may not be referenced yet.
- `pg_trgm`, suggested by #13, is not used and nothing is indexed for the search: a hundred rows are read in full. This
  is to be reviewed beyond a thousand stadiums.
- `unaccent` must be available: it is one of the default extensions of Clever Cloud, and a trusted one, which the owner of
  the database can create.
- The search is public and has no rate limit of its own; this is left to the hardening of the application (T11, #23).
- Coordinates are stored but not returned by the API; the map is a separate story (US16, #111), which the scoping
  documents place in V2.
- Load is measured on the packaged application on a developer's computer (`infra/load/stadium-search.js`). This does not
  prove that the much smaller recette instance would hold 200 simultaneous users.
- Tests check rules and a few known stadiums, never the size of the catalogue, so that it can grow.

## Alternatives considered

- **Filtering in the browser**: enough for a hundred stadiums, but the protection against injections and the response
  time under load, required by #13, are properties of the API. To be reviewed with offline use (US11).
- **A single resident club on the stadium**: wrong for two of the 99 stadiums, and costly to change once reviews exist.
- **Importing from Wikidata automatically**: its errors would reach the application without anyone reading them.
