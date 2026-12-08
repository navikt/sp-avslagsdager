# sp-avslagsdager

Domeneapp for avslagsdager i sykepenger. Saksbehandler vurderer oppholdskravet (folketrygdloven § 8-9) for enkeltdager i Speil, og appen lagrer vurderingene.

## Hva appen gjør

- **Beregning:** Svarer på behovet `Avslagsdager` fra Spleis med avslagsdagene i beregningsperioden og ID-en til grunnlaget.
- **Grunnlag:** Hvert svar lagres som et grunnlag for løpende vilkår, med dagene der oppholdskravet må vurderes. Appen finner slike dager ut fra oppholdene utenfor EØS som personen har oppgitt i søknadene. Grunnlaget kan hentes over API-et med ID-en fra Spleis. Spesialist bruker det til å stoppe automatisk godkjenning og legge på varsel.
- **Vurdering:** Når saksbehandler har vurdert oppholdskravet i Speil, lagrer appen vurderingen og sier fra til Spleis, så den kan beregne på nytt.

## Integrasjoner

- **Mottar** behov fra Spleis på rapiden.
- **Henter** søknadene bak behovet fra Spedisjon.
- **Svarer** med løsningen på rapiden.
- **Sender** endrede avslagsdager til Spleis og saksbehandlerens handling til Spesialist på rapiden.
- **Svarer** på HTTP-kall fra Speil, som lagrer vurderinger og viser saksbehandlerens handlinger. Appen sjekker tilgangen til personen med tilgangsmaskinen.

## Bygge og teste

Med `EKSPONER_OPENAPI=true` eksponerer appen `/api/openapi.json` og Swagger UI på `/api/swagger`.

Bygg og kjør testene:

```shell
./gradlew build -x addKtlintFormatGitPreCommitHook
```

## Moduler

- `sp-avslagsdager`: selve appen.
- `migreringer`: Flyway-migreringer for databasen.
- `opprydding-dev`: svarer på `slett_person` på rapiden i dev og sletter dataene appen har lagret om personen.

## Henvendelser

Spørsmål knyttet til koden eller prosjektet kan stilles som issues her på GitHub.

### For Nav-ansatte

Interne henvendelser kan sendes via Slack i
kanalen [#sykepenger-værsågod](https://nav-it.slack.com/archives/C019637N90X).

## Kode generert av GitHub Copilot

Dette repoet bruker GitHub Copilot til å generere kode.
