package fi.vm.sade.valintatulosservice.valintarekisteri.db.impl

import fi.vm.sade.sijoittelu.domain.Valintatapajono.JonosijaTieto
import fi.vm.sade.valintatulosservice.config.Timer.timed
import fi.vm.sade.valintatulosservice.valintarekisteri.db.SiirtotiedostoRepository
import fi.vm.sade.valintatulosservice.valintarekisteri.domain.{HakemusOid, HakijaOid, HakukohdeOid, SijoitteluajonIlmoittautumistila, Valinnantila, ValintatapajonoOid, VastaanottoAction}
import org.json4s.native.Serialization.write
import org.json4s.{DefaultFormats, Formats}
import slick.jdbc.PostgresProfile.api._

import java.util.Date
import scala.concurrent.ExecutionContext.Implicits.global

case class SiirtotiedostoVastaanotto(henkiloOid: String,
                                     hakukohdeOid: HakukohdeOid,
                                     ilmoittaja: String,
                                     timestamp: String,
                                     action: VastaanottoAction,
                                     id: Int,
                                     selite: String,
                                     deletedAt: Option[String],
                                     deletedBy: Option[String],
                                     deletedSelite: Option[String])

// Poistetulla ilmoittautumisella deletedAt on poistohetki, timestamp sama ja muut kentät poistetun rivin viimeiset arvot.
case class SiirtotiedostoIlmoittautuminen(henkiloOid: String,
                                          hakukohdeOid: HakukohdeOid,
                                          tila: SijoitteluajonIlmoittautumistila,
                                          ilmoittaja: String,
                                          selite: String,
                                          timestamp: String,
                                          deletedAt: Option[String] = None)

case class SiirtotiedostoPagingParams(executionId: String,
                                      fileNumber: Int,
                                      tyyppi: String,
                                      start: String,
                                      end: String,
                                      offset: Long,
                                      pageSize: Int)

case class SiirtotiedostoValinnantulos(hakukohdeOid: HakukohdeOid,
                                       valintatapajonoOid: ValintatapajonoOid,
                                       hakemusOid: HakemusOid,
                                       henkiloOid: HakijaOid,
                                       valinnantila: Valinnantila,
                                       ehdollisestiHyvaksyttavissa: Option[Boolean],
                                       ehdollisenHyvaksymisenEhtoKoodi: Option[String],
                                       ehdollisenHyvaksymisenEhtoFI: Option[String],
                                       ehdollisenHyvaksymisenEhtoSV: Option[String],
                                       ehdollisenHyvaksymisenEhtoEN: Option[String],
                                       valinnantilanKuvauksenTekstiFI: Option[String],
                                       valinnantilanKuvauksenTekstiSV: Option[String],
                                       valinnantilanKuvauksenTekstiEN: Option[String],
                                       julkaistavissa: Option[Boolean],
                                       hyvaksyttyVarasijalta: Option[Boolean],
                                       hyvaksyPeruuntunut: Option[Boolean],
                                       valinnantilanViimeisinMuutos: String,
                                       muokattu: String,
                                       // Poistetulla valinnantuloksella poistohetki; muokattu sama. Vain valinnantilan
                                       // kentät ovat poistetun rivin viimeiset arvot, muut puuttuvat.
                                       deletedAt: Option[String] = None)

case class SiirtotiedostoValintatapajonoRecord(tasasijasaanto: String,
                                               oid: ValintatapajonoOid,
                                               nimi: String,
                                               prioriteetti: Int,
                                               aloituspaikat: Option[Int],
                                               alkuperaisetAloituspaikat: Option[Int],
                                               alinHyvaksyttyPistemaara: BigDecimal,
                                               eiVarasijatayttoa: Boolean,
                                               kaikkiEhdonTayttavatHyvaksytaan: Boolean,
                                               poissaOlevaTaytto: Boolean,
                                               valintaesitysHyvaksytty: Option[Boolean], hakeneet: Int,
                                               varasijat: Option[Int],
                                               varasijanTayttoPaivat: Option[Int],
                                               varasijojaKaytetaanAlkaen: Option[Date],
                                               varasijojaKaytetaanAsti: Option[Date],
                                               tayttoJono: Option[String],
                                               sijoiteltuIlmanVarasijasaantojaNiidenOllessaVoimassa: Boolean,
                                               hakukohdeOid: HakukohdeOid,
                                               sivssnovSijoittelunVarasijataytonRajoitus: Option[JonosijaTieto] = None,
                                               systemTime: String)


case class SiirtotiedostoJonosija(valintatapajonoOid: ValintatapajonoOid,
                                  hakemusOid: HakemusOid,
                                  hakukohdeOid: HakukohdeOid,
                                  prioriteetti: Int,
                                  jonosija: Int,
                                  varasijanNumero: Option[Int],
                                  onkoMuuttunutViimeSijoittelussa: Boolean,
                                  pisteet: Option[Double],
                                  tasasijaJonosija: Int,
                                  hyvaksyttyHarkinnanvaraisesti: Boolean,
                                  siirtynytToisestaValintatapajonosta: Boolean,
                                  sijoitteluajoId: String,
                                  tila: String,
                                  systemTime: String)

case class SiirtotiedostoLukuvuosimaksu(personOid: String,
                                        hakukohdeOid: String,
                                        maksuntila: String,
                                        muokkaaja: String,
                                        luotu: String, //timestamp
                                        systemTime: String)

case class SiirtotiedostoPaatettavaOpiskeluOikeus(
                                     virtaOpiskeluOikeusId: String,
                                   )

case class SiirtotiedostoYos(henkiloOid: String,
                             hakemusOid: String,
                             hakukohdeOid: String,
                             paateltyAloitusPvm: String,
                             paatettavatOikeudet: List[SiirtotiedostoPaatettavaOpiskeluOikeus],
                             systemTime: String)

// Poistetulla hakutoiveella deletedAt on poistohetki, systemTime sama ja muut kentät poistetun rivin viimeiset arvot.
case class SiirtotiedostoHyvaksyttyJulkaistuHakutoive(henkiloOid: String,
                                                      hakukohdeOid: String,
                                                      hyvaksyttyJaJulkaistu: String, //timestamp
                                                      ilmoittaja: String,
                                                      selite: String,
                                                      systemTime: String,
                                                      deletedAt: Option[String] = None)

// queryStart on kyselyiden alkuhetki (ikkunan alku miinus päällekkäisyys), overlapMinutes päällekkäisyys minuutteina.
case class SiirtotiedostoProcessInfo(entityTotals: Map[String, Long],
                                     queryStart: Option[String] = None,
                                     overlapMinutes: Option[Int] = None)

case class SiirtotiedostoProcess(id: Long,
                                 executionId: String,
                                 windowStart: String,
                                 windowEnd: String,
                                 runStart: String, //postgres-kannan aikaleima siltä hetkeltä, kun sieltä on haettu tieto
                                 runEnd: Option[String], //postgres-now() siltä hetkeltä kun merkattiin
                                 info: SiirtotiedostoProcessInfo,
                                 finishedSuccessfully: Boolean,
                                 errorMessage: Option[String])

trait SiirtotiedostoRepositoryImpl extends SiirtotiedostoRepository with ValintarekisteriRepository {

  implicit val formats: Formats = DefaultFormats

  def getLatestSuccessfulProcessInfo: Option[SiirtotiedostoProcess] = {
    timed(s"Getting latest process info", 100) {
      runBlocking(
        sql"""select id, uuid, window_start, window_end, run_start, run_end, info, success, error_message from siirtotiedostot where success order by id desc limit 1""".as[SiirtotiedostoProcess].headOption
      )
    }
  }

  def createNewProcess(executionId: String, windowStart: String, windowEnd: String): Option[SiirtotiedostoProcess] = {
    timed(s"Persisting new process info for executionId $executionId, window $windowStart - $windowEnd", 100) {
      runBlocking(
        sql"""insert into siirtotiedostot(id, uuid, window_start, window_end, run_start, run_end, info, success, error_message)
             values (default, $executionId, $windowStart, $windowEnd, now(), null, '{"entityTotals": {}}'::jsonb, false, '')
             returning *""".as[SiirtotiedostoProcess].headOption
      )
    }
  }

  def persistFinishedProcess(process: SiirtotiedostoProcess) = {
    timed(s"Saving process results for id ${process.id}: $process", 100) {
      runBlocking(
        sql"""update siirtotiedostot set
                           run_end = now(),
                           info = ${write(process.info)}::jsonb,
                           success = ${process.finishedSuccessfully},
                           error_message = ${process.errorMessage}
                       where id = ${process.id} returning *""".as[SiirtotiedostoProcess].headOption
      )
    }
  }

  override def getChangedHakukohdeoidsForValinnantulokset(s: String, e: String): List[HakukohdeOid] = {
    timed(s"Getting changed hakukohdeoids between $s and $e", 100) {
      runBlocking(
        sql"""select distinct vti.hakukohde_oid
                from valinnantilat vti
                where lower(vti.system_time) >= $s::timestamptz
                and lower(vti.system_time) <= $e::timestamptz
              union all
                select distinct vtu.hakukohde_oid
                  from valinnantulokset vtu
                  where lower(vtu.system_time) >= $s::timestamptz
                  and lower(vtu.system_time) <= $e::timestamptz
              union all
                select distinct vtj.hakukohde_oid from valintatapajonot vtj join sijoitteluajot sa on sa.id = vtj.sijoitteluajo_id
                  where lower(sa.system_time) >= $s::timestamptz
                  and lower(sa.system_time) <= $e::timestamptz
              union all
                select distinct ehe.hakukohde_oid from ehdollisen_hyvaksynnan_ehto ehe
                  where lower(ehe.system_time) >= $s::timestamptz
                  and lower(ehe.system_time) <= $e::timestamptz
              union all
                select distinct tk.hakukohde_oid from tilat_kuvaukset tk
                  where lower(tk.system_time) >= $s::timestamptz
                  and lower(tk.system_time) <= $e::timestamptz
              union all
                -- History-rivin upper(system_time) on hetki, jolloin rivi poistettiin tai korvattiin uudella
                -- versiolla. Korvaamiset näkyvät jo päätaulun lower(system_time):ssa, joten tämä lisää poistot.
                select distinct vth.hakukohde_oid from valinnantilat_history vth
                  where upper(vth.system_time) >= $s::timestamptz
                  and upper(vth.system_time) <= $e::timestamptz
              union all
                select distinct ehh.hakukohde_oid from ehdollisen_hyvaksynnan_ehto_history ehh
                  where upper(ehh.system_time) >= $s::timestamptz
                  and upper(ehh.system_time) <= $e::timestamptz
              """.as[HakukohdeOid]).toList.distinct
    }
  }

  /**
   * Poistettu avain: päätaulussa ei ole avainta, ja avaimen uusin history-rivi päättyi aikavälillä
   * (upper(system_time) välillä [s, e]). Poistohetki on tämän rivin upper(system_time) ja arvot sen arvot.
   * Jos avaimella on aikavälin jälkeen päättynyt rivi, avain poistettiin vasta aikavälin jälkeen: aikavälillä
   * päättynyt rivi on silloin poistoa edeltävä versio, ja poisto lähtee oikealla hetkellä ja arvoilla siinä
   * ikkunassa, johon se osuu. Poistettu ja myöhemmin uudelleen lisätty avain ei ole poisto: voimassa oleva rivi
   * lähtee omassa ikkunassaan. Saman transaktion lisäys ja poisto jättää tyhjän aikavälin (upper on null), joka ei
   * osu rajauksiin.
   */
  override def getPoistetutValinnantuloksetForHakukohteet(hakukohdeOids: Seq[HakukohdeOid], s: String, e: String): Seq[SiirtotiedostoValinnantulos] = {
    if (hakukohdeOids.isEmpty) {
      Seq.empty
    } else {
      val inParam = hakukohdeOids.map(oid => s"'$oid'").mkString(",")
      timed(s"Getting deleted valinnantulokset for ${hakukohdeOids.size} hakukohdes between $s and $e", 100) {
        runBlocking(
          sql"""select distinct on (vth.hakukohde_oid, vth.valintatapajono_oid, vth.hakemus_oid)
                  vth.hakukohde_oid,
                  vth.valintatapajono_oid,
                  vth.hakemus_oid,
                  coalesce(vth.henkilo_oid, ''),
                  vth.tila,
                  null, null, null, null, null,
                  null, null, null,
                  null, null, null,
                  vth.tilan_viimeisin_muutos,
                  upper(vth.system_time) as muokattu,
                  upper(vth.system_time) as deleted_at
                from valinnantilat_history vth
                where vth.hakukohde_oid in(#$inParam)
                  and upper(vth.system_time) >= $s::timestamptz
                  and upper(vth.system_time) <= $e::timestamptz
                  and not exists (
                    select 1 from valinnantilat ti
                    where ti.hakukohde_oid = vth.hakukohde_oid
                      and ti.valintatapajono_oid = vth.valintatapajono_oid
                      and ti.hakemus_oid = vth.hakemus_oid)
                  and not exists (
                    select 1 from valinnantilat_history myohempi
                    where myohempi.hakukohde_oid = vth.hakukohde_oid
                      and myohempi.valintatapajono_oid = vth.valintatapajono_oid
                      and myohempi.hakemus_oid = vth.hakemus_oid
                      and upper(myohempi.system_time) > $e::timestamptz)
                order by vth.hakukohde_oid, vth.valintatapajono_oid, vth.hakemus_oid, upper(vth.system_time) desc
            """.as[SiirtotiedostoValinnantulos])
      }
    }
  }

  override def getVastaanototPage(params: SiirtotiedostoPagingParams): List[SiirtotiedostoVastaanotto] = {
    timed(s"Getting vastaanotot for params $params", 100) {
      runBlocking(
        sql"""select henkilo, hakukohde, ilmoittaja, v.timestamp, action, v.id, v.selite, dv.timestamp, dv.poistaja, dv.selite
                from vastaanotot v
                left join deleted_vastaanotot dv on v.deleted = dv.id
                    where (greatest(v.timestamp, dv.timestamp) >= ${params.start}::timestamptz)
                    and (greatest(v.timestamp, dv.timestamp) <= ${params.end}::timestamptz)
                order by greatest(v.timestamp, dv.timestamp) desc, v.id, dv.id limit ${params.pageSize} offset ${params.offset};""".as[SiirtotiedostoVastaanotto]).toList
    }
  }

  override def getValintatapajonotPage(params: SiirtotiedostoPagingParams): List[SiirtotiedostoValintatapajonoRecord] = {
    timed(s"Valintatapajonojen haku parametreilla $params", 100) {
      runBlocking(
        sql"""select
                  v.tasasijasaanto,
                  v.oid,
                  v.nimi,
                  v.prioriteetti,
                  v.aloituspaikat,
                  v.alkuperaiset_aloituspaikat,
                  v.alin_hyvaksytty_pistemaara,
                  v.ei_varasijatayttoa,
                  v.kaikki_ehdon_tayttavat_hyvaksytaan,
                  v.poissaoleva_taytto,
                  ve.hyvaksytty is not null,
                  v.varasijat,
                  v.varasijatayttopaivat,
                  v.varasijoja_kaytetaan_alkaen,
                  v.varasijoja_taytetaan_asti,
                  v.tayttojono,
                  v.sijoiteltu_ilman_varasijasaantoja_niiden_ollessa_voimassa,
                  v.hakukohde_oid,
                  lower(sa.system_time),
                  ssav.jonosija,
                  ssav.tasasijajonosija,
                  ssav.tila,
                  ssav.hakemusoidit
              from valintatapajonot as v
              join sijoitteluajot sa on sa.id = v.sijoitteluajo_id
              join valintaesitykset as ve on ve.valintatapajono_oid = v.oid
              left join sivssnov_sijoittelun_varasijatayton_rajoitus as ssav on
                ssav.valintatapajono_oid = v.oid and
                ssav.sijoitteluajo_id = v.sijoitteluajo_id and
                ssav.hakukohde_oid = v.hakukohde_oid
              where
                  lower(sa.system_time) >= ${params.start}::timestamptz
                  and lower(sa.system_time) <= ${params.end}::timestamptz
              order by lower(sa.system_time) desc, v.oid
                  limit ${params.pageSize}
                  offset ${params.offset}
              """.as[SiirtotiedostoValintatapajonoRecord]).toList
    }
  }

  override def getJonosijatPage(params: SiirtotiedostoPagingParams): List[SiirtotiedostoJonosija] = {
    timed(s"Jonosijojen haku parametreilla $params", 100) {
      runBlocking(
        sql"""select
                  valintatapajono_oid,
                  hakemus_oid,
                  hakukohde_oid,
                  prioriteetti,
                  jonosija,
                  varasijan_numero,
                  onko_muuttunut_viime_sijoittelussa,
                  pisteet,
                  tasasijajonosija,
                  hyvaksytty_harkinnanvaraisesti,
                  siirtynyt_toisesta_valintatapajonosta,
                  sijoitteluajo_id,
                  tila,
                  lower(sa.system_time)
                from jonosijat js
                join sijoitteluajot sa on sa.id = js.sijoitteluajo_id
              where
                  lower(sa.system_time) >= ${params.start}::timestamptz
                  and lower(sa.system_time) <= ${params.end}::timestamptz
              order by lower(sa.system_time) desc, valintatapajono_oid, jonosija, tasasijajonosija
                  limit ${params.pageSize}
                  offset ${params.offset}
              """.as[SiirtotiedostoJonosija]).toList
    }
  }

  // Voimassa olevat aikavälillä muuttuneet rivit ja aikavälillä poistetut rivit (poistetun avaimen sääntö kuten
  // getPoistetutValinnantuloksetForHakukohteet). Avain on joko voimassa tai poistettu, joten haarat eivät mene päällekkäin.
  override def getHyvaksyttyJulkaistuHakutoivePage(params: SiirtotiedostoPagingParams): List[SiirtotiedostoHyvaksyttyJulkaistuHakutoive] = {
    timed(s"Hyväksyttyjen ja julkaistujen hakutoiveiden haku parametreilla $params", 100) {
      runBlocking(
        sql"""select henkilo, hakukohde, hyvaksytty_ja_julkaistu, ilmoittaja, selite, aikaleima, deleted_at
              from (
                select
                    henkilo,
                    hakukohde,
                    hyvaksytty_ja_julkaistu,
                    ilmoittaja,
                    selite,
                    lower(system_time) as aikaleima,
                    null::timestamptz as deleted_at
                  from hyvaksytyt_ja_julkaistut_hakutoiveet hjh
                  where lower(hjh.system_time) >= ${params.start}::timestamptz
                    and lower(hjh.system_time) <= ${params.end}::timestamptz
                union all
                select * from (
                  select distinct on (hjhh.henkilo, hjhh.hakukohde)
                      hjhh.henkilo,
                      hjhh.hakukohde,
                      hjhh.hyvaksytty_ja_julkaistu,
                      hjhh.ilmoittaja,
                      hjhh.selite,
                      upper(hjhh.system_time) as aikaleima,
                      upper(hjhh.system_time) as deleted_at
                    from hyvaksytyt_ja_julkaistut_hakutoiveet_history hjhh
                    where upper(hjhh.system_time) >= ${params.start}::timestamptz
                      and upper(hjhh.system_time) <= ${params.end}::timestamptz
                      and not exists (
                        select 1 from hyvaksytyt_ja_julkaistut_hakutoiveet hjh
                        where hjh.henkilo = hjhh.henkilo and hjh.hakukohde = hjhh.hakukohde)
                      and not exists (
                        select 1 from hyvaksytyt_ja_julkaistut_hakutoiveet_history myohempi
                        where myohempi.henkilo = hjhh.henkilo and myohempi.hakukohde = hjhh.hakukohde
                          and upper(myohempi.system_time) > ${params.end}::timestamptz)
                    order by hjhh.henkilo, hjhh.hakukohde, upper(hjhh.system_time) desc
                ) poistetut
              ) hakutoiveet
              order by aikaleima desc, hakukohde, henkilo
                  limit ${params.pageSize}
                  offset ${params.offset}
              """.as[SiirtotiedostoHyvaksyttyJulkaistuHakutoive]).toList
    }
  }

  override def getLukuvuosimaksuPage(params: SiirtotiedostoPagingParams): List[SiirtotiedostoLukuvuosimaksu] = {
    timed(s"Hyväksyttyjen ja julkaistujen hakutoiveiden haku parametreilla $params", 100) {
      runBlocking(
        sql"""select
                  personoid,
                  hakukohdeoid,
                  maksuntila,
                  muokkaaja,
                  luotu,
                  lower(system_time)
                from lukuvuosimaksut lvm
              where
                  lower(lvm.system_time) >= ${params.start}::timestamptz
                  and lower(lvm.system_time) <= ${params.end}::timestamptz
              order by lower(lvm.system_time) desc, lvm.hakukohdeoid, lvm.personoid
                  limit ${params.pageSize}
                  offset ${params.offset}
              """.as[SiirtotiedostoLukuvuosimaksu]).toList
    }
  }

  // Voimassa olevat aikavälillä muuttuneet ja aikavälillä poistetut ilmoittautumiset, kuten hyväksytyillä ja julkaistuilla.
  override def getIlmoittautumisetPage(params: SiirtotiedostoPagingParams): List[SiirtotiedostoIlmoittautuminen] = {
    timed(s"Getting ilmoittautumiset for params $params", 100) {
      runBlocking(
        sql"""select henkilo, hakukohde, tila, ilmoittaja, selite, aikaleima, deleted_at
              from (
                select henkilo, hakukohde, tila, ilmoittaja, selite, lower(system_time) as aikaleima,
                       null::timestamptz as deleted_at
                  from ilmoittautumiset
                  where lower(system_time) >= ${params.start}::timestamptz
                    and lower(system_time) <= ${params.end}::timestamptz
                union all
                select * from (
                  select distinct on (ih.henkilo, ih.hakukohde)
                      ih.henkilo, ih.hakukohde, ih.tila, ih.ilmoittaja, ih.selite,
                      upper(ih.system_time) as aikaleima,
                      upper(ih.system_time) as deleted_at
                    from ilmoittautumiset_history ih
                    where upper(ih.system_time) >= ${params.start}::timestamptz
                      and upper(ih.system_time) <= ${params.end}::timestamptz
                      and not exists (
                        select 1 from ilmoittautumiset i
                        where i.henkilo = ih.henkilo and i.hakukohde = ih.hakukohde)
                      and not exists (
                        select 1 from ilmoittautumiset_history myohempi
                        where myohempi.henkilo = ih.henkilo and myohempi.hakukohde = ih.hakukohde
                          and upper(myohempi.system_time) > ${params.end}::timestamptz)
                    order by ih.henkilo, ih.hakukohde, upper(ih.system_time) desc
                ) poistetut
              ) ilmoittautumiset_ja_poistot
              order by aikaleima desc, hakukohde, henkilo limit ${params.pageSize} offset ${params.offset};""".as[SiirtotiedostoIlmoittautuminen]).toList
    }
  }

  override def getSiirtotiedostoValinnantuloksetForHakukohteet(hakukohdeOids: Seq[HakukohdeOid]): Seq[SiirtotiedostoValinnantulos] = {
    val inParam = hakukohdeOids.map(oid => s"'$oid'").mkString(",")
    timed(s"Getting valinnantulokset for ${hakukohdeOids.size} hakukohdes", 100) {
      runBlocking(sql"""select ti.hakukohde_oid,
                ti.valintatapajono_oid,
                ti.hakemus_oid,
                ti.henkilo_oid,
                ti.tila,
                eh.ehdollisen_hyvaksymisen_ehto_koodi is not null,
                eh.ehdollisen_hyvaksymisen_ehto_koodi,
                eh.ehdollisen_hyvaksymisen_ehto_fi,
                eh.ehdollisen_hyvaksymisen_ehto_sv,
                eh.ehdollisen_hyvaksymisen_ehto_en,
                vk.text_fi,
                vk.text_sv,
                vk.text_en,
                tu.julkaistavissa,
                tu.hyvaksytty_varasijalta,
                tu.hyvaksy_peruuntunut,
                ti.tilan_viimeisin_muutos,
                greatest(
                  case when upper(ti.system_time) is null then lower(ti.system_time) else upper(ti.system_time) end,
                  case when upper(eh.system_time) is null then lower(eh.system_time) else upper(eh.system_time) end,
                  case when upper(tu.system_time) is null then lower(tu.system_time) else upper(tu.system_time) end,
                  case when upper(tk.system_time) is null then lower(tk.system_time) else upper(tk.system_time) end,
                  -- Poistettu (tai korvattu) ehto: muokattu siirtyy poistohetkeen, jotta ehdoton rivi on uusin versio.
                  ehh.viimeisin_muutos
                ) as muokattu,
                null as deleted_at
            from valinnantilat as ti
            left join ehdollisen_hyvaksynnan_ehto as eh on eh.hakemus_oid = ti.hakemus_oid
                and eh.valintatapajono_oid = ti.valintatapajono_oid
            left join valinnantulokset as tu on tu.hakemus_oid = ti.hakemus_oid
                and tu.valintatapajono_oid = ti.valintatapajono_oid
            left join tilat_kuvaukset tk
              on ti.valintatapajono_oid = tk.valintatapajono_oid
                and ti.hakemus_oid = tk.hakemus_oid
                and ti.hakukohde_oid = tk.hakukohde_oid
            left join valinnantilan_kuvaukset vk
              on tk.tilankuvaus_hash = vk.hash
            left join (
                select hakukohde_oid, valintatapajono_oid, hakemus_oid, max(upper(system_time)) as viimeisin_muutos
                from ehdollisen_hyvaksynnan_ehto_history
                where hakukohde_oid in(#$inParam)
                group by hakukohde_oid, valintatapajono_oid, hakemus_oid
              ) ehh
              on ehh.hakukohde_oid = ti.hakukohde_oid
                and ehh.valintatapajono_oid = ti.valintatapajono_oid
                and ehh.hakemus_oid = ti.hakemus_oid
            where ti.hakukohde_oid in(#$inParam)
        """.as[SiirtotiedostoValinnantulos].map(_.toSet.toSeq))
    }
  }

  override def getYosPage(params: SiirtotiedostoPagingParams): List[SiirtotiedostoYos] = {
    timed(s"Getting yos for params $params", 100) {
      runBlocking(
        sql"""select henkilo_oid, hakemus_oid, hakukohde_oid, paatelty_aloitus_pvm, paatettavat_oikeudet::json, lower(system_time)
                from yhden_opiskeluoikeuden_saados
                    where (lower(system_time) >= ${params.start}::timestamptz)
                    and (lower(system_time) <= ${params.end}::timestamptz)
                order by lower(system_time) desc, hakukohde_oid, hakemus_oid
                limit ${params.pageSize}
                offset ${params.offset};""".as[SiirtotiedostoYos]).toList
    }
  }
}
