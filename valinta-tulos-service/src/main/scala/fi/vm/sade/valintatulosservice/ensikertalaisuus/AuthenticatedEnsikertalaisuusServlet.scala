package fi.vm.sade.valintatulosservice.ensikertalaisuus

import fi.vm.sade.auditlog.{Audit, Changes, Target}
import fi.vm.sade.valintatulosservice.config.VtsAppConfig.VtsAppConfig
import fi.vm.sade.valintatulosservice.ensikertalaisuus.EnsikertalaisuusServlet._
import fi.vm.sade.security.AuthorizationFailedException
import fi.vm.sade.valintatulosservice.hakemus.HenkilonTietojenKatseluoikeus
import fi.vm.sade.valintatulosservice.security.Role
import fi.vm.sade.valintatulosservice.valintarekisteri.db.SessionRepository
import fi.vm.sade.valintatulosservice.valintarekisteri.ensikertalaisuus.EnsikertalaisuusService
import fi.vm.sade.valintatulosservice.{Authenticated, CasAuthenticatedServlet, VastaanottotietojenLuku, VtsServletBase}
import org.json4s.Formats
import org.scalatra.swagger._

/**
 * Ensikertalaisuus-rajapintojen autentikoidut versiot. Rekisterinpitäjällä tarkoitetaan kutsujaa, jolla on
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
  override implicit val jsonFormats: Formats = EnsikertalaisuusServlet.ensikertalaisuusJsonFormats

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
