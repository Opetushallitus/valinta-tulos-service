package fi.vm.sade.valintatulosservice.memoize

import org.junit.runner.RunWith
import org.specs2.mutable.Specification
import org.specs2.runner.JUnitRunner

@RunWith(classOf[JUnitRunner])
class ViimeisinOnnistunutSpec extends Specification {
  private val virhe = new RuntimeException("haku epäonnistui")

  private class Lahde {
    var vastaus: Either[Throwable, Int] = Left(virhe)
    var vanhatTulokset: List[(String, Throwable)] = Nil
    val f = new ViimeisinOnnistunut[String, Int](_ => vastaus, (x, e) => vanhatTulokset = (x, e) :: vanhatTulokset)
  }

  "ViimeisinOnnistunut" should {
    "return the error when there is no earlier successful result" in {
      val lahde = new Lahde
      lahde.f("a") must_== Left(virhe)
      lahde.vanhatTulokset must beEmpty
    }

    "return the latest successful result when the function fails" in {
      val lahde = new Lahde
      lahde.vastaus = Right(1)
      lahde.f("a") must_== Right(1)
      lahde.vastaus = Right(2)
      lahde.f("a") must_== Right(2)
      lahde.vastaus = Left(virhe)
      lahde.f("a") must_== Right(2)
      lahde.vanhatTulokset must_== List(("a", virhe))
    }

    "not use the result of another parameter" in {
      val lahde = new Lahde
      lahde.vastaus = Right(1)
      lahde.f("a") must_== Right(1)
      lahde.vastaus = Left(virhe)
      lahde.f("b") must_== Left(virhe)
    }
  }
}
