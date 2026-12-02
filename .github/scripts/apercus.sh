#!/usr/bin/env bash
# Images du README à partir des rendus de feature:live (ScreenPreviewsTest, ScreenAnimationsTest).
#   $1 : dossier des rendus (feature/live/build/previews)
#   $2 : dossier de sortie (docs/apercus)
set -euo pipefail
src="$1"
out="$2"
mkdir -p "$out"

# Captures fixes : nom du rendu -> nom dans le README (JPEG 1920 × 1080).
declare -A stills=(
  [4-guide-tv]=ecran-principal
  [8-guide-categories]=categories
  [9-guide-menu]=menu
  [3-recherche]=recherche
  [5-bandeau-de-zapping]=bandeau-zapping
  [10-accueil-sans-chaine]=accueil
)
for name in "${!stills[@]}"; do
  if [[ -f "$src/$name.png" ]]; then
    ffmpeg -loglevel error -y -i "$src/$name.png" -q:v 2 "$out/${stills[$name]}.jpg"
  else
    echo "Rendu absent : $name" >&2
  fi
done

# Animations : une image toutes les 40 ms (25 i/s), réduites à 960 px, palette optimisée.
for dir in "$src"/frames/*/; do
  [[ -d "$dir" ]] || continue
  name="$(basename "$dir")"
  ffmpeg -loglevel error -y -framerate 25 -i "$dir/%04d.png" \
    -vf "scale=960:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=192:stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle" \
    -loop 0 "$out/$name.gif"
done
ls -la "$out"
