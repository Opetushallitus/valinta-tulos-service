package fi.vm.sade.valintatulosservice.local

import fi.vm.sade.valintatulosservice.{ServletSpecification, TimeUtil}
import fi.vm.sade.valintatulosservice.ensikertalaisuus.AuthenticatedEnsikertalaisuusServlet
import fi.vm.sade.valintatulosservice.hakemus.StubbedHenkilonTietojenKatseluoikeus
import fi.vm.sade.valintatulosservice.security.Role
import fi.vm.sade.valintatulosservice.tarjonta.HakuFixtures
import fi.vm.sade.valintatulosservice.valintarekisteri.ValintarekisteriDbTools
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.{EiEnsikertalainen, EiKktutkintoonJohtavaHakukohde, Ensikertalainen, Ensikertalaisuus, HakuOid, HakukohdeOid, Kevat, YPSHakukohde}
import org.json4s.Formats
import org.json4s.jackson.Serialization._

import java.time.{ZoneId, ZonedDateTime}
import java.util.Date
import org.junit.runner.RunWith
import org.specs2.runner.JUnitRunner
import org.specs2.specification.After
import slick.dbio.DBIOAction
import slick.jdbc.PostgresProfile.api._

@RunWith(classOf[JUnitRunner])
class EnsikertalaisuusServletSpec extends ServletSpecification with ValintarekisteriDbTools with After {
  override implicit val formats: Formats = AuthenticatedEnsikertalaisuusServlet.ensikertalaisuusJsonFormats
  val henkilo = "1.2.246.562.24.00000000001"
  val vastaanottamaton_henkilo = "1.2.246.562.24.00000000002"
  val vanha_henkilo = "1.2.246.562.24.00000000003"
  val hakukohdekk = "1.2.246.561.20.00000000001"
  val hakukohde2aste = "1.2.246.561.20.00000000002"
  val vanha_hakukohde = "Vanhan hakukohteen nimi:101"
  val vanha_tarjoaja = "1.2.246.562.10.00000000001"
  val haku = "1.2.246.561.29.00000000001"
  val koulutus = "1.2.246.561.21.00000000001"
  val timestamp = ZonedDateTime.of(2014, 7, 1, 16, 0, 10, 0, TimeUtil.timezoneFi)
  val vanha_timestamp = ZonedDateTime.of(2014, 6, 19, 16, 0, 10, 0, TimeUtil.timezoneFi)
  // HakuFixtures palauttaa tämän ensikertalaisuuden poikkeustarjoajan hakukohteena
  val poikkeus_hakukohde = HakuFixtures.ensikertalaisuusPoikkeusHakukohdeOid.toString
  val poikkeus_henkilo = "1.2.246.562.24.00000000004"
  val poikkeus_ja_kk_henkilo = "1.2.246.562.24.00000000005"
  val poikkeus_timestamp = ZonedDateTime.of(2014, 6, 25, 16, 0, 10, 0, TimeUtil.timezoneFi)

  // VALINTATULOSSERVICE_CRUD OPH:n organisaatiolla eli rekisterinpitäjän oikeus
  lazy val ophSession = createTestSession(Set(Role.VALINTATULOSSERVICE_CRUD_OPH))
  lazy val wrongRolesSession = createTestSession(Set(Role.VALINTATULOSSERVICE_CRUD, Role.SIJOITTELU_CRUD))
  // Testeissä StubbedHenkilonTietojenKatseluoikeus sallii katselun sijoittelun lukuoikeudella tähän organisaatioon
  lazy val sallittuVirkailijaSession = createTestSession(Set(Role(s"${Role.SIJOITTELU_READ.s}_${StubbedHenkilonTietojenKatseluoikeus.sallittuOrganisaatioOid}")))
  lazy val muuVirkailijaSession = createTestSession(Set(Role(s"${Role.SIJOITTELU_READ.s}_1.2.246.562.10.00000000777")))
  private def sessionHeaders(session: String): Map[String, String] = Map("Cookie" -> s"session=$session", "Content-Type" -> "application/json", "User-Agent" -> "EnsikertalaisuusServletSpec")

  step(deleteAll())
  step({
    singleConnectionValintarekisteriDb.storeHakukohde(YPSHakukohde(HakukohdeOid(hakukohdekk), HakuOid(haku), Kevat(2015)))
    singleConnectionValintarekisteriDb.storeHakukohde(EiKktutkintoonJohtavaHakukohde(HakukohdeOid(hakukohde2aste), HakuOid(haku), Some(Kevat(2015))))
    singleConnectionValintarekisteriDb.storeHakukohde(YPSHakukohde(HakukohdeOid(poikkeus_hakukohde), HakuOid(haku), Kevat(2015)))
    singleConnectionValintarekisteriDb.runBlocking(DBIOAction.seq(
          sqlu"""insert into vastaanotot
                 (henkilo, hakukohde, action, ilmoittaja, "timestamp", selite)
                 values ($henkilo, $hakukohdekk, 'VastaanotaSitovasti'::vastaanotto_action, 'ilmoittaja', ${new java.sql.Timestamp(timestamp.toInstant.toEpochMilli)}, 'testiselite')""",
          sqlu"""insert into vastaanotot
                     (henkilo, hakukohde, action, ilmoittaja, "timestamp", selite)
                     values ($henkilo, $hakukohde2aste, 'VastaanotaSitovasti'::vastaanotto_action, 'ilmoittaja', ${new java.sql.Timestamp(timestamp.minusYears(1).toInstant.toEpochMilli)}, 'testiselite')""",
          sqlu"""insert into vastaanotot
                 (henkilo, hakukohde, action, ilmoittaja, "timestamp", selite)
                 values ($poikkeus_henkilo, $poikkeus_hakukohde, 'VastaanotaSitovasti'::vastaanotto_action, 'ilmoittaja', ${new java.sql.Timestamp(poikkeus_timestamp.toInstant.toEpochMilli)}, 'testiselite')""",
          sqlu"""insert into vastaanotot
                 (henkilo, hakukohde, action, ilmoittaja, "timestamp", selite)
                 values ($poikkeus_ja_kk_henkilo, $poikkeus_hakukohde, 'VastaanotaSitovasti'::vastaanotto_action, 'ilmoittaja', ${new java.sql.Timestamp(poikkeus_timestamp.toInstant.toEpochMilli)}, 'testiselite')""",
          sqlu"""insert into vastaanotot
                 (henkilo, hakukohde, action, ilmoittaja, "timestamp", selite)
                 values ($poikkeus_ja_kk_henkilo, $hakukohdekk, 'VastaanotaSitovasti'::vastaanotto_action, 'ilmoittaja', ${new java.sql.Timestamp(timestamp.toInstant.toEpochMilli)}, 'testiselite')""",
          sqlu"""insert into vanhat_vastaanotot (henkilo, hakukohde, tarjoaja, koulutuksen_alkamiskausi, kk_tutkintoon_johtava, ilmoittaja, "timestamp")
                 values ($henkilo, $vanha_hakukohde, $vanha_tarjoaja, '2014S', true, 'KAYTTAJA', ${new java.sql.Timestamp(vanha_timestamp.toInstant.toEpochMilli)})""",
          sqlu"""insert into vanhat_vastaanotot (henkilo, hakukohde, tarjoaja, koulutuksen_alkamiskausi, kk_tutkintoon_johtava, ilmoittaja, "timestamp")
                 values ($vanha_henkilo, $vanha_hakukohde, $vanha_tarjoaja, '2014S', true, 'KAYTTAJA', ${new java.sql.Timestamp(vanha_timestamp.toInstant.toEpochMilli)})"""
        ).transactionally)
  })

  "GET /auth/ensikertalaisuus/:henkiloOid/historia" should {
    "return 401 without a session" in {
      get(s"auth/ensikertalaisuus/$henkilo/historia", Map(), Map("Content-Type" -> "application/json")) {
        status mustEqual 401
      }
    }

    "return 401 when the session cookie is malformed" in {
      get(s"auth/ensikertalaisuus/$henkilo/historia", Map(), sessionHeaders("not-a-uuid")) {
        status must_== 401
      }
    }

    "return 403 without VALINTATULOSSERVICE_CRUD at the root organisation or organisation rights" in {
      get(s"auth/ensikertalaisuus/$henkilo/historia", Map(), sessionHeaders(wrongRolesSession)) {
        status mustEqual 403
      }
    }

    "return 403 when the caller's organisations do not give access to the person" in {
      get(s"auth/ensikertalaisuus/$henkilo/historia", Map(), sessionHeaders(muuVirkailijaSession)) {
        status mustEqual 403
      }
    }

    "return the history when the caller's organisations give access to the person" in {
      get(s"auth/ensikertalaisuus/$henkilo/historia", Map(), sessionHeaders(sallittuVirkailijaSession)) {
        status mustEqual 200
        body must contain(hakukohdekk)
      }
    }

    "return the history of vastaanotot for the rekisterinpitäjä" in {
      get(s"auth/ensikertalaisuus/$henkilo/historia", Map(), sessionHeaders(ophSession)) {
        status mustEqual 200
        body mustEqual (
          """{"opintopolku":[{"personOid":"1.2.246.562.24.00000000001","hakuOid":"1.2.246.561.29.00000000001","hakukohdeOid":"1.2.246.561.20.00000000001","vastaanottoAction":"VastaanotaSitovasti","vastaanottoaika":"2014-07-01T13:00:10Z"}],"""
              + """"vanhat":[{"personOid":"1.2.246.562.24.00000000001","hakukohde":"Vanhan hakukohteen nimi:101","vastaanottoaika":"2014-06-19T13:00:10Z"}]}"""
        )
      }
    }

    "still include the vastaanotto to a hakukohde of an exempt tarjoaja" in {
      get(s"auth/ensikertalaisuus/$poikkeus_henkilo/historia", Map(), sessionHeaders(ophSession)) {
        status mustEqual 200
        body must contain(poikkeus_hakukohde)
      }
    }

    "return 400 Bad Request for invalid henkilo oid" in {
      get("auth/ensikertalaisuus/foo/historia", Map(), sessionHeaders(ophSession)) {
        status mustEqual 400
      }
    }
  }

  "The unauthenticated /ensikertalaisuus endpoints" should {
    "no longer exist" in {
      get(s"ensikertalaisuus/$henkilo/historia", Map(), sessionHeaders(ophSession)) {
        status mustEqual 404
      }
      postJSON("ensikertalaisuus?koulutuksenAlkamiskausi=2014K", write(Seq(henkilo)), sessionHeaders(ophSession)) {
        status mustEqual 404
      }
      get(s"ensikertalaisuus/$henkilo", Map("koulutuksenAlkamiskausi" -> "2015K"), sessionHeaders(ophSession)) {
        status mustEqual 404
      }
    }
  }

  "POST /auth/ensikertalaisuus" should {
    "return 401 without a session" in {
      postJSON("auth/ensikertalaisuus?koulutuksenAlkamiskausi=2014K", write(Seq(henkilo)), Map()) {
        status mustEqual 401
      }
    }

    "return 403 without VALINTATULOSSERVICE_CRUD at the root organisation" in {
      postJSON("auth/ensikertalaisuus?koulutuksenAlkamiskausi=2014K", write(Seq(henkilo)), sessionHeaders(wrongRolesSession)) {
        status mustEqual 403
      }
    }

    "return 403 for a caller who only has organisation rights" in {
      postJSON("auth/ensikertalaisuus?koulutuksenAlkamiskausi=2014K", write(Seq(henkilo)), sessionHeaders(sallittuVirkailijaSession)) {
        status mustEqual 403
      }
    }

    "return a sequence of ensikertalaisuus, ignoring vastaanotot to hakukohteet of an exempt tarjoaja" in {
      val personOidsToQuery = Seq(henkilo, vastaanottamaton_henkilo, poikkeus_henkilo, poikkeus_ja_kk_henkilo)
      postJSON("auth/ensikertalaisuus?koulutuksenAlkamiskausi=2015K", write(personOidsToQuery), sessionHeaders(ophSession)) {
        status mustEqual 200
        val ensikertalaisuuses = read[Seq[Ensikertalaisuus]](body).sortBy(_.personOid)
        ensikertalaisuuses must have size 4
        ensikertalaisuuses.head mustEqual EiEnsikertalainen(henkilo, Date.from(timestamp.toInstant))
        ensikertalaisuuses(1) mustEqual Ensikertalainen(vastaanottamaton_henkilo)
        ensikertalaisuuses(2) mustEqual Ensikertalainen(poikkeus_henkilo)
        ensikertalaisuuses(3) mustEqual EiEnsikertalainen(poikkeus_ja_kk_henkilo, Date.from(timestamp.toInstant))
      }
    }

    "return a sequence of ensikertalaisuus based on vanhat_vastaanotot" in {
      val personOidsToQuery = Seq(henkilo, vastaanottamaton_henkilo, vanha_henkilo)
      postJSON("auth/ensikertalaisuus?koulutuksenAlkamiskausi=2014K", write(personOidsToQuery), sessionHeaders(ophSession)) {
        val ensikertalaisuuses = read[Seq[Ensikertalaisuus]](body).sortBy(_.personOid)
        ensikertalaisuuses must have size 3
        ensikertalaisuuses.head mustEqual EiEnsikertalainen(henkilo, Date.from(vanha_timestamp.toInstant))
        ensikertalaisuuses(1) mustEqual Ensikertalainen(vastaanottamaton_henkilo)
        ensikertalaisuuses(2) mustEqual EiEnsikertalainen(vanha_henkilo, Date.from(vanha_timestamp.toInstant))
      }
    }

    "return 400 Bad Request for invalid koulutuksenAlkamiskausi" in {
      postJSON("auth/ensikertalaisuus?koulutuksenAlkamiskausi=foo", write(Seq(henkilo)), sessionHeaders(ophSession)) {
        status mustEqual 400
      }
    }

    "return 400 Bad Request if too many henkilo oids is sent" in {
      val tooManyPersonOids = appConfig.settings.valintaRekisteriEnsikertalaisuusMaxPersonOids + 1
      postJSON("auth/ensikertalaisuus?koulutuksenAlkamiskausi=2015K", write((1 to tooManyPersonOids).map(i => s"1.2.246.562.24.$i")), sessionHeaders(ophSession)) {
        status mustEqual 400
      }
    }
  }

  override def after: Unit = deleteAll()
}
