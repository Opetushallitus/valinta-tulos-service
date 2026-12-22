package fi.vm.sade.valintatulosservice.ovara

import java.sql.Date
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.time.format.{DateTimeFormatter, DateTimeFormatterBuilder}
import java.time.temporal.ChronoField

class SiirtotiedostoUtil {

  val sdFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS XXX")

  def nowFormatted() = {
    sdFormat.format(new Date(System.currentTimeMillis()))
  }

  // Ikkunan rajat ovat nowFormatted-muotoa (yyyy-MM-dd HH:mm:ss.SSS XXX). Siirtotiedostot-taulun alkurivissä on
  // kuusi desimaalia ja +00:00, joten luetaan 0-9 desimaalia ja aikavyöhyke muodossa +HH:MM tai Z.
  private val windowFormatter: DateTimeFormatter = new DateTimeFormatterBuilder()
    .appendPattern("yyyy-MM-dd HH:mm:ss")
    .optionalStart().appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true).optionalEnd()
    .appendLiteral(' ')
    .appendOffset("+HH:MM", "Z")
    .toFormatter

  private val outputFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS XXX")

  /** Ikkunan raja siirrettynä minuutit aiemmaksi, samassa aikavyöhykkeessä ja nowFormatted-muodossa. */
  def vahennaMinuutteja(aikaleima: String, minuutit: Int): String =
    OffsetDateTime.parse(aikaleima, windowFormatter).minusMinutes(minuutit.toLong).format(outputFormatter)
}

object SiirtotiedostoUtil extends SiirtotiedostoUtil
