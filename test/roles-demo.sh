#!/bin/sh
# Try « Les Consiglieri » on real phones before the TV screens exist.
# This computer plays the TV: the keyboard is the remote. Phones on the same Wi-Fi open the printed address.
#   test/roles-demo.sh        deliberation of 60 s before each vote
#   test/roles-demo.sh 10     10 s (handy for testing)
set -e
cd "$(dirname "$0")/.."
OUT=build/roles-test
mkdir -p "$OUT"
javac -nowarn --release 8 -encoding UTF-8 -d "$OUT" src/app/pochette/tv/roles/*.java test/app/pochette/tv/roles/*.java
java -cp "$OUT" app.pochette.tv.roles.RoomDemo "${1:-60}"
