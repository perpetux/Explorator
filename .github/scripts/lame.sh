#!/bin/sh
# Sorgenti di LAME 3.100 in app/src/main/cpp/lame: la versione è fissata dall'impronta. Senza, l'app si compila lo stesso ma non fa MP3.
set -e
t=$(mktemp)
curl -fsSL --retry 3 -o "$t" https://deb.debian.org/debian/pool/main/l/lame/lame_3.100.orig.tar.gz ||
  curl -fsSL --retry 3 -o "$t" https://downloads.sourceforge.net/project/lame/lame/3.100/lame-3.100.tar.gz
echo "ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e  $t" | sha256sum -c
mkdir -p app/src/main/cpp/lame
tar xzf "$t" -C app/src/main/cpp/lame --strip-components=1 lame-3.100/include lame-3.100/libmp3lame lame-3.100/COPYING
rm "$t"
