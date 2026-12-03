package fi.vm.sade.valintatulosservice.json

import fi.vm.sade.sijoittelu.domain.ValintatuloksenTila
import fi.vm.sade.valintatulosservice.domain.{HakutoiveenIlmoittautumistila, Ilmoittautumisaika}
import fi.vm.sade.valintatulosservice.ohjausparametrit.Vastaanottoaikataulu
import fi.vm.sade.valintatulosservice.valintarekisteri.db.Valintaesitys
import fi.vm.sade.valintatulosservice.valintarekisteri.domain._
import fi.vm.sade.valintatulosservice.{TimeUtil, VastaanottoAikarajaMennyt}
import org.json4s.Formats
import org.json4s.jackson.Serialization
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner

import java.time.ZonedDateTime

/**
 * Joda-timen DateTime-kentät serialisoitiin muodossa "yyyy-MM-dd'T'HH:mm:ss'Z'" (UTC, sekuntitarkkuus).
 * Java.time-siirtymän jälkeenkin rajapintojen vastausten on säilyttävä tässä muodossa.
 */
@RunWith(classOf[JUnitRunner])
class LegacyDateTimeFieldsSerializerSpec extends Specification {
  private implicit val formats: Formats = JsonFormats.jsonFormats

  private val kello12 = ZonedDateTime.of(2030, 1, 10, 12, 0, 0, 0, TimeUtil.timezoneFi)
  private val paivanLoppu = TimeUtil.atEndOfDay(kello12)

  "Entiset joda-kentät" should {
    "Vastaanottoaikataulu.vastaanottoEnd serialisoidaan vanhassa muodossa" in {
      Serialization.write(Vastaanottoaikataulu(Some(kello12), Some(14))) must_==
        """{"vastaanottoEnd":"2030-01-10T10:00:00Z","vastaanottoBufferDays":14}"""
    }

    "Ilmoittautumisaika serialisoidaan vanhassa muodossa myös sisäkkäisenä" in {
      val tila = HakutoiveenIlmoittautumistila(Ilmoittautumisaika(None, Some(paivanLoppu)), None, EiTehty, ilmoittauduttavissa = false)
      Serialization.write(tila) must contain(""""ilmoittautumisaika":{"loppu":"2030-01-10T21:59:59Z"}""")
    }

    "VastaanottoAikarajaMennyt.vastaanottoDeadline serialisoidaan vanhassa muodossa" in {
      Serialization.write(VastaanottoAikarajaMennyt(HakemusOid("1.2.246.562.11.1"), mennyt = false, Some(kello12))) must_==
        """{"hakemusOid":"1.2.246.562.11.1","mennyt":false,"vastaanottoDeadline":"2030-01-10T10:00:00Z"}"""
    }

    "Valinnantulos.vastaanottoDeadline serialisoidaan vanhassa muodossa" in {
      val valinnantulos = Valinnantulos(HakukohdeOid("1.2.246.562.20.1"), ValintatapajonoOid("1"), HakemusOid("1.2.246.562.11.1"),
        "1.2.246.562.24.1", Hyvaksytty, None, None, None, None, None, None, None, None, None, None, None,
        ValintatuloksenTila.KESKEN, EiTehty, vastaanottoDeadline = Some(kello12))
      Serialization.write(valinnantulos) must contain(""""vastaanottoDeadline":"2030-01-10T10:00:00Z"""")
    }

    "vanhassa muodossa oleva arvo luetaan takaisin samaksi hetkeksi" in {
      val luettu = Serialization.read[Vastaanottoaikataulu]("""{"vastaanottoEnd":"2030-01-10T10:00:00Z","vastaanottoBufferDays":14}""")
      luettu.vastaanottoEnd.map(_.toInstant) must beSome(kello12.toInstant)
    }
  }

  "Jo ennestään java.time-tyyppiset kentät" should {
    "serialisoidaan edelleen ISO-muodossa Suomen aikavyöhykkeessä" in {
      Serialization.write(Valintaesitys(HakukohdeOid("1.2.246.562.20.1"), ValintatapajonoOid("1"), Some(kello12))) must contain(
        """"hyvaksytty":"2030-01-10T12:00:00+02:00"""")
    }
  }
}
