package fi.vm.sade.valintatulosservice.local

import fi.vm.sade.auditlog.Audit
import fi.vm.sade.sijoittelu.domain.ValintatuloksenTila
import fi.vm.sade.security.AuthorizationFailedException
import fi.vm.sade.utils.ServletTest
import fi.vm.sade.valintatulosservice._
import fi.vm.sade.valintatulosservice.hakemus.{AtaruHakemus, AtaruHakemusRepository, AtaruResponse, WithHakemusOids}
import fi.vm.sade.valintatulosservice.logging.Logging
import fi.vm.sade.valintatulosservice.ohjausparametrit.{Ohjausparametrit, OhjausparametritService}
import fi.vm.sade.valintatulosservice.oili.OiliService
import fi.vm.sade.valintatulosservice.oppijanumerorekisteri.{Henkilo, OppijanumerorekisteriService}
import fi.vm.sade.valintatulosservice.security.{CasSession, Role, ServiceTicket}
import fi.vm.sade.valintatulosservice.tarjonta.{Haku, HakuService, HakukohdeOili, YhdenPaikanSaanto}
import fi.vm.sade.valintatulosservice.valintarekisteri.db.{LukuvuosimaksuRepository, SessionRepository, ValinnantulosRepository}
import fi.vm.sade.valintatulosservice.valintarekisteri.domain._
import fi.vm.sade.valintatulosservice.valintarekisteri.hakukohde.HakukohdeRecordService
import org.junit.runner.RunWith
import org.scalatra.swagger.Swagger
import org.scalatra.test.{EmbeddedJettyContainer, HttpComponentsClient}
import org.specs2.execute.AsResult
import org.specs2.mock.Mockito
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner
import org.specs2.specification.{BeforeAfterAll, ForEach}

import java.time.{OffsetDateTime, ZonedDateTime}
import java.util.UUID

@RunWith(classOf[JUnitRunner])
class OiliServletSpec extends Specification with EmbeddedJettyContainer with HttpComponentsClient with BeforeAfterAll
  with ForEach[(String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository,
                ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository)]
  with ITSetup with Mockito with Logging {

  override def beforeAll(): Unit = start()
  override def afterAll(): Unit = stop()

  def foreach[R: AsResult](f: ((String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository,
                                ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository)) => R): org.specs2.execute.Result = {
    val sessionRepository = mock[SessionRepository]
    val valinnantulosRepository = mock[ValinnantulosRepository]
    val valinnantulosService = mock[ValinnantulosService]
    val hakuService = mock[HakuService]
    val ataruHakemusRepository = mock[AtaruHakemusRepository]
    val oppijanumerorekisteriService = mock[OppijanumerorekisteriService]
    val ohjausparametritService = mock[OhjausparametritService]
    val hakukohdeRecordService = mock[HakukohdeRecordService]
    val lukuvuosimaksuRepository = mock[LukuvuosimaksuRepository]
    val oiliService = new OiliService(ataruHakemusRepository, hakuService, valinnantulosService,
      oppijanumerorekisteriService, valinnantulosRepository, ohjausparametritService, TimeUtil(), hakukohdeRecordService, lukuvuosimaksuRepository)
    val audit = mock[Audit]

    val servlet = new OiliServlet(audit, oiliService, sessionRepository)(mock[Swagger])
    ServletTest.withServlet(this, servlet, (uri: String) => AsResult(f((uri, oiliService, sessionRepository,
      oppijanumerorekisteriService, valinnantulosRepository, valinnantulosService, hakuService,
      ataruHakemusRepository, ohjausparametritService, hakukohdeRecordService, lukuvuosimaksuRepository))))
  }

  private val sessionId = UUID.randomUUID()
  private val oiliSession = CasSession(ServiceTicket("ST"), "1.2.246.562.24.1", Set(Role.OILI_READ))
  private val sessionWithoutOili = CasSession(ServiceTicket("ST"), "1.2.246.562.24.1", Set(Role.ATARU_HAKEMUS_READ))
  private val headers = Map("Cookie" -> s"session=${sessionId.toString}", "Content-type" -> "application/json")

  private val hakijaOid = HakijaOid("1.2.246.562.24.51986460849")
  private val henkilo = Henkilo(hakijaOid, None, None, Some("Sukunimi"), Some("Etunimet"), None, None)

  "GET /cas/oili/ilmoittautuja/:henkiloOid" in {
    "palauttaa 403 jos ei OILI_READ-roolia" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      t._3.get(any()) returns Some(sessionWithoutOili)
      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 403
      }
    }

    "palauttaa 403 kun oikeustarkistus epäonnistuu vasta kutsuketjun sisällä" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val hakemusOid = HakemusOid("1.2.246.562.11.00000000001")
      val hakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
      val hakuOid = HakuOid("1.2.246.562.29.00000000001")

      t._3.get(any()) returns Some(oiliSession)
      t._4.henkilot(Set(hakijaOid)) returns Right(Map(hakijaOid -> henkilo))
      t._5.getHakijanHakemusOidit(hakijaOid) returns Set(hakemusOid)
      t._8.getHakemukset(any[WithHakemusOids]()) returns Right(AtaruResponse(List(
        ataruHakemusFixture(hakemusOid, hakuOid, hakukohdeOid, asiointikieli = "fi", jattoAjanhetki = None)), None))
      t._6.getValinnantuloksetForHakemuksetIlmanOrganisaatiotarkistusta(any[Set[HakemusOid]], any[AuditInfo]) throws
        new AuthorizationFailedException(s"User 1.2.246.562.24.1 has none of the roles in none of the organizations")

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 403
      }
    }

    "palauttaa 404 kun henkilöllä ei ole hakemuksia" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      t._3.get(any()) returns Some(oiliSession)
      t._4.henkilot(Set(hakijaOid)) returns Right(Map(hakijaOid -> henkilo))
      t._5.getHakijanHakemusOidit(hakijaOid) returns Set.empty[HakemusOid]
      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 404
      }
    }

    "käyttää viimeisimmän hakemuksen asiointikieltä kun ONR:llä ei ole asiointikieltä" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val hakemusOid1 = HakemusOid("1.2.246.562.11.00000000001")
      val hakemusOid2 = HakemusOid("1.2.246.562.11.00000000002")
      val hakukohdeOid1 = HakukohdeOid("1.2.246.562.20.00000000001")
      val hakukohdeOid2 = HakukohdeOid("1.2.246.562.20.00000000002")
      val hakuOid = HakuOid("1.2.246.562.29.00000000001")

      t._3.get(any()) returns Some(oiliSession)
      t._4.henkilot(Set(hakijaOid)) returns Right(Map(hakijaOid -> henkilo))
      t._5.getHakijanHakemusOidit(hakijaOid) returns Set(hakemusOid1, hakemusOid2)

      val olderHakemus = ataruHakemusFixture(hakemusOid1, hakuOid, hakukohdeOid1,
        asiointikieli = "fi", jattoAjanhetki = Some(OffsetDateTime.parse("2026-01-01T12:00:00Z")))
      val newerHakemus = ataruHakemusFixture(hakemusOid2, hakuOid, hakukohdeOid2,
        asiointikieli = "sv", jattoAjanhetki = Some(OffsetDateTime.parse("2026-03-01T12:00:00Z")))
      t._8.getHakemukset(any[WithHakemusOids]()) returns Right(AtaruResponse(List(olderHakemus, newerHakemus), None))

      val tulos1 = valinnantulosFixture(hakemusOid1, hakukohdeOid1)
      val tulos2 = valinnantulosFixture(hakemusOid2, hakukohdeOid2)
      t._6.getValinnantuloksetForHakemuksetIlmanOrganisaatiotarkistusta(any[Set[HakemusOid]], any[AuditInfo]) returns Set(tulos1, tulos2)

      t._7.getHakukohdeOili(hakukohdeOid1) returns Right(hakukohdeOiliFixture(hakukohdeOid1, hakuOid))
      t._7.getHakukohdeOili(hakukohdeOid2) returns Right(hakukohdeOiliFixture(hakukohdeOid2, hakuOid))
      t._7.getHaku(hakuOid) returns Right(hakuFixture(hakuOid))
      t._9.ohjausparametrit(hakuOid) returns Right(aktiivinenOhjausparametrit)

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 200
        body must contain("\"asiointikieli\":\"sv\"")
        body must contain("\"koulutuskoodiUrit\":")
        body must contain("\"ilmoittautumisenTila\":")
        body must contain("\"hakutoiveenNumero\":1")
        // hakuvuosi palautetaan haun hakukaudesta (kevät 2026),
        // EI koulutuksen alkamiskaudesta (syksy 2026)
        body must contain("\"hakuvuosi\":\"2026\"")
        body must not(contain("\"hakukausi\""))
      }
    }

    "asettaa hakutoiveenNumeron hakukohteen prioriteetin mukaan" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val hakemusOid = HakemusOid("1.2.246.562.11.00000000001")
      val ekaHakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
      val tokaHakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000002")
      val hakuOid = HakuOid("1.2.246.562.29.00000000001")

      t._3.get(any()) returns Some(oiliSession)
      t._4.henkilot(Set(hakijaOid)) returns Right(Map(hakijaOid -> henkilo))
      t._5.getHakijanHakemusOidit(hakijaOid) returns Set(hakemusOid)
      // Hakija on hakenut hakukohteisiin järjestyksessä [toka, eka] -> toka = hakutoive 1, eka = hakutoive 2
      t._8.getHakemukset(any[WithHakemusOids]()) returns Right(AtaruResponse(List(
        ataruHakemusFixture(hakemusOid, hakuOid, tokaHakukohdeOid, asiointikieli = "fi", jattoAjanhetki = None)
          .copy(hakukohdeOids = List(tokaHakukohdeOid, ekaHakukohdeOid))
      ), None))
      t._6.getValinnantuloksetForHakemuksetIlmanOrganisaatiotarkistusta(any[Set[HakemusOid]], any[AuditInfo]) returns Set(
        valinnantulosFixture(hakemusOid, ekaHakukohdeOid),
        valinnantulosFixture(hakemusOid, tokaHakukohdeOid)
      )
      t._7.getHakukohdeOili(ekaHakukohdeOid) returns Right(hakukohdeOiliFixture(ekaHakukohdeOid, hakuOid))
      t._7.getHakukohdeOili(tokaHakukohdeOid) returns Right(hakukohdeOiliFixture(tokaHakukohdeOid, hakuOid))
      t._7.getHaku(hakuOid) returns Right(hakuFixture(hakuOid))
      t._9.ohjausparametrit(hakuOid) returns Right(aktiivinenOhjausparametrit)

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 200
        body must contain("\"hakukohdeOid\":\"" + tokaHakukohdeOid.toString + "\",\"toteutusOid\":\"1.2.246.562.17.00000000001\",\"koulutuskoodiUrit\":[\"koulutus_371101#1\"],\"hakutoiveenNumero\":1")
        body must contain("\"hakukohdeOid\":\"" + ekaHakukohdeOid.toString + "\",\"toteutusOid\":\"1.2.246.562.17.00000000001\",\"koulutuskoodiUrit\":[\"koulutus_371101#1\"],\"hakutoiveenNumero\":2")
      }
    }

    "palauttaa kaikki hakutoiveet myös ilman vastaanottoa" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val hakemusOid = HakemusOid("1.2.246.562.11.00000000001")
      val hyvaksyttyHakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
      val hylattyHakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000002")
      val hakuOid = HakuOid("1.2.246.562.29.00000000001")

      t._3.get(any()) returns Some(oiliSession)
      t._4.henkilot(Set(hakijaOid)) returns Right(Map(hakijaOid -> henkilo))
      t._5.getHakijanHakemusOidit(hakijaOid) returns Set(hakemusOid)
      t._8.getHakemukset(any[WithHakemusOids]()) returns Right(AtaruResponse(List(
        ataruHakemusFixture(hakemusOid, hakuOid, hyvaksyttyHakukohdeOid, asiointikieli = "fi", jattoAjanhetki = None)
          .copy(hakukohdeOids = List(hyvaksyttyHakukohdeOid, hylattyHakukohdeOid))
      ), None))
      t._6.getValinnantuloksetForHakemuksetIlmanOrganisaatiotarkistusta(any[Set[HakemusOid]], any[AuditInfo]) returns Set(
        valinnantulosFixture(hakemusOid, hyvaksyttyHakukohdeOid),
        valinnantulosFixture(hakemusOid, hylattyHakukohdeOid,
          valinnantila = Hylatty, vastaanottotila = ValintatuloksenTila.KESKEN)
      )
      t._7.getHakukohdeOili(hyvaksyttyHakukohdeOid) returns Right(hakukohdeOiliFixture(hyvaksyttyHakukohdeOid, hakuOid))
      t._7.getHakukohdeOili(hylattyHakukohdeOid) returns Right(hakukohdeOiliFixture(hylattyHakukohdeOid, hakuOid))
      t._7.getHaku(hakuOid) returns Right(hakuFixture(hakuOid))
      t._9.ohjausparametrit(hakuOid) returns Right(aktiivinenOhjausparametrit)

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 200
        // hyväksytty ja vastaanotettu hakutoive
        body must contain("\"valinnanTila\":\"HYVAKSYTTY\",\"vastaanotonTila\":\"VASTAANOTTANUT_SITOVASTI\"")
        // hylätty hakutoive jota ei ole vastaanotettu palautetaan nyt myös
        body must contain("\"valinnanTila\":\"HYLATTY\",\"vastaanotonTila\":\"KESKEN\",\"onkoIlmoittauduttavissa\":false")
      }
    }

    "palauttaa 404 kun haun hakukierros on päättynyt" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val hakemusOid = HakemusOid("1.2.246.562.11.00000000001")
      val hakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
      val hakuOid = HakuOid("1.2.246.562.29.00000000001")

      t._3.get(any()) returns Some(oiliSession)
      t._4.henkilot(Set(hakijaOid)) returns Right(Map(hakijaOid -> henkilo))
      t._5.getHakijanHakemusOidit(hakijaOid) returns Set(hakemusOid)
      t._8.getHakemukset(any[WithHakemusOids]()) returns Right(AtaruResponse(
        List(ataruHakemusFixture(hakemusOid, hakuOid, hakukohdeOid, asiointikieli = "fi", jattoAjanhetki = None)),
        None
      ))
      t._6.getValinnantuloksetForHakemuksetIlmanOrganisaatiotarkistusta(any[Set[HakemusOid]], any[AuditInfo]) returns
        Set(valinnantulosFixture(hakemusOid, hakukohdeOid))
      t._7.getHakukohdeOili(hakukohdeOid) returns Right(hakukohdeOiliFixture(hakukohdeOid, hakuOid))
      t._7.getHaku(hakuOid) returns Right(hakuFixture(hakuOid))
      t._9.ohjausparametrit(hakuOid) returns Right(paattynytOhjausparametrit)

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 404
      }
    }

    "suodattaa pois hakemukset, joiden haun hakukierros on päättynyt" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val aktiivinenHakemusOid = HakemusOid("1.2.246.562.11.00000000001")
      val paattynytHakemusOid = HakemusOid("1.2.246.562.11.00000000002")
      val aktiivinenHakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
      val paattynytHakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000002")
      val aktiivinenHakuOid = HakuOid("1.2.246.562.29.00000000001")
      val paattynytHakuOid = HakuOid("1.2.246.562.29.00000000002")

      t._3.get(any()) returns Some(oiliSession)
      t._4.henkilot(Set(hakijaOid)) returns Right(Map(hakijaOid -> henkilo))
      t._5.getHakijanHakemusOidit(hakijaOid) returns Set(aktiivinenHakemusOid, paattynytHakemusOid)
      t._8.getHakemukset(any[WithHakemusOids]()) returns Right(AtaruResponse(List(
        ataruHakemusFixture(aktiivinenHakemusOid, aktiivinenHakuOid, aktiivinenHakukohdeOid,
          asiointikieli = "fi", jattoAjanhetki = None),
        ataruHakemusFixture(paattynytHakemusOid, paattynytHakuOid, paattynytHakukohdeOid,
          asiointikieli = "fi", jattoAjanhetki = None)
      ), None))
      t._6.getValinnantuloksetForHakemuksetIlmanOrganisaatiotarkistusta(any[Set[HakemusOid]], any[AuditInfo]) returns Set(
        valinnantulosFixture(aktiivinenHakemusOid, aktiivinenHakukohdeOid),
        valinnantulosFixture(paattynytHakemusOid, paattynytHakukohdeOid)
      )
      t._7.getHakukohdeOili(aktiivinenHakukohdeOid) returns Right(hakukohdeOiliFixture(aktiivinenHakukohdeOid, aktiivinenHakuOid))
      t._7.getHakukohdeOili(paattynytHakukohdeOid) returns Right(hakukohdeOiliFixture(paattynytHakukohdeOid, paattynytHakuOid))
      t._7.getHaku(aktiivinenHakuOid) returns Right(hakuFixture(aktiivinenHakuOid))
      t._7.getHaku(paattynytHakuOid) returns Right(hakuFixture(paattynytHakuOid))
      t._9.ohjausparametrit(aktiivinenHakuOid) returns Right(aktiivinenOhjausparametrit)
      t._9.ohjausparametrit(paattynytHakuOid) returns Right(paattynytOhjausparametrit)

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 200
        body must contain(aktiivinenHakemusOid.toString)
        body must not(contain(paattynytHakemusOid.toString))
      }
    }

    "estää ilmoittautumisen, kun tutkintoon johtavan kk-hakukohteen lukuvuosimaksu on maksamatta" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val (hakemusOid, hakukohdeOid, hakuOid) = alustaMaksuvelvollinenHakija(t)
      t._11.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns None

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 200
        body must contain("\"vastaanotonTila\":\"VASTAANOTTANUT_SITOVASTI\",\"onkoIlmoittauduttavissa\":false")
      }
    }

    "sallii ilmoittautumisen, kun lukuvuosimaksu on maksettu" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val (hakemusOid, hakukohdeOid, hakuOid) = alustaMaksuvelvollinenHakija(t)
      t._11.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns
        Some(Lukuvuosimaksu(hakijaOid.toString, hakukohdeOid, Maksuntila.maksettu, "1.2.246.562.24.2", new java.util.Date()))

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 200
        body must contain("\"vastaanotonTila\":\"VASTAANOTTANUT_SITOVASTI\",\"onkoIlmoittauduttavissa\":true")
      }
    }

    "estää ilmoittautumisen eikä kaadu, kun hakukohteen tietoja ei saada" in { t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository) =>
      val (hakemusOid, hakukohdeOid, hakuOid) = alustaMaksuvelvollinenHakija(t)
      t._10.getHakukohdeRecord(hakukohdeOid) returns Left(new RuntimeException("test"))

      get(t._1 + s"/ilmoittautuja/${hakijaOid.toString}", Seq.empty, headers) {
        status must_== 200
        body must contain("\"vastaanotonTila\":\"VASTAANOTTANUT_SITOVASTI\",\"onkoIlmoittauduttavissa\":false")
      }
    }
  }

  private def alustaMaksuvelvollinenHakija(t: (String, OiliService, SessionRepository, OppijanumerorekisteriService, ValinnantulosRepository, ValinnantulosService, HakuService, AtaruHakemusRepository, OhjausparametritService, HakukohdeRecordService, LukuvuosimaksuRepository)): (HakemusOid, HakukohdeOid, HakuOid) = {
    val hakemusOid = HakemusOid("1.2.246.562.11.00000000001")
    val hakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
    val hakuOid = HakuOid("1.2.246.562.29.00000000001")

    t._3.get(any()) returns Some(oiliSession)
    t._4.henkilot(Set(hakijaOid)) returns Right(Map(hakijaOid -> henkilo))
    t._5.getHakijanHakemusOidit(hakijaOid) returns Set(hakemusOid)
    t._8.getHakemukset(any[WithHakemusOids]()) returns Right(AtaruResponse(List(
      ataruHakemusFixture(hakemusOid, hakuOid, hakukohdeOid, asiointikieli = "fi", jattoAjanhetki = None)
        .copy(paymentObligations = Map(hakukohdeOid.toString -> "REQUIRED"))
    ), None))
    t._6.getValinnantuloksetForHakemuksetIlmanOrganisaatiotarkistusta(any[Set[HakemusOid]], any[AuditInfo]) returns
      Set(valinnantulosFixture(hakemusOid, hakukohdeOid))
    t._7.getHakukohdeOili(hakukohdeOid) returns Right(hakukohdeOiliFixture(hakukohdeOid, hakuOid))
    t._7.getHaku(hakuOid) returns Right(hakuFixture(hakuOid).copy(korkeakoulu = true, toinenAste = false))
    t._9.ohjausparametrit(hakuOid) returns Right(aktiivinenOhjausparametrit.copy(ilmoittautuminenPaattyy = Some(ZonedDateTime.now.plusDays(30))))
    t._10.getHakukohdeRecord(hakukohdeOid) returns Right(YPSHakukohde(hakukohdeOid, hakuOid, Syksy(2026)))
    (hakemusOid, hakukohdeOid, hakuOid)
  }

  private val aktiivinenOhjausparametrit: Ohjausparametrit =
    Ohjausparametrit.empty.copy(hakukierrosPaattyy = Some(ZonedDateTime.now.plusYears(1)))

  private val paattynytOhjausparametrit: Ohjausparametrit =
    Ohjausparametrit.empty.copy(hakukierrosPaattyy = Some(ZonedDateTime.now.minusDays(1)))

  private def ataruHakemusFixture(hakemusOid: HakemusOid, hakuOid: HakuOid, hakukohdeOid: HakukohdeOid,
                                  asiointikieli: String, jattoAjanhetki: Option[OffsetDateTime]): AtaruHakemus =
    AtaruHakemus(
      oid = hakemusOid,
      hakuOid = hakuOid,
      hakukohdeOids = List(hakukohdeOid),
      henkiloOid = hakijaOid,
      asiointikieli = asiointikieli,
      email = "",
      paymentObligations = Map.empty,
      jattoAjanhetki = jattoAjanhetki
    )

  private def valinnantulosFixture(hakemusOid: HakemusOid, hakukohdeOid: HakukohdeOid,
                                   valinnantila: Valinnantila = Hyvaksytty,
                                   vastaanottotila: ValintatuloksenTila = ValintatuloksenTila.VASTAANOTTANUT_SITOVASTI): ValinnantulosWithTilahistoria =
    ValinnantulosWithTilahistoria(
      Valinnantulos(
        hakukohdeOid = hakukohdeOid,
        valintatapajonoOid = ValintatapajonoOid("1.2.246.562.20.00000000099"),
        hakemusOid = hakemusOid,
        henkiloOid = hakijaOid.toString,
        valinnantila = valinnantila,
        ehdollisestiHyvaksyttavissa = Some(false),
        ehdollisenHyvaksymisenEhtoKoodi = None,
        ehdollisenHyvaksymisenEhtoFI = None,
        ehdollisenHyvaksymisenEhtoSV = None,
        ehdollisenHyvaksymisenEhtoEN = None,
        valinnantilanKuvauksenTekstiFI = None,
        valinnantilanKuvauksenTekstiSV = None,
        valinnantilanKuvauksenTekstiEN = None,
        julkaistavissa = Some(true),
        hyvaksyttyVarasijalta = Some(false),
        hyvaksyPeruuntunut = Some(false),
        vastaanottotila = vastaanottotila,
        ilmoittautumistila = EiTehty
      ),
      List.empty
    )

  private def hakukohdeOiliFixture(hakukohdeOid: HakukohdeOid, hakuOid: HakuOid): HakukohdeOili =
    HakukohdeOili(
      oid = hakukohdeOid,
      hakuOid = hakuOid,
      jarjestyspaikkaOid = "1.2.246.562.10.00000000001",
      toteutusOid = "1.2.246.562.17.00000000001",
      koulutusKoodiUrit = List("koulutus_371101#1")
    )

  private def hakuFixture(hakuOid: HakuOid): Haku =
    Haku(
      oid = hakuOid,
      yhteishaku = true,
      korkeakoulu = false,
      toinenAste = true,
      sallittuKohdejoukkoKelaLinkille = false,
      käyttääSijoittelua = true,
      käyttääHakutoiveidenPriorisointia = true,
      varsinaisenHaunOid = None,
      sisältyvätHaut = Set.empty,
      // Koulutuksen alkamiskausi (syksy) eroaa tarkoituksella haun hakukaudesta (kevät),
      // jotta testi varmistaa että OILI palauttaa haun hakukauden eikä koulutuksen alkamiskautta.
      koulutuksenAlkamiskausi = Some(Syksy(2026)),
      yhdenPaikanSaanto = YhdenPaikanSaanto(voimassa = false, syy = ""),
      nimi = Map.empty,
      hakukausi = Some(Kevat(2026))
    )
}
