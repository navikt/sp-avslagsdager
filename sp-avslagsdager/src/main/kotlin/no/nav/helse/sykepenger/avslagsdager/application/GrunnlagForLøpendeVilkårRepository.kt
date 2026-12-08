package no.nav.helse.sykepenger.avslagsdager.application

import no.nav.helse.sykepenger.avslagsdager.domain.GrunnlagForLøpendeVilkår
import no.nav.helse.sykepenger.avslagsdager.domain.GrunnlagForLøpendeVilkårId
import no.nav.helse.sykepenger.avslagsdager.domain.Periode

internal interface GrunnlagForLøpendeVilkårRepository {
    fun lagre(grunnlag: GrunnlagForLøpendeVilkår)

    fun finnOrNull(id: GrunnlagForLøpendeVilkårId): GrunnlagForLøpendeVilkår?

    /** Det sist lagrede grunnlaget for personen og nøyaktig denne beregningsperioden. */
    fun finnSiste(
        fødselsnummer: String,
        periode: Periode,
    ): GrunnlagForLøpendeVilkår?
}

/** Et grunnlag for en annen person skal se ut som at det ikke finnes, så ingen får vite at ID-en er i bruk. */
internal fun GrunnlagForLøpendeVilkårRepository.finnForPerson(
    id: GrunnlagForLøpendeVilkårId,
    fødselsnummer: String,
) = finnOrNull(id)?.takeIf { it.innhold.behov.fødselsnummer == fødselsnummer }
