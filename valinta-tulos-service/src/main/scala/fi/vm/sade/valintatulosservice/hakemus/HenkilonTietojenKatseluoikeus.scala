package fi.vm.sade.valintatulosservice.hakemus

import java.util.concurrent.TimeUnit

import fi.vm.sade.javautils.nio.cas.CasClientBuilder
import fi.vm.sade.security.ScalaCasConfig
import fi.vm.sade.valintatulosservice.config.VtsAppConfig.VtsAppConfig
import fi.vm.sade.valintatulosservice.organisaatio.{Organisaatio, OrganisaatioService}
import fi.vm.sade.valintatulosservice.security.{Role, Session}
import org.asynchttpclient.RequestBuilder
import org.json4s.native.JsonMethods.parse
import org.json4s.native.Serialization.write
import org.json4s.{DefaultFormats, Formats}

import scala.compat.java8.FutureConverters.toScala
import scala.concurrent.Await
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.duration.Duration

/**
 * Saako käyttäjä katsoa henkilön tietoja organisaatio-oikeuksiensa perusteella.
 */
trait HenkilonTietojenKatseluoikeus {
  def saaKatsoa(session: Session, henkiloOid: String): Either[Throwable, Boolean]
}

trait HakemuspalveluPermissionClient {
  def checkPermission(personOidsForSamePerson: Set[String], organisationOids: Set[String]): Either[Throwable, Boolean]
}

private case class AtaruPermissionCheckRequest(personOidsForSamePerson: List[String],
                                               organisationOids: List[String],
                                               loggedInUserRoles: List[String])
private case class AtaruPermissionCheckResponse(accessAllowed: Boolean, errorMessage: Option[String])

class RemoteHakemuspalveluPermissionClient(config: VtsAppConfig) extends HakemuspalveluPermissionClient {
  private implicit val jsonFormats: Formats = DefaultFormats

  private val client =
    config.securityContext.javaCasClient.getOrElse(
      CasClientBuilder.build(ScalaCasConfig(
        config.settings.securitySettings.casUsername,
        config.settings.securitySettings.casPassword,
        config.settings.securitySettings.casUrl,
        config.ophUrlProperties.url("url-ataru-service"),
        config.settings.callerId,
        config.settings.callerId,
        "/auth/cas",
        "ring-session"
      )))

  override def checkPermission(personOidsForSamePerson: Set[String], organisationOids: Set[String]): Either[Throwable, Boolean] = {
    val url = config.ophUrlProperties.url("ataru-service.checkpermission")
    val req = new RequestBuilder()
      .setMethod("POST")
      .setUrl(url)
      .addHeader("Content-type", "application/json")
      .setBody(write(AtaruPermissionCheckRequest(personOidsForSamePerson.toList.sorted, organisationOids.toList.sorted, Nil)))
      .build()
    val result = toScala(client.execute(req)).map {
      case r if r.getStatusCode == 200 =>
        val response = parse(r.getResponseBodyAsStream).extract[AtaruPermissionCheckResponse]
        // Hakemuspalvelu palauttaa virhetilanteessa accessAllowed=false ja virheilmoituksen: ei tulkita sitä kielloksi
        response.errorMessage match {
          case Some(error) => Left(new RuntimeException(s"Hakemuspalvelun oikeustarkistus $url epäonnistui: $error"))
          case None => Right(response.accessAllowed)
        }
      case r =>
        Left(new RuntimeException(s"Hakemuspalvelun oikeustarkistus $url epäonnistui tilalla ${r.getStatusCode}: ${r.getResponseBody}"))
    }
    try {
      Await.result(result, Duration(1, TimeUnit.MINUTES))
    } catch {
      case e: Throwable => Left(e)
    }
  }
}

/**
 * Kysyy hakemuspalvelulta, onko henkilöllä hakemusta, johon käyttäjällä on oikeus niiden organisaatioiden kautta,
 * joihin hänellä on sijoittelun lukuoikeus (APP_SIJOITTELU_READ, _READ_UPDATE tai _CRUD).
 *
 * Hakemuspalvelu vertaa organisaatioita sellaisenaan, joten mukaan lähetetään myös aliorganisaatiot. Jos käyttäjällä
 * on oikeus juuriorganisaatioon, katselu sallitaan kysymättä hakemuspalvelulta: juuren alla ovat kaikki organisaatiot,
 * mutta hakemuspalvelu hyväksyisi juuren oidilla vain OPH:n omistamat lomakkeet ja hakukohteet.
 */
class HakemuspalveluKatseluoikeus(organisaatioService: OrganisaatioService,
                                  permissionClient: HakemuspalveluPermissionClient,
                                  aliases: String => Set[String],
                                  rootOrganisaatioOid: String) extends HenkilonTietojenKatseluoikeus {

  override def saaKatsoa(session: Session, henkiloOid: String): Either[Throwable, Boolean] = {
    val organisaatioOids = HakemuspalveluKatseluoikeus.sijoittelunLukuoikeusOrganisaatiot(session.roles)
    if (organisaatioOids.isEmpty) {
      Right(false)
    } else if (organisaatioOids.contains(rootOrganisaatioOid)) {
      Right(true)
    } else {
      aliorganisaatioineen(organisaatioOids).right.flatMap(kaikkiOrganisaatioOids =>
        permissionClient.checkPermission(aliases(henkiloOid) + henkiloOid, kaikkiOrganisaatioOids))
    }
  }

  private def aliorganisaatioineen(organisaatioOids: Set[String]): Either[Throwable, Set[String]] = {
    organisaatioOids.foldLeft[Either[Throwable, Set[String]]](Right(Set.empty)) {
      case (Left(e), _) => Left(e)
      case (Right(oids), oid) =>
        // hierarkiahaku palauttaa myös organisaation vanhemmat, joten poimitaan vain organisaation oma alipuu
        organisaatioService.hae(oid).right.map(hierarkia =>
          oids + oid ++ hierarkia.find(_.oid == oid).map(HakemuspalveluKatseluoikeus.alipuunOidit).getOrElse(Set.empty))
    }
  }
}

object HakemuspalveluKatseluoikeus {
  private val sijoittelunLukuoikeus = (
    "^(?:" + List(Role.SIJOITTELU_READ, Role.SIJOITTELU_READ_UPDATE, Role.SIJOITTELU_CRUD).map(_.s).mkString("|") + ")_" +
      """(\d+(?:\.\d+)+)$""").r

  def sijoittelunLukuoikeusOrganisaatiot(roles: Set[Role]): Set[String] =
    roles.map(_.s).collect { case sijoittelunLukuoikeus(organisaatioOid) => organisaatioOid }

  def alipuunOidit(organisaatio: Organisaatio): Set[String] =
    organisaatio.children.foldLeft(Set(organisaatio.oid))((oids, child) => oids ++ alipuunOidit(child))
}

/**
 * Testikäyttöön: ei kutsuja ulkoisiin palveluihin. Sallii katselun, jos käyttäjällä on sijoittelun lukuoikeus
 * organisaatioon sallittuOrganisaatioOid.
 */
class StubbedHenkilonTietojenKatseluoikeus extends HenkilonTietojenKatseluoikeus {
  override def saaKatsoa(session: Session, henkiloOid: String): Either[Throwable, Boolean] =
    Right(HakemuspalveluKatseluoikeus.sijoittelunLukuoikeusOrganisaatiot(session.roles)
      .contains(StubbedHenkilonTietojenKatseluoikeus.sallittuOrganisaatioOid))
}

object StubbedHenkilonTietojenKatseluoikeus {
  val sallittuOrganisaatioOid = "1.2.246.562.10.39804091914"
}
