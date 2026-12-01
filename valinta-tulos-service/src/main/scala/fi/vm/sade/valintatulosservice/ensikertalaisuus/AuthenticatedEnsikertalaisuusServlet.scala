package fi.vm.sade.valintatulosservice.ensikertalaisuus

import fi.vm.sade.auditlog.{Audit, Changes, Target}
import fi.vm.sade.valintatulosservice.config.VtsAppConfig.VtsAppConfig
import fi.vm.sade.valintatulosservice.ensikertalaisuus.AuthenticatedEnsikertalaisuusServlet._
import fi.vm.sade.security.AuthorizationFailedException
import fi.vm.sade.valintatulosservice.hakemus.HenkilonTietojenKatseluoikeus
import fi.vm.sade.valintatulosservice.json.JsonFormats
import fi.vm.sade.valintatulosservice.security.Role
import fi.vm.sade.valintatulosservice.valintarekisteri.db.SessionRepository
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.Kausi
import fi.vm.sade.valintatulosservice.valintarekisteri.ensikertalaisuus.EnsikertalaisuusService
import fi.vm.sade.valintatulosservice.{Authenticated, CasAuthenticatedServlet, VastaanottotietojenLuku, VtsServletBase}
import org.json4s.Formats
import org.json4s.jackson.Serialization.read
import org.scalatra.swagger._

/**
 * Ensikertalaisuus-rajapinnat. Rekisterinpitäjällä tarkoitetaan kutsujaa, jolla on
 * VALINTATULOSSERVICE_CRUD-oikeus OPH:n organisaatiolla.
 *
 * - POST /: vain rekisterinpitäjä
 * - GET /:henkilo/historia: rekisterinpitäjä, tai käyttäjä jolle hakemuspalvelu sallii henkilön tietojen katselun
 */
class AuthenticatedEnsikertalaisuusServlet(audit: Audit,
                                           ensikertalaisuusService: EnsikertalaisuusService,
                                           maxHenkiloOids: Int,
                                           val sessionRepository: SessionRepository,
                                           katseluoikeus: HenkilonTietojenKatseluoikeus)
                                          (implicit val swagger: Swagger, appConfig: VtsAppConfig)
  extends VtsServletBase with CasAuthenticatedServlet with EnsikertalaisuusSwagger {
  override implicit val jsonFormats: Formats = AuthenticatedEnsikertalaisuusServlet.ensikertalaisuusJsonFormats

  override protected def applicationDescription: String = "Ensikertalaisuus-tiedon vastaanotto-osuus (CAS-autentikoitu)"

  get("/:henkilo/historia", operation(getVastaanottoHistoriaSwagger)) {
    implicit val authenticated: Authenticated = authenticate
    val henkilo = henkiloOid(params("henkilo"))
    if (!authenticated.session.hasAnyRole(Set(Role.VALINTATULOSSERVICE_CRUD_OPH))) {
      katseluoikeus.saaKatsoa(authenticated.session, henkilo) match {
        case Right(true) =>
        case Right(false) => throw new AuthorizationFailedException()
        case Left(e) => throw new RuntimeException(s"Henkilön $henkilo tietojen katseluoikeuden tarkistus epäonnistui", e)
      }
    }

    audit.log(auditInfo.user, VastaanottotietojenLuku,
      new Target.Builder().setField("henkiloOid", henkilo).build(),
      new Changes.Builder().build())
    ensikertalaisuusService.findVastaanottoHistory(henkilo)
  }

  post("/", operation(postEnsikertalaisuusSwagger)) {
    implicit val authenticated: Authenticated = authenticate
    authorize(Role.VALINTATULOSSERVICE_CRUD_OPH)

    val henkilot = henkiloOids(request.body, maxHenkiloOids)
    val kausi = parseKausi(params("koulutuksenAlkamiskausi"))
    audit.log(auditInfo.user, VastaanottotietojenLuku,
      new Target.Builder()
        .setField("henkiloOidit", henkilot.toSeq.sorted.mkString(","))
        .setField("koulutuksenAlkamiskausi", params("koulutuksenAlkamiskausi"))
        .build(),
      new Changes.Builder().build())
    ensikertalaisuusService.findEnsikertalaisuus(henkilot, kausi)
  }
}

object AuthenticatedEnsikertalaisuusServlet {
  val ensikertalaisuusJsonFormats: Formats = JsonFormats.jsonFormats

  def parseKausi(d: String): Kausi = Kausi(d)

  def henkiloOid(oid: String): String = {
    require(oid.startsWith("1.2.246.562.24.") || oid.startsWith("1.2.246.562.98."), "Illegal henkilo oid")
    oid
  }

  def henkiloOids(body: String, maxHenkiloOids: Int): Set[String] = {
    implicit val formats: Formats = ensikertalaisuusJsonFormats
    val henkilot = read[Set[String]](body).map(henkiloOid)
    if (henkilot.size > maxHenkiloOids) throw new IllegalArgumentException(s"Too many henkilo oids (limit is $maxHenkiloOids, got ${henkilot.size})")
    henkilot
  }
}
