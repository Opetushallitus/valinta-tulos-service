package fi.vm.sade.valintatulosservice.oili

import fi.vm.sade.sijoittelu.domain.ValintatuloksenTila
import fi.vm.sade.valintatulosservice.config.VtsAppConfig.VtsAppConfig
import fi.vm.sade.valintatulosservice.hakemus.{AtaruHakemus, AtaruHakemusRepository, WithHakemusOids}
import fi.vm.sade.valintatulosservice.logging.Logging
import fi.vm.sade.valintatulosservice.lukuvuosimaksut.LukuvuosimaksunIlmoittautumisenEsto
import fi.vm.sade.valintatulosservice.ohjausparametrit.OhjausparametritService
import fi.vm.sade.valintatulosservice.oppijanumerorekisteri.{Henkilo, OppijanumerorekisteriService}
import fi.vm.sade.valintatulosservice.tarjonta.{HakuService, HakukohdeOili, OiliTarjontaHakukohdeNotImplementedException}
import fi.vm.sade.valintatulosservice.valintarekisteri.db.{LukuvuosimaksuRepository, ValinnantulosRepository}
import fi.vm.sade.valintatulosservice.valintarekisteri.domain._
import fi.vm.sade.valintatulosservice.valintarekisteri.hakukohde.HakukohdeRecordService
import fi.vm.sade.valintatulosservice.{AuditInfo, TimeUtil, ValinnantulosService}

import java.time.OffsetDateTime
import scala.util.control.NonFatal

class OiliService(hakemusRepository: AtaruHakemusRepository,
                  hakuService: HakuService,
                  valinnantulosService: ValinnantulosService,
                  oppijanumerorekisteriService: OppijanumerorekisteriService,
                  valinnantulosRepository: ValinnantulosRepository,
                  ohjausparametritService: OhjausparametritService,
                  timeUtil: TimeUtil,
                  hakukohdeRecordService: HakukohdeRecordService,
                  lukuvuosimaksuRepository: LukuvuosimaksuRepository)(implicit appConfig: VtsAppConfig) extends Logging {

  def getOiliHakija(hakijaOid: HakijaOid, auditInfo: AuditInfo): Option[OiliHakija] = {
    val henkiloMap = oppijanumerorekisteriService.henkilot(Set(hakijaOid)).fold(
      e => throw new RuntimeException(s"OILI: ONR-haku epäonnistui oidille $hakijaOid", e),
      identity
    )
    buildOiliHakija(hakijaOid, henkiloMap.get(hakijaOid), auditInfo)
  }

  private def buildOiliHakija(oid: HakijaOid, henkiloOpt: Option[Henkilo], auditInfo: AuditInfo): Option[OiliHakija] = {
    henkiloOpt.flatMap { henkilo =>
      val hakemusOids = valinnantulosRepository.getHakijanHakemusOidit(oid)
      if (hakemusOids.isEmpty) None
      else {
        val ataruByOid = fetchAtaruHakemukset(hakemusOids)
        val tuloksetByHakemus = valinnantulosService
          .getValinnantuloksetForHakemuksetIlmanOrganisaatiotarkistusta(hakemusOids, auditInfo)
          .groupBy(_.valinnantulos.hakemusOid)

        val hakuOidit: Set[HakuOid] = ataruByOid.values.map(_.hakuOid).toSet
        val hakuAktiivinenByOid: Map[HakuOid, Boolean] =
          hakuOidit.map(oid => oid -> isHakuAktiivinen(oid)).toMap

        val hakemukset = ataruByOid.values.toList
          .filter(a => hakuAktiivinenByOid.getOrElse(a.hakuOid, false))
          .map(buildOiliHakemus(_, tuloksetByHakemus))
          .filter(_.hakukohteet.nonEmpty)

        if (hakemukset.isEmpty) None
        else Some(OiliHakija(
          oppijanumero = henkilo.oid.toString,
          sukunimi = henkilo.sukunimi,
          etunimet = henkilo.etunimet,
          kutsumanimi = henkilo.kutsumanimi,
          henkilotunnus = henkilo.hetu.map(_.toString),
          asiointikieli = resolveAsiointikieli(henkilo, ataruByOid),
          hakemukset = hakemukset
        ))
      }
    }
  }

  private def resolveAsiointikieli(henkilo: Henkilo, ataruByOid: Map[HakemusOid, AtaruHakemus]): Option[String] = {
    henkilo.asiointiKieli.filter(_.nonEmpty).orElse(
      ataruByOid.values.toList
        .sortBy(_.jattoAjanhetki)(Ordering[Option[OffsetDateTime]].reverse)
        .map(_.asiointikieli)
        .find(_.nonEmpty)
    )
  }

  private def fetchAtaruHakemukset(hakemusOids: Set[HakemusOid]): Map[HakemusOid, AtaruHakemus] = {
    if (hakemusOids.isEmpty) Map.empty
    else {
      hakemusRepository.getHakemukset(WithHakemusOids(hakemusOids.toList, None, includeYhteystiedot = true)) match {
        case Right(response) => response.applications.map(a => a.oid -> a).toMap
        case Left(e) =>
          logger.error(s"OILI: Ataru-haku epäonnistui hakemuksille $hakemusOids", e)
          throw new RuntimeException(s"OILI: Ataru-haku epäonnistui", e)
      }
    }
  }

  private def buildOiliHakemus(ataru: AtaruHakemus,
                                tuloksetByHakemus: Map[HakemusOid, Set[ValinnantulosWithTilahistoria]]): OiliHakemus = {
    val tulokset = tuloksetByHakemus.getOrElse(ataru.oid, Set.empty)
    val hakukohteet = tulokset.toList.flatMap(t => buildOiliHakukohde(t, ataru))
    OiliHakemus(
      jattoAjanhetki = ataru.jattoAjanhetki,
      hakemusOid = ataru.oid.toString,
      hakuOid = ataru.hakuOid.toString,
      hakuvuosi = hakuvuosi(ataru.hakuOid),
      lahiosoite = ataru.lahiosoite,
      postinumero = ataru.postinumero,
      postitoimipaikka = ataru.postitoimipaikka,
      sahkoposti = Option(ataru.email).filter(_.nonEmpty),
      puhelinnumero = ataru.puhelinnumero,
      hakukohteet = hakukohteet
    )
  }

  private def buildOiliHakukohde(tulos: ValinnantulosWithTilahistoria, ataru: AtaruHakemus): Option[OiliHakukohde] = {
    val v = tulos.valinnantulos
    getHakukohdeOili(v.hakukohdeOid).map { hakukohde =>
      val ehdollisesti = v.ehdollisestiHyvaksyttavissa.getOrElse(false)
      val muuKuvaus = if (ehdollisesti) Some(Kielistetty(
        fi = v.ehdollisenHyvaksymisenEhtoFI,
        sv = v.ehdollisenHyvaksymisenEhtoSV,
        en = v.ehdollisenHyvaksymisenEhtoEN
      )) else None
      OiliHakukohde(
        jarjestyspaikkaOid = hakukohde.jarjestyspaikkaOid,
        hakukohdeOid = v.hakukohdeOid.toString,
        toteutusOid = hakukohde.toteutusOid,
        koulutuskoodiUrit = hakukohde.koulutusKoodiUrit,
        hakutoiveenNumero = ataru.hakukohdeOids.indexOf(v.hakukohdeOid) match {
          case -1 => None
          case i => Some(i + 1)
        },
        valinnanTila = Some(v.valinnantila.valinnantila.name()),
        vastaanotonTila = Some(v.vastaanottotila.name()),
        onkoIlmoittauduttavissa = isIlmoittauduttavissa(v, ataru),
        ehdollisestiHyvaksytty = ehdollisesti,
        ehdollisestiHyvaksyttySyy = if (ehdollisesti) v.ehdollisenHyvaksymisenEhtoKoodi else None,
        ehdollisestiHyvaksyttyMuuKuvaus = muuKuvaus,
        ilmoittautumisenTila = Some(v.ilmoittautumistila.ilmoittautumistila.name())
      )
    }
  }

  private def getHakukohdeOili(hakukohdeOid: HakukohdeOid): Option[HakukohdeOili] = {
    try {
      hakuService.getHakukohdeOili(hakukohdeOid).fold(
        e => {
          logger.warn(s"OILI: hakukohteen $hakukohdeOid haku Koutasta epäonnistui, sivuutetaan: ${e.getMessage}")
          None
        },
        h => Some(h)
      )
    } catch {
      case e: OiliTarjontaHakukohdeNotImplementedException =>
        logger.warn(s"OILI: vanhan tarjonnan hakukohde $hakukohdeOid sivuutetaan: ${e.getMessage}")
        None
    }
  }

  private def hakuvuosi(hakuOid: HakuOid): Option[String] = {
    hakuService.getHaku(hakuOid).fold(
      e => {
        logger.warn(s"OILI: haun $hakuOid haku epäonnistui: ${e.getMessage}")
        None
      },
      _.hakukausi.map(_.year.toString)
    )
  }

  private def isIlmoittauduttavissa(v: Valinnantulos, ataru: AtaruHakemus): Boolean = {
    if (!appConfig.settings.ilmoittautuminenEnabled) false
    else if (v.vastaanottotila != ValintatuloksenTila.VASTAANOTTANUT_SITOVASTI) false
    else if (v.ilmoittautumistila != EiTehty) false
    else if (!ohjausparametritService.ohjausparametrit(ataru.hakuOid).fold(
      _ => false,
      o => timeUtil.currentlyWithin(None, o.ilmoittautuminenPaattyy.map(TimeUtil.atEndOfDay))
    )) false
    else !lukuvuosimaksuEstaaIlmoittautumisen(v, ataru)
  }

  /**
   * Sama lukuvuosimaksun esto kuin hakijan tuloksessa, ks. [[LukuvuosimaksunIlmoittautumisenEsto]].
   * Maksu tarkistetaan sekä valinnan tuloksen että hakemuksen henkilö-oidilla, koska ne voivat
   * yhdistettyjen henkilöiden kohdalla poiketa. Jos haun tai hakukohteen tietoja ei saada,
   * ilmoittautuminen estetään varmuuden vuoksi eikä koko hakijan tietoja jätetä palauttamatta.
   */
  private def lukuvuosimaksuEstaaIlmoittautumisen(v: Valinnantulos, ataru: AtaruHakemus): Boolean =
    try {
      LukuvuosimaksunIlmoittautumisenEsto.estaa(
        maksuvelvollisuus = ataru.paymentObligations.get(v.hakukohdeOid.toString),
        korkeakouluhaku = hakuService.getHaku(ataru.hakuOid).fold(e => throw e, _.korkeakoulu),
        kkTutkintoonJohtava = hakukohdeRecordService.getHakukohdeRecord(v.hakukohdeOid).fold(e => throw e, _.kktutkintoonJohtava),
        maksuntilat = Set(v.henkiloOid, ataru.henkiloOid.toString).toSeq.flatMap(oid =>
          lukuvuosimaksuRepository.getLukuvuosimaksuByHakijaAndHakukohde(HakijaOid(oid), v.hakukohdeOid).map(_.maksuntila))
      )
    } catch {
      case NonFatal(e) =>
        logger.warn(s"OILI: lukuvuosimaksun eston tarkistus epäonnistui hakukohteelle ${v.hakukohdeOid}, ilmoittautuminen estetään", e)
        true
    }

  private def isHakuAktiivinen(hakuOid: HakuOid): Boolean =
    ohjausparametritService.ohjausparametrit(hakuOid).fold(
      e => {
        logger.warn(s"OILI: ohjausparametrien haku epäonnistui haulle $hakuOid, sivuutetaan: ${e.getMessage}")
        false
      },
      o => o.hakukierrosPaattyy.exists(!timeUtil.isBeforeNow(_))
    )
}
