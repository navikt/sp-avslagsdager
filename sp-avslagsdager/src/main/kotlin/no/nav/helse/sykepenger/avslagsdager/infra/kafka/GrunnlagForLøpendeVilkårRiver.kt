package no.nav.helse.sykepenger.avslagsdager.infra.kafka

import com.github.navikt.tbd_libs.rapids_and_rivers.JsonMessage
import com.github.navikt.tbd_libs.rapids_and_rivers.River
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageContext
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageMetadata
import com.github.navikt.tbd_libs.rapids_and_rivers_api.RapidsConnection
import io.micrometer.core.instrument.MeterRegistry
import no.nav.helse.sykepenger.avslagsdager.application.Transaksjonskontekst
import no.nav.helse.sykepenger.avslagsdager.application.finnForPerson
import no.nav.helse.sykepenger.avslagsdager.domain.GrunnlagForLøpendeVilkårId
import no.nav.helse.sykepenger.avslagsdager.domain.Yrkesaktivitet
import no.nav.helse.sykepenger.avslagsdager.rammeverk.rest.TransaksjonProvider
import no.nav.sykepenger.libs.logging.MdcKey
import no.nav.sykepenger.libs.logging.loggError
import no.nav.sykepenger.libs.logging.loggInfo
import no.nav.sykepenger.libs.logging.medMdc
import java.util.UUID

/**
 * Svarer Spesialist med dagene til vurdering og de vurderte dagene i et grunnlag for løpende vilkår, og hvilke
 * yrkesaktiviteter hver dag er eller var til vurdering for. Spesialist bruker svaret i automatiseringen, der den ikke
 * har et saksbehandlertoken til REST-API-et.
 * Et ukjent grunnlag, eller et grunnlag for en annen person, får ikke svar.
 */
internal class GrunnlagForLøpendeVilkårRiver(
    rapidsConnection: RapidsConnection,
    private val transaksjonProvider: TransaksjonProvider<Transaksjonskontekst>,
) : River.PacketListener {
    init {
        River(rapidsConnection)
            .apply {
                precondition {
                    it.requireValue("@event_name", "behov")
                    it.requireAllOrAny("@behov", listOf(BEHOV))
                    it.forbid("@løsning")
                }
                validate {
                    it.requireKey("fødselsnummer")
                    it.require(ID) { id -> UUID.fromString(id.asString()) }
                }
            }.register(this)
    }

    override fun onPacket(
        packet: JsonMessage,
        context: MessageContext,
        metadata: MessageMetadata,
        meterRegistry: MeterRegistry,
    ) {
        val fødselsnummer = packet["fødselsnummer"].asString()
        val id = GrunnlagForLøpendeVilkårId(UUID.fromString(packet[ID].asString()))

        medMdc(MdcKey.IDENTITETSNUMMER to fødselsnummer) {
            loggInfo("Mottatt behov for $BEHOV", "grunnlagForLøpendeVilkårId" to id.toString())

            val grunnlag = transaksjonProvider.transaksjon { it.grunnlagForLøpendeVilkår.finnForPerson(id, fødselsnummer) }
            if (grunnlag == null) {
                loggError("Fant ikke grunnlaget for personen, svarer ikke på behov for $BEHOV", "grunnlagForLøpendeVilkårId" to id.toString())
                return@medMdc
            }

            val dagerTilVurdering = grunnlag.innhold.dagerTilVurderingMedYrkesaktiviteter()
            val vurderteDager = grunnlag.innhold.vurderteDagerMedYrkesaktiviteter()
            packet["@løsning"] =
                mapOf(
                    BEHOV to
                        mapOf(
                            "dagerTilVurdering" to dagerTilVurdering.map { mapOf("dato" to it.dato, "yrkesaktiviteterTilVurdering" to it.yrkesaktiviteterTilVurdering.tilLøsning()) },
                            "vurderteDager" to vurderteDager.map { mapOf("dato" to it.dato, "yrkesaktiviteter" to it.yrkesaktiviteterTilVurdering.tilLøsning()) },
                        ),
                )
            loggInfo(
                "Svarer på behov for $BEHOV",
                "grunnlagForLøpendeVilkårId" to id.toString(),
                "antallDagerTilVurdering" to dagerTilVurdering.size.toString(),
                "antallVurderteDager" to vurderteDager.size.toString(),
            )
            context.publish(fødselsnummer, packet.toJson())
        }
    }

    private companion object {
        const val BEHOV = "GrunnlagForLøpendeVilkår"
        const val ID = "$BEHOV.grunnlagForLøpendeVilkårId"
    }
}

private fun List<Yrkesaktivitet>.tilLøsning() = map { mapOf("yrkesaktivitetstype" to it.yrkesaktivitetstype, "organisasjonsnummer" to it.organisasjonsnummer) }
