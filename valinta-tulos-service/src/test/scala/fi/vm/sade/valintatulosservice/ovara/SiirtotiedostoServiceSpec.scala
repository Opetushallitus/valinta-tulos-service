package fi.vm.sade.valintatulosservice.ovara

import fi.vm.sade.valintatulosservice.ovara.config.SiirtotiedostoConfig
import fi.vm.sade.valintatulosservice.valintarekisteri.db.SiirtotiedostoRepository
import fi.vm.sade.valintatulosservice.valintarekisteri.db.impl.{SiirtotiedostoPagingParams, SiirtotiedostoProcess, SiirtotiedostoProcessInfo, SiirtotiedostoValinnantulos, SiirtotiedostoVastaanotto}
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.{HakemusOid, HakijaOid, HakukohdeOid, Hyvaksytty, ValintatapajonoOid, VastaanotaSitovasti}
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.{eq => eqTo}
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

  private def vastaanotto(id: Int) = SiirtotiedostoVastaanotto("1.2.246.562.24.00000000001", hakukohdeOid, "ilmoittaja",
    "2026-12-15 10:30:00+02", VastaanotaSitovasti, id, "selite", None, None, None)

  // Edellinen onnistunut ajo päättyi tämän testin ikkunan alkuun.
  private val edellinen = SiirtotiedostoProcess(1, "edellinen", "2026-12-15 09:00:00.000 +02:00", windowStart, "run",
    Some("run"), SiirtotiedostoProcessInfo(Map.empty), finishedSuccessfully = true, None)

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
    val service = palvelu(config)

    def palvelu(c: SiirtotiedostoConfig) = new SiirtotiedostoService(repository, client, c)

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

    "save each page as its own numbered file until a page comes back empty" in new Mocks {
      repository.getVastaanototPage(sivu("vastaanotto")) returns List(vastaanotto(1), vastaanotto(2))
      repository.getVastaanototPage(sivu("vastaanotto").copy(fileNumber = 2, offset = 2)) returns List(vastaanotto(3))

      val result = service.muodostaJaTallennaSiirtotiedostot(process(), overlapMinutes = 60)

      result.info.entityTotals.get("vastaanotto") must beSome(3L)
      there was one(client).saveSiirtotiedosto[SiirtotiedostoVastaanotto]("vastaanotto", List(vastaanotto(1), vastaanotto(2)), "executionId", 1)
      there was one(client).saveSiirtotiedosto[SiirtotiedostoVastaanotto]("vastaanotto", List(vastaanotto(3)), "executionId", 2)
      there was one(repository).getVastaanototPage(sivu("vastaanotto").copy(fileNumber = 3, offset = 3))
    }

    "save each hakukohde group's valinnantulokset as its own numbered file" in new Mocks {
      val toinenHakukohde = HakukohdeOid("1.2.246.562.20.00000000002")
      val toinen = voimassa.copy(hakukohdeOid = toinenHakukohde)
      repository.getChangedHakukohdeoidsForValinnantulokset(any[String], any[String]) returns List(hakukohdeOid, toinenHakukohde)
      repository.getSiirtotiedostoValinnantuloksetForHakukohteet(List(toinenHakukohde)) returns Seq(toinen)
      repository.getPoistetutValinnantuloksetForHakukohteet(List(toinenHakukohde), queryStart, windowEnd) returns Nil

      val result = palvelu(config.copy(hakukohdeGroupSize = 1)).muodostaJaTallennaSiirtotiedostot(process(), overlapMinutes = 60)

      result.info.entityTotals.get("valinnantulos") must beSome(3L)
      there was one(client).saveSiirtotiedosto[SiirtotiedostoValinnantulos]("valinnantulos", Seq(voimassa, poistettu), "executionId", 1)
      there was one(client).saveSiirtotiedosto[SiirtotiedostoValinnantulos]("valinnantulos", Seq(toinen), "executionId", 2)
    }

    "fail the run, keeping the error, and skip the remaining types when a query fails" in new Mocks {
      repository.getIlmoittautumisetPage(any[SiirtotiedostoPagingParams]) throws new RuntimeException("Kanta ei vastaa")

      val result = service.muodostaJaTallennaSiirtotiedostot(process(), overlapMinutes = 60)

      result.finishedSuccessfully must beFalse
      result.errorMessage must beSome("Kanta ei vastaa")
      there was no(repository).getValintatapajonotPage(any[SiirtotiedostoPagingParams])
    }

    "fail the run when saving a file fails" in new Mocks {
      client.saveSiirtotiedosto(any[String], any[Seq[SiirtotiedostoValinnantulos]], any[String], anyInt) throws new RuntimeException("S3 ei vastaa")

      val result = service.muodostaJaTallennaSiirtotiedostot(process(), overlapMinutes = 60)

      result.finishedSuccessfully must beFalse
      result.errorMessage must beSome("S3 ei vastaa")
      there was no(repository).getVastaanototPage(any[SiirtotiedostoPagingParams])
    }
  }

  "muodostaSeuraavaSiirtotiedosto" should {
    "start the new window at the previous successful run's end, and persist the result" in new Mocks {
      repository.getLatestSuccessfulProcessInfo returns Some(edellinen)
      repository.createNewProcess(any[String], any[String], any[String]) returns Some(process())

      val result = service.muodostaSeuraavaSiirtotiedosto

      there was one(repository).createNewProcess(any[String], eqTo(windowStart), any[String])
      result.finishedSuccessfully must beTrue
      result.info.queryStart must beSome(queryStart)
      result.info.overlapMinutes must beSome(config.overlapMinutes)
      there was one(repository).persistFinishedProcess(result)
    }

    "stop without creating a run when there is no previous successful run" in new Mocks {
      repository.getLatestSuccessfulProcessInfo returns None

      service.muodostaSeuraavaSiirtotiedosto must throwA[RuntimeException]
      there was no(repository).createNewProcess(any[String], any[String], any[String])
    }

    "persist a failed run as failed, so that the next run reads the same window again" in new Mocks {
      repository.getLatestSuccessfulProcessInfo returns Some(edellinen)
      repository.createNewProcess(any[String], any[String], any[String]) returns Some(process())
      repository.getVastaanototPage(any[SiirtotiedostoPagingParams]) throws new RuntimeException("Kanta ei vastaa")

      val result = service.muodostaSeuraavaSiirtotiedosto

      result.finishedSuccessfully must beFalse
      result.errorMessage must beSome("Kanta ei vastaa")
      there was one(repository).persistFinishedProcess(result)
    }
  }
}
