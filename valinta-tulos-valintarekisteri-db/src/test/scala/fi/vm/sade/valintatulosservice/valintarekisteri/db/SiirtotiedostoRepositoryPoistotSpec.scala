package fi.vm.sade.valintatulosservice.valintarekisteri.db

import fi.vm.sade.valintatulosservice.valintarekisteri.db.ehdollisestihyvaksyttavissa.HyvaksynnanEhto
import fi.vm.sade.valintatulosservice.valintarekisteri.db.impl.SiirtotiedostoPagingParams
import fi.vm.sade.valintatulosservice.valintarekisteri.domain._
import fi.vm.sade.valintatulosservice.valintarekisteri.{ITSetup, ValintarekisteriDbTools}
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner
import org.specs2.specification.{AfterAll, BeforeAll, BeforeEach}
import slick.jdbc.PostgresProfile.api._

/**
 * Siirtotiedoston poistetut rivit luetaan history-tauluista: poistetun rivin upper(system_time) on poistohetki,
 * eikä päätaulussa ole samaa avainta. Rivit lisätään ja poistetaan suoraan, jolloin triggerit täyttävät historian.
 */
@RunWith(classOf[JUnitRunner])
class SiirtotiedostoRepositoryPoistotSpec extends Specification with ITSetup with ValintarekisteriDbTools with BeforeAll with BeforeEach with AfterAll {
  sequential

  def beforeAll(): Unit = {
    appConfig.start
  }

  def before: Any = {
    deleteAll()
  }

  def afterAll(): Unit = {
    deleteAll()
  }

  private lazy val db = singleConnectionValintarekisteriDb

  private val hakukohdeOid = HakukohdeOid("1.2.246.562.20.00000000001")
  private val hakemusOid = HakemusOid("1.2.246.562.11.00000000000000000001")
  private val jonoOid = ValintatapajonoOid("14090336922663576781797489829886")
  private val henkiloOid = "1.2.246.562.24.00000000001"

  // Laaja ikkuna kattaa testin kaikki muutokset; vanha ikkuna ei mitään.
  private val alku = "2000-01-01 00:00:00.000 +00:00"
  private val loppu = "2100-01-01 00:00:00.000 +00:00"
  private val vanhaLoppu = "2000-01-02 00:00:00.000 +00:00"

  private def params(start: String = alku, end: String = loppu) =
    SiirtotiedostoPagingParams("executionId", 1, "testi", start, end, 0, 100)

  private def nyt(): String = db.runBlocking(sql"select now()::text".as[String].head)

  private def onMyohempi(a: String, b: String): Boolean =
    db.runBlocking(sql"select $a::timestamptz > $b::timestamptz".as[Boolean].head)

  private def samaHetki(a: String, b: String): Boolean =
    db.runBlocking(sql"select $a::timestamptz = $b::timestamptz".as[Boolean].head)

  private def tallennaHakukohde(): Unit =
    db.storeHakukohde(EiKktutkintoonJohtavaHakukohde(hakukohdeOid, HakuOid("1.2.246.562.29.00000000001"), Some(Kausi("2000S"))))

  private def tallennaValinnantila(tila: Valinnantila = Hyvaksytty): Unit =
    db.runBlocking(db.storeValinnantila(ValinnantilanTallennus(hakemusOid, jonoOid, hakukohdeOid, henkiloOid, tila, "muokkaaja")))

  private def tallennaOhjaus(): Unit =
    db.runBlocking(db.storeValinnantuloksenOhjaus(ValinnantuloksenOhjaus(hakemusOid, jonoOid, hakukohdeOid,
      julkaistavissa = true, hyvaksyttyVarasijalta = false, hyvaksyPeruuntunut = false, "muokkaaja", "selite")))

  private def tallennaEhto(): Unit =
    db.runBlocking(db.insertHyvaksynnanEhtoValintatapajonossa(hakemusOid, jonoOid, hakukohdeOid, HyvaksynnanEhto("muu", "muu", "andra", "other")))

  private def poistaEhto(): Unit =
    db.runBlocking(sqlu"""delete from ehdollisen_hyvaksynnan_ehto
                          where hakemus_oid = ${hakemusOid.toString} and valintatapajono_oid = ${jonoOid.toString}""")

  private def tallennaHyvaksyttyJulkaistu(): Unit =
    db.runBlocking(sqlu"""insert into hyvaksytyt_ja_julkaistut_hakutoiveet (henkilo, hakukohde, hyvaksytty_ja_julkaistu, ilmoittaja, selite)
                          values ($henkiloOid, ${hakukohdeOid.toString}, '2026-04-14 20:42:10+03', 'ilmoittaja', 'selite')""")

  private def poistaHyvaksyttyJulkaistu(): Unit =
    db.runBlocking(sqlu"""delete from hyvaksytyt_ja_julkaistut_hakutoiveet
                          where henkilo = $henkiloOid and hakukohde = ${hakukohdeOid.toString}""")

  private def tallennaIlmoittautuminen(tila: SijoitteluajonIlmoittautumistila = Lasna): Unit =
    db.runBlocking(db.storeIlmoittautuminen(henkiloOid, Ilmoittautuminen(hakukohdeOid, tila, "muokkaaja", "selite")))

  private def poistaIlmoittautuminen(): Unit =
    db.runBlocking(sqlu"""delete from ilmoittautumiset where henkilo = $henkiloOid and hakukohde = ${hakukohdeOid.toString}""")

  "Hyväksyttyjen ja julkaistujen hakutoiveiden siirtotiedosto" should {
    "send a deleted row with deletedAt as its timestamp and its last values" in {
      tallennaHakukohde()
      tallennaHyvaksyttyJulkaistu()
      poistaHyvaksyttyJulkaistu()

      val rivit = db.getHyvaksyttyJulkaistuHakutoivePage(params())
      rivit must haveSize(1)
      val poisto = rivit.head
      poisto.henkiloOid must_== henkiloOid
      poisto.hakukohdeOid must_== hakukohdeOid.toString
      poisto.deletedAt must beSome(poisto.systemTime)
      samaHetki(poisto.hyvaksyttyJaJulkaistu, "2026-04-14 20:42:10+03") must beTrue
    }

    "not send a deletion for a row that was only updated" in {
      tallennaHakukohde()
      tallennaHyvaksyttyJulkaistu()
      db.runBlocking(sqlu"""update hyvaksytyt_ja_julkaistut_hakutoiveet set selite = 'muutettu'
                            where henkilo = $henkiloOid and hakukohde = ${hakukohdeOid.toString}""")

      val rivit = db.getHyvaksyttyJulkaistuHakutoivePage(params())
      rivit.map(r => (r.selite, r.deletedAt)) must_== List(("muutettu", None))
    }

    "not send a deletion for a row that was inserted again" in {
      tallennaHakukohde()
      tallennaHyvaksyttyJulkaistu()
      poistaHyvaksyttyJulkaistu()
      tallennaHyvaksyttyJulkaistu()

      db.getHyvaksyttyJulkaistuHakutoivePage(params()).map(_.deletedAt) must_== List(None)
    }

    "not send a deletion outside the window" in {
      tallennaHakukohde()
      tallennaHyvaksyttyJulkaistu()
      poistaHyvaksyttyJulkaistu()

      db.getHyvaksyttyJulkaistuHakutoivePage(params(end = vanhaLoppu)) must beEmpty
    }

    "send a deletion only in the window where the key's last version ended" in {
      tallennaHakukohde()
      tallennaHyvaksyttyJulkaistu()
      db.runBlocking(sqlu"""update hyvaksytyt_ja_julkaistut_hakutoiveet set selite = 'muutettu'
                            where henkilo = $henkiloOid and hakukohde = ${hakukohdeOid.toString}""")
      val ikkunanLoppu = nyt()
      poistaHyvaksyttyJulkaistu()

      // Ikkunassa päättyi vain päivitystä edeltänyt versio; avain poistettiin vasta ikkunan jälkeen.
      db.getHyvaksyttyJulkaistuHakutoivePage(params(end = ikkunanLoppu)) must beEmpty
      val poisto = db.getHyvaksyttyJulkaistuHakutoivePage(params(start = ikkunanLoppu))
      poisto.map(r => (r.selite, r.deletedAt.isDefined)) must_== List(("muutettu", true))
      onMyohempi(poisto.head.systemTime, ikkunanLoppu) must beTrue
    }
  }

  "Ilmoittautumisten siirtotiedosto" should {
    "send a deleted ilmoittautuminen with deletedAt as its timestamp and its last tila" in {
      tallennaHakukohde()
      tallennaIlmoittautuminen(Lasna)
      poistaIlmoittautuminen()

      val rivit = db.getIlmoittautumisetPage(params())
      rivit must haveSize(1)
      rivit.head.tila must_== Lasna
      rivit.head.deletedAt must beSome(rivit.head.timestamp)
    }

    "not send a deletion for an updated or re-inserted ilmoittautuminen" in {
      tallennaHakukohde()
      tallennaIlmoittautuminen(Lasna)
      tallennaIlmoittautuminen(Poissa)

      db.getIlmoittautumisetPage(params()).map(r => (r.tila, r.deletedAt)) must_== List((Poissa, None))

      poistaIlmoittautuminen()
      tallennaIlmoittautuminen(Lasna)

      db.getIlmoittautumisetPage(params()).map(r => (r.tila, r.deletedAt)) must_== List((Lasna, None))
    }

    "send a deletion only in the window where the key's last version ended" in {
      tallennaHakukohde()
      tallennaIlmoittautuminen(Lasna)
      tallennaIlmoittautuminen(Poissa)
      val ikkunanLoppu = nyt()
      poistaIlmoittautuminen()

      db.getIlmoittautumisetPage(params(end = ikkunanLoppu)) must beEmpty
      val poisto = db.getIlmoittautumisetPage(params(start = ikkunanLoppu))
      poisto.map(r => (r.tila, r.deletedAt.isDefined)) must_== List((Poissa, true))
      onMyohempi(poisto.head.timestamp, ikkunanLoppu) must beTrue
    }
  }

  "Valinnantulosten siirtotiedosto" should {
    "detect a hakukohde whose only change is a deleted valinnantulos, and send the deletion" in {
      tallennaHakukohde()
      tallennaValinnantila()
      tallennaOhjaus()
      val ikkunanAlku = nyt()
      db.deleteSijoitteluResultsForHakemusInHakukohde(hakemusOid, hakukohdeOid)

      db.getChangedHakukohdeoidsForValinnantulokset(ikkunanAlku, loppu) must_== List(hakukohdeOid)
      db.getSiirtotiedostoValinnantuloksetForHakukohteet(Seq(hakukohdeOid)) must beEmpty

      val poistot = db.getPoistetutValinnantuloksetForHakukohteet(Seq(hakukohdeOid), ikkunanAlku, loppu)
      poistot must haveSize(1)
      val poisto = poistot.head
      (poisto.hakemusOid, poisto.valintatapajonoOid, poisto.henkiloOid, poisto.valinnantila) must_==
        ((hakemusOid, jonoOid, HakijaOid(henkiloOid), Hyvaksytty))
      poisto.deletedAt must beSome(poisto.muokattu)
      poisto.julkaistavissa must beNone
    }

    "not send a deletion for a valinnantulos that was updated, inserted again, or deleted outside the window" in {
      tallennaHakukohde()
      tallennaValinnantila(Hyvaksytty)
      tallennaValinnantila(Varalla)
      db.getPoistetutValinnantuloksetForHakukohteet(Seq(hakukohdeOid), alku, loppu) must beEmpty

      db.deleteSijoitteluResultsForHakemusInHakukohde(hakemusOid, hakukohdeOid)
      db.getPoistetutValinnantuloksetForHakukohteet(Seq(hakukohdeOid), alku, vanhaLoppu) must beEmpty

      tallennaValinnantila(Hyvaksytty)
      db.getPoistetutValinnantuloksetForHakukohteet(Seq(hakukohdeOid), alku, loppu) must beEmpty
    }

    "send a deletion only in the window where the key's last version ended" in {
      tallennaHakukohde()
      tallennaValinnantila(Varalla)
      tallennaValinnantila(Hyvaksytty)
      val ikkunanLoppu = nyt()
      db.deleteSijoitteluResultsForHakemusInHakukohde(hakemusOid, hakukohdeOid)

      db.getPoistetutValinnantuloksetForHakukohteet(Seq(hakukohdeOid), alku, ikkunanLoppu) must beEmpty
      val poisto = db.getPoistetutValinnantuloksetForHakukohteet(Seq(hakukohdeOid), ikkunanLoppu, loppu)
      poisto.map(_.valinnantila) must_== Seq(Hyvaksytty)
      onMyohempi(poisto.head.muokattu, ikkunanLoppu) must beTrue
    }

    "detect a hakukohde whose only change is a deleted ehto, and move muokattu to the deletion" in {
      tallennaHakukohde()
      tallennaValinnantila()
      tallennaOhjaus()
      tallennaEhto()
      val ennen = db.getSiirtotiedostoValinnantuloksetForHakukohteet(Seq(hakukohdeOid)).head
      ennen.ehdollisestiHyvaksyttavissa must beSome(true)
      ennen.ehdollisenHyvaksymisenEhtoKoodi must beSome("muu")
      val ikkunanAlku = nyt()
      poistaEhto()

      db.getChangedHakukohdeoidsForValinnantulokset(ikkunanAlku, loppu) must_== List(hakukohdeOid)

      val jalkeen = db.getSiirtotiedostoValinnantuloksetForHakukohteet(Seq(hakukohdeOid)).head
      jalkeen.ehdollisestiHyvaksyttavissa must beSome(false)
      jalkeen.ehdollisenHyvaksymisenEhtoKoodi must beNone
      jalkeen.deletedAt must beNone
      onMyohempi(jalkeen.muokattu, ennen.muokattu) must beTrue
      db.getPoistetutValinnantuloksetForHakukohteet(Seq(hakukohdeOid), ikkunanAlku, loppu) must beEmpty
    }

    "not detect a hakukohde whose ehto or valinnantulos was deleted before the window" in {
      tallennaHakukohde()
      tallennaValinnantila()
      tallennaOhjaus()
      tallennaEhto()
      poistaEhto()
      // Kontrolli: poisto osuu ikkunaan, joka kattaa sen.
      db.getChangedHakukohdeoidsForValinnantulokset(alku, loppu) must_== List(hakukohdeOid)

      // Aiemmassa ikkunassa poistettu ehto ei saa tuoda hakukohdetta uudelleen mukaan.
      val ehdonPoistonJalkeen = nyt()
      db.getChangedHakukohdeoidsForValinnantulokset(ehdonPoistonJalkeen, loppu) must beEmpty

      // Sama aiemmassa ikkunassa poistetulle valinnantulokselle.
      db.deleteSijoitteluResultsForHakemusInHakukohde(hakemusOid, hakukohdeOid)
      val tuloksenPoistonJalkeen = nyt()
      db.getChangedHakukohdeoidsForValinnantulokset(tuloksenPoistonJalkeen, loppu) must beEmpty
      db.getPoistetutValinnantuloksetForHakukohteet(Seq(hakukohdeOid), tuloksenPoistonJalkeen, loppu) must beEmpty
    }

    "detect a hakukohde whose only change is a tilankuvaus" in {
      tallennaHakukohde()
      tallennaValinnantila()
      val ikkunanAlku = nyt()
      db.runBlocking(db.storeValinnanTilanKuvaus(hakukohdeOid, jonoOid, hakemusOid, EiTilankuvauksenTarkennetta,
        Some("kuvaus"), Some("beskrivning"), Some("description")))

      db.getChangedHakukohdeoidsForValinnantulokset(ikkunanAlku, loppu) must_== List(hakukohdeOid)
    }
  }
}
