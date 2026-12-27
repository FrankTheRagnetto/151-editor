#!/usr/bin/env bash
# #66q5 riga 6, «Nothing of yours inside»: non-zero se nel codice o nella storia c'è un segreto o una cosa di chi costruisce.
#   1. gitleaks su TUTTA la storia di questo repo e, se c'è, della copia pubblica (primo argomento o ~/Projects/pubblici/151-editor)
#   2. le cose di casa: indirizzi e nomi degli apparecchi in Tailscale (letti adesso da `tailscale status`) e le righe di
#      ~/.config/151/suo.txt (una regex per riga: nomi, domini, utenti; il file sta FUORI da ogni repo, perché elencarle qui
#      sarebbe metterle dentro). Cercate nei file tracciati di questo repo e nell'albero + storia della copia pubblica.
# Senza gitleaks o senza suo.txt la prova è ROSSA, non saltata.
set -uo pipefail
cd "$(dirname "$0")/.."
PUB="${1:-$HOME/Projects/pubblici/151-editor}"
SUO="${SUO:-$HOME/.config/151/suo.txt}"
rc=0
command -v gitleaks >/dev/null || { echo "ROSSO: gitleaks non installato"; exit 2; }
[ -s "$SUO" ] || { echo "ROSSO: manca $SUO"; exit 2; }
gitleaks git . --no-banner --redact -l error >/dev/null 2>&1 && echo "segreti, storia di qui: 0" || { echo "ROSSO: segreti nella storia di qui (gitleaks git . --redact)"; rc=1; }
if [ -d "$PUB/.git" ]; then
  gitleaks git "$PUB" --no-banner --redact -l error >/dev/null 2>&1 && echo "segreti, storia pubblica: 0" || { echo "ROSSO: segreti nella storia pubblica"; rc=1; }
else echo "copia pubblica assente ($PUB): storia pubblica non guardata"; rc=1; fi
# le cose di casa: una regex sola, mai stampata
# (i nomi degli apparecchi a parola intera, non come pezzo di un nome più lungo)
re=$( { tailscale status 2>/dev/null | awk '$1 ~ /^100\./ {print $1; print $2}' | grep -v -E '^(-|)$' | sed -e 's/[.]/\\./g' -e 's/.*/\\b&\\b/'; grep -v -E '^\s*(#|$)' "$SUO"; } | paste -sd'|')
[ -n "$re" ] || { echo "ROSSO: nessun modello"; exit 2; }
# le forme che suo.txt non porta: il nome corto di chi costruisce e la sua scuola, a parola intera (non dentro il nome
# dell'account pubblico). Scritte spezzate, o questo file troverebbe se stesso.
re="$re|(^|[^a-z0-9])n[i]co([^a-z]|\$)|(^|[^a-z])e[e]4k"
n=$(git grep -I -l -i -E "$re" -- . | wc -l)
[ "$n" -eq 0 ] && echo "cose di casa, file di qui: 0" || { echo "ROSSO: cose di casa in $n file di qui:"; git grep -I -l -i -E "$re" -- . | head -20; rc=1; }
if [ -d "$PUB/.git" ]; then
  n=$(git -C "$PUB" grep -I -l -i -E "$re" -- . | wc -l); s=$(git -C "$PUB" log --all --oneline -i -E -G"$re" | wc -l)
  [ "$n" -eq 0 ] && [ "$s" -eq 0 ] && echo "cose di casa, copia pubblica: albero 0, storia 0" || { echo "ROSSO: cose di casa nella copia pubblica: albero $n file, storia $s commit"; rc=1; }
fi
exit $rc
