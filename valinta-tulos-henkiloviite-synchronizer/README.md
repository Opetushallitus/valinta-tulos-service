valinta-tulos-henkiloviite-synchronizer
=======================================

Valinta-tulos-servicestä erillinen prosessi, joka synkronoi
henkilopalvelun (oppijanumerorekisteri) henkilöviitetietoa
valintarekisteri-kannan `henkiloviitteet`-tauluun.  Käyttää siis samaa
tietokantaa kuin valinta-tulos-service.

Ajaminen paikallisesti
----------------------

1. Aja valinta-tulos-service paikallisesti, jos et saa tietokantaa
   muualta.  it- tai embdb-profiileissa VTS käynnistää myös postgresin.
   Katso ohjeet komentoriviltä käynnistämiseen [VTS:n
   ohjeista](../valinta-tulos-service/README.md).

2. Editoi [pallero.properties](./src/test/resources/pallero.properties)
   siten, että siellä on muuttuja henkiloviite.password joka sisältää
   valintatuloshenkiloviitesynchronizer-käyttäjän salasanan (tämän saa
   AWS:n parameter storesta) ja henkiloviite.valintarekisteri.db.url
   sisältää oikean portin.  Jos et tiedä sitä, katso komennolla:
```
$ podman inspect valintarekisteri-postgres |
  jq '.[].NetworkSettings.Ports["5432/tcp"][].HostPort'
```

3. Käynnistä henkilöviite-synchronizer komennolla:
```
$ (cd valinta-tulos-henkiloviite-synchronizer && mvn test-compile exec:java@run_local )
```

4. Synkronoinnin voi käynnistää käsin alla kuvatuilla rajapinnoilla.

Rajapinnat
----------

Kaikki polut ovat kontekstipolun `/valinta-tulos-henkiloviite-synchronizer`
alla.

| Rajapinta | Kuvaus | Autentikointi |
|---|---|---|
| `GET /buildversion.txt` | Kuormantasaajan health check | ei |
| `GET /auth/login` | CAS-kirjautuminen, asettaa `session`-evästeen | CAS-tiketti |
| `POST /auth/synchronize` | Käynnistää synkronoinnin | sessio |
| `GET /auth/status` | Synkronoinnin tila; 500, jos edellisestä onnistuneesta ajosta on liian kauan | sessio |

`/auth/synchronize` ja `/auth/status` vaativat, että kirjautuneella
käyttäjällä on oikeus `APP_VALINTATULOSSERVICE_CRUD` OPH:n organisaatioon
(`1.2.246.562.10.00000000001`).  Ilman sessiota vastaus on 401 ja ilman
oikeutta 403.

Sessiot ovat palvelun muistissa ja vanhenevat kahdeksassa tunnissa.
Palvelun uudelleenkäynnistyksen jälkeen pitää kirjautua uudelleen.

### Synkronoinnin käynnistäminen selaimella

1. Avaa selaimella
   `https://<virkailija-host>/valinta-tulos-henkiloviite-synchronizer/auth/login`.
   Selain ohjataan CAS-kirjautumiseen ja takaisin, ja sivulle tulostuu
   `Kirjautunut: <henkilö-oid>`.
2. Avaa samalla sivulla selaimen kehittäjätyökalujen konsoli ja käynnistä
   synkronointi:
```
await (await fetch('/valinta-tulos-henkiloviite-synchronizer/auth/synchronize', {method: 'POST'})).text()
```
   Vastaus on `Started`, tai 400 ja `Already running.`, jos synkronointi on
   jo käynnissä.
3. Tilan näkee avaamalla selaimella
   `https://<virkailija-host>/valinta-tulos-henkiloviite-synchronizer/auth/status`.

### Synkronoinnin käynnistäminen komentoriviltä

CAS-tiketti pitää pyytää täsmälleen sille service-osoitteelle, joka on
konfiguroitu muuttujaan `henkiloviite.login.service`.

```
CAS=https://<virkailija-host>/cas
BASE=https://<virkailija-host>/valinta-tulos-henkiloviite-synchronizer

# 1. Ticket granting ticket käyttäjätunnuksella ja salasanalla
TGT=$(curl -s -i -X POST "$CAS/v1/tickets" \
        --data-urlencode "username=$CAS_USER" --data-urlencode "password=$CAS_PASSWORD" |
      grep -i '^location:' | tr -d '\r' | sed 's|.*/||')

# 2. Service ticket kirjautumisrajapinnalle
ST=$(curl -s -X POST "$CAS/v1/tickets/$TGT" --data-urlencode "service=$BASE/auth/login")

# 3. Kirjautuminen: session-eväste talteen
curl -s -c cookies.txt "$BASE/auth/login?ticket=$ST"

# 4. Synkronoinnin käynnistys ja tilan kysely
curl -s -b cookies.txt -X POST "$BASE/auth/synchronize"
curl -s -b cookies.txt "$BASE/auth/status"
```

Paikallisesti ajettaessa tiketti pyydetään edelleen konfiguroidulle
service-osoitteelle, mutta kirjautumiskutsu tehdään osoitteeseen
`http://localhost:8080/valinta-tulos-henkiloviite-synchronizer/auth/login?ticket=$ST`.
`session`-eväste on merkitty `Secure`-lipulla, joten curl ei lähetä sitä
evästetiedostosta http-yhteydellä: poimi evästeen arvo vastauksen
`Set-Cookie`-otsakkeesta ja anna se otsakkeena
`-H "Cookie: session=<arvo>"`.

Build ja paketointi
-------------------

Testit voi ajaa komennolla `mvn test`.

Riippuvuudet sisältävä JAR paketoituu komennolla `mvn package`.
