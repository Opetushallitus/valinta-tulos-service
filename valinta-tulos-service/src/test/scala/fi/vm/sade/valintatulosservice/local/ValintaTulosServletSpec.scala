package fi.vm.sade.valintatulosservice.local

import fi.vm.sade.security.mock.MockSecurityContext
import fi.vm.sade.valintatulosservice._
import fi.vm.sade.valintatulosservice.domain._
import fi.vm.sade.valintatulosservice.hakemus.AtaruHakemus
import fi.vm.sade.valintatulosservice.json.JsonFormats
import fi.vm.sade.valintatulosservice.oppijanumerorekisteri.Henkilo
import fi.vm.sade.valintatulosservice.production.Hakija
import fi.vm.sade.valintatulosservice.security.Role
import fi.vm.sade.valintatulosservice.tarjonta.HakuFixtures
import fi.vm.sade.valintatulosservice.valintarekisteri.domain._
import org.json4s.{Formats, JValue}

import java.time.{ZoneId, ZonedDateTime}
import org.json4s.JsonAST.JArray
import org.json4s.jackson.Serialization
import org.json4s.native.JsonMethods
import org.json4s.jackson.JsonMethods.{pretty, parse => jacksonParse}
import org.junit.runner.RunWith
import org.specs2.runner.JUnitRunner
import org.springframework.core.io.ClassPathResource
import fi.vm.sade.valintatulosservice.valintarekisteri.ValintarekisteriDbTools

@RunWith(classOf[JUnitRunner])
class ValintaTulosServletSpec extends ServletSpecification with ValintarekisteriDbTools {
  // Fixture-import tyhjentää vain osan tauluista (ei esim. vastaanotot- ja yhden_opiskeluoikeuden_saados-tauluja), joten
  // aloitetaan tyhjästä kannasta, jotta edellisen spekin jäljet eivät vaikuta tuloksiin testiluokkien ajojärjestyksestä riippumatta.
  override def beforeAll(): Unit = {
    super.beforeAll()
    deleteAll()
  }


  override implicit val formats: Formats = JsonFormats.jsonFormats

  val ataruHakemus1: AtaruHakemus = AtaruHakemus(HakemusOid("1.2.246.562.11.00000000000000000005"),
    HakuOid("1.2.246.562.29.37061034627"), List(HakukohdeOid("1.2.246.562.20.14875157126")), HakijaOid("ataru-tyyppi"), "fi", "test@example.com", Map("1.2.246.562.20.14875157126" -> "NOT_CHECKED"))
  val ataruHakemus2: AtaruHakemus = AtaruHakemus(HakemusOid("1.2.246.562.11.00000000000000000006"),
    HakuOid("1.2.246.562.29.37061034627"), List(HakukohdeOid("1.2.246.562.20.14875157126"), HakukohdeOid("1.2.246.562.20.27958725015")), HakijaOid("ataru-tyyppi2"), "fi", "test@example.com", Map("1.2.246.562.20.27958725015" -> "NOT_CHECKED"))
  // Kuusi hakutoivetta tarkoituksella: Scalan immutable Map säilyttää lisäysjärjestyksen
  // neljään alkioon asti (Map1-Map4), joten järjestysvirheet paljastuvat vasta tätä
  // suuremmalla hakutoivemäärällä. Hakukohdeoidit eivät ole aakkosjärjestyksessä,
  // jotta myöskään vahinkolajittelu ei mene läpi.
  val kuusiHakutoivetta: List[HakukohdeOid] = List(
    HakukohdeOid("1.2.246.562.20.00000000000000000603"),
    HakukohdeOid("1.2.246.562.20.00000000000000000601"),
    HakukohdeOid("1.2.246.562.20.00000000000000000606"),
    HakukohdeOid("1.2.246.562.20.00000000000000000602"),
    HakukohdeOid("1.2.246.562.20.00000000000000000605"),
    HakukohdeOid("1.2.246.562.20.00000000000000000604"))
  val ataruHakemus3: AtaruHakemus = AtaruHakemus(HakemusOid("1.2.246.562.11.00000000000000000007"),
    HakuOid("1.2.246.562.29.37061034627"), kuusiHakutoivetta, HakijaOid("ataru-tyyppi3"), "fi", "test@example.com", Map.empty)
  val ataruHenkilo1: Henkilo = Henkilo(HakijaOid("ataru-tyyppi"), None, Some("Ataru"), None, None, None, None)
  val ataruHenkilo2: Henkilo = Henkilo(HakijaOid("ataru-tyyppi2"), None, Some("Ataru2"), None, None, None, None)
  val ataruHenkilo3: Henkilo = Henkilo(HakijaOid("ataru-tyyppi3"), None, Some("Ataru3"), None, None, None, None)

  val opiskeluOikeudet: String = """[
                       	  {
                            "virtaOpiskeluOikeusId": "02507_2600544",
                            "organisaatioOid": "1.2.246.562.10.38429345754",
                            "organisaatioNimi": {
                              "fi": "Satakunnan ammattikorkeakoulu",
                              "sv": "Satakunnan ammattikorkeakoulu",
                              "en": "Satakunta University of Applied Sciences SAMK"
                            },
                            "virtaNimi": {
                              "fi": "Hyvinvoinnin uudistuva asiantuntijuus ja johtaminen",
                              "sv": "",
                              "en": "Evolving expertise and leadership in welfare"
                            },
                            "supaNimi": {
                              "fi": "Sairaanhoitaja (ylempi AMK)",
                              "sv": "Sjukskötare (högre YH)",
                              "en": "Master of Health Care (UAS), Registered Nurse"
                            }
                       	  }
                       ]""".stripMargin

  lazy val testSession: String = createTestSession(Set(Role.VALINTATULOSSERVICE_CRUD_OPH))

  private def prettify(json: String) = {
    pretty(jacksonParse(json))
  }

  private def assertJson(expected: String, actual: String) = {
    prettify(actual) must_== prettify(expected)
  }

  private def jsonFromClasspath(filename: String): String = {
    scala.io.Source.fromInputStream(new ClassPathResource("fixtures/ValintaTulosServletSpec/" + filename).getInputStream).mkString
  }

  "GET /cas/haku/:hakuId/hakemus/:hakemusId" should {
    "palauttaa ehdollisesti hyväksytyn ei-julkaistun hakukohteen valintatulokset" in {
      useFixture("hyvaksytty-ehdollisesti-kesken-ei-julkaistavissa.json")
      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
        status must_== 200
        assertJson(
          jsonFromClasspath("expected-hyvaksytty-ehdollisesti-kesken-ei-julkaistavissa.json"),
          body
        )
      }
    }

    "palauttaa Ataru-hakemusten tiedot" in {
      val ataruHakemukset = List(ataruHakemus1, ataruHakemus2)
      val ataruHenkilot = List(ataruHenkilo1, ataruHenkilo2)
      useFixture("ei-tuloksia.json", hakemusFixtures = List.empty, hakuFixture = HakuOid("ataru-haku"),
        ataruHakemusFixture = ataruHakemukset, ataruHenkiloFixture = ataruHenkilot)
      get("cas/haku/1.2.246.562.29.37061034627/hakemus/1.2.246.562.11.00000000000000000005", ticketHeader) {
        status must_== 200
      }
    }

    "palauttaa julkaistun valintatuloksen" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")
      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
        status must_== 200
        assertJson(
          jsonFromClasspath("expected-hyvaksytty-kesken-julkaistavissa.json"),
          body
        )
      }
    }

    "palauttaa ei-julkaistun hyvaksytyn valintatuloksen, joka ei ole julkaistavissa, KESKEN-tilaisena, vaikka haun vastaanottopvm olisi mennyt" in {
      useFixture("hyvaksytty-kesken-ei-julkaistavissa.json", ohjausparametritFixture = "vastaanotto-loppunut")

      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
        status must_== 200
        assertJson(
          jsonFromClasspath("expected-hyvaksytty-kesken-ei-julkaistavissa.json"),
          body
        )
      }
    }

    "palauttaa ehdollisesti hyväksytyn valintatuloksen" in {
      useFixture("hyvaksytty-ehdollisesti-kesken-julkaistavissa.json")
      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
        status must_== 200
        assertJson(
          jsonFromClasspath("expected-hyvaksytty-ehdollisesti-kesken-julkaistavissa.json"),
          body
        )
      }
    }

    "palauttaa naytetyt paatetyt opiskeluoikeudet" in {
      // useFixture tyhjentää myös yhden_opiskeluoikeuden_saados-taulun, joten rivit lisätään vasta sen jälkeen
      useFixture("hyvaksytty-ehdollisesti-kesken-julkaistavissa.json")
      lisaaNaytetytPaatettavatOpiskeluoikeudet("1.2.246.562.5.72607738902", "1.2.246.562.11.00000441369", "1.2.246.562.24.14229104472", opiskeluOikeudet)

      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
        status must_== 200
        val tulos: Hakemuksentulos = JsonMethods.parse(body).extract[Hakemuksentulos]
        val oikeudet = tulos.hakutoiveet.find(hk => hk.hakukohdeOid.equals(HakukohdeOid("1.2.246.562.5.72607738902"))).get.naytetytPaatettavatOpiskeluoikeudet
        oikeudet.size must_== 1
        deleteAll()
        val oikeus = oikeudet.head
        oikeus.organisaatioNimi.fi must_== "Satakunnan ammattikorkeakoulu"
        oikeus.organisaatioOid must_== "1.2.246.562.10.38429345754"
        oikeus.virtaNimi.fi must_== "Hyvinvoinnin uudistuva asiantuntijuus ja johtaminen"
        oikeus.supaNimi.fi must_== "Sairaanhoitaja (ylempi AMK)"
      }
    }

    "palauttaa hakutoiveet hakemuksen mukaisessa jarjestyksessa" in {
      useFixture("ei-tuloksia.json", hakemusFixtures = List.empty, hakuFixture = HakuOid("ataru-haku"),
        ataruHakemusFixture = List(ataruHakemus3), ataruHenkiloFixture = List(ataruHenkilo3))

      get("cas/haku/1.2.246.562.29.37061034627/hakemus/1.2.246.562.11.00000000000000000007", ticketHeader) {
        status must_== 200
        val tulos: Hakemuksentulos = JsonMethods.parse(body).extract[Hakemuksentulos]
        tulos.hakutoiveet.map(_.hakukohdeOid) must_== kuusiHakutoivetta
      }
    }

    "palauttaa hakutoiveet hakemuksen mukaisessa jarjestyksessa myos naytettyjen paatettavien opiskeluoikeuksien kanssa" in {
      useFixture("ei-tuloksia.json", hakemusFixtures = List.empty, hakuFixture = HakuOid("ataru-haku"),
        ataruHakemusFixture = List(ataruHakemus3), ataruHenkiloFixture = List(ataruHenkilo3))
      lisaaNaytetytPaatettavatOpiskeluoikeudet(kuusiHakutoivetta(4).toString,
        "1.2.246.562.11.00000000000000000007", "ataru-tyyppi3", opiskeluOikeudet)

      get("cas/haku/1.2.246.562.29.37061034627/hakemus/1.2.246.562.11.00000000000000000007", ticketHeader) {
        status must_== 200
        val tulos: Hakemuksentulos = JsonMethods.parse(body).extract[Hakemuksentulos]
        deleteAll()
        tulos.hakutoiveet.map(_.hakukohdeOid) must_== kuusiHakutoivetta
        // Oikeudet on tallennettu vain viidennelle hakutoiveelle, joten ne eivät saa
        // päätyä muille hakutoiveille edes silloin kun järjestys muuttuisi.
        tulos.hakutoiveet.count(_.naytetytPaatettavatOpiskeluoikeudet.nonEmpty) must_== 1
        tulos.hakutoiveet(4).naytetytPaatettavatOpiskeluoikeudet.size must_== 1
      }
    }

    "palauttaa ehdollisesti hyväksytyn syyn valintatuloksen" in {
      useFixture("hyvaksytty-ehdollisesti-syy-kesken-julkaistavissa.json")
      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
        status must_== 200
        assertJson(
          jsonFromClasspath("expected-hyvaksytty-ehdollisesti-syy-kesken-julkaistavissa.json"),
          body
        )
      }
    }

    "kun hakemusta ei löydy" in {
      "404" in {
        useFixture("hyvaksytty-ehdollisesti-syy-kesken-julkaistavissa.json")
        get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.LOLLERSTRÖM", ticketHeader) {
          body must_== """{"error":"Not found"}"""
          status must_== 404
        }
      }
    }

    "palauttaa ataru-hakemuksen valintatuloksen" in {
      useFixture("ei-tuloksia.json", hakemusFixtures = List.empty, hakuFixture = HakuOid("ataru-haku"),
        ataruHakemusFixture = List(ataruHakemus1), ataruHenkiloFixture = List(ataruHenkilo1))
      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000000000000000005", ticketHeader) {
        status must_== 200
        assertJson(
          jsonFromClasspath("expected-ei-tuloksia.json"),
          body
        )
      }
    }

    "estää pääsyn ilman tikettiä" in {
      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000000000000000005") {
        status must_== 401
      }
    }
    "mahdolistaa pääsyn validilla tiketillä" in {
      get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000000000000000005", ticketHeader) {
        status must_== 200
      }
    }
  }

  "GET /cas/haku/:hakuOid" should {
    "palauttaa koko haun valintatulokset" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")
      get("cas/haku/1.2.246.562.5.2013080813081926341928", ticketHeader) {
        status must_== 200
        assertJson(
          jsonFromClasspath("expected-hyvaksytty-kesken-julkaistavissa-koko-haulle.json"),
          body
        )
      }
    }

    "kun hakua ei löydy" in {
      "404" in {
        HakuFixtures.useFixture(HakuOid("notfound"))
        get("cas/haku/1.2.246.562.5.foo", ticketHeader) {
          status must_== 404
          body must_== """{"error":"Not found"}"""
        }
      }
    }
  }

  "GET /cas/haku/:hakuOid/sijoitteluAjo/:sijoitteluAjoId/hakemukset" should {
    "palauttaa haun sijoitteluajon hakemusten tulokset vastaanottotiloineen" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      get("cas/haku/1.2.246.562.5.2013080813081926341928/sijoitteluajo/latest/hakemukset", ticketHeader) {
        val bodyJson = JsonMethods.parse(body)
        val tulos: List[Hakija] = (bodyJson \ "results").extract[List[Hakija]]

        tulos.head.hakutoiveet.head.vastaanottotieto must_== Some(Vastaanottotila.kesken)
        status must_== 200
      }

      vastaanota("VastaanotaSitovasti") {
        get("cas/haku/1.2.246.562.5.2013080813081926341928/sijoitteluajo/latest/hakemukset", ticketHeader) {
          val bodyJson = JsonMethods.parse(body)
          (bodyJson \ "totalCount").extract[Int] must_== 1
          stringInJson(bodyJson, "hakijaOid") must_== "1.2.246.562.24.14229104472"
          stringInJson(bodyJson, "hakemusOid") must_== "1.2.246.562.11.00000441369"

          val tulos: List[Hakija] = (bodyJson \ "results").extract[List[Hakija]]
          tulos.head.hakutoiveet.head.vastaanottotieto must_== Some(Vastaanottotila.vastaanottanut)
          status must_== 200
        }
      }
    }

    "kun haku ei löydy" in {
      "200 tyhjien tulosten kanssa" in {
        HakuFixtures.useFixture(HakuOid("notfound"))
        get("cas/haku/1.2.246.562.5.foo/sijoitteluajo/latest/hakemukset", ticketHeader) {
          body must_== """{"totalCount":0,"results":[]}"""
          status must_== 200
        }
      }
    }
  }

  "GET /cas/haku/streaming/:hakuOid/sijoitteluAjo/:sijoitteluAjoId/hakemukset" should {

    def checkData() = {
      get("cas/haku/1.2.246.562.5.2013080813081926341928/sijoitteluajo/latest/hakemukset", ticketHeader) {
        val bodyJson = JsonMethods.parse(body)
        (bodyJson \ "totalCount").extract[Int] must_== 1
        stringInJson(bodyJson, "vastaanottotieto") must_== "KESKEN"
        stringInJson(bodyJson, "hakukohdeOid") must_== "1.2.246.562.5.72607738902"
        val valintatapajonot = (bodyJson \\ "hakutoiveenValintatapajonot").asInstanceOf[JArray]
        valintatapajonot.arr.size must_== 2
        List(stringInJson(valintatapajonot.arr(0), "valintatapajonoOid"), stringInJson(valintatapajonot.arr(1), "valintatapajonoOid")) diff
          List("14090336922663576781797489829886", "14090336922663576781797489829887") must_== List()
        status must_== 200
      }
    }

    "palauttaa haun sijoitteluajon hakemusten tulokset vastaanottotiloineen" in {

      useFixture("hyvaksytty-kesken-julkaistavissa-korjattu.json")

      checkData()

      vastaanota("VastaanotaSitovasti") {
        get("cas/haku/streaming/1.2.246.562.5.2013080813081926341928/sijoitteluajo/latest/hakemukset", ticketHeader) {
          val streamedJson = JsonMethods.parse(body)
          stringInJson(streamedJson, "hakijaOid") must_== "1.2.246.562.24.14229104472"
          stringInJson(streamedJson, "hakemusOid") must_== "1.2.246.562.11.00000441369"
          stringInJson(streamedJson, "vastaanottotieto") must_== "VASTAANOTTANUT_SITOVASTI"
          (streamedJson \\ "hakutoiveet").asInstanceOf[JArray].arr.size must_== 1
          val valintatapajonot = (streamedJson \\ "hakutoiveenValintatapajonot").asInstanceOf[JArray]
          valintatapajonot.arr.size must_== 2
          List(stringInJson(valintatapajonot.arr(0), "valintatapajonoOid"), stringInJson(valintatapajonot.arr(1), "valintatapajonoOid")) diff
            List("14090336922663576781797489829886", "14090336922663576781797489829887") must_== List()
          status must_== 200
        }
      }
    }

    "palauttaa haun sijoitteluajon hakemusten tulokset vain merkitsevälle jonolle" in {

      useFixture("hyvaksytty-kesken-julkaistavissa-korjattu.json")

      checkData()

      vastaanota("VastaanotaSitovasti") {
        get("cas/haku/streaming/1.2.246.562.5.2013080813081926341928/sijoitteluajo/latest/hakemukset", "vainMerkitsevaJono" -> "true", ticketHeader) {
          status must_== 200
          val streamedJson = JsonMethods.parse(body)
          stringInJson(streamedJson, "hakijaOid") must_== "1.2.246.562.24.14229104472"
          stringInJson(streamedJson, "hakemusOid") must_== "1.2.246.562.11.00000441369"
          stringInJson(streamedJson, "vastaanottotieto") must_== "VASTAANOTTANUT_SITOVASTI"
          (streamedJson \\ "hakutoiveet").asInstanceOf[JArray].arr.size must_== 1
          (streamedJson \\ "hakutoiveenValintatapajonot").asInstanceOf[JArray].arr.size must_== 1
          stringInJson(streamedJson, "valintatapajonoOid") must_== "14090336922663576781797489829886"
        }
      }
    }

    "palauttaa haun sijoitteluajon keskeneräisen tuloksen merkitsevälle jonolle" in {

      useFixture("hyvaksytty-kesken-julkaistavissa-korjattu.json")

      checkData()

      get("cas/haku/streaming/1.2.246.562.5.2013080813081926341928/sijoitteluajo/latest/hakemukset", "vainMerkitsevaJono" -> "true", ticketHeader) {
        status must_== 200
        val streamedJson = JsonMethods.parse(body)
        stringInJson(streamedJson, "hakijaOid") must_== "1.2.246.562.24.14229104472"
        stringInJson(streamedJson, "hakemusOid") must_== "1.2.246.562.11.00000441369"
        stringInJson(streamedJson, "vastaanottotieto") must_== "KESKEN"
        (streamedJson \\ "hakutoiveet").asInstanceOf[JArray].arr.size must_== 1
        (streamedJson \\ "hakutoiveenValintatapajonot").asInstanceOf[JArray].arr.size must_== 1
        stringInJson(streamedJson, "valintatapajonoOid") must_== "14090336922663576781797489829886"
      }
    }

    "palauttaa haun hakukohteiden hakemusten tulokset vain merkitsevälle jonolle" in {

      useFixture("hyvaksytty-kesken-julkaistavissa-korjattu.json")

      checkData()

      vastaanota("VastaanotaSitovasti") {
        val hakukohdeOidsInPostBody = "[\"1.2.246.562.5.72607738902\"]".getBytes("UTF-8")
        post("cas/haku/streaming/1.2.246.562.5.2013080813081926341928/sijoitteluajo/latest/hakemukset?vainMerkitsevaJono=true",
          hakukohdeOidsInPostBody,
          headers = Map("Content-type" -> "application/json", ticketHeader)) {
            status must_== 200
            val streamedJson = JsonMethods.parse(body)
            stringInJson(streamedJson, "hakijaOid") must_== "1.2.246.562.24.14229104472"
            stringInJson(streamedJson, "hakemusOid") must_== "1.2.246.562.11.00000441369"
            stringInJson(streamedJson, "vastaanottotieto") must_== "VASTAANOTTANUT_SITOVASTI"
            (streamedJson \\ "hakutoiveet").asInstanceOf[JArray].arr.size must_== 1
            (streamedJson \\ "hakutoiveenValintatapajonot").asInstanceOf[JArray].arr.size must_== 1
            stringInJson(streamedJson, "valintatapajonoOid") must_== "14090336922663576781797489829886"
        }
      }
    }
  }

  "POST /cas/haku/:hakuId/hakemus/:hakemusId/ilmoittaudu" should {
    "merkitsee ilmoittautuneeksi" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      vastaanota("VastaanotaSitovasti") {
        ilmoittaudu("LASNA_KOKO_LUKUVUOSI", ticketHeaders) {
          status must_== 200

          get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
            val tulos: Hakemuksentulos = Serialization.read[Hakemuksentulos](body)
            val expectedIlmoittautumisaika = Ilmoittautumisaika(None, Some(ZonedDateTime.of(2030, 1, 10, 23, 59, 59, 0, TimeUtil.timezoneFi)))
            tulos.hakutoiveet.head.ilmoittautumistila must_== HakutoiveenIlmoittautumistila(expectedIlmoittautumisaika, None, LasnaKokoLukuvuosi, ilmoittauduttavissa = false)
            tulos.hakutoiveet.head.ilmoittautumisenAikaleima.get.getTime() must be ~ (System.currentTimeMillis() +/- 2000)
          }
        }
      }
    }

    "hyväksyy ilmoittautumisen vain jos vastaanotettu ja ilmoittauduttavissa" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      ilmoittaudu("LASNA_KOKO_LUKUVUOSI", ticketHeaders) {
        assertJson(
          jsonFromClasspath("expected-hyvaksytty-kesken-julkaistavissa-ilmoittautumisen-merkitsemiselle.json"),
          body
        )
        status must_== 400
      }
    }

    "raportoi virheellisen pyynnön" in {
      postJSON("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369/ilmoittaudu",
        "oops", ticketHeaders) {
        body must startWith("{\"error\":\"No usable value for hakukohdeOid")
        status must_== 400
      }
    }

    "raportoi puuttuvan/väärän content-typen" in {
      ilmoittaudu("LASNA_KOKO_LUKUVUOSI", headers = Map("Content-type" -> "application/xml", ticketHeader)) {
        body must startWith("{\"error\":\"Only application/json accepted")
        status must_== 415
      }
    }

    "estää pääsyn ilman tikettiä" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      ilmoittaudu("LASNA_KOKO_LUKUVUOSI") {
        status must_== 401
        body must_== """{"error":"Authentication failed: No credentials given"}"""
      }
    }

    "toimii tiketillä" in {
      vastaanota("VastaanotaSitovasti") {
        ilmoittaudu("LASNA_KOKO_LUKUVUOSI", ticketHeaders) {
          status must_== 200
        }
      }
    }
  }

  "POST /auth/ilmoittautuminen/hakemus/:hakemusOid/hakukohde/:hakukohdeOid" should {

    lazy val testSession: String = createTestSession(roles = Set(Role.VALINTATULOSSERVICE_CRUD_OPH))
    lazy val authHeaders = Map("Cookie" -> s"session=${testSession}")

    "vaatii autentikoinnin" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      ilmoittauduHakijana("LASNA_KOKO_LUKUVUOSI") {
        status must_== 401
      }
    }

    "vaatii autorisoinnin" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")
      val testSessionWithInadequateCredentials: String = createTestSession(roles = Set(Role.SIJOITTELU_CRUD, Role.VALINTATULOSSERVICE_CRUD))
      val headers = Map("Cookie" -> s"session=${testSessionWithInadequateCredentials}")

      ilmoittauduHakijana("LASNA_KOKO_LUKUVUOSI", headers = headers) {
        status must_== 403
      }
    }

    "merkitsee ilmoittautuneeksi ilman muokkaajaa" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      vastaanota("VastaanotaSitovasti") {
        ilmoittauduHakijana("LASNA_KOKO_LUKUVUOSI", headers = authHeaders) {
          status must_== 200

          get("haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369") {
            val tulos: Hakemuksentulos = Serialization.read[Hakemuksentulos](body)
            tulos.hakutoiveet.head.ilmoittautumistila must_== HakutoiveenIlmoittautumistila(Ilmoittautumisaika(None, Some(ZonedDateTime.of(2030, 1, 10, 23, 59, 59, 0, ZoneId.of("Europe/Helsinki")))), None, LasnaKokoLukuvuosi, false)
          }
        }
      }
    }

    "hyväksyy ilmoittautumisen vain jos vastaanotettu ja ilmoittauduttavissa" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      ilmoittauduHakijana("LASNA_KOKO_LUKUVUOSI", headers = authHeaders) {
        status must_== 400
      }
    }
  }

  "POST /cas/haku/:hakuId/hakemus/:hakemusId/vastaanota" should {
    "vastaanottaa opiskelupaikan" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      vastaanota("VastaanotaSitovasti") {
        status must_== 200

        get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
          val tulos: Hakemuksentulos = Serialization.read[Hakemuksentulos](body)
          tulos.hakutoiveet.head.vastaanottotila must_== Vastaanottotila.vastaanottanut
          tulos.hakutoiveet.head.viimeisinValintatuloksenMuutos.isDefined must beTrue
        }
      }
    }

    "peruu opiskelupaikan" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")

      vastaanota("Peru") {
        status must_== 200

        get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
          val tulos: Hakemuksentulos = Serialization.read[Hakemuksentulos](body)
          tulos.hakutoiveet.head.vastaanottotila.toString must_== "PERUNUT"
          tulos.hakutoiveet.head.viimeisinValintatuloksenMuutos.isDefined must beTrue
          tulos.hakutoiveet.head.viimeisinValintatuloksenMuutos.get.getTime() must be ~ (System.currentTimeMillis() +/- 2000)
        }
      }
    }

    "vastaanottaa ehdollisesti" in {
      useFixture("hyvaksytty-ylempi-varalla.json")

      vastaanota("VastaanotaEhdollisesti", hakukohde = "1.2.246.562.5.16303028779") {
        status must_== 200

        get("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369", ticketHeader) {
          val tulos: Hakemuksentulos = Serialization.read[Hakemuksentulos](body)
          tulos.hakutoiveet.head.valintatila must_== Valintatila.varalla
          tulos.hakutoiveet.head.vastaanottotila.toString must_== "KESKEN"
          tulos.hakutoiveet.last.vastaanottotila.toString must_== "EHDOLLISESTI_VASTAANOTTANUT"
          val muutosAika = tulos.hakutoiveet.last.viimeisinValintatuloksenMuutos.get
          tulos.hakutoiveet.head.viimeisinValintatuloksenMuutos must beNone
          muutosAika.getTime() must be ~ (System.currentTimeMillis() +/- 2000)
        }
      }
    }
  }

  "GET /cas/haku/:hakuOid/ilmanHyvaksyntaa" should {
    "palauttaa oikeat hylkäyksen syyt" in {
      useFixture("hylatty-peruste-viimeisesta-jonosta.json")
      val hakuOid = "1.2.246.562.5.2013080813081926341928"
      get(s"cas/haku/$hakuOid/ilmanHyvaksyntaa", ticketHeader) {
        status must_== 200
        val streamedJson = JsonMethods.parse(body)

        (((streamedJson \ "results")(0) \ "hakutoiveet")(0) \ "hakutoiveenValintatapajonot").asInstanceOf[JArray]
          .arr
          .map(jono => ((jono \ "valintatapajonoPrioriteetti").extract[Int], (jono \ "tilanKuvaukset" \ "FI").extract[String]))
          .sortBy(_._1) must beEqualTo(List((0, "Ensimmäinen jono"), (1, "Toinen jono")))
      }
    }
  }

  "GET /cas/haku/:hakuOid/hyvaksytyt" should {
    "palauttaa hyvaksytyt hakemukset" in {
      useFixture("hyvaksytty-kesken-julkaistavissa.json")
      val hakuOid = "1.2.246.562.5.2013080813081926341928"
      get(s"cas/haku/$hakuOid/hyvaksytyt", ticketHeader) {
        status must_== 200
        val responseJson = JsonMethods.parse(body)

        (responseJson \ "results" \ "hakijaOid").extract[Seq[HakijaOid]] must have size greaterThan(0)
        (responseJson \ "results" \\ "tila" \ "tila").extract[Seq[String]] must have size greaterThan(1)
        (responseJson \ "results" \\ "tila" \ "tila").extract[Seq[String]] must contain("HYVAKSYTTY")
      }
    }
  }

  step(deleteAll())

  private def vastaanota[T](action: String, hakukohde: String = "1.2.246.562.5.72607738902", hakemusOid: String = "1.2.246.562.11.00000441369")(block: => T): T = {
    postJSON(s"auth/vastaanotto/hakemus/$hakemusOid/hakukohde/$hakukohde",
      s"""{"action":"$action"}""", Map("Cookie" -> s"session=$testSession")
    ) {
      status must_== 200
      block
    }
  }

  def ilmoittaudu[T](tila: String, headers: Map[String, String] = Map.empty)(block: => T) = {
    postJSON("cas/haku/1.2.246.562.5.2013080813081926341928/hakemus/1.2.246.562.11.00000441369/ilmoittaudu",
      """{"hakukohdeOid":"1.2.246.562.5.72607738902","tila":""""+tila+"""","muokkaaja":"OILI","selite":"Testimuokkaus"}""", headers) {
      block
    }
  }

  def ilmoittauduHakijana[T](tila: String, headers: Map[String, String] = Map.empty)(block: => T) = {
    postJSON("auth/ilmoittautuminen/hakemus/1.2.246.562.11.00000441369/hakukohde/1.2.246.562.5.72607738902",
      """{"tila":""""+tila+"""","selite":"Testimuokkaus"}""", headers) {
      block
    }
  }

  private def getTicket =
    MockSecurityContext.ticketFor(appConfig.settings.securitySettings.casServiceIdentifier, "testuser")

  private def ticketHeader: (String, String) = "ticket" -> getTicket

  private def ticketHeaders: Map[String, String] = Map("ticket" -> getTicket)

  private def stringInJson(json: JValue, fieldName: String): String = try {
    (json \\ fieldName).extract[String]
  } catch {
    case e: Exception =>
      System.err.println(s"Could not parse $fieldName from $json")
      throw e
  }
}
