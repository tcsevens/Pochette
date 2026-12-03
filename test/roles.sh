#!/bin/sh
# Rule tests and balance simulation of the hidden-role game, on the JVM (no Android needed).
#   test/roles.sh            rule checks, lobby server over HTTP, then 2000 simulated games per table size
#   test/roles.sh 10000      same with 10000 games per table size
set -e
cd "$(dirname "$0")/.."
OUT=build/roles-test
rm -rf "$OUT" && mkdir -p "$OUT"
javac -nowarn --release 8 -encoding UTF-8 -d "$OUT" \
      src/app/pochette/tv/roles/*.java test/app/pochette/tv/roles/*.java
java -cp "$OUT" app.pochette.tv.roles.PackTest
java -cp "$OUT" app.pochette.tv.roles.RolesTest
java -cp "$OUT" app.pochette.tv.roles.RoomTest
java -cp "$OUT" app.pochette.tv.roles.BotsTest
java -cp "$OUT" app.pochette.tv.roles.RolesSim "${1:-2000}"
