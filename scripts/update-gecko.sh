#!/usr/bin/env bash
# Monthly engine bump: moves Android Components (and with it GeckoView) to the newest stable release
# on Mozilla's Maven, then builds the debug APK and runs the unit tests.
#
#   scripts/update-gecko.sh            # newest stable, e.g. 163.0 or 162.0.1
#   scripts/update-gecko.sh 163.0      # a specific version
#   scripts/update-gecko.sh --check    # only print current and newest, change nothing
#
# Needs curl, sed, sort -V and JAVA_HOME pointing at JDK 21.
set -euo pipefail

cd "$(dirname "$0")/.."
TOML=gradle/libs.versions.toml
MAVEN=https://maven.mozilla.org/maven2/org/mozilla/components/browser-engine-gecko

current=$(sed -nE 's/^android-components = "([^"]+)"/\1/p' "$TOML")
[ -n "$current" ] || { echo "android-components version not found in $TOML" >&2; exit 1; }

latest_stable() {
    # Stable releases are N.0 or N.0.M; betas (163.0b3) and nightlies are skipped.
    curl --fail --silent --show-error --max-time 30 "$MAVEN/maven-metadata.xml" |
        grep -oE '<version>[0-9]+\.[0-9]+(\.[0-9]+)?</version>' |
        sed -E 's#</?version>##g' | sort -V | tail -1
}

gecko_for() {
    curl --fail --silent --show-error --max-time 30 "$MAVEN/$1/browser-engine-gecko-$1.pom" |
        grep -A2 '<artifactId>geckoview' | sed -nE 's#.*<version>([^<]+)</version>.*#\1#p' | head -1
}

check_only=false
target=""
case "${1:-}" in
    --check) check_only=true ;;
    "") ;;
    *) target=$1 ;;
esac
[ -n "$target" ] || target=$(latest_stable)

echo "current: AC $current (GeckoView $(gecko_for "$current"))"
echo "target:  AC $target (GeckoView $(gecko_for "$target"))"

if [ "$current" = "$target" ]; then
    echo "Already on $target."
    exit 0
fi
$check_only && exit 0

sed -i -E "s/^android-components = \"[^\"]+\"/android-components = \"$target\"/" "$TOML"
echo "Updated $TOML: $current -> $target"

mkdir -p build
log=build/update-gecko.log
echo "Building and testing; output in $log"
if ! timeout 1800 ./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest >"$log" 2>&1; then
    echo "Build or tests failed with AC $target. See $log." >&2
    echo "To go back: git checkout -- $TOML" >&2
    exit 1
fi

echo "OK: AC $target builds and passes unit tests."
echo "Next: install on a device, check the release notes of AC $target for API changes, then commit $TOML."
