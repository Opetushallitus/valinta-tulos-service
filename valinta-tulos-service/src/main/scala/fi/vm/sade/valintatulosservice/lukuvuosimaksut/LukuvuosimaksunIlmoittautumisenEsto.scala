package fi.vm.sade.valintatulosservice.lukuvuosimaksut

import fi.vm.sade.valintatulosservice.valintarekisteri.domain.{HakukohdeOid, Maksuntila}
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.Maksuntila.Maksuntila

/**
 * Lukuvuosimaksun maksutilaan perustuva ilmoittautumisen esto.
 *
 * Hakija ei voi ilmoittautua hakukohteeseen, kun kaikki seuraavat ehdot täyttyvät:
 *  - haku on korkeakouluhaku
 *  - hakukohde on tutkintoon johtavaa korkeakoulutusta
 *  - hakijan lukuvuosimaksuvelvollisuus hakukohteessa on Atarussa REQUIRED
 *  - lukuvuosimaksun tila on MAKSAMATTA tai tilaa ei ole vielä kirjattu
 *    (kirjaamaton tila tulkitaan maksamattomaksi samoin kuin virkailijan näkymässä).
 *
 * Maksu voi olla kirjattu hakijan eri henkilö-oideille (esim. yhdistetyt henkilöt), joten
 * maksuntiloja voi olla useita. Esto on voimassa vain, jos yksikään niistä ei ole muu kuin
 * MAKSAMATTA.
 *
 * Esto ei koske ehdollista hyväksyntää, joka käsitellään edelleen omana asianaan.
 */
object LukuvuosimaksunIlmoittautumisenEsto {

  /** Syy, joka palautetaan hakijan tuloksessa, kun esto on voimassa. */
  val Syy: String = "LUKUVUOSIMAKSU_MAKSAMATTA"

  private val MaksuvelvollinenTila = "REQUIRED"

  /** Hakee hakijan (yhden tai useamman henkilö-oidin) lukuvuosimaksujen tilat hakukohteessa. */
  type Maksuntilat = (Set[String], HakukohdeOid) => Seq[Maksuntila]

  /**
   * Eston päättelyyn tarvittavat, valmiiksi haetut tiedot.
   *
   * @param kkTutkintoonJohtavatHakukohteet hakukohteet, jotka ovat tutkintoon johtavaa korkeakoulutusta
   * @param maksuntilat                     hakijan maksuntilojen haku; kutsutaan vain, kun muut ehdot täyttyvät
   */
  case class Tiedot(kkTutkintoonJohtavatHakukohteet: Set[HakukohdeOid], maksuntilat: Maksuntilat)

  /**
   * Kertoo, estääkö lukuvuosimaksu ilmoittautumisen. Maksuvelvollisuus tarkistetaan ensin,
   * ja haun, hakukohteen ja maksun tiedot arvioidaan vasta tarvittaessa, jotta niitä ei
   * haeta turhaan hakijoille, joita esto ei voi koskea.
   */
  def estaa(maksuvelvollisuus: Option[String],
            korkeakouluhaku: => Boolean,
            kkTutkintoonJohtava: => Boolean,
            maksuntilat: => Iterable[Maksuntila]): Boolean =
    maksuvelvollisuus.contains(MaksuvelvollinenTila) &&
      korkeakouluhaku &&
      kkTutkintoonJohtava &&
      maksuntilat.forall(_ == Maksuntila.maksamatta)
}
