#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export PATH="${JAVA_HOME:?}/bin:${PATH}"
TOOLS=${BUILD_TOOLS:-${ANDROID_HOME:-}/build-tools/35.0.0}
JAR=${ANDROID_JAR:-${ANDROID_HOME:-}/platforms/android-35/android.jar}
mkdir -p build
bash webdav-deps.sh
LIBS=(build/webdav/okhttp-3.14.9.jar build/webdav/okio-1.17.2.jar)
OUT=$(mktemp -d "$PWD/build/local-XXXXXX")
mkdir -p build "$OUT"/{dex,classes,tests}
javac -encoding UTF-8 --release 8 -cp "$JAR:build/webdav/*" -d "$OUT/classes" app/src/main/java/org/violinmate/*.java
javac --release 8 -cp "$JAR:$OUT/classes:build/webdav/*" -d "$OUT/tests" tests/*.java
for c in RecognitionTest org.violinmate.PracticeTest SheetTest MusicXmlTest org.violinmate.PlayerTest; do java -ea -cp "$JAR:$OUT/classes:$OUT/tests:build/webdav/*" "$c"; done
"$TOOLS/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
sed 's/<manifest /<manifest package="org.violinmate" /' app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
VERSION_CODE=$(awk '$1=="versionCode"{print $2}' app/build.gradle)
VERSION_NAME=$(awk '$1=="versionName"{print $2}' app/build.gradle | tr -d "'")
"$TOOLS/aapt2" link -A app/src/main/assets -o "$OUT/base.apk" -I "$JAR" --manifest "$OUT/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 35 --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" "$OUT/res.zip"
jar cf "$OUT/app.jar" -C "$OUT/classes" .
"$TOOLS/d8" --min-api 26 --lib "$JAR" --output "$OUT/dex" "$OUT/app.jar" "${LIBS[@]}"
jar uf "$OUT/base.apk" -C "$OUT/dex" classes.dex
"$TOOLS/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"
if [[ ! -e build/local.jks ]]; then keytool -genkeypair -keystore build/local.jks -storepass android -keypass android -alias debug -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=Android Debug'; fi
"$TOOLS/apksigner" sign --ks build/local.jks --ks-pass pass:android --out build/ViolinMate.apk "$OUT/aligned.apk"
"$TOOLS/apksigner" verify --verbose build/ViolinMate.apk
