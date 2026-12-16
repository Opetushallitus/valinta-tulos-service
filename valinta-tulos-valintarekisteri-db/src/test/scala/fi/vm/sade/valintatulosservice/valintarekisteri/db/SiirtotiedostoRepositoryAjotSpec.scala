package fi.vm.sade.valintatulosservice.valintarekisteri.db

import fi.vm.sade.valintatulosservice.valintarekisteri.db.impl.{SiirtotiedostoProcess, SiirtotiedostoProcessInfo}
import fi.vm.sade.valintatulosservice.valintarekisteri.{ITSetup, ValintarekisteriDbTools}
import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner
import org.specs2.specification.{AfterAll, BeforeAll, BeforeEach}
import slick.jdbc.PostgresProfile.api._

/**
 * Ajastettu siirtotiedostoajo alkaa viimeisimmän onnistuneen ajon ikkunan lopusta. Epäonnistunut tai kesken jäänyt
 * ajo ei siirrä ikkunaa, joten seuraava ajo hakee saman ikkunan uudelleen.
 */
@RunWith(classOf[JUnitRunner])
class SiirtotiedostoRepositoryAjotSpec extends Specification with ITSetup with ValintarekisteriDbTools with BeforeAll with BeforeEach with AfterAll {
  sequential

  private lazy val db = singleConnectionValintarekisteriDb

  def beforeAll(): Unit = {
    appConfig.start
    // Migraatio lisää lähtötilarivin id:llä 1 kasvattamatta sekvenssiä, joten tuoreen kannan ensimmäinen
    // createNewProcess kaatuu pääavaimeen (näin käy kerran jokaisen uuden ympäristön ensimmäiselle ajolle).
    db.runBlocking(sql"select setval(pg_get_serial_sequence('siirtotiedostot', 'id'), (select max(id) from siirtotiedostot))".as[Long].head)
  }

  def before: Any = {
    poistaAjot()
  }

  def afterAll(): Unit = {
    poistaAjot()
  }

  // Migraation lähtötilarivi (id 1) jää; testien ajot poistetaan.
  private def poistaAjot(): Unit = db.runBlocking(sqlu"delete from siirtotiedostot where id <> 1")

  private val alku = "2026-12-15 10:00:00.000 +02:00"
  private val loppu = "2026-12-15 11:00:00.000 +02:00"
  private val seuraavaLoppu = "2026-12-15 12:00:00.000 +02:00"

  private def luo(executionId: String, start: String, end: String): SiirtotiedostoProcess =
    db.createNewProcess(executionId, start, end).getOrElse(throw new IllegalStateException("Ajoa ei luotu"))

  private def merkitseOnnistuneeksi(ajo: SiirtotiedostoProcess): Option[SiirtotiedostoProcess] =
    db.persistFinishedProcess(ajo.copy(info = SiirtotiedostoProcessInfo(Map("valinnantulos" -> 1L)), finishedSuccessfully = true))

  "Siirtotiedostoajot" should {
    "start a new run unfinished, with its window stored as given" in {
      val ajo = luo("ajo-1", alku, loppu)

      ajo.windowStart must_== alku
      ajo.windowEnd must_== loppu
      ajo.finishedSuccessfully must beFalse
      ajo.runEnd must beNone
      ajo.info must_== SiirtotiedostoProcessInfo(Map.empty)
    }

    "store a finished run's info and make it the latest successful run" in {
      val info = SiirtotiedostoProcessInfo(Map("valinnantulos" -> 2L, "vastaanotto" -> 0L),
        queryStart = Some("2026-12-15 09:00:00.000 +02:00"), overlapMinutes = Some(60))

      val tallennettu = db.persistFinishedProcess(luo("ajo-1", alku, loppu).copy(info = info, finishedSuccessfully = true))

      tallennettu.map(_.info) must beSome(info)
      tallennettu.flatMap(_.runEnd) must beSome
      db.getLatestSuccessfulProcessInfo must_== tallennettu
    }

    "not move the window for a failed or an unfinished run" in {
      merkitseOnnistuneeksi(luo("onnistunut", alku, loppu))
      val epaonnistunut = db.persistFinishedProcess(luo("epaonnistunut", loppu, seuraavaLoppu)
        .copy(finishedSuccessfully = false, errorMessage = Some("Kanta ei vastaa")))
      luo("kaatunut", loppu, seuraavaLoppu) // Ajo kaatui ennen kuin se merkittiin valmiiksi.

      epaonnistunut.map(_.errorMessage) must beSome(Some("Kanta ei vastaa"))
      db.getLatestSuccessfulProcessInfo.map(_.executionId) must beSome("onnistunut")
      db.getLatestSuccessfulProcessInfo.map(_.windowEnd) must beSome(loppu)
    }

    "read a run stored before queryStart and overlapMinutes existed" in {
      db.runBlocking(
        sqlu"""insert into siirtotiedostot(uuid, window_start, window_end, run_start, run_end, info, success, error_message)
               values ('vanha', $alku, $loppu, now(), now(), '{"entityTotals": {"valinnantulos": 5}}'::jsonb, true, null)""")

      db.getLatestSuccessfulProcessInfo.map(_.info) must beSome(SiirtotiedostoProcessInfo(Map("valinnantulos" -> 5L)))
    }

    "read the migration's baseline run, from which the first scheduled run starts" in {
      val lahtotila = db.getLatestSuccessfulProcessInfo

      lahtotila.map(_.windowEnd) must beSome("2024-08-01 00:00:00.000000 +00:00")
      lahtotila.map(_.info) must beSome(SiirtotiedostoProcessInfo(Map.empty))
    }
  }
}
