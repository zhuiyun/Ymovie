#!/usr/bin/env bash
# Run only in an isolated CI checkout. No APK is published by this test.
set -euo pipefail
umask 077
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
gradle="${GRADLE_COMMAND:-./gradlew}"
unset YMOVIE_KEYSTORE YMOVIE_KEY_ALIAS YMOVIE_STORE_PASSWORD YMOVIE_KEY_PASSWORD

expect_denied() {
    local reason="$1"
    if "$gradle" --no-configuration-cache :app:assembleRelease > "$temp/denied.log" 2>&1; then
        echo "Unexpected successful release signing"
        exit 1
    fi
    grep -F "$reason" "$temp/denied.log" || { cat "$temp/denied.log"; exit 1; }
}
expect_denied "Set YMOVIE_KEYSTORE"
export YMOVIE_KEYSTORE="$temp/signing.p12"
export YMOVIE_STORE_PASSWORD
YMOVIE_STORE_PASSWORD="$(openssl rand -hex 24)"
export YMOVIE_KEY_PASSWORD="$YMOVIE_STORE_PASSWORD"
make_key() {
    export YMOVIE_KEY_ALIAS="$1"
    keytool -genkeypair -keystore "$YMOVIE_KEYSTORE" -alias "$1" -dname "CN=$2" \
        -storepass:env YMOVIE_STORE_PASSWORD -keypass:env YMOVIE_KEY_PASSWORD \
        -keyalg RSA -keysize 2048 -validity 2
}
make_key androiddebugkey "Android Debug"
expect_denied "Release cannot use an Android debug certificate"
make_key verification "Ymovie CI Verification"
"$gradle" --no-configuration-cache :app:assembleRelease
expected="$(keytool -exportcert -alias "$YMOVIE_KEY_ALIAS" -keystore "$YMOVIE_KEYSTORE" \
    -storepass:env YMOVIE_STORE_PASSWORD | sha256sum | cut -d' ' -f1)"
"$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --print-certs \
    app/build/outputs/apk/release/app-release.apk > "$temp/certs.txt"
grep -Fi "certificate SHA-256 digest: $expected" "$temp/certs.txt"
