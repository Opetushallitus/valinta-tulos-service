package fi.vm.sade.valintatulosservice.ensikertalaisuus

import fi.vm.sade.valintatulosservice.VtsSwaggerBase
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.{Ensikertalaisuus, VastaanottoHistoria}
import org.scalatra.swagger.SwaggerSupportSyntax.OperationBuilder
import org.scalatra.swagger._

trait EnsikertalaisuusSwagger extends VtsSwaggerBase { this: SwaggerSupport =>

  registerModel(Model("Ensikertalaisuus", "Ensikertalaisuus", None, None,
    List("personOid" -> ModelProperty(DataType.String, required = true), "paattyi" -> ModelProperty(DataType.DateTime)),
    Some("Ensikertalaisuus"), None
  ))

  val getVastaanottoHistoriaSwagger: OperationBuilder = apiOperation[VastaanottoHistoria]("getVastaanottoHistoria")
    .summary("Hae henkilön kk vastaanotto historia")
    .description("Palauttaa vain korkeakoulupaikkojen vastaanotot.")
    .parameter(pathParam[String]("henkiloOid").description("Henkilön oid").required)
    .tags("ensikertalaisuus")
    .responseMessage(ModelResponseMessage(400, "Kuvaus virheellisestä pyynnöstä"))
    .responseMessage(ModelResponseMessage(500, "Virhe palvelussa"))

  val postEnsikertalaisuusSwagger: OperationBuilder = apiOperation[Seq[Ensikertalaisuus]]("getEnsikertalaisuus")
    .summary("Hae ensikertalaisuus-tiedon vastaanotto-osuus")
    .description("Tarkoitettu Suorituspalvelun käyttöön: tulos on vain ensikertalaisuuden vastaanotto-osuus, ei henkilön koko " +
      "ensikertalaisuus. Rajapinta palauttaa setin ensikertalaisuus-objekteja.")
    .parameter(bodyParam[Seq[String]]("henkiloOids")
      .description("Henkilöiden oidit json-sekvenssinä, enintään 10000 oidia yhdessä pyynnössä").required)
    .parameter(queryParam[String]("koulutuksenAlkamiskausi")
      .description("Koulutuksen alkamiskausi, josta lähtien alkavat koulutukset kyselyssä otetaan huomioon (esim. 2016S").required)
    .tags("ensikertalaisuus")
    .responseMessage(ModelResponseMessage(400, "Kuvaus virheellisestä pyynnöstä"))
    .responseMessage(ModelResponseMessage(500, "Virhe palvelussa"))
}
