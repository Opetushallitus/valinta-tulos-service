package fi.vm.sade.valintatulosservice.logging

import com.fasterxml.jackson.core.JsonFactory
import org.apache.log4j.Layout
import org.apache.log4j.spi.LoggingEvent

import java.io.StringWriter
import java.time.format.DateTimeFormatter
import java.time.{Instant, ZoneOffset}
import scala.annotation.tailrec
import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters._

/**
 * Log4j-layout, joka muotoilee lokitapahtuman yhdeksi JSON-riviksi. Käytössä valinta-tulos-servicen ja
 * ovara-eräajon (ovara-valinta-tulos) sovelluslokeissa, jotka päätyvät CloudWatchiin.
 *
 * Kentät ovat samat kuin muiden palveluiden JSON-lokeissa (mm. suorituspalvelu, kouta-backend): time, level,
 * logger, thread, message, lokituskonteksti (MDC) juuritason kenttinä sekä virheen stack_trace rivitaulukkona.
 * Cloud-basen ovara-metrics-stackin metriikkasuodattimet käyttävät kenttiä level ja logMetricsOperation.
 *
 * Layout otetaan käyttöön log4j.properties-tiedostossa:
 * log4j.appender.NIMI.layout=fi.vm.sade.valintatulosservice.logging.JsonLayout
 */
class JsonLayout extends Layout {
  import JsonLayout._

  override def format(event: LoggingEvent): String = {
    val writer    = new StringWriter()
    val generator = jsonFactory.createGenerator(writer)
    val thrown    = Option(event.getThrowableInformation).flatMap(information => Option(information.getThrowable))
    val message   = Option(event.getRenderedMessage).getOrElse("")

    generator.writeStartObject()
    generator.writeStringField("time", timeFormatter.format(Instant.ofEpochMilli(event.getTimeStamp)))
    generator.writeStringField("level", String.valueOf(event.getLevel))
    generator.writeStringField("logger", event.getLoggerName)
    generator.writeStringField("thread", event.getThreadName)
    generator.writeStringField("message", if (message.trim.isEmpty) thrown.map(_.toString).getOrElse(message) else message)
    // Konteksti ei saa korvata peruskenttiä. Tyhjät arvot jätetään pois.
    event.getProperties.asScala.foreach { case (key, value) =>
      if (key != null && value != null && !reservedFields.contains(key.toString)) {
        generator.writeStringField(key.toString, value.toString)
      }
    }
    thrown.foreach { t =>
      generator.writeArrayFieldStart("stack_trace")
      stackTraceLines(t).foreach(generator.writeString)
      generator.writeEndArray()
    }
    generator.writeEndObject()
    generator.close()
    writer.append('\n').toString
  }

  /** Layout kirjoittaa poikkeuksen itse stack_trace-kenttään, joten appender ei saa tulostaa sitä erikseen. */
  override def ignoresThrowable(): Boolean = false

  override def activateOptions(): Unit = ()
}

object JsonLayout {

  /**
   * Stack tracen enimmäispituus merkkeinä. Fargate pilkkoo stdoutiin kirjoitetun yli 16 kilotavun lokirivin
   * (ovara-eräajo) useaksi CloudWatch-tapahtumaksi, jolloin rivi ei ole enää JSONia eikä metriikkasuodatin
   * tunnista virhettä.
   */
  val MaxStackTraceLength = 12000

  val TruncatedMarker = "... (stack trace katkaistu)"

  private val reservedFields = Set("time", "level", "logger", "thread", "message", "stack_trace")

  private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

  private val jsonFactory = new JsonFactory()

  /**
   * Stack trace riveinä samassa muodossa kuin muiden palveluiden JSON-lokeissa: juurisyy ensin ja sitä
   * ympäröivät poikkeukset Wrapped by -riveinä, rivit ilman sisennystä. Juurisyy ensin, jotta se säilyy, kun
   * pitkä stack trace katkaistaan enimmäispituuteen.
   */
  def stackTraceLines(thrown: Throwable): Seq[String] = {
    val rootCauseFirst = causeChain(thrown)
    // Kunkin poikkeuksen pari on sitä ympäröivä poikkeus; uloimmalla sellaista ei ole.
    val enclosing = rootCauseFirst.drop(1).map(Option(_)) :+ None
    val lines = rootCauseFirst.zip(enclosing).zipWithIndex.flatMap { case ((throwable, enclosedBy), index) =>
      throwableLines(throwable, enclosedBy, rootCause = index == 0)
    }
    truncate(lines)
  }

  /** Poikkeus ja sen syyt juurisyystä uloimpaan. Katkaisee kehän, jos syyketju viittaa itseensä. */
  private def causeChain(thrown: Throwable): List[Throwable] = {
    @tailrec
    def collect(chain: List[Throwable], current: Throwable): List[Throwable] =
      if (current == null || chain.exists(_ eq current)) chain
      else collect(current :: chain, current.getCause)
    collect(Nil, thrown)
  }

  /** Yhden poikkeuksen rivit: otsikko, omat kehykset ja maininta ympäröivän poikkeuksen kanssa yhteisistä. */
  private def throwableLines(throwable: Throwable, enclosedBy: Option[Throwable], rootCause: Boolean): Seq[String] = {
    val trace   = throwable.getStackTrace
    val common  = enclosedBy.map(e => commonFrameCount(trace, e.getStackTrace)).getOrElse(0)
    val header  = (if (rootCause) "" else "Wrapped by: ") + throwable
    val frames  = trace.take(trace.length - common).map(frame => s"at $frame")
    val omitted = if (common > 0) Seq(s"... $common common frames omitted") else Seq.empty
    header +: (frames.toSeq ++ omitted)
  }

  /** Montako kutsupinon viimeistä kehystä on samoja kuin ympäröivän poikkeuksen kutsupinossa. */
  private def commonFrameCount(trace: Array[StackTraceElement], enclosingTrace: Array[StackTraceElement]): Int =
    trace.reverseIterator.zip(enclosingTrace.reverseIterator).takeWhile { case (a, b) => a == b }.size

  /**
   * Rivit alusta niin pitkälle kuin enimmäispituuteen mahtuu. Jos rivejä jää pois, loppuun lisätään katkaisusta
   * kertova rivi.
   */
  private def truncate(lines: Seq[String]): Seq[String] = {
    val kept      = ArrayBuffer[String]()
    val remaining = lines.iterator
    var length    = 0
    var truncated = false
    while (!truncated && remaining.hasNext) {
      val line = remaining.next()
      val room = MaxStackTraceLength - length
      if (line.length > room) {
        if (room > 0) kept += line.substring(0, room)
        kept += TruncatedMarker
        truncated = true
      } else {
        kept += line
        length += line.length + 1
      }
    }
    kept.toSeq
  }
}
