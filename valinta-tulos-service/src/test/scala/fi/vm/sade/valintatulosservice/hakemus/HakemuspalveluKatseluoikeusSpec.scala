package fi.vm.sade.valintatulosservice.hakemus

import fi.vm.sade.valintatulosservice.organisaatio.{Organisaatio, OrganisaatioService, Organisaatiot}
import fi.vm.sade.valintatulosservice.security.{AuditSession, Role, Session}
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner

@RunWith(classOf[JUnitRunner])
class HakemuspalveluKatseluoikeusSpec extends Specification {
  private val root = "1.2.246.562.10.00000000001"
  private val koulutustoimija = "1.2.246.562.10.100"
  private val oppilaitos = "1.2.246.562.10.200"
  private val toimipiste = "1.2.246.562.10.300"
  private val sisarOppilaitos = "1.2.246.562.10.400"
  private val henkilo = "1.2.246.562.24.1"
  private val alias = "1.2.246.562.24.2"

  private def organisaatio(oid: String, children: Organisaatio*): Organisaatio =
    Organisaatio(oid, Map.empty, None, Nil, "AKTIIVINEN", children)

  // Kuten organisaatiopalvelun hierarkiahaku: palauttaa polun juuresta haettuun organisaatioon ja sen alipuun,
  // mutta myös vanhemman muut lapset ovat puussa
  private val hierarkia = Organisaatiot(Seq(
    organisaatio(koulutustoimija,
      organisaatio(oppilaitos, organisaatio(toimipiste)),
      organisaatio(sisarOppilaitos))))

  private class RecordingPermissionClient(result: Either[Throwable, Boolean]) extends HakemuspalveluPermissionClient {
    var calls: List[(Set[String], Set[String])] = Nil
    override def checkPermission(personOids: Set[String], organisationOids: Set[String]): Either[Throwable, Boolean] = {
      calls = calls :+ ((personOids, organisationOids))
      result
    }
  }

  private class FakeOrganisaatioService(result: Either[Throwable, Organisaatiot] = Right(hierarkia)) extends OrganisaatioService {
    var haetut: List[String] = Nil
    override def hae(oid: String): Either[Throwable, Organisaatiot] = {
      haetut = haetut :+ oid
      result
    }
  }

  private def session(roles: String*): Session = AuditSession("1.2.246.562.24.99", roles.map(Role(_)).toSet)

  private def katseluoikeus(client: HakemuspalveluPermissionClient, organisaatioService: OrganisaatioService = new FakeOrganisaatioService()) =
    new HakemuspalveluKatseluoikeus(organisaatioService, client, oid => if (oid == henkilo) Set(alias) else Set.empty, root)

  "HakemuspalveluKatseluoikeus" should {
    "deny without calling hakemuspalvelu when the caller has no organisation-specific sijoittelu read rights" in {
      val client = new RecordingPermissionClient(Right(true))
      katseluoikeus(client).saaKatsoa(session("APP_SIJOITTELU_READ", "APP_VALINTATULOSSERVICE_CRUD_" + oppilaitos, "APP_ATARU_HAKEMUS_READ_" + oppilaitos), henkilo) must beRight(false)
      client.calls must beEmpty
    }

    "ask hakemuspalvelu with the person's aliases and the organisation's own subtree, not its parents or siblings" in {
      val client = new RecordingPermissionClient(Right(true))
      katseluoikeus(client).saaKatsoa(session("APP_SIJOITTELU_READ_" + oppilaitos), henkilo) must beRight(true)
      client.calls must_== List((Set(henkilo, alias), Set(oppilaitos, toimipiste)))
    }

    "accept READ_UPDATE and CRUD as read rights" in {
      val client = new RecordingPermissionClient(Right(true))
      katseluoikeus(client).saaKatsoa(session("APP_SIJOITTELU_READ_UPDATE_" + toimipiste, "APP_SIJOITTELU_CRUD_" + sisarOppilaitos), henkilo) must beRight(true)
      client.calls must_== List((Set(henkilo, alias), Set(toimipiste, sisarOppilaitos)))
    }

    "return false when hakemuspalvelu denies access" in {
      katseluoikeus(new RecordingPermissionClient(Right(false))).saaKatsoa(session("APP_SIJOITTELU_READ_" + oppilaitos), henkilo) must beRight(false)
    }

    "allow without calling hakemuspalvelu when the caller has sijoittelu read rights for the root organisation" in {
      val client = new RecordingPermissionClient(Right(false))
      val organisaatioService = new FakeOrganisaatioService()
      katseluoikeus(client, organisaatioService).saaKatsoa(session("APP_SIJOITTELU_READ_" + root, "APP_SIJOITTELU_READ_" + oppilaitos), henkilo) must beRight(true)
      organisaatioService.haetut must beEmpty
      client.calls must beEmpty
    }

    "fail when the organisation hierarchy cannot be fetched" in {
      val client = new RecordingPermissionClient(Right(true))
      val failing = new FakeOrganisaatioService(Left(new RuntimeException("organisaatiopalvelu ei vastaa")))
      katseluoikeus(client, failing).saaKatsoa(session("APP_SIJOITTELU_READ_" + oppilaitos), henkilo) must beLeft
      client.calls must beEmpty
    }

    "fail when hakemuspalvelu fails" in {
      katseluoikeus(new RecordingPermissionClient(Left(new RuntimeException("virhe")))).saaKatsoa(session("APP_SIJOITTELU_READ_" + oppilaitos), henkilo) must beLeft
    }
  }
}
