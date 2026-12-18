package fi.vm.sade.valintatulosservice.ovara


import fi.vm.sade.valinta.dokumenttipalvelu.SiirtotiedostoPalvelu
import fi.vm.sade.valintatulosservice.logging.Logging
import fi.vm.sade.valintatulosservice.ovara.config.SiirtotiedostoConfig
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.Oids
import fi.vm.sade.valintatulosservice.{IlmoittautumistilaSerializer, ValinnantilaSerializer, VastaanottoActionSerializer}
import org.json4s.jackson.Serialization.{write, writePretty}
import org.json4s.{DefaultFormats, Formats}

import java.io.ByteArrayInputStream

class SiirtotiedostoPalveluClient(config: SiirtotiedostoConfig) extends Logging {
  val siirtotiedostoPalvelu = new SiirtotiedostoPalvelu(config.aws_region, config.s3_bucket, config.role_arn)
  logger.info(s"Created siirtotiedostoclient with config $config")
  val saveRetryCount = 2

  implicit val formats: Formats = SiirtotiedostoPalveluClient.formats

  def saveSiirtotiedosto[T](contentType: String,
                            content: Seq[T],
                            executionId: String,
                            fileNumber: Int): String = {
    try {
      if (content.nonEmpty) {
        val output = writePretty(Seq(content.head))
        logger.info(s"($executionId) Saving siirtotiedosto... total ${content.length}, first: ${content.head}")
        logger.info(s"($executionId) Saving siirtotiedosto... output: $output")
        siirtotiedostoPalvelu
          .saveSiirtotiedosto(
            "valintarekisteri",
            contentType,
            "",
            executionId,
            fileNumber,
            new ByteArrayInputStream(SiirtotiedostoPalveluClient.toJson(content).getBytes()),
            saveRetryCount).key
      } else {
        logger.info("($executionId) Ei tallennettavaa!")
        ""
      }
    } catch {
      case e: Exception =>
        logger.error(s"($executionId) Siirtotiedoston tallennus s3-ämpäriin epäonnistui...")
        throw e
    }
  }
}

object SiirtotiedostoPalveluClient {
  // Siirtotiedostojen JSON-muoto, jota Ovaran stg-mallit lukevat; ks. SiirtotiedostoJsonSpec.
  val formats: Formats = DefaultFormats ++ Oids.getSerializers() ++
    List(new ValinnantilaSerializer, new VastaanottoActionSerializer, new IlmoittautumistilaSerializer)

  def toJson[T](content: Seq[T]): String = write(content)(formats)
}
