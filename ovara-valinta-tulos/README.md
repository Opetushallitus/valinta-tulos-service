# ovara-valinta-tulos #

Erillinen moduuli siirtotiedostojen ajastetulle luomiselle. Main-luokka SiirtotiedostoApp etsii käynnistyessään
sovelluksen kannasta viimeisimmän onnistuneen siirtotiedostojen muodostuksen aikaikkunan loppuhetken.
Uusi aikaikkuna on edellisen aikaikkunan lopusta nykyhetkeen.

Muodostaa erilliset siirtotiedostot aikaikkunassa muuttuneille tiedoille:
- Valinnantulokset hakukohteittain (valinnantulos)
- Vastaanotot (vastaanotto)
- Ilmoittautumiset (ilmoittautuminen)
- Valintatapajonot (valintatapajono, sijoittelun tulokset)
- Jonosijat (jonosija)
- Hyväksytyt ja julkaistut hakutoiveet (hyvaksyttyjulkaistuhakutoive)
- Lukuvuosimaksut (lukuvuosimaksu)
- Yhden opiskeluoikeuden säädös (yhdenopiskeluoikeudensaados)

Jos muuttuneita tietoja on paljon, muodostuu useita tiedostoja per tyyppi.

## Poistetut rivit ##

Valinnantulos-, ilmoittautuminen- ja hyvaksyttyjulkaistuhakutoive-tiedostoissa on myös aikaikkunassa poistetut rivit.
Poistetulla rivillä on kenttä `deletedAt` (poistohetki), ja tyypin aikaleimakenttä (`muokattu`, `timestamp` tai
`systemTime`) on sama kuin `deletedAt`, joten se on avaimen uusin versio. Muut kentät ovat poistetun rivin viimeiset
arvot; valinnantuloksella vain valinnantilan kentät. Vastaanotoissa poistotieto on ollut jo aiemmin
(`deletedAt`, `deletedBy`, `deletedSelite`).

Poistot luetaan history-tauluista: avain on poistettu, jos päätaulussa ei ole samaa avainta ja avaimen uusin
history-rivi päättyi (upper(system_time)) aikaikkunassa. Jos avain päivitettiin ikkunassa ja poistettiin vasta ikkunan
jälkeen, poisto lähtee poistohetken ikkunassa poistoa edeltäneillä arvoilla. Poistajaa ei tiedetä. Poistettu ehdollisen hyväksynnän ehto ei tuota poistoriviä,
vaan valinnantulos lähtee ilman ehtoa ja poistohetken `muokattu`-aikaleimalla.

Aiemmin tehdyt poistot siirtyvät, kun valinta-tulos-servicen rajapinnalla
`GET /valinta-tulos-service/cas/siirtotiedosto/muodosta?start=...&end=...` (rooli SIJOITTELU_CRUD) muodostetaan
kaikki tiedot halutulta aikaväliltä: myös aikavälin poistot tulevat mukaan. Rajapinta käyttää annettua aikaväliä
sellaisenaan (ei päällekkäisyyttä) eikä päivitä siirtotiedostot-taulua.

## Aikaikkunoiden päällekkäisyys ##

Kyselyt alkavat `overlap_minutes` minuuttia ennen aikaikkunan alkua (oletus 60). Pitkä transaktio, kuten sijoittelun
tallennus, leimaa rivinsä alkuhetkellään ja voi valmistua vasta, kun edellinen ikkuna on jo luettu; päällekkäisyys
poimii nämä rivit. Arvon on oltava vähintään pisimmän tällaisen transaktion kesto (sijoittelun tallennuksen
aikakatkaisu on 60 minuuttia). Päällekkäisyyden takia sama versio voi lähteä kahdesti; Ovara yhdistää ne avaimen ja
aikaleiman perusteella. Ajon `info`-kentässä ovat `queryStart` ja `overlapMinutes`.

## Konfiguraatio ##

Muodostetut tiedostot tallennetaan sovellukselle konffattuun s3-ämpäriin seuraavien konffiarvojen perusteella:
valinta-tulos-service.siirtotiedosto.aws-region
valinta-tulos-service.siirtotiedosto.s3-bucket
valinta-tulos-service.siirtotiedosto.s3.target-role-arn

Lisäksi sivukokoja ja päällekkäisyyttä voi säätää seuraavilla ympäristöparametreilla (esimerkiksi ympäristön
opintopolku.ymlin kautta):
valintatulosservice_siirtotiedosto_ilmoittautumiset_page_size
valintatulosservice_siirtotiedosto_jonosijat_page_size
valintatulosservice_siirtotiedosto_hyvaksytytjulkaistuthakutoiveet_page_size
valintatulosservice_siirtotiedosto_lukuvuosimaksut_page_size
valintatulosservice_siirtotiedosto_valintatapajonot_page_size
valintatulosservice_siirtotiedosto_vastaanotot_page_size
valintatulosservice_siirtotiedosto_hakukohde_group_size
valintatulosservice_siirtotiedosto_yos_size
valintatulosservice_siirtotiedosto_overlap_minutes

Sovelluksen ajoympäristö kts. cloud-base -> ovara-generic-stack.ts.

# ajaminen lokaalisti tai muuten #

Käynnistetään ajamalla SiirtotiedostoApp-luokka.
