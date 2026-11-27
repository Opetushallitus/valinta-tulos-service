package fi.vm.sade.valintatulosservice

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.{Duration, Instant}
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

import fi.vm.sade.javautils.nio.cas.CasClientBuilder
import fi.vm.sade.security.ScalaCasConfig
import jakarta.servlet.http.{Cookie, HttpServlet, HttpServletRequest, HttpServletResponse}
import jakarta.servlet.{Filter, FilterChain, ServletRequest, ServletResponse}
import org.slf4j.LoggerFactory

import scala.collection.JavaConverters._
import scala.util.{Failure, Success, Try}

case class SynchronizerSession(personOid: String, roles: Set[String], expires: Instant)

object Authentication {
  val sessionCookieName = "session"
  val loginPath = "/auth/login"
  // Rajapintoja saa kutsua vain rekisterinpitäjä: VALINTATULOSSERVICE_CRUD OPH:n organisaatiolla
  val requiredRole = "APP_VALINTATULOSSERVICE_CRUD_1.2.246.562.10.00000000001"

  def sessionId(request: HttpServletRequest): Option[UUID] =
    Option(request.getCookies).toList.flatten
      .find(_.getName == sessionCookieName)
      .flatMap(cookie => Try(UUID.fromString(cookie.getValue)).toOption)

  def writeResponse(status: Int, message: String, response: HttpServletResponse): Unit = {
    response.setStatus(status)
    response.setCharacterEncoding("UTF-8")
    response.setContentType("text/plain")
    response.getOutputStream.println(message)
  }
}

trait TicketValidator {
  /** Palauttaa tiketin haltijan henkilö-oidin ja roolit (ilman ROLE_-etuliitettä). */
  def validate(ticket: String): Try[(String, Set[String])]
}

class CasTicketValidator(casUrl: String, service: String, callerId: String) extends TicketValidator {
  // Käyttäjätunnusta ja salasanaa ei tarvita tiketin validointiin
  private val casClient = CasClientBuilder.build(ScalaCasConfig("", "", casUrl, "", callerId, callerId, "", ""))

  override def validate(ticket: String): Try[(String, Set[String])] = Try {
    val user = casClient.validateServiceTicketWithVirkailijaUserDetails(service, ticket).get(30, TimeUnit.SECONDS)
    (user.getHenkiloOid, user.getRoles.asScala.map(_.replace("ROLE_", "")).toSet)
  }
}

/**
 * Sessiot pidetään muistissa: palvelua ajetaan yhtenä instanssina, ja uudelleenkäynnistyksen jälkeen kutsuja
 * kirjautuu uudelleen.
 */
class SessionStore(lifetime: Duration = Duration.ofHours(8), now: () => Instant = () => Instant.now()) {
  private val sessions = new ConcurrentHashMap[UUID, SynchronizerSession]()

  def create(personOid: String, roles: Set[String]): UUID = {
    removeExpired()
    val id = UUID.randomUUID()
    sessions.put(id, SynchronizerSession(personOid, roles, now().plus(lifetime)))
    id
  }

  def get(id: UUID): Option[SynchronizerSession] =
    Option(sessions.get(id)).filter(_.expires.isAfter(now()))

  private def removeExpired(): Unit = {
    val current = now()
    sessions.entrySet().removeIf(entry => !entry.getValue.expires.isAfter(current))
  }
}

/**
 * CAS-kirjautuminen kuten valinta-tulos-servicen /auth/login: tiketillä luodaan sessio ja asetetaan session-eväste,
 * ilman tikettiä ja sessiota ohjataan CAS-kirjautumiseen.
 */
class LoginServlet(casUrl: String,
                   service: String,
                   ticketValidator: TicketValidator,
                   sessionStore: SessionStore,
                   cookiePath: String) extends HttpServlet {
  private val logger = LoggerFactory.getLogger(classOf[LoginServlet])

  override def doGet(request: HttpServletRequest, response: HttpServletResponse): Unit = {
    val ticket = Option(request.getParameter("ticket")).orElse(Option(request.getHeader("ticket"))).filter(_.nonEmpty)
    val existingSession = Authentication.sessionId(request).flatMap(sessionStore.get)
    (ticket, existingSession) match {
      case (Some(t), _) =>
        ticketValidator.validate(t) match {
          case Success((personOid, roles)) =>
            val cookie = new Cookie(Authentication.sessionCookieName, sessionStore.create(personOid, roles).toString)
            cookie.setPath(cookiePath)
            cookie.setHttpOnly(true)
            cookie.setSecure(true)
            response.addCookie(cookie)
            Authentication.writeResponse(200, s"Kirjautunut: $personOid", response)
          case Failure(e) =>
            logger.warn("CAS-tiketin validointi epäonnistui", e)
            Authentication.writeResponse(401, "Authentication failed", response)
        }
      case (None, Some(session)) =>
        Authentication.writeResponse(200, s"Kirjautunut: ${session.personOid}", response)
      case (None, None) =>
        response.sendRedirect(s"$casUrl/login?service=${URLEncoder.encode(service, StandardCharsets.UTF_8)}")
    }
  }
}

/**
 * Vaatii voimassaolevan session ja rekisterinpitäjän oikeuden kaikilta /auth-rajapinnoilta kirjautumista lukuunottamatta.
 */
class AuthenticationFilter(sessionStore: SessionStore) extends Filter {
  override def doFilter(req: ServletRequest, res: ServletResponse, chain: FilterChain): Unit = {
    val request = req.asInstanceOf[HttpServletRequest]
    val response = res.asInstanceOf[HttpServletResponse]
    if (request.getServletPath == Authentication.loginPath) {
      chain.doFilter(req, res)
    } else {
      Authentication.sessionId(request).flatMap(sessionStore.get) match {
        case None =>
          Authentication.writeResponse(401, "Unauthenticated: No session found", response)
        case Some(session) if !session.roles.contains(Authentication.requiredRole) =>
          Authentication.writeResponse(403, "Forbidden", response)
        case Some(_) =>
          chain.doFilter(req, res)
      }
    }
  }
}
