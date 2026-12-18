package fi.vm.sade.valintatulosservice.logging

import org.apache.log4j.spi.{LoggingEvent, ThrowableInformation}
import org.apache.log4j.{Level, Logger}
import org.json4s._
import org.json4s.jackson.JsonMethods
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner

import java.nio.charset.StandardCharsets
import java.time.Instant
import scala.jdk.CollectionConverters._

@RunWith(classOf[JUnitRunner])
class JsonLayoutSpec extends Specification {

  private val layout     = new JsonLayout()
  private val loggerName = "fi.vm.sade.valintatulosservice.ovara.SiirtotiedostoService"

  private def event(level: Level,
                    message: String,
                    thrown: Throwable = null,
                    context: Map[String, String] = Map.empty): LoggingEvent =
    new LoggingEvent(
      classOf[Logger].getName,
      Logger.getLogger(loggerName),
      Instant.parse("2026-12-16T10:15:30.123Z").toEpochMilli,
      level,
      message,
      "main",
      Option(thrown).map(new ThrowableInformation(_)).orNull,
      null,
      null,
      context.asJava
    )

  /** Jäsentää yhden lokirivin. Kaatuu, jos rivi ei ole yksi JSON-olio yhdellä rivillä. */
  private def parse(line: String): JObject = {
    line must endWith("\n")
    line.stripSuffix("\n") must not(contain("\n"))
    JsonMethods.parse(line).asInstanceOf[JObject]
  }

  private def field(json: JObject, name: String): String = (json \ name) match {
    case JString(value) => value
    case other          => throw new AssertionError(s"Kenttä $name ei ole merkkijono: $other")
  }

  private def stackTrace(json: JObject): List[String] = (json \ "stack_trace") match {
    case JArray(lines) => lines.collect { case JString(line) => line }
    case other         => throw new AssertionError(s"Kenttä stack_trace ei ole taulukko: $other")
  }

  /**
   * Luo poikkeuksen annetun syvyisen kutsupinon pohjalla. Rekursio ei saa olla häntärekursio, jotta kääntäjä ei
   * muuta sitä silmukaksi ja kutsupino jää matalaksi.
   */
  private def syva(syvyys: Int)(f: => Throwable): Throwable =
    if (syvyys == 0) f
    else {
      val thrown = syva(syvyys - 1)(f)
      thrown
    }

  "JsonLayout" should {
    "write an event as one JSON line with the common fields" in {
      val json = parse(layout.format(event(Level.INFO, "Tallennetaan \"siirtotiedosto\"\ntoisella rivillä")))

      json.obj mustEqual List(
        "time"    -> JString("2026-12-16T10:15:30.123Z"),
        "level"   -> JString("INFO"),
        "logger"  -> JString(loggerName),
        "thread"  -> JString("main"),
        "message" -> JString("Tallennetaan \"siirtotiedosto\"\ntoisella rivillä")
      )
    }

    "write the logging context as root level fields without overriding the common fields" in {
      val context = Map(
        "user"                -> "1.2.246.562.24.1",
        "logMetricsOperation" -> "OVARASIIRTOTIEDOSTOT",
        "level"               -> "DEBUG",
        "thread"              -> "toinen"
      )
      val json = parse(layout.format(event(Level.INFO, "Operaatio valmis", context = context)))

      field(json, "level") mustEqual "INFO"
      field(json, "thread") mustEqual "main"
      field(json, "user") mustEqual "1.2.246.562.24.1"
      field(json, "logMetricsOperation") mustEqual "OVARASIIRTOTIEDOSTOT"
    }

    "write the stack trace of an error root cause first" in {
      val rootCause = new IllegalStateException("tietokanta ei vastaa")
      val thrown    = new RuntimeException("tallennus epäonnistui", rootCause)
      val json      = parse(layout.format(event(Level.ERROR, "Jotain meni vikaan", thrown)))
      val lines     = stackTrace(json)

      field(json, "level") mustEqual "ERROR"
      field(json, "message") mustEqual "Jotain meni vikaan"
      lines.head mustEqual "java.lang.IllegalStateException: tietokanta ei vastaa"
      lines must contain("Wrapped by: java.lang.RuntimeException: tallennus epäonnistui")
      lines.exists(_.startsWith("at ")) must beTrue
      lines.exists(line => line.nonEmpty && line.head.isWhitespace) must beFalse
    }

    "leave the stack trace to the layout so that the appender does not print it as text" in {
      layout.ignoresThrowable() must beFalse
    }

    "use the exception as the message when the message is empty" in {
      val json = parse(layout.format(event(Level.ERROR, "", new RuntimeException("kaatui"))))

      field(json, "message") mustEqual "java.lang.RuntimeException: kaatui"
    }

    "truncate a long stack trace so that the line fits in one CloudWatch event and keep the root cause" in {
      val rootCause = syva(300)(new IllegalStateException("juurisyy"))
      val thrown = (1 to 40).foldLeft[Throwable](rootCause) { (cause, i) =>
        syva(i)(new RuntimeException(s"kerros $i", cause))
      }
      val line  = layout.format(event(Level.ERROR, "Jotain meni vikaan", thrown))
      val lines = stackTrace(parse(line))

      line.getBytes(StandardCharsets.UTF_8).length must be_<(16 * 1024)
      lines.head mustEqual "java.lang.IllegalStateException: juurisyy"
      lines.last mustEqual JsonLayout.TruncatedMarker
      lines.init.map(_.length + 1).sum must be_<=(JsonLayout.MaxStackTraceLength + 1)
    }

    "not loop forever when the cause chain is circular" in {
      val first  = new RuntimeException("ensimmäinen")
      val second = new RuntimeException("toinen", first)
      first.initCause(second)

      val lines = JsonLayout.stackTraceLines(second)

      lines.head mustEqual "java.lang.RuntimeException: ensimmäinen"
      lines.count(_.contains("RuntimeException")) mustEqual 2
    }
  }
}
