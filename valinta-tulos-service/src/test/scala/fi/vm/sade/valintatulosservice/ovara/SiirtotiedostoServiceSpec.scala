package fi.vm.sade.valintatulosservice.ovara

import fi.vm.sade.valintatulosservice.ovara.config.SiirtotiedostoConfig
import fi.vm.sade.valintatulosservice.valintarekisteri.db.SiirtotiedostoRepository
import fi.vm.sade.valintatulosservice.valintarekisteri.db.impl.{SiirtotiedostoPagingParams, SiirtotiedostoProcess, SiirtotiedostoProcessInfo, SiirtotiedostoValinnantulos}
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.{HakemusOid, HakijaOid, HakukohdeOid, Hyvaksytty, ValintatapajonoOid}
import org.junit.runner.RunWith
import org.specs2.mock.Mockito
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner
import org.specs2.specification.Scope

@RunWith(classOf[JUnitRunner])
class SiirtotiedostoServiceSpec extends Specification with Mockito {

  private val config = SiirtotiedostoConfig("eu-west-1", "bucket", "role",
    ilmoittautumisetSize = 100, vastaanototSize = 100, valintatapajonotSize = 100, jonosijatSize = 100,
    hyvaksytytJulkaistutSize = 100, lukuvuosimaksutSize = 100, hakukohdeGroupSize = 10, yosSize = 100, overlapMinutes = 60)

  private val hakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
  private val windowStart = "2026-12-15 10:00:00.000 +02:00"
  private val windowEnd = "2026-12-15 11:00:00.000 +02:00"
  private val queryStart = "2026-12-15 09:00:00.000 +02:00"

  private def tulos(hakemus: String, deletedAt: Option[String]) = SiirtotiedostoValinnantulos(
    hakukohdeOid, ValintatapajonoOid("jono"), HakemusOid(hakemus), HakijaOid("1.2.246.562.24.00000000001"), Hyvaksytty,
    None, None, None, None, None, None, None, None, None, None, None, "2026-12-15 10:30:00+02",
    deletedAt.getOrElse("2026-12-15 10:30:00+02"), deletedAt)

  private val voimassa = tulos("1.2.246.562.11.00000000000000000001", None)
  private val poistettu = tulos("1.2.246.562.11.00000000000000000002", Some("2026-12-15 10:45:00+02"))

  trait Mocks extends Scope {
    val repository: SiirtotiedostoRepository = mock[SiirtotiedostoRepository]
    val client: SiirtotiedostoPalveluClient = mock[SiirtotiedostoPalveluClient]
    repository.getChangedHakukohdeoidsForValinnantulokset(any[String], any[String]) returns List(hakukohdeOid)
    repository.getSiirtotiedostoValinnantuloksetForHakukohteet(any[Seq[HakukohdeOid]]) returns Seq(voimassa)
    repository.getPoistetutValinnantuloksetForHakukohteet(any[Seq[HakukohdeOid]], any[String], any[String]) returns Seq(poistettu)
    repository.getVastaanototPage(any[SiirtotiedostoPagingParams]) returns Nil
    repository.getIlmoittautumisetPage(any[SiirtotiedostoPagingParams]) returns Nil
    repository.getValintatapajonotPage(any[SiirtotiedostoPagingParams]) returns Nil
    repository.getJonosijatPage(any[SiirtotiedostoPagingParams]) returns Nil
    repository.getHyvaksyttyJulkaistuHakutoivePage(any[SiirtotiedostoPagingParams]) returns Nil
    repository.getLukuvuosimaksuPage(any[SiirtotiedostoPagingParams]) returns Nil
    repository.getYosPage(any[SiirtotiedostoPagingParams]) returns Nil
    val service = new SiirtotiedostoService(repository, client, config)

    def process(start: String = windowStart) = SiirtotiedostoProcess(1, "executionId", start, windowEnd, "run", None,
      SiirtotiedostoProcessInfo(Map.empty), finishedSuccessfully = false, None)

    def sivu(tyyppi: String, start: String = queryStart) =
      SiirtotiedostoPagingParams("executionId", 1, tyyppi, start, windowEnd, 0, 100)
  }

  "muodostaJaTallennaSiirtotiedostot" should {
    "start every query overlapMinutes before the window and record it" in new Mocks {
      val result = service.muodostaJaTallennaSiirtotiedostot(process(), overlapMinutes = 60)

      result.finishedSuccessfully must beTrue
      result.info.queryStart must beSome(queryStart)
      result.info.overlapMinutes must beSome(60)
      result.windowStart must_== windowStart
      there was one(repository).getChangedHakukohdeoidsForValinnantulokset(queryStart, windowEnd)
      there was one(repository).getPoistetutValinnantuloksetForHakukohteet(List(hakukohdeOid), queryStart, windowEnd)
      there was one(repository).getVastaanototPage(sivu("vastaanotto"))
      there was one(repository).getIlmoittautumisetPage(sivu("ilmoittautuminen"))
      there was one(repository).getValintatapajonotPage(sivu("valintatapajono"))
      there was one(repository).getJonosijatPage(sivu("jonosija"))
      there was one(repository).getHyvaksyttyJulkaistuHakutoivePage(sivu("hyvaksyttyjulkaistuhakutoive"))
      there was one(repository).getLukuvuosimaksuPage(sivu("lukuvuosimaksu"))
      there was one(repository).getYosPage(sivu("yhdenopiskeluoikeudensaados"))
    }

    "save deleted valinnantulokset in the same file as the live ones" in new Mocks {
      val result = service.muodostaJaTallennaSiirtotiedostot(process(), overlapMinutes = 60)

      result.info.entityTotals.get("valinnantulos") must beSome(2L)
      there was one(client).saveSiirtotiedosto[SiirtotiedostoValinnantulos]("valinnantulos", Seq(voimassa, poistettu), "executionId", 1)
    }

    "use the window as such without overlap, as the manual endpoint does" in new Mocks {
      val servletinAlku = "2026-12-15T10:00:00"
      val result = service.muodostaJaTallennaSiirtotiedostot(process(servletinAlku))

      result.finishedSuccessfully must beTrue
      result.info.queryStart must beSome(servletinAlku)
      there was one(repository).getChangedHakukohdeoidsForValinnantulokset(servletinAlku, windowEnd)
      there was one(repository).getVastaanototPage(sivu("vastaanotto", servletinAlku))
    }
  }
}
