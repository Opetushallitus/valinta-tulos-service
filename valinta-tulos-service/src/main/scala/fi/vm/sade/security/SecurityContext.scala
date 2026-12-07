package fi.vm.sade.security

import java.util.concurrent.TimeUnit

import fi.vm.sade.javautils.nio.cas.CasClient
import fi.vm.sade.valintatulosservice.security.Role

import scala.concurrent.duration.Duration

trait SecurityContext {
  def casServiceIdentifier: String
  def javaCasClient: Option[CasClient]
  def validateServiceTicketTimeout: Duration
}

class ProductionSecurityContext(
  val casServiceIdentifier: String,
  val validateServiceTicketTimeout: Duration = Duration(1, TimeUnit.SECONDS)) extends SecurityContext {
    override val javaCasClient: Option[CasClient] = None

    /**
     * Säilytetty kirjastoa käyttävien palveluiden (sijoittelu) yhteensopivuuden vuoksi. Rooleja ei enää käytetä:
     * vaaditut roolit määritellään reittikohtaisesti CasFilterissä.
     */
    @deprecated("requiredRoles ei ole enää käytössä, roolit tarkistetaan reittikohtaisesti CasFilterissä", "8.6.2")
    def this(casServiceIdentifier: String, requiredRoles: Set[Role], validateServiceTicketTimeout: Duration) =
      this(casServiceIdentifier, validateServiceTicketTimeout)
}

