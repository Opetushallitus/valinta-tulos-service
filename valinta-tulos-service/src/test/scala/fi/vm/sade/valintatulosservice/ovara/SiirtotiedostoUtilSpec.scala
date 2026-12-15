package fi.vm.sade.valintatulosservice.ovara

import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner

@RunWith(classOf[JUnitRunner])
class SiirtotiedostoUtilSpec extends Specification {
  "vahennaMinuutteja" should {
    "move a nowFormatted window bound earlier, keeping its offset and format" in {
      SiirtotiedostoUtil.vahennaMinuutteja("2026-12-15 10:11:12.345 +02:00", 60) must_== "2026-12-15 09:11:12.345 +02:00"
    }

    "read the six-decimal +00:00 bound of the siirtotiedostot baseline row" in {
      SiirtotiedostoUtil.vahennaMinuutteja("2024-08-01 00:00:00.000000 +00:00", 60) must_== "2024-07-31 23:00:00.000 Z"
    }

    "read a Z offset, as SimpleDateFormat writes for UTC" in {
      SiirtotiedostoUtil.vahennaMinuutteja("2026-12-15 10:00:00.000 Z", 90) must_== "2026-12-15 08:30:00.000 Z"
    }

    "read what nowFormatted writes" in {
      val nyt = SiirtotiedostoUtil.nowFormatted()
      SiirtotiedostoUtil.vahennaMinuutteja(nyt, 0) must_== nyt
    }
  }
}
