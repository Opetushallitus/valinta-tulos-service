package fi.vm.sade.valintatulosservice

import java.time.LocalDateTime
import java.time.temporal.ChronoUnit.{HOURS, MINUTES}
import jakarta.servlet.http.{HttpServlet, HttpServletRequest, HttpServletResponse}

import scala.util.{Failure, Success}

/**
 * POST /auth/synchronize käynnistää synkronoinnin, GET /auth/status palauttaa synkronoinnin tilan.
 * Autentikoinnista ja oikeuksista huolehtii AuthenticationFilter.
 */
class HenkiloviiteSynchronizerServlet(henkiloviiteSynchronizer: HenkiloviiteSynchronizer,
                                      schedulerIntervalHours: Option[Long]) extends HttpServlet {

  override def doPost(request: HttpServletRequest, response: HttpServletResponse): Unit = {
    if (request.getServletPath != HenkiloviiteSynchronizerServlet.synchronizePath) {
      writeResponse(405, "Method not allowed", response)
    } else {
      henkiloviiteSynchronizer.startSync() match {
        case Success(()) =>
          writeResponse(200, "Started", response)
        case Failure(e) =>
          writeResponse(400, e.getMessage, response)
      }
    }
  }

  override def doGet(request: HttpServletRequest, response: HttpServletResponse): Unit = {
    if (request.getServletPath != HenkiloviiteSynchronizerServlet.statusPath) {
      writeResponse(405, "Method not allowed", response)
    } else {
      val state = henkiloviiteSynchronizer.getState
      val (code, msg) = state match {
        case Started(at) if at.isBefore(LocalDateTime.now().minus(5, MINUTES)) =>
          (500, "Too much time elapsed since sync started")
        case Stopped(at, _) if at.isBefore(LocalDateTime.now().minus(schedulerIntervalHours.getOrElse(24), HOURS)) =>
          (500, "Too much time elapsed since last sync")
        case Stopped(_, Failure(_)) =>
          (500, "")
        case _ =>
          (200, "")
      }
      writeResponse(code, s"${state.toString} $msg", response)
    }
  }

  private def writeResponse(status:Int, message:String, response: HttpServletResponse ) = {
    response.setStatus(status)
    response.setCharacterEncoding("UTF-8")
    response.setContentType("text/plain")
    response.getOutputStream.println(message)
  }
}

object HenkiloviiteSynchronizerServlet {
  val synchronizePath = "/auth/synchronize"
  val statusPath = "/auth/status"
}
