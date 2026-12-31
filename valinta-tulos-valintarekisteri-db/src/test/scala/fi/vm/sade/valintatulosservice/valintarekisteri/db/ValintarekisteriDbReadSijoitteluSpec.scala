package fi.vm.sade.valintatulosservice.valintarekisteri.db

import java.sql.Timestamp
import java.text.SimpleDateFormat
import java.util.Date

import fi.vm.sade.valintatulosservice.valintarekisteri.domain._
import fi.vm.sade.valintatulosservice.valintarekisteri.{ITSetup, ValintarekisteriDbTools}
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner
import slick.jdbc.GetResult
import slick.jdbc.PostgresProfile.api._


@RunWith(classOf[JUnitRunner])
class ValintarekisteriDbReadSijoitteluSpec extends Specification with ITSetup with ValintarekisteriDbTools {
  val hakemusOid = HakemusOid("1.2.246.562.11.00006926939")

  sequential

  step(appConfig.start)
  step(deleteAll())
  step(singleConnectionValintarekisteriDb.storeSijoittelu(loadSijoitteluFromFixture("haku-1.2.246.562.29.75203638285", "QA-import/")))

  "ValintarekisteriDb" should {
    "get hakija" in {
      val res = singleConnectionValintarekisteriDb.getHakemuksenHakija(hakemusOid, Some(1476936450191L)).get
      res.hakijaOid mustEqual "1.2.246.562.24.19795717550"
    }

    "get hakijan hakutoiveet" in {
      val res = singleConnectionValintarekisteriDb.runBlocking(singleConnectionValintarekisteriDb.getHakemuksenHakutoiveetSijoittelussa(hakemusOid, 1476936450191L))
      res.size mustEqual 1
      res.head.hakutoive mustEqual Some(6)
    }

    "get latest sijoitteluajoid for haku" in {
      singleConnectionValintarekisteriDb.runBlocking(singleConnectionValintarekisteriDb.getLatestSijoitteluajoId(HakuOid("1.2.246.562.29.75203638285"))).get mustEqual 1476936450191L
    }

    "get sijoitteluajo" in {
      singleConnectionValintarekisteriDb.getSijoitteluajo(1476936450191L).get.sijoitteluajoId mustEqual 1476936450191L
    }

    "get sijoitteluajon hakukohteet" in {
      val res = singleConnectionValintarekisteriDb.getSijoitteluajonHakukohteet(1476936450191L)
      res.map(_.oid).diff(List("1.2.246.562.20.26643418986", "1.2.246.562.20.56217166919", "1.2.246.562.20.69766139963").map(HakukohdeOid)) mustEqual List()
    }

    "get valintatapajonot for sijoitteluajo" in {
      val res = singleConnectionValintarekisteriDb.getSijoitteluajonValintatapajonot(1476936450191L)
      res.map(r => r.oid).diff(List("14538080612623056182813241345174", "14539780970882907815262745035155", "14525090029451152170747426429137").map(ValintatapajonoOid)) mustEqual List()
    }

    "get hakijaryhmat" in {
      singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmat(1476936450191L).size mustEqual 5
      singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmat(1476936450191L).last.oid mustEqual "14761056762354411505847130564606"
    }

    "get hakijaryhman hakemukset" in {
      val hakijaryhmat = singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmat(1476936450191L)
      val hakijaryhmaOid = hakijaryhmat.last.oid
      val allRyhmaOids = hakijaryhmat.map(_.oid)
      singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmanHakemukset(1476936450191L, hakijaryhmaOid).size mustEqual 14
      singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmienHakemukset(1476936450191L, allRyhmaOids).size mustEqual 5
      singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmienHakemukset(1476936450191L, allRyhmaOids)(hakijaryhmaOid).size mustEqual 14

      singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmanHakemukset(1476936450191L, hakijaryhmaOid).toSet mustEqual
        singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmienHakemukset(1476936450191L, allRyhmaOids)(hakijaryhmaOid).toSet

      singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmanHakemukset(1476936450191L, "inexistent").size mustEqual 0
      singleConnectionValintarekisteriDb.getSijoitteluajonHakijaryhmienHakemukset(1476936450191L, List("inexistent"))("inexistent").size mustEqual 0
    }

    "get hakemuksen ilmoittaja, selite and viimeksiMuokattu" in {
      val hakemus = getHakemusInfo("1.2.246.562.11.00004663595").get
      hakemus.selite mustEqual "Sijoittelun tallennus"
      hakemus.tilanViimeisinMuutos mustEqual dateStringToTimestamp("2016-10-12T04:11:20.527+0000")
    }

    "get sijoitteluajon hakukohde" in {
      singleConnectionValintarekisteriDb.getSijoitteluajonHakukohde(1476936450191L, HakukohdeOid("1.2.246.562.20.26643418986")) must
        beSome(SijoittelunHakukohdeRecord(1476936450191L, HakukohdeOid("1.2.246.562.20.26643418986"), true))
    }

    "get hakukohteen hakijaryhmat" in {
      val hakijaryhmat = singleConnectionValintarekisteriDb.getHakukohteenHakijaryhmat(1476936450191L, HakukohdeOid("1.2.246.562.20.26643418986"))
      hakijaryhmat.size mustEqual 2
      hakijaryhmat.exists(h => h.oid == "14521594993758343217655058789845" && h.nimi == "Ensikertalaisten hakijaryhmä") mustEqual true
      hakijaryhmat.exists(h => h.oid == "1476103764898-8837999876477636603" && h.nimi == "testiryhmä") mustEqual true
    }

    "get hakukohteen valintatapajonot" in {
      val valintatapajonot = singleConnectionValintarekisteriDb.getHakukohteenValintatapajonot(1476936450191L, HakukohdeOid("1.2.246.562.20.26643418986"))
      valintatapajonot.size mustEqual 1
      valintatapajonot.head.oid mustEqual ValintatapajonoOid("14538080612623056182813241345174")
      valintatapajonot.head.nimi mustEqual "Marata YAMK yhteispisteet (yhteistyö)"
      valintatapajonot.head.sijoiteltuIlmanVarasijasaantojaNiidenOllessaVoimassa mustEqual true
    }

    "get hakukohteen hakemukset" in {
      val hakemukset = singleConnectionValintarekisteriDb.getHakukohteenHakemukset(1476936450191L, HakukohdeOid("1.2.246.562.20.26643418986"))
      hakemukset.map(_.hakemusOid).diff(List(hakemusOid.toString, "1.2.246.562.11.00006398091",
        "1.2.246.562.11.00005808388", "1.2.246.562.11.00006110910", "1.2.246.562.11.00006117104", "1.2.246.562.11.00005927476",
        "1.2.246.562.11.00006574307", "1.2.246.562.11.00006185372", "1.2.246.562.11.00005678479", "1.2.246.562.11.00006560353",
        "1.2.246.562.11.00006769293", "1.2.246.562.11.00006736611", "1.2.246.562.11.00006558530", "1.2.246.562.11.00006940339",
        "1.2.246.562.11.00006169123").map(HakemusOid)) mustEqual List()
    }

    "get hakukohteen tilahistoria" in {
      val tilahistoria = singleConnectionValintarekisteriDb.getHakukohteenTilahistoriat(1476936450191L, HakukohdeOid("1.2.246.562.20.26643418986"))
      val hakemus1 = tilahistoria.find(_.hakemusOid == hakemusOid)
      hakemus1.get.tila mustEqual Hyvaksytty
      hakemus1.get.luotu.getTime mustEqual (new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS XXX")).parse("2016-10-17 12:08:50.400 +03:00").getTime
      val hakemus2 = tilahistoria.find(_.hakemusOid == HakemusOid("1.2.246.562.11.00006736611"))
      hakemus2.get.tila mustEqual Hylatty
      hakemus2.get.luotu.getTime mustEqual (new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS XXX")).parse("2016-10-12 07:11:19.328 +03:00").getTime
    }

    "get haun valinnantulokset" in {
      val (read, valinnantulokset) = singleConnectionValintarekisteriDb.getValinnantuloksetAndReadTimeForHaku(HakuOid("1.2.246.562.29.75203638285"))
      valinnantulokset.size mustEqual 163
      new SimpleDateFormat("yyyy-MM-dd").format(new Date()) mustEqual new SimpleDateFormat("yyyy-MM-dd").format(Date.from(read))
    }

    
    "get sijoittelun viimeisimmät yhteenvetoluvut" in {
      val testHakuOid = HakuOid("1.2.246.562.29.99999999991")
      val testHakukohdeOid = HakukohdeOid("1.2.246.562.20.99999999991")
      val testSijoitteluajoId = 9999999999999L
      val jono1Oid = ValintatapajonoOid("test-jono-1")
      val jono2Oid = ValintatapajonoOid("test-jono-2")
      val hakemus1Oid = HakemusOid("1.2.246.562.11.99999999991")
      val hakemus2Oid = HakemusOid("1.2.246.562.11.99999999992")
      val henkilo1Oid = "1.2.246.562.24.99999999991"
      val henkilo2Oid = "1.2.246.562.24.99999999992"

      singleConnectionValintarekisteriDb.storeHakukohde(YPSHakukohde(testHakukohdeOid, testHakuOid, Kevat(2024)))
      singleConnectionValintarekisteriDb.runBlocking(DBIO.seq(
        sqlu"""insert into sijoitteluajot (id, haku_oid, "start", "end")
               values ($testSijoitteluajoId, ${testHakuOid.toString}, now(), now())""",
        sqlu"""insert into sijoitteluajon_hakukohteet (sijoitteluajo_id, haku_oid, hakukohde_oid, kaikki_jonot_sijoiteltu)
               values ($testSijoitteluajoId, ${testHakuOid.toString}, ${testHakukohdeOid.toString}, true)""",
        sqlu"""insert into valintaesitykset (hakukohde_oid, valintatapajono_oid, hyvaksytty)
               values (${testHakukohdeOid.toString}, ${jono1Oid.toString}, null),
                      (${testHakukohdeOid.toString}, ${jono2Oid.toString}, null)""",
        sqlu"""insert into valintatapajonot (oid, sijoitteluajo_id, hakukohde_oid, nimi, prioriteetti, tasasijasaanto, aloituspaikat, alkuperaiset_aloituspaikat, alin_hyvaksytty_pistemaara)
               values (${jono1Oid.toString}, $testSijoitteluajoId, ${testHakukohdeOid.toString}, 'Jono 1', 1, 'Arvonta'::tasasijasaanto, 10, 10, 5.0),
                      (${jono2Oid.toString}, $testSijoitteluajoId, ${testHakukohdeOid.toString}, 'Jono 2', 2, 'Arvonta'::tasasijasaanto, 10, 10, 5.0)""",
        singleConnectionValintarekisteriDb.storeValinnantila(
          ValinnantilanTallennus(hakemus1Oid, jono1Oid, testHakukohdeOid, henkilo1Oid, Perunut, "virkailija")
        ),
        singleConnectionValintarekisteriDb.storeValinnantila(
          ValinnantilanTallennus(hakemus1Oid, jono2Oid, testHakukohdeOid, henkilo1Oid, Varalla, "virkailija")
        ),
        singleConnectionValintarekisteriDb.storeValinnantila(
          ValinnantilanTallennus(hakemus2Oid, jono1Oid, testHakukohdeOid, henkilo2Oid, Perunut, "virkailija")
        )
      ))

      singleConnectionValintarekisteriDb.store(
        VirkailijanVastaanotto(testHakuOid, jono1Oid, henkilo1Oid, hakemus1Oid, testHakukohdeOid, Peru, "virkailija", "testi")
      )

      val summary = singleConnectionValintarekisteriDb.getLatestSijoitteluSummary(testHakuOid, testHakukohdeOid)
      val jono1 = summary.find(_.valintatapajonoOid == jono1Oid).get
      val jono2 = summary.find(_.valintatapajonoOid == jono2Oid).get

      jono1.peruneet mustEqual 2
      jono2.peruneet mustEqual 0
    }

  }

  case class HakemusInfoRecord(selite:String, tilanViimeisinMuutos:Timestamp)

  private implicit val getHakemusInfoResult: GetResult[HakemusInfoRecord] = GetResult(r => HakemusInfoRecord(r.nextString, r.nextTimestamp()))

  def getHakemusInfo(hakemusOid: String): Option[HakemusInfoRecord] = {
    singleConnectionValintarekisteriDb.runBlocking(
      sql"""select v.selite, vt.tilan_viimeisin_muutos
            from valinnantulokset as v
            join valinnantilat as vt on vt.hakukohde_oid = v.hakukohde_oid
                and vt.valintatapajono_oid = v.valintatapajono_oid
                and vt.hakemus_oid = v.hakemus_oid
            where v.hakemus_oid = $hakemusOid""".as[HakemusInfoRecord]).headOption
  }

  step(deleteAll())
}
