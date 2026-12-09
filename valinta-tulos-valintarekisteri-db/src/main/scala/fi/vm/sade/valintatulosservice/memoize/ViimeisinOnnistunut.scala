package fi.vm.sade.valintatulosservice.memoize

import java.util.concurrent.ConcurrentHashMap

/**
 * Käärii funktion niin, että sen epäonnistuessa palautetaan samalle parametrille viimeksi saatu onnistunut tulos,
 * jos sellainen on. Jos onnistunutta tulosta ei vielä ole, virhe palautetaan sellaisenaan.
 *
 * Onnistuneita tuloksia ei poisteta, joten tämä sopii vain funktioille, joita kutsutaan pienellä määrällä eri
 * parametreja.
 *
 * @param onVanhaTulos kutsutaan, kun virheen sijaan palautetaan aiempi tulos
 */
class ViimeisinOnnistunut[T, R](f: T => Either[Throwable, R], onVanhaTulos: (T, Throwable) => Unit) extends (T => Either[Throwable, R]) {
  private[this] val viimeisimmat = new ConcurrentHashMap[T, R]()

  def apply(x: T): Either[Throwable, R] = f(x) match {
    case Right(tulos) =>
      viimeisimmat.put(x, tulos)
      Right(tulos)
    case Left(e) =>
      Option(viimeisimmat.get(x)) match {
        case Some(vanhaTulos) =>
          onVanhaTulos(x, e)
          Right(vanhaTulos)
        case None => Left(e)
      }
  }
}
