package fi.vm.sade.valintatulosservice.ovara.ajastus

import com.hubspot.jinjava.Jinjava
import org.apache.log4j.{LogManager, PropertyConfigurator}
import org.json4s._
import org.json4s.jackson.JsonMethods
import org.junit.runner.RunWith
import org.slf4j.{Logger, LoggerFactory, MDC}
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner

import java.io.{ByteArrayOutputStream, PrintStream, StringReader}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}
import java.util.Properties

@RunWith(classOf[JUnitRunner])
class SiirtotiedostoAppLoggingSpec extends Specification {
  // Testit vaihtavat System.outin ja JVM:n yhteisen log4j-konfiguraation, joten niitä ei saa ajaa rinnakkain.
  sequential

  private val loggerName = "fi.vm.sade.valintatulosservice.ovara.ajastus.SiirtotiedostoApp"

  // Eräajon kontti käynnistetään asetuksella -Dlog4j.configuration=file:///root/oph-configuration/log4j.properties
  // (cloud-base). Tiedosto on kontissa joko sellaisenaan tai templatesta renderöitynä, joten molemmat testataan.
  private val configurationFiles = Seq("log4j.properties", "log4j.properties.template")

  /**
   * Ajaa lokituksen eräajon käyttöön otettavalla konfiguraatiolla ja palauttaa stdoutiin kirjoitetut rivit.
   * Lokitus kulkee samaa reittiä kuin eräajossa: slf4j, log4j ja konfiguraation mukainen appender.
   */
  private def logWithDeployedConfiguration(fileName: String)(log: Logger => Unit): List[String] = {
    val file       = Paths.get("src/main/resources/oph-configuration", fileName)
    val rendered   = new Jinjava().render(new String(Files.readAllBytes(file), StandardCharsets.UTF_8), new java.util.HashMap[String, Object]())
    val properties = new Properties()
    properties.load(new StringReader(rendered))

    val originalOut = System.out
    val captured    = new ByteArrayOutputStream()
    // ConsoleAppender ottaa System.outin talteen käynnistyessään, joten se vaihdetaan ennen konfiguraation latausta.
    System.setOut(new PrintStream(captured, true, "UTF-8"))
    try {
      LogManager.resetConfiguration()
      PropertyConfigurator.configure(properties)
      log(LoggerFactory.getLogger(loggerName))
    } finally {
      LogManager.resetConfiguration()
      System.setOut(originalOut)
    }
    captured.toString("UTF-8").split("\n").toList.filter(_.nonEmpty)
  }

  private def field(json: JValue, name: String): Option[String] = (json \ name) match {
    case JString(value) => Some(value)
    case _              => None
  }

  configurationFiles.foreach { fileName =>
    // Jos layout-luokkaa ei löydy, log4j ei kaadu vaan jättää lokin kirjoittamatta, jolloin cloud-basen
    // metriikkasuodattimet eivät tunnistaisi virheitä eivätkä valmistumista.
    s"Deployed log4j configuration $fileName" should {
      "write errors to stdout as JSON lines" in {
        val lines = logWithDeployedConfiguration(fileName) { log =>
          log.error("Virhe siirtotiedoston muodostamisessa: kaatui", new RuntimeException("kaatui"))
        }

        lines must have size 1
        val json = JsonMethods.parse(lines.head)
        field(json, "level") must beSome("ERROR")
        field(json, "logger") must beSome(loggerName)
        field(json, "message") must beSome("Virhe siirtotiedoston muodostamisessa: kaatui")
        (json \ "stack_trace")(0) mustEqual JString("java.lang.RuntimeException: kaatui")
      }

      "mark only the completion line with logMetricsOperation" in {
        val lines = logWithDeployedConfiguration(fileName) { log =>
          SiirtotiedostoApp.logOperationCompleted(log)
          log.info("Jälkeenpäin")
        }

        lines must have size 2
        val completion = JsonMethods.parse(lines.head)
        field(completion, "level") must beSome("INFO")
        field(completion, "message") must beSome("Operaatio OVARASIIRTOTIEDOSTOT valmis")
        field(completion, "logMetricsOperation") must beSome("OVARASIIRTOTIEDOSTOT")

        // Valmistumismerkintä ei saa jäädä lokituskontekstiin seuraaville riveille.
        field(JsonMethods.parse(lines(1)), "logMetricsOperation") must beNone
        MDC.get(SiirtotiedostoApp.LogMetricsOperationKey) must beNull
      }
    }
  }
}
