# Sourced by build.sh and test/build-test-apk.sh: sets AAPT_JAR, the android.jar the resources are compiled against.
# It must be recent (API 33 or later) for the manifest attributes. Set AAPT_JAR yourself, or it is looked for
# in the usual SDK places, newest platform first.
if [ -z "${AAPT_JAR:-}" ]; then
  for d in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Android/Sdk" "$HOME/tools/sdk" /home/claude/tools/sdk /usr/lib/android-sdk; do
    [ -n "$d" ] || continue
    j=$(ls -d "$d"/platforms/android-*/android.jar "$d"/android-*.jar 2>/dev/null | sort -V | tail -1 || true)
    if [ -n "$j" ]; then AAPT_JAR=$j; break; fi
  done
fi
AAPT_JAR=${AAPT_JAR:-$ANDROID_JAR}
case "$AAPT_JAR" in
  *android-2[0-9]*) echo "Needs a recent android.jar (API 33 or later) for the manifest: set AAPT_JAR=/path/to/android.jar" >&2; exit 1 ;;
esac
