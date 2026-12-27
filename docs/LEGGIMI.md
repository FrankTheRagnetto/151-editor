# 151 Editor (repo 151-art)

La porta ai programmi veri. Sul PC: sei stanze (FilmCraft, PhotoCraft, DesignCraft, Aseprite, Blender, Godot) coi progetti di Projects e il materiale
caricato dal telefono; i disegni su carta stanno nella stanza PhotoCraft;
un tocco apre il file nel suo programma, a tutto schermo. Sul telefono: la tasca, per guardare i progetti (3D, gif, PDF),
rinominarli, cestinarli e caricare video che il PC porta in FilmCraft, o foto di disegni su carta che il PC trasforma da solo in
copie b/n, grigio e sticker trasparente (Material/Uploads/<nome>, #up20), visibili nella stanza PhotoCraft. Sul telefono non si modifica niente.

- Mappa dei pezzi, file per file, con la prova di ognuno: `docs/dove-sta-cosa.md`.
- Runner unico: `bash tools/test.sh` (non-zero se fallisce). Fluidità: `tools/misura-pc.sh`, `tools/misura-a52s.sh`.
- PC: `bash tools/pc.sh` (apre il binario; se manca lo costruisce: lo rifà la sessione a ogni consegna, `:pc:createDistributable`). Telefono: APK release firmato, consegna con `consegna-apk.py`.
- Storia degli editor del telefono (fino alla 0.60): `git log` prima di #fd18.
