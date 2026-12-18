package fi.vm.sade.valintatulosservice.ovara.ajastus

import org.slf4j.{Logger, LoggerFactory, MDC}
import fi.vm.sade.valintatulosservice.config.VtsAppConfig
import fi.vm.sade.valintatulosservice.config.VtsAppConfig.{IT, VtsAppConfig}
import fi.vm.sade.valintatulosservice.ovara.config.SiirtotiedostoConfig
import fi.vm.sade.valintatulosservice.valintarekisteri.db.SiirtotiedostoRepository
import fi.vm.sade.valintatulosservice.valintarekisteri.db.impl.ValintarekisteriDb
import fi.vm.sade.valintatulosservice.ovara.{SiirtotiedostoPalveluClient, SiirtotiedostoService}

object SiirtotiedostoApp {
  private val logger: Logger = LoggerFactory.getLogger("fi.vm.sade.valintatulosservice.ovara.ajastus.SiirtotiedostoApp")

  /** Lokituskontekstin (MDC) avain, jonka arvo kirjoitetaan JSON-lokirivin juuritason kenttään. */
  val LogMetricsOperationKey = "logMetricsOperation"

  /**
   * Onnistuneen ajon valmistumisrivin logMetricsOperation-kentän arvo. Cloud-basen ovara-metrics-stack valvoo
   * eräajon valmistumista tämän perusteella.
   */
  val LogMetricsOperation = "OVARASIIRTOTIEDOSTOT"

  def main(args: Array[String]): Unit = {
    logger.info(s"Hello, ovara world!")

    val (appConfig, siirtotiedostoConfig) = loadConfig()

    logger.info(s"Using siirtotiedostoConfig: $siirtotiedostoConfig")
    try {
      val siirtotiedostoClient = new SiirtotiedostoPalveluClient(appConfig.settings.siirtotiedostoConfig)
      val siirtotiedostoRepository: SiirtotiedostoRepository = new ValintarekisteriDb(appConfig.settings.valintaRekisteriDbConfig, appConfig.isInstanceOf[IT])
      val service = new SiirtotiedostoService(siirtotiedostoRepository, siirtotiedostoClient, siirtotiedostoConfig)

      val result = service.muodostaSeuraavaSiirtotiedosto

      logger.info(s"Operation result: $result")
      if (result.finishedSuccessfully) {
        logOperationCompleted(logger)
      }
    } catch {
      case t: Throwable =>
        logger.error(s"Virhe siirtotiedoston muodostamisessa: ${t.getMessage}", t)
        // Kaatunut ajo päättyy koodilla 1, kuten muissa ovara-eräajoissa.
        sys.exit(1)
    }
  }

  /**
   * Lataa eräajon konfiguraation. Jos lataus epäonnistuu, virhe lokitetaan ja prosessi päättyy koodilla 1. Ilman
   * tätä JVM tulostaisi poikkeuksen stderriin tekstimuodossa, eikä cloud-basen virhehälytys tunnistaisi sitä.
   */
  private def loadConfig(): (VtsAppConfig, SiirtotiedostoConfig) =
    try {
      val appConfig: VtsAppConfig = VtsAppConfig.fromString("ovara")
      appConfig.start
      (appConfig, appConfig.settings.siirtotiedostoConfig)
    } catch {
      case t: Throwable =>
        logger.error(s"Virhe ovara-eräajon konfiguraation latauksessa: ${t.getMessage}", t)
        sys.exit(1)
    }

  /**
   * Lokittaa valmistumismerkinnän CloudWatchin lokimetriikkaa varten. Operaation nimi kirjoitetaan viestin lisäksi
   * juuritason kenttään logMetricsOperation, jota metriikkasuodatin käyttää.
   */
  private[ajastus] def logOperationCompleted(log: Logger): Unit = {
    val previous = MDC.get(LogMetricsOperationKey)
    MDC.put(LogMetricsOperationKey, LogMetricsOperation)
    try log.info(s"Operaatio $LogMetricsOperation valmis")
    finally if (previous == null) MDC.remove(LogMetricsOperationKey) else MDC.put(LogMetricsOperationKey, previous)
  }
}
