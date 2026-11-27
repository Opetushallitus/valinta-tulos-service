package fi.vm.sade.valintatulosservice

import java.util
import java.util.Calendar
import java.util.concurrent.{ScheduledThreadPoolExecutor, TimeUnit}

import ch.qos.logback.access.jetty.RequestLogImpl
import jakarta.servlet.DispatcherType
import org.eclipse.jetty.ee10.servlet.{FilterHolder, ServletContextHandler, ServletHolder}
import org.eclipse.jetty.server.{RequestLog, Server}
import org.slf4j.LoggerFactory
import org.eclipse.jetty.server.ServerConnector

object HenkiloviiteSynchronizerApp {
  val logger = LoggerFactory.getLogger(HenkiloviiteSynchronizerApp.getClass)

  def main(args: Array[String]): Unit = {
    val config = Configuration.read()
    val henkiloviiteClient = new HenkiloviiteClient(config.authentication)
    val db = new HenkiloviiteDb(config.db)
    val synchronizer = new HenkiloviiteSynchronizer(henkiloviiteClient, db)
    val server = createServer(
      config.port,
      config.idleTimeoutSeconds,
      synchronizer,
      config.scheduler.intervalHours,
      config.login,
      new CasTicketValidator(config.login.casUrl, config.login.service, HenkiloviiteClient.callerId),
      new SessionStore())

    // Jetty 12:ssa ei ole enää RequestLogHandleria, vaan pyyntöloki asetetaan suoraan palvelimelle.
    server.setRequestLog(requestLog(config))

    val synchronizerScheduler = startScheduledSynchronization(config.scheduler, synchronizer)
    Runtime.getRuntime.addShutdownHook(new Thread(new Runnable {
      override def run(): Unit = {
        server.stop()
        synchronizerScheduler.shutdown()
      }
    }))
    server.start()
    server.join()
  }

  val contextPath = "/valinta-tulos-henkiloviite-synchronizer"

  /**
   * Vain /buildversion.txt on autentikoimaton. Muut rajapinnat ovat /auth-polun alla, ja AuthenticationFilter vaatii
   * niiltä kirjautumisen ja rekisterinpitäjän oikeuden.
   */
  def createServer(port: Int,
                   idleTimeoutSeconds: Long,
                   synchronizer: HenkiloviiteSynchronizer,
                   schedulerIntervalHours: Option[Long],
                   login: LoginConfiguration,
                   ticketValidator: TicketValidator,
                   sessionStore: SessionStore): Server = {
    val server = new Server()
    val http = new ServerConnector(server)
    http.setPort(port)
    http.setIdleTimeout(idleTimeoutSeconds * 1000)
    server.addConnector(http)

    val synchronizerServlet = new ServletHolder(new HenkiloviiteSynchronizerServlet(synchronizer, schedulerIntervalHours))
    val servletContext = new ServletContextHandler()
    servletContext.setContextPath(contextPath)
    servletContext.addServlet(new ServletHolder(new BuildversionServlet()), "/buildversion.txt")
    servletContext.addServlet(new ServletHolder(new LoginServlet(login.casUrl, login.service, ticketValidator, sessionStore, contextPath)), Authentication.loginPath)
    servletContext.addServlet(synchronizerServlet, HenkiloviiteSynchronizerServlet.synchronizePath)
    servletContext.addServlet(synchronizerServlet, HenkiloviiteSynchronizerServlet.statusPath)
    servletContext.addFilter(new FilterHolder(new AuthenticationFilter(sessionStore)), "/auth/*", util.EnumSet.of(DispatcherType.REQUEST))

    server.setHandler(servletContext)
    server
  }

  private def requestLog(config: Configuration): RequestLog = {
    val requestLog = new RequestLogImpl
    requestLog.setFileName(config.accessLogConfigPath)
    requestLog
  }

  private def hoursUntilSchedulerStart(startHour: Long): Long = {
    val hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    if (hourOfDay < startHour) startHour - hourOfDay
    else 24 - hourOfDay + startHour
  }

  private def startScheduledSynchronization(config: SchedulerConfiguration,
                                            synchronizer: HenkiloviiteSynchronizer): ScheduledThreadPoolExecutor = {
    val scheduler = new ScheduledThreadPoolExecutor(1)
    (config.startHour.map(hoursUntilSchedulerStart), config.intervalHours) match {
      case (Some(delay), Some(interval)) =>
        scheduler.scheduleAtFixedRate(synchronizer, delay, interval, TimeUnit.HOURS)
        logger.info(s"Scheduled synchronization started, next synchronization in $delay hours.")
      case (_, _) =>
        logger.warn("Scheduler start hour or run interval not given, scheduled synchronization not started.")
    }
    scheduler
  }
}
