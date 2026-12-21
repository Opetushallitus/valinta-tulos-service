package fi.vm.sade.valintatulosservice.logging

import com.hubspot.jinjava.Jinjava
import org.apache.commons.io.FileUtils
import org.apache.log4j.spi.RootLogger
import org.apache.log4j.{Hierarchy, Level, MDC, PropertyConfigurator}
import org.json4s._
import org.json4s.jackson.JsonMethods
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner

import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.util.Properties
import scala.jdk.CollectionConverters._

@RunWith(classOf[JUnitRunner])
class Log4jConfigurationSpec extends Specification {

  private val loggerName = "fi.vm.sade.valintatulosservice.vastaanottomeili.MailPoller"
  private val auditLoggerName = "fi.vm.sade.auditlog.Audit"

  // Palvelun käyttöön otettavat konfiguraatiot ja hakemisto, johon ne kirjoittavat lokinsa.
  private val templates = Seq(
    "log4j.properties.template"     -> "${user.home}/tomcat/logs",
    "log4j.properties.template.aws" -> "/root/logs"
  )

  private case class WrittenLogs(app: List[String], audit: List[String])

  /**
   * Renderöi konfiguraation, ohjaa lokitiedostot väliaikaishakemistoon ja ajaa lokituksen erillisessä
   * log4j-hierarkiassa, jotta testi-JVM:n oma lokituskonfiguraatio ei muutu.
   */
  private def logWithDeployedConfiguration(template: String, logDirInTemplate: String)(log: Hierarchy => Unit): WrittenLogs = {
    val logDir: Path = Files.createTempDirectory("valinta-tulos-service-logs")
    val file = Paths.get("src/main/resources/oph-configuration", template)
    val rendered = new Jinjava()
      .render(new String(Files.readAllBytes(file), StandardCharsets.UTF_8), Map[String, Object]("env_loglevel" -> "INFO").asJava)
      .replace(logDirInTemplate, logDir.toString)
    val properties = new Properties()
    properties.load(new StringReader(rendered))
    val hierarchy = new Hierarchy(new RootLogger(Level.DEBUG))
    try {
      new PropertyConfigurator().doConfigure(properties, hierarchy)
      log(hierarchy)
      hierarchy.shutdown()
      WrittenLogs(
        app = Files.readAllLines(logDir.resolve("oph-valintatulosservice.log"), StandardCharsets.UTF_8).asScala.toList,
        audit = Files.readAllLines(logDir.resolve("auditlog_valinta-tulos-service.log"), StandardCharsets.UTF_8).asScala.toList
      )
    } finally {
      hierarchy.shutdown()
      FileUtils.deleteQuietly(logDir.toFile)
    }
  }

  templates.foreach { case (template, logDir) =>
    // Jos layout-luokkaa ei löydy, log4j ei kaadu vaan jättää lokin kirjoittamatta, joten virhe jäisi huomaamatta
    // ilman tätä testiä.
    s"Deployed log4j configuration $template" should {
      "write the application log as JSON lines and leave the audit log as it is" in {
        val logs = logWithDeployedConfiguration(template, logDir) { hierarchy =>
          MDC.put("user", "1.2.246.562.24.1")
          try hierarchy.getLogger(loggerName).error("Jotain meni vikaan", new RuntimeException("kaatui"))
          finally MDC.remove("user")
          hierarchy.getLogger(loggerName).info("Kaikki hyvin")
          hierarchy.getLogger(auditLoggerName).info("""{"operation":"testi"}""")
        }

        logs.app must have size 2
        val error = JsonMethods.parse(logs.app.head)
        (error \ "level") mustEqual JString("ERROR")
        (error \ "logger") mustEqual JString(loggerName)
        (error \ "message") mustEqual JString("Jotain meni vikaan")
        (error \ "user") mustEqual JString("1.2.246.562.24.1")
        (error \ "stack_trace")(0) mustEqual JString("java.lang.RuntimeException: kaatui")

        val info = JsonMethods.parse(logs.app(1))
        (info \ "level") mustEqual JString("INFO")
        (info \ "user") mustEqual JNothing

        logs.audit mustEqual List("""{"operation":"testi"}""")
      }
    }
  }
}
