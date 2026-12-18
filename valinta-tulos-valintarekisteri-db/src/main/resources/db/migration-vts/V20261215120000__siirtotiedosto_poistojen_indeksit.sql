-- Siirtotiedoston poistotiedot luetaan history-tauluista: poistetun rivin upper(system_time) on poistohetki.
-- Indeksit tekevät aikaikkunarajauksesta nopean. CONCURRENTLY, jotta history-tauluihin (ja triggereiden kautta
-- päätauluihin) kirjoittamista ei estetä indeksiä rakennettaessa.
create index concurrently if not exists valinnantilat_history_upper_system_time_idx
    on valinnantilat_history (upper(system_time));
create index concurrently if not exists ehdollisen_hyvaksynnan_ehto_history_upper_system_time_idx
    on ehdollisen_hyvaksynnan_ehto_history (upper(system_time));
create index concurrently if not exists ehdollisen_hyvaksynnan_ehto_history_hakukohde_idx
    on ehdollisen_hyvaksynnan_ehto_history (hakukohde_oid);
create index concurrently if not exists ilmoittautumiset_history_upper_system_time_idx
    on ilmoittautumiset_history (upper(system_time));
create index concurrently if not exists hyvaksytyt_ja_julkaistut_hakutoiveet_history_upper_system_time_idx
    on hyvaksytyt_ja_julkaistut_hakutoiveet_history (upper(system_time));
