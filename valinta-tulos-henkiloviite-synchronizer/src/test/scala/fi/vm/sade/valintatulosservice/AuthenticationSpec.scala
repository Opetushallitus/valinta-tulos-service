package fi.vm.sade.valintatulosservice

import java.net.URI
import java.net.http.HttpResponse.BodyHandlers
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.time.{Duration, Instant}

import org.eclipse.jetty.server.{Server, ServerConnector}
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner
import org.specs2.specification.AfterAll

import scala.util.{Failure, Success, Try}

@RunWith(classOf[JUnitRunner])
class AuthenticationSpec extends Specification with AfterAll {
  sequential

  private val casUrl = "https://cas.example/cas"
  private val service = "https://virkailija.example/valinta-tulos-henkiloviite-synchronizer/auth/login"

  private val ticketValidator = new TicketValidator {
    override def validate(ticket: String): Try[(String, Set[String])] = ticket match {
      case "rekisterinpitaja" => Success(("1.2.246.562.24.1", Set(Authentication.requiredRole, "APP_SIJOITTELU_READ")))
      case "virkailija" => Success(("1.2.246.562.24.2", Set("APP_VALINTATULOSSERVICE_CRUD", "APP_VALINTATULOSSERVICE_CRUD_1.2.246.562.10.123")))
      case _ => Failure(new RuntimeException("invalid ticket"))
    }
  }

  private var syncsStarted = 0
  private val synchronizer = new HenkiloviiteSynchronizer(null, null) {
    override def startSync(): Try[Unit] = {
      syncsStarted += 1
      Success(())
    }
    override def getState: State = NotStarted
  }

  private var now = Instant.parse("2026-01-01T00:00:00Z")
  private val sessionStore = new SessionStore(Duration.ofHours(8), () => now)

  private val server: Server = HenkiloviiteSynchronizerApp.createServer(
    0, 30, synchronizer, Some(24), LoginConfiguration(casUrl, service), ticketValidator, sessionStore)
  server.start()
  private val baseUrl = s"http://localhost:${server.getConnectors.head.asInstanceOf[ServerConnector].getLocalPort}${HenkiloviiteSynchronizerApp.contextPath}"
  private val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()

  override def afterAll(): Unit = server.stop()

  private def request(method: String, path: String, session: Option[String] = None): HttpResponse[String] = {
    val builder = HttpRequest.newBuilder(URI.create(baseUrl + path)).method(method, HttpRequest.BodyPublishers.noBody())
    session.foreach(s => builder.header("Cookie", s"session=$s"))
    client.send(builder.build(), BodyHandlers.ofString())
  }

  private def login(ticket: String): String = {
    val response = request("GET", s"/auth/login?ticket=$ticket")
    response.statusCode() must_== 200
    val cookie = response.headers().firstValue("Set-Cookie").get()
    cookie must contain("HttpOnly")
    cookie must contain("Secure")
    cookie must contain(s"Path=${HenkiloviiteSynchronizerApp.contextPath}")
    cookie.split(";").head.stripPrefix("session=")
  }

  "Unauthenticated endpoints" should {
    "serve /buildversion.txt without a session" in {
      request("GET", "/buildversion.txt").statusCode() must_== 200
    }

    "no longer serve the old synchronization and status endpoints" in {
      // Jettyn oletusservlet vastaa POST-pyyntöön 405
      request("POST", "/").statusCode() must beOneOf(404, 405)
      request("GET", "/").statusCode() must_== 404
      request("GET", "/html/index.html").statusCode() must_== 404
      syncsStarted must_== 0
    }
  }

  "GET /auth/login" should {
    "redirect to CAS login without a ticket or a session" in {
      val response = request("GET", "/auth/login")
      response.statusCode() must_== 302
      response.headers().firstValue("Location").get() must_==
        "https://cas.example/cas/login?service=https%3A%2F%2Fvirkailija.example%2Fvalinta-tulos-henkiloviite-synchronizer%2Fauth%2Flogin"
    }

    "return 401 for an invalid ticket" in {
      val response = request("GET", "/auth/login?ticket=vaara")
      response.statusCode() must_== 401
      response.headers().firstValue("Set-Cookie").isPresent must beFalse
    }

    "return 200 with an existing session and no ticket" in {
      val session = login("rekisterinpitaja")
      request("GET", "/auth/login", Some(session)).statusCode() must_== 200
    }
  }

  "Authenticated endpoints" should {
    "return 401 without a session" in {
      request("POST", "/auth/synchronize").statusCode() must_== 401
      request("GET", "/auth/status").statusCode() must_== 401
      syncsStarted must_== 0
    }

    "return 401 for an unknown or malformed session" in {
      request("GET", "/auth/status", Some("3f2504e0-4f89-11d3-9a0c-0305e82c3301")).statusCode() must_== 401
      request("GET", "/auth/status", Some("ei-uuid")).statusCode() must_== 401
    }

    "return 403 without VALINTATULOSSERVICE_CRUD at the root organisation" in {
      val session = login("virkailija")
      request("POST", "/auth/synchronize", Some(session)).statusCode() must_== 403
      request("GET", "/auth/status", Some(session)).statusCode() must_== 403
      syncsStarted must_== 0
    }

    "start the synchronization and return the status for rekisterinpitäjä" in {
      val session = login("rekisterinpitaja")
      val status = request("GET", "/auth/status", Some(session))
      status.statusCode() must_== 200
      status.body() must contain("NotStarted")
      val started = request("POST", "/auth/synchronize", Some(session))
      started.statusCode() must_== 200
      started.body() must contain("Started")
      syncsStarted must_== 1
    }

    "only accept the right method for each path" in {
      val session = login("rekisterinpitaja")
      request("GET", "/auth/synchronize", Some(session)).statusCode() must_== 405
      request("POST", "/auth/status", Some(session)).statusCode() must_== 405
      syncsStarted must_== 1
    }

    "return 401 once the session has expired" in {
      val session = login("rekisterinpitaja")
      request("GET", "/auth/status", Some(session)).statusCode() must_== 200
      now = now.plus(Duration.ofHours(9))
      request("GET", "/auth/status", Some(session)).statusCode() must_== 401
    }
  }
}
