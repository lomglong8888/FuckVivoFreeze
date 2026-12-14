#!/usr/bin/env bash
# FuckVivoFreeze 构建脚本（Linux / macOS），与 build.ps1 等价。
#
# 用法：
#   bash build.sh            # debug.keystore 签名，产物 FuckVivoFreeze.apk
#   bash build.sh release    # 发布密钥签名，需设置 RELEASE_KEYSTORE / RELEASE_PROPS
#
# 需要：JAVA_HOME 指向 JDK 11+，ANDROID_HOME（或 ANDROID_SDK_ROOT）指向 Android SDK。
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
    echo "Android SDK not found. Set ANDROID_HOME or ANDROID_SDK_ROOT." >&2
    exit 1
fi

if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
    echo "JDK not found. Set JAVA_HOME." >&2
    exit 1
fi

BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -n1)"
[ -n "$BT" ] || { echo "No build-tools under $SDK." >&2; exit 1; }

ANDROID_JAR="$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -n1)"
[ -n "$ANDROID_JAR" ] || { echo "No android.jar under $SDK/platforms." >&2; exit 1; }

API_JAR="libs/libxposed-api-102.jar"
[ -f "$API_JAR" ] || { echo "Missing $API_JAR." >&2; exit 1; }

MODE="${1:-debug}"

rm -rf build out gen base.apk aligned.apk res.zip classes-input.jar \
       FuckVivoFreeze.apk FuckVivoFreeze-release.apk
mkdir -p build out gen

echo "aapt2 compile + link"
"$BT/aapt2" compile --dir res -o res.zip
"$BT/aapt2" link -o base.apk -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java gen res.zip

echo "javac"
mapfile -t SRC < <(find src gen -name '*.java')
"$JAVA_HOME/bin/javac" -nowarn -encoding UTF-8 -source 11 -target 11 \
    -cp "$ANDROID_JAR:$API_JAR" -d out "${SRC[@]}"

"$JAVA_HOME/bin/jar" cf classes-input.jar -C out .

echo "d8 (release)"
"$BT/d8" --release --min-api 29 --output build classes-input.jar

echo "inject classes.dex + xposed metadata"
python3 - <<'PY'
import os
import zipfile

with zipfile.ZipFile("base.apk", "a") as z:
    z.write("build/classes.dex", "classes.dex")
    for dirpath, _, files in os.walk("meta"):
        for name in files:
            full = os.path.join(dirpath, name)
            z.write(full, os.path.relpath(full, "meta"))
PY

echo "zipalign"
"$BT/zipalign" -f 4 base.apk aligned.apk

if [ "$MODE" = "release" ]; then
    : "${RELEASE_KEYSTORE:?RELEASE_KEYSTORE is not set}"
    : "${RELEASE_PROPS:?RELEASE_PROPS is not set}"
    ALIAS="$(sed -n 's/^keyAlias=//p' "$RELEASE_PROPS" | tr -d '\r' | head -n1)"
    SPASS="$(sed -n 's/^storePassword=//p' "$RELEASE_PROPS" | tr -d '\r' | head -n1)"
    KPASS="$(sed -n 's/^keyPassword=//p' "$RELEASE_PROPS" | tr -d '\r' | head -n1)"
    OUT="FuckVivoFreeze-release.apk"
    echo "sign (release keystore: $ALIAS)"
    # 密码经 stdin 传入，不出现在命令行参数里
    printf '%s\n%s\n' "$SPASS" "$KPASS" |
        "$BT/apksigner" sign --ks "$RELEASE_KEYSTORE" --ks-key-alias "$ALIAS" \
            --ks-pass stdin --key-pass stdin --out "$OUT" aligned.apk
else
    OUT="FuckVivoFreeze.apk"
    if [ ! -f debug.keystore ]; then
        echo "debug.keystore not found, generating one..."
        "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore -alias androiddebugkey \
            -storepass android -keypass android -dname "CN=Android Debug,O=Android,C=US" \
            -keyalg RSA -keysize 2048 -validity 10000
    fi
    echo "sign (debug keystore)"
    printf 'android\nandroid\n' |
        "$BT/apksigner" sign --ks debug.keystore \
            --ks-pass stdin --key-pass stdin --out "$OUT" aligned.apk
fi

"$BT/apksigner" verify "$OUT"
ls -l "$OUT"
