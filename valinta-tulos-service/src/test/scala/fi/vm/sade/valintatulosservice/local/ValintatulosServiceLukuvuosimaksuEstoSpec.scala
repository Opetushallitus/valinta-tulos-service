package fi.vm.sade.valintatulosservice.local

import fi.vm.sade.valintatulosservice.{IlmoittautumisService, TimeUtil, ValintatulosService}
import fi.vm.sade.valintatulosservice.config.VtsAppConfig
import fi.vm.sade.valintatulosservice.domain._
import fi.vm.sade.valintatulosservice.hakemus.HakemusRepository
import fi.vm.sade.valintatulosservice.koodisto.StubbedKoodistoService
import fi.vm.sade.valintatulosservice.lukuvuosimaksut.LukuvuosimaksunIlmoittautumisenEsto
import fi.vm.sade.valintatulosservice.ohjausparametrit.{Ohjausparametrit, OhjausparametritService}
import fi.vm.sade.valintatulosservice.sijoittelu.{SijoittelutulosService, ValintarekisteriValintatulosDao}
import fi.vm.sade.valintatulosservice.tarjonta.{Haku, HakuService, YhdenPaikanSaanto}
import fi.vm.sade.valintatulosservice.valintarekisteri.db.{HakijaVastaanottoRepository, LukuvuosimaksuRepository, ValinnantulosRepository, VirkailijaVastaanottoRepository}
import fi.vm.sade.valintatulosservice.valintarekisteri.domain._
import fi.vm.sade.valintatulosservice.valintarekisteri.hakukohde.HakukohdeRecordService
import org.junit.runner.RunWith
import org.specs2.matcher.MustThrownExpectations
import org.specs2.mock.Mockito
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner
import org.specs2.specification.Scope

import java.time.ZonedDateTime
import java.util.Date

@RunWith(classOf[JUnitRunner])
class ValintatulosServiceLukuvuosimaksuEstoSpec extends Specification {

  "Lukuvuosimaksun ilmoittautumisen esto" should {
    "estää ilmoittautumisen, kun maksuvelvollisen lukuvuosimaksua ei ole kirjattu" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns None

      val tila = ilmoittautumistila(maksuvelvollisuus = "REQUIRED")

      tila.ilmoittauduttavissa must beFalse
      tila.ilmoittautumisenEstonSyy must beSome(LukuvuosimaksunIlmoittautumisenEsto.Syy)
    }

    "estää ilmoittautumisen, kun lukuvuosimaksu on maksamatta" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns Some(maksu(Maksuntila.maksamatta))

      val tila = ilmoittautumistila(maksuvelvollisuus = "REQUIRED")

      tila.ilmoittauduttavissa must beFalse
      tila.ilmoittautumisenEstonSyy must beSome(LukuvuosimaksunIlmoittautumisenEsto.Syy)
    }

    "sallii ilmoittautumisen, kun lukuvuosimaksu on maksettu" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns Some(maksu(Maksuntila.maksettu))

      val tila = ilmoittautumistila(maksuvelvollisuus = "REQUIRED")

      tila.ilmoittauduttavissa must beTrue
      tila.ilmoittautumisenEstonSyy must beNone
    }

    "sallii ilmoittautumisen, kun hakija on vapautettu lukuvuosimaksusta" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns Some(maksu(Maksuntila.vapautettu))

      ilmoittautumistila(maksuvelvollisuus = "REQUIRED").ilmoittauduttavissa must beTrue
    }

    "sallii ilmoittautumisen, kun maksu on kirjattu sijoittelun tuloksen eri henkilö-oidille" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns None
      lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(toinenHakijaOid, hakukohdeOid) returns Some(maksu(Maksuntila.maksettu))

      ilmoittautumistila(maksuvelvollisuus = "REQUIRED", sijoittelunHakijaOid = toinenHakijaOid).ilmoittauduttavissa must beTrue
    }

    "sallii ilmoittautumisen eikä hae maksua, kun maksuvelvollisuutta ei ole tarkastettu" in new Mocks {
      val tila = ilmoittautumistila(maksuvelvollisuus = "NOT_CHECKED")

      tila.ilmoittauduttavissa must beTrue
      tila.ilmoittautumisenEstonSyy must beNone
      there were noCallsTo(lukuvuosimaksuRepository)
    }

    "sallii ilmoittautumisen, kun hakija ei ole maksuvelvollinen" in new Mocks {
      ilmoittautumistila(maksuvelvollisuus = "NOT_REQUIRED").ilmoittauduttavissa must beTrue
      there were noCallsTo(lukuvuosimaksuRepository)
    }

    "sallii ilmoittautumisen, kun hakukohde ei johda tutkintoon" in new Mocks {
      ilmoittautumistila(maksuvelvollisuus = "REQUIRED", kkTutkintoonJohtava = false).ilmoittauduttavissa must beTrue
      there were noCallsTo(lukuvuosimaksuRepository)
    }

    "sallii ilmoittautumisen, kun haku ei ole korkeakouluhaku" in new Mocks {
      ilmoittautumistila(maksuvelvollisuus = "REQUIRED", korkeakoulu = false).ilmoittauduttavissa must beTrue
      there were noCallsTo(lukuvuosimaksuRepository)
    }

    "ei hae maksua, kun hakutoive ei muutenkaan ole ilmoittauduttavissa" in new Mocks {
      ilmoittautumistila(maksuvelvollisuus = "REQUIRED", vastaanottotila = Vastaanottotila.kesken).ilmoittauduttavissa must beFalse
      there were noCallsTo(lukuvuosimaksuRepository)
    }

    "säilyttää ehdollisen hyväksynnän tiedot eston rinnalla" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns None

      val hakutoive = hakutoiveenTulos(maksuvelvollisuus = "REQUIRED", ehdollinen = true)

      hakutoive.ehdollisestiHyvaksyttavissa must beTrue
      hakutoive.ilmoittautumistila.ilmoittauduttavissa must beFalse
      hakutoive.ilmoittautumistila.ilmoittautumisenEstonSyy must beSome(LukuvuosimaksunIlmoittautumisenEsto.Syy)
    }

    "hakee usean hakemuksen maksut yhdellä kyselyllä" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksus(Set(hakukohdeOid)) returns List(maksu(Maksuntila.maksettu))
      val tilat = service.lukuvuosimaksujenTilatHakukohteittain(Set(hakukohdeOid))

      val tulokset = tuloksetHakemuksille(
        List(hakemus("REQUIRED", hakemusOid, hakijaOid), hakemus("REQUIRED", toinenHakemusOid, toinenHakijaOid)),
        tilat
      )

      tulokset.map(_.hakutoiveet.head.ilmoittautumistila.ilmoittauduttavissa) must_== List(true, false)
      there was one(lukuvuosimaksuRepository).getLukuvuosimaksus(Set(hakukohdeOid))
      there were noMoreCallsTo(lukuvuosimaksuRepository)
    }

    "löytää usean hakemuksen haussa maksun hakemuksen henkilö-oidilla, kun sijoittelun oid on eri" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksus(Set(hakukohdeOid)) returns List(maksu(Maksuntila.maksettu))

      val tulos = tuloksetHakemuksille(
        List(hakemus("REQUIRED", hakemusOid, hakijaOid)),
        service.lukuvuosimaksujenTilatHakukohteittain(Set(hakukohdeOid)),
        sijoittelunHakijaOid = Some(toinenHakijaOid)
      ).head

      tulos.hakutoiveet.head.ilmoittautumistila.ilmoittauduttavissa must beTrue
    }

    "ei toista epäonnistunutta usean hakemuksen maksukyselyä" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksus(Set(hakukohdeOid)) throws new RuntimeException("test")
      val tilat = service.lukuvuosimaksujenTilatHakukohteittain(Set(hakukohdeOid))

      tilat(Set(hakijaOid.toString), hakukohdeOid) must throwA[RuntimeException]
      tilat(Set(toinenHakijaOid.toString), hakukohdeOid) must throwA[RuntimeException]
      there was one(lukuvuosimaksuRepository).getLukuvuosimaksus(Set(hakukohdeOid))
    }

    "ei tee eston tarkistusta, kun eston tietoja ei anneta" in new Mocks {
      val tulos = service.fetchTulokset(
        haku(korkeakoulu = true),
        () => Iterator(hakemus("REQUIRED", hakemusOid, hakijaOid)),
        _ => Seq(sijoittelunTulos(hakemusOid, hakijaOid, Vastaanottotila.vastaanottanut, ehdollinen = false)),
        checkJulkaisuAikaParametri = false,
        vastaanottoKaudella = _ => None,
        ilmoittautumisenAikaleimat = Map.empty,
        lukuvuosimaksunEsto = None
      ).toList.head

      tulos.hakutoiveet.head.ilmoittautumistila.ilmoittauduttavissa must beTrue
      tulos.hakutoiveet.head.ilmoittautumistila.ilmoittautumisenEstonSyy must beNone
      there were noCallsTo(lukuvuosimaksuRepository)
    }

    "ei tee eston tarkistusta vastaanoton tallennuksessa käytettävässä tuloksessa" in new Mocks {
      val tulos = service.julkaistavaTulos(
        sijoittelunTulos(hakemusOid, hakijaOid, Vastaanottotila.vastaanottanut, ehdollinen = false),
        haku(korkeakoulu = true),
        ohjausparametrit,
        checkJulkaisuAikaParametri = false,
        vastaanottoKaudella = _ => None,
        ilmoittautumisenAikaleimat = Nil,
        hasHetu = true
      )(hakemus("REQUIRED", hakemusOid, hakijaOid))

      tulos.hakutoiveet.head.ilmoittautumistila.ilmoittautumisenEstonSyy must beNone
      there were noCallsTo(lukuvuosimaksuRepository)
    }

    "hylkää estetyn hakutoiveen ilmoittautumisen tallennuksen" in new Mocks {
      lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(hakijaOid, hakukohdeOid) returns None
      val estettyTulos = tuloksetHakemuksille(List(hakemus("REQUIRED", hakemusOid, hakijaOid)), service.lukuvuosimaksujenTilatHakijoittain).head
      val valintatulosService = mock[ValintatulosService]
      valintatulosService.hakemuksentulos(hakemusOid) returns Some(estettyTulos)
      val valinnantulosRepository = mock[ValinnantulosRepository]
      val ilmoittautumisService = new IlmoittautumisService(valintatulosService, mock[HakijaVastaanottoRepository], valinnantulosRepository)

      ilmoittautumisService.ilmoittauduHakijana(hakemusOid, hakukohdeOid, Lasna, "test") must throwA[IllegalStateException]
      there were noCallsTo(valinnantulosRepository)
    }
  }

  trait Mocks extends Mockito with Scope with MustThrownExpectations {
    implicit val appConfig: VtsAppConfig.IT = new VtsAppConfig.IT
    val lukuvuosimaksuRepository: LukuvuosimaksuRepository = mock[LukuvuosimaksuRepository]
    val ohjausparametritService: OhjausparametritService = mock[OhjausparametritService]

    val service = new ValintatulosService(
      mock[ValinnantulosRepository],
      mock[SijoittelutulosService],
      ohjausparametritService,
      mock[HakemusRepository],
      mock[VirkailijaVastaanottoRepository],
      mock[HakuService],
      mock[HakijaVastaanottoRepository],
      mock[HakukohdeRecordService],
      mock[ValintarekisteriValintatulosDao],
      new StubbedKoodistoService(),
      TimeUtil(),
      lukuvuosimaksuRepository
    )

    val hakuOid = HakuOid("1.2.246.562.29.00000000000000000001")
    val hakemusOid = HakemusOid("1.2.246.562.11.00000000000000000001")
    val toinenHakemusOid = HakemusOid("1.2.246.562.11.00000000000000000002")
    val hakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000000000000001")
    val hakijaOid = HakijaOid("1.2.246.562.24.00000000000000000001")
    val toinenHakijaOid = HakijaOid("1.2.246.562.24.00000000000000000003")

    val ohjausparametrit: Ohjausparametrit =
      Ohjausparametrit.empty.copy(ilmoittautuminenPaattyy = Some(ZonedDateTime.now.plusDays(30)))
    ohjausparametritService.ohjausparametrit(hakuOid) returns Right(ohjausparametrit)

    def maksu(tila: Maksuntila.Maksuntila, maksaja: HakijaOid = hakijaOid): Lukuvuosimaksu =
      Lukuvuosimaksu(maksaja.toString, hakukohdeOid, tila, "1.2.246.562.24.00000000000000000002", new Date())

    def hakemus(maksuvelvollisuus: String, oid: HakemusOid, henkiloOid: HakijaOid): Hakemus = Hakemus(
      oid,
      hakuOid,
      henkiloOid.toString,
      "fi",
      List(Hakutoive(hakukohdeOid, "1.2.246.562.10.00000000001", "Hakukohde", "Tarjoaja")),
      Henkilotiedot(None, None, hasHetu = true, List("246")),
      Map(hakukohdeOid.toString -> maksuvelvollisuus)
    )

    def tuloksetHakemuksille(hakemukset: List[Hakemus],
                             lukuvuosimaksujenTilat: LukuvuosimaksunIlmoittautumisenEsto.Maksuntilat,
                             korkeakoulu: Boolean = true,
                             kkTutkintoonJohtava: Boolean = true,
                             vastaanottotila: Vastaanottotila.Vastaanottotila = Vastaanottotila.vastaanottanut,
                             ehdollinen: Boolean = false,
                             sijoittelunHakijaOid: Option[HakijaOid] = None): List[Hakemuksentulos] =
      service.fetchTulokset(
        haku(korkeakoulu),
        () => hakemukset.iterator,
        _ => hakemukset.map(h => sijoittelunTulos(h.oid, sijoittelunHakijaOid.getOrElse(HakijaOid(h.henkiloOid)), vastaanottotila, ehdollinen)),
        checkJulkaisuAikaParametri = false,
        vastaanottoKaudella = _ => None,
        ilmoittautumisenAikaleimat = Map.empty,
        lukuvuosimaksunEsto = Some(LukuvuosimaksunIlmoittautumisenEsto.Tiedot(
          kkTutkintoonJohtavatHakukohteet = if (kkTutkintoonJohtava) Set(hakukohdeOid) else Set.empty,
          maksuntilat = lukuvuosimaksujenTilat
        ))
      ).toList

    def hakutoiveenTulos(maksuvelvollisuus: String,
                         korkeakoulu: Boolean = true,
                         kkTutkintoonJohtava: Boolean = true,
                         vastaanottotila: Vastaanottotila.Vastaanottotila = Vastaanottotila.vastaanottanut,
                         ehdollinen: Boolean = false,
                         sijoittelunHakijaOid: HakijaOid = hakijaOid): Hakutoiveentulos =
      tuloksetHakemuksille(
        List(hakemus(maksuvelvollisuus, hakemusOid, hakijaOid)),
        service.lukuvuosimaksujenTilatHakijoittain,
        korkeakoulu,
        kkTutkintoonJohtava,
        vastaanottotila,
        ehdollinen,
        Some(sijoittelunHakijaOid)
      ).head.hakutoiveet.head

    def ilmoittautumistila(maksuvelvollisuus: String,
                           korkeakoulu: Boolean = true,
                           kkTutkintoonJohtava: Boolean = true,
                           vastaanottotila: Vastaanottotila.Vastaanottotila = Vastaanottotila.vastaanottanut,
                           sijoittelunHakijaOid: HakijaOid = hakijaOid): HakutoiveenIlmoittautumistila =
      hakutoiveenTulos(maksuvelvollisuus, korkeakoulu, kkTutkintoonJohtava, vastaanottotila, ehdollinen = false, sijoittelunHakijaOid).ilmoittautumistila

    def sijoittelunTulos(oid: HakemusOid,
                         henkiloOid: HakijaOid,
                         vastaanottotila: Vastaanottotila.Vastaanottotila,
                         ehdollinen: Boolean): HakemuksenSijoitteluntulos = {
      val kesken = HakutoiveenSijoitteluntulos.kesken(hakukohdeOid, "1.2.246.562.10.00000000001")
      val tilat = kesken.hakijanTilat.copy(valintatila = Valintatila.hyväksytty, vastaanottotila = vastaanottotila)
      HakemuksenSijoitteluntulos(oid, Some(henkiloOid.toString), List(
        kesken.copy(hakijanTilat = tilat, virkailijanTilat = tilat, julkaistavissa = true, ehdollisestiHyvaksyttavissa = ehdollinen)
      ))
    }

    def haku(korkeakoulu: Boolean): Haku =
      Haku(
        oid = hakuOid,
        yhteishaku = true,
        korkeakoulu = korkeakoulu,
        toinenAste = !korkeakoulu,
        sallittuKohdejoukkoKelaLinkille = false,
        käyttääSijoittelua = true,
        käyttääHakutoiveidenPriorisointia = true,
        varsinaisenHaunOid = None,
        sisältyvätHaut = Set.empty,
        koulutuksenAlkamiskausi = Some(Syksy(2026)),
        yhdenPaikanSaanto = YhdenPaikanSaanto(voimassa = false, syy = ""),
        nimi = Map.empty
      )
  }
}
