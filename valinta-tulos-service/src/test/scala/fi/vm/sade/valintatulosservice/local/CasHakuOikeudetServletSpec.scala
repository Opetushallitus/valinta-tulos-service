package fi.vm.sade.valintatulosservice.local

import fi.vm.sade.valintatulosservice.ServletSpecification
import fi.vm.sade.valintatulosservice.config.VtsAppConfig
import fi.vm.sade.valintatulosservice.json.JsonFormats
import fi.vm.sade.valintatulosservice.security.Role
import fi.vm.sade.valintatulosservice.valintarekisteri.ValintarekisteriDbTools
import org.json4s.{Formats, JValue}
import org.json4s.jackson.JsonMethods
import org.junit.runner.RunWith
import org.mockserver.integration.ClientAndServer
import org.mockserver.model.{HttpRequest, HttpResponse}
import org.specs2.runner.JUnitRunner

/**
 * GET /cas/haku/:hakuOid/hyvaksytyt ja POST /cas/haku/:hakuOid/hakemus/:hakemusOid/ilmoittaudu vaativat
 * CRUD-oikeuden juuriorganisaatiossa; tarkistus tehdään CAS-suodattimessa (CasFilter). Pelkkä CRUD-rooli tai
 * CRUD-oikeus muussa organisaatiossa ei riitä.
 *
 * GET /cas/haku/:hakuOid/hakemus/:hakemusOid palautetaan rajaamatta juuriorganisaation CRUD-oikeudella. Muuten
 * kutsujalla on oltava sijoittelun päivitys- tai CRUD-oikeus, ja tulos rajataan hakukohteisiin, joiden organisaatiossa
 * tai sen yläorganisaatiossa oikeus on; tarkistus tehdään ValintatulosServletissä. HakuFixtures antaa kaikkien
 * hakukohteiden tarjoajaksi 123.123.123.123, jonka yläorganisaatio on 1.2.246.562.10.39804091914. Osittainen rajaus
 * testataan HakemuksenTuloksenOrganisaatiorajausSpecissä, koska kiinnityksen hakukohteilla on sama tarjoaja.
 */
@RunWith(classOf[JUnitRunner])
class CasHakuOikeudetServletSpec extends ServletSpecification with ValintarekisteriDbTools {

  override implicit val formats: Formats = JsonFormats.jsonFormats

  val hakuOid = "1.2.246.562.5.2013080813081926341928"
  val hakemusOid = "1.2.246.562.11.00000441369"
  val hakukohdeOid = "1.2.246.562.5.72607738902"
  val tarjoajanYlaorganisaatio = "1.2.246.562.10.39804091914"
  val vierasOrganisaatio = "1.2.246.562.10.222"

  private def organisaatiossa(rooli: Role, organisaatioOid: String): Set[Role] = Set(rooli, Role(s"${rooli.s}_$organisaatioOid"))

  lazy val ophSessio = createTestSession(Set(Role.VALINTATULOSSERVICE_CRUD, Role.VALINTATULOSSERVICE_CRUD_OPH))
  lazy val organisaatioSessio = createTestSession(organisaatiossa(Role.VALINTATULOSSERVICE_CRUD, "1.2.246.562.10.111"))
  lazy val pelkkaCrudSessio = createTestSession(Set(Role.VALINTATULOSSERVICE_CRUD))
  lazy val sijoittelunPaivitysSessio = createTestSession(organisaatiossa(Role.SIJOITTELU_READ_UPDATE, tarjoajanYlaorganisaatio))
  lazy val sijoittelunCrudSessio = createTestSession(organisaatiossa(Role.SIJOITTELU_CRUD, tarjoajanYlaorganisaatio))
  lazy val vierasSijoittelunPaivitysSessio = createTestSession(organisaatiossa(Role.SIJOITTELU_READ_UPDATE, vierasOrganisaatio))
  lazy val sijoittelunLukuSessio = createTestSession(organisaatiossa(Role.SIJOITTELU_READ, tarjoajanYlaorganisaatio))

  val organisaatioService: ClientAndServer = ClientAndServer.startClientAndServer(VtsAppConfig.organisaatioMockPort)
  organisaatioService.when(new HttpRequest().withPath("/organisaatio-service/rest/organisaatio/123.123.123.123/parentoids"))
    .respond(new HttpResponse().withStatusCode(200).withBody(s"1.2.246.562.10.00000000001/$tarjoajanYlaorganisaatio/123.123.123.123"))

  step(useFixture("hyvaksytty-kesken-julkaistavissa.json"))

  "GET /cas/haku/:hakuOid/hyvaksytyt" should {
    "palauttaa hyväksytyt juuriorganisaation oikeudella" in {
      get(s"cas/haku/$hakuOid/hyvaksytyt", Seq.empty, otsakkeet(ophSessio)) {
        status must_== 200
        (JsonMethods.parse(body) \ "totalCount").extract[Int] must be_>(0)
      }
    }
    "vastaa 403 muun organisaation oikeudella" in {
      get(s"cas/haku/$hakuOid/hyvaksytyt", Seq.empty, otsakkeet(organisaatioSessio)) { status must_== 403 }
    }
    "vastaa 403 pelkällä CRUD-roolilla" in {
      get(s"cas/haku/$hakuOid/hyvaksytyt", Seq.empty, otsakkeet(pelkkaCrudSessio)) { status must_== 403 }
    }
    "vastaa 403 sijoittelun päivitysoikeudella" in {
      get(s"cas/haku/$hakuOid/hyvaksytyt", Seq.empty, otsakkeet(sijoittelunPaivitysSessio)) { status must_== 403 }
    }
  }

  "GET /cas/haku/:hakuOid/hakemus/:hakemusOid" should {
    "palauttaa hakemuksen tuloksen juuriorganisaation oikeudella" in {
      haeHakemus(ophSessio) {
        status must_== 200
        (JsonMethods.parse(body) \ "hakemusOid").extract[String] must_== hakemusOid
      }
    }
    "palauttaa samat hakutoiveet sijoittelun päivitysoikeudella hakukohteen yläorganisaatiossa" in {
      val kaikki = haeHakemus(ophSessio) { hakutoiveet }
      haeHakemus(sijoittelunPaivitysSessio) {
        status must_== 200
        hakutoiveet must_== kaikki
      }
    }
    "palauttaa hakemuksen tuloksen sijoittelun CRUD-oikeudella hakukohteen yläorganisaatiossa" in {
      haeHakemus(sijoittelunCrudSessio) {
        status must_== 200
        (JsonMethods.parse(body) \ "hakemusOid").extract[String] must_== hakemusOid
      }
    }
    "vastaa 404 sijoittelun päivitysoikeudella organisaatiossa, jolla ei ole hakemuksen hakukohteita" in {
      haeHakemus(vierasSijoittelunPaivitysSessio) { status must_== 404 }
    }
    "vastaa 403 pelkällä sijoittelun lukuoikeudella" in {
      haeHakemus(sijoittelunLukuSessio) { status must_== 403 }
    }
    "vastaa 403 muun organisaation CRUD-oikeudella" in {
      haeHakemus(organisaatioSessio) { status must_== 403 }
    }
    "vastaa 403 pelkällä CRUD-roolilla" in {
      haeHakemus(pelkkaCrudSessio) { status must_== 403 }
    }
  }

  "POST /cas/haku/:hakuOid/hakemus/:hakemusOid/ilmoittaudu" should {
    "vastaa 403 muun organisaation oikeudella" in {
      ilmoittaudu(organisaatioSessio) { status must_== 403 }
    }
    "vastaa 403 pelkällä CRUD-roolilla" in {
      ilmoittaudu(pelkkaCrudSessio) { status must_== 403 }
    }
    "vastaa 403 sijoittelun päivitysoikeudella" in {
      ilmoittaudu(sijoittelunPaivitysSessio) { status must_== 403 }
    }
    "sallii ilmoittautumisen juuriorganisaation oikeudella" in {
      postJSON(s"auth/vastaanotto/hakemus/$hakemusOid/hakukohde/$hakukohdeOid", """{"action":"VastaanotaSitovasti"}""", otsakkeet(ophSessio)) {
        status must_== 200
      }
      ilmoittaudu(ophSessio) { status must_== 200 }
    }
  }

  step(deleteAll)
  step(organisaatioService.stop())

  private def otsakkeet(sessio: String): Map[String, String] = Map("Cookie" -> s"session=$sessio")

  private def hakutoiveet: JValue = JsonMethods.parse(body) \ "hakutoiveet"

  private def haeHakemus[T](sessio: String)(tarkista: => T): T =
    get(s"cas/haku/$hakuOid/hakemus/$hakemusOid", Seq.empty, otsakkeet(sessio))(tarkista)

  private def ilmoittaudu[T](sessio: String)(tarkista: => T): T =
    postJSON(s"cas/haku/$hakuOid/hakemus/$hakemusOid/ilmoittaudu",
      s"""{"hakukohdeOid":"$hakukohdeOid","tila":"LASNA_KOKO_LUKUVUOSI","muokkaaja":"testi","selite":"Käyttöoikeustesti"}""",
      otsakkeet(sessio))(tarkista)
}
