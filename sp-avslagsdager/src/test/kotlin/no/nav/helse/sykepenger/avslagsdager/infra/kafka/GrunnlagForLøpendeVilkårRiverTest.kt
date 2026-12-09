package no.nav.helse.sykepenger.avslagsdager.infra.kafka

import com.github.navikt.tbd_libs.rapids_and_rivers.test_support.TestRapid
import no.nav.helse.sykepenger.avslagsdager.domain.Oppholdskravvurdering
import no.nav.helse.sykepenger.avslagsdager.domain.OppholdskravvurderingResultat
import no.nav.helse.sykepenger.avslagsdager.domain.Periode
import no.nav.helse.sykepenger.avslagsdager.domain.SvarPåOppholdskrav
import no.nav.helse.sykepenger.avslagsdager.infra.db.Database
import no.nav.helse.sykepenger.avslagsdager.infra.db.DatabaseTest
import no.nav.helse.sykepenger.avslagsdager.infra.spedisjon.FakeSpedisjon
import no.nav.sykepenger.libs.testing.testdata.lagIdentitetsnummer
import org.intellij.lang.annotations.Language
import org.junit.jupiter.api.Test
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.test.assertEquals

internal class GrunnlagForLøpendeVilkårRiverTest : DatabaseTest() {
    private val spedisjon = FakeSpedisjon()
    private val rapid =
        TestRapid().apply {
            AvslagsdagerRiver(this, Database.transaksjonProvider, spedisjon.søknadsoppslag)
            GrunnlagForLøpendeVilkårRiver(this, Database.transaksjonProvider)
        }

    @Test
    fun `dagene til vurdering har yrkesaktivitetene dagen er til vurdering for, ikke a1 som har ferie`() {
        // Given
        val søknadA1 = spedisjon.sendtSøknad(FØDSELSNUMMER, utlandsopphold = listOf(Periode(5.jan, 5.jan)), ferie = listOf(Periode(5.jan, 5.jan)))
        val søknadA2 = spedisjon.sendtSøknad(FØDSELSNUMMER)
        val id =
            grunnlagFraSpleis(
                yrkesaktivitet(A1, sykedager(1.jan, 4.jan) + dager(5.jan, 5.jan, "FERIEDAG") + sykedager(6.jan, 31.jan), søknadA1),
                yrkesaktivitet(A2, sykedager(1.jan, 31.jan), søknadA2),
            )

        // When
        rapid.sendTestMessage(behov(id))

        // Then
        assertEquals(2, rapid.inspektør.size)
        assertEquals(FØDSELSNUMMER, rapid.inspektør.key(1))
        val løsning =
            rapid.inspektør
                .message(1)
                .path("@løsning")
                .path("GrunnlagForLøpendeVilkår")
        assertEquals(
            jacksonObjectMapper().readTree(
                """
                {
                  "dagerTilVurdering": [
                    { "dato": "2026-01-05", "yrkesaktiviteterTilVurdering": [{ "yrkesaktivitetstype": "ARBEIDSTAKER", "organisasjonsnummer": "$A2" }] }
                  ],
                  "vurderteDager": []
                }
                """,
            ),
            løsning,
        )
    }

    @Test
    fun `de vurderte dagene har yrkesaktivitetene dagen ville vært til vurdering for`() {
        // Given
        val søknadA1 = spedisjon.sendtSøknad(FØDSELSNUMMER, utlandsopphold = listOf(Periode(5.jan, 6.jan)))
        lagreOppfyltVurdering(dager = listOf(5.jan))
        val id = grunnlagFraSpleis(yrkesaktivitet(A1, sykedager(1.jan, 31.jan), søknadA1))

        // When
        rapid.sendTestMessage(behov(id))

        // Then
        val løsning =
            rapid.inspektør
                .message(1)
                .path("@løsning")
                .path("GrunnlagForLøpendeVilkår")
        assertEquals(
            jacksonObjectMapper().readTree(
                """
                {
                  "dagerTilVurdering": [
                    { "dato": "2026-01-06", "yrkesaktiviteterTilVurdering": [{ "yrkesaktivitetstype": "ARBEIDSTAKER", "organisasjonsnummer": "$A1" }] }
                  ],
                  "vurderteDager": [
                    { "dato": "2026-01-05", "yrkesaktiviteter": [{ "yrkesaktivitetstype": "ARBEIDSTAKER", "organisasjonsnummer": "$A1" }] }
                  ]
                }
                """,
            ),
            løsning,
        )
    }

    @Test
    fun `et ukjent grunnlag gir ingen løsning`() {
        // When
        rapid.sendTestMessage(behov(UUID.randomUUID().toString()))

        // Then
        assertEquals(0, rapid.inspektør.size)
    }

    @Test
    fun `et grunnlag for en annen person gir ingen løsning`() {
        // Given
        val id = grunnlagFraSpleis(yrkesaktivitet(A1, sykedager(1.jan, 31.jan)))

        // When
        rapid.sendTestMessage(behov(id, fødselsnummer = lagIdentitetsnummer()))

        // Then
        assertEquals(1, rapid.inspektør.size)
    }

    @Test
    fun `behov som allerede har en løsning, ignoreres`() {
        // Given
        val id = grunnlagFraSpleis(yrkesaktivitet(A1, sykedager(1.jan, 31.jan)))
        val medLøsning = behov(id).replace("\"@behov\"", "\"@løsning\": { \"GrunnlagForLøpendeVilkår\": {} }, \"@behov\"")

        // When
        rapid.sendTestMessage(medLøsning)

        // Then
        assertEquals(1, rapid.inspektør.size)
    }

    private fun lagreOppfyltVurdering(dager: List<LocalDate>) {
        val resultat =
            Oppholdskravvurdering.vurder(
                fødselsnummer = FØDSELSNUMMER,
                behandlingId = UUID.randomUUID(),
                dager = dager,
                svar = SvarPåOppholdskrav(eøsBorger = true, oppholdIGodkjentOmråde = true, unntakAndreLedd = null, godkjentOppholdInntilFireUker = null),
                fritekstbegrunnelse = "Begrunnelse",
                journalpostId = emptyList(),
                saksbehandlerIdent = "A123456",
                vurdertTidspunkt = Instant.parse("2026-01-10T12:00:00Z"),
            )
        transaksjon { it.oppholdskravvurderinger.lagre((resultat as OppholdskravvurderingResultat.Vurdert).vurdering) }
    }

    private fun grunnlagFraSpleis(vararg yrkesaktiviteter: Map<String, Any>): String {
        val avslagsdager =
            mapOf("fom" to 1.jan.toString(), "tom" to 31.jan.toString(), "yrkesaktiviteter" to yrkesaktiviteter.toList())

        @Language("JSON")
        val behov = """
        {
          "@event_name": "behov",
          "@id": "${UUID.randomUUID()}",
          "@behov": ["Avslagsdager"],
          "fødselsnummer": "$FØDSELSNUMMER",
          "Avslagsdager": ${jacksonObjectMapper().writeValueAsString(avslagsdager)}
        }
        """
        rapid.sendTestMessage(behov)
        return rapid.inspektør
            .message(rapid.inspektør.size - 1)
            .path("@løsning")
            .path("Avslagsdager")
            .path("grunnlagForLøpendeVilkårId")
            .asString()
    }

    private companion object {
        val FØDSELSNUMMER = lagIdentitetsnummer()

        const val A1 = "111111111"
        const val A2 = "222222222"

        val Int.jan: LocalDate get() = LocalDate.of(2026, 1, this)

        fun dager(
            fom: LocalDate,
            tom: LocalDate,
            dagtype: String,
        ) = Periode(fom, tom).dager().map { mapOf("dato" to it.toString(), "dagtype" to dagtype) }

        fun sykedager(
            fom: LocalDate,
            tom: LocalDate,
        ) = dager(fom, tom, "SYKEDAG")

        fun yrkesaktivitet(
            organisasjonsnummer: String,
            sykdomstidslinje: List<Map<String, String>>,
            vararg søknader: FakeSpedisjon.SendtSøknad,
        ) = mapOf(
            "yrkesaktivitetstype" to "ARBEIDSTAKER",
            "organisasjonsnummer" to organisasjonsnummer,
            "sykdomstidslinje" to sykdomstidslinje,
            "søknadMeldingsreferanseIder" to søknader.map { it.meldingsreferanseId.toString() },
        )

        fun behov(
            grunnlagForLøpendeVilkårId: String,
            fødselsnummer: String = FØDSELSNUMMER,
        ): String {
            @Language("JSON")
            val behov = """
            {
              "@event_name": "behov",
              "@id": "${UUID.randomUUID()}",
              "@behov": ["GrunnlagForLøpendeVilkår"],
              "fødselsnummer": "$fødselsnummer",
              "GrunnlagForLøpendeVilkår": { "grunnlagForLøpendeVilkårId": "$grunnlagForLøpendeVilkårId" }
            }
            """
            return behov
        }
    }
}
