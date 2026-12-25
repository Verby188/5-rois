#!/bin/sh
# Recopie le jeu (source unique : app/src/main/assets) vers l'appli iPhone.
# À lancer après chaque modification du jeu, puis committer ios-app/www.
set -e
cd "$(dirname "$0")/.."
SRC=app/src/main/assets
rm -rf ios-app/www
mkdir -p ios-app/www
cp -R "$SRC"/. ios-app/www/
# Sans viewport-fit=cover, iOS garde lui-même la page hors de l'encoche.
sed 's/, viewport-fit=cover//' "$SRC/index.html" > ios-app/www/index.html
