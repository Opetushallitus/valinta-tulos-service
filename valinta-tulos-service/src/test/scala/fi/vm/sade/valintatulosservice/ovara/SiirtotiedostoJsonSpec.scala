package fi.vm.sade.valintatulosservice.ovara

import fi.vm.sade.valintatulosservice.valintarekisteri.db.impl.{SiirtotiedostoHyvaksyttyJulkaistuHakutoive, SiirtotiedostoIlmoittautuminen, SiirtotiedostoValinnantulos}
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.{HakemusOid, HakijaOid, HakukohdeOid, Hyvaksytty, Lasna, ValintatapajonoOid}
import org.json4s.jackson.JsonMethods.parse
import org.json4s.{JArray, JBool, JObject, JString, JValue}
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner

/**
 * Siirtotiedostojen JSON-muoto on sopimus Ovaran kanssa: kenttien nimet ovat ne, jotka Ovaran
 * stg_valintarekisteri_*-mallit lukevat. Puuttuva (None) kenttä jätetään pois, ja deletedAt on vain poistetuilla.
 */
@RunWith(classOf[JUnitRunner])
class SiirtotiedostoJsonSpec extends Specification {

  private val hakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
  private val henkiloOid = "1.2.246.562.24.00000000001"
  private val muokattu = "2026-12-15 10:30:00+02"
  private val poistettu = "2026-12-15 10:45:00.123456+02"

  // Kentät, jotka Ovaran stg-mallit lukevat.
  private val valinnantuloksenKentat = Set("hakukohdeOid", "valintatapajonoOid", "hakemusOid", "henkiloOid",
    "valinnantila", "ehdollisestiHyvaksyttavissa", "ehdollisenHyvaksymisenEhtoKoodi", "ehdollisenHyvaksymisenEhtoFI",
    "ehdollisenHyvaksymisenEhtoSV", "ehdollisenHyvaksymisenEhtoEN", "valinnantilanKuvauksenTekstiFI",
    "valinnantilanKuvauksenTekstiSV", "valinnantilanKuvauksenTekstiEN", "julkaistavissa", "hyvaksyttyVarasijalta",
    "hyvaksyPeruuntunut", "valinnantilanViimeisinMuutos", "muokattu")
  private val ilmoittautumisenKentat = Set("henkiloOid", "hakukohdeOid", "tila", "ilmoittaja", "selite", "timestamp")
  private val hakutoiveenKentat = Set("henkiloOid", "hakukohdeOid", "hyvaksyttyJaJulkaistu", "ilmoittaja", "selite", "systemTime")

  private def kentat(record: AnyRef): Map[String, JValue] =
    parse(SiirtotiedostoPalveluClient.toJson(Seq(record))) match {
      case JArray(List(JObject(fields))) => fields.toMap
      case muu => throw new IllegalStateException(s"Odotettiin yhden olion taulukkoa: $muu")
    }

  "Valinnantulos" should {
    "have exactly the fields Ovara reads, with OIDs and tila as strings, and no deletedAt" in {
      val k = kentat(SiirtotiedostoValinnantulos(hakukohdeOid, ValintatapajonoOid("jono"), HakemusOid("hakemus"),
        HakijaOid(henkiloOid), Hyvaksytty, Some(true), Some("lvm"), Some("ehto"), Some("villkor"), Some("condition"),
        Some("kuvaus"), Some("beskrivning"), Some("description"), Some(true), Some(false), Some(false),
        "2026-12-15 10:00:00+02", muokattu))

      k.keySet must_== valinnantuloksenKentat
      k("hakukohdeOid") must_== JString(hakukohdeOid.toString)
      k("henkiloOid") must_== JString(henkiloOid)
      k("valinnantila") must_== JString("HYVAKSYTTY")
      k("julkaistavissa") must_== JBool(true)
      k("muokattu") must_== JString(muokattu)
    }

    "on a deleted one, have deletedAt equal to muokattu and leave out the fields history does not have" in {
      val k = kentat(SiirtotiedostoValinnantulos(hakukohdeOid, ValintatapajonoOid("jono"), HakemusOid("hakemus"),
        HakijaOid(henkiloOid), Hyvaksytty, None, None, None, None, None, None, None, None, None, None, None,
        "2026-12-15 10:00:00+02", poistettu, Some(poistettu)))

      k.keySet must_== Set("hakukohdeOid", "valintatapajonoOid", "hakemusOid", "henkiloOid", "valinnantila",
        "valinnantilanViimeisinMuutos", "muokattu", "deletedAt")
      k("deletedAt") must_== JString(poistettu)
      k("muokattu") must_== k("deletedAt")
    }
  }

  "Ilmoittautuminen" should {
    "have the fields Ovara reads and tila as a string, and deletedAt equal to timestamp only on a deleted one" in {
      val voimassa = SiirtotiedostoIlmoittautuminen(henkiloOid, hakukohdeOid, Lasna, "ilmoittaja", "selite", muokattu)
      kentat(voimassa).keySet must_== ilmoittautumisenKentat
      kentat(voimassa)("tila") must_== JString("LASNA")

      val k = kentat(voimassa.copy(timestamp = poistettu, deletedAt = Some(poistettu)))
      k.keySet must_== ilmoittautumisenKentat + "deletedAt"
      k("deletedAt") must_== JString(poistettu)
      k("timestamp") must_== k("deletedAt")
    }
  }

  "Hyväksytty ja julkaistu hakutoive" should {
    "have the fields Ovara reads, and deletedAt equal to systemTime only on a deleted one" in {
      val voimassa = SiirtotiedostoHyvaksyttyJulkaistuHakutoive(henkiloOid, hakukohdeOid.toString,
        "2026-04-14 20:42:10+03", "ilmoittaja", "selite", muokattu)
      kentat(voimassa).keySet must_== hakutoiveenKentat

      val k = kentat(voimassa.copy(systemTime = poistettu, deletedAt = Some(poistettu)))
      k.keySet must_== hakutoiveenKentat + "deletedAt"
      k("deletedAt") must_== JString(poistettu)
      k("systemTime") must_== k("deletedAt")
    }
  }
}
